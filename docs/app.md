# REMusic App

Flutter 外壳。M0 完成「音乐解锁」页，M1 完成「音乐库」（导入 / 搜索 / 排序 / 详情），
M2 完成播放器（后台播放 / 通知栏 / 队列 / 收藏 / 断点续播），
M3 完成第一版界面（墨色底 + 暖金强调，深浅双主题），
M4 把界面整个推倒重做：沉浸封面 + 动态取色、首页卡片流与专辑网格、
播放页左右切封面/歌词且上下滑换歌、封面与歌词管线、四类状态与动效。

## 跑起来

工具都在 `worktool/`，不在项目里。开一个 Git Bash，先加载环境：

```bash
cd D:/Github/workhome/REmusic
source scripts/env.sh
export PATH="$PWD/.scratch/bin:$PATH"   # 用 wrapper 版 flutter，见下方说明
cd app
flutter test                # 业务层单测，不需要真机
flutter build apk --debug   # 产物 build/app/outputs/flutter-apk/app-debug.apk
```

平台工程（`android/` `ios/`）已生成，包名 `com.remusic.remusic`。

## 这台机器上的坑（换机时可跳过）

这套 Flutter 是 zip 解压到 `worktool/` 的，遇到一串非典型问题，都已在 `scripts/env.sh`、`scripts/flutter` 和 `app/android/gradle.properties` 里绕开：

1. **中文路径会废掉 shader 编译**
   `impellerc` 用 ANSI API 处理路径，`开发环境/` 这层中文被编成乱码，
   报 `'#include' : Included file not found. for header name: flutter/runtime_effect.glsl`。
   → 已建 junction `D:/Github/worktool/flutter-sdk` 指向真实 SDK，全程走 ASCII 路径。

2. **PATH 里第一个 git 启动被拒**
   Dart 的 `CreateProcess` 打开 WorkBuddy 自带的 PortableGit 返回「拒绝访问」，
   `flutter_tools` 一启动就死在 `git log`，表现为反复重建快照。
   → 把 `worktool/开发环境/PortableGit` 前置到 PATH。

3. **代理劫持 localhost 的 WebSocket**
   宿主设了 `http_proxy=http://127.0.0.1:13264`，`flutter_tester` 连本机端口也走代理，
   报 `Invalid WebSocket upgrade request`。
   → `NO_PROXY=localhost,127.0.0.1,::1`。

4. **JVM 进程在 `C:\Users\itgua` 下建 `*.lock` 全被拒**
   从 `native-platform.dll.lock`、`registry.bin.lock`、`debug.keystore.lock`
   一路撞过来，表现形式各不相同（native 库加载失败、daemon 起不来、签名校验失败）。
   → `GRADLE_USER_HOME`、`TMP/TEMP`、`ANDROID_USER_HOME` 全部搬到项目内。
   注意**只设 `ANDROID_USER_HOME`**，再设旧的 `ANDROID_SDK_HOME` 会多拼一层 `.android`，
   AGP 直接报 `Could not create AndroidLocationsBuildService`。

5. **Gradle 下载撞代理证书**
   `PKIX path building failed`。`dl.google.com` 和 Maven Central 直连都通，
   构建时清掉 `http_proxy` 等变量即可；Gradle wrapper 本身也改成了本地包。

6. **Kotlin 守护进程写 tsmarker 被拒**
   `AccessDeniedException: AppData\Local\kotlin\daemon\*.tmp`
   → `kotlin.compiler.execution.strategy=in-process`，不走独立守护进程。

另外 `flutter.bat` 每次启动都会比对 `flutter_tools.stamp` 与 HEAD，不一致就重建快照。
这个 SDK 的 mtime 全丢了，永远不一致 —— 我前期就是这样积出了 **483 个 `.old` 备份、20 GB**（已清）。
`scripts/flutter` 直接调用已编译好的 `flutter_tools.snapshot`，跳过这个检查，**不要再用 `flutter.bat`**。

## 目录

| 路径 | 职责 |
|---|---|
| `lib/app/` | 根 Widget、路由（ShellRoute + 底部导航）、主题 |
| `lib/core/` | 纯函数与工具（格式化、路径归一化），不依赖业务 |
| `lib/data/db/` | Drift 表结构、迁移、查询（`tracks` / `music_folders` / `player_sessions`） |
| `lib/data/library/` | 目录扫描（独立 isolate）、标签探测、导入编排、目录选择与权限 |
| `lib/data/player/` | 播放引擎（just_audio + audio_service）、媒体条目映射、启动引导 |
| `lib/data/providers.dart` | 数据库与仓储的 provider（音乐库和播放器共用） |
| `lib/data/unlock/` | 扫描目录、调度解密、回报进度。**唯一直接依赖 `media_unlock` 的地方** |
| `lib/feature/library/` | 音乐库页、导入控制器、曲目详情面板 |
| `lib/feature/player/` | 迷你播放条、全屏播放页、队列、播放控制器 |
| `lib/feature/unlock/` | 解密页与状态控制器 |
| `lib/core/widgets/` | 跨页面复用的纯展示组件（`TrackCover` / `EmptyState` / `SegmentedFilters` / `Pressable`） |
| `test/support/` | 合成音频样本（ID3 / FLAC），给探测层测试用 |

分层约定：`packages/media_unlock` 不认识 Flutter；`data/` 不认识 Widget（`TrackDraft` 刻意不依赖 drift）；`feature/` 不碰文件系统。

## 音乐库（M1）

### 数据模型

`tracks` 表主键是**文件路径**（本地音乐的身份就是路径，天然去重）：

- 标签：`title` / `artist` / `album` / `albumArtist` / `genre` / `trackNumber` / `discNumber` / `year`
- 播放相关：`durationMs` / `bitrate` / `sampleRate` / `codec` / `sizeBytes`
- 库管理：`folder`（所在目录）、`missing`（文件已消失，不删记录）、`addedAt`（首次入库，重复扫描不覆盖）、`fileModifiedAt`
- 搜索：`searchKey` 一列存「标题 + 艺术家 + 专辑 + 文件名」的小写拼接，单列 `LIKE` 比三列 `OR` 快，也不必上 FTS5
- 索引：`artist` / `album` / `added_at` / `folder`

### 自动扫描（M1.5）

打开「音乐库」就自动同步一次，不需要先点任何按钮：

1. 申请权限（`READ_MEDIA_AUDIO`；加密文件还需要 `MANAGE_EXTERNAL_STORAGE`）
2. 扫描计划 = 数据库里已保存的目录 ∪ 本机存在的默认音乐目录
   （`Music` / `Download` / `qqmusic` / `kgmusic` / `cloudmusic` / `MIUI/music` …，见 `scan_targets.dart`）
3. 被父目录覆盖的子目录会被去掉，避免同一批文件解析两遍
4. 逐个目录扫描；页面顶部横幅显示「第 x/y 个目录 + 进度 + 新增/更新/未变/需密钥」

**增量**：每个文件比对「大小 + 修改时间(秒)」，没变就跳过解析 —— 第二次进入 App 基本是秒开。
指纹在库里：普通曲目用自身路径，加密文件用**加密文件**的路径（见 `KnownFile`）。

### 加密文件自动解锁（M1.5）

扫描时不再区分明文和加密：扩展名落在 `allUnlockExtensions`（mflac/mgg/qmcflac/ncm/kgm/vpr/xm…）
里的文件会先解密到 `<应用支持目录>/unlocked/`，再当普通曲目入库。

- 缓存文件名 = `FNV-1a64(原路径|大小|修改时间)` + 音频扩展名 → 原文件一变就自然失效，不需要版本号
- 库里的记录带 `source='unlocked'` + `origin_path/origin_size/origin_mtime_sec`
- 原文件删掉：记录标 `missing`；下次扫描时连记录带缓存一起回收（普通曲目只标 missing 不删）
- 缺密钥的文件（QQ 新版 STag / MusicEx）报「需密钥 N」，不算失败
- 缓存目录里只清「16 位十六进制 + 音频扩展名」且不再被引用的文件，别的东西一个都不碰

## 界面（M4 · 重做）

第三版的界面是「墨色底 + 单一暖金」的克制路线。第四版按「沉浸封面 + 动态取色」
重做：**整屏配色跟着当前播放曲目的封面走**，换一首歌，强调色、背景光晕、
卡片选中态全部一起过渡（`AnimatedTheme` 平滑插值）。

### 视觉

- **底色近乎纯墨** `#07080A`，卡片只亮一档；分层用发丝线不用阴影（深色下阴影看不见）
- **强调色 = 封面主色**：解析内嵌封面 → 缩到 32×32 → 按色相桶加权投票 → 落库；
  没有封面的歌用路径哈希选 8 个备选色之一，同一首歌永远同一个色
- 浅色主题是暖纸底 `#F7F5F1`，不是纯白
- 正文不小于 15px，标题靠字重拉开层次，数字用等宽字形（时长/进度不抖）
- 动效四档时长 + 三条曲线，全站统一；换歌、入场、按压、进度、歌词高亮、
  队列弹层、底栏指示条都有对应动效

### 结构

- **底部 3 Tab**：音乐库 / 文件夹 / 设置，加常驻迷你播放条（圆角浮卡 + 底部 2px 进度线）
- **首页**：问候 + 大标题 + 统计 → 「继续听」横向卡片流（无播放记录时退化为「最近添加」）
  → 专辑网格（2 列，按曲目数排序）→ 「全部歌曲」入口
- **全部歌曲**：紧凑列表 + 三段筛选（全部/收藏/最近）+ 5 种排序 + 长按菜单
- **专辑 / 文件夹详情**：大封面 + 视差头 + 播放全部 / 随机
- **播放页**：左右滑动切「封面 / 歌词」；封面页上下滑动换歌（跟手位移、松手回弹或翻页，
  中点换歌、纯函数算位移，无双控制器同步问题）；封面模糊铺底 + 强调色光晕；
  进度条可拖（拖动态出时间气泡、松手才 seek）；队列弹层、收藏动效
- **歌词**：同目录 `.lrc` 优先，其次内嵌歌词；支持时间轴、双语行、`[offset:]`；
  逐行高亮 + 自动居中滚动（固定行高累计偏移，精确不估算）；点行跳转
- **设置**：主题模式（跟随系统/深/浅）、目录管理、权限状态、缓存占用与清理、关于

### 状态

每个界面都有四类状态，不是只画「有数据」的样子：

- 空态：分「没导入 / 搜不到 / 没收藏 / 没播放记录 / 没歌词」，各带可执行的下一步
- 加载：骨架屏（与真实内容同尺寸，加载完成不跳）
- 错误：顶部可关闭提示条（权限缺失 / 扫描失败 / 播放异常），不中断使用
- 无封面：派生色渐变 + 首字（不是灰方块）

### 离线看界面

```bash
cd app
UI_PREVIEW=1 flutter test test/ui_preview_test.dart   # 出 home-dark/light、player-dark PNG
flutter test test/ui_layout_test.dart                 # 360/393/430 三档尺寸不溢出
```

字体用系统的等线（`ui.loadFontFromList`）；图标仍是方块（测试环境无 Material Icons），
真机正常。

## 界面（M3，已被 M4 取代）

### 设计系统

`lib/app/theme.dart` 一个文件搞定：`ColorScheme` + 字号阶梯 + 各组件主题 + 一个
`AppTokens` 主题扩展（背景/卡片/发丝线/次级文字/金色淡底）。

- **墨色底 + 单一暖金强调**：这个 App 的主界面是一条条歌名，背景一花就跟文字抢注意力；
  只有「正在播放」和主动作用金色，其余全是灰阶
- **用发丝线而不是阴影分层**：深色下的阴影几乎看不见，反而会把界面弄脏
- **正文不小于 15px**，标题字重拉开层次，大标题收字距
- 深浅两套主题共用同一套 token，组件里只写 `context.tokens.xxx`，不写死颜色
- `context.tokens` 在拿不到扩展时会按亮度回退到内置调色板 —— 页面被别的
  `MaterialApp` 包住（测试、预览）也不会崩

### 四个界面

| 界面 | 组成 |
|---|---|
| 音乐库 | 大标题 + 统计、搜索框、分段筛选（全部/收藏/最近）、可点排序标签、当前曲目高亮、长按菜单 |
| 播放页 | 封面派生色背景渐变、大封面（Hero 过渡）、进度拖动、随机/循环、队列弹层、收藏 |
| 迷你播放条 | 圆角卡片 + 72×40 封面 + 播放/下一首 + 底部细进度线，点开播放页 |
| 解锁 | 输入卡片、结果统计标签、逐文件状态行、底部主按钮 |

### 怎么在没有真机的情况下看界面

`test/ui_preview_test.dart` 会把页面渲染成 PNG 存到 `app/preview/`：

```bash
cd app
UI_PREVIEW=1 flutter test test/ui_preview_test.dart   # 出图：library-dark/light、home-dark、player-dark
flutter test test/ui_layout_test.dart                 # 只有断言：360×640 / 393×852 / 430×932 三档不溢出
```

出图走 `RenderRepaintBoundary.toImage()`，必须放在 `tester.runAsync()` 里
（放在 fake async 里会一直等不到光栅化，表现是测试挂几分钟最后超时）。
测试环境默认字体是全方块，预览里会临时加载系统的 `Deng.ttf` 当默认字体；
图标仍然显示成方块 —— 那是测试字体里没有 Material Icons，真机上正常。

## 播放器（M2）

### 分层

```
界面（feature/player）
   ↓ 只调命令、只读 StreamProvider
PlayerController   记录播放次数、保存断点、启动恢复
   ↓
PlaybackService extends BaseAudioHandler（通知栏 / 锁屏 / 耳机 / 蓝牙都走它）
   ↓
just_audio + audio_session
```

所有播放控制**必须**写在 `PlaybackService` 里：从通知栏点的「下一首」和界面点的
「下一首」走的是同一份代码，行为不会分叉。

### 队列

点列表里任意一首 → 整个**当前可见列表**成为队列，从这首开始播。
所以「当前播放队列」和「用户看到的那一屏」永远一致，不会出现「播着播着跳到看不见的歌」。

- 随机播放用 just_audio 内建的 shuffle order：自动播下一首、通知栏下一首都遵守同一份随机顺序
- 上一首：播了 3 秒以上先回开头（防误触），3 秒内才真的切上一首
- 顺序播放且到最后一首：停在结尾并把位置归零，不会静默回到第一首

### 记录与断点

- 真的开始出声才计一次播放（`play_count + 1`、`last_played_at = now`），只加载不播不算
- 播放中每 5 秒、以及每次暂停/切歌，把「队列 + 当前曲目 + 位置」写进 `player_sessions`（单行 JSON）
- 队列最多存 500 首（当前曲目往后），避免几千首的 JSON 每 5 秒重写一次
- 冷启动时还原队列与位置但不自动播放；库里已经没有的曲目自动跳过，队列顺势收缩

### 收藏与筛选

`tracks.favorite` / `favorite_at` / `play_count` / `last_played_at` 四列是**用户数据**。
扫描写库用的是 `insertOrReplace`（整行覆盖），所以 `_draftToCompanion` 会把旧行里这四列
原样搬回去 —— 否则重新扫描一次收藏就全没了。有专门的单测盯着这条。

列表上方三个筛选：全部 / 收藏 / 最近播放（固定按最后播放时间倒序，不跟随排序菜单）。

### 后台播放

- `AndroidManifest.xml`：`WAKE_LOCK` / `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_MEDIA_PLAYBACK`
  + `AudioService`（`foregroundServiceType="mediaPlayback"`）+ `MediaButtonReceiver`
- `MainActivity` 继承 `AudioServiceActivity`，复用同一个 FlutterEngine（否则通知栏点进来会起第二个播放器）
- `androidStopForegroundOnPause: false`：暂停时不降级前台服务，避开 Android 12+ 从通知栏恢复播放时的
  `ForegroundServiceStartNotAllowedException`
- 拔耳机 / 蓝牙断开自动暂停；来电等打断交给 just_audio 的 interruption 处理

### 联网补齐（v0.7.0）

本地查不到封面/歌词时，按「歌名 + 艺术家」调 QQ 音乐的公开接口补齐（借鉴 Gzmusic）：

- `data/art/net_art_source.dart`：`search(title, artist)` 拿 songmid/albummid →
  `fetchCoverBytes`（三档 CDN 兜底）/ `fetchLyric`（base64 LRC）
- 封面：`CoverRepository` 加 `netArtEnabled` 回调，coverState=1 且 title 非空时联网，
  下载到原缓存目录并落库 coverState=2；失败不重写 coverState，下次还试
- 歌词：`LyricsRepository` 加 `lookupTrack` 回调按路径回库查 title/artist，
  联网 LRC 缓存到 `lyrics/net_<hash>.lrc`；翻译 LRC 按时间戳合并成双语
- 开关存 Prefs（`net_art` / `net_lyric`），每次取最新值，关掉下一首立刻不联网

### 播放周边（v0.7.0）

- **速度**：`PlaybackService.setSpeed` + `speedStream`，六档
- **睡眠定时**：`PlayerController.startSleepTimer/cancelSleepTimer`，到点 `pause`
- **队列移除**：`PlaybackService.removeAt` 用 just_audio 的 `removeAudioSourceAt`
  （0.10.6 没有 `removeQueueItemAt`），删当前曲目先 seekToNext/Previous
- **从库中删除**：`LibraryRepository.deleteTrack` 只删记录不动文件
  （unlocked 副本连文件删），删除前若正在播这首先 next

### 音效（v0.8.0）

基于 just_audio 的 `AudioPipeline` + `setPitch`：

- **淡入淡出**：`PlaybackService` 里用「定时逼近音量」实现（just_audio 无内置 fade），
  播放从 0 淡入、暂停先淡到 0 再 pause；`_fadeSeq` 代数计数让连续点按时旧 fade 作废
- **音调**：`setPitch`（0.5~2.0x）
- **均衡器 / 响度增强**：`AudioPipeline(androidAudioEffects: [AndroidEqualizer(), AndroidLoudnessEnhancer()])`
  注入 `AudioPlayer` 构造；均衡器频段异步读取（真机才 ready，桌面超时返回 null）
- UI：`feature/player/audio_effects.dart`（DraggableScrollableSheet），入口在播放页右上
  调音图标 + 设置 → 播放

### 在线音乐源（v0.8.0 · M2.5）

MusicFree 协议插件 + QuickJS 沙箱：

- **市场**：`data/source/plugin_market.dart` 拉 `maotoumao/MusicFreePlugins` 的 `plugins.json`
  （GitHub raw + gitee 镜像双源）；`plugin_repository.dart` 下载 / 安装 / 开关，JS 存
  应用缓存 `plugins/<name>.js`，元数据存 Drift `plugins` 表（schema v5）
- **沙箱**：`data/source/js_sandbox.dart` 用 `quickjs_engine`（fork flutter_js、QuickJS-NG 2026），
  CommonJS shim（注入 module/exports）+ `evaluate` → `handlePromise`（drain 微任务等 resolve）；
  单插件独立 runtime + 15s 超时
- **音源**：`data/source/plugin_source.dart` 聚合启用插件，search / getMediaUrl / getLyric
- **在线播放**：`mediaItemOfOnline` 把播放 URL 当 MediaItem.id；`PlaybackService._audioSourceOf`
  按 id 前缀 `http(s)` 路由到 `AudioSource.uri`，否则 `AudioSource.file`
- UI：`feature/source/{plugin_market_page,source_search_page}.dart`

### 洛雪音源（v0.9.0）

洛雪（LX Music）的音源拆成两层，本版完整移植：

- **搜索（内置五平台，纯 Dart）**：`data/source/lx_searchers.dart`。洛雪脚本本身不含搜索，
  搜索是内置源在 App 侧实现的；这里把网易云 / QQ / 酷我 / 酷狗 / 咪咕五个公开搜索接口
  移植成 Dart（全部明文 GET、无加密）。酷我的 `r.s` 返回单引号字面量，用状态机转标准 JSON。
  取流所需字段（tx 的 songmid/strMediaMid、mg 的 copyrightId）随结果存进 `OnlineMusicItem.raw`。
- **取流（洛雪脚本沙箱）**：`data/source/lx_sandbox.dart` 用 QuickJS 跑用户导入的洛雪脚本，
  注入完整 `globalThis.lx`：事件机制（on/send）、回调式 `request`（Dart `HttpClient`）、
  `utils.crypto`（MD5/AES/RSA，`lx_crypto.dart` 用 `crypto`+`pointycastle` 实现）、
  `utils.zlib`（inflate/deflate）、`utils.buffer`。Dart 闭包通过 `setToGlobalObject` 注入，
  `Uint8List` ↔ `ArrayBuffer` 双向自动转换。
- **整合**：`data/source/lx_source.dart` 统一入口（搜索走 Dart，取流走沙箱），脚本存
  `支持目录/lx_source/source.js`；`feature/source/lx_source_page.dart` 提供脚本导入 + 聚合搜索 UI。
- 搜索与取流解耦：没导入脚本也能搜（只差播放），导入脚本后补上取流。

### 导入流程

`LibraryRepository.importFolder()` 是一条 `Stream<ImportProgress>`：

1. 读该目录已有记录的 `路径 → 首次入库时间`（用于保留 `addedAt`）；
2. `LibraryScanner` 在**独立 isolate** 里遍历目录 + 逐个读标签，边扫边回传 `ScanFound`；
3. 每 128 首批量 `insertOrReplace` 写库；`addedAt` 用第 1 步取到的旧值；
4. 扫描结束，把「本次没见到」的路径标 `missing`（不删记录）；
5. 进度回调节流（每 40 个文件或 150 ms 一次），避免每个文件一次 `setState` 拖死列表。

### 标签读取

用 `audio_metadata_reader`：按**文件头**嗅探容器（`ID3` / `fLaC` / `ftyp` / `OggS` / `RIFF`），
只 seek 读头部块，不把整个文件读进内存，也不解码音频。
读失败不算失败 —— 标题回退到文件名，`艺术家 - 标题` 形式的文件名会拆开当标签用。

收录的扩展名：`mp3 flac m4a m4b aac ogg oga opus wav ape wv aif aiff`（按扩展名筛，因为遍历几万文件的目录时逐文件嗅探太慢）。

### Android 权限

- `READ_MEDIA_AUDIO`（Android 13+）/ `READ_EXTERNAL_STORAGE`（≤12，`maxSdkVersion=32`）
- `MANAGE_EXTERNAL_STORAGE`：加密文件的 mime 不是 `audio/*`，只有它能按路径直读
- 播放相关：`WAKE_LOCK` / `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_MEDIA_PLAYBACK`
- 进页面不申请，点「添加音乐目录」时才申请；拒绝会提示去系统设置，并保留「手动输入路径」兜底
- 目录选择用 `file_picker` 的 `getDirectoryPath()`；部分机型 SAF 解析不出真实路径，同样回落到手输

## 现状

**M0 · 解锁**

- ✅ 扫描目录 → 批量解密 → 落盘 → 进度回报
- ✅ 解密在独立 isolate 跑，不卡 UI

**M4.1 · 联网补齐 + 播放周边（v0.7.0）**

- ✅ 修底栏切换溢出（tab 页不再自带 bottomNavigationBar）
- ✅ 联网补齐封面/歌词（QQ 音乐公开接口，三档 CDN 兜底，失败静默）
- ✅ 播放速度 6 档、睡眠定时、队列移除单曲、从库中删除

**M4 · 界面重做（沉浸封面 + 动态取色）**

- ✅ 整屏配色跟随当前播放曲目的封面主色，`AnimatedTheme` 平滑过渡
- ✅ 封面管线：内嵌图提取 → 主色量化 → 落库缓存（重扫不重算）
- ✅ 歌词管线：`.lrc` / 内嵌歌词、双语、偏移、逐行高亮 + 自动居中
- ✅ 首页卡片流 + 专辑网格；播放页左右切封面/歌词、上下滑换歌
- ✅ 四类状态（空/加载/错误/无封面）+ 全站动效
- ✅ 47 项测试全绿，三档尺寸不溢出，离线出图

**M3 · 界面（第一版）**

- ✅ 一套设计 token（墨色底 + 暖金、发丝线分层、字号阶梯），深浅双主题
- ✅ 音乐库 / 播放页 / 迷你播放条 / 解锁页四块界面全部重排
- ✅ 统一空态、筛选、标签、图标按钮等公共组件
- ✅ 三档屏幕尺寸的布局守门测试（360×640 / 393×852 / 430×932，防溢出）
- ✅ 离线出图工具：没有真机也能看到界面渲染结果

**M2 · 播放器**

- ✅ 后台播放，通知栏 / 锁屏 / 耳机按键 / 蓝牙控制（audio_service MediaSession）
- ✅ 迷你播放条 + 全屏播放页（进度拖动、上一首/下一首、随机、顺序/列表/单曲循环）
- ✅ 播放队列弹层，点任意一首直接跳过去
- ✅ 收藏 / 最近播放筛选，播放次数与最后播放时间入库
- ✅ 断点续播：冷启动接着上次的队列和位置（不自动播）
- ✅ 播放失败（文件被删/损坏）弹提示，不中断队列
- ✅ 40 项测试全绿

**M1.5 · 自动扫描 + 加密文件**

- ✅ 启动自动同步（默认目录 + 已保存目录），增量跳过未变文件
- ✅ 加密音乐自动解密入库（QQ 音乐 / 网易云 / 酷狗 / 喜马拉雅），字节级对拍官方样本
- ✅ 解密缓存自动回收、缺密钥单独计数
- ✅ 33 项测试全绿（数据层 / 加密链路 / 1000 首基准 / 页面冒烟）

**M1 · 音乐库**

- ✅ 底部导航（音乐库 / 解锁）
- ✅ 目录选择器 + 运行时权限申请，失败可手输路径
- ✅ 扫描入库（Drift / SQLite），重复导入不产生副本、保留首次入库时间
- ✅ 搜索（标题 / 艺术家 / 专辑 / 文件名，忽略大小写）、5 种排序
- ✅ 曲目详情（编码 / 码率 / 采样率 / 大小 / 路径）
- ✅ 目录管理（移除只删记录，不动文件）、下拉重新扫描、文件消失自动标 `missing`
- ✅ `flutter analyze` 零告警，`flutter test` 21 → 24 项通过
- ✅ **1000 首导入 311 ms**（验收线 30 s；样本是合成的最小 FLAC，真实大文件会更慢，但只读头部块）

**未做**

- ⬜ 歌单（自建列表）；收藏和播放历史已用 `tracks` 上的字段实现
- ✅ 倍速 / 定时关闭（v0.7.0 已做：6 档速度 + 睡眠定时）
- ✅ 均衡器 / 音效（v0.8.0 已做：AudioPipeline + setPitch）
- ✅ 插件音源（v0.8.0 已做：QuickJS 沙箱 + MusicFree 协议 + 插件市场）
- ✅ 洛雪音源（v0.9.0 已做：内置五平台搜索 + 自定义源脚本取流的 globalThis.lx 沙箱桥）
- ✅ 播放页封面图（M4 已做：内嵌封面提取 + 主色量化 + 磁盘缓存）
- ✅ 歌词在线获取（v0.7.0 已做：QQ 音乐接口）
- ⬜ 页面级 widget 测试（drift 流 + 文件 IO 在 fake async 下推不动，只保留了冒烟测试）
- ⬜ 真机实测（本机没有连设备，只有构建产物与桌面端测试）

