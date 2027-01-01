# Halcyon / Megurine 功能拆解与 REmusic 借鉴路线

> 调研日期：2026-12-24
> 参考仓库（只读）：
> - `D:\Github\Example\音乐相关\Halcyon`（Apache-2.0）
> - `D:\Github\Example\音乐相关\Megurine`（AGPL-3.0，仅参考设计与交互，不拷代码）
> - 当前工程：`D:\Github\workhome\REmusic-Compose`（约 153 个 kt / 4.77 万行）

---

## 一、结论先行

- **Halcyon 是“功能极度完整的重型本地/在线混合播放器”**：799 个 kt、约 23 万行、约 990 个设置项，强在曲库工程化、歌词生态、标签/音效/系统集成，但体量是 REmusic 的 5 倍，不能整包搬。
- **Megurine 是“轻量 HyperOS 在线播放器”**：227 个 kt、约 5.6 万行，和 REmusic 当前体量接近；强在 Miuix 视觉、沉浸封面、歌词词级渲染、MusicFree 多源换源，适合成块借鉴。
- **两者 UI 都值得学**：Halcyon 的液态玻璃/底栏变体/播放器共享封面变形；Megurine 的沉浸播放页分栏、封面翻转、辉光进度条、迷你播放条双行歌词、歌词字形级高亮。
- **策略：UI/动效优先，歌词其次，在线换源第三，重型本地工程化（标签编辑、WebDAV、MV、AI/MCP）排后。** 每轮只吃一个独立模块，完成即发版，不一次性铺开。
- 用户明确不需要：界面多语言、歌词翻译/罗马音/音译层、舞台歌词类功能；这些不做。

---

## 二、源码体量与结构对照

| 指标 | Halcyon | Megurine | REmusic 现状 |
|---|---:|---:|---:|
| Kotlin 文件 | 799 | 227 | 153 |
| 代码行数（约） | 230,152 | 56,226 | 47,675 |
| 模块分布 | ui 442 / data 198 / player 65 / viewmodel 25 / dsp 15 / plugin 14 / oem 5 / video 4 / shizuku 3 / mcp 2 / web 1 | ui 145 / music 81 | ui/feature/data/play 为主 |
| 设置项规模 | SettingsManager 约 990 个 key | MusicSettings 约 60 个字段 | 精简设置 |
| 定位 | 本地为主 + 在线/远程/系统集成全都要 | 在线为主 + 本地/WebDAV 够用 | 本地 + 五平台在线 + LX 插件 |

**判断**：Megurine 的模块边界可以直接作为 REmusic 的功能拆分参考；Halcyon 应作为“功能字典”，按专题抽取，不跟它比设置项数量。

---

## 三、Halcyon 功能版图

### 1. 界面 / 动效 / 主题

| 功能 | 代码证据 | 对 REmusic 价值 |
|---|---|---|
| Miuix 0.9.5-rc04 + OS4 视觉 | README、`ui/components` 442 个 UI 文件 | 高：可对照顶栏/底栏/弹层/胶囊的细节 |
| 液态玻璃底栏（普通/悬浮/iOS 液态三种） | `ui/components/liquid/Lens.kt`，运行时 shader 折射 + 色散；`EllaAppScreen.kt` 底栏参数 | 高：我们已有玻璃实验室，可补“液态折射”一档 |
| 渐进模糊顶栏、玻璃圆形按钮、液态弹窗 | README、`EllaAppScreen.kt` | 中高：对齐澎湃 OS4 的层次 |
| 可配置底栏入口、首页卡片快捷方式、桌面快捷方式 | README、`EllaAppScreen.kt` | 中：增强自定义，但设置项会变多 |
| 全局壁纸、开屏海报、应用图标切换、桌面小组件 | README | 低/中：可按需后置 |
| 多套布局：手机/平板/横屏/车机/超宽屏 | README | 高：我们刚做平板适配，可补横屏/超宽屏细节 |

### 2. 播放页与动效

| 功能 | 代码证据 | 对 REmusic 价值 |
|---|---|---|
| 迷你播放器 → 全屏播放器共享封面 Morph | `ui/player/PlayerMorph.kt`：记录 mini 容器/封面 root bounds，`playerMorphSurface` 用 `clipPath + drawLayer` 拉伸、封面从 mini 位置缩放飞入，纵向先拉伸的“液态卡片”手感 | **最高**：直接升级现有播放页转场 |
| 沉浸播放页 / 1:1 封面 / 横屏样式 | README、`PlayerScreen.kt` 1236 行 | 高：我们已有平板分栏，可补 1:1/横屏形态 |
| 动态封面（视频封面）、本地/在线 MV、MV 字幕与 KTV 歌词 | README、`video/` 4 个文件 | 中：工程量大，后置 |
| Beautiful Lyrics 动态背景、流光延伸首页 | README | 中高：我们已有动态流背景，可补全局共享坐标 |
| 进度条流光/波形/分段刻度、频谱可视化 | README | 中：成本低，观感提升明显 |
| 封面跟手下拉关闭、左右滑切歌、横屏队列 | README | 中：手势补齐 |
| 封面长按画廊、原图缩放/分享/保存 | README | 低：后置 |

### 3. 歌词系统

| 功能 | 代码证据 | 对 REmusic 价值 |
|---|---|---|
| 多格式解析：LRC / 增强 LRC / ELRC / TTML / AMLL TTML / Lyricify | `data/lyrics/LyricFormatDispatcher.kt`：单遍扫描、HTML 包装剥离、KRC/YRC/QRC 词标记消歧 | **高**：目前我们解析覆盖面窄，先补 Dispatcher |
| 逐字/逐词动画、对唱、背景人声、注音/翻译 | `AppleMusicLyricLine.kt`（约 1060 行）、README | 高：只做逐字/逐词与行高亮，不做翻译/注音 |
| 桌面歌词、状态栏歌词、通知歌词、小米超级岛歌词 | README、`DesktopLyricService`、oem 模块 | 高：HyperOS 设备上感知强，可先做状态栏/超级岛 |
| Lyrico Plugin API 5 多源在线匹配 | README | **高**：比我们现有单一在线歌词兜底更完整，可后接 |
| 歌词打轴器（逐行/逐词、V1/V2 对唱、导出 LRC/TTML） | README | 中：DIY 向，后置 |
| 歌词分享卡片、字体导入、点击定位、行间距/对齐细调 | README | 低/中：分享卡片可后置 |
| 非当前行模糊、逐词羽化上浮、弹簧换行重排 | `AppleMusicLyricLine.kt`、README | 高：视觉核心，量力做一个版本 |

### 4. 曲库 / 扫描 / 歌单

| 功能 | 代码证据 | 对 REmusic 价值 |
|---|---|---|
| 两阶段扫描：先浅扫出列表，再后台并发补深度标签；持久化元数据缓存 | `data/scanner/TwoStageScanCoordinator.kt`：Stage 1 快速枚举 + cache/previous 迁移，Stage 2 多线程补全、批次回调 | **最高**：直接解决大曲库冷启动慢 |
| 自定义文件夹扫描、过滤视频、文件夹名补专辑名 | `TwoStageScanCoordinator.kt` | 高：我们已有扫描规则，可补齐 |
| 全标签搜索、歌词搜索、重复歌曲检测 | README | 高：重复歌曲检测成本低、实用 |
| 专辑按「专辑名 + 专辑艺术家」合并；艺术家分割符自动拆分 | README、`LibraryNormalizer` | 高：提升本地曲库聚合准确度 |
| 列表/双列/多列/封面网格、侧边定位条 | README | 中高：UI 提升明显 |
| 标签编辑器（基础/音轨/创作/歌词/封面/星级） | README | 中：我们已有元数据编辑，可升级成完整编辑器 |
| 歌单导入导出、拖拽排序、按星级/红心筛选 | README | 中：歌单管理增强 |
| 听歌日历、次数/时长排行、格式/音质分布 | README | 中：我们已有统计页，可补格式/音质分布和日历 |
| WebDAV / Navidrome / OpenSubsonic / Emby 远程曲库 | README | 中：工程量较大，排在线源之后 |
| 歌词/封面/专辑简介/艺术家简介在线获取 | README | 低/中：封面我们已有，简介后置 |

### 5. 在线音乐 / 插件 / 远程

| 功能 | 代码证据 | 对 REmusic 价值 |
|---|---|---|
| 在线账号：收藏/歌单/最近播放并入曲库 | README、`SourcePluginRegistry.kt` | 中：我们已有账号与收藏同步，可补最近播放入库 |
| Source Plugin API v1（QuickJS 沙箱、Cookie/扫码/免登录） | `data/sourceplugin/`、README、`plugins/` 模板 | 高：我们已有 LX QuickJS，可补统一账号插件模型 |
| 在线搜索/播放/封面/歌词/下载；插件仓库导入 | README | 高：插件市场可升级为仓库/模板体系 |
| 在线 MV、评论点赞回复、歌手图片简介 | README | 低：非当前重点 |
| 局域网 Web 音乐服务 Beta | `web/` | 低：暂不做 |

### 6. 音效 / 解码 / 音质

| 功能 | 代码证据 | 对 REmusic 价值 |
|---|---|---|
| 10 段参数均衡器，8 种滤波器、10–40 段、前级、JSON 导入导出 | `dsp/ParametricEqMultiBand.kt`：PEAK/LOW_SHELF/HIGH_SHELF/LOW_PASS/HIGH_PASS/BAND_PASS/NOTCH/PEAK_ANALOG；兼容 RawS 预设 | **高**：比系统 Equalizer 强得多，可做一个简化版 |
| 交叉淡入淡出（双 ExoPlayer、4 种曲线、可等功率/保持音量、歌词边界智能淡出） | `player/CrossfadePlaybackCoordinator.kt`：备播播放器预热，淡入后提升为主播放器，不打断 MediaSession 身份 | 高：体验类功能，独立模块 |
| Oboe 原生输出、USB DAC 独占 | README | 中/低：依赖设备，后置 |
| FFmpeg / 系统 / 自动三种解码 | README | 中：增强 ALAC/AAC/M4A 兼容，包体会变大 |
| ReplayGain、跳过静音、24bit/96kHz 识别、输出信息 | README | 中：我们已有 ReplayGain/跳静音，可补实时音频信息 |
| ReplayGain/音质标签显示、随机队列恢复 | README | 中：低成本 |

### 7. 扩展 / 系统集成

| 功能 | 对 REmusic 价值 |
|---|---|
| 桌面歌词、状态栏歌词、超级岛歌词 | 高（HyperOS 感知强） |
| 桌面小组件、长按快捷方式 | 中 |
| Last.fm 授权/历史同步/Scrobble | 中：我们已有听歌记录回传，可接 Last.fm |
| 完整备份/恢复（含 WebDAV 自动备份） | 中：用户换机刚需 |
| AI 歌曲解读、曲库听歌助手 | 低：非核心，后置 |
| 内置 MCP 服务器（10 tools / 2 resources） | 低：极客向，后置 |
| 本地音频工具（转码、CUE 分轨、频谱查看） | 低：后置 |
| 应用日志/设备信息导出 | 低/中：排障用 |

---

## 四、Megurine 功能版图

### 1. UI / 播放器 / 动效

| 功能 | 代码证据 | 对 REmusic 价值 |
|---|---|---|
| Miuix + miuix-glass 严格规范 | README、`MainScaffold.kt` `LayerBackdrop` 页面 | **最高**：用户明确喜欢它的澎湃味 |
| 播放页四形态：手机竖屏 / 沉浸 / 横屏 / 平板 / 小窗 | `PlayerPagesLayout.kt` 按 `PlayerScreenKind` 分发，`ImmersivePlayerLayout.kt` 用 `HorizontalPager` + `PagerNavigationSpringSpec` 切封面/歌词页 | **高**：我们已有平板双栏，可补沉浸/横屏/小窗 |
| 封面翻转动画、辉光进度条、底部渐变、长按编辑过渡 | README | **高**：细节动效，成本可控 |
| 沉浸封面 + 标题/歌词共享坐标，封面随页面滑动上移收缩 | `ImmersivePlayerLayout.kt`：`coverTopPx`、`anchorLiftPx`、`titleTopPx` 联动、`lyricProgress` 驱动透明度 | 高：延续我们之前调过的歌词转场 |
| 迷你播放条双行歌词（一行歌词一行翻译） | README、`playBarLyrics` 设置 | 中高：可只做“单行歌词 + 进度”，不做翻译 |
| 壁纸模糊、动态取色、主题色/壁纸自定义 | README、`MusicSettings` | 中：我们已有 Melox 主题色，可补壁纸层 |
| 封面旋转、自定义封面圆角/圆形 | `MusicSettings` | 中：低成本开关 |
| 多种背景风格（blur/flow/system） | `MusicSettings.playerBackground` | 中：我们已有动态流背景，可补“静态模糊/纯色”切换 |

### 2. 歌词

| 功能 | 代码证据 | 对 REmusic 价值 |
|---|---|---|
| 逐字歌词 + 字形级高亮 | `LyricWordRenderer.kt`：把整行预渲染为 `WordRaster`，按每个字/词的 x 区间做切片，`WordSpan.xAt()` 线性推进，避免频繁重排 | **最高**：可做我们词级高亮的基础 |
| 歌词滚动视图 | `LyricsView.kt`：边缘 100dp 渐隐、视口裁剪、条目保留区、5 秒后恢复跟随、640ms 回滚动画、点击/拖动接管 | **最高**：解决歌词“有时候不对/跳动”的体验问题 |
| 翻译/音译/罗马音 | `showLyricsTranslation`、`showLyricRoman` | 不做（用户明确不需要） |
| 自动去空行、字号/字重/居左中右 | `MusicSettings` | 高：低成本，建议直接做 |
| Lyrico 歌词插件适配 | README、`music/lyrics` | 高：与 Halcyon 同方向，可做统一 Lyrico 适配层 |
| 逐字歌词适配、空行去掉、封面长按保存 | README | 中 |

### 3. 在线源 / 播放解析

| 功能 | 代码证据 | 对 REmusic 价值 |
|---|---|---|
| MusicFree 音源：WebView + JS Bridge | `MusicFreeRuntime.kt`：WebView 加载 shim，`MusicFreeHost.resolve/httpRequest` 桥接，OkHttp 代发请求（含二进制/headers），25s 超时 | **高**：可复用 MusicFree 大生态，但需独立实现并做好安全隔离 |
| 智能换源 / 自动源匹配 | `StreamResolver.kt`：按来源优先级排序、标题/歌手/时长匹配、`misses` 负缓存、URL 20 分钟 TTL、probe 探测、失败自动试下一源、手动 override | **最高**：我们已有跨源兜底，可升级成“带匹配评分+缓存+偏好”的完整实现 |
| 官方元数据握手（QQ/网易/酷狗/酷我/咪咕） | README | 高：补歌手/专辑/高质封面/外链 |
| 音源拖拽排序、搜索切源、歌单导入、猜你想听 | README | 中：偏好/推荐增强 |
| LISTEN.moe 在线电台 | README | 低/中：差异化功能，后置 |
| WebDAV 云端曲库（边听边缓存/全量扫描） | README、`MusicSettings` | 中：与 Halcyon 同项，合并排期 |
| 本地 MediaStore 扫描、文件夹过滤、短音频跳过 | README、`MusicSettings` | 中：跳过短音频可立即借鉴 |
| 下载音质/元数据/命名规则/目录 | `MusicSettings`、`DownloadSettingsScreen` | 中：我们已有下载，可补命名模板 |
| 收藏/历史/歌手收藏/歌单偏好 | README | 中：我们已有收藏/历史，可补歌手收藏 |

### 4. 音效 / 播放

| 功能 | 代码证据 | 对 REmusic 价值 |
|---|---|---|
| 内置均衡器 | `EqualizerAudioProcessor`、`PcmPlaybackProcessorChain.kt` | 高：我们已有系统 EQ，可换成自研 AudioProcessor 链 |
| 卡拉 OK 人声消除 | `KaraokeAudioProcessor.kt`：STFT/双二阶分频、Mid/Side 置信度、20ms 平滑、强度 0–1 | 中高：特色功能，代码独立 |
| 高级音效（参考 Sonance） | `AdvancedEffectsAudioProcessor` | 中：先看接口，别全搬 |
| 播放倍速/pitch（Sonic）、淡入淡出、缓冲等待、自动续播 | `PcmPlaybackProcessorChain`、`MusicSettings` | 中高：我们已有倍速，可补 fade/autoResume |
| 高精度输出、设备切换、公平内存机制 | README | 中：性能/稳定性增强 |
| 封面翻转、自动播放下一首、跳过短预览 | `MusicSettings` | 中 |

### 5. 澎湃 OS 深度集成

| 功能 | 对 REmusic 价值 |
|---|---|
| 小米超级岛歌词（封面/主题色/模式） | 高：小米 17 Pro Max 用户感知强 |
| 超级岛拖拽分享（网易云匹配 + 外链） | 中：分享向，后置 |
| 替换小米音乐白名单获得流转/背屏/外屏能力 | 低：高风险，不建议 |
| Shizuku 权限辅助（xmsf 网络开关） | 低：用途窄，不建议纳入 |

---

## 五、REmusic 当前能力与差距

| 领域 | REmusic 已有 | 主要缺口 | 借鉴来源 |
|---|---|---|---|
| 外壳/UI | Miuix 外壳、Melox 玻璃、玻璃实验室、平板适配、设置双栏 | 液态折射玻璃、可配置底栏/个人页、辉光进度条、封面翻转、沉浸封面/横屏/小窗 | Halcyon + Megurine |
| 播放转场 | 播放页展开、封面/标题到歌词页过渡 | mini→full 共享封面 Morph、共享容器拉伸 | Halcyon |
| 本地曲库 | MediaStore 扫描、文件夹、全部音乐、搜索、加密解锁、扫描规则 | 两阶段扫描 + 持久化缓存、全标签搜索、重复检测、专辑艺术家合并、多列网格 | Halcyon |
| 歌单/收藏 | 本地歌单、收藏页、在线收藏分类、QQ 同步开关 | 歌单导入导出、拖拽排序、歌手收藏、分组布局配置 | Halcyon + Megurine |
| 在线源 | 五平台搜索、直链解析、LX QuickJS、源中心、插件市场、账号 Cookie | 统一智能换源评分/缓存/偏好、MusicFree 音源、官方元数据握手、源拖拽排序 | Megurine |
| 歌词 | LRC、ELRC/KRC/YRC/QRC/TTML/Lyricify 统一解析（v1.0.94）、酷狗在线 KRC 逐字、本地多后缀旁挂、在线歌词跨源兜底/缓存、右下角重新获取/换源 | 逐字歌词真实词级同步变色（已于 v1.0.120 恢复）、对唱/背景人声/注音等扩展、Lyrico 插件、状态栏/超级岛歌词 | Halcyon + Megurine |
| 音效 | 系统 EQ、响度增强、Virtualizer、倍速、跳静音、ReplayGain | 自研参数 EQ/导入导出、交叉淡入淡出、卡拉 OK、FFmpeg 解码 | Halcyon + Megurine |
| 下载 | 下载任务表、正在下载/已下载页、目录设置 | 命名模板、下载音质、自动写标签/歌词/封面 | Megurine + Halcyon |
| 统计/扩展 | 听歌统计页、播放回传诊断 | 日历/格式/音质分布、Last.fm、备份恢复、超级岛、小组件 | Halcyon |
| 系统/性能 | 动态流背景停动画、封面缓存裁剪、Media3 | 高精度输出、内存保护、预测性返回、启动优化 | Megurine |

---

## 六、“一口一个”借鉴路线

> 每项统一：先补测试/回归清单 → 实现 → 真机验收 → 发一版。每口尽量不超过 2–4 个文件的核心改动。

### 第 1 口（P0，先吃）：播放器共享封面 Morph（已完成：v1.0.97 / versionCode 247）
- **来源**：Halcyon `PlayerMorph.kt`。
- **做**：从迷你播放器点击展开时，记录 mini 容器和封面位置；播放页根容器按进度做圆角矩形裁剪，封面层用 `GraphicsLayer` 记录并缩放平移到播放页封面位置；横纵缩放分离，做出“液态卡片上拉”的感觉。
- **不碰**：歌词、在线源、曲库，纯转场模块。
- **风险**：低；需要回归横竖屏、平板分栏、快速连点、返回打断。
- **预期**：成为 REmusic 播放页的“门面”，比单纯滑入更接近澎湃/Apple Music。

### 第 2 口（P0）：歌词滚动与逐字渲染
- **来源**：Megurine `LyricsView.kt` + `LyricWordRenderer.kt`。
- **拆两小步**：
  1. 先做 `LyricsView`：100dp 上下渐隐、视口外裁剪、用户拖动后 5 秒恢复跟随、640ms 回滚、当前行居中与点击跳转。
  2. 再做 `WordRaster + WordSpan`：整行预渲染成位图，按字/词的时间区间切 x 轴做进度高亮，避免每帧 `Text` 重排。
- **不做**：翻译、罗马音、音译。
- **预期**：解决“歌词有时候不对/跳动”，并把歌词观感拉到 Megurine 水平。

### 第 3 口（P0）：歌词格式解析扩展（已完成：v1.0.94 / versionCode 244）
- **来源**：Halcyon `LyricFormatDispatcher.kt`。
- **做**：单遍识别 LRC / ELRC / TTML / KRC / YRC / QRC / Lyricify；处理 HTML 包装、实体解码、词标记消歧；未识别回退普通文本。
- **配套**：补单测覆盖 `[start,duration]`、`<start,dur,param>`、`(start,dur)` 等易冲突格式。
- **预期**：在线歌词命中率和逐字歌词可用性直接提升，是第 2 口的前置。
- **落地记录（v1.0.94）**：
  - 新增纯 JVM `data/LyricFormatParser.kt`（`LyricFormat` 枚举 + `detect` 单遍识别 + `parse` 统一产出 `LyricLine`），`LyricsLoader.parseText` 统一委托给它。
  - 消歧：`<mm:ss.xx>` 判 ELRC；`[start,dur]` 行头内 `<a,b,c>` 优先 KRC、其次 `(a,b,c)` YRC、`文字(a,b)` QRC；KRC 正文里的普通括号 `(100,200)` 不误判；`[attr]文字(a,b)` 判 Lyricify；`<tt...>` 判 TTML；无时间纯文本按既有契约返回空。
  - KRC：`<相对起点,时长,参数>` 换算 `wordStart = lineStart + relStart`；`[language:base64]` 只取 `type=1` 译文挂到对应源行（按源行序号对位），`type=0` 注音忽略；实现 `krc1` 魔数 + 16 字节 XOR + zlib 解压（纯 JDK `InflaterInputStream` + 自写纯 Kotlin Base64 解码兼容 minSdk 24，支持本地原始字节与接口 Base64 两种入口）。
  - YRC/QRC/Lyricify：产出真实 `LyricWord(startMs, endMs, text)`，行 `endMs` 取行头 `start+dur`（QRC/Lyricify 按词区间），并保留英文词间空格。
  - TTML：禁 DOCTYPE/ENTITY 与外部实体（防 XXE），支持 `h/ms/m/s/f/t` 偏移与 `hh:mm:ss.xxx` 时钟、帧率 `ttp:frameRate`；提取 `<span begin end>` 词级时间并保留词间空白；跳过 `x-bg` 背景声与 `x-roman`/`x-translation` 角色；坏 XML/DOCTYPE 回退 LRC（无时间轴则空）。
  - ELRC 修复：旧 `splitWords` 按标签数均分文字导致词文本错位，改为按 `<mm:ss.xx>` 真实标签区间切片，单个标签也可产出词；同行号第二句译文逻辑保留。
  - HTML/实体：`<br>` 转换行、去 `<style>/<script>` 与容器包装标签，解码常见命名实体、`&#123;` 与 `&#x41;`，`&amp;` 最后替换防二次解码；实体转义的 `&lt;00:10.00&gt;` 可恢复识别。
  - 本地与在线接线：本地旁挂扩展为 `.lrc`/`.krc`/`.qrc`/`.ttml`（加密 `.krc` 自动解密，非 `krc1` 头按明文文本兜底），多份旁挂与内嵌歌词统一走 `chooseRicherLyrics`（逐字行多者优先）；酷狗在线歌词改先请求 `fmt=krc` 本地解密解析，失败/为空自动回退 `fmt=lrc`（`client=pc`）。
  - 明确不做：QQ 加密 QRC 的 3DES 解密（官方 `nobase64=1` 已给明文 LRC；QRC 支持明文 `.qrc`/内嵌解析）；**不改动歌词页 UI 逐字上色**（v1.0.19 已明确撤掉逐字变色，尊重该决定）；不做 AI 翻译/罗马音/注音。
  - 验证：单测 282 条全绿（新增 `LyricFormatParserTest` 15 条，原有 `LyricsParserTest` 9 条原样通过）；`lintDebug` 0 error（12 条既有 UseKtx 均在未改动文件中）、`lintVitalRelease` 无错误警告；`verify_release.py --expect-version 244 v-1.0.94.MIUI` 14/14。

### 第 4 口（P0）：在线智能换源（已完成：v1.0.98 / versionCode 248）
- **来源**：Megurine `StreamResolver.kt`。
- **做**：源优先级列表（可拖拽排序）→ 标题/歌手/时长匹配打分 → 解析结果缓存（TTL 20 分钟）→ 失败负缓存 → 探测可播性 → 自动下一源 → 手动切源后覆盖并记住偏好。
- **接入现有**：替换 REmusic 当前“跨源兜底取最先成功”的简化逻辑，先覆盖五平台与 LX 源，不动 UI。
- **预期**：在线播放成功率与切源体验明显提升，播放页展示实际来源。
- **落地记录（v1.0.98 / 248）**：新增纯 JVM `data/online/StreamPolicy.kt`（`StreamSourcePreferences` 源优先级与单曲偏好持久化 + `scoreStreamCandidate` 打分保证最低严格分 82 > 最高宽松分 78 + `StreamNegativeCache` 源级 5 分钟 / 整曲 EMPTY 90 秒负缓存 + `pickBestCross` / `crossWaitWindowMs` 宽限收割）；`Resolve` 跨源用 `collectBestCross` 替换 O-09 `firstWinning` 纯竞速，候选按分排序试、`probe` 探测与 LX 参与保留，`force` 重解析把上一实际出链源旋转到队尾（自动下一源），`Outcome.actualSource` 与 `OnlineTracks.format` / 播放失败重解析后的 `format` 展示真实来源；正缓存 TTL 调为 20 分钟（平台更短有效期优先）。按「不动 UI」要求拖拽 UI 未加，`setOrder` 接口与落盘已就绪。单测 298 绿（+6），lint 0 新增警告，verify 14/14。

### 第 5 口（P1）：播放页形态与细节动效
- **来源**：Megurine `ImmersivePlayerLayout` / `PlayerPagesLayout` + Halcyon 进度条/液态玻璃。
- **拆分**：
  1. 辉光进度条 + 播放栏单行歌词（不做翻译）——**小步 1 已完成：v1.0.99 / versionCode 249**。
     - 落地：纯 Compose `drawBehind` 辉光（`scrubGlowSpec` 已播段外发光 + 播放头径向光球，draw 阶段读取进度零重组，按下拖动增强，minSdk 24 可用，未用 API 33 RuntimeShader）；播放栏副标题单行原文歌词（`MiniLyricLine.kt` 复用 `LyricsPreloadManager` 缓存，仅播放中 350ms 采样且句变才重组，前奏/无词回落歌手，绝不取 `translation` 字段）；个性化「播放栏与进度」原生 miuix Switch 开关持久化。单测 303 绿，验收 14/14 通过。
  2. ~~封面翻转动画 + 长按编辑过渡~~（已完成 v1.0.100 / versionCode 250：翻转连切折返与开关回落、长按保存/更换/还原封面动作层、本地覆盖不改原标签、相册与在线候选换封面；单测 309 绿）。
  3. ~~沉浸封面/横屏/小窗形态（在现有平板分栏基础上扩展）~~（已完成 v1.0.101 / versionCode 251：`PlayerFormModel` 四形态判定，竖屏复用 `SharedArtwork` 满宽沉浸封面 + Offscreen `DstIn` 上下羽化且与翻转互斥，手机横屏 `LandscapeFormLayout` 左封面/左出血右歌词或控制面板切换 + 歌词态迷你播放条，紧凑小窗收紧顶栏封面并隐藏底部图标栏；平板双栏不变；个性化「沉浸封面形态」开关默认关；单测 315 绿，验收 14/14）。
  4. ~~液态折射底栏（借鉴 `Lens.kt` 的 SDF 折射思路，独立实现 shader，不拷代码）~~（已完成 v1.0.102 / versionCode 252：指示水滴自身通过合成 backdrop + `liquidLens` 弯折水滴内图标，按压色散/折射增强、按速度体积守恒拉伸；另按用户要求新增独立「液态折射底栏」开关与全局界面风格解耦，默认开、关闭退回普通磨砂底栏；单测 322 绿，验收 14/14）。
- **预期**：用户喜欢的“澎湃味”集中落地，每小步都可单独发版。

### 第 6 口（P1）：曲库工程化
- **来源**：Halcyon `TwoStageScanCoordinator` + `LibraryNormalizer`。
- **拆分**：
  1. 两阶段扫描 + 持久化元数据缓存 + 增删改增量刷新。（已完成：v1.0.103 / 253）
  2. 重复歌曲检测 + 全标签搜索。（已完成：v1.0.104 / 254）
  3. 专辑按专辑名+专辑艺术家合并、艺术家按 `/ ; & 、` 拆分。（已完成：v1.0.105 / 255）
  4. 多列/封面网格 + 侧边定位条 + 歌手收藏。（已完成：v1.0.106 / 256）

### 落地记录：第 6.1 口两阶段扫描与增量缓存（v1.0.103 / 253，2026-12-25）

- **参考来源与实现方式**：参考 Halcyon `TwoStageScanCoordinator` 的快扫/富化分离、批处理与节流落缓存思路，**独立实现**于现有 `MediaStoreScanner`（不拷源码、不引新依赖，保留原 `scan` / `reuseVerdict` 兼容既有单测）。
- **Stage 1 快扫（零文件 IO）**：只查 MediaStore 轻列（含新增 `SIZE` 列组成 `dateModified + size` 双指纹），复用行直接整条复用（保留联网封面/匹配状态），新增/修改明文行先带轻列上屏并立即落一份 `library_cache.json`（缓存版本 5→6，往返补齐 `fileSize`）；带加密段的文件名先放待验证队列，不在 Stage 1 闪现进曲库。
- **Stage 2 后台富化**：仅处理待读 ReplayGain 或待验文件头的条目，`Semaphore(3)` 并发、`64` 条/批，批次合并到主表并经 `onEnrichBatch` 回调增量更新（新增可见项即时补入并推送 `player.applyTrackMeta`）；脏条目达 256 或距上次落盘超 8 秒才节流写缓存，完成时按标题全量排序输出并 `ensureActive()` 响应取消。设置页手动「重新扫描」走 `forceFull` 全量深校（文件未变的已匹配封面/专辑仍迁移不丢，避免全量匹配重来）。
- **外部增删改自动刷新**：新增 `MediaStore.Audio` `ContentObserver` + 900ms 去抖合并（批量下载只触发一次），退后台期间变化只记 `dirtyWhilePaused`、回前台 `ON_START` 再扫；扫描外层 `scanMutex` 串行化 + `try/finally` 复位 `scanning`，新触发取消旧协程在批次边界让位，不交叉覆盖列表与缓存。
- **联动优化**：联网封面/歌词匹配改为仅在首轮或 `delta` 有新增/修改时触发，纯删歌不再白联网。
- **纯 JVM 模型与测试**：新增 `LibraryScanModel.kt`（指纹比较、`TrackReusePlan`、`computeLibraryDelta`、元数据迁移、`mergeTrackBatch` 原位替换合并、缓存落盘节流纯函数）+ `LibraryScanModelTest.kt` 6 条单测。
- **验证**：单测 **328 全绿**（322+6）；`lintDebug` 非基线 **13 warnings**（基线持平），`lintVitalRelease` 0 error/0 warning；`verify_release.py --expect-version 253 v-1.0.103.MIUI` **14/14 PASS**。
- **哈希**：release 4,840,364 B sha256 `b2124aebcb0d372cec1584fec89cbafe97a9a0d0122b7fa1d0ff7e305a625af9`；debug 22,721,020 B sha256 `ed35fda62b3aed38e5199d895fa6cff71d11191ee4d500180dc3c34701115c14`。

- **预期**：大曲库冷启动和后续进入曲库的速度、聚合准确度提升。


### 落地记录：第 6.2 口重复歌曲检测与全标签搜索（v1.0.104 / 254，2026-12-25）

- **重复歌曲检测（独立实现纯 JVM `DuplicateDetectModel.kt`）**：
  - 仅统计本地 MediaStore 音频（`id > 0`、非纯在线 `onlineId`、排除解锁临时负 id）；
  - 两种模式可切换：「同名同歌手」（规范化曲名去副本后缀 + 歌手归一化，按时长锚点聚类 ±2.5s，防 0/2/4s 链式串组）与「同文件大小」（`fileSize >= 1KB` 完全一致且时长相近）；
  - 每组按无损格式优先 > 非 `(1)`/副本命名 > 更大文件 > 更长时长 > 非缓存目录 > 更早入库 id 选出「推荐保留」，默认只勾选多余副本，支持试听与一键全选/清空。
- **安全删除链路（新增 `MediaTrackDeleter.kt`）**：
  - Android 11（API 30）及以上一律走 `MediaStore.createDeleteRequest` 系统确认弹窗（注意该 API 是 30 不是 29），用户在系统弹窗同意后才真正删文件；
  - Android 10 及以下走兼容直删并如实提示成功数（应用自建文件可删，被系统权限拦截的不谎报）；
  - 页面内先弹一次说明弹层，确认后才调系统弹窗；成功后立即从内存曲库移除并 `scanTick++` 触发增量复核。单曲长按菜单 `TrackActionSheet` 同步增加「删除本地文件…」入口（仅本地可删音频显示）。
- **入口**：`PushRoute.Duplicates` 二级页（`ImmersiveSubPage` + `SubPageCard` + `SegmentedTabs` + `Switch` + `OverlayBottomSheet`），入口放在「我的 → 全部音乐大卡下方 → 歌曲去重」卡片。
- **全标签搜索**：新增纯 JVM `LibraryTagQuery.kt`（`标签:值` / `标签：值` 中英文别名解析，`format:.flac` 去点），`LocalSearchRanker.filterLocalTracks` 从 4 字段扩为 **7 字段**（标题40 / 歌手30 / 专辑20 / 目录10 / 文件名15 / 格式9 / 路径5，原四字段权重不动），支持 `歌手:周杰伦 format:flac` 混合限定查询；保留原 `filterLocalTracks` 签名与 `warmLocalSearchKeys` 预热。原「我的 → 全部音乐」页内的手写 `title.contains` 筛选升级为 `produceState` + `Dispatchers.Default` 后台全标签搜索，并更新搜索框占位提示。
- **验证**：单测 **337 全绿**（新增 `LibraryTagQueryTest` 5 条 + `DuplicateDetectModelTest` 4 条 = 9 条，同时修正一处测试把含扩展名函数名写错期望的问题）；`lintDebug` 非基线 **13 warnings**（基线持平，修掉 `MediaTrackDeleter` 中 `Uri.parse` 的 `UseKtx`）；`lintVitalRelease` 0 error/0 warning；`verify_release.py --expect-version 254 v-1.0.104.MIUI` **14/14 PASS**。
- **哈希**：release 4,856,748 B sha256 `9096aba2355aa5a1b7c2fff4d62b7ce3acdda3904fcf9372a646c341d0df98e9`；debug 22,863,776 B sha256 `8a02d0e335247a2ce42c00dee3d4a4990a57bcf203f1f5e274e6bd0e0351c9b7`。

### 落地记录：第 6.3 口专辑合并与艺术家拆分（v1.0.105 / 255，2026-12-25）

- 独立实现 `LibraryNormalizer`（哨兵保护 `AC/DC` 等含分隔符名字、按 `/ ; ； & 、` 拆分、有效专辑艺术家回退 `artist`、专辑合并键），仅用于浏览分组不修改原文件标签。
- 新增「我的 → 专辑歌手」二级页（合并/拆分开关、保护名单输入、`SettingsStore` 持久化）与归一化专辑/歌手详情曲目路由，并联动「全部音乐」专辑筛选胶囊。


### 落地记录：第 6.4 口多列/封面网格、侧边定位条与歌手收藏（v1.0.106 / 256，2026-12-25）

- 统一 `LazyVerticalGrid` 承载分组 Header（`GridItemSpan(maxLineSpan)`）与网格/列表项，复用既有 `SectionKeys` 拼音分组与 `AlphabetSideBar` 气泡定位。
- 歌手心形收藏独立存于 `ArtistFavoritesStore`，收藏歌手置顶进「★」段并支持「只看收藏」过滤；列数偏好与网格/列表选择持久化。第 6 口 4 个小步至此全部完成。


### 第 7 口（P1）：参数均衡器与交叉淡入淡出
- **来源**：Halcyon `ParametricEqMultiBand.kt`、`CrossfadePlaybackCoordinator.kt`；Megurine `PcmPlaybackProcessorChain`、`KaraokeAudioProcessor`。
- **拆分**：
  1. 自研参数 EQ：先做 Peak/Low Shelf/High Shelf + 前级 + JSON 导入导出，再考虑扩展 8 种滤波。（已完成：v1.0.107 / 257；8 种滤波扩展作为后续可选）
  2. 交叉淡入淡出：双播放器预热 + 等功率曲线；先关闭默认，作为开关。
  3. 卡拉 OK 人声消除与高级音效：独立 AudioProcessor，先验证延迟与兼容性。
- **预期**：音质/玩法升级，且不破坏现有 Media3 播放链。


### 落地记录：第 7.1 口自研参数均衡器（v1.0.107 / 257，2026-12-26）

- **实现**：纯 JVM `play/dsp/ParametricEqModel.kt`（Peak / Low Shelf / High Shelf RBJ biquad 系数、前级 ±12dB、频响幅值计算、对数频率映射、`ParametricEqJson` 编解码与校验）+ 直接接入既有 `DspAudioProcessor` 追加段（不改 Media3 播放链、不新增竞争音效链，16/24bit/float 共用），`SoundProfile` / `SettingsStore.paramEqJson` 持久化并在 Service 与 App 冷启动恢复。
- **交互**：音效广场新增「参数均衡器」卡（默认关闭），带总频响预览曲线、每段类型切换/开关/删除、滑杆跟手微调（不清状态）与点击精确输入（开关/增删/导入走状态复位 + 3ms 淡入）、最多 10 段、SAF JSON 导入导出（`wt` 截断覆盖、坏文件安全拒收）。与系统效果链严格互斥：开启参数 EQ 自动旁路系统链，动系统链或「全部旁路」参数 EQ 让位但保留配置。
- **同轮专项修复（6.1–6.4 操作逻辑与适配审计）**：修复 Android 10（API 29）删除分支死路（区分 API 30 `createDeleteRequest` 与 API ≤29 直删并即时刷新内存列表）；修复联网匹配过封面（带 `onlineId`）的本地歌被误排除在去重与长按删除之外；修复两阶段扫描 Stage 2 批次富化因 `hasNewVisible` 不触发列表刷新及 O(64N) 查找；补 `readReplayGainDb` 单文件异常兜底；修复「全部音乐」选中专辑分组键失效后的空名提示与状态错位（自动回全部 + 胶囊再点取消）；修复「专辑歌手」规则卡双重水平边距与 4 列窄屏 88dp 歌手头像溢出；歌手同名大小写归并显示优化与收藏读写同步。
- **质量**：单测 358 全绿（新增 12 条），非基线 lint 13 warnings、lintVitalRelease 0/0，发布验收 14/14。剩余第 7 口：7.2 交叉淡入淡出、7.3 卡拉 OK / 高级音效。

### 第 8 口（P1）：曲目编辑与歌单管理
- **来源**：Halcyon 标签编辑器 / 歌单导入导出；Megurine 下载命名/元数据。
- **做**：标签编辑器（基础/音轨/创作/歌词/封面/星级）、歌单导入导出与拖拽排序、重复歌曲清理入口、下载命名模板与自动写标签。
- **预期**：补齐“本地播放器”专业度，入口可收在现有「我的」和下载页。

### 第 9 口（P2）：HyperOS 系统集成
- **来源**：Halcyon 状态栏/桌面歌词、超级岛歌词；Megurine 超级岛歌词与拖拽分享。
- **做**：先做超级岛歌词展示（封面/主题色/播放状态），再做状态栏歌词；桌面歌词悬浮窗与分享卡片后置。
- **预期**：小米 17 Pro Max 上获得接近系统音乐的体验。

### 第 10 口（P2）：扩展能力（按需挑）
- **来源**：Halcyon Last.fm、备份恢复、AI 歌曲解读、MCP、局域网 Web、本地 MV；Megurine LISTEN.moe、MusicFree 兼容层。
- **建议顺序**：备份恢复 → Last.fm → MusicFree 兼容层 → LISTEN.moe → MV/动态封面 → AI/MCP → 局域网服务。
- **理由**：前两项是用户刚需；MusicFree 能扩源但安全/兼容成本高；其余优先级递减。

---

## 七、明确不做 / 暂不做

- 界面多语言（10 种语言、RTL 镜像）——不需要。
- 歌词翻译、罗马音、注音、音译层——不需要。
- 舞台歌词、KTV 字幕、MV 全套——暂不做。
- 替换小米音乐白名单、背屏/外屏 Hack、Shizuku xmsf 网络开关——高风险、非核心。
- 本地 CUE 分轨、转码、频谱查看器——暂不做。
- 一次性把 Halcyon 的 990 个设置项搬过来——明确不做，REmusic 要保持精简。

---

## 八、许可与实现边界

- Halcyon：Apache-2.0（其中部分 DSP 代码标注来自 RawS-Music，也是 Apache-2.0），可以参考实现思路；若直接复用需保留版权与 NOTICE。
- Megurine：AGPL-3.0，**只学交互、结构和参数，不直接复制代码**。
- 所有借鉴项按 REmusic 现有包结构独立实现，避免引入 AGPL 代码；涉及第三方算法的，在 `关于` 页补充开源许可说明。
- 已克隆参考源码位置：`D:\Github\Example\音乐相关\Halcyon`、`D:\Github\Example\音乐相关\Megurine`（只读，不改动）。

---

## 九、建议的启动顺序（最短闭环）

1. **第 1 口：PlayerMorph 共享封面转场**（纯 UI，风险最低，立刻可见）。
2. **第 2 口：LyricsView 滚动修复 + 词级高亮**（解决现有歌词问题）。
3. ~~**第 3 口：LyricFormatDispatcher 多格式解析**~~（已完成：v1.0.94 / 244，酷狗在线已出 KRC 逐字数据）。
4. ~~**第 4 口：StreamResolver 智能换源**~~（已完成：v1.0.98 / 248，P0 智能换源收尾）。
5. 后续按第 5–10 口逐项排期。
### 补充：v1.0.95 / 245 歌词滚动交互修正（与第 2 口相关）

第 2 口的「逐字高亮渲染」尚未做（需确认是否恢复 v1.0.19 撤掉的逐字变色）；但歌词浏览/对齐的两处交互痛点已在 v1.0.95 先行修复：浏览翻看时高亮底块与竖条不再跟随视口中线而是锁定真实播放行；点击某行 seek 同步推进帧时钟锚点与 smoothPosition，立即对齐到被点行、不再先回跳旧行。
### 补充：v1.0.96 / 246 浏览空闲自动回正（与第 2 口相关）

歌词浏览新增「连续 5 秒无滑动（手指松开且惯性滚动停止）自动退出浏览并回到正在播放行」，与 Melox/Megurine 的「浏览后延时恢复跟随」思路一致（本地按 5s 口径实现）；第 2 口的逐字变色渲染仍需用户确认后才做。
### 落地记录：第 1 口共享封面 Morph（v1.0.97 / 247，2026-12-25）

- 新增 `ui/shell/PlayerCoverMorph.kt`：独立实现，未拷 Halcyon 代码；采用同一 `ImageBitmap` 的 Canvas 重绘替代 GraphicsLayer 录屏，不截 mini 标签/按钮；横纵分离液态插值（纵向 smoothstep 先走、横向滞后 6%）与圆角过渡全部做成纯 JVM 函数并配 4 条单测。
- 接线仅触碰 `PlayerCoverMorph.kt`（新）+ `MiniPlayer.kt` + `TrackDetailPage.kt` + `AppShell.kt` 四个核心文件，不碰歌词/在线源/曲库；覆盖点击展开、上滑跟手展开、下拉/返回收起、平板宽屏槽位与非 sheet 入口自动回退。

### 落地记录：第 5 口小步 3 沉浸封面 / 横屏 / 小窗（v1.0.101 / 251，2026-12-25）

- 只学 Megurine 结构思路独立实现：复用既有 SharedArtwork 共享层加羽化遮罩而非另起封面层，保持歌词页小封面飞行与长按换封面一致。
- 横屏右栏用 260ms Crossfade 在歌词与控制面板之间切换，歌词态保留底部 48dp 迷你播放条；沉浸封面仅在手机竖屏/横屏生效，平板不叠加、紧凑窗隐藏底部图标栏。


### 落地记录：第 5 口小步 4 液态折射底栏与切换开关（v1.0.102 / 252，2026-12-25）

- 第 5 口 4 个小步至此全部落地：辉光进度条与播放栏歌词（249）、封面翻转与长按换封面（250）、沉浸封面/横屏/小窗形态（251）、液态折射底栏与独立开关（252）。
- 底栏水滴折射基于既有 `liquidLens` 与 miuix-blur `Backdrop` 接口独立组装，水滴内直接折射弯折图标而非纯色蒙版；独立开关脱离全局 Miuix/Melox 风格限制。

### 补充记录：分享歌曲与编辑元信息（用户定制非路线编号项，v1.0.108 / 258，2026-12-26）

- 在 `TrackActionSheet`（长按菜单与播放页右下角三点菜单共用）新增「分享歌曲」：本地走 MediaStore content uri 临时只读授权分享音频本体，在线走歌名歌手与官方歌曲链接文本。
- 既有 v1.0.80「编辑歌曲信息」面板补强：覆盖层增加专辑艺术家、恢复原标签与留空回落语义；本地匹配过封面的歌曲同样可编辑；播放器队列与 MediaSession 通知栏元数据同步刷新。

### 补充记录：桌面长按快捷方式（用户定制，v1.0.109 / 259，2026-12-26）

- 静态 App Shortcuts 两项：「全部音乐搜索」直达本地模式搜索页并自动弹键盘；「随机播放」打乱全部曲库立即播放并进入播放页（冷启动播放器未连接与曲库未加载均有 pending 兜底）。

### 补充记录：桌面长按快捷方式三项拆分与 miuix 图标（用户定制，v1.0.110 / 260，2026-12-26）

- 按用户纠正将桌面长按快捷方式明确为「全部音乐」「搜索」「播放」三个独立入口，替换 v1.0.109 的两项合并方案。
- 快捷方式图标弃用 App 启动图标，改用 miuix Symbol `Music1` / `Search` / `Play` 导出的原始矢量路径绘制 VectorDrawable（深墨圆角方底白图标）。

### 补充记录：代码体检第一批安全清理（非路线编号工程治理，v1.0.111 / 261，2026-12-26）

- 修参数 EQ 滑杆每帧多次写 SharedPreferences 问题（互斥去重 + JSON 配置 250ms 防抖落盘），滑杆微调只更新 DSP 不反复刷配置存储。
- 清理 minSdk 24 下残留的 API 26 `java.util.Base64` / `java.time` 调用（统一纯 JVM 实现 + 6 条 JVM 单测），精简 43 条失效 lint 基线。

### 补充记录：代码体检第二批「消复制模板」（工程治理，v1.0.112 / 262，2026-12-26）

- 把榜单 / 发现 / 在线歌单 / 歌单页底部重复的 4 份音乐胶囊容器收口为 `BottomCapsuleBox`，5 处队列前置闭包收口为 `PlaybackController.prependAll`。
- 新增纯 JVM `TrackActionModel` 承接曲目菜单的元数据编辑与下载参数决策（+7 条单测，总计 383 绿），不改变任何界面表现。

### 补充记录：代码页路由排序统一与导航打断治理（工程治理，v1.0.113 / 263，2026-12-26）

- `PushRoute` 29 个路由按 6 个功能域分组声明，`AppShell` 的 `when (route)` 分支严格按同一顺序排列，修正 3 处缩进与「23 个」过期注释。
- 修复播放页退场未播完重开时旧下滑协程继续拉低进度、旧页重复压栈，以及进场协程与预返回手势抢 `underRoute` 的竞态（`PushStackMath` 纯模型 + 5 条单测，总单测 388 绿）。

### 补充记录：播放器与数据层包职责物理归位（工程治理，v1.0.114 / 264，2026-12-26）

- 新建 `feature/player/` 包收拢 8 个播放详情页/歌词面板/进度条/队列/封面翻转与编辑/播放弹层文件，与 `feature/library/`（12 个纯曲库页与菜单）职责分离。
- `data/` 根目录只留 `Models.kt`（Track 核心模型）与 `SettingsStore.kt`，其余 25 个按职责归入 `data/library/`、`data/lyrics/`、`data/track/`、`data/util/`（另 `OnlineFavorite` 归入 `data/online/`）；`AppShell` 补充 8 段分区目录注释，9 个文件成员 private 函数归拢至公开接口之后。
- 纯结构搬迁无 UI/交互变化：单测 388 全绿、非基线 lint 13 持平、基线 204 零 stale、verify 14/14。

### 补充记录：播放页组件实现拆分与代码治理收口（工程治理，v1.0.115 / 265，2026-12-26）

- 播放详情页 `TrackDetailPage.kt` 拆为 5 个文件（主详情 + 平板分栏 / 手机横屏与封面页 / 封面羽化与共享翻转层 / 底栏与标题控件），纯实现归位不改变 Melox 对标视觉与动效参数、不改变 `remember` 顺序；`OnlineSearch` 拆出歌词缓存与请求解析内部实现文件；`SettingsPage` / `MyPage` 回调按域打包。
- 根目录新增 `CONTRIBUTING.md` 开发者接手说明书并在 `README.md` 挂入口，明确纯逻辑下沉 `*Model`/`*Math` 单测优先、UI 保持 miuix 原生组件与薄壳决策分离。
- 纯工程治理零界面改动：单测 391 全绿、非基线 lint 13、基线 204、verify 14/14。

### 补充记录：封面手势纠偏与 Halcyon 风格元信息编辑器落地（v1.0.116 / 266，2026-12-26）

- 探查 Halcyon 源码事实：`PlayerCoverGestures.kt` 本身为左右滑切歌、下滑 dismiss（未做上下滑切歌），`SongMetadataEditorSheet`（`SongMoreMetadataSheets.kt`）为 miuix 底抽屉左 X/右 ✓ + SectionHeader/分组卡（封面大卡与操作按钮 + 字段卡）+ `MetadataField`（label 右侧撤销/重做、输入框右侧清空 X）。
- 本项目按用户明确诉求取舍：①彻底删除封面长按弹出的 `CoverActionOverlay`（全形态清掉 `CoverActionHandlers` 参数链与原 `CoverPickerSheet`），不再干扰左滑看歌词；②封面页采用用户要求的**上下滑切歌**（上滑下一首、下滑上一首，纵向主导锁定让横向给 pager），顶栏保留下拉收起；③换封面/保存封面/还原封面全部并入对标 Halcyon 的 `MetadataEditPanel`（独立文件 + `FieldUndoRedo` 纯逻辑单测 + 内嵌封面选择子页不叠 sheet）。
- 质量：单测 397 全绿、非基线 lint 13/0、基线 204、verify 14/14。

### 补充记录：封面上下滑切歌手感调稳（v1.0.117 / 267，2026-12-26）

- 针对 v1.0.116 真机反馈「上下滑切歌太灵敏」，将 `trackSwipeChangeTrack` 从途中越阈值立即触发改为松手按最终净位移结算（支持中途回拉反悔），触发阈值 64dp→96dp，垂直方向锁定锥角收紧至 `abs(dy) ≥ abs(dx)×1.8` 且过 1.5 倍 touchSlop。纯手感参数与结算时机调整，不改界面。
- 质量：单测 397 全绿、非基线 lint 13/0、基线 204、verify 14/14。

### 补充记录：上下滑切歌方向锥角放宽至 1.5 倍（v1.0.118 / 268，2026-12-26）

- 按用户反馈将 `VERTICAL_DOMINANCE_RATIO` 从 1.8 调至 1.5（松手结算与 96dp 阈值保持），兼顾斜向稍偏竖时的触发顺滑度与纯横向看歌词不抢手势。单测 397 全绿、verify 14/14。

### 补充记录：源优先级排序 UI 补齐与备份恢复落地（v1.0.119 / 269，2026-12-26）

- **第 4 口（在线智能换源）收尾补齐**：源优先级持久化 `StreamSourcePreferences.setOrder` 早在 v1.0.98 已就绪但缺操作界面，本版补上「设置 → 播放 → 跨源优先级」拖拽排序弹层（长按拖动 + 上移/下移 + 恢复默认，立即写盘生效），第 4 口 UI 闭环。
- **第 10 口（扩展能力）首项落地「备份与恢复」**：SAF JSON 导出/导入设置与主题（含本地壁纸/开屏图文件）、收藏与最近历史、元信息覆盖、自定义封面映射与本地图片、源优先级；合并恢复 + 先预览摘要再确认 + 类型标签防混读 + 排除账号 Cookie 与下载目录 SAF 授权。第 10 口其余项（Last.fm 同步、MusicFree 兼容层等）按优先级暂不推进。
- **自定义封面一致性补齐**：自定义封面同步扩展到曲库列表/网格、本地与在线收藏、播放队列、听歌统计与我的页预览卡，全列表通过 `revision` 订阅实时刷新。
- 本批未动的其余借鉴口（第 2 口逐字变色恢复与否待拍板、7.2 交叉淡入淡出、7.3 卡拉 OK、第 8 口余量、第 9 口 HyperOS 超级岛/状态栏歌词）已在 `docs/优化待办清单.md` 逐项记录原因。

### 补充记录：第 2 口逐字歌词同步变色正式落地（v1.0.120 / 270，2026-12-26）

- **用户拍板恢复的前提**：「大部分都同步，不能唱到了某个字颜色没跟到」。复盘 v1.0.19 撤掉根因（`Σword.length / line.text.length` 比例切字 + 普通 LRC 按含句尾空白的行时长均分假上色）后，改为**纯真实词时间戳区间模型** `data/lyrics/LyricWordTiming.kt`：
  - 映射到原行文本真实字符区间，不做字数比例换算；
  - 词间换气空隙停在上一词末尾，只在当前词自身 `[startMs, endMs)` 内插值；
  - 无词级时间或残缺词表回退整行高亮，绝不伪造逐字。
- **来源与入口**：网易云 `yv=-1` 拉 YRC（`shouldUseYrc` 门槛防半首逐字，`tlyric` 补翻译），酷狗沿用 KRC，QQ/酷我保持 LRC 不假变色；本地旁挂 `.krc/.qrc/.ttml/.lrc` 优先级不变。
- **渲染**：`LyricWordLitText` 以 `derivedStateOf` 按跨字整数 `litEnd` 更新 + 原生 `Text`/`AnnotatedString`（已唱 `colors.primary`、未唱主色 42% 透明），译文行维持整句透明度联动；三处播放器布局共用 `LyricsPanel` 零签名改动生效。
- **开关与持久化**：设置页「播放 → 逐字歌词变色」默认开，`SettingsStore.lyricWordColoring` 持久化、纳入备份恢复，`LyricWordColoringPrefs` 即时联动。
- **验证**：单测 410 全绿（+7 `LyricWordTimingTest`），非基线 lint 13/0、基线 204、`lintVitalRelease` 0/0、verify 14/14。第 2 口核心「逐字歌词高亮」正式补齐，剩余对唱/背景人声/注音扩展与超级岛/状态栏歌词未做。

### 补充记录：歌词页外观重构与跨源逐字补齐（v1.0.121 / 271，2026-12-26）

- 用户对歌词页审美提出明确要求：去掉列表选中式的左侧竖条与灰底圆角块，采用 HyperOS / 澎湃音乐居中大字风——全部行居中排版，当前行 26sp Bold 主色（或逐字点亮），其余行统一 22sp 灰阶、按距离分 4 档透明度（1/0.54/0.42/0.32），行高最小 54dp，译文居中缩小字号联动。
- 逐字歌词可用性：歌词变色从「只靠本源词接口」升级为「本源优先 + 跨源严匹配后台补齐」。用户可明确看到底部来源标注与词型（逐字/逐行），并能在设置页开关跨源补齐、选择酷狗或网易云优先。后续其它借鉴项（对唱/背景人声/注音等）若依赖逐字时间戳，可复用 `WordLyricMatchModel.hasUsableWordTiming` 判断词表质量，避免低质量词表误判。

### 补充记录：7.2 交叉淡入淡出（Crossfade）借鉴落地与适配差异（v1.0.122 / 272，2026-12-26）

- **借鉴来源（只读参考，未改 Example）**：Halcyon `CrossfadePlaybackCoordinator.kt`、`SwitchableLocalPlayer.kt`、`SessionPresentationPlayer.kt`。
- **借鉴点**：①主备双 ExoPlayer，备播放器 `handleAudioFocus=false` 预缓冲下一曲，临近歌尾在窗口内重叠起唱；②等功率曲线（sin/cos）避免中点音量塌陷；③过渡结束才 promote 提升新主播放器，旧播放器延迟 ~800ms 再停清场防混音器爆音；④手动 seek / 跳歌立即取消过渡恢复主曲。
- **按本项目（Media3 1.7.1）做的差异适配（不照搬 Halcyon 的部分及原因）**：
  - Halcyon 用新版 `ForwardingSimpleBasePlayer.setPlayer` + `SessionPresentationPlayer` 在 crossfade 开始时就提前切换封面/歌词；本项目 Media3 1.7.1 的 `ForwardingSimpleBasePlayer` **没有公开 `setPlayer`**，而 `MediaSession.setPlayer` 原生公开可用。因此改用 `MediaSession.setPlayer` 在 promote 完成时切会话，配合一次同位置原地 seek 推 PlayerInfo + UI `onPositionDiscontinuity` 幂等对账。重叠期间 UI 保持旧曲封面/歌词至切换完成（听感自然、歌词进度不回跳）。
  - 增益不放进 `AudioProcessor` 链，改挂 `RemusicAudioSink.handleBuffer` 出口原地 PCM 缩放（适配本项目 `RemusicAudioSink` 高解析浮点直通自定义补音效架构，避免浮点路径不加载自定义 processor 导致漏声）；不动 `Player.volume` 以免和本项目「起播/暂停淡入淡出」冲突。
  - 未照搬「来电焦点由切换包装层处理」的复杂逻辑，而是在 promote 时由 Service 显式交接 `setAudioAttributes(attrs, handleAudioFocus)` 与 `becomingNoisy`，保证 promoted 新播放器来电能正常自动暂停。

### 补充记录：第 9 口超级岛 / 状态栏歌词落地与 Megurine 播放设置图标对齐（v1.0.123 / 273，2026-12-26）

- **播放设置（音效入口）图标对齐 Megurine**：Megurine `PlayerTransport.kt` 功能栏第 3 颗按钮（打开播放设置抽屉）用 `MiuixIcons.Symbol.Audio`，我们将对应打开「播放与音效」抽屉的入口在三套播放器布局（竖屏 `TrackDetailPage`、横屏 `LandscapePlayerLayout`、宽屏 `WidePlayerLayout`）中统一从 `Symbol.Tune` 改为 `Symbol.Audio`。
- **超级岛歌词借鉴落地（参考 Halcyon / Megurine 交互与 Focus 协议，未复制 AGPL 代码、未改 Example 只读仓库）**：
  - 两家均用独立前台服务发 `business="lyric_display"` 的 Focus 通知；本项目用纯原生 `JSONObject` + `Bundle` 实现 `param_v2` / `island`（`bigIslandArea`、`smallIslandArea`、`progressInfo`）结构，不引第三方 `focus-api` AAR。
  - 两家原版均提供 Shizuku 断 XMSF 网络绕过白名单选项；**本方案明确不做**（路线第七节排除项，避免断网打断在线播放）。因此不做「岛外浮窗」与 XMSF 断网请求，专注 `enableFloat=false` 安静岛内容展示。
  - 歌词分栏策略：参考 Megurine 左右栏切分思路，下沉纯 JVM `SystemLyricModel`（CJK 权重 2、英文按词不断词、超宽句滚动窗口不依赖 `indexOf` 防重复句切错位置），附 7 条单测覆盖。
- **状态栏歌词借鉴落地**：对齐 Halcyon `DesktopLyricService` 的 `statusBarMode`（`FLAG_NOT_TOUCHABLE` 穿透、挖孔 `layoutInDisplayCutoutMode`、副行与暂停隐藏），在此基础上加实时拖动微调弹窗与 `StartActivityForResult` 授权返回自动开启，适配不同机型状态栏高度与挖孔位置。
- **本口后置未做**：桌面自由拖拽大字歌词悬浮窗、超级岛拖拽分享卡片（含网易云匹配与外链生成）、Shizuku 绕过白名单。

### 补充记录：桌面大字歌词悬浮窗与元信息扩展字段落地（v1.0.124 / 274，2026-12-27）

- **第 9 口桌面自由拖拽大字歌词悬浮窗（对齐 Halcyon 桌面歌词交互定位）**：
  - 桌面歌词不另起服务/进程，直接并入 `SystemLyricSyncEngine` 统一调度，与超级岛、状态栏歌词共享 `SystemLyricDataSource` 歌词/封面缓存和行索引解析（跨源逐字缓存 key 完全一致，不会桌面歌词逐字与播放页不同步）。
  - 采用纯原生 `View` 自绘而非 Compose（系统级悬浮窗无 ComposeView 生命周期宿主开销，避免锁屏/跨 App 悬浮窗组合树泄漏）；主行进度采用已唱/未唱两段分区裁剪实现行内跟唱（有词级时间戳按词插值，普通 LRC 按行线性），超宽句按进度横向跟移不溢出屏幕。
  - 交互边界：未锁定时窗口矩形内可拖动、单击唤出控制条（含切歌/锁定/回 App），窗口外 `FLAG_NOT_TOUCH_MODAL` 穿透；锁定后加 `FLAG_NOT_TOUCHABLE` 100% 穿透，解锁入口收在设置页「锁定位置」开关，避免穿透态下点不到窗口死锁。
  - **第 9 口至此仅剩**：超级岛长按拖拽分享卡片未做；Shizuku 断 XMSF 绕过白名单按路线明确不做。
- **第 8 口元信息扩展（小尾巴）**：元信息编辑面板在 4 基础字段上补齐流派（genre）、年份（year）、音轨号（trackNumber）3 个字段（含撤销/重做与保存前格式校验 Toast），继续走 `TrackOverrideStore` App 内覆盖层（不写物理文件标签），文件信息面板同步展示。第 8 口仍余自建歌单拖拽排序与下载命名模板。

### 补充记录：参数均衡器 8 滤波器与下载命名模板落地（v1.0.125 / 275，2026-12-27）

- **第 7 口参数 EQ 滤波器 3→8 扩展**：参照 RBJ Audio EQ Cookbook 标准双二阶，新增低通（LowPass）、高通（HighPass）、带通（BandPass，恒 0dB 峰值版）、陷波（Notch）、全通（AllPass，仅调相位）5 种滤波器类型，加原 Peak/LowShelf/HighShelf 共 8 种。适配差异处理：cutoff 类滤波器与 gainDb 解耦（用 `isNeutral` 统一中性判定），UI 隐藏其增益滑杆避免误导用户。第 7 口仅剩 7.3 卡拉 OK 人声消除（高风险）未做。
- **第 8 口下载命名模板**：参考 Megurine 命名习惯并贴合 REmusic 设置结构，新增 `DownloadNameModel` 纯函数模板引擎（6 种占位符 + 示例实时预览 + 非法字符/扩展名/长度保护）与设置页弹窗，保持默认命名与旧版一致、不改已下载文件。第 8 口仍余自建歌单内歌曲拖拽（需先建本地歌单快照表才有意义）与物理标签写入（风险后置）。

## 音效界面降噪重构补充记录（v1.0.126）

- **参考来源**（只读参考，未改 `Example`）：
  - Halcyon `ui/settings/ParametricEqualizerSection.kt`：`SwitchPreference` 后 `if (!enabled) return@Column` 的「开关关闭即收起内部」原则，被我们移植为参数均衡器 `if (!config.enabled)` 分支只渲染一行说明。
  - Megurine `ui/screens/EqualizerScreen.kt`：单页只聚焦「预设 + 频段调节 + 一个高级音效开关」的克制结构，启发我们把音效页从 11 卡平铺拆成「风格 / 均衡器 / 设备与高级」三分页，并把高级系统叠加项收纳进独立分页。
  - Halcyon `PeqBandRow` 的紧凑行式频段组织：我们结合 miuix 卡片风格进一步做成手风琴摘要行（一次只展开一段），避免多段全部摊开成滑杆墙。
- **未照搬的部分**：Megurine 固定 10 段竖向推子台未照搬，因为本工程系统 EQ 频段数由厂商接口动态返回（不固定 10 段）。

## 分段器布局修正补充（v1.0.127）

- v1.0.126 把固定分段 TabRow 放在 `ImmersiveSubPage` 内容顶部导致与折叠大标题重叠；v1.0.127 改回项目内已验证的 `DuplicatesPage` 模式（分段器放 `LazyColumn` 首项随内容滚动），并统一全页外边距 `sidePad` 与 `SectionCard` 一致，三个标签收敛为「风格 / 均衡 / 高级」二字等宽。

## 音效页改回整页纵向滚动（v1.0.128）

- 参考 Melox / HyperOS 设置页与 Halcyon `EqualizerScreen` 的纵向分组流：用户反馈分页 Tab 割裂后，移除分段器，改回单一连续列表，靠卡片折叠与手风琴（借鉴 Halcyon `if (!enabled) return` 开关收起原则）保持页面清爽。
## 第 8 口补齐、第 9 口收官与第 10 口扩展能力落地（v1.0.130）

- **第 8 口剩余项落地**：
  - 本地自建歌单独立于线上引用歌单：纯 JVM `LocalPlaylistModel`（负 id 公式与 `OnlineTracks` 严格一致）+ `LocalPlaylistStore` 原子落盘 + `LocalPlaylistsPage` 固定行高半行步进长按拖拽排序、JSON/m3u8 导入导出（m3u8 附自定义 `#EXT-X-REMUSIC` 元数据行实现无损回导，同时兼容普通 m3u8 播放器）。
  - 元信息补全：`composer` / `lyricist` / `rating`（1~5 星，0 不覆盖）并入 `TrackMetaModel` 覆盖体系；自定义歌词文本独立存 `TrackOverrideStore`，在 `AppShell.loadLyricsFor` 与 `SystemLyricDataSource.loadLyrics` 缓存前短路且不写缓存，恢复原歌词零成本。物理写回原文件标签因 Android 11+ 权限与文件风险继续不做。
- **第 9 口收官（超级岛长按拖拽分享）**：Halcyon 的超级岛分享依赖系统媒体通知内 `miui.focus.param.media` 的 `shareData`。我们包装 Media3 `DefaultMediaNotificationProvider` 注入该字段（Media3 1.7.1 的 `MediaNotification.Provider` 无 `getNotificationChannelInfo`，只需实现 `createNotification` 与 `handleCustomCommand`），非直连平台后台网易云搜索匹配链接并缓存后原地静默 `notify` 刷新，设置开关默认开启。
- **第 10 口扩展能力落地（5/5 规划子项）**：
  - Last.fm：纯 JVM 签名与 `ScrobbleAccumulator` 状态机（防暂停/跳变累计真实时长，NowPlaying 开播即发，Scrobble ≥30s 且播过半或满 4 分钟只发一次），由 `PlaybackService` 下挂的 `ServiceExtensionHost` 每 5 秒采样（支持本地与在线歌，跳过直播流），失败队列落盘重试。
  - MusicFree 插件：未采用把 Node 整套搬进 QuickJS 的重方案，而是每插件独立 WebView 沙箱 + `MfShim` 桥接 `axios`（含 arraybuffer/base64 与 gzip）和基于 `DOMParser` 的轻量 `cheerio` 子集；搜索结果打 `mf:` extra 前缀接入 `Source.PLUGIN`，与原 LX QuickJS 插件并行共存互不干扰。
  - LISTEN.moe：官方 `fallback` 流媒体地址作为 `format = "RADIO"` 曲目播放（Last.fm 自动跳过、回放进度逻辑兼容），GraphQL `playStatistics` 拉最近播放列表（不伪装成 WebSocket 实时当前曲）。
  - AI 歌曲解读：OpenAI 兼容接口 + 内置三段短评提示词（限定 260 字内），结果 LRU 缓存。
  - 局域网网页遥控：纯 JDK `ServerSocket`（不引第三方 Web 服务器依赖，控制包体），深色单页内嵌每 1.5s 轮询状态，随机 token 校验，ZXing 本地生成二维码。
- **第 10 口明确不做**：MV / 动态封面全套（第七节「暂不做」项维持）；Shizuku 绕白名单、物理写回标签不做。


---

## 补记：音效广场 UI 交互整体重做（v1.0.131）

- 应用户要求放弃折叠文字入口，改为「链路总览 + 四分区 SmallTitle + 常显控制面」结构：风格双列全平铺网格、音色精调常显、切歌过渡时长常显、系统 EQ 预设与频段推子常显、空间/厂商音效合并一卡、直通/音调合并一卡。
- 参数 EQ 采用「动态频响曲线（点节点切频段）+ 5 列频段序号矩阵 + 常显单段 Crossfade 编辑台」，在不平铺十套滑杆的前提下满足无「展开」文字与整洁低噪诉求；全页统一颜色、弹簧缩放与 Crossfade 过渡。

### 补充记录：音效广场平面一体化与自适应栅格（v1.0.132 / 282，2026-12-28）

本轮无新增音频算法或外部功能，属于音效页（对标 Melox 音效链路信息架构）的 UI 完成度收口：取消 v1.0.131 残留的内嵌参数编辑卡中卡与链路箭头流程盒，改为「顶部链路状态一句话 + 单卡平铺预设/矩阵/内嵌编辑面板」；以短标签风格卡 + 原声通栏行解决窄格文案省略与孤格问题；全部网格接入按宽度与字体缩放自适应列数的 `adaptiveGridColumns` 纯规则。借鉴经验：Melox 风格设置页层级清晰的前提是「一层容器 + 明确底/面色差 + 短文案定宽栅格」，嵌套大内边距分组容器在小屏弹层内会成倍吞噬宽度并放大视觉噪声。

### 补充记录：均衡器对标 Melox 原生图形推子（v1.0.133 / 283，2026-12-28）

本轮直接对标 Melox EqualizerScreen.kt 与 EqualizerSettings.kt（上游 ce39a58）重做音效广场的自定义均衡器：不再在自研面板上暴露专业参数滤波器的 Q 值、滤波器类型与前级增益，而是复用 Melox「开关 + 曲风预设横排 + 10 根纵向推子 + 重置」的极简模型。推子采用 Melox 已验证的「自绘圆角轨道与圆点 + 全透明官方 VerticalSlider 覆盖」方案，并用固定 width 对齐轨道半径，使触摸滑块位移与绘制圆点完全一致。音频层不照搬 Melox 的 AudioTrack 处理器，而是驱动 REmusic 原生 SoundProfile 10 段 peaking DSP（±6dB 与预设 0.5dB 步进对齐 Melox），因此与上方音色风格共用同一条 DSP、同一套快照持久化与冷启动恢复；首次接管时自动关闭遗留参数 EQ，杜绝隐形双层染色。

### 补充记录：音效对标 Melox 三级模块入口与详情页（v1.0.134 / 284，2026-12-28）

本轮对标的是 Melox 的信息架构而非单个控件（`AudioEffectPreferences.kt` 的 `ArrowPreference` 列表 + `PlaybackSettingsSheets.kt` 的 `AudioSettingsSheet` 紧凑抽屉 + `FullPlayerScreen.kt` 中 `showAudioSettings = false; onOpenEqualizer()` 先关抽屉再跳 `EqualizerScreen` 独立页的跳转模型）。REmusic 据此把音效拆成三级：第一层入口层（播放页紧凑半屏抽屉与设置「音效」整页模块中心共用 `SoundEffectsHub`）只呈现链路总览和 5 个带当前状态摘要的模块行；第二层详情层（`PushRoute.SoundDetail(section)`）经现有 `openPush` 页面栈滑入，带独立大标题、返回键与预测性返回，每页只放该模块 1~2 张卡。借鉴经验：在功能类型多且互斥关系复杂的音效页里，「控制密度管理」比「同屏塞满后靠样式降噪」更根本——入口层只给状态和导航、详情层只给单一职责控件，既不牺牲任何功能，又彻底切断跨模块误触。

### 补充记录：音效抽屉/整页分流与全栈常驻导航（v1.0.135 / 285，2026-12-28）

本轮继续参照 Melox 的音效信息架构，但修正了 v1.0.134 两处「形似而神不似」的细节：一是 Melox `AudioSettingsSheet` 从弹层进入子设置后回到外层弹层语义仍在，而我们之前把「先关抽屉」做成了返回后彻底收起——现在改为「临时让位 + 返回落点自动重开抽屉」（`restoreSoundDetailDrawer`），既避免详情滑出时两层界面重叠，又保证返回后还在音效菜单里继续挑选；二是 Melox 的详情栈天然保留各层实例状态，我们据此把 `AppShell` 的 push 渲染从「只画上下两层」升级为 `pushStack` 全栈 `key(route)` 常驻（隐藏层 `alpha=0` 且拦截触摸、`LocalPushLayerActive` 屏蔽隐藏页局部 `BackHandler`），彻底修好多级二级页返回位置重置。视觉规划上把「半屏抽屉求快」与「整页设置求舒展」拆开：抽屉保留高密度 5 行列表，设置整页采用主题色柔和渐变 Hero 与 2×2 大图标宫格 + 底部通栏横幅，延续「不多、不乱、不杂」的入口层降噪原则。

### 补充记录：纯工程治理，无交互与 UI 变化（v1.0.138 / 288，2026-12-28）

本轮不涉及 HALCYON / Megurine / Melox 借鉴路线的任何 UI 或音频链路变更：音效三级入口、全栈常驻 push 导航、关于页分组等均保持 v1.0.137 现状。仅做代码审计修复（下载管理器并发与 SAF 删除、挂起链路取消传播 `runCancellableCatching`、内置网易云脚本 404 与 shiliu 洛雪源地址、源健康 `lastReason` 清理、`Resolve.searchCandidates` 阈值）以及 `CONTRIBUTING.md` 目录地图与基线对齐；外部接口全量复核结论见 `docs/优化待办清单.md` 本轮记录。对后续借鉴路线的影响：`data/util/Cancellable.kt` 与 `CONTRIBUTING.md` §3.15 成为新增在线源/插件适配代码的硬约定（挂起调用不得用裸 `runCatching`、外部标识拼路径前必须校验字符集）。

### 补充记录：Miuix 0.9.5-rc07 依赖升级带动的基础观感（v1.0.139 / 289，2026-12-30）

本轮无自研 UI/交互改动，仅把 Miuix 五件套从 0.9.5-rc06 升到 0.9.5-rc07。对借鉴路线的影响在「基础材质与控件手感」：官方在 rc07 统一了平滑圆角与边缘光（所有 Switch/Slider/卡片控件与玻璃面共享 Squircle 轮廓与 `GlassShape.extension` 光边），修复 Android 空间模糊接缝并调优 progressive blur 淡出，弹层退出即放行下层触摸；这些直接改善本项目的顶栏/底栏/音效抽屉/弹层观感。上游新增的 `GlassActionBar`、`GlassTopAppBar` 交替按钮、`GlassSearchOverlay` 查询态外提、`GlassCapsule`、`LocalSquircleEnabled` 与（下个 tag 才发布的）`TextFieldPreference` 可列入后续对标 Melox / Megurine 时的可用积木；rc07 的 3 项破坏性变更（`GlassShape.smoothing`、`ColorPalette.indicatorRadius`、5 个图标名）本项目均未引用。

### 补充记录：接入 miuix 官方 Preference 与弹窗控件（v1.0.140 / 290，2026-12-30）

本轮不涉及 Melox 借鉴路线的新功能，方向相反：把之前为对标 Melox/老版 Flutter 手写的控件迁回 miuix 官方 API。A/B：均衡器频段 dB 输入、音调精确输入、解锁页 EKey 输入三个弹窗从自研 `Dialog + BasicTextField + 手绘按钮` 改为官方 `OverlayDialog + TextField + TextButton`，获得与系统一致的底部半屏弹出/收起动画、预测性返回与键盘避让，并删掉一套自绘按钮；D：新增 `miuix-preference` 依赖并把设置页 Miuix 风格的开关行换成官方 `SwitchPreference`（`Role.Switch` 语义），Melox 玻璃风格设置页保持原样。对后续路线的影响：官方 `OverlayDialog`/`TextField`/`TextFieldPreference`/`SwitchPreference` 已验证可接入，后续若 miuix 官方主题色自定义与底栏效果/自定义能力成熟，可把目前仅缺的 Melox 独有能力列为替换前提再评估是否抛弃 Melox 双风格；均衡器 10 段推子继续保持 Melox 同款结构与 0.5dB 步进，不因本轮改动。

### 补充记录：去 Melox 双风格统一 Miuix 与过渡/底栏自定义（v1.0.141 / 291，2026-12-30）

本轮按用户新拍板正式结束「Miuix 原生 / Melox 玻璃」双风格并存：所有标准控件继续走官方 Miuix API，原来被锁在 Melox 里的主题取色、染色、壁纸、字阴影与玻璃材质全部并入统一 Miuix 作为可选能力，设置页不再有界面风格入口；旧 Melox 用户自动迁移为开启毛玻璃卡片 + 液态底栏，其余配色/壁纸偏好保留。玻璃材质继续遵守「卡片只用纯绘制、不挂实时 shader」的 HyperOS 兼容红线。交互参照方面新增两条自研过渡：搜索页保留独立路由与会话，但从顶栏搜索按钮/发现页搜索条/文件夹空态卡片的真实锚点矩形圆角展开成全屏（返回收回）；二级页程序化转场改为卡片从中心 0.92 放大淡入、旧页轻微缩小后退，播放页 sheet 与预测返回手势沿原逻辑不变。底栏在自建 `GlassNavBar` 上补齐三预设（液态折射 / 磨砂玻璃 / 实色）与独立参数滑杆，不再依赖双风格切换。对后续借鉴路线的影响：Melox 仅作为历史交互参考保留在注释与文档中，不再作为独立风格分支维护；后续 UI 对标统一以 Miuix 官方组件 + 可选玻璃参数为准。

### 补充记录：发现页搜索收进顶栏与搜索页圆形铺开（v1.0.142 / 292，2026-12-30）

本轮无新增外部功能借鉴，属于 REmusic 自有导航与转场的收口：发现页去掉页内搜索框，搜索入口统一收进顶栏右上角（与曲库页同一个 `IconButton`）；搜索页共享容器从圆角矩形展开升级为以点击入口为圆心的圆形铺开，退出时（含 Android 14+ 预测性返回跟手/系统返回键）沿同一圆形轨迹缩回，不再套通用二级页卡片滑出导致「闪没」。对后续路线的影响：根页右上角操作位统一为「曲库/发现=搜索、我的=设置」，`PushRoute.Search` 继续独立于普通卡片缩放的 push 转场，后续若再做入口转场应优先复用圆形裁剪 + 真实锚点矩形坐标。

### 补充记录：设置页圆形铺开、搜索闪动修复与播放胶囊容器动画（v1.0.143 / 293，2026-12-30）

本轮仍是 REmusic 自有导航转场收口，无新增外部功能借鉴：搜索/设置共享 `CircularRevealPage` 圆形铺开与缩回，并修正系统返回手势提交时圆先回弹全屏的闪动；播放页由整页从底部滑入改为从底栏迷你胶囊容器展开/缩回的 `CapsuleRevealPage`，下拉收起手势也改由胶囊面板实时收缩。对后续路线的影响：搜索/设置等入口页统一复用入口锚点圆形转场；涉及底部迷你胶囊的页面切换优先走 `miniBarRect` 容器形变而不是整页位移。

### 补充记录：官方控件收尾与过期注释审计（v1.0.144 / 294，2026-12-30）

本轮不涉及功能借鉴，只把 miuix 官方控件迁移收尾：个性化页 HEX 输入从 `BasicTextField` 迁官方 `TextField`，扫描规则页勾选从自绘圆+勾迁官方 `Checkbox`；元数据面板转圈本就是官方 `CircularProgressIndicator`。同时清理统一 Miuix 后已过期的注释（Checkbox/Switch「Miuix 没有」、双风格残留、QqZzcSign「未调用」、源排序「后续拖拽 UI」等）。审计仍发现 19 处 `isMiuix()` 恒真死分支与约 8 处原生 `Dialog` 可后续迁 `OverlayDialog/GlassDialog`，本轮未动。对后续路线的影响：标准控件清单里自绘输入框与勾选已清零，后续新增界面直接复用官方 TextField / Checkbox / TextFieldPreference（rc08 后）。

### 补充记录：统一 Miuix 收尾（v1.0.145 / 295，2026-12-30）

本轮不涉及功能借鉴，只收尾 v1.0.144 审计遗留：清掉 19 处 `isMiuix()` 恒真分支与恒真/恒假风格函数，解锁页开关换官方 Switch，11 处原生 Dialog 全部换官方 OverlayDialog，`MeloxDialog` 改官方包装，修掉 `StreamPolicy` 两条编译警告。对后续路线的影响：项目内原生 `Dialog` 与恒真双风格分支清零，后续新增弹窗直接使用 `OverlayDialog`；`TextFieldPreference` 等 rc08 后再评估；Melox 命名/注释是否全面改名待用户拍板。

### 补充记录：修复下层页面误播圆形收回（v1.0.146 / 296，2026-12-30）

`CircularRevealPage` 的进度此前未区分顶层/下层，导致设置二级页返回时下层设置页也缩圆；现加 `isTop` 判断，仅顶层 Search/Settings 使用圆形缩回，下层恢复页固定整页。改善设置二级页的预测性返回观感，不涉及功能借鉴。

### 补充记录：设置页重整与二级页顶栏回滚修复（v1.0.147 / 297，2026-12-30）

设置主页按功能域收敛为 5 组 14 行，歌词悬浮与下载备份各自合并为二级页，玻璃实验室并入个性化；同时修复 `ImmersiveSubPage` 累计滚动偏移被上限截断导致深处回滚标题提前展开的问题。属于自有设置架构与顶栏细节修整，不涉及功能借鉴。

### 补充记录：默认主题与设置二级页修整（v1.0.148 / 298，2026-12-30）

补齐个性化缺失的默认色板来源与固定色板选择网格，提供一键恢复默认主题；扩展能力、脚本插件、关于等二级页统一到沉浸顶栏与官方组件，修正主线程网络校验。属于设置自有细节收敛，不涉及外部功能借鉴。

### 补充记录：Megurine 设置视觉与交互源码级对标（v1.0.149 / 299，2026-12-30）

本轮以 Megurine 最新源码（`762e048c`，miuix 0.9.5-rc07）直接对照落地 UI 材质与交互，而非凭截图猜测：
1. 设置分组骨架 `SettingsSection`（12dp 边距 + SmallTitle + 20dp `Card` + 行间 Divider）、`SettingsBadge`（28dp/7.5dp 彩色徽标）、滑块统一官方 `SliderPreference`（标题 + 读数 + 滑轨，不写 summary）；
2. 主题浅色/深色双预览卡 + 跟随系统（Megurine `PlayerSettingsScreen` 与 Melox `ThemeCard` 双参考）；
3. 气泡式展开菜单交互：主题颜色改用 miuix-glass `GlassTransformPopup`（色卡圆点膨胀/缩回，承载色板与 HSV 面板），曲库右上角排序复刻 Megurine `MegurineApp.kt` 的字段 + 倒序两段气泡（用官方 `GlassIconButton` + `GlassIconDropdownMenu` 实现，字段选中态与倒序勾选态高亮）；
4. 全站主卡片圆角统一 20dp、设置卡片外边距 12dp 与分组间距 12dp，并精简设置项解释小字。

### 补充记录：底层依赖升级与玻璃/气泡稳定性收益（v1.0.157 / 307，2026-12-31）

本轮为纯依赖升级与兼容性适配，自有页面结构、主题色 `GlassTransformPopup` 气泡排版、Megurine 风格徽标/20dp 圆角卡片等借鉴布局均无改动。对既有借鉴交互的直接收益：1）曲库右上角排序气泡（对标 Megurine 的 `GlassIconDropdownMenu`）随 Miuix `0.9.5-rc08` 获得上游「连续快速点击卡在打开态」修复与浮层首帧内容刷新修复，交互手感与 Megurine 对齐更稳；2）全站玻璃顶栏/底栏获得 Adreno 8 系着色器崩溃修复与 Squircle 轮廓预计算缓存；3）Symbol 归一迁移顺带把播放队列行尾「移除」按钮从误用的导出箭头（旧 `Remove1` 实为 `Export`）改回设计原意的减号圆圈 `RemoveCircle`（与 Melox `GlassIcons.Remove` 语义一致）。

### 补充记录：接入外部歌词中枢生态，设置页 SuperLyric 卡保持 Megurine 徽标规范（v1.0.163 / 313，2027-01-01）

本轮不改既有借鉴页面的结构、配色与动效。在「歌词与悬浮」设置页新增与既有卡片同规格的 20dp 大圆角卡「SuperLyric 推送」，行结构复用 `SettingsCardSection` + `SettingsBadge`（Layers 紫徽标 / Refresh 蓝徽标）+ 官方 `SwitchPreference` / `ArrowPreference` + `SettingsExpand` 开启后才展开的子项动画（子项行尾用 `ValueText` 显示连接状态读数，不写解释性小字），严格对齐 Megurine 徽标卡规范与项目约定。功能借鉴收益：外部 SuperLyricX + HyperCeiler 超级岛/状态栏歌词等接收端展示 REmusic 的跨源逐字与翻译时，由中枢按 MediaSession 时间轴精确外推，逐字精度与翻译支持优于 REmusic 自带焦点通知自绘纯文本（1.5s 节流）；自带超级岛、状态栏、桌面歌词保留独立开关不变。

### 补充记录：设置枚举项统一气泡下拉与编辑面板官方输入框收敛（v1.0.164 / 314，2027-01-01）

本轮为自有交互一致性与输入框可用性修复，不改借鉴页的借鉴结构：1）将 Megurine 风格徽标卡内的 4 处 `ArrowPreference` 循环盲切枚举项（逐字词源优先、状态栏对齐位置、状态栏文字颜色、桌面歌词文字配色）统一换为 miuix 官方 `WindowDropdownPreference`（与「个性化 → 封面形状」同一官方气泡菜单组件），保留彩色徽标、20dp 圆角卡片与 `SettingsDivider` 行分隔，点选时弹独立小菜单、选中自动收起并显示当前值；2）歌曲信息编辑面板由 Megurine 大封面卡改为紧凑横排封面卡以露出首屏输入框，输入框全部回归 miuix 官方 `TextField` 自带 `label` 与 `trailingIcon` 槽位（撤销/重做/清空收进输入框右侧官方槽位），自定义歌词框启用官方多行 `lineLimits`。属于参考布局的自有微调与 miuix 官方组件规范收拢，不涉及新的外部功能借鉴。
### 补充记录：扩展能力中心总览目录化与官方 miuix-skills 表单规范落地（v1.0.165 / 315，2027-01-01）

本轮依据官方 miuix-skills（已 fork `Gz3192019/miuix-skills`、本地参考库 `Example\UI组件库\miuix-skills` 直连上游）重整「扩展能力」页，同时严格沿用 Megurine 徽标卡借鉴规范与工程外壳：1）外层继续使用 `ImmersiveSubPage` 毛玻璃顶栏与外层避让，内部从 5 个异质模块堆叠的长滚动页改为「总览目录（一张 5 行徽标导航卡，行 `summary` 实时展示连接/启用状态）+ 页内 5 个详情面板」，页内切换不新增全局路由，返回（含系统返回）先回总览再退出；2）所有分组统一 `SettingsCardSection`（20dp 大圆角、`surfaceContainer` 不透明卡面，正文不混玻璃卡）、`SettingsBadge` 彩色徽标、`SettingsDivider`、`SettingsExpand` 开关展开与 12dp 卡片外距/组距，行说明收进 `summary` 而非堆在卡顶；3）严格按官方 `preferences.md` 组件分工：二态 `SwitchPreference`、频道枚举 `WindowDropdownPreference`、动作与编辑 `ArrowPreference`（动词命名）、只读状态 `BasicComponent`（不配 `onClick` 不画假箭头）；4）密钥、URL 等需要确认写入的表单采用官方 `OverlayDialog` + `TextField`（上浮常驻 `label`、与卡片拉开亮度差的底色、`trailingIcon` 清空、字段旁校验红字、等宽 12dp 取消/确认键），草稿由页面级稳定作用域持有并在主动打开时从已保存值初始化，取消/遮罩/返回共用放弃逻辑；退出登录与删除插件先弹说明后果的破坏性确认弹窗；5）网页遥控二维码增加白底圆角安全留白以适配深色与染色卡面，LISTEN.moe 最近曲目与 AI 解读结果均提供清晰的只读排版与一键复制，借鉴生态借鉴与自有扩展能力在交互层级与视觉语言上保持一致。

### 补充记录：扩展能力页单色线稿图标与徽标卡借鉴边界（v1.0.166 / 316，2027-01-01）

本轮对 Megurine 借鉴路线的影响是「借鉴骨架保留、徽标配色按页面解耦」：1）165 为扩展能力中心引入的 Megurine 骨架（`SmallTitle` + 20dp 圆角卡 + 12dp 卡片/组距 + 官方 `SwitchPreference`/`ArrowPreference`/`WindowDropdownPreference`）经官方 miuix-skills 复核合规，全部保留；2）按用户「更换掉扩展能力的彩绘图标」的明确要求，仅扩展能力页去掉 30 处 `BadgeColors` 彩色底块徽标，换为 22.dp 单色线稿 `Symbol`（本页私有 `ExtRowIcon`，破坏性行用 `colors.error`），卡内分隔线改为 `start = 46.dp` 的本页私有 `ExtRowDivider` 与文字起点对齐——验证了 Megurine 卡片骨架与「彩色徽标」可以解耦：去掉彩色块后卡片层次由 `SmallTitle`、20.dp 圆角与分组留白承担，不塌、不乱；3）其他 3 组 Megurine 徽标页（歌词设置、个性化、设置主页/下载备份）仍保留彩色徽标，未做全站一刀切；4）同轮按官方 `miuix-skills`（0.9.5-rc08）完成全项目 248 个 Kotlin 文件的 UI 静态审查（清单见 `docs/UI审查改动项-miuix-skills-166.md`），确认 Megurine 借鉴的卡片圆角、间距、官方 Preference 选型均在规范内，后续若按报告批次整改返回层级与底部安全区，也不推翻这套借鉴骨架。

### 补充记录：扩展能力页徽标口径回调与编辑面板紧凑化（v1.0.167 / 317，2027-01-01）

本轮更正 166「扩展页彩色徽标改单色解耦」结论：用户明确 Megurine 彩色底块徽标（`SettingsBadge`）在扩展能力页**继续保留**，只是总览选项条的彩绘图案/配色要换一组更好看的，二级子页面不要动。因此：1）5 个二级子面板（Last.fm / MusicFree / 电台 / AI 解读 / 网页遥控）内的 25 处彩色 `SettingsBadge` 与 20 处分隔线完整恢复 165 Megurine 徽标卡原样；2）总览 Hub 5 个入口选项条换成另一组语义更贴切的彩色徽标组合——声波（暖橙）、插件积木（亮蓝）、麦克风（莓粉）、魔法棒（魅紫）、万能遥控（青碧），保留 28.dp 彩色底块白图标形态；3）歌词设置、个性化、设置主页/下载备份等其他彩色徽标页继续沿用 Megurine 徽标卡规范，不再提议去彩色底块。另有编辑歌曲信息面板紧凑化调整（64.dp 封面与歌名同排、下方整宽两颗官方 `Button` 单行显示、字段间距收至 8.dp 并补导航栏安全区），属于自有底表内布局疏密优化，不改变 Megurine 徽标卡与官方输入框借鉴结构。

### 补充记录：审查报告 13 项交互与安全区批次落地（v1.0.168 / 318，2027-01-01）

本轮属于「交互语义与系统能力对齐官方 miuix」，不改动 Megurine 视觉骨架借鉴结论：按用户勾选只落地 `01–12` 与 `18` 共 13 项（返回一致性、弹窗本地 show 退场与 cancelled 保护、排序气泡倒序不收起、崩溃弹窗官方 `OverlayDialog`/`Button`/`TextButton`、二级页与底表 `navigationBars` 安全区、悬浮音乐胶囊随导航栏抬高与统一列表预留公式、主题色联动系统栏图标明暗与 Recents 卡片主色、`ImmersiveSubPage` 程序跳顶折叠复位信号、3 处自绘转圈换官方 `CircularProgressIndicator` 与 `SettingsGroupRow` 忙态/Role 语义、4 个输入弹窗常驻 label 与红字校验及正负号键盘、`Glass.kt` 加 `RuntimeShader` 同源判断）。借鉴边界继续收紧：未勾选的视觉/排版类条目（13–17、19、20）一律不动——小分组标题体系、裸 `Text("返回")` 与自定义按钮样式、MiniPlayer 2.dp 细进度线、设置分组标题字号边距等保持现状，后续须用户单独拍板再动。
### 补充记录：歌词微调草稿语义、无障碍语义与分组标题统一（v1.0.169 / 319，2027-01-01）

本轮延续 miuix 官方 `miuix-skills` 规范对齐，不改变 Megurine 借鉴骨架：状态栏歌词「位置微调」按用户拍板的方案 B 改为纯内存草稿预览（实时预览悬浮窗效果，确认才写 `SettingsStore`，取消/返回/遮罩回滚）；按 14/15/19 补齐按钮 `Role` 与 ≥48.dp 热区、分组标题统一 `SmallTitle` token 并去除空组、清理 3 个 0 调用死组件（活跃纯函数 `sleepRemainingMinutes` 迁入 `SleepTimerMath.kt` 保持行为不变）。关于页、我的页标题与扩展页徽标外壳继续遵守用户既定拍板。

### 补充记录：方向图标 RTL 镜像与拖拽边缘自动滚动（v1.0.170 / 320，2027-01-01）

本轮落地审查报告第 20 项的可做子项，不改变 Melox / Megurine 视觉借鉴骨架：方向类 Symbol（返回、前进箭头）通过 `Modifier.mirrorIfRtl()` 在 RTL 语言下镜像一次（LTR 不变）；播放队列、跨源优先级、本地歌单详情三处长按拖拽补齐平滑变速、帧率无关的边缘自动滚动（顺带修复队列二次拖拽闭包旧下标隐患与 120Hz 滚速翻倍）；主 Pager 切页手感与底栏线稿图标按报告自带结论保留现状。


### 补充记录：主页区块入口减负与排序气泡根因修复（v1.0.171 / 321，2027-01-01）

- 曲库主页「为你推荐 / 最近在听 / 听得最多 / 最近添加」四个区块右上角的蓝色文字跳转按钮全部去掉，回到纯标题+副标题的信息层级，减少主页次级动作噪音；听歌统计改由既有「本周听歌统计」摘要卡承接，全部音乐走「我的」页大主卡（均属本工程既有入口，无新增外部借鉴组件）。
- 全部音乐页顶栏收敛为三个同构官方 `GlassIconButton`（排序、播放 `Symbol.Play`、多选 `Symbol.MultiSelect`），解决文字按钮与圆形玻璃图标混排的割裂感。
- 修复 `GlassIconDropdownMenu` 因外层多套无尺寸 `Box` 导致 `matchParentSize` 宿主量成 `0×0` 而不弹出的通用陷阱（排序字段字段项点击立即收起、「倒序」保持展开的既有交互不变，文件夹内容页同步受益）。
- 审查报告已正式完结：16、17、20.3、20.4 维持既定结论不做；关于页、我的页、扩展能力总览外壳未动。


### 补充记录：多选底栏原生主次对称与曲库主页减负留白（v1.0.172 / 322，2027-01-01）

- 多选态底部操作条重构为官方 `Card`（20.dp 圆角）承托的悬浮动作条，以 `AnimatedVisibility` 上浮淡入过渡呈现；内部「加入队列」（中性次按钮）与「播放所选」（实心主色主按钮）等宽对称并排，去掉了原先浅蓝半透明小窄块与右下角孤立计数灰字的拼凑感，也更贴合官方 `Button` 主次语义。
- 曲库主页移除「听得最多」封面横滑区块（听歌统计摘要卡保留，承接听歌统计入口与最常听摘要），并针对去掉右上角文字按钮后的标题高度塌缩问题，统一放宽 `SectionHeader` 上下留白（上 24.dp / 下 12.dp，首块上 14.dp）与卡片间距，恢复首页信息流分组的呼吸感。
- 审查报告维持完结归档状态（16、17、20.3、20.4 不动），关于页、我的页、扩展能力页外壳未动。


### 补充记录：超级岛 Shizuku/Root 白名单绕过门禁与多选收口、字母索引居中（v1.0.173 / 323，2027-01-01）

- **Megurine / Halcyon 借鉴边界正式更新（用户点名 Root/Shizuku 前置条件拍板）**：此前借鉴路线未引入 Megurine `ShizukuXmsfNetworkHelper` / Halcyon 同名类的「临时断 `com.xiaomi.xmsf` 网络绕过超级岛白名单」能力，原因是旧理解误以为断网会切断播放器在线听歌。本轮经源码精读与外部文档交叉核实，确认其阻断对象**仅为小米推送服务 `com.xiaomi.xmsf` 这一个系统包的 UID**，持续窗口仅 100ms 并在 `finally` + `NonCancellable` 中立即恢复，**不触碰音乐播放器网络**，从而解决「非白名单三方应用发 `miui.focus.param` 被系统 `filterWhenNoPermission` 降级为通知栏普通卡片」的根因。
- **对齐 Megurine `LabSettingsScreen` 开关门禁思路并做 Root 兼容扩展**：Megurine 在开启时检测 `isXiaomi` 并调 `ShizukuPermissionHelper.ensurePermission()`，未授权不置 `enabled`；本项目在此基础上允许 Root 作为并列兜底通道（`SuperIslandGate` 纯 JVM 判定：小米 ROM + 通知权限 + Shizuku 已授权或 Root 可用，Shizuku 优先、Root 其次），未达标保持关闭并弹官方 `OverlayDialog` 逐项展示条件状态与引导；`SuperIslandPrivilegeHelper` 的 Shizuku 权限请求流程（`OnRequestPermissionResultListener` + `suspendCancellableCoroutine` + 取消移除监听）直接参照 Halcyon `ShizukuPermissionHelper` 实现。
- **防火墙调用对齐 Halcyon 多后端兜底并加强恢复边界**：采用 `ShizukuBinderWrapper` 包装 `connectivity` / `network_management` binder 后反射 `IConnectivityManager` / `INetworkManagementService` 的 `setUidFirewallRule`（OEM deny chain 9，规则 `2` 阻断、`0` 恢复默认，不关闭 chain 本身），配合 `HiddenApiBypass` 做隐藏 API 豁免；Root 通道用 `iptables -m owner --uid-owner` 幂等清理脚本兜底。若阻断未成功则放弃本次发送、绝不回落普通通知卡片，保证超级岛开关「开了就是真上岛、上不了就不显示假开启」。
- **UI 工程规范沉淀（非借鉴骨架变动）**：全部音乐右侧字母索引严格限制在可视列表区内整体垂直居中、采用整数像素节距消除非整数密度累计偏移（`AlphabetIndexMath` 纯函数 + 单测）；多选态顶栏彻底去文字按钮，底部 20.dp 官方 `Card` 内以 2×2 等宽官方按钮集中承载「全选 / 加入队列 / 取消 / 播放所选」，「完成」按用户拍板更名「取消」。审查报告维持完结状态（16、17、20.3、20.4 不动），冻结外壳文件零 diff。


### 补充记录：超级岛强类型接口直调、连续断网窗口与前置门禁分级（v2.0.0 / 324，2027-01-02）

- **从「反射调用」升级为 Halcyon 同款 `hidden-api` `compileOnly` 模块直调**：Halcyon 在 `ShizukuXmsfNetworkHelper` 中明确指出 Android 16 起部分隐藏 API 不再对反射可见，因此使用独立 `hidden-api` 模块在编译期声明 `IConnectivityManager` / `INetworkManagementService` 接口与 `Stub.asInterface`，配合 `ShizukuBinderWrapper` 强类型调用。本轮对照 Halcyon 源码将 REmusic 超级岛 Shizuku 通道重写为该方案（`compileOnly(project(":hidden-api"))` 保证接口类不打入 APK，经 dex `class_defs` 表解析验证），并彻底去掉旧版按参数个数模糊匹配及 Int 规则值转 Boolean 的危险写法。
- **连续断网窗口对齐 Megurine / Halcyon 时间模型并加强协程安全**：Megurine `XMSF_DURATION_MS` 与 Halcyon `XMSF_STANDARD_DURATION_MS` 核心思想是让密集刷新的歌词共用一次短暂 XMSF 断网窗口，而非每句独立断网/恢复互相踩踏。REmusic v2.0.0 采用 `dispatchGeneration` + `Mutex`（显式 `lock`/`try-finally unlock` 支持锁内挂起 IO）实现 120ms 窗口模型：新歌词在窗口内递增代数直接复用断网状态发送最新通知，最后一句稳定 120ms 后才恢复 `rule=0`；暂停/切歌/关开关取消时在 `NonCancellable` 中立即恢复，保证既不漏发最新句也不残留断网。
- **跨进程残留恢复与真机门禁诚实性（超出参照项目的工程补齐）**：由于 Android netd 的 UID 防火墙规则不随 App 进程死亡自动清除，新增私有 prefs 阻断标记持久化 + `PlaybackService` 启动自愈合清理（`selfHealLeftoverFirewall`），把「绝不把 XMSF 推送永久断网」做成跨进程硬保证。Root 通道要求 `su -c id -u` 真实执行通过才算可用，运行期连续 3 次投递失败自动熔断关闭开关并提示，延续「宁可不发也不发通知栏普通卡片冒充超级岛」的原则。
- **SuperLyric 外部模块联动与前置门禁边界厘清**：对照 SuperLyricX（`HChenX/SuperLyricX`）与 SuperLyric 协议定位，确认 SuperLyric 推送是给外部歌词模块提供歌词数据的通道，前置条件为「Android 8.0+ 且外部 SuperLyric 服务在线且未拒绝」，**不强制本机 Root/Shizuku**；而状态栏/桌面歌词只依赖普通悬浮窗权限，系统均衡器只依赖本机 `audiofx` 能力开放。全项目形成「外部服务门禁 / 特权门禁 / 普通系统权限门禁 / 能力探测门禁 / 纯本地不设门禁」五类清晰标准，所有 UI 交互继续全量使用 miuix 官方组件。
