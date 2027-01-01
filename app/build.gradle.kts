plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    // applicationId 与 namespace 统一为 com.re.music（与 Flutter 版一致）
    namespace = "com.re.music"
    // Miuix 0.9.5 起要求 compileSdk 37.2（平台 37 的 minor revision 2），
    // AGP 9 用 spec 写法指定 minor：release(37) { minorApiLevel = 2 }
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.re.music"
        minSdk = 24
        targetSdk = 37
        // 190 / v-1.0.40.MIUI：修「顶栏没有透明模糊」的真因——
        // 不是模糊没开，是顶栏下面**从来没有内容经过**：源中心把顶部留白做成列表外面的一根
        // Spacer（外加一个状态 Column），LazyColumn 被挤到它们下面，而 LazyColumn 会裁在
        // 自己边界内 → 卡片永远滚不到顶栏后面，采样层顶栏那块只剩空白底色，糊出来就是纯色带。
        // 现在列表从屏幕顶（y=0）开始、顶部留白只走 contentPadding，状态/进度改成浮层，
        // 由 contentPadding 按实测高度预留，第一项不会被压住。
        // 194 / v-1.0.44.MIUI：第四轮优化落地——曲库列表排序/分组只算一次分组键、
        // 点击路径改 id 索引、组合体里不再每次重组做主线程 stat、LazyColumn 补稳定 key。
        // 195 / v-1.0.45.MIUI：修复 QQ 内置音源搜索永远 0 条的回归——
        // search_type=1 时接口回 code=0 但 song.list 恒空，改 0 恢复。
        // 196 / v-1.0.46.MIUI：优化 2/3/8——searchAll 多源并行按原序归并；冷启动缓存回填批量查表、
        // 不再逐首跨线程；取流业务拒绝与链路故障分开，源中心自测不再把 VIP/版权样本误判为源死亡。
        // 197 / v-1.0.47.MIUI：优化 5/6——主题层壁纸判据加 remember；ScanRulesPage / SourcesPage
        // 组合体内的重复计算收敛；AppShell 组合期线性扫与曲目信息页主线程 stat 消除；
        // 搜索页本地过滤挪到后台线程并抽纯函数加测。
        // 198 / v-1.0.48.MIUI：优化 1/4/7——歌词面板改 derivedStateOf + layer 阶段读进度，
        // 逐帧重组降为每句一次，暂停 seek 高亮跟随；SourceHealth 落盘防抖合并；
        // 启动标记文件 IO 挪到 IO 线程，主线程 stat 清尾。
        // 199 / v-1.0.49.MIUI：同步 Miuix 0.9.5-rc06——五件套依赖统一升级；
        // rememberLayerBackdrop 移除 onDraw，改用 backgroundColor，Glass/GlassLab 调用同步迁移。
        // 200 / v-1.0.50.MIUI：玻璃实验室重构为全局玻璃控制台（开关 / 模糊度 / 透明度持久化全站生效），
        // 源中心脚本源统计卡上滑折叠成顶栏下沿的紧凑统计条。
        // 201 / v-1.0.51.MIUI：新增全局「界面风格」切换（设置 → 外观）：
        // Miuix 原生 = 官方色板 + 官方组件（Card/NavigationBar/TopAppBar/Button/BasicComponent 等）、
        // 实色表面、停用玻璃采样与染色；Melox 玻璃 = 保留原玻璃材质与自定义染色。即时生效并持久化。
        // 202 / v-1.0.52.MIUI：Miuix 原生风格保留液态玻璃 chrome——顶栏 / 底栏 / 迷你播放器与 Melox 一致
        // （恢复 GlassTopBar / 悬浮 GlassNavBar / 玻璃胶囊迷你播放器 + 采样层），内容卡片仍走官方实色组件。
        // 203 / v-1.0.53.MIUI：区分两种悬浮底栏材质——Miuix 改用圆角矩形水透镜（边缘折射 + 轻微色散 +
        // 深度感 + 高光描边 + 主色淡染指示块），Melox 保持全圆角柔焦玻璃；修复切换界面风格时
        // MiuixTheme 分支切换导致 AppShell 子树被销毁重建（播放控制器 / 页面状态重置、歌曲名异常）的问题。
        // 204 / v-1.0.54.MIUI：强化 Miuix 水透镜底栏与 Melox 乳白磨砂胶囊的可辨差异——
        // 水透镜改用 16dp 圆角矩形 + 低模糊清透水感（9dp 基准）+ 加宽折射带（26dp/32dp）与色散 0.26 +
        // 去 surface 白蒙版改顶部亮高光/主色水感/底部反光 + 1.5dp 高光边 + 顶部内高光线 +
        // 主色淡染指示块（12dp 圆角）；Melox 保持 25dp 乳白磨砂胶囊 + 细描边 + 中性指示块。
        // 205 / v-1.0.55.MIUI：底栏形状改回全圆角胶囊（与 Melox 完全一致），只保留材质差异——
        // Miuix 清透水透镜折射 vs Melox 乳白磨砂；指示块也恢复全胶囊。
        // 207 / v-1.0.57.MIUI：第九轮优化——SourcesPage 子组件拆到 SourceWidgets.kt；新增 M3U8 收藏导入导出
    // 与「跳过静音」开关；Android Lint 接入发布闸门（存量问题进 lint-baseline.xml，新增 Error 直接拦构建）。
    // 208 / v-1.0.58.MIUI：第十轮——ReplayGain 响度均衡：扫库时读 ID3v2(TXXX/RVA2)/FLAC/Ogg/MP4 的
    // 响度标签写入曲库缓存；播放时随 MediaItem extras 下发，DSP 在「原声」下也能单独施加增益并让
    // 限制器兜底；设置页新增「ReplayGain 响度均衡」开关；曲库缓存版本 3→4，旧缓存增量补读一次标签。
    // 209 / v-1.0.59.MIUI：设置页「跳过静音」「ReplayGain 响度均衡」两行由右侧「开/关」文字改为
    // Miuix 官方 Switch 真实开关（Miuix 原生与 Melox 两种界面风格的渲染分支都支持 switchState）；
    // 点开关或整行均可切换，状态仍由 AppShell 翻转并落盘 / 通过 Session 命令实时生效。
    // 210 / v-1.0.60.MIUI：新增内置音源「GD 音乐台」——签名聚合 3 个精选子源（JOOX / TIDAL / 网易云），
    // 支持搜索、320k 取流（代理/相对地址归一化）、LRC 歌词与源中心自测；自定义 K[59] 轮常量 MD5 + 10 秒时间窗 401 自动刷新。
    // 211 / v-1.0.61.MIUI：GD 音乐台扩容——实网可用的 7 个子源全部作为独立音源（JOOX / TIDAL / 网易云 / 酷我 /
    // Embeat / Apple / B站），单源搜索只发 1 次请求并支持播放/下载/歌词；GD 全局请求 300ms 节流；B站结果直取封面。
    // 212 / v-1.0.62.MIUI：修复设置页播放倍速显示错位——统一 SpeedLevels 7 档（0.5~2.0）与 formatSpeedLabel；
    // 设置页倍速弹窗补齐 0.5× / 1.75×；设置页选倍速补落盘并在启动时按最近档位对齐播放器。
    // 213 / v-1.0.63.MIUI：搜索/取流五项优化——洛雪连续失败熔断冷却；原生五源失败后加 GD
    // JOOX/TIDAL 第二阶段兜底；搜索页记住上次在线来源 + 本地无结果一键搜在线 + GD 子源折叠二级筛选；
    // rank 对翻唱/伴奏/Live/营销前缀降权；searchAll 排除 GD 独立子源避免重复请求与 429。
    // 214 / v-1.0.64.MIUI：八项 P0 优化落地——在线预取窗口 30→8（前 4/后 8）；播放失败自动重解析
    // 直链→仍失败自动跳过（连续 3 首止损）；本地元数据回填负缓存 7 天/3 次 + 2 路并发限流；
    // 下载任务持久化 + 下载页拆「正在下载/已下载」；在线歌词跨源兜底 + 内存/磁盘 LRU；
    // 睡眠定时设置页/播放页统一为小时+分钟选择器并移入 PlaybackService 持久化；在线歌曲收藏快照
    // + 收藏页/曲库页本地/在线分类；QQ 收藏歌单主动同步开关（默认关闭）。
    // 215 / v-1.0.65.MIUI：O-09 跨源兜底改为取最先成功——同轮各源并行，谁先返回可播地址
    // 就立刻采用并取消其余任务，不再按源顺序等待被慢源拖住。
    // 216 / v-1.0.66.MIUI：底栏「文件夹」改为「我的」聚合页（文件夹 / 我的歌单 / 收藏）；
    // 收藏合并为单一入口，页内分「本地 / 网络」两页签；文件夹列表改为带返回顶栏的二级页；
    // 曲库首页发现区收拢，不再重复放本地收藏/在线收藏/我的歌单入口。
    // 217 / v-1.0.67.MIUI：信息架构与首页重构（参考 Melox）——底栏改为「曲库 / 发现 / 我的」；
    // 设置从「我的」右上角齿轮进入并放入关于，账号登录/下载迁入「我的」，下载目录支持 SAF 自选；
    // 收藏导出/导入 M3U8 移到收藏页右上角「更多」；曲库首页改为纯本地内容（最近在听/听得最多/
    // 听歌统计/最近添加）；「我的」新增全部音乐大卡与四宫格，全部音乐页新增页内搜索/排序/专辑筛选；
    // 新增本地听歌统计（PlaybackService 后台统计 + 曲库统计卡/统计页）；设置页移除倍速/睡眠定时等重复项。
    // 218 / v-1.0.68.MIUI：曲库首页新增「为你推荐」随机本地歌单板块（参考 Melox，支持换一批）；
    // 听歌统计二级页参考 Melox 重构（周/月/全部 + 周期翻页、按时长/次数切换、环比、日均线、可点按柱状图、
    // Top 歌曲/歌手/专辑）；「我的」账号卡片读取已登录 QQ 的 uin 头像（未登录保留默认图标）；
    // 「我的歌单」改为 QQ 音乐同款布局（自建/收藏歌单页签、方形封面+播放角标、曲目数/来源副标题），
    // QQ 收藏歌单同步开关收进右上角同步设置弹层。
    // 219 / v-1.0.69.MIUI：「我的」页直接平铺收藏（本地/网络页签，前 3 条）与歌单（自建/收藏页签，前 4 条）半展开预览，
    // 右上角箭头展开完整二级页；收藏分区位于歌单上方；「我的歌单」完整页改为单一 LazyColumn，修复固定页头遮挡内容，
    // 支持按页签直达；AppShell 提取在线收藏播放逻辑供收藏页与「我的」页共用。
    // 220 / v-1.0.70.MIUI：「我的」页将文件夹/下载两宫格上移到全部音乐大卡之前；关于页参考 Melox 重做：
    // 新增 AboutEffectBackground 鎏光动态背景（AGSL RuntimeShader，Android 13 以下退回主题底色，随滚动淡出），
    // 大头图/大标题/版本号随滚动按 版本→名字→图标 错峰缩小淡出，顶栏标题与羽化带渐显，卡片改半透明磨砂材质。
    // 221 / v-1.0.71.MIUI：全站页面顶栏移除大标题下方副标题小字（统一从 GlassTopBar/ImmersiveSubPage 删除）；
    // 根页切换手感对齐 Melox：新增 RootPagerState 自行驱动跨页弹簧（不再走 animateScrollToPage 预跳），
    // 点按即锁定目标选中态、动画中途不闪回中间页；弹簧参数同步 Melox 并在滑动途中不再重载歌单/统计。
    // 222 / v-1.0.72.MIUI：优化待办 O-10~O-23 全部落地——QQ 搜索超取+降级词、vkey 失败短路+票据自愈与
    // 账号页一键补票据、QqEkey 合并文件名+authst；内置网易云脚本 v2 迁移；插件市场同名覆盖、脚本源报错
    // 可见与测试按钮、脚本取消断连与缓存；洛雪运行时真实状态码/响应头/超时/URL/URLSearchParams/fetch/zlib 兼容，
    // LX 平台声明冷启动缓存，源中心多平台样曲探测；播放控制器重建恢复队列与在线曲目快照；搜索切源清旧结果
    // 并支持取消防旧覆盖；播放页预组合相邻页；RemoteArt 落盘增量裁剪。
    // 223 / v-1.0.73.MIUI：优化待办 O-24~O-26 收尾——最近在听升级为本地 id + 在线快照混合时间线
    // （SharedPreferences JSON 持久化，旧 recents 逗号串自动迁移；在线条目带来源平台标识，点击重新解析
    // 播放，本地曲库为空时也照常展示）；QQ 歌单超过 6 页/1200 首不再静默截断，页面展示明确提示；
    // 我的歌单条目副标题明确标注「自建 / 收藏 / 手动导入」；QqZzcSign 确认留作 Android 协议备用并标注。
    // 224 / v-1.0.74.MIUI：播放页按 Melox Portrait 重排——左上大标题+歌手/专辑、右上收藏，
    // 两页横滑（封面 | 歌词，去掉第三页歌曲信息与圆点）；封面暂停回缩/播放展开弹簧动画、换歌定向翻转、
    // 主播放键纯图标+弹性缩放；播放页不再有二级页，定时改睡眠定时抽屉、音效与倍速合并进「播放与音效」
    // 底部抽屉（内嵌音效广场正文），歌曲信息/操作仍在更多抽屉里；封面页上下滑改为下拉收起。
    // 225 / v-1.0.75.MIUI：修复 v1.0.74 播放页封面弹簧从 10dp 回 0dp 过冲成负 padding
    // 导致切页/切播放状态时 IllegalArgumentException: Padding must be non-negative 崩溃；
    // 封面回缩改走 graphicsLayer 缩放，并补封面→歌词横滑的轻微缩放淡入过渡。
    // 226 / v-1.0.76.MIUI：播放页封面→歌词切页按 Melox 手感重做——封面跟手缩小并向上移，
    // 封面页标题居中，滑向歌词时标题向右靠并与歌词页衔接。
    // 227 / v-1.0.77.MIUI：对照 Melox 最新源码修正封面→歌词动画——这不是淡出，而是共享封面
    // 从大封面缩小飞到歌词页顶栏最左侧 56dp 小方块（8dp 圆角、垂直居中）并常驻；标题本居中，
    // 随小封面让位给文字区腾出 56+12dp 宽度而自然右靠，仍保持居中排版。
    // 228 / v-1.0.78.MIUI：修正 v1.0.77 两个问题——① 共享封面不再垫 surface 底色，消除
    // 滑去歌词页再滑回来时图边抗锯齿漏出的白边；② 顶栏大标题与小字改回 Melox 真正实现：
    // 每行各自从整屏居中插值到贴小封面右侧（88dp 处）左对齐，大/小字最终同一条左边线起排，
    // 不再出现整块居中偏移或小字单独右对齐。
    // 229 / v-1.0.79.MIUI：歌词页顶栏小封面从 56dp/8dp 圆角缩为 48dp/10dp 圆角，
    // 文字让位左边界同步从 88dp 改为 80dp。
    // 230 / v-1.0.80.MIUI：播放页背景整体加 16dp 模糊、顶栏下缘加羽化渐变；
    // 更多抽屉新增「重新获取歌词 / 歌词换源（网易云/QQ/酷狗/酷我/咪咕）」「编辑歌曲信息」
    // （标题/歌手/专辑，按 id 持久化在 App 内，不改音频文件）；定时关闭滚轮改为自定义带阻尼版本，
    // 每滚一格触发轻震 + 系统按键轻音。
    // 231 / v-1.0.81.MIUI：关于页补充明确使用/参考的开源项目（Miuix、Media3、QuickJS、
    // 洛雪音乐、Kotlin、Compose Multiplatform、Melox），新增首字母圆徽章与分组分割线。
    // 232 / v-1.0.82.MIUI：修复 Melox 配色下 Miuix Switch 开关左右同色不可辨（恢复 secondary/onSecondary 中性色）；
    // 修复设置页/回传页漏挂 pageModifier 导致进入无转场，push 转场改 Miuix 500ms 曲线 + 旧页左移视差 + 新页 0.9 淡入。
    // 233 / v-1.0.83.MIUI：平板适配——内容列最大宽 720dp 居中（根页/二级页顶栏与迷你播放胶囊同步对齐，
    // 修复宽屏下 rail 起始内边距叠加）；设置页 ≥840dp 分组列表/详情双栏；播放页横屏 ≥840dp 封面/歌词左右分栏。
    // 234 / v-1.0.84.MIUI：修复平板顶栏模糊带被内容列宽度裁切、只糊中间一段的问题——玻璃带恢复铺满整条顶栏，
    // 仅把标题/返回键/操作对齐到居中内容列；同时修正根页顶栏多算了一次 rail 偏移导致的标题右移。
    // 239 / v-1.0.89.MIUI：其他项目借鉴 03——在线直链内存 TTL+LRU 缓存、跨调用并发单飞、
    // 解析失败分类（空/接口报错/超时）与接口报错单次重试；账号切换/强制重试/脚本源变更自动失效缓存。
    // 240 / v-1.0.90.MIUI：系统冷启动去掉图标；预测返回统一为底层固定 + 顶层圆角卡片，
    // 根标签页也接入预测返回跟手，补齐各二级页滑入圆角。
    // 241 / v-1.0.91.MIUI：其他项目借鉴 04——本地推荐升级为「遗忘收藏 + 近两周常听 + 探索」三桶混合，
    // 后台线程计算不阻塞首帧，无历史回落纯随机，「换一批」尽量避开上一批。
    // 243 / v-1.0.93.MIUI：借鉴 05 平板/横屏网格断点——平板判定与网格 2/4/4/6、列表 1/2/2/3 列；
    // 宽屏封面区由横滑切多列网格、收藏/歌单/歌单曲目列表切多列；平板页边距 64dp、手机横屏 16dp，手机竖屏原样不变。
    // 244 / v-1.0.94.MIUI：Halcyon/Megurine 第 3 口歌词格式解析扩展——单遍识别 LRC/ELRC/TTML/KRC/YRC/QRC/Lyricify，
    // HTML 解包与实体解码，修复 ELRC 词文本均分 bug；KRC XOR+zlib 本地解密；酷狗在线歌词优先 KRC 回退 LRC；
    // 本地旁挂支持 .krc/.qrc/.ttml。不改歌词页上色策略。
        // 245 / v-1.0.95.MIUI：歌词浏览体验修复——灰底阴影块、左侧竖条、主色字只锁正在演唱行，
        // 手动上下翻看时不再跟视口中线跑；点击某行 seek 同步重置帧时钟锚点与 smoothPosition。
        // 246 / v-1.0.96.MIUI：歌词手动浏览新增 5 秒无滑动自动回正——浏览期间连续 5s 未改变滚动位置
        // 且手指松开、惯性滚动停下后自动退出浏览并平滑回到正在播放行；滑动/按住/惯性中持续重置计时。
        // 247 / v-1.0.97.MIUI：借鉴第 1 口播放器共享封面 Morph——新增 PlayerCoverMorph.kt，
        // mini 圆封面与大封面槽位按 sheet 进度做横纵分离液态插值，途中覆盖层独立画同一封面位图。
        // 248 / v-1.0.98.MIUI：借鉴第 4 口在线智能换源——源优先级与单曲偏好持久化、歌名/歌手/时长打分、
        // 正缓存 TTL 20 分钟、源级 5 分钟与整曲 EMPTY 90 秒负缓存、宽限收割替代纯竞速、失败轮换下一源并显示真实来源。
        // 249 / v-1.0.99.MIUI：借鉴第 5 口小步 1——纯 Compose 播放头/已播段辉光进度条（draw 阶段零重组）+
        // 播放栏副标题单行原文歌词（预取缓存复用、350ms 采样仅句变重组、前奏与无词回落歌手、个性化原生开关）。
        // 257 / v-1.0.107.MIUI：第 7.1 口参数均衡器（Peak/Low Shelf/High Shelf + 前级 + JSON 导入导出）+
        // 6.1–6.4 操作逻辑与软件适配核查修复（API 29 删除、已匹配本地歌去重/删除、批次富化刷新等）。
        // 287 / v-1.0.137.MIUI：关于页分组重排——开发者→开源项目（补项目主页）、开源项目→致谢、
        // 去掉界面参考并合并开发框架为技术线（补 ZXing）。
        // 289 / v-1.0.139.MIUI：Miuix 五件套 0.9.5-rc06→0.9.5-rc07（平滑圆角/边缘光统一、模糊接缝修复、
        // NumberPicker/Slider 细节、GlassActionBar 等新 API 上游合入；breaking change 均不涉及本项目）。
        // 290 / v-1.0.140.MIUI：均衡器 dB 输入、音调精确输入、EKey 输入三个弹窗换成 miuix 官方
        // OverlayDialog + TextField + TextButton；设置页开关行接入 miuix-preference 的 SwitchPreference。
        // 294 / v-1.0.144.MIUI：个性化页 HEX 输入迁官方 TextField、扫描规则页勾选迁官方 Checkbox，
        // 顺手清理统一 Miuix 后已过期的注释。
        // 298 / v-1.0.148.MIUI：新增一键恢复默认主题（亮色白底+澎湃蓝+0% 染色）、补上缺失的固定色板
        // 入口与色板选择网格；修整扩展能力/脚本插件/关于等二级页顶栏、单列表滚动与主线程网络问题。
        // 299 / v-1.0.149.MIUI：对标 Megurine/Melox 重做个性化页（明暗双预览卡、主题色 GlassTransformPopup
        // 气泡色板与 HSV 调色、28dp 彩色徽标、官方 SliderPreference、去解释小字），主卡片统一 20dp 大圆角
        // 与 12dp 间距，曲库与文件夹曲目页新增右上角 GlassIconDropdownMenu 排序气泡（字段 + 倒序）。
        // 300 / v-1.0.150.MIUI：关于页恢复 v1.0.147 原版鎏光与滚动交互（撤回 v1.0.148 改版）；开关子项改为
        // 开启后才平滑展开、关闭连同分割线收回（开屏海报、壁纸、阴影、底栏参数、歌词页各开关组等）；
        // 修复播放页→音效抽屉→均衡器详情返回乱序（抽屉原位常驻、底层播放页不缩回胶囊、详情页单段推走直达）。
        // 301 / v-1.0.151.MIUI：按 MIUI X 原生风格重设计「我的」主页（官方 Card/TabRowWithContour/Button/BasicComponent
        // 统一 20dp 卡面与对齐体系，本地离线歌单独立为卡底 ArrowPreference，导入歌单直达输入卡）；
        // 全部音乐/文件夹曲目排序切换与收藏增删接入官方 animateItem 平滑换位与收拢动画。
        // 302 / v-1.0.152.MIUI：重设计「发现」主页为 MIUI X 原生大卡与沉浸封面语言（官方 PullToRefresh 下拉刷新、
        // TabRowWithContour 平台分段、正方形沉浸歌单网格、排行榜大卡速览、日推纵向曲目预览与原位展开）；
        // 快捷入口修正「网络歌单」误导命名为「云端歌单」，推荐歌单三平台并发按源即时上屏并支持「换一批」分页。
        // 303 / v-1.0.153.MIUI：发现页按反馈整体移除快捷入口四宫格单卡，并修复日推酷狗/QQ 曲目列表因 animateContentSize
        // 读取 Lookahead 旧高度导致底部「播放全部/全部 N 首」按钮压盖曲目行的问题（改 AnimatedVisibility 展开裁剪动画）。
        // 304 / v-1.0.154.MIUI：根治日推底部按钮压盖曲目行——真根因是 Crossfade 内容块内并列放了「曲目 Column」与「按钮 Row」
        // 两个根子项被按 Box 叠放在同一位置（按钮压在第 1 首上且不占高度），包进唯一外层 Column 纵向排列彻底修复。
        // 305 / v-1.0.155.MIUI：应用图标改为银白金属圆环 + 松石青音符，补上冰雾蓝底 Android 自适应图标与 5 档旧版兼容图标。
        // 306 / v-1.0.156.MIUI：按桌面观感收紧应用图标主体占比（前景高度 64dp → 58dp），并同步缩小 5 档旧版兼容图标主体，四周留白更均衡。
        // 307 / v-1.0.157.MIUI：依赖升级——Miuix 六件套 0.9.5-rc07→0.9.5-rc08（Adreno 8 系玻璃着色器 VK_ERROR_DEVICE_LOST 修复、玻璃下拉防连点卡死
        // 与浮层首帧刷新修复、Squircle 轮廓缓存、Symbol 名归一同步迁移，顺手修正队列移除误用的导出图标为 RemoveCircle）；
        // Media3 1.7.1→1.11.2（迁移 AudioSinkConfig.configure、补 getNotificationChannelInfo 委托、active player 引用绕开 Session 跨线程限制、
        // 关闭 1.9+ 默认 10s 播放卡死误跳歌检测）；AGP 9.4.1→9.5.3、activity-compose 1.13.1、documentfile 1.1.0、zxing 3.6.0、测试 org.json 20261213。
        // 308 / v-1.0.158.MIUI：修复关于页 painterResource 加载自适应图标（AdaptiveIconDrawable）崩溃
        // （Only VectorDrawables and rasterized asset types are supported），关于页改用独立位图 R.drawable.ic_about_logo。
        // 309 / v-1.0.159.MIUI：图标最终分层定稿——常态午夜蓝银 G+青色玻璃音符，春节红金鞭炮版
        // 仅在除夕至正月十五自动切换（activity-alias 开关入口，MainActivity 本体保持可用保证通知/快捷方式跳转），
        // 背景层纯背景板、前景层 G+音符（春节连同鞭炮），个性化设置新增春节限定图标开关；
                // 关于页改为无底色透明 G+音符位图并去掉圆角裁剪。
        // 310 / v-1.0.160.MIUI：常态桌面图标去黑底改 A1 极光浅彩底（前景银灰 G+青音符 58dp 居中），春节图标改为 S1
        // （背景层红金渐变 + 右侧单挂点燃炸飞鞭炮与火星 + 左上灯笼烟花，前景仅香槟金 G+青玉音符 52dp 居中），
        // 仍仅除夕至正月十五自动切换；关于页无底色图标换为琉璃透石分层折中透明度（G 55 / 音符 66，轮廓外零像素）；
        // 通知栏与灵动岛小图标 ic_stat_music 替换旧黄 G 蓝音符为新 G+音符透明剪影。
        // 311 / v-1.0.161.MIUI：常态桌面图标改为与关于页一致的琉璃透石 G+音符（无底色透明背景层、直接透壁纸），
        // 春节 S1 与通知小图标保持 v1.0.160 不变。
        // 312 / v-1.0.162.MIUI：常态桌面图标前景保持琉璃透石 G+音符 58dp，背景层加 C 青提海盐
        // （薄荷青+湖水蓝+嫩芽绿+鹅黄）水彩晕染底板，旧版整图同步带晕染底圆角块；
        // 春节 S1、关于页折中 2、通知小图标与自动切换逻辑均不变。
        // 313 / v-1.0.163.MIUI：接入 SuperLyricApi 原生歌词推送（默认关闭），把 REmusic 精确逐字/翻译歌词推给
        // SuperLyricX / 旧版 SuperLyric 歌词中枢，供外部底栏/超级岛等接收端按原生词源显示。
        // 314 / v-1.0.164.MIUI：歌词设置 4 处盲切枚举项改为官方 WindowDropdownPreference 气泡下拉；
        // 修复编辑歌曲信息输入框无标题与底色融底问题并改紧凑横排封面卡。
        // 315 / v-1.0.165.MIUI：按官方 miuix-skills 规范重构扩展能力页为总览目录 + 页内 5 个独立子面板，
        // 全面对齐 Megurine 徽标卡与官方 Preference 组件；密钥、URL 输入收进确认弹窗表单并修正在 IO 线程弹 Toast。
        // 316 / v-1.0.166.MIUI：扩展能力页行首 30 处彩色底块徽标换成 22dp 单色线稿 Symbol 图标，
        // 行内分隔线起点收至 46dp 与文字对齐；附全项目 miuix-skills UI 审查改动项报告。
        versionCode = 324
        versionName = "2.0.0" 
    }

    lint {
        // 存量 67 条 Error 全部记在基线里，只拦之后新引入的问题。
        baseline = file("lint-baseline.xml")
        abortOnError = true
        // 警告不拦构建，但每次都出报告方便回看。
        warningsAsErrors = false
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildTypes {
        release {
            // 正式版继续沿用 debug 签名：本机一路装的都是 debug 包，换一把新 keystore 会签名冲突，
            // 必须先卸载才能装（本地播放器的歌单 / 收藏 / 设置都在应用数据里，卸载等于丢档）。
            // 用同一把 key 签，release 包能直接覆盖升级。正式对外分发时再换成独立 keystore。
            signingConfig = signingConfigs.getByName("debug")
            // R8 压缩 + 资源裁剪：之前是 `isMinifyEnabled = false`，发布包和 debug 一样大
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // 真机只有 arm；x86/x86_64 的 libquickjs.so 是给模拟器用的，不进发布包
            ndk {
                abiFilters += listOf("arm64-v8a", "armeabi-v7a")
            }
        }
    }
}

dependencies {
    // 仅编译期签名引用：运行时直接使用系统 bootclasspath 中的真实隐藏接口类，避免 Android 16/17 反射抹除方法
    compileOnly(project(":hidden-api"))
    implementation("androidx.activity:activity-compose:1.13.1")

    // SAF 目录遍历（解锁页选文件夹后要递归列出里面的加密文件）
    implementation("androidx.documentfile:documentfile:1.1.0")

    // 播放内核：media3 ExoPlayer + MediaSession（后台播放 / 通知栏 / 锁屏 / 耳机键）
    implementation("androidx.media3:media3-exoplayer:1.11.2")
    implementation("androidx.media3:media3-session:1.11.2")

    // Compose Multiplatform（Android 目标）
    // 1.13.0 正式版：Miuix 0.9.5-rc08 的 pom 仍要求 foundation 1.13.0 + kotlin-stdlib 2.5.0（1.14 仍为 alpha，不升）
    implementation("org.jetbrains.compose.foundation:foundation:1.13.0")
    implementation("org.jetbrains.compose.ui:ui:1.13.0")
    implementation("org.jetbrains.compose.animation:animation:1.13.0")

    // Miuix 0.9.5-rc08（Maven Central 最新，2026-12-30 发布）：六件套统一版本，不再需要本地修补 AAR。
    // rc08 要点：Adreno 8 系（骁龙 8E 系）玻璃着色器 VK_ERROR_DEVICE_LOST 修复；GlassDropdown/GlassIconDropdownMenu
    // 连点卡打开态修复；浮层打开首帧内容刷新修复；Squircle 轮廓预计算缓存；miuix-preference 新增 TextFieldPreference。
    // rc08 破坏性变更：199 个 Symbol 名归一与去重——本工程已核对 encodedData 完成纯改名迁移，并把误用 Remove1（实为导出图）
    // 的队列移除按钮改为 RemoveCircle 减号圆圈。
    // 注意 miuix-icons（非 symbol 版）上游停在 0.9.5-rc02：内置图标已由 miuix-icons-symbol 承担，
    // 代码统一走 MiuixIcons.Symbol.X + rememberSymbolPainter。
    implementation("top.yukonga.miuix.kmp:miuix-ui:0.9.5-rc08")
    implementation("top.yukonga.miuix.kmp:miuix-blur:0.9.5-rc08")
    implementation("top.yukonga.miuix.kmp:miuix-squircle:0.9.5-rc08")
    implementation("top.yukonga.miuix.kmp:miuix-glass:0.9.5-rc08")
    // icons-symbol：内置图标与 rememberSymbolPainter 的宿主模块，必须显式依赖
    implementation("top.yukonga.miuix.kmp:miuix-icons-symbol:0.9.5-rc08")
    // v1.0.140：设置页接入官方 Preference 组件（SwitchPreference 等），与 ui 同版本
    implementation("top.yukonga.miuix.kmp:miuix-preference:0.9.5-rc08")

    // 随机 / 循环 / 上下一首：Miuix extended 图标集（0.9.4、0.9.5-beta01 都核过，共 156 枚，
    // 没有 Shuffle/Repeat/Skip 这一类），改用 Google Material Rounded 图标的原始路径数据，
    // 内联在 ui/design/MaterialGlyphs.kt（Apache-2.0，非手绘），不引入整个图标库以免包体涨 7MB。

    // LX 脚本沙箱（D2/D3）：QuickJS 提供隔离的 JS 运行时，脚本只能通过注入的 http 桥上网
    implementation("app.cash.quickjs:quickjs-android:0.9.2")

    // 扫码登录：网易云只给 unikey、不给二维码图，需要本地把登录 URL 编成二维码
    // （ZXing core 只有 Java 部分，R8 之后约 300KB，不引 Android 端）
    implementation("com.google.zxing:core:3.6.0")

    // SuperLyric / SuperLyricX 原生歌词发布端 SDK（LGPL-2.1；JitPack 子模块坐标，自带运行时兼容层与授权 meta-data）
    implementation("com.github.HChenX.SuperLyricApi:SuperLyricApi:5.0")

    // Shizuku 客户端与隐藏 API 豁免（v1.0.173）：超级岛歌词 Shizuku 授权门禁 + 临时阻断 XMSF 网络绕过白名单
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
    implementation("org.lsposed.hiddenapibypass:hiddenapibypass:6.2")

    // 解密核心的单元测试（纯 JVM，不需要真机/模拟器）
    testImplementation("junit:junit:4.13.2")

    // 真实 org.json：android.jar 里的那套是 stub，单元测试里一调用就抛 "not mocked"，
    // 缓存映射这类要构造 JSONObject 的测试全跑不起来。
    testImplementation("org.json:json:20261213")
}



