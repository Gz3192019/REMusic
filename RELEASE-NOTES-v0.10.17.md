# v0.10.17 · Telegram 式克制：尾角 / 细线 / 单层毛玻璃

> 上一轮做完 UI 调研后，用户点名落地「3 / 4 / 5」三条。
> 第 1 条（收窄强调色语义）与第 2 条（主题变量化 / 可导入主题包）本轮 **NOT RUN**，留作下一批。

版本：`0.10.17+28`（`pubspec.yaml`），设置页显示 `0.10.17`。

---

## 3 · 非对称尾角语法

Telegram 用「三角圆、来源侧一角收小成尾角」暗示方向，不靠箭头也不靠描边。本版把这套语法抽成全局 token 并铺到所有反馈类表面：

- `core/design/tokens.dart`：新增 `Radii.bubble = 13`、`Radii.tail = 4`、
  `Radii.bubbleIncoming`（左下收尾角）/ `Radii.bubbleOutgoing`（右下收尾角）。
- `app/theme.dart`：`snackBarTheme.shape` 由四角 `Radii.sm` 改为
  `RoundedRectangleBorder(borderRadius: Radii.bubbleIncoming)` —— 所有 Toast、
  操作反馈、错误提示一次性统一，无需逐个改调用点。
- `feature/library/scan_banner.dart`：扫描进度 / 完成 / 中断横幅改用气泡尾角。
- `core/widgets/empty_state.dart`：warning / error / info 横幅改用气泡尾角。
- `feature/player/lyrics_panel.dart`：当前歌词行不再只是「字变粗」，改为
  淡强调色气泡 + 左下尾角 + 左侧 2px 引用竖条（对齐 Telegram 的引用语法）。

## 4 · 去掉实色描边，只留极细中性线

- `feature/player/mini_player.dart`：胶囊白色 `0.7px` 描边 → `c.hairline` `0.5px`；
  旋转封面的白色圆环同样处理；顶部白色高光雾线 → 中性色渐隐细线；
  两层投影（accentGlow + 黑）→ 一层极淡抬升阴影（`blurRadius: 10`）。
  播放按钮自己的强调色光晕保留，那是交互语义而非装饰。
- `app/shell.dart`：底栏顶部 1px 白色高光雾线 → `0.5px` 中性渐隐细线；
  仍无整圈描边、无投影、只裁左上 / 右上两角。
- 扫描横幅与错误横幅的彩色描边一并换成 `hairline` `0.5px`。

## 5 · 毛玻璃收敛到单层

这是本轮最主要的性能改动。原来的三处 `BackdropFilter` 会各自开一次
`saveLayer` 合成，其中底栏是整屏最贵的一层（全宽 × 底栏高，22σ）：

- **底栏完全移除 `BackdropFilter`**，改纯半透明雾透渐变。为避免没有模糊后
  列表直接穿透，渐变底部 alpha 从 `0.88/0.92` 收到 `0.97/0.98`，
  顶部仍从 0 起渐隐，雾透观感保留。
- **胶囊保留唯一常驻的真毛玻璃**，半径 28σ → 20σ。
- **折叠顶栏**：`blur < 0.5`（展开态）时用 collection-if 整层不建，
  不再为 `blur = 0` 白开一次合成层。
- 因此任意时刻最多只有一层真毛玻璃：折叠顶栏出现时胶囊已随滚动淡出，
  两者不会同帧共存。
- `app/test/visual_discipline_test.dart` 新增 5 项守门：尾角数值、
  SnackBar / 横幅 / 歌词共用 token、无白色实色描边、
  底栏无 `BackdropFilter` 且全库毛玻璃层数 ≤ 2、贴边与胶囊间距不变。
  这些是结构纪律，widget 树看不出来，所以直接读源码断言。

---

## 验收

| 项 | 结果 |
|---|---|
| `flutter analyze --no-pub`（app） | No issues found |
| `flutter test --no-test-assets --no-pub`（排除既有环境问题的 `lx_builtin_sources_test.dart`） | **130 项全绿**（新增 5 项） |
| `flutter analyze` / `flutter test`（media_unlock，本轮未改） | 49 项全绿 |
| 预览图 | 4 张重出（`home-dark/light`、`player-dark`、`shell-dark`），人工确认贴边、居中、细线、无穿透 |
| APK | `dist/REmusic-0.10.17-arm64-release.apk`，sha256 见同名 `.sha256` |

`dist/` 只保留本版一个包，0.10.16 与 `.prev` 备份已清理。未推送 GitHub。

## 边界

- 真机安装、实际滚动帧率与原生音效听感**未验证**；「最多一层毛玻璃」是
  源码级静态守门 + 结构论证，不是运行时 GPU 合成计数。
- 歌词高亮气泡是整行淡色带（不是按文字宽度收缩的气泡），
  这样在固定行高与大字体下不会引入溢出。
- 胶囊仍是 App 内悬浮，不是跨 App 全局悬浮窗。
