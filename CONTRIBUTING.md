# REmusic 开发者接手与工程操作说明

> **给第一次打开本文件夹的程序员或 AI 助手**：这一份文件就是本工程的「接手地图」。
> 读完「目录地图」「核心架构与数据流」「构建与验收」「数据与代码修改禁区」「发版与文档流程」这五节，你就能独立改功能、修 Bug 并正确发版，不需要靠猜。
> 全程交流、注释与文档使用**中文**。

---

## 1. 项目是什么

- **名称**：REmusic（Remusic），Kotlin + Compose Multiplatform + miuix 编写的 Android 本地与在线音乐播放器。
- **设计目标**：深度对标小米澎湃 OS（HyperOS）原生观感，UI/动效主要参照 miuix 源码与 Melox（`1.5.x`）开源实现，不做简单换肤。
- **包名**：`applicationId = namespace = "com.re.music"`；源码根 `app/src/main/kotlin/com/re/music`，单元测试根 `app/src/test/kotlin`。
- **当前版本**（撰写本文时）：`versionCode = 324`，`versionName = "2.0.0"`。版本号在 `app/build.gradle.kts` 的 `defaultConfig` 里硬编码（自 2.0.0 正式版起 `versionName` 采用标准语义版本号，不再带 `v-` 前缀与 `.MIUI` 后缀；Git tag / Release 名为 `v2.0.0`，对外 APK 文件名为 `REmusic-v2.0.0-release.apk` / `REmusic-v2.0.0-debug.apk`）。
- **SDK 基线**：`minSdk = 24`，`targetSdk = 37`，`compileSdk` 用 `release(37) { minorApiLevel = 2 }`（miuix 0.9.5 起强制要求 37.2）。
- **主要技术栈**：Kotlin 2.5.0、Compose Multiplatform 1.13.0、miuix 0.9.5-rc08、Media3 1.11.2（AGP 9.5.3 / Gradle 9.6.0）、QuickJS（洛雪/LX 音源脚本运行时，native 仅 `arm64-v8a` / `armeabi-v7a`）。
- **真机分工**：代码、构建、单测、lint、发布包核验全部由助手/开发者离线闭环；**真机安装与交互回归由用户（机主）自行完成**——不主动 ADB 安装、不主动抓真机截图。

---

## 2. 根目录与源码目录地图

### 2.1 项目根目录

| 路径 | 职责 | 注意事项 |
|---|---|---|
| `app/` | 唯一 Android 应用模块（`com.android.application`，`build.gradle.kts` 含 R8 / Lint / 版本配置，`proguard-rules.pro` 是混淆规则） | 改版本号只改这里；R8 开启 |
| `hidden-api/` | 编译期隐藏接口签名模块（纯 Java Android library，仅含 `android.net.IConnectivityManager` 与 `android.os.INetworkManagementService` 接口及 `Stub.asInterface` 签名，v2.0.0 引入） | **只允许 `compileOnly(project(":hidden-api"))` 引用**（严禁改 `implementation` 或 `api`，否则接口类会被打进 APK）；运行时走系统真实类字节码 `invoke-interface`，不依赖反射方法查找 |
| `app/lint-baseline.xml` | Lint 基线文件（**199 个 `<issue>` 条目**，基线文件未改；当前命中过滤 194 条、另 5 条存量旧条目暂未命中只产生 `LintBaselineFixed` 提示，保持 199 条） | 改函数归属/包路径时要同步 `<location file>`（`src/main/kotlin/...` 前缀） |
| `scripts/verify_release.py` | Release 包产物验收脚本（14 项 PASS） | **打包 Release 后必跑**，不过不能交付 |
| `build.ps1` | PowerShell 构建入口（`pwsh` 7 运行，支持 `assembleDebug` / `assembleRelease` / `release`） | 部分机器缺 aapt2 参数时需直接用本文 §5 的离线 `java` 命令 |
| `docs/` | 规划、回归清单、借鉴路线、发布规则与截图 | 部分文档被 gitignore（见 §8） |
| `.toolchain/gradle-9.6.0/` | 本地内置的 Gradle 9.6.0（不入库） | 离线启动 `GradleMain` 靠它，勿删 |
| `.gradle-home/` | 工程独立的 `GRADLE_USER_HOME` 缓存（不入库） | 不指向系统默认 `~/.gradle` |
| `archive/apk/vX.Y.Z/` | 历史版本 APK 本地归档（不入库） | 只移入归档，正式/历史包不乱删 |
| `CONTRIBUTING.md` | **本文件（开发者接手说明书）** | 新增约定、踩新坑后回来同步更新 |

### 2.2 源码包结构（v1.0.114 完成物理归包，v1.0.115 继续拆分大文件）

源码根：`app/src/main/kotlin/com/re/music/`。找文件按「功能域」找，不要按界面名词瞎猜：

| 包路径（相对 `com/re/music`） | 职责与关键文件 |
|---|---|
| 根目录（7 个） | `MainActivity.kt`（入口）、`CrashActivity.kt` / `CrashReport.kt`（崩溃捕获与崩溃页）、`ShortcutActionModel.kt` / `ShortcutLaunchRequest.kt` / `PlayerOpenRequest.kt`（桌面长按快捷方式：全部音乐/搜索/播放的路由与目标解析 `resolveTarget`）、`Quiet.kt` |
| `data/`（根目录只留 2 个） | `Models.kt`（`Track` 等全局核心数据类）、`SettingsStore.kt`（全局设置持久化中心，prefs 读写）——**其它 `data` 类一律放进子包，禁止再往 `data/` 根目录平铺新文件** |
| `data/library/`（8） | 曲库扫描与整理：`MediaStoreScanner`（两阶段扫描与增量缓存）、`LibraryScanModel`、`LibraryNormalizer`、`DuplicateDetectModel`、`AudioQuality`、`ReplayGainTags`、`RecentHistory`、`ArtistFavoritesStore` |
| `data/lyrics/`（8） | 歌词解析、加载与逐字同步：`LyricFormatParser`、`LyricsLoader`、`LyricsPreloadManager`、`EmbeddedLyricsExtractor`、`LyricWordTiming`（纯 JVM 词区间映射与填色进度）、`LyricWordColoringPrefs`（逐字变色/跨源补齐/词源优先 Compose 状态）、`WordLyricMatchModel`（跨源严匹配与整首逐字门槛纯函数，v1.0.121）、`LyricOriginTracker`（底部来源标签与指纹防串） |
| `data/online/`（23） | 在线音乐与账号：`OnlineSearch`（对外搜索/取流门面）、`OnlineSearchSupport`（HTTP/JSON/QQ 鉴权/解析惩罚辅助）、`OnlineLyricCache`（内存/磁盘歌词缓存与各源歌词抓取，v1.0.115 从 `OnlineSearch` 拆出）、`Resolve`（在线解析/换源）、`SourceHealth` / `SourceProbe`（源健康与熔断）、`StreamPolicy`（播放策略，内含 `StreamSourcePreferences` 源顺序持久化）、`SourceOrderModel`（源优先级移动纯逻辑，v1.0.119）、`NeteaseApi`、`GdMusic`、`QqEkey`、`QqZzcSign`、`AccountStore`、`QrLogin`、`OnlineFavorite`（在线收藏）、`MyPlaylistStore` / `PlaylistHub` / `OnlineSong` / `OnlineTracks`（在线曲目模型与本地引用歌单）、`ListenMoeClient` / `ListenMoeModel`（LISTEN.moe 电台 GraphQL 拉近期曲目）、`LocalMatcher` / `SourceUrlCache` |
| `data/plugin/`（7） | 洛雪音源脚本引擎与运行时：`ScriptEngine`（QuickJS 执行 + `*Bridge` 接口）、`LxRuntime`（LX 运行时与 `HttpBridge`/`HostBridge` 接口）、`LxSources`（内置源与源管理）、`ScriptPlugin`、`PluginMarket`、`PluginDates`、`ScriptStore` |
| `data/backup/`（2） | 备份与恢复：`BackupModel`（纯 JVM JSON 编解码与类型标签、校验摘要，v1.0.119）、`BackupStoreBridge`（Android SharedPreferences/Store/本地图片文件搬运，合并恢复） |
| `data/track/`（9） | 单曲信息与操作：`TrackOverrideStore`（元信息本地覆盖层）、`TrackMetaModel`（元信息读取/编辑模型）、`TrackActionModel`（**曲目长按/更多菜单纯决策层**：决定显示哪些菜单项、什么动作）、`TrackShareModel` / `TrackShareLauncher`（分享）、`TrackText`、`CoverOverrideStore` / `CoverImageActions`（自定义封面与保存；`overrideOf`/`overrideOfOnline` 订阅 revision 驱动全列表同步，支持备份合并导出导入）、`MediaTrackDeleter`（本地文件删除） |
| `data/download/`（2） | `DownloadManager`（在线下载任务与目录管理）、`DownloadNameModel`（下载命名模板纯 JVM 渲染/非法字符清洗/扩展名保护，v1.0.125） |
| `data/unlock/`（20） | 加密音乐解锁（NCM/KGM/QMC/XM 等格式解密、Ekey 获取与恢复、全文件权限扫描）：`UnlockRepository` 为对外协调入口 |
| `data/util/`（4） | `AtomicWrite`（防半写坏原子落盘）、`DiagLog`（诊断日志环形缓冲）、`M3u8Codec`（歌单导入导出编码）、`Cancellable`（`runCancellableCatching`：捕异常但原样抛协程取消，v1.0.138） |
| `data/net/`、`data/stat/`、`data/report/` | `Http` 网络封装、`ListeningStatsStore` 听歌统计、`Scrobble` / `ScrobbleReporter` / `ReportQueue` / `ReportChannels` 播放上报与 Last.fm 类 Scrobble |
| `data/ai/`（2）、`data/lastfm/`（2）、`data/share/`（1） | `AiExplainClient` / `AiExplainModel`（OpenAI 兼容「AI 解读」）、`LastFmClient` / `LastFmModel`（Last.fm 签名与 Scrobble 状态机）、`IslandShareModel`（超级岛分享卡片模型） |
| `data/musicfree/`（4）、`data/playlist/`（2） | MusicFree 插件沙箱（`MfModel` / `MfPluginStore` / `MfShim` / `MfRuntime`）与本地自建歌单（`LocalPlaylistModel` / `LocalPlaylistStore`） |
| `play/`（11）+ `play/dsp/`（5）+ `play/lyric/`（12） | 播放内核：`PlaybackController`（UI 侧遥控器与队列状态）、`PlaybackService`（Media3 前台播放服务，维护双 ExoPlayer 实例池与 Session 切换）、`RemusicAudioSink`（自定义音频输出挂接 DSP 与交叉淡化 PCM 包络）、`CrossfadeModel` / `CrossfadeCoordinator`（交叉淡化模型与双播放器状态机，v1.0.122）、`PresetEq`、`TrackSnapshot`、`VendorSound`、`NotificationArtwork`、`IslandShareProvider`（超级岛分享卡片通知，v1.0.130）、`ServiceExtensionHost`（Last.fm / 网页遥控等扩展能力宿主）；`play/dsp/` 为 `DspAudioProcessor`、`GraphicEqPreset`、`ParamEqPresets`、`ParametricEqModel`、`SoundProfile`；`play/lyric/` 系统歌词（v1.0.123）：`SystemLyricModel`（纯 JVM 分栏/窗口/行索引/副行/几何计算）、`SystemLyricDataSource`（歌词与封面缓存/取色）、`SuperIslandFocusBuilder`（纯原生 `miui.focus.param` 构造）、`SuperIslandLyricService`（独立 specialUse FGS 发焦点通知）、`StatusBarLyricOverlay`（状态栏穿透悬浮窗）、`DesktopLyricOverlay`（可拖拽/可锁定的桌面大字歌词原生 View 悬浮窗与行内跟唱绘制，v1.0.124）、`SystemLyricSyncEngine`（统一节流同步引擎）、`SuperIslandGate`（超级岛前置门禁纯 JVM 判定，v1.0.173）、`SuperIslandPrivilegeHelper`（Shizuku/Root 权限采集与 XMSF 白名单绕过发送器：v1.0.173 引入，v2.0.0 重写为 `compileOnly` `:hidden-api` 强类型接口 `invoke-interface` 直调 + generation 连续断网窗口 + 跨进程阻断标记自愈合 + 连续失败熔断）、`SuperLyricBridge`（SuperLyric 推送桥与 `checkAvailability()` 服务可用性检测） |
| `ui/`（根 8 个） | **应用外壳与导航**：`AppShell.kt`（单一大外壳，所有一级/二级页组合与导航调度中心）、`PushRoute.kt`（二级页 sealed 路由）、`PushStackMath.kt`（push 栈操作数学纯函数）、`BackGestureMath.kt`（预测性返回手势几何）、`RootPagerState.kt`（底栏三主页 pager 状态）、`Theme.kt`、`ColorPicker.kt`、`AppPlayerHosts.kt` |
| `ui/shell/`（17） | 外壳视觉件：底栏胶囊与液态折射（`PlaybackCapsule.kt` 内含 `BottomCapsuleBox`、`LiquidLens`、`LiquidNavBarModel`）、悬浮底栏 `FloatingNavBar` / `GlassNavBar`、顶栏 `GlassTopBar`、迷你播放条 `MiniPlayer` / `MiniLyricLine`、封面共享飞行状态 `PlayerCoverMorph`、开屏海报 `SplashPoster`、壁纸 `HomeWallpaper` / `WallpaperCrop`、玻璃实验室 `GlassLab` / `Glass` |
| `ui/design/`（24） | 设计系统与通用件：`Tokens`（间距/圆角/字号 Token，如 `Insets.page`）、`ImmersiveSubPage` / `SubPage`（二级页防透底/状态栏容器）、`GlassKit` / `GlassMotion` / `GlassPrefs`（玻璃材质与参数）、`ComponentKit`、`ResponsiveGrid`、`AlphabetSideBar`（可视区居中、自适应拉伸铺满与 30.dp 封顶，v2.0.0）、`AlphabetIndexMath`（字母索引自适应节距与触摸映射纯函数，v1.0.173 引入、v2.0.0 增加 `maxCellPx` 上限参数）、`SleepTimerDialog` 等 |
| `ui/playback/`（2） | 播放页动态流背景 `DynamicFlowBackground` 与抖动绘制器 |
| `feature/library/`（14） | 曲库主页「曲库/我的」及曲库子页：`LibraryPage`、`MyPage`（含同文件内 `MyPageCallbacks`）、`AllSongsPage`、`FavoritesPage`、`DuplicatesPage`（重复歌曲去重）、`LibraryTaxonomyPage`、`ListeningStatsPage`、`TrackActionSheet`（长按歌曲菜单 UI 壳，仅切子面板不叠开第二层 BottomSheet）、`MetadataEditPanel`（对标 Halcyon 的元信息编辑面板，含封面卡/选封面内嵌子页/字段撤销重做/清空，v1.0.116）、`MetadataEditModel`（字段撤销重做纯逻辑）、`FolderTracksPage` 等 |
| `feature/player/`（12） | 播放详情页全家桶（v1.0.115 从 2146 行的 `TrackDetailPage.kt` 拆为 5 个实现文件 + 原 7 个组件文件）：主文件 `TrackDetailPage.kt`（主 `TrackDetailPage` 函数与 Activity 查找），布局拆分 `WidePlayerLayout.kt`（平板分栏）/ `LandscapePlayerLayout.kt`（手机横屏 + 封面页）/ `PlayerArtwork.kt`（封面羽化/共享飞行封面/翻转封面）/ `PlayerControls.kt`（底栏图标按钮/顶栏行/时长格式化），另有 `TrackDetailLyrics`（滚动歌词、阴影条与 5 秒无滑动自动回正）、`TrackDetailScrubber`（辉光进度条）、`PlayerDrawers`（队列/音效/更多抽屉）、`QueuePage`、`PlayerFormModel`（手机竖屏/横屏/平板/小窗形态判定）、`CoverFlipLogic`、`TrackSwipeModel`（封面页上下滑切歌纯逻辑与手势扩展；原封面长按浮层 `CoverEditOverlay` 已于 v1.0.116 删除） |
| `feature/settings/`（12） | 设置与各子设置页：`SettingsPage.kt`（含 `SettingsCallbacks`，音乐库组「备份与恢复」、播放组「跨源优先级」两个就地弹层面板入口，播放组「逐字歌词变色」「跨源补齐逐字歌词」真实 Switch 与「逐字词源优先」切换 Entry）、`PersonalizePage`（壁纸/字体阴影/底栏切换等个性化）、`SoundEffectsPage.kt` / `SoundEffectsHubPage.kt` / `SoundEffectsLayoutSpec.kt`（v1.0.132～135 音效广场与三级模块：播放页抽屉与设置页整页两套入口、模块入口 → 详情页）、`GraphicEqSection.kt`（对标 Melox 的 10 段图形均衡器）、`SourcePrioritySheet`（跨源优先级长按拖拽+上下移面板，v1.0.119）、`BackupRestoreSheet`（SAF JSON 导出/先预览确认再合并恢复面板，v1.0.119）、`ExtensionsPage.kt`（扩展能力中心，v1.0.130）、`ScanRulesPage`、`AboutPage`（含关于页鎏光与版本彩蛋）、`ReportPage` |
| `feature/online/`（6）、`feature/search/`（3）、`feature/plugin/`（3） | 发现/榜单/网络歌单（`DiscoverPage` 等）、本地/全标签搜索（`SearchPage`/`LocalSearchRanker`/`LibraryTagQuery`）、源中心与插件页（`SourcesPage`/`PluginsPage`/`SourceWidgets`） |
| `feature/account/`、`feature/download/`、`feature/eq/`、`feature/folders/`、`feature/unlock/` | 各对应独立功能页（账号登录、下载管理、音效主页、文件夹浏览、加密解锁页） |

测试目录：`app/src/test/kotlin/`（当前 **103** 个测试文件 / 103 个测试套件、共 **557** 条单测；纯 JVM JUnit 测试，避开 `Bitmap` 等 Android 框架类，纯逻辑尽量下沉到 `*Model` / `*Math` 纯函数以便单测）。

---

## 3. 核心架构与关键数据流（改代码前先看懂这几条线）

### 3.1 UI 外壳与导航（`AppShell` + `PushRoute`）

- 整个 App 的主框架是 `ui/AppShell.kt` 里的 **`AppShell()`** 一个大 `@Composable` 函数（约 3000 行级别），通过 `when` 分支渲染当前 push 的二级页面，悬浮底栏/顶栏/全局曲目菜单在壳里统一挂载。
- **为防误改，`AppShell()` 正文顶部有 ①～⑧ 分区注释横幅**（① 导航栈与返回手势 / ② 音效面板 / ③ 睡眠定时与外部请求 / ④ 曲库扫描与删除 / ⑤ 元数据与封面 / ⑥ 歌词获取同步 / ⑦ Scaffold 与二级页 `when` / ⑧ 全局底部弹层）。改哪块功能先去对应分区找，**不要按自己喜好重排 `AppShell()` 内部代码行**——局部变量存在「先声明后使用」顺序约束，乱挪声明顺序会直接编译报错或触发组合状态错位。
- **路由一致性铁律**：
  1. 新增二级页时，在 `ui/PushRoute.kt` 的 `sealed interface PushRoute` 中新增子类型，并在 `AppShell.kt` 第 ⑦ 分区的 `when (route)` 中补上对应分支（分支顺序与 `PushRoute.kt` 声明顺序保持一致的阅读约定，且 `when` 必须穷尽所有分支）。
  2. 返回与转场走 `openPush` / `closePush` 与 `PushStackMath`（纯栈数学），预返回/返回动画走 `BackGestureMath`（缩放 0.68、推 26% 屏宽、尾部 35% 才淡出等参数已在其中固化），不要自造第二套返回动画。
  3. 桌面快捷方式（全部音乐 / 搜索 / 随机播放）由 `MainActivity` 接收 Intent → `ShortcutLaunchRequest` / `ShortcutActionModel` → `AppShell` 中外部请求监听消费；改快捷方式行为先读这三个文件。
- **深页状态保留（v1.0.135 起为全栈 `key(route)` 常驻）**：`AppShell` 渲染 push 层时不再只画 `underRoute`/`pushRoute` 两层，而是画 `(pushStack + listOfNotNull(underRoute, pushRoute)).distinct()`。每一项用 `key(route) { ... }` 包裹并给外层 `Box` 套 `CompositionLocalProvider(LocalPushLayerActive provides isVisibleLayer)` 与 `alpha = if (isVisibleLayer) 1f else 0f`（`isVisibleLayer = isTop || route == underRoute`，内部 `pageModifier` 只在可见层生效，严禁内外重复套几何变换）。因此三级及以上嵌套（如 设置 → 音效中心 → 音效详情）返回时，下层页的 `remember` / `rememberSaveable` 与 `LazyListState` 滚动位置都不被销毁重置；`pushRoute` 归 `null` 退出 push 层时列表变空自然释放。**隐藏常驻页里若注册局部 `BackHandler` 必须判 `LocalPushLayerActive.current`**（参考 `LocalPlaylistsPage`），否则隐藏页会抢系统返回。不要把 `remember` 状态提升到跨页面单例造成泄漏。

### 3.2 Compose 状态与重组纪律

- **`remember` 位置不可乱跨作用域搬移**：拆大文件（如本次把 `TrackDetailPage` 拆成 5 个文件）时只拆独立顶层函数/组件，主函数体内 `remember(...)` 的相对调用顺序必须保持不变，否则重组时状态槽位错位。
- **回调打包只放函数，不放易变状态**：
  - `SettingsPage(actions: SettingsCallbacks, ...)`、`MyPage(actions: MyPageCallbacks, ...)`（v1.0.115 起）。
  - `SettingsCallbacks` / `MyPageCallbacks` 类**只包含 `val` 回调函数属性，绝不能往里面塞 `trackCount`、`skipSilence` 这类会变的业务状态**——否则状态变化不会触发重组，UI 显示旧值！易变状态继续作为页面自身的普通参数传递。
  - 调用处每次组合自然构造新实例（`actions = SettingsCallbacks(...)`），**不要包一层 `remember {}` 不传 key**，否则 lambda 捕获旧值形成 stale closure（点了按钮执行旧闭包）。
- 性能习惯：组合期不要直接做磁盘 stat/IO（放 `LaunchedEffect`/协程或预取层）；`LazyColumn` 列表项给稳定 `key`；歌词进度读取尽量走 `derivedStateOf`/layer 阶段读而非每帧重组整棵子树。

### 3.3 播放与在线取流链路

- 播放状态与队列的唯一事实源在 `play/PlaybackController.kt`（由 `PlaybackService` 保持后台存活）。改队列逻辑（插播、后加、随机、下一首自动重解析）优先改 `PlaybackController` 及可纯测的队列辅助函数，不要在页面里各写一套队列算法。
- 在线歌曲点击播放/取流：走 `data/online/OnlinePlayback.kt`（UI 侧触发）与 `Resolve.kt` / `StreamPolicy.kt` / `SourceHealth.kt`（多源解析、失败自动重解析或换源、源熔断与冷却）。改源逻辑必须考虑洛雪脚本源与内置源两条路径，别只修一条。
- 歌词：`LyricsLoader` / `LyricFormatParser`（本地与格式解析）、`OnlineLyricCache.kt`（在线歌词缓存与跨源兜底抓取，由 `OnlineSearch` 同包顶层函数调用）。歌词面板 `TrackDetailLyrics.kt` 已实现「手动滑动不跟阴影条跳、5 秒无操作自动回正当前行」，别退回旧逻辑。

### 3.4 曲目菜单纯决策层（`TrackActionModel`）

- 长按歌曲与播放页「更多」菜单显示哪些按钮（分享、编辑元信息、删除等），其**纯判断逻辑在 `data/track/TrackActionModel.kt`**，UI 侧（`TrackActionSheet`、播放页抽屉）只负责把决策结果画出来、把点击转成 `AppShell` 副作用。
- 新增菜单项时：**先改 `TrackActionModel` 纯逻辑并加/改单测，再改薄 UI 壳**，保持决策可测、UI 无业务判断屎山。


### 3.5 播放页封面手势与封面/元信息编辑分工（v1.0.116 起）

- **封面不再绑定长按弹层**：原先长按封面/专辑弹出的「保存封面 / 更换封面 / 还原封面」黑色浮层（`CoverActionOverlay`）已连同 `CoverActionHandlers`、原独立 `CoverPickerSheet` 一起删除；竖屏 `SharedArtwork`、横屏 `LandscapeFormLayout`、平板 `WidePlayerLayout` 均不得再挂封面长按弹层（保留横屏点按封面切歌词等原有单击行为）。
- **竖屏封面页手势分工**（`TrackDetailPage` 中 `CoverFace` 的 `trackSwipeChangeTrack` + 顶栏手势）：
  - 左右滑封面区：交给外层 `HorizontalPager` 在「封面页 ↔ 歌词页」间翻页（切歌逻辑绝不消费横向位移）；
  - 上下滑封面区：上滑下一首、下滑上一首（`trackSwipeChangeTrack` 在 v1.0.117 调低灵敏度：**松手才按最终净位移结算**，途中往回拉低于阈值即取消；阈值 96dp，锁定垂直要求过 1.5 倍 touchSlop 且 `abs(dy) >= abs(dx) * 1.5` 锥角（v1.0.118 由 1.8 倍放宽至 1.5 倍），锁定后只消费纵向事件；队列头尾边界不触发）；
  - 下拉收起播放页：由顶栏 `dismissGesture` 承担（左上角返回键与系统返回手势同样可用）。改手势优先级时不要破坏上述横向让渡，否则「左滑看歌词」会再次失灵。
- **换封面入口收口**：封面更换（相册选图 `importCoverFromUri`、在线候选封面 `CoverOverrideStore.put`、还原默认封面）统一收进元信息编辑器 `MetadataEditPanel` 的「封面」分组内嵌子页，不在外层再叠开 `OverlayBottomSheet`。元信息字段撤销/重做纯逻辑在 `MetadataEditModel.kt`，修改时同步维护对应单测。

---

### 3.6 自定义封面同步、源优先级与备份恢复约定（v1.0.119 起）

- **单曲封面同步**：单曲列表/网格/收藏/队列/听歌统计/我的页预览卡通过 `rememberAlbumArt(..., overrideCover = CoverOverrideStore.overrideOf(track))` 订阅自定义封面；在线收藏卡用 `overrideOfOnline(fav.source, fav.id)`。新增单曲卡片时必须传 `overrideCover`，否则换封面后该列表不会同步。艺术家头像卡与网络榜单/搜索卡刻意不套用单曲封面（保持歌手/榜单语义）。
- **源优先级**：UI 调整顺序只调 `StreamSourcePreferences.setOrder(...)`（自动归一化、写 `remusic_stream_priority` prefs、立即更新内存），排序纯函数放 `data/online/SourceOrderModel.kt`。
- **备份与恢复**：纯编解码/校验放 `data/backup/BackupModel.kt`（prefs 条目带类型标签防 Int/Long 混读崩溃，排除下载目录 SAF Uri），Android 搬运放 `BackupStoreBridge.kt`。内嵌本地封面/壁纸/开屏图以 Base64 随 JSON 打包（受 `MAX_FILE_BASE64_CHARS` / `MAX_TOTAL_FILE_BASE64_CHARS` 上限约束），恢复时写入本机 `filesDir/restored_assets/` 新路径并替换引用。恢复后必须调用：`SettingsStore.clearMemoryCachesAfterRestore()`、`ThemePrefs.reloadFromStore()`、`StreamSourcePreferences.setOrder(...)`、`CoverOverrideStore` 内部 revision 自增，并通过 `SettingsCallbacks.onAfterDataRestored` 通知 `AppShell` 触发重扫叠加 `TrackOverrideStore`。**绝不**把 `remusic_accounts`（账号 Cookie）或第三方脚本文件打进备份包。


### 3.7 逐字歌词同步变色约定（v1.0.120 起）

- **当年撤掉（v1.0.19）的根因**：v1.0.11 lab16 按 `Σword.text.length / line.text.length` 算比例再去切 `text.substring`，词文本合并的首尾空格使分子与分母口径不一，越唱越滞后；无 `words` 的普通逐行 LRC 又按整行时长（含句尾到下一行前的间奏空白）对总字数线性插值假上色，快嘴、拖长音、句间停顿全错位。
- **现在的铁律（改歌词页逐字逻辑前必读）**：
  - 所有词级映射与进度计算统一走纯 JVM `data/lyrics/LyricWordTiming.kt`，UI 层只读 `litCharEnd(text, spans, positionMs)` 结果（整数下标 `litEnd`，已唱前缀 `text.substring(0, litEnd)`）。**禁止重新引入「按行总字数线性均分」的假逐字算法**。
  - `mapWordCharSpans` 在原行字符串中按游标顺序 `indexOf` 定位每个 `word.text.trim()` 的真实字符区间（支持大小写兜底、英文词间空格与重复词）；`litCharEnd` 在词间换气空隙**停在上一词末尾**，只有处于当前词 `[timeStartMs, timeEndMs)` 内才在该词字符区间内插值。
  - 启用门槛 `hasReliableWordTiming`：映射成功率 ≥60%、非空白字符覆盖率 ≥40%、首词不早于行头 2.5s、时间单调递增。普通 LRC、映射残缺词表一律返回 false 回退原「当前行整行主色 + Bold」，**绝不伪造逐字变色**。
  - **渲染性能**：`LyricWordLitText` 用 `derivedStateOf` 派生整数 `litEnd`（仅跨字边界变化才触发下游重组，每秒数次而非 60fps），`remember` 构建 `AnnotatedString` 交给原生 `Text` 折行（已唱 `colors.primary`、未唱 `colors.onBackground.copy(alpha = 0.45f)`，v1.0.121 调整），不自定义离屏画布、不做横向裁切；译文行保持整句透明度联动不逐字（lab15 约束）。竖屏 / 横屏 / 平板三处共用同一 `LyricsPanel`，自动同步生效。
  - **歌词来源**：酷狗在线已优先 KRC；网易云 `neteaseLyrics` 请求加 `yv=-1` 拉取 `yrc`，只有 `shouldUseYrc`（含可靠逐字行过半且行数覆盖 LRC ≥60%，或 LRC 为空而 YRC 非空）才采用 YRC，并用 `mergeTranslationLines` 从 `tlyric` 补齐缺失翻译（±100ms 容差，不覆盖已有翻译）。QQ / 酷我当前接口只返回逐行 LRC，不盲目伪造逐字；v1.0.121 起本源或本地只拿到普通 LRC 时，会按 §3.8 后台跨源严匹配补齐逐字，本地原文件仍优先且永不修改。
  - **开关**：设置页「播放 → 逐字歌词变色」默认开启，持久化于 `SettingsStore.lyricWordColoring`（随备份导出与恢复），内存单例 `LyricWordColoringPrefs.enabled` 用 `mutableStateOf` 保证设置页与播放器即时联动，备份恢复后 `LyricWordColoringPrefs.reload` 同步。

### 3.8 跨源逐字补齐、缓存 v2 与居中大字约定（v1.0.121 起）

- **为什么 v1.0.120 升级后看不到逐字**：①旧缓存 key 未版本化，12h 内直接命中旧普通 LRC；②在线 `lyrics` 只要本源返回非空普通 LRC 就立即返回不跨源；③本地歌只要内嵌/旁挂 `.lrc` 非空就永不再联网；④手动「歌词换源」只写内存 `manualLyric` 不落盘。
- **缓存 v2 铁律（`OnlineLyricCache` / `OnlineSearch`）**：
  - `lyricDiskFile` 哈希输入带 `"v2|$key"` 前缀，与 v1 普通 LRC 缓存物理隔离；`LyricCacheEntry` 增加 `checkedWord`（是否已做过跨源逐字判定，防 12h 内重复空搜）与 `originLabel`（来源标签）。**只准通过 `OnlineSearch.cachedLyricEntry` / `storeLyricEntry` 读写带标签缓存**；老的 `OnlineLyricCache.lines` 读到的是无标签行列表。
  - 手动换源（`changeTrackLyricSource`）必须同时写 `storeLyricEntry(..., checkedWord = true, originLabel = "${source.label}（手动）")` 与 `lyricsPreload.put`；`loadLyricsFor` 最优先识别 `（手动）` 后缀并直接返回，**禁止后台自动跨源覆盖用户手动选择的词源**。
  - 本地歌曲跨源补到的逐字存进独立虚拟缓存槽 `localWordCacheSong(track)`（酷狗源 + id `local_word_v1_<trackId>` 前缀隔离），不污染真实在线歌缓存，也不改动用户本地 `.lrc` / 音频内嵌标签。
- **跨源严匹配（`WordLyricMatchModel`，纯 JVM）**：
  - 只有 `WordLyricMatchModel.hasUsableWordTiming`（可靠逐字行 ≥3 且占比 ≥30%）才判定为「逐字歌词」；单行判断用 `LyricWordTiming.hasReliableWordTiming`（**注意它接收 `LyricLine` 不是 `List<LyricLine>`**）。
  - 严匹配 `isStrictMatch` 强制：去括号规范化基础标题完全相等（拒绝子串）+ 版本标签集合相等（Live/现场/不插电/伴奏/Remix/DJ）+ 时长差 ≤6s（`MAX_DURATION_DIFF_MS`）+ 双方歌手明确时合唱拆分有交集。**宁缺毋滥，不拿 Live 或翻唱词冒充原曲**。
  - 搜索顺序由「逐字词源优先」控制：默认酷狗 KRC → 网易 YRC，可切网易云优先；每个源最多取前 2 个严匹配候选验证歌词。
- **歌词页外观（HyperOS / 澎湃音乐居中大字风）**：
  - `TrackDetailLyrics` **禁止加左侧主色竖条、当前行圆角灰底块**；当前行 26sp Bold、非当前行统一 22sp Normal，距离透明度 `1 / 0.54 / 0.42 / 0.32`，文字居中 `TextAlign.Center`；行高 `heightIn(min = 54.dp)`。
  - 当前行逐字开启时走 `LyricWordLitText`：已唱 `colors.primary`、未唱 `colors.onBackground.copy(alpha = 0.45f)`（浅主题下保证对比）；译文居中不参与逐字。
  - 底部来源小字由 `LyricOriginTracker` 提供（首尾行时间+总行数指纹 `fingerprintOf` 防预取/切歌串标签；指纹不符时只显示「逐字歌词/逐行歌词」不带来源名）。同首歌后台补齐逐字时，`LaunchedEffect(lyrics)` 依赖 `lastLyricSig`（首两行时间）保持不变，**不重置 `browsing` 与 `alignTick`**，避免打断用户翻看。
- **AppShell 局部声明顺序坑（实测踩过）**：`AppShell()` 内部的局部 `fun` 与局部 `val` 初始化器**不支持前向引用后声明的符号**。`lyricsPreload`（val）的 loader 要调 `loadLyricsFor`（fun），而 `loadLyricsFor` 又要调 `launchWordLyricUpgrade`（fun）写 `lyricsPreload` 形成环时，用前置 `var loadLyricsImpl: suspend (Track) -> List<LyricLine>` 持有引用破环（`lyricsPreload` 先声明、`launchWordLyricUpgrade` 与 `loadLyricsFor` 依次声明、最后 `loadLyricsImpl = { ... }` 赋值），不要在局部声明上盲目调换顺序。

### 3.9 交叉淡入淡出（Crossfade）与快捷方式清栈直达约定（v1.0.122 起）

- **Crossfade 兼容铁律（改动播放链前必读）**：
  - **两个 ExoPlayer 绝不共享 `DspAudioProcessor` 实例**：DSP 内部滤波状态与延迟线是实例级的，共享会互相串流爆音。`PlaybackService.buildExoPlayer()` 每次各建独立 `DspAudioProcessor` 和独立 `CrossfadeGain`（全局音效参数仍统一从单例 `SoundProfile` 读取）。
  - **Crossfade 增益不走 `AudioProcessor` 链、不动 `Player.volume`**：高解析直通开启时 `DefaultAudioSink` 浮点路径跳过自定义 `AudioProcessor`（漏声坑）；`Player.volume` 被设置页「起播/暂停淡入淡出」占用。统一由 `RemusicAudioSink.handleBuffer` 在 `super.handleBuffer` 前调 `CrossfadeGain.applyInPlace` 原地缩放一次（16/24/32bit/float 全覆盖，使用 `ByteBuffer` 绝对索引且不改变原 `position/limit`）。gain=1 零开销直通，gain=0 直接写零防预播底噪漏出。
  - **备播放器 `handleAudioFocus=false`、`becomingNoisy=false`**：防止备播放器起唱抢系统焦点把主播放器挤暂停。promote 时由 `PlaybackService.promoteSessionPlayer` 把旧 active 改 `false`、新 active 改 `true` 并 `MediaSession.setPlayer(newPlayer)`。
  - **Media3 1.11.2 线程与卡死检测约束（v1.0.157 起）**：`MediaSession` 的 getter（含 `getPlayer()`）在非 application looper 线程调用会抛 `IllegalStateException`，故 `PlaybackService` 用 `@Volatile currentActivePlayer` 在主线程同步维护当前绑定到 Session 的播放器，`extensionHost` / `IslandShareNotificationProvider` / `SystemLyricSyncEngine` 的 `playerProvider` 一律读该引用，新增 `playerProvider` 也不要直接写 `mediaSession?.player`。另外 Media3 1.9+ 默认开启 10s 播放卡死检测（`StuckPlayerException` → `onPlayerError` 自动重解析/跳歌），弱网 seek/拉流易误伤，`buildExoPlayer` 已用 `.setStuckPlayingDetectionTimeoutMs(Int.MAX_VALUE).setStuckPlayingNotEndingTimeoutMs(Int.MAX_VALUE)` 关闭（参数必须 > 0，不能传 0）。自定义 `MediaNotification.Provider` 须委托 `getNotificationChannelInfo()`；自定义 `ForwardingAudioSink` 子类 override `configure(config: AudioSink.AudioSinkConfig)`（旧三参已 final）；`AudioProcessor` 实现新 `flush(StreamMetadata)` 主逻辑，`DspAudioProcessor` 另以 `@Suppress("OVERRIDE_DEPRECATION")` 保留无参 `flush()` 委托兼容旧调用。
  - **MediaSession（1.7.1 起沿用至当前 1.11.2）切换播放器后的 UI 同步**：`MediaSession.setPlayer` 内部换 wrapper 与 listener 但不保证给已连接 `MediaController` 补发 `onMediaItemTransition`。所以 `promoteSessionPlayer` 在切完后对 `newPlayer` 做一次**同位置原地 `seekTo`** 触发 `onPositionDiscontinuity` 推送 PlayerInfo，UI 侧 `PlaybackController.onPositionDiscontinuity` 做幂等对账刷新 `current/currentIndex/positionMs`（`finishStat` 因 `statPlayedMs=0` 幂等）。
  - **统计与 ReplayGain 交接**：Service 的 `activePlayerListener` 只挂在当前 active 上（promote 时先结算旧统计、从旧移除、切 Session、挂新、同步 `trackGainDb` 与 `beginListenSession`）；`skipSilence` 对所有 `allPlayers` 生效；`onDestroy` 释放 `allPlayers` 全部实例并停 `crossfadeCoordinator`。
  - **备播放器报错静默回滚**：standby 不在 MediaSession 上，`CrossfadeCoordinator` 自带 `standbyListener` 捕获报错只取消本次重叠、恢复主曲增益，**绝不冒泡给 UI `PlaybackController` 触发在线曲自动重解析/跳歌**。
  - **触发边界**：只在自然播放接近结尾时交叉淡化（等功率 sin/cos 曲线）；**单曲循环（REPEAT_MODE_ONE）、单曲队列回绕自身、歌曲时长过短、手动切歌/手动 seek（`onPositionDiscontinuity` 打断）均不做或立即取消**。用户暂停时冻结淡化进度并同步暂停备播放器。开关与时长（1/2/3/5/8 秒，默认关、3 秒）存 `SettingsStore`，`SettingsStore` 整 prefs 备份自动包含。
- **快捷方式清栈直达约定**：桌面长按「全部音乐 / 搜索 / 播放」在冷启动与后台热启动均走 `AppShell.openPushClearStack`：取消 `entryAnimJob`/`sheetCloseJob`、清空 `pushStack`、置 `underRoute=null`、`resetGesture()`、直接落 `pushRoute` 并 snap 各进度到 1f、底部 tab 归位曲库（`pagerState.scrollToPage(0)`）。用户在直达页按一次返回退回主外壳曲库 tab（不再回到之前叠着的二级页），再按返回退出回手机桌面。无当前曲目的「播放」快捷方式等曲库就绪后 `playAll` 也走同一 `openPushClearStack`。

### 3.10 HyperOS 超级岛与状态栏歌词约定（v1.0.123 起）

- **超级岛承载方式**：Focus 通知必须由独立 `specialUse` 前台服务 `SuperIslandLyricService` 发布（带 `PROPERTY_SPECIAL_USE_FGS_SUBTYPE`），**不能复用播放 MediaStyle 通知或普通进程直接 `notify`**（会被 HyperOS 拒上岛）。`SuperIslandFocusBuilder` 用纯原生 `JSONObject`（`miui.focus.param` → `param_v2`）+ `Bundle`（`miui.focus.pics` → `Icon` Parcelable）构造 Focus V3 协议，**零新增第三方 AAR 依赖、零包体增量**。`business="lyric_display"`，`enableFloat=false`、`islandFirstFloat=false` 防歌词反复弹浮窗打扰。
- **不做 Shizuku 断网绕过白名单（安全与体验红线）**：小米部分机型/系统版本对第三方焦点通知有白名单校验；本项目明确不做 Shizuku 断 XMSF 网络 hack（会短暂断网影响在线听歌，且触碰系统组件风险高）。因此超级岛在未获系统焦点通知权限/白名单的环境下可能只显示为通知卡片或不上岛，属系统限制；此时引导用户开启「状态栏歌词」获得稳定可见的顶部歌词，并在设置中提供「超级岛未显示？检查系统权限」一键跳应用详情设置。
- **节流与生命周期**：`SystemLyricSyncEngine` 挂在 `PlaybackService` 生命周期内，仅监听 `Player` 回调与 1s 心跳重评估；仅在歌曲/播放状态变化、行切换、进度百分比变化或距离上次超级岛更新超过 `DEFAULT_ISLAND_INTERVAL_MS`（1.5s）时才重发 Focus 通知，防系统限频拒收与岛闪烁。关闭开关、服务销毁、暂停后隐藏逻辑（超级岛暂停保留静态卡片/状态栏暂停可配隐藏）与切歌 seek 通过 `PlaybackService.ACTION_SYNC_SYSTEM_LYRIC` Intent 即时触发 `refreshNow()`；**外部页面（如设置页）通知已运行的播放服务刷新时，必须发本地显式广播 `PlaybackService.ACTION_SYNC_SYSTEM_LYRIC_LOCAL`**（由 `PlaybackService` 动态注册的 `RECEIVER_NOT_EXPORTED` receiver 接收），不要用 `context.startService` 去拉一个未前台化的服务（在 `PlaybackService` 未运行时触发 5 秒 FGS 超时崩溃）。
- **歌词与封面复用隔离**：`SystemLyricDataSource` 只做后台读取——用自带 LRU 内存缓存 + `OnlineSearch.cachedLyricEntry` / `lyrics`（缓存 key 与 `AppShell` 完全一致：在线按 `source + onlineId`，本地用 `KUGOU` + `local_word_v1_<id>`），**禁止在后台同步引擎调用 `LyricOriginTracker.publish` 或修改 Track 元数据**，避免后台刷新把用户歌词页正在看的来源标签或 Track 字段改掉。封面复用 `RemusicBitmapLoader` + `NotificationArtwork.uriOf` 三级缓存并缩成圆角小图，主题色沿用 `ArtworkColor` 的饱和度加权网格思路取主色。
- **状态栏悬浮窗兼容细节**：`StatusBarLyricOverlay` 用原生 `LinearLayout` + 两个 `TextView`（非 Compose 环境，`minSdk 24` 下 API 26 方法必须判 `Build.VERSION.SDK_INT`）。窗口 `TYPE_APPLICATION_OVERLAY` + `FLAG_NOT_TOUCHABLE`（触摸穿透不挡下拉状态栏）+ `layoutInDisplayCutoutMode`（API 30+ `ALWAYS`，API 28-29 `SHORT_EDGES`）画进状态栏行；文本/布局/颜色 key 分层缓存，仅文本变化时才 `setText` 防跑马灯反复重滚。`SettingsPage` 无悬浮窗权限时跳 `ACTION_MANAGE_OVERLAY_PERMISSION` 并用 `StartActivityForResult` launcher 在返回时复检 `Settings.canDrawOverlays` 自动完成开启；微调弹窗滑杆实时写 `SettingsStore` 并发同步 Intent 实现所见即所得。
- **SuperLyric 外部歌词推送（v1.0.163 起，默认关闭）**：依赖走 JitPack（`settings.gradle.kts` 仅放行 `com\.github\.HChenX.*` 分组），坐标 `com.github.HChenX.SuperLyricApi:SuperLyricApi:5.0`（不要用顶层聚合 POM，AAR 会自动带入 `SuperLyricApiLegacy` 兼容 3.x）；AAR 声明 minSdk 26，`AndroidManifest.xml` 的 `tools:overrideLibrary` 已含 `com.hchen.superlyricapi,com.hchen.superlyricapi.legacy`，代码里所有 SDK 调用前必须有 `SDK_INT >= Build.VERSION_CODES.O` 守卫（桥接器入口统一拦截）。开关存 `SettingsStore.superLyricPushEnabled`（默认 `false`），UI 在「设置 → 歌词与悬浮 → SuperLyric 推送」；桥接器 `com.re.music.play.lyric.SuperLyricBridge` 挂在 `PlaybackService` 上，与自带超级岛/状态栏/桌面三开关完全独立。**一首歌只 `publish` 一次整首 `Lyric`**，进度/暂停/倍速由 SuperLyric 服务端从 MediaSession 采集，不要改成轮询推帧；`Publisher` 的 `publish`/`clear` 均为 `@WorkerThread`，必须在 IO 协程调用；`Publisher.PublishResult.code` 标了 `@RestrictTo(LIBRARY_GROUP)` **外部禁止读取**，按枚举值走 `SuperLyricMapper.actionFor` 分流；第 3 次重试传 `duration = 0` 让服务端跳过 `PublishGuard` 时长容差校验（标题仍需与 MediaSession `title` 严格一致）。词源映射纯逻辑在 `SuperLyricMapper`（对应单测 `SuperLyricMapperTest`）。
- **SettingsStore 与 lint 基线约定**：给 `SettingsStore` 新增属性时**统一加在类体末尾（companion object 之后）**，不要插在原有属性中间把后续 setter 行号大幅推后导致 `lint-baseline.xml` 失配（v1.0.123 实测推后 20+ 行会让原有 `UseKtx` 警告冲出基线）；新 setter 直接用 KTX `prefs.edit { putXxx(...) }`。所有新增配置项在 `remusic` 主 prefs 内，`BackupStoreBridge` 导出全部 prefs 键自动包含备份恢复，无需改备份代码。
- **播放页「音效广场/播放与音效」入口图标**：对标 Megurine `PlayerTransport` 第 3 颗播放设置图标 `MiuixIcons.Symbol.Audio`（`TrackDetailPage` / `LandscapePlayerLayout` / `WidePlayerLayout` 三处布局同步），横屏下切到歌词视图时的其它图标逻辑保持不变。
### 3.11 桌面大字歌词悬浮窗与元信息扩展覆盖字段约定（v1.0.124 起）

- **桌面歌词复用 `SystemLyricSyncEngine` 底座**：`DesktopLyricOverlay` 挂在 `SystemLyricSyncEngine` 里与超级岛、状态栏歌词共用同一个 `tick()` 循环（只在 `desktopLyricEnabled` 开启或窗口仍显示 `isShowing` 时才渲染，关闭立即移除 `WindowManager` 视图并释放引用，禁止服务销毁后残留悬浮窗）。歌词数据走 `SystemLyricDataSource`，同样禁止后台改 `LyricOriginTracker` 与 `Track`。
- **绘制不用 Compose**：`LyricCanvasView` 为纯原生 `View` 自绘（主行先画描边，再用互不重叠的 `androidx.core.graphics.withClip` + 预分配 `Rect` 分区画已唱主色与未唱色，行内跟唱进度由纯 JVM `SystemLyricModel.karaokeProgress` 计算：词级时间戳行按词插值、普通 LRC 行按行线性进度；超宽句按进度平滑左移）。**不要在 `onDraw` 里 `new Paint` / `new Rect`**（会触发 `DrawAllocation` lint 警告），`clipRect` 统一用成员预分配对象 + `withClip` 自动恢复。
- **触摸与拖动/穿透边界（核心交互红线）**：
  - 未锁定窗口 flags 为 `FLAG_NOT_FOCUSABLE or FLAG_NOT_TOUCH_MODAL`：只拦截悬浮窗矩形内的触摸，窗口外点击穿透到桌面/其它 App。
  - 窗口内单指拖动实时 `updateViewLayout` 并 clamp 保证至少留 56dp 可抓取区域在屏幕内（防拖丢找不回）；拖动过程中**不写 prefs**，松手 `onDragEnd` 才写 `SettingsStore.desktopLyricX/Y`；点击未移动走 `performClick()` 切换底部控制胶囊显隐（控制条 6 秒无操作自动收起）。
  - 控制条「锁定」把 `desktopLyricLocked` 写 `true` 并立即给窗口加 `FLAG_NOT_TOUCHABLE`（100% 触摸穿透，不挡任何桌面图标点击）。**锁定后窗口本身点不到**——解锁唯一入口是 App「设置 → 播放 → 桌面歌词 → 锁定位置」开关（关闭即解锁，同时保留已记忆的位置坐标）。
  - 位置坐标持久化 `desktopLyricX/Y` 默认 `-1`（未自定义过则放在屏幕高度约 68% 处）；「重置桌面歌词位置」把 store x/y 写回 `-1`，悬浮窗用 `lastAppliedSavedX/Y` 对比识别这次外部重置并立即归位，不与拖动记忆互相覆盖。
- **设置页同步不拉活 Service**：改完任何系统歌词开关/桌面歌词参数后调 `SettingsPage` 内的本地同步广播发送函数（发 `ACTION_SYNC_SYSTEM_LYRIC_LOCAL` 显式广播，`package` 限定本应用），由运行中的 `PlaybackService` 接收后 `refreshNow()`；服务未运行时由 `PlaybackService` 下次启动时按当前 prefs 自动恢复状态栏/桌面歌词（引擎有 250ms~1s 轮询兜底）。
- **元信息扩展覆盖字段（流派 / 年份 / 音轨号）**：
  - `Track` 新增 `genre` / `year` / `trackNumber` 三个默认 `""` 的字段；**所有元信息编辑依然只写 `TrackOverrideStore` App 内展示覆盖层（SharedPreferences JSON `remusic_track_overrides`），绝不写回原音频文件物理标签**（避免损坏用户原文件、避免在线曲物理不可写差异）。
  - `TrackMetaModel.Fields` 为 7 字段（`title/artist/album/albumArtist/genre/year/trackNumber` 全默认 `""`）；`TrackOverrideStore.save` 新增参数全部带默认值 `""` 兼容旧调用；恢复默认（`onRestore`）必须传全空 `TrackMetaModel.Fields()`（7 字段全 `""`）才能命中全空清覆盖分支把 7 个字段全部还原为原标签。
  - 格式校验与规范化：年份 `sanitizeYear` 只接受 1000~2999 四位整数或留空（非法弹 Toast 拦截保存）；音轨号 `sanitizeTrackNumber` 接受 1~9999 或 `N/M`（如 `3/12`），支持纯数字与斜杠两侧空格归一。在线曲目（`id <= 0`）仍走会话级 `sessionMetaOriginals` 内存覆盖，不写入本地覆盖表。
  - `TrackInfoPanel` 年份展示优先级：`track.year.ifBlank { info?.year.orEmpty() }`（覆盖年份优先，其次 MediaMetadataRetriever 探测年份），另展示专辑艺术家、流派、音轨号。
- **SettingsStore 行号基线保护补充**：新增 `const val KEY_...` 也必须放在 `companion object` **常量区最末尾**，插在中间同样会推后后面原有 setter 行号让 `UseKtx` 基线失配（本版把 `KEY_DESKTOP_*` 挪到常量区末尾后原有行号复原）。

### 3.12 参数均衡器 8 滤波器与下载命名模板约定（v1.0.125 起）

- **8 种滤波器系数与中性短路（最容易踩的坑）**：`ParamEqFilterType` 共 8 种（`PEAK/LOW_SHELF/HIGH_SHELF` 为增益型 `usesGain=true`，`LOW_PASS/HIGH_PASS/BAND_PASS/NOTCH/ALL_PASS` 为截止型 `usesGain=false`）。**绝不能再用 `abs(band.gainDb) < 0.01f` 判断一段是否直通**——低通/高通/带通/陷波在增益 0dB 时正是核心工作态！统一用 `ParamEqBand.isNeutral`（`!enabled || (type.usesGain && abs(gainDb) < 0.01f)`），`isProcessingActive`、`designParametricBiquad`、`parametricEqResponseDb` 三处已全部改用它。`ALL_PASS` 幅频恒 0dB 但改相位，属于非中性，开启即生效。
- **RBJ 公式约束**：截止型 5 种系数全部使用 RBJ Cookbook 标准式（带通用恒 0dB 峰值版 `b0=alpha, b1=0, b2=-alpha`），频率上限仍夹在采样率 45%（`fs*0.45`）防奈奎斯特畸变，Q 范围 0.3~6 保证 Jury 稳定性。UI 上非增益类型**隐藏增益滑杆**改为用途说明文案，切回增益型时保留原 `gainDb` 值不丢用户数据。
- **枚举与持久化兼容**：`ParamEqFilterType` 新 5 个枚举值**追加在末尾**（原 ordinal 0/1/2 不变），JSON 编码仍存字符串 `jsonKey`（如 `low_pass`）；`fromJsonKey` 兼容下划线、驼峰、`lpf/hpf/bpf` 等缩写；外部 Equalizer APO 数字编号 `1/2` 映射低架/高架的旧逻辑保持不变。
- **曲线预览限幅**：低通/高通阻带频响可达 -80~-180dB，`ParamEqCurve` 绘制前已 `coerceIn(-rangeDb, rangeDb)` 限幅在画布内，后续改曲线代码不得去掉该限幅。
- **下载命名模板**：
  - 纯 JVM `DownloadNameModel.buildFileName` 统一生成最终文件名，`DownloadManager.run` 在发下载任务时读一次 `SettingsStore.downloadNameTemplate`（空串走默认 `{artist} - {title}`，与历史硬编码 `艺术家 - 歌名.ext` 完全一致）。SAF 自定义目录、Android 10+ MediaStore、旧版公共目录三分支共用同一个 `name` 变量，自动全部生效，**不要在分支内另行拼接文件名**。
  - 清洗与边界规则（有单测覆盖，改规则先改测试）：非法字符 `[\\/:*?"<>|]` 与控制字符替换为 `_`；压缩连续空白；去掉首尾孤立 `-`/`_` 连接符及末尾空格/点（Windows 资源管理器硬性要求）；`{ext}` 已生成合法音频扩展名或结果已以目标扩展名结尾时**不重复追加扩展名**；总长上限 120 字符且超长只截断主体保留 `.ext`；模板清洗后为空依次回退默认模板 → `fallbackName` → `remusic_download`；未知 `{xxx}` 原样保留供用户在预览中发现拼错。
  - 保存弹窗保存时 `value.take(200)` 截断模板长度防 prefs 膨胀；`SettingsStore` 新 KEY 常量放 companion 常量区最末尾、新属性放类体最末尾。

### 3.13 音效三级页面架构、返回重开抽屉与图形均衡器约定（v1.0.135 修订）

- **入口层（Hub）与详情层分离，抽屉紧凑版与设置整页大气版分离（v1.0.135 修订）**：不在抽屉或同一长页里平铺全部推子与开关。① 播放页「音效」打开 `TrackAudioSheet` 紧凑底部抽屉：高度包裹内容（不 `fillMaxHeight`），内容为「播放倍速」卡 + `SoundEffectsHub`（紧凑 5 行 `ModuleEntryRow` 模块列表，不带 `embedded` 参数，外层 `verticalScroll` 防小屏溢出）；② 设置「音效」（`PushRoute.SoundEffects` / `PushRoute.Eq`）进入独立整页 `SoundEffectsHubPage`，使用自己的大气版式（见下条），不再与抽屉共用同一份行列表。点任意模块都走 `openPush(PushRoute.SoundDetail(section))` 压栈滑入独立详情页。
- **模块分区常量与详情页过滤**：5 个模块 key 集中在 `SoundSections`（`SoundEffectsLayoutSpec.kt`，纯 JVM 可单测）：`style` 音效风格（原声通栏行 + 10 风格网格 + 音色微调卡）、`eq` 均衡器（`GraphicEqSection` 纵向推子大卡，独立详情页传 `trackHeight = 212.dp`）、`system_eq` 系统均衡器（`system-eq` 卡）、`space` 空间与增强（`spatial-card` + `loudness-vendor-card`）、`playback` 切歌与输出（`transition-card` + `output-card`）。`SoundEffectsPage` 必传 `section: String`，`LazyColumn` 只输出对应模块的 items，不再输出 `OverviewCard` 与 `GroupLabel` 分组小标题；`ImmersiveSubPage` 标题用 `SoundSections.titleOf(section)`。`AppShell` 对非法 `section` 兜底回 `SoundEffectsHubPage`。原单页底部的 `BandValueDialog` 与 `PitchInputDialog` 放在 section 分支外，不受过滤影响。
- **模块入口行（`ModuleEntryRow`，仅抽屉紧凑版 `SoundEffectsHub` 使用）**：抽屉入口层为复用 `internal OverviewCard` + `SoundCardFrame` 包裹的 5 行模块列表（行间 `dividerLine` 缩进 50.dp 对齐文字左缘）。每行左为 `colors.primary` 10% 透明圆角方块图标底（20.dp Symbol 图标），中为 15sp Medium 模块名 + 12sp 动态状态摘要（生效中显示 `colors.primary`，未开启显示 `colors.onBackgroundVariant`），右为 `ChevronForward` 箭头；按压 `0.98f` 弹簧缩放。
- **设置整页音效大气版式（`SoundEffectsHubPage` 专用）**：① 顶部 `SoundHeroCard`（24.dp 圆角、`colors.primary` 16%→6%→`surface` 柔和主题渐变底，状态胶囊 + 仅开启时 `AnimatedVisibility` 淡入淡出的「恢复原声」主色实心胶囊 + 24sp SemiBold 当前听感大标题 + 3 列链路状态项，颜色切换走 `animateColorAsState`）；② 前 4 个模块为 2×2 宫格大卡 `ModuleTileCard`（20.dp 圆角、`surface` 底、46.dp 图标底座、16sp 模块名、最多 2 行实时摘要、底部 `soundModuleNote(section)` 功能说明小字，`adaptiveGridColumns(minCellWidthDp = 136f)` 在常规与 1.15x 字体下保持 2 列、窄屏或 ≥1.35x 大字体自动降 1 列）；③ 第 5 个模块「切歌与输出」用通栏横幅大卡 `ModuleBannerCard` 收尾。所有卡按压 `0.965f` 弹簧缩放 + 裁剪内涟漪，不做文字「展开/收起」折叠。
- **播放页音效详情返回自动重开抽屉（v1.0.135）**：播放页音效抽屉点模块时先置 `soundDetailFromDrawer = true`、再 `audioSheetOpen = false` 让位、然后 `openPush(SoundDetail(section))`。返回落位统一走 `restoreSoundDetailDrawer(restore)`（覆盖 `closePush` 退场动画完成落位与 `PredictiveBackHandler` 松手提交落位，Android 13- `BackHandler` 也调 `closePush`）：仅当 `soundDetailFromDrawer == true` 且恢复目标为 `PushRoute.TrackPage` 时重开 `audioSheetOpen = true` 并清标记；落点非 `TrackPage` 或用户手动关闭抽屉（`onDismiss`）或清栈直达（`openPushClearStack`）时清标记。从设置音效中心进入详情返回时标记为 false，不会误弹播放页抽屉。
- **ImmersiveSubPage 顶部留白读取位置红线（v1.0.136 修复）**：`LocalSubPageTopInset` 由 `ImmersiveSubPage` 内部的 `CompositionLocalProvider` 下发，默认值为 `0.dp`。**严禁在调用 `ImmersiveSubPage` 的外层函数体里提前 `val subPageTop = LocalSubPageTopInset.current`**（拿到的是默认 `0.dp`，首卡会直接顶进状态栏与顶栏重叠）；必须在 `content` lambda 内读取（如 `padding(top = LocalSubPageTopInset.current)`，或 content 首行 `val subPageTop = LocalSubPageTopInset.current`），或像 `SoundEffectsPage` 那样在 content 内调用 `body()`。v1.0.136 修复了 `SoundEffectsHubPage` 的该类问题。
- **严禁卡中卡与嵌套 `SectionCard`**：详情页统一用本文件 `internal` 的 `SoundCardFrame` / `SoundCard`（外边距 `sidePad` = miuix `12.dp` / 非 miuix `Insets.page = 20.dp`，圆角 `16.dp`，内边距 `14.dp`，表头 15sp Medium + 可选 11.5sp 副标题，可选 `trailing`）。图形均衡器的预设横排、实时读数与 10 根纵向推子全部平铺在同一张 `SoundCard` 内；系统均衡器卡同样直接平铺预设与频段行，**不再套 `SectionCard`**。
- **背景与填充色层级（适配抽屉 `OverlayBottomSheet` 与独立页）**：miuix 浅色下 `background = surface`（`#F7F7F7` 底），卡片用官方 `Card`（`surfaceContainer` 白卡）；`OverlayBottomSheet` 底色可能是 `surfaceContainerHigh`（`#F0F0F0`），因此抽屉内卡片也必须落在 `Card`（`surface`）上，卡内填充格/轨道用 `colors.surfaceVariant`，灰底内嵌面板上的胶囊/数值丸底必须显式传 `unselectedBg` / `pillBackground = colors.surface` 浮起（防止灰底灰丸隐形）；分割线用 `colors.dividerLine`。
- **防裁切与自适应栅格**：所有含文字胶囊、风格格、频段格禁止写死固定 `height`（改用 `heightIn(min = ...)`），长副标题用短标签 `soundStyleTagline`（风格副标题全文留作曲线图/详情，不在窄格里硬塞省略号）。网格统一走 `EqualWidthGrid`（`internal`，末行残格自动加等重 `Spacer` 补位，不把末行拉伸成全宽）+ `adaptiveGridColumns`（`SoundEffectsLayoutSpec.kt` 纯函数，按 `maxWidth` 与 `fontScale` 缩放 `minCellWidth` 自动降列）。频率缩写用 `compactBandFreq`（10kHz 以上取整，输出恒 ≤ 4 字符）。
- **Melox 式 10 段图形均衡器（`GraphicEqSection.kt`，v1.0.133 起）**：用户拍板放弃参数均衡器编辑器 UI（`ParametricEqSection.kt` 已删除，不再暴露曲线图、8 滤波类型、Q 值、前级或频段序号矩阵；`ParametricEqModel` / `ParamEqPresets` 底层类与 DSP 链保留用于兼容旧 `paramEqJson` 解码和既有单测）。卡结构对标 Melox `EqualizerScreen`：`SoundCard` 表头右侧「重置」+ `MiniSwitch` 总开关 → 横向 `LazyRow` 曲风预设胶囊（自定义/流行/摇滚/电子/古典/爵士/人声/重低音，选中项自动滚入可视区）→ 固定单行实时读数槽（`heightIn(min = 22.dp)`，拖动时显示当前频段频率与 dB）→ 10 根纵向推子（下排频率短标签 `graphicFreqShortLabel` 与增益 `graphicGainLabel`），轨道高由可选参数 `trackHeight` 配置（默认 `184.dp`）。滑轨采用 Melox 同款「自绘圆角轨道+圆点 + 透明官方 `VerticalSlider` 覆盖手势」结构（`valueRange = -6f..6f`、`steps = 23` 对应 0.5dB 一档、`width = railWidth` 与绘制轨道严格同宽保证圆点与触摸滑块像素级重合、`SliderHapticEffect.Step` 步进震动），绘制值在拖动时 `snap()` 跟手、预设/重置切换时 `spring` 归位，**严禁对推子区域使用 Crossfade 叠层或 animateContentSize 切换横向滑杆**。底层直接驱动 `SoundProfile.setGraphicGains(gains, smooth)`（原生 `DSP_BANDS` 10 段，`styleId = CUSTOM_ID`，持久化复用 `settings.soundStyleId` + `soundTuning` 快照，冷启动由既有 `restoreTuning` 恢复），与音效风格模块共用同一条 DSP 链。互斥顺序仍为先 `eq.bypass()` 再写 `SoundProfile`；首次接管时若旧 `paramEq.enabled` 为 true 会自动关闭并落盘 `paramEqJson` 防双层叠加染色；均衡器开关关闭走 `onBypassAll`（`AppShell.resetAllAudioToNeutral`，Hub 与详情页共用同一 lambda）确保彻底回到原声。
- **状态同步红线（非快照状态）**：`SoundProfile` 字段是 `@Volatile` 普通属性而非 Compose State，修改后不会自动触发重组。详情页通过 ① `LaunchedEffect(currentStyleId)` 同步 `syncProfileState()` ② 每次系统侧操作（`runSystemEdit`）执行完立刻调用 `syncProfileState()` ③ 页面从后台恢复重组时重读 `SoundProfile.enabled` 保持本地镜像不假亮；Hub 在组合中直接读 `SoundProfile.enabled` / `gains` 与 `eq`、`player` 的 Compose State，因参数含非稳定类型与 lambda，从详情页返回触发外层 `AppShell` 重组时即重新读取最新摘要。厂商音效探测（`VendorSound.probe`）只在 `space` 模块详情页执行，交叉淡入落盘同步只在 `playback` 模块执行。互斥顺序（先 `eq.bypass()` 再写 `SoundProfile`）与持久化语义在 `AppShell` 保持原样不改。
- **过渡与原生 miuix 组件**：开关用 `MiniSwitch`（miuix 分支内部转发官方 `Switch`），详情页标题由 `ImmersiveSubPage` 大标题承担、详情页内不再叠 `SmallTitle`；胶囊/卡片选中背景与文字颜色用 `animateColorAsState`（200~220ms tween），风格格按压缩放回弹用 `spring`，条件按钮（音调「还原」、顶部「恢复原声」）用 `AnimatedVisibility` 淡入淡出+横向伸缩，`Crossfade` 统一 `tween(220~280)` 不叠层拖慢拖动。抽屉内「播放倍速」也使用同一个 `SoundCardFrame` 框架与颜色过渡。
## 4. 数据与代码修改禁区（红线，碰了必出真机事故）

1. **绝不直接写入用户原始音频文件的标签**（不改源 MP3/FLAC 的 ID3/Vorbis 元数据文件字节）！用户对歌名/歌手/封面等的修改一律走本地覆盖层 `TrackOverrideStore` / `CoverOverrideStore`。真机原始音频文件归用户所有。
2. **删除本地音乐文件必须走 `MediaStore.createDeleteRequest` 系统确认弹窗**（经 `MediaTrackDeleter` 封装），禁止在后台悄悄 `File.delete()` 抹掉用户文件。
3. **QuickJS `*Bridge` 接口形状绝不能破坏**：
   - `LxRuntime.HttpBridge` / `LxRuntime.HostBridge` / `ScriptEngine.HttpBridge` / `ScriptEngine.HostBridge` 在 dex 中**必须保持 `interface`**（不能为了「简洁」改成普通 `class` 或合并掉）。
   - `proguard-rules.pro` **严禁添加 `-keep,includedescriptorclasses`**（此前实测会引入 NPE）；桥接口靠现有精确 keep 规则与 `@Keep`/接口保护保住。
   - 原因：v1.0.35 曾出现 R8 把桥接口合并后 debug 正常、release 脚本源全部失败的线上事故，因此 `scripts/verify_release.py` 强制检查这 4 个接口在 dex 与 R8 usage.txt 中的存在性。
4. **不主动做大爆炸式架构重写**（用户已明确否决或暂缓的方向，除非用户重新点名）：
   - 不把 `SettingsStore` 整体改成 StateFlow 架构（改动面大、回归风险高，收益不成比例）。
   - 不把 `AppShell()` 核心 2900 行闭包硬拆成几十个跨文件函数（局部状态依赖极深，拆散只会制造跨文件参数地狱）。
   - 不硬抽「万能多选公共骨架」：实测 `AllSongsPage` 是手动多选模式、`DuplicatesPage` 是按建议默认勾选（无多选开关）、`DownloadsPage` 只有 tab 选中——三者语义不同，硬抽会造出带一堆布尔开关的上帝组件。三页各自维护自己的多选/选中状态即可。
   - 旧待拍板小尾巴（未获用户明确指令前保持原状）：①~~桌面快捷方式清栈直达还是叠栈~~（已于 v1.0.122 拍板「清栈直达」落地）。（歌词逐字变色 v1.0.120 落地、v1.0.121 跨源补齐；源优先级 UI 与列表自定义封面同步已于 v1.0.119 落地。）
5. **UI 与视觉对齐 miuix 源码**：写新组件优先复用 miuix 原生组件与 `ui/design/` 下的 `Tokens`、`SubPage` / `ImmersiveSubPage`、`GlassKit`；图标从 `MiuixIcons` / `Symbol` / `MaterialGlyphs` 取，别乱用系统默认灰色边框卡片或 emoji 图标。
6. **Windows / Git / Shell 环境坑（在本机实测踩过）**：
   - 工作区规则文档在 `D:\Github\工作区域说明书.md`，动手前先读；本工程只允许改 `workhome\REmusic-Compose` 内文件。
   - 沙箱里 `git` 偶发残留 `.git/*.lock`（如 `index.lock`）：先 `tasklist /FI "IMAGENAME eq git.exe"` 确认没有正在运行的 git 进程，再删 `.lock`。
   - Windows 上批量 `git checkout` 偶发 `unable to create file ...: File exists`（文件句柄 delete-pending）：改用 `open(path, "r+b")` 覆写字节恢复，不要用 Python `text=True` 拼含 `\"` 的多行 `python -c` 命令（在宿主 shell 里引号会被吞），复杂脚本写到 `%TEMP%` 的 `.py` 文件再执行。
   - 用脚本改 Kotlin 源码时：**字符串/注释先掩码**、括号配对跳过参数默认值 `= {}`、替换标识符用单遍正则偏移拼装（不要正序改列表长度），且**每个改造阶段单独编译验证**，别一口气混改五个结构再一起调试。

---

## 5. 本地构建完整步骤（已实测通过）

### 5.1 环境事实（本机路径）

- JDK 22：`D:\files\JAVA\jdk-22.0.2`（`JAVA_HOME` 必须指向它）
- Gradle 9.6.0 launcher：`工程根\.toolchain\gradle-9.6.0\lib\gradle-launcher-9.6.0.jar`
- `GRADLE_USER_HOME`：`工程根\.gradle-home`（离线/独立缓存目录）
- aapt2 覆盖参数（本机编译必须带，否则 aapt2 解析失败）：`-Pandroid.aapt2FromMavenOverride=D:/Github/worktool/android-tools/build-tools/36.0.0/aapt2.exe`

### 5.2 复制即用的命令行构建方式（推荐）

PowerShell（或 Python 脚本里调 `subprocess.run`）在工程根目录执行：

```powershell
$env:JAVA_HOME = "D:\files\JAVA\jdk-22.0.2"
$env:GRADLE_USER_HOME = "D:\Github\workhome\REmusic-Compose\.gradle-home"

# 1) 快速编译主代码 + 单测代码（改完代码先跑这个看语法与类型错误）
& "$env:JAVA_HOME\bin\java.exe" -Xmx3g -cp ".toolchain\gradle-9.6.0\lib\gradle-launcher-9.6.0.jar" `
  org.gradle.launcher.GradleMain :app:compileDebugKotlin :app:compileDebugUnitTestKotlin `
  --console=plain "-Pandroid.aapt2FromMavenOverride=D:/Github/worktool/android-tools/build-tools/36.0.0/aapt2.exe"

# 2) 跑全量单元测试
# 把上面两个 compile 任务替换为 :app:testDebugUnitTest 即可

# 3) 打正式包与调试包（正式包开 R8）
# 任务替换为 :app:assembleRelease :app:assembleDebug
```

若使用根目录 `build.ps1`：请在 **PowerShell 7（`pwsh`）** 下运行 `pwsh -NoProfile -File .\build.ps1 -Task assembleDebug`；若提示找不到 aapt2，改用上面带 `-Pandroid.aapt2FromMavenOverride` 的命令。

### 5.3 版本号怎么改

在 `app/build.gradle.kts` 的 `defaultConfig` 中：

1. `versionCode` 每次发版 **+1**（如 271 → 272），用于避免同版本号覆盖安装问题；
2. `versionName` 按版本通道命名：自 2.0.0 正式版起正式版用标准语义版本号（如 `"2.0.0"`，tag 为 `v2.0.0`）；早期 `1.0.x` 内测迭代期使用 `"v-1.0.x.MIUI"` 格式；
3. 其它地方不需要改版本号，`verify_release.py` 与关于页都会读构建产物里的真实版本。

---

## 6. 测试与质量验收（发版前必须全过）

### 6.1 全量验收五任务

```text
:app:testDebugUnitTest :app:lintDebug :app:lintVitalRelease :app:assembleRelease :app:assembleDebug
```

本机全套约 3～4 分钟。如果终端超时限制为 5 分钟，分两次跑：先 `testDebugUnitTest + lintDebug + lintVitalRelease`，再 `assembleRelease + assembleDebug`。

验收基线（v1.0.123 实测值，后续每加一条测试把预期总数同步往上加）：

| 项目 | 达标标准 | 怎么核对 |
|---|---|---|
| 单元测试 | **528 条全绿**（98 套件，0 failures，0 errors），后续只增不减（删功能同步删测试除外） | 解析 `app/build/test-results/testDebugUnitTest/TEST-*.xml` 累加 `tests` 与 `failures+errors` |
| `lintDebug` 非基线 | **15 warnings、1 hint，0 errors**（txt/XML 口径：存量 15 个 `UseKtx` 警告与 1 条 `AutoboxingStateCreation` hint，2.0.0 新增代码保持 0 警告、0 Error） | 统计报告中 `: Warning:` / `: Error:` 行数，新增代码须保持 0 警告 |
| `lint-baseline.xml` | **199 个 `<issue>` 条目**（基线文件未改；当前命中 194 条、5 条存量旧条目暂未命中只产生 `LintBaselineFixed` 提示；按下方约定不删条目，保持 199 条） | 数 `<issue ` 标签（注意别把根标签 `<issues>` 数进去） |
| `lintVitalRelease` | `Lint found no errors or warnings` | 看 Gradle 控制台输出 |
| `scripts/verify_release.py` | **14 项全部 PASS**（包名/版本、4 个桥接口在 dex 仍是 interface 且标记函数在、R8 usage.txt 未删桥接口、`libquickjs.so` 在 arm64-v8a/armeabi-v7a 且无 x86） | `python scripts\verify_release.py --expect-version 287 v-1.0.137.MIUI`（两个数字/串改成当次版本） |

### 6.2 Lint 基线与自定义规则维护

- **什么时候允许更新 `lint-baseline.xml` 的 `<location file>`**：当你搬移了文件路径（改包名）或把函数原封不动拆到另一个新文件，AGP 按 `id + message + file` 匹配基线，原基线条目的 `file` 路径失配就会暴露成「非基线 warning」。
  - **正确做法**：从 `lint-results-debug.txt` 找出这些「非新增、只是换了文件位置」的条目，到 `app/lint-baseline.xml` 里把对应 `<issue>` 的 `file` 更新为新路径（行号 `line=` 偏差 AGP 有容差，或同步修正为新行号），使基线条目数仍保持 199（`<issue ` 计数，注意别把根标签 `<issues>` 数进去）、非基线回到存量水平。
  - **错误做法**：为了让 lint 通过，把新引入的真 Error 直接塞进 baseline 充数——禁止这么做。新写的代码必须 0 lint error。
- **自定义 Lint 规则 `ModifierParameter`**：项目 lint 检查要求**带默认值的参数不能排在无默认值参数前面**（常见出现在 `modifier: Modifier = Modifier` 之后跟了没默认值的参数）。新增页面参数时：所有无默认值参数放前面，`modifier` 和其它带默认值参数放后面。
  - 例如 `SettingsPage(actions: SettingsCallbacks, ...)` 中 `actions` **故意不加默认值**且放在签名最前，既符合该规则，又强制所有调用处显式传入回调包。

---

## 7. 代码风格与结构治理约定（v1.0.111～v1.0.115 一路收拢下来的规矩）

1. **import 卫生**：禁止通配 import（`import xxx.*`）；新增或移动类后，用 `compileDebugKotlin --rerun-tasks` 看编译器 `w: ... Unused import` 警告，清到 **Unused import = 0**；import 块按字母序排序去重（块与 `package` 之间空一行，块与类声明之间空一行）。
2. **目录摆放按职责归位**：`data/` 根目录只留 `Models.kt` 和 `SettingsStore.kt`；新数据类放进 `data/library|lyrics|online|track|download|backup|unlock|util|net|stat|report|plugin|ai|lastfm|musicfree|playlist|share` 对应子包；播放器组件进 `feature/player/`，纯曲库页进 `feature/library/`，避免哪个文件夹都塞爆。
3. **包内声明顺序**：
   - `AppShell()` 保持 ①～⑧ 分区注释，不跨分区挪动局部状态声明；
   - 类/对象内部成员保持「属性/companion/公开函数在前，`private fun` 私有实现函数统一归拢在类的后部」的习惯；移动 `private fun` 时必须连同它上方的 KDoc 与 `@注解` 整块一起搬，不拆散注释与函数。
4. **注释与命名说人话**：关键非显然逻辑写简短中文 KDoc 说明「为什么这么做」和踩过的坑（像 `TrackDetailLyrics` 的 5 秒回正、QuickJS 桥接接口保护），不写「定义一个函数用来设置数据」这种废话注释。提交信息用 `类型: 中文摘要 (v1.0.x)`（如 `refactor: ...`、`feat: ...`、`fix: ...`）。

5. **设置枚举下拉与输入框统一官方组件（v1.0.164 起）**：
   - 多值枚举选项（配色、对齐、词源优先等）一律用 miuix 官方 `WindowDropdownPreference`（参考「个性化 → 封面形状」，点行尾小箭头弹出独立圆角小菜单、选中即收起并同步当前值），**禁止用 `ArrowPreference` 点击循环盲切值**；确需进入二级页的选项保留跳转箭头说明。
   - 文本输入框用官方 `TextField` 的 `label`（配 `useLabelAsPlaceholder = false` 使非空标题上浮、空值显示标题，**不要传 `label = ""` 造成框内无提示**）与官方 `trailingIcon` 槽位放清空/撤销重做按钮（不在 `Box` 外层叠按钮遮挡输入文字）；多行歌词用 `lineLimits = TextFieldLineLimits.MultiLine(...)`；输入框底色与分组卡片底色拉开亮度差（卡片用官方 `Card` 的 `surfaceContainer`，输入框 `backgroundColor` 在其上加深/提亮）。
6. **显式保存表单与扩展子面板规范（v1.0.165 起，对齐官方 miuix-skills）**：需要确认写入的密钥、URL 等字段用 `ArrowPreference` 行摘要 + 官方 `OverlayDialog` + `TextField`（`label` + `useLabelAsPlaceholder = false`，不放额外 `placeholder` 参数——miuix `TextField` 无此参数）；草稿 `TextFieldState` 放页面级稳定作用域，只在打开时从已保存值初始化，`onDismissRequest`（取消、遮罩、系统返回）共用关闭逻辑且不写入；校验红字放输入框下方，底部「取消 / 确认」等宽 `weight(1f)` + `spacedBy(12.dp)`，主操作用 `textButtonColorsPrimary()`、破坏性确认用 `textButtonColors(color = colors.error, textColor = Color.White)`；删除/退出前弹确认说明影响范围。扩展能力中心采用总览目录 + 页内子面板：`BackHandler(enabled = 子面板非总览 && LocalPushLayerActive.current)` 先退回总览，并用 `key(section)` 让各子面板顶栏展开态与滚动位置独立从头开始。
7. **扩展能力页徽标口径（v1.0.167 用户拍板更正，替代 v1.0.166 单色方案）**：扩展能力总览（Hub）5 个入口选项条保留彩色底块 `SettingsBadge` 彩绘徽标，定稿图案/配色为：Last.fm `SoundWave`+橙（`BadgeColors.Orange`）、MusicFree `Widget`+蓝（`BadgeColors.Blue`）、LISTEN.moe `Mic`+粉（`BadgeColors.Pink`）、AI 歌曲解读 `MagicWand`+紫（`BadgeColors.Purple`）、局域网网页遥控 `UniversalRemote`+青碧（`BadgeColors.Cyan`）；5 个二级子面板内的彩色 `SettingsBadge` 与 `SettingsDivider` 保持 165 原样，**不要**把子面板徽标改成单色线稿，也**不要**再引入 `ExtRowIcon`/`ExtRowDivider`。共享 `SettingsBadge`/`SettingsDivider` 与其他徽标页（歌词设置、个性化、设置主页/下载备份、关于页）均不动。全项目 UI 规范审查清单见 `docs/UI审查改动项-miuix-skills-166.md`（已于 2027-01-01 按用户拍板完结归档：`01–15`、`18`、`19`、`20.1`、`20.2` 已落地，`20.3`/`20.4` 按结论保留现状，`16`、`17` 拍板不做；后续勿再把其中条目当未做待办主动推进，勿把用户既定视觉与外壳拍板当违规推翻）。

8. **miuix 弹窗退场与返回分发口径（v1.0.168 起）**：`OverlayDialog` / `OverlayBottomSheet` 关闭必须改本地 `show = false` 让官方动画跑完，退场清理放在 `onDismissFinished`（不要在 `onDismissRequest` 里直接销毁调用方条件节点或清空内容文本）；用本地 `cancelled` 布尔区分确认与取消，退场期间禁用按钮并防重复提交。列表/底表内子状态返回优先用同体系 `androidx.navigationevent.compose.NavigationBackHandler`（同优先级 overlayHandlers LIFO，后组合者先拿到返回，内容里组合即可压在底表自身 handler 前），普通二级页局部状态用 `BackHandler(enabled = 内部状态非空 && LocalPushLayerActive.current)` 防止常驻栈内被覆盖的隐藏页抢返回。

9. **弹窗草稿预览、分组标题与无障碍语义（v1.0.169 起，按用户拍板）**：
   - 实时预览类微调弹窗（如状态栏歌词「位置微调」）用纯内存预览草稿层（`SystemLyricOffsetPreview`）供悬浮窗绘制，**拖动与「恢复默认位置」只改草稿和发服务刷新广播，绝不写 `SettingsStore`/SharedPreferences**；点「完成」才先写存档再清预览后广播，取消、遮罩、系统返回与 `DisposableEffect` 兜底统一清预览回滚到打开前的存档值。需要退场的 `OverlayDialog` 继续在退场期挂 `NavigationBackHandler` 吞返回防穿透。
   - 分组标题统一走 miuix 官方 `SmallTitle`（14.sp Bold `subtitle` token、`onBackgroundVariant`、上下 8.dp）或保留右侧操作槽的 `Row` + `subtitle` 左标题；`insideMargin.start` 要把父容器已计入的水平边距算进去，与下方卡片行首真实起点对齐；空组连同标题与间距一起去掉。关于页 `GroupTitle`、我的页 `MySectionHeader`、扩展总览卡头属已定稿外壳，不在此列。
   - 裸 `Modifier.clickable` 必须显式传 `role = Role.Button`（或换官方 `Button`/`TextButton`，它们自带 `Role.Button` 语义与 48.dp 热区）；横向 chip 胶囊行只补 `role` 不撑高既定行高。

10. **方向图标 RTL 单次镜像与拖拽自动滚动（v1.0.170 起）**：
   - 上游 `VariableSymbolPainter` 不读 `LocalLayoutDirection`、`Symbol.toImageVector` 固定 `autoMirror=false`，方向类图标（返回 `Back`、前进 `ChevronForward`）由使用方调 `Modifier.mirrorIfRtl()`（`ui/design/DirectionalIconMirror.kt`）在 RTL 下用 `graphicsLayer { scaleX = -1f }` **水平镜像一次**，LTR 下原样返回零开销。只镜像方向图标：`ExpandMore` 等下拉箭头（如 `SettingsGroupRow` 展开态，用 `mirrorIfRtl(enabled = !entry.expandable)` 关闭）、媒体播放控制键、非方向图标不要翻。关于页 `AboutPage.kt` 与「我的」页 `MyPage.kt` 属用户冻结外壳，改动需先拍板。
   - 自研长按拖拽列表做边缘自动滚动统一复用 `ui/design/ReorderAutoScroll.kt`：① 速度用 `computeDragEdgeScrollVelocity` 按手指深入上下热区的比例平滑计算，位移用 `dragEdgeFrameDelta` 按**真实帧间隔**换算（钳制单帧最多 64ms，防 120Hz 高刷屏速度翻倍与卡顿恢复跳变）；② 只按 `LazyListState.dispatchRawDelta` 实际消费位移（非 0）驱动换位补偿，滚到尽头不空滚也不堆积残余偏移，热区避开顶栏与底部安全区 `contentPadding`；③ 「`translationY` 相对槽位偏移」模型（`SourcePrioritySheet`、`LocalPlaylistsPage`）必须把实际滚动位移喂回与手指 `onDrag` 共用的增量函数抵消位移，保证被拖行钉在手指下方不跳变；「按手指视口坐标命中」模型（`QueuePage`）滚动后直接按当前 `visibleItemsInfo` 重算目标格。拖拽闭包里的目标行下标一律用 key/id 从当前列表状态动态查，禁止捕获 `itemsIndexed` 的陈旧 `index` 参数。
11. **miuix-glass 锚点气泡宿主与顶栏图标按钮口径（v1.0.171 起）**：
   - `GlassIconDropdownMenu` / `GlassTransformPopup` 等官方玻璃弹层必须与锚点共享同一个根 `BoxScope`：直接放在 `ImmersiveSubPage` 的 `overlay`（全屏根 `Box` 作用域）里，或封装为 `BoxScope` 扩展函数后在 `overlay` 内直调；**严禁在弹层函数体外层再包一层普通 `Box { ... }`**——组件内部宿主层用 `Modifier.matchParentSize()` 铺满父容器，`matchParentSize` 子项不向 `wrapContent` 父 `Box` 贡献尺寸，多套一层裸 `Box` 会把它量成 `0×0`，导致状态已切为展开但面板和遮罩都缩在 `0×0` 内画不出也点不到（v1.0.171 全部音乐/文件夹排序气泡根因）。`backdrop` 传 `LocalSubPageBackdrop.current`。
   - 顶栏 `actions` 槽内的同排按钮统一用官方 `GlassIconButton(size = 36.dp)` + 内部 `20.dp` Symbol `Icon`（`tint = colors.onBackground`），按钮之间用 `Spacer(Modifier.width(8.dp))` 分隔（`GlassTopBar` 的 actions Row 本身无 `spacedBy`）；点击给 `HapticFeedbackType.Confirm` 触感，并提供明确 `contentDescription`。不要把同排按钮一半做图标一半留长文字（如「播放」「选择」文字按钮挤在排序图标旁）；多选态顶栏同样不挂文字按钮（自 v1.0.173 起）：全部音乐进入多选后顶栏只保留「已选 N 项」标题与左上返回，原顶栏「全选/取消全选」「完成」全部收口到底部多选卡片，其中「完成」改称「取消」。
   - 多选态底部操作条等悬浮动作容器统一用官方 `Card`（20.dp 圆角实色卡片底，不裸贴 `background` 色块、不用透明底让列表文字穿透串行），配 `AnimatedVisibility`（`fadeIn/fadeOut` + `slideInVertically/slideOutVertically`）平滑浮入浮出；内部主次动作按钮等宽 `weight(1f)` 对称并排、间距 10.dp，分别用官方 `ButtonDefaults.buttonColorsPrimary()`（主操作实心主色）与 `ButtonDefaults.buttonColors()`（次操作中性色），不自绘 `primary.copy(alpha = ...)` 浅蓝块（禁用态交由官方配色处理），选中数量等状态由顶栏标题承担、不在底栏角落再塞孤立小灰字（v1.0.172 定稿）；多选操作项扩充到 4 个及以上（如「全选/取消全选」「加入队列」「取消」「播放所选」）时用 **2×2 两行网格、每行两枚 `weight(1f)` 等宽按钮并排**（间距 10.dp，标准 14.sp 字号不折行），主色实心按钮只保留一枚主操作（v1.0.173 定稿，替代单行三/四列挤压排法）。
12. **超级岛歌词前置门禁与 XMSF 白名单绕过（v1.0.173 起，按用户点名 Root/Shizuku 拍板）**：
   - **禁止裸开假超级岛**：澎湃 OS 对焦点通知（`miui.focus.param`）有应用白名单限制，非白名单应用若不绕过校验会被系统 `filterWhenNoPermission` 默认降级成通知栏普通卡片。因此「超级岛歌词」开关开启前必须经 `SuperIslandGate` 判定：小米/红米 HyperOS/MIUI 系统 + 系统通知权限开启 + 具备 **Shizuku 已授权** 或 **Root 可用** 至少其一绕过通道；任一不满足必须保持 `superIslandOn = false` 与 `SettingsStore.superIslandLyricEnabled = false` 并弹官方 `OverlayDialog` 逐项说明缺失项与引导按钮。
   - **系统权限入口常驻**：「焦点通知权限」`ArrowPreference` 常驻显示在开关卡片内（不放进 `SettingsExpand` 折叠区），跳转 `Settings.ACTION_APP_NOTIFICATION_SETTINGS`（API 26+，低版本回退应用详情页）直达本应用通知设置，方便用户手动开启系统「焦点通知」权限。
   - **白名单绕过安全边界（v2.0.0 加固）**：`SuperIslandPrivilegeHelper.publishWithBypass` 通过 `networkMutex`（显式 `lock()` + `try/finally unlock()`，不在锁内套非 suspend `withLock`）与 `dispatchGeneration` 实现**连续断网窗口模型**：窗口内新歌词递增代数并复用同一断网窗口发最新句，最后一句稳定 120ms 无更新才恢复 `rule=0`；取消/暂停/停机走 `NonCancellable` 恢复。Shizuku 路径优先 `ShizukuBinderWrapper` + `compileOnly(project(":hidden-api"))` 强类型 `IConnectivityManager` / `INetworkManagementService` 接口 `invoke-interface` 直调（适配 Android 16/17 反射抹除隐藏方法限制），兜底反射**只做精确 `(int,int,int)` 签名匹配，严禁 Int↔Boolean 互转**（防阻断 2 变 Boolean true 放行的语义反转）；**只针对 `com.xiaomi.xmsf` 单包 UID**（OEM chain 9）阻断，绝不碰播放器自身网络。Root `iptables` 恢复用循环 `-D` 删净，且在 `super_island_guard` prefs 持久化阻断标记，服务启动时 `selfHealLeftoverFirewall` 自愈合清理进程被杀遗留的断网规则。
   - **Root 不假可用与宁可不发不降级**：Root 门禁必须真实执行 `su -c id -u` 验证通过（记录 `root_verified_cache`），非交互检查只看已验证缓存、绝不只看 `su` 文件存在或主动 fork `su` 弹窗；Root 阻断非 0 立即清除授权缓存。若阻断未成功，`publishWithBypass` 返回 `false` 且**绝不发普通通知冒充超级岛**；运行期连续投递失败达 **3 次自动熔断关闭开关**并主线程 Toast 告知（注意调用 `publishWithBypass` 等 suspend 时必须用 `runCancellableCatching` 或重抛 `CancellationException`，**严禁裸 `runCatching` 吞掉协程取消把正常取消误判为失败**）。
   - **新依赖与权限配套**：`dev.rikka.shizuku:api` / `provider`（13.1.5）与 `org.lsposed.hiddenapibypass:hiddenapibypass`（6.2，`minSdk=1`）；Manifest 声明 `moe.shizuku.manager.permission.API_V23`、`queries` 包 `moe.shizuku.privileged.api`、`ShizukuProvider`（authority `${applicationId}.shizuku`）与 `moe.shizuku.client.V3_SUPPORT` meta-data；`proguard-rules.pro` 保留 Shizuku 与 HiddenApiBypass 类；涉及 API 26/28+ 调用必须做 `SDK_INT` 版本守卫或关闭 stdin 等 API 1 兼容写法，**不往冻结的 `app/lint-baseline.xml` 塞新条目**。
13. **功能前置条件分级门禁规范（v2.0.0 起，全量盘点见 `docs/前置条件盘点与大检查-2.0.0.md`）**：
   - **外部模块服务门禁（如 SuperLyric 推送）**：只要求 Android 8.0（API 26）+ 外部 SuperLyric 服务在线可用且未拒绝授权（`SuperLyricBridge.checkAvailability()`）；**不得给推送端设本机 Root/Shizuku 门槛**（Root/LSPosed 是外部模块自身的要求）。开关开启前做交互式检测，未达标保持开关与存档为 `false` 并弹官方 `OverlayDialog` 说明引导；进入页面做非交互自纠历史假开启（不弹窗）。
   - **Root/Shizuku 特权门禁（如自研超级岛）**：仅限真正需要跨应用特权通道的功能；开关必须按门禁判定开启，未达标不假开、不静默降级冒充目标效果。
   - **普通系统权限门禁（状态栏/桌面歌词、曲库扫描、覆盖写回等）**：状态栏与桌面歌词本质为悬浮窗，前置只有 `Settings.canDrawOverlays`；除 `onClick` 开启前检测外，还必须用 `LifecycleEventEffect(Lifecycle.Event.ON_RESUME)` 监听用户从系统设置页返回及外部撤销权限，自动自纠开关状态并在未授予返回时 Toast 说明；**不得误加 Root/Shizuku 门槛**。
   - **能力探测门禁而非权限门禁（系统均衡器 `PresetEq`）**：以 `Equalizer(0,0)` 常驻句柄真实创建并可用（`setEnabled` 返回 `Boolean`）为准；只有真挂载成功才落盘 `eqEnabled=true` 并 `closeDspStyle()` 让内置 DSP 退出，挂载失败必须回滚开关、保留内置音效并 Toast 说明（冷启动恢复与拖频段回调同样遵守）。
   - **纯本地行为开关与云备份红线**：解锁页「覆盖原文件/备份/自动替换」、脚本启停、主题外观等纯本地偏好不设权限门槛；云备份/换机规则（`backup_rules.xml`、`data_extraction_rules.xml`）必须排除账号 Cookie、Last.fm Session、AI Key、插件凭据等敏感 SharedPreferences。
---

## 8. 发版、APK 归档与文档同步流程（每次发版照此走一遍）

### 8.1 APK 命名与归档（铁律）

- 根目录永远只放**当前最新版本的三件产物**（不入 git，gitignore 已排除 `*.apk`/`*.sha256`，通过 GitHub Release 分发）：
  - `REmusic-v2.0.0-release.apk`（正式包：复制自 `app/build/outputs/apk/release/app-release.apk`，**原生开启 R8 的包，不跑任何二次体积压缩/repack 脚本**）
  - `REmusic-v2.0.0-debug.apk`（调试包：复制自 `app/build/outputs/apk/debug/app-debug.apk`）
  - `REmusic-v2.0.0.sha256`（UTF-8 无 BOM、LF 换行，两行格式：`<小写sha256哈希>` + **两个空格** + `<文件名>`）
- 发新版时把**上一版的这三件**整体移入 `archive/apk/vX.Y.Z/`（例如 v2.0.0 发版时把 v1.0.173 三件移到 `archive/apk/v1.0.173/`），**不要删除历史正式版 APK**。

### 8.2 需要同步更新的 7 份文档

以下文档每次发版都更新，日期用当天日期（其中 3 份被 gitignore 仅本地保留，4 份入 git 仓库）：

| 文件 | 是否入 git | 追加内容与格式 |
|---|---|---|
| `README.md` | 是 | 顶部 `version` 徽章（涉及 Miuix/Media3 升级时同步对应徽章）、「关键配置」表的 Miuix/Media3 版本与 `versionCode / versionName` |
| `docs/策划案.md` | 否（gitignore） | 在末尾追加一行 **3 列**表格：`| <versionCode> | <versionName> | 本次改动摘要 |`（注意真实文件只有 3 列；原文件末尾换行先 `.rstrip("\r\n")` 再补 `\n\n`，且保留原文件 CRLF/LF 风格） |
| `docs/回归清单.md` | 否（gitignore） | 末尾追加 `## vX.Y.Z.MIUI 回归清单` 小节：按本次改动点列「重点回归路径」（哪些页面要点、预期表现是什么），方便用户拿真机逐项核对 |
| `docs/优化待办清单.md` | 是 | 末尾追加 `### vX.Y.Z（<versionCode>）标题完成记录（YYYY-MM-DD）`：记录用户拍板了什么、做了什么、明确没做/放弃什么及原因、验收数据与 sha256 |
| `docs/Halcyon-Megurine功能拆解与借鉴路线.md` | 是 | 末尾追加 `### 补充记录：...（vX.Y.Z / <versionCode>，YYYY-MM-DD）`：记录本轮对 UI/功能借鉴路线的影响（纯工程治理也说明「无交互变化」） |
| `docs/会话压缩稿.md` | 否（gitignore） | 给下一会话看的交接快照：写清本轮完成项、关键事实、未拍板禁做项、本地 commit 占位 `__COMMIT_HASH__`；commit 后用 `git rev-parse --short HEAD` 的真实哈希替换该占位符 |

另外根目录 `README.md` 顶部保留了指向本 `CONTRIBUTING.md` 的入口链接；对外 Release 说明若需撰写，按「优化/增加/修改」简明列点，不写 AI 腔长段套话（可参考 GitHub `Gz3192019` 下本仓库既有发布格式）。

### 8.3 Git 提交流程（默认只本地 commit，不 push）

- **用户明确要求推送前，只在本地 `git commit`，绝不自动 `git push` 到 GitHub**（仓库 GitHub 同步历史上也有用 `gh` API 推送的方式，未经要求不动远端）。
- **用户明确要求发布正式版到 GitHub 时**（如 v2.0.0 正式版）：先确认 `git push origin main:main` 为普通 fast-forward（严禁 `--force`，不动其它分支），随后用 `gh release create v<versionName> <根目录 release.apk> --repo Gz3192019/REMusic --title "v<versionName>" --target main --latest --notes-file <说明文件>` 创建**非 prerelease 正式 Release**（Release 说明用「增加/优化/修复」短句，不写 AI 腔），并用 `gh release view` 核实 tag、Latest 状态与资产 URL。
- 提交步骤：

```powershell
$git = "D:\Github\worktool\开发环境\PortableGit\cmd\git.exe"
# 若报 .git/*.lock 存在，先确认无 git.exe 进程再删锁
& $git add -A
& $git -c gc.auto=0 commit -m "refactor: 你的本次摘要 (v1.0.xxx)"
```

- commit 成功后：取 `git rev-parse --short HEAD` 哈希回填 `docs/会话压缩稿.md` 里的 `__COMMIT_HASH__`；执行 `git status -sb` 应为干净的 `## main`（`docs/会话压缩稿.md` 是 gitignore 文件，改它不会让工作区变脏）。

---

## 9. 一句话工作流总结

> **接任务先读说明书/工作区规则 → 定位对应功能包（别在 `data/` 根堆文件）→ 逻辑下沉纯函数并写单测 → 用 §5.2 的离线 `java` 命令编译与跑全量测试/lint → 改版本号打包并跑 `verify_release.py` → 归档上一版 APK 三件并放新版三件 → 更新 5 份文档与本说明书 → 本地 commit 回填哈希 → 交付 APK 给用户真机自测。**

### 3.14 扩展能力中心、本地自建歌单与扩展元信息约定（v1.0.130 起）

- **入口与路由**：设置主页「扩展」分组新增「扩展能力」入口（`SettingsCallbacks.onOpenExtensions` → `PushRoute.Extensions`）。`PushRoute` 总数 32 个（域 1 播放与音效 4 个含 `SoundDetail`，域 3 歌单 5 个含 `LocalPlaylists`，域 5 源与插件 3 个含 `Extensions`）。扩展中心 `feature/settings/ExtensionsPage.kt` 为单 `LazyColumn` 连续滚动的官方 miuix 分组页（禁加分段 Tab）。
- **MusicFree 插件沙箱（与 LX 沙箱隔离）**：`data/musicfree/`（`MfModel` 纯 JVM 模型与 SSRF 拦截 / `MfPluginStore` 落盘与源码隔离存储 / `MfShim` axios+cheerio 桥 / `MfRuntime` WebView 沙箱池，最多 LRU 6 个 Session、单插件 `Mutex` 串行与 25s 超时、关文件/Content 访问）。搜索结果的 `OnlineSong.extra` 带 `mf:<pluginId>` 前缀，与 LX 插件共用 `Source.PLUGIN` 但解析与歌词均按前缀分流，互不干扰；`AppShell` 启动时调用 `MfRuntime.attachAppContext(context)`，停用/删除插件会立即 `invalidate` 释放对应 WebView。不支持依赖 Node 原生模块（如完整 `crypto-js`/`buffer` 原生实现）的插件。
- **本地自建歌单**：`data/playlist/LocalPlaylistModel.kt`（纯 JVM，与 `OnlineTracks` 完全一致的负 id 公式，JSON 与 m3u8 导入导出——m3u8 每行附 `#EXT-X-REMUSIC:<compactJson>` 供本 App 无损回导，标准播放器也能读基础 m3u8）；落盘 `LocalPlaylistStore`（`filesDir/local_playlists.json`，`AtomicWrite.text`）；页面 `feature/playlist/LocalPlaylistsPage.kt`（固定行高 68dp 长按半行步进拖拽排序，`onDragEnd` 批量落盘；在线曲经 `Resolve.attempt` 解析后混排播放）。「我的」页入口卡进入，曲目长按菜单 `TrackActionSheet` 可直接「加入本地歌单」。本地自建歌单与 `OnlineTracks` 线上引用歌单完全独立。
- **扩展元信息与歌词覆盖**：`Track` 与 `TrackMetaModel.Fields` 增 `composer` / `lyricist` / `rating`（0 = 不覆盖，1~5 有效；沿用「留空/与原值一致即不覆盖」规则）。自定义歌词文本覆盖独立存 `TrackOverrideStore.saveLyric / lyricFor`：`AppShell.loadLyricsFor` 与 `SystemLyricDataSource.loadLyrics` 在缓存判断之前短路返回 `LyricsLoader.parseText(overrideText)`，**不写回歌词缓存**，因此取消覆盖后原网络/本地歌词缓存自动恢复；`onSave` 第二参 `String?` 为 `null` 表示未改歌词。物理写回音频原文件标签**明确不做**（Android 11+ MediaStore 写权限与原文件损坏风险，坚持 App 内覆盖层）。
- **超级岛分享卡片（第 9 口收官）**：`play/IslandShareProvider.kt` 包装原 `DefaultMediaNotificationProvider`（只重写 `createNotification` 与 `handleCustomCommand`），媒体通知 `extras` 塞 `miui.focus.param.media` 的 `shareData`；网易云/QQ/酷我直链优先，其它源后台走网易云 `OnlineSearch` 匹配链接并缓存（上限 512），回主线程核对曲目未变后静默 `notify` 更新。开关 `SettingsStore.islandShareEnabled`（默认 true）。
- **音效预设与图形 EQ**：v1.0.133 起参数均衡器改为对标 Melox 的 10 段图形均衡器 `feature/settings/GraphicEqSection.kt`（频段/增益模型在 `play/dsp/GraphicEqPreset.kt`，旧 `ParamEqPresets` / `ParametricEqModel` 仅作底层持久化兼容保留）；`play/PresetEq.kt` 存音效页预设，套用走既有 `onChange(config, false)` 持久化链路。

### 3.15 代码审计后新增的硬约定（v1.0.138 起）

- **挂起链路禁止裸 `runCatching`**：任何 `runCatching { ... }` 里若可能调用 `suspend`（含间接调用阻塞 IO 的 `withContext` 代码），一律改用 `data/util/Cancellable.kt` 的 `runCancellableCatching`，保证协程取消时 `CancellationException` 原样抛出（禁止被 `Result.failure` 吞掉导致取消失效/卡住加载框）。纯同步的阻塞调用（如 `PlaylistHub` 的 recommend/daily）不受此限。
- **下载任务表并发约束**：`DownloadManager.jobs` 是 `mutableStateOf<List<DownloadJob>>`，**所有读写必须在 `synchronized(jobsLock)` 内**；状态流转统一走 `transition(id, fromStates, transform): Boolean`（带前置状态校验，避免取消后被进度/完成回调覆盖），`updateProgress` 只在 `RUNNING` 时写，`persistNow()` 在锁内取快照投递 `saveScope` 单并发保序。`enqueue` 去重与插入同一临界区，id 仅入队成功才递增。新增回调用 `runCancellableCatching` 而非 `runCatching`。
- **SAF 文档删除**：`DownloadManager.deleteDownloaded` 删除 `content://...documents/tree/.../document/...` 必须经 `DocumentsContract.isDocumentUri` → `deleteDocument` → 异常回退 `DocumentFile.fromSingleUri(...).delete()`；直接 `contentResolver.delete` 对 SAF 树内文档会抛 `UnsupportedOperationException` 留下孤儿文件。
- **外部标识拼路径前过滤**：`ScriptStore.safeId(raw)`（仅保留字母数字 `_` `-`，截 64）用于安装落盘文件名与 `remove(id)`；`MfPlugin.isValidPluginId(id)`（仅 ASCII 字母数字 `_` `-`，长度 ≤128）在 `fromJson` 校验、`sourceFile(pluginId)` 统一收口，不合法返回 `null`。
- **内置脚本/外部源地址**：内置网易云脚本取流必须用 `https://music.163.com/api/song/enhance/player/url/v1`（少 `song/` 会 404）；改动 `ScriptStore` 内置脚本必须同步升 `Builtin(version = n+1)` 与脚本头 `@version`，并改 `ScriptStoreBuiltinTest`。`LxSources` 两条 shiliu 独立源跟随上游改名后的真实文件名：`.../shiliu6924/lx-music-source/main/星海3.2.23.js`、`.../main/墨澜2.4.0.js`（上游再改名会 404，发版前用 `curl.exe -I https://gh-proxy.com/<url>` 抽查）；`LxSources.fetch` 超时回空，`download` 在 raw 失败时自动改走 `https://gh-proxy.com/<url>` 镜像。目录源优先挑作者维护的稳定别名（`lx-source.js` 等），避免文件名带版本号。
- **源健康**：`SourceHealth.recordSuccess` 会同时清空 `lastReason = ""`，UI 不残留旧失败原因；`recordFailure` 才写原因并累计熔断。`Resolve.searchCandidates` 第二轮纯歌名搜索阈值是 `out.size >= limit`（不是 `MAX_CANDIDATES`），小 `limit` 跨源调用不再多打一轮。
- **接口有效性复核工具**：`scripts/` 下临时探测脚本与 `tools/*.py` 可在发版前抽查各平台接口（网易云/QQ/酷狗/酷我/咪咕/GD/ListenMoe/iTunes/DeepSeek 等）；本轮实测结论见 `docs/优化待办清单.md` 的「外部接口实测记录（2026-12-28）」。已知天然不稳（代码已兜底，勿当回归失败）：酷我移动歌词常返回 301、酷我网页歌单未带 `kw_token` 报 illegal、酷狗 play getdata 匿名 20010、网易云日推未登录 301、raw.githubusercontent 直连时好时坏。
- **扩展中心 5 模块后台归属**：Last.fm（`LastFmModel` 纯 JVM 签名与 `ScrobbleAccumulator` + `LastFmClient` 凭证/暂存队列 200 条 7 天过期）与局域网网页遥控（`play/web/` 纯 JDK `ServerSocket` 从 18880 起尝试 20 端口、token 校验、只路由 `/` `/api/state` `/api/cmd`）统一由 `play/ServiceExtensionHost.kt` 挂在 `PlaybackService` 的 `serviceScope` 生命周期内（每 5 秒在主线程采样 `mediaSession?.player` 跟随 crossfade 切 player，跳过 `format=="RADIO"` 直播流；`onDestroy` 停 ServerSocket）。UI 开关网页遥控后调 `PlaybackService.notifyWebRemoteChanged()` 即时启停，监听 URL 经 `ServiceExtensionHost.activeWebUrl` 状态同步给二维码。LISTEN.moe 用官方 `fallback` 流 + GraphQL `playStatistics` 拉最近曲目（非 WebSocket 实时曲）；AI 解读走 OpenAI 兼容 `/chat/completions`（12s 连接 / 45s 读超时、64 条缓存）。MV / 动态封面路线明文暂不做。

### 3.16 Miuix 依赖升级约定（v1.0.139 起）

- **六件套必须同版本齐改**：`miuix-ui`、`miuix-blur`、`miuix-squircle`、`miuix-glass`、`miuix-icons-symbol`、`miuix-preference` 在 `app/build.gradle.kts` 中锁定同一版本号（当前 `0.9.5-rc08`；`miuix-preference` 自 v1.0.140 起接入，提供 `SwitchPreference` 等官方设置组件）；`icons-symbol` 必须显式声明（内置图标与 `rememberSymbolPainter` 宿主）。升级前核对 Maven Central `top.yukonga.miuix.kmp:<artifact>/maven-metadata.xml` 的 `latest/release` 与 pom 要求的 compose/kotlin 版本（rc08 仍为 foundation 1.13.0 + kotlin-stdlib 2.5.0）。
- **升级前先读上游 Release Notes 的 Breaking Changes 并逐条 grep 本仓**：rc07 移除了 `GlassShape.smoothing`/`GlassDefaults.Smoothing`（改 `extension`/`Extension`）、`ColorPalette.indicatorRadius`，并重命名/删除 5 个 Symbol 图标（`BankCards→BankCardFill`、`BookmarkSelected→BookmarkFill`、`SelfieLine1→Selfie`、`WeatherForecastPlay→StartFill`、删 `FingerprintFacePassword`）。rc08 对 199 个 Symbol 做名归一/去重（本工程涉及 `Music1→Music`、`Album1→SmartAlbum`、`ExpandMore1→ExpandMore`、`Sort1→Sort` 为纯改名（encodedData 像素一致），另 `Remove1` 上游实为导出图、rc08 正名 `Export`，队列移除真正要的减号圆圈是 `RemoveCircle`；另删重复 `Recent`、增 `Font`）。注意工程图标为逐个 `import top.yukonga.miuix.kmp.icon.symbol.X` 配 `MiuixIcons.Symbol.X` 使用，改 Symbol 名必须同步改显式 import 并对连续 import 块排序去重。升级后跑 `compileDebugKotlin --rerun-tasks` 确认 `Unused import = 0` 且不新增弃用告警，再走标准单测/lint/发版流程。
- **本地参考仓库（`D:\Github\Example\UI组件库\miuix`）更新注意（Windows）**：git pull 若报 `index.lock exists` / `unable to create file ...: File exists`，先确认无 git 进程后删 `.git\*.lock`，用 PowerShell 预删 `git diff --name-only HEAD origin/<branch>` 列出的差异文件，再 `reset --hard origin/<branch>`；残留未跟踪文件用 PowerShell 按 `git ls-files --others --exclude-standard` 删除（`git clean` 在此环境可能删不掉），保留用户自己的 `用途说明.txt`。阅读上游源码时注意：本地 main 可能比 Maven 已发布 tag 多几个提交（例如当年 main `2cbbe810` 比 `v0.9.5-rc07` 多的 TextFieldPreference、图标名归一、NumberPicker 松手回调、Font 可变图标 4 个提交，到 `v0.9.5-rc08` 才正式发布进依赖），未进当前依赖 tag 的 API 不能直接用。
