# REMusic · 移动端音乐 App 方案规划

> v0.5 · 2026-11-02 · 定位：**纯自用、不开源、不商用**
> 状态：解密核心已按格式分目录（36 项测试通过）；Flutter 骨架开工中。

---

## 0. 定稿结论

| 项 | 结论 |
|---|---|
| 形态 | 空壳播放器 + 本地加密音乐解密 + 插件化在线音源 |
| 技术栈 | **Flutter**（先 Android，代码保持跨端） |
| 播放内核 | `just_audio` + `audio_service` + `audio_session` |
| 插件运行 | QuickJS 沙箱（`flutter_js`），兼容 MusicFree 插件协议 |
| 解密模块 | **纯 Dart 自研，已完成**（`packages/qmc_unlock`，四平台五格式） |
| 数据库 | Drift / SQLite |
| 分发 | 自己装 APK / 自签 iOS，**不上架、不开源** |

**开发顺序已定：先核心后壳。** 解密引擎是唯一有算法风险的模块，且能脱离 Flutter 独立验证 —— 先把它做完（已完成），再搭 UI。UI 随时能改，算法错了要返工。

---

## 1. 新增需求：本地加密音乐解密

你提的"把 QQ 音乐下载的特殊文件转成能播的音频"，本质是 **QMC 解密**。这块已经落地，不是规划：

| 项 | 状态 |
|---|---|
| 代码 | `packages/qmc_unlock`（纯 Dart，零依赖，约 1900 行） |
| 测试 | **36 项全绿**；QMC 对官方 WASM、NCM/KGM 对 libtakiyasha 逐字节对拍 |
| 性能 | 30 MB 文件：KGM 108 ms / QMC 110 ms / AES-CBC 366 ms |
| 试用 | 带命令行工具，按文件头自动识别格式，现在就能跑你电脑里的全部加密音乐 |

### 支持的格式

| 平台 | 扩展名 | 能否离线解 |
|---|---|---|
| QQ 音乐 v1 静态密钥 | `.tkm` `.bkcmp3` `.bkcflac` `.bkcogg` 等 | ✅ 密钥写死在算法里 |
| QQ 音乐 v2 内嵌 EKey | `.mflac` `.mgg` `.mgg0` `.mgg1` `.mggl` `.qmcflac` `.qmcogg` `.qmc0` `.qmc2` `.qmc3` `.qmc4` `.qmc6` `.qmc8` | ✅ 密钥在文件尾部 |
| QQ 音乐 STag / PC MusicEx | 新版客户端下载 | ❌ 密钥不在文件里，需外部提供 |
| 网易云 | `.ncm` | ✅ AES-128-ECB + RC4 |
| 酷狗 | `.kgm` `.kgma` `.vpr` | ✅ 固定掩码表 + 文件内 key |
| 喜马拉雅 | `.xm` | ✅ 双段 AES |

输出**保持原始编码**（FLAC 还是 FLAC、OGG 还是 OGG），不做二次转码 —— 转 MP3 是有损的，除非你明确要，后面再加 ffmpeg 步骤。

### 三条技术要点（写错了就会解出噪声）

1. **0x7FFF 偏移边界**：QMC1 的密钥索引在偏移 ≤0x7FFF 时是 `pos % 128`，超过后要先把偏移对 0x7FFF 取模。写错这一处，前 32KB 能播、之后全是电流声 —— 这是最常见的翻车点。
2. **改造版 RC4**：状态长度不是 256，而是**密钥长度**；状态项是 u8 会溢出回绕；每 0x1400 字节重算一次跳过长度。
3. **双重 TEA 的 EKey**：新版 EKey 带 `QQMusic EncV2,Key:` 前缀，要先套两层 TEA 解，去掉尾部 NUL，再按 V1 解一次。

### 验证方式（不是"我觉得对"）

用官方 Rust/WASM 实现当 oracle：QMC 加解密是同一个异或运算，把它对明文跑一遍就得到合法样本，再用我的 Dart 实现解回来逐字节比对。

```
QMC  6 个样本 → 4 个解出且逐字节一致，2 个无密钥文件正确拒绝（NO_EMBEDDED_KEY + media_mid）
NCM  合成样本 → 用 libtakiyasha（第三方库）独立反解，逐字节一致
KGM  合成样本 → 用 libtakiyasha 的 KGMCryptoLegacy 独立反解，逐字节一致
XM   合成样本 → 仅 round-trip（没有可信的独立实现可对拍，标注为中等强度）
30 MB 大文件 → KGM 108 ms / QMC 110 ms / AES-CBC 366 ms
```

---

## 2. 为什么是 Flutter（选型依据）

| 你的选择 | 技术后果 |
|---|---|
| 本地 + 插件化多源 | 必须内嵌 JS 运行时，这是工期的 40% |
| 先 Android，架构留 iOS | Flutter 是对的选择：`flutter_js` 安卓走 QuickJS、iOS 走 JavaScriptCore，一套 Dart 跑双端 |
| 纯自用、不开源、不商用 | **AGPL 顾虑全部消失**：可以自由 fork MusicFree 跑在自己手机上，不受传染 |

既然不商用不开源，理论上最省力的是直接 fork MusicFree（28k star，3 天能跑）。但我仍然建议自研 Flutter，理由只有三条：

1. 你要加**解密模块**和**本地库**，这些在 MusicFree 里是插进去的异物，改起来比自己写还慢；
2. 它的 UI/技术债会绑死后续所有改动，而你只有一个人维护；
3. **单维护者、官方自称长期 beta** —— 把项目命脉挂在别人的业余时间上不划算。

---

## 3. 架构

```
┌──────────────────── UI（Flutter Widget）────────────────────┐
│ 音乐库 专辑 艺术家 歌单 搜索 播放页 歌词 解密 插件 设置       │
└───────────────────────────┬────────────────────────────────┘
              Riverpod 状态 │ go_router 导航
┌───────────────────────────┴────────────────────────────────┐
│ 领域层 Track / Album / Artist / Playlist / Queue / Lyric     │
└───────────────────────────┬────────────────────────────────┘
┌───────────────────────────┴────────────────────────────────┐
│ 数据层 统一接口 MusicSource                                  │
│ ┌─────────────┐ ┌──────────────┐ ┌──────────────┐          │
│ │ LocalSource │ │ PluginSource │ │ (M4) Subsonic│          │
│ │ MediaStore  │ │ QuickJS 沙箱  │ │ WebDAV       │          │
│ └─────────────┘ └──────────────┘ └──────────────┘          │
└───────────────────────────┬────────────────────────────────┘
┌───────────────────────────┴────────────────────────────────┐
│ 播放引擎（独立 Isolate）audio_service → just_audio           │
└───────────────────────────┬────────────────────────────────┘
                    Drift / SQLite
     ┌──────────────────────────────────────────┐
     │ 独立工具链 qmc_unlock（已完成，零依赖）   │
     │ 解密 → 真实格式嗅探 → 写入本地音乐库       │
     └──────────────────────────────────────────┘
```

解密模块刻意做成**不依赖 Flutter 的纯 Dart 包**：命令行能跑、单元测试能跑、将来直接当 path 依赖塞进 App。这是"先核心后壳"的直接收益 —— 现在就能用，不用等 UI。

---

## 4. 插件沙箱（下一个技术风险点）

MusicFree 插件 = 一个 CommonJS 模块，导出 `search` / `getMediaSource` / `getLyric` 等函数。App 只调度，插件取数据。

要提供的宿主能力（Shim）：

| 类别 | 内容 |
|---|---|
| 模块系统 | `module` / `exports` / `require` |
| 网络 | `fetch` / `XMLHttpRequest`（`flutter_js` 自带桥，无 CORS 限制） |
| 编码 | `btoa` / `atob` / `TextEncoder` / `TextDecoder` / `Buffer` / `crypto.getRandomValues` |
| URL | `URL` / `URLSearchParams` |
| 隔离 | 每插件独立 runtime、单次调用 15s 超时、内存上限 |

插件自身的 `axios / cheerio / crypto-js` 由插件 webpack 打包进产物，我们不管。

**验收硬指标**：拉官方示例插件的 `dist/*.js`，跑 `search → getMediaSource → getLyric`，核心方法通过率 ≥90%。达不到就换 `quickjs_engine`（QuickJS-NG 新版引擎）重测。

---

## 5. 数据模型

| 表 | 关键字段 |
|---|---|
| `track` | id, title, artist, album, duration_ms, source_id, source_key, cover_uri, bitrate, format, track_no, added_at, play_count, last_played_at, favorite |
| `album` / `artist` | id, name, cover_uri, year, track_count, source_id |
| `playlist` / `playlist_track` | id, name, cover_uri, is_system；playlist_id, track_id, position |
| `queue_item` | id, track_id, position（持久化队列，冷启动恢复） |
| `plugin` | id, platform, version, file_path, enabled, installed_at, src_url |
| `lyric` | track_id, source, lrc_raw, offset_ms |
| `play_history` | id, track_id, played_at, position_ms |

---

## 6. 里程碑（M0.5 已完成）

| 阶段 | 内容 | 验收 | 状态 |
|---|---|---|---|
| **M0.5 解密核心** | QMC 全容器 + NCM + KGM/VPR + XM、AES 基元、格式嗅探、CLI | 36 项测试全绿；三种格式交叉验证 | ✅ **完成** |
| **M0 骨架** | 环境打通 → 平台工程生成 → 解密页跑通 → APK 构建 | `flutter analyze` 零告警；`flutter test` 3 项通过；`app-debug.apk` 已产出（`dist/`） | ✅ **完成** |
| **M1 本地库** | 权限 → 扫描 → tag → 库/搜索/排序/详情（封面、专辑视图、播放队列顺延到 M2） | 1000 首导入 <30s | ✅ **完成**（实测 311 ms） |
| **M1.5 自动扫描 + 加密入库** | 启动自动同步（默认目录 + 已保存目录）、增量跳过未变文件、加密音乐自动解密入库、缓存回收 | 加密样本字节级对拍通过；增量二次扫描秒回 | ✅ **完成** |
| **M2 播放器** | just_audio/audio_service → 后台播放 → 队列/随机/循环 → 收藏与断点续播 | 通知栏/锁屏可控；冷启动恢复上次队列与位置 | ✅ **完成**（40 项测试全绿） |
| **M3 界面（第一版）** | 设计 token（墨色 + 暖金 / 发丝线 / 字号阶梯）→ 四块界面重排 → 公共组件 → 布局守门测试 | 三档屏幕不溢出；深浅主题一致 | ✅ **完成** |
| **M4 界面重做** | 沉浸封面 + 动态取色（封面主色量化落库）→ 首页卡片流 + 专辑网格 → 播放页左右切封面/歌词、上下滑换歌 → 封面/歌词管线 → 四类状态 + 全站动效 | 整屏配色随歌过渡；三档尺寸不溢出 | ✅ **完成**（47 测试） |
| **M2.5 插件沙箱** | QuickJS → shim → 插件管理 → 搜/播/词 | 官方插件通过率 ≥90% | 待办 |
| **M4 体验深化** | 歌词、封面图、动效打磨、缓存策略 | 歌词偏差 <200ms | 待办 |
| **M4 扩展** | iOS、Subsonic/WebDAV、NCM/KGM 解密 | 侧载可用 | 按需 |

**解密模块提前到 M0.5 的原因**：它是唯一可能"做不出来"的部分，其他都只是"做得慢不慢"。先消灭不确定性。

---

## 7. 目录结构

```
REmusic/
├─ packages/
│  └─ media_unlock/             ✅ 解密核心（纯 Dart，与 UI 无关）
│     ├─ lib/src/core/          aes / audio_type / result
│     ├─ lib/src/qmc/           constants / tea / ekey / cipher / footer / qmc_decryptor
│     ├─ lib/src/ncm/           ncm_decryptor
│     ├─ lib/src/kgm/           kgm_decryptor / kgm_tables
│     ├─ lib/src/xm/            xm_decryptor
│     ├─ lib/src/unlocker.dart  按文件头路由
│     ├─ bin/                   CLI 批处理
│     ├─ test/                  36 项测试 + 合成样本
│     └─ tool/                  向量生成、对拍脚本
├─ app/                         Flutter 主体（M0 起建）
│  ├─ lib/
│  │  ├─ main.dart
│  │  ├─ app/                   app / router（ShellRoute）/ shell（底部导航）/ theme
│  │  ├─ core/                  formatters / paths / widgets（共用展示组件）
│  │  ├─ data/
│  │  │  ├─ db/                 ✅ drift：tracks / music_folders / player_sessions + 查询
│  │  │  ├─ player/             ✅ PlaybackService（audio_service）/ 媒体条目映射
│  │  │  ├─ library/            ✅ 扫描 isolate / 标签探测 / 导入编排 / 目录选择
│  │  │  ├─ unlock/             ✅ unlock_service（封装 MediaUnlocker）
│  │  │  └─ source/             local / plugin（M2）
│  │  └─ feature/
│  │     ├─ library/            ✅ 音乐库页 + provider + 曲目详情
│  │     ├─ unlock/             ✅ 解密页 + 控制器
│  │     ├─ player/             ✅ 播放页 + 迷你条 + 队列 + 播放控制器
│  │     └─ settings/
│  └─ test/                     ✅ 47 项（含 1000 首导入基准、三档屏尺寸布局守门、UI 预览）+ 合成样本
│     └─ ui_preview_test.dart   🛠 UI_PREVIEW=1 时把界面渲染成 PNG（app/preview/）
└─ PLAN.md
```

**分层原则**：`packages/media_unlock` 不认识 Flutter，`app/lib/data/unlock` 只做"扫描目录 → 调库 → 回进度"，
`app/lib/feature/unlock` 只做 UI。换 UI 框架或做 CLI 都能复用中间那层。

---

## 8. 依赖清单（Flutter 端）

实际装上的（`app/pubspec.yaml` 为准）：

```yaml
dependencies:
  flutter_riverpod: ^2.6.1      # 状态
  go_router: ^14.6.0            # 路由（M1 起上了 ShellRoute）
  drift: ^2.35.3                # 本地库
  drift_flutter: ^0.3.1         # 打开数据库（跨 isolate 共享）
  audio_metadata_reader: ^1.8.1 # 标签 / 时长，按文件头嗅探、只读头部块
  file_picker: ^13.3.1          # 目录选择
  permission_handler: ^13.0.2   # READ_MEDIA_AUDIO
  just_audio: ^0.10.6           # 播放（ExoPlayer / AVPlayer）
  audio_service: ^0.18.19       # MediaSession：通知栏 / 锁屏 / 耳机按键
  audio_session: ^0.2.4         # 声明「音乐播放器」，处理打断/拔耳机
  path: ^1.9.1
  media_unlock: { path: packages/media_unlock }
dev_dependencies:
  drift_dev: ^2.35.2
  build_runner: ^2.17.1
  flutter_lints: ^5.0.0
```

M2.5 插件沙箱才引入：`flutter_js` / `dio` / `cached_network_image`。

**播放器接入的注意点**（踩过）：`MainActivity` 必须继承 `AudioServiceActivity`，
清单里要有 `AudioService`（`foregroundServiceType="mediaPlayback"`）和 `MediaButtonReceiver`；
`androidStopForegroundOnPause` 设成 false，否则 Android 12+ 从通知栏恢复播放会抛
`ForegroundServiceStartNotAllowedException`。

**桌面端跑数据库测试的注意点**：`sqlite3` 3.x 用 Dart native assets 现场编译 SQLite，
`flutter test` 在 Windows 上不需要额外 DLL，也别再写 `open.overrideFor(...)`（那个 API 已经没有了）。

---

## 9. 风险与对策

| 风险 | 影响 | 对策 |
|---|---|---|
| QuickJS 兼容性 | 部分插件跑不起来 | 先量化通过率；不达标切 `quickjs_engine` |
| 新版文件无内嵌密钥 | 解不开 | 已实现：明确报错 + 提示 media_mid；后续可接密钥库（`player_process_db`）或手动填 EKey |
| Android 14 前台服务 | 后台被杀 | manifest 声明 `mediaPlayback` + `POST_NOTIFICATIONS` |
| Android 13+ 媒体权限 | 扫不到本地歌 | `READ_MEDIA_AUDIO`，低版本回落 |
| 大库性能 | 5 万首卡顿 | Drift 分页 + 封面降采样 |
| 插件安全 | 插件是任意 JS | 独立 runtime、超时、安装前显示来源 |
| XM 未对真实文件验证 | 可能解不出 | 拿到真实 `.xm` 先跑一遍；算法已按公开实现还原，问题应出在 ID3 字段差异 |
| 酷狗 `.kgg` 未支持 | 新版文件解不开 | 需要 SQLCipher 密钥库，非算法问题，暂不做 |

---

## 10. 本机环境（实测）

按 `worktool/工具索引.md` 的规矩，外部工具统一归档在 `D:/Github/worktool/`，项目目录里不留。

| 项 | 位置 | 状态 |
|---|---|---|
| Flutter 3.47.9 | `worktool/开发环境/flutter-3.47.9` | ✅ |
| Dart SDK 3.13.7 | `worktool/开发环境/dart-sdk-3.13.7` | ✅ 纯 Dart 包单测用 |
| JDK 17 | `worktool/android-tools/jdk-17.0.2` | ✅ |
| Android SDK | `worktool/android-tools`（platforms 35/36/37、build-tools 34/35/36） | ✅ 含 adb |
| Node 22 / Python 3.13 / Git | 系统 | ✅ |
| 解密参考实现 | `worktool/逆向工具/音乐解密参考/` | ✅ 仅作测试 oracle |

> 之前 `.tools/` 里残留的 `flutter.zip` `dart-sdk.zip` 是安装包，删不删都行（已进 `.gitignore`）。

---

## 11. 明确不做

- 不内置任何在线音源（App 保持空壳）
- 不自研流媒体服务端（要就 docker 起 Navidrome）
- 不写音频解码器
- 不做账号/云同步
- 不上架、不开源（纯自用）

---

## 12. 下一步

解密核心已经能用了。接下来按顺序：

1. **你现在就能试**：`dart run bin/qmc_unlock.dart <你的音乐目录>` —— 四平台格式自动识别，先在真实文件上验证，有问题我按样本修；
2. **装环境**（Flutter + Android Studio + JDK17，约 6-8 GB）；
3. **M0 骨架**：`flutter create` + 后台播放跑通，出第一版能装的 APK；
4. **M1 本地库**：让解密后的歌自动进音乐库、能搜索、能播。
