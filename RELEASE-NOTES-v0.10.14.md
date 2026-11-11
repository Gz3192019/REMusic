# v0.10.14 · 主题色独立 / 顶栏渐隐 / 胶囊重做 / 网络歌单与空间音效

版本号 `0.10.13+24` → `0.10.14+25`，产物
`dist/REmusic-0.10.14-arm64-release.apk`（arm64 单 ABI，29,308,841 B / 28.0 MB）。
sha256 `764c17cf1335ad4e202fa7a9071c18cfb88ed605bb73287ae38c8b0cb925d109`
（`dist/REmusic-0.10.14-arm64-release.apk.sha256`）。

这一版按 7 条反馈逐条改，并把最早那份策略表（真悬浮胶囊 / 固定顶栏 /
网络歌单 / 底栏圆角 / 外观选项 / 空间音效）里剩下的两项补完。

---

## 1 主题色与明暗彻底解耦，且染色全局

原来强调色只染按钮和选中态，背景、卡片、文字永远是写死的中性灰；
设置页又把「明暗」和「强调色来源」挤在同一个分组里，看起来像二选一。

- `themeModeProvider`（KV `theme_mode`）与 `accentSettingsProvider`
  （KV `accent_mode` / `accent_preset` / `accent_image_seed` / `accent_tint`）
  现在完全正交：读写互不干扰，切深浅不重置主题色，改主题色不动深浅。
  设置页拆成「明暗模式」和「主题色」两个独立分组。
- 新增**背景染色**：`_tintNeutral()` 借强调色色相，给 `bg` / `bgElevated` /
  `surface` / `surfaceHigh` / `hairline` / `text*` 分别按权重染色。
  深色底抬一档亮度、浅色底压一档，保证肉眼可见又不破坏文字对比度。
- 新增「背景染色」滑杆（0~100%，默认 55%）+ 即时预览卡片；
  0% 就是原来的纯中性色，100% 整屏带主题色相。
- 新增第四种取色来源「系统壁纸」：原生侧读 Android `WallpaperColors`
  主色（8.1+），一次取样后写进主题色；换壁纸点一次「重新读取」即可。
  不引入 `dynamic_color`（离线依赖不可用），纯 MethodChannel 实现。

## 2 顶栏不再有一条硬线

`CollapsingHeader` 去掉 `Border(bottom: ...)`，改为：
`ShaderMask(dstIn)` 把毛玻璃层由上到下羽化成透明，配合
`LinearGradient` 背景色（0.90α → 0.82α → 0.30α → 0），
内容滚进顶栏是渐隐而不是被一条线切断 —— 小米设置页的观感。

## 3 循环与随机互斥

抽出纯 Dart 状态机 `PlayModeState`：切到任意循环档（列表/单曲）自动关随机，
开随机自动把循环退回顺序。`cycleRepeat` / `toggleShuffle` 以及从通知栏、
蓝牙下发的 `setRepeatMode` / `setShuffleMode` 全走同一条路径，
不会出现「界面互斥、系统按键却能同时打开」。播放页两个按钮又做了一层
兜底显示，避免异步流错位时两个图标同时亮。

## 4 / 6 悬浮胶囊：上一首、半透明玻璃、封面旋转

- 补齐「上一首」按钮（原来只有播放/下一首）。
- 玻璃层重做：背景掺 10% 主题色、左上→右下渐变、24σ 模糊、
  顶部高光线、极淡白色描边、主题色柔光 + 深色投影；播放键改成实心主题色圆钮。
- 圆形封面在播放时 18 秒一圈匀速旋转，暂停即停在当前角度。
  手势只在顶栏/封面各自区域，不与换歌手势抢。

## 5 返回动画 / 手势预返回

- Android `enableOnBackInvokedCallback="true"` +
  `PredictiveBackPageTransitionsBuilder`：侧边返回手势时上一页跟手露出。
- 播放页额外加顶栏下拉收起：整页跟手位移 + 淡出，松手超过阈值才 pop，
  否则带缓动回弹；不与封面区「上下滑换歌」冲突。

## 7 补全策略表

### 网络歌单（新增）

- `data/source/chart_provider.dart`：`ChartSource` 可插拔接口 + 两个实现。
  - 内置 `LxChartSource`：洛雪 5 平台公开搜索聚合出
    「猜你喜欢 / 每日热歌 / 每日三十首」。猜你喜欢用本地播放次数 + 收藏
    统计出的常听歌手；每日三十首按日期确定性换一组歌手，同一天不变。
  - `RemoteJsonChartSource`：自定义 JSON 榜单 URL，支持 `{id}` 占位符与
    宽容字段归一。没爬各平台榜单页 —— 反爬/cookie/字段变动不适合当主数据源。
- `ChartRepository`：按天缓存到应用私有目录，同日再进不联网；断网回退
  最近一次缓存；刷新强制重拉；一键清缓存。
- `feature/charts/charts_page.dart`：三个榜单 Tab、折叠顶栏、
  「播放全部」（4 路并发取流，最多 12 首）、「下载前十首」、
  单曲播放/下载（下载进 `Music/remusic` 并入库）。
- 首页新增「网络歌单」入口卡片。

### 空间音效（新增）

- 原生侧 `MainActivity.kt` 挂 MethodChannel `com.remusic/platform`：
  `AudioEffect.Virtualizer`（双耳虚拟环绕）+ `PresetReverb`（环境混响），
  作用在全局输出 session 0，声明 `MODIFY_AUDIO_SETTINGS` 即可，
  不需要杜比 / DTS 解码授权。先用 `AudioEffect.queryEffects()` 探测能力，
  不支持的机型开关置灰说明而不是静默失败。
- 音效面板把原来那段「第三方 App 做不到」的说明换成真控件：
  开关、5 个声场预设（耳机宽声场 / 影院 / 音乐厅 / 小房间 / 板式混响）、
  0~1000 强度滑杆；设置页也加了入口与当前状态。
- 设置持久化到 KV，进 App 时自动重新挂上上次开启的效果，
  关闭开关会 `release()` 释放原生效果。

### 策略表逐项状态

| 表里的项 | 状态 |
|---|---|
| 真悬浮胶囊（页面内版） | 完成：脱离底栏、可拖动贴边、滚动收起、上一首、旋转封面、半透明玻璃 |
| 跨 App 全局悬浮窗 | **未做**：要 `SYSTEM_ALERT_WINDOW` + 前台服务 + 原生 WindowManager + 独立 Flutter engine，Android 14+ 限制多、耗电；策略表本身也建议先交付页面内版 |
| 固定顶栏 / 折叠大标题 / 毛玻璃 | 完成，这一版把底边硬线改成羽化渐变 |
| 网络歌单 | 完成（可插拔 provider + 榜单页 + 缓存 + 入队/下载），数据源用稳定搜索接口而非爬榜单 |
| 底栏圆角 | v0.10.12 已完成 |
| 外观选项 | 完成（色板 / 封面 / 图片 Monet / 系统壁纸 + 背景染色强度）；系统壁纸是一次取样，换壁纸需点「重新读取」 |
| 空间音效 | 完成（Virtualizer + PresetReverb + 预设 + 强度）；真机 A/B 听感未验证 |

---

## 验证

| 项 | 结果 |
|---|---|
| `flutter analyze`（app） | No issues found |
| `dart analyze`（media_unlock） | No issues found |
| `flutter test --no-test-assets --no-pub`（app，按既有口径排除 QuickJS 桌面用例） | **116 项全绿**（新增 24 项） |
| `dart test`（media_unlock） | 49 项全绿 |
| 预览图 | `app/preview/home-dark.png` / `home-light.png` / `player-dark.png` 重出，顶栏无硬线、背景带色相、播放页无溢出 |
| Android 原生编译 | `assembleRelease` 通过（Kotlin `MainActivity` 含 MethodChannel） |

app 全量另有 13 项 `lx_builtin_sources_test.dart` 因桌面端缺
`quickjs_c_bridge_plugin.dll` 失败，是既有环境问题，按既有口径排除。

## 改动文件（节选）

新增：`data/platform/remusic_platform.dart`、`data/source/chart_provider.dart`、
`feature/charts/charts_page.dart`、`feature/settings/spatial_settings.dart`、
`test/play_mode_test.dart`、`test/accent_tint_test.dart`、
`test/chart_provider_test.dart`、`test/spatial_settings_test.dart`。
修改：`app/theme.dart`、`app/router.dart`、`core/design/tokens.dart`、
`core/widgets/collapsing_header.dart`、`data/player/playback_service.dart`、
`data/source/music_item.dart`、`feature/player/{mini_player,player_page,cover_panel,audio_effects,accent_provider}.dart`、
`feature/settings/{accent_settings,settings_page}.dart`、
`feature/library/home_page.dart`、`android/.../MainActivity.kt`、
`android/.../AndroidManifest.xml`、`pubspec.yaml`、本文档。

四件套（MODIFIED / DIFF / VERIFICATION / ROLLBACK）在
`.tmp/baseline-20261111-ui2/`。未推送 GitHub。
