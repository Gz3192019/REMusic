package com.re.music.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkRequest
import android.os.Build
import androidx.activity.BackEventCompat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import com.re.music.PlayerOpenRequest
import com.re.music.ShortcutActionModel
import com.re.music.ShortcutLaunchRequest
import com.re.music.clearCrashLog
import com.re.music.data.MusicFolder
import com.re.music.data.SampleLibrary
import com.re.music.data.SettingsStore
import com.re.music.data.Track
import com.re.music.data.download.DownloadManager
import com.re.music.data.library.MediaStoreScanner
import com.re.music.data.library.RecentEntry
import com.re.music.data.library.albumGroupKeyOf
import com.re.music.data.library.isLocalTaxonomyTrack
import com.re.music.data.library.matchesArtist
import com.re.music.data.library.mergeTrackBatch
import com.re.music.data.library.parseProtectedArtistNames
import com.re.music.data.library.shouldRunMetaMatchAfterScan
import com.re.music.data.lyrics.LyricLine
import com.re.music.data.lyrics.LyricsLoader
import com.re.music.data.lyrics.LyricsPreloadManager
import com.re.music.data.lyrics.WordLyricMatchModel
import com.re.music.data.online.AccountStore
import com.re.music.data.online.LocalMatcher
import com.re.music.data.online.MyPlaylistStore
import com.re.music.data.online.OnlineFavorite
import com.re.music.data.online.OnlineSearch
import com.re.music.data.online.OnlineSong
import com.re.music.data.online.OnlineTracks
import com.re.music.data.online.Resolve
import com.re.music.data.online.Source
import com.re.music.data.online.SourceHealth
import com.re.music.data.online.StreamSourcePreferences
import com.re.music.data.plugin.LxSourceStore
import com.re.music.data.plugin.ScriptStore
import com.re.music.data.report.ScrobbleReporter
import com.re.music.data.track.MediaTrackDeleter
import com.re.music.data.track.TrackActionModel
import com.re.music.data.track.TrackMetaModel
import com.re.music.data.track.TrackOverrideStore
import com.re.music.data.track.TrackShareLauncher
import com.re.music.data.unlock.AllFilesAccess
import com.re.music.data.unlock.UnlockRepository
import com.re.music.data.util.DiagLog
import com.re.music.data.util.M3u8Codec
import com.re.music.feature.account.AccountsPage
import com.re.music.feature.download.DownloadsPage
import com.re.music.feature.folders.FoldersListPage
import com.re.music.feature.library.AllSongsPage
import com.re.music.feature.library.FavoritesPage
import com.re.music.feature.library.FolderTracksPage
import com.re.music.feature.library.LibraryPage
import com.re.music.feature.library.ListeningStatsPage
import com.re.music.feature.library.MyPage
import com.re.music.feature.library.MyPageCallbacks
import com.re.music.feature.library.TrackActionSheet
import com.re.music.feature.online.ChartsPage
import com.re.music.feature.online.DiscoverPage
import com.re.music.feature.online.DiscoverTab
import com.re.music.feature.online.MyPlaylistsPage
import com.re.music.feature.online.OnlinePlaylistPage
import com.re.music.feature.online.PlaylistsPage
import com.re.music.feature.player.QueuePage
import com.re.music.feature.player.TrackAudioSheet
import com.re.music.feature.plugin.PluginsPage
import com.re.music.feature.plugin.SourcesPage
import com.re.music.feature.search.SearchPage as SearchScreen
import com.re.music.feature.search.SearchSession
import com.re.music.feature.settings.AboutPage
import com.re.music.feature.settings.DownloadBackupPage
import com.re.music.feature.settings.LyricsSettingsPage
import com.re.music.feature.settings.PersonalizePage
import com.re.music.feature.settings.ReportPage
import com.re.music.feature.settings.ScanRulesPage
import com.re.music.feature.settings.SettingsCallbacks
import com.re.music.feature.settings.SettingsPage
import com.re.music.feature.settings.SoundEffectsHubPage
import com.re.music.feature.settings.SoundEffectsPage
import com.re.music.feature.settings.SoundSections
import com.re.music.feature.unlock.UnlockPage as UnlockScreen
import com.re.music.play.PlaybackController
import com.re.music.play.PresetEq
import com.re.music.play.dsp.ParametricEqJson
import com.re.music.play.dsp.SoundProfile
import com.re.music.play.dsp.SoundStyles
import com.re.music.play.prependAll
import com.re.music.quietly
import com.re.music.readCrashLog
import com.re.music.ui.design.AdaptiveLayout
import com.re.music.ui.design.GlassBarMetrics
import com.re.music.ui.design.LocalPushLayerActive
import com.re.music.ui.design.TopBarMetrics
import com.re.music.ui.shell.AlbumArtCache
import com.re.music.ui.shell.BottomCapsuleBox
import com.re.music.ui.shell.CapsuleRevealPage
import com.re.music.ui.shell.CircularRevealPage
import com.re.music.ui.shell.CrashDialog
import com.re.music.ui.shell.GlassNavBar
import com.re.music.ui.shell.GlassTopBar
import com.re.music.ui.shell.HomeWallpaper
import com.re.music.ui.shell.LocalPlayerCoverMorph
import com.re.music.ui.shell.MiniPlayerHeight
import com.re.music.ui.shell.NavItem
import com.re.music.ui.shell.PlaybackCapsule
import com.re.music.ui.shell.PlayerCoverMorphOverlay
import com.re.music.ui.shell.PlayerCoverMorphState
import com.re.music.ui.shell.RemoteArtCache
import com.re.music.ui.shell.SpeedLevels
import com.re.music.ui.shell.SplashPosterHost
import com.re.music.ui.shell.WallpaperCropOverlay
import com.re.music.ui.shell.formatSpeedLabel
import com.re.music.ui.shell.rememberGlassBackdrop
import com.re.music.ui.shell.rememberHomeWallpaperPicker
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.NavigationRail
import top.yukonga.miuix.kmp.basic.NavigationRailItem
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Favorites
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.icon.symbol.Music
import top.yukonga.miuix.kmp.icon.symbol.Profile
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 后台元数据匹配攒够多少首提交一次。
 *
 * 每次提交都要 `tracks.map{}` 重建整张列表 + 触发三个派生列表重算。
 * 8 首一批：5000 首的库把 40 次全表拷贝降到 5 次，而两次匹配之间本来就隔 150ms，
 * 用户看不出「一次出 1 张」和「一次出 8 张」的区别。
 */
private const val META_COMMIT_BATCH = 8

@Composable
fun RemusicApp(coldStart: Boolean = true, skipPoster: Boolean = false) {
    // 载入持久化的主题偏好（明暗 + 强调色）；改偏好走 ThemePrefs 的 Compose State，自动重组。
    ThemePrefs.load(LocalContext.current)
    // 全局玻璃偏好（开关 / 模糊度 / 透明度 / 底栏预设）与主题偏好同一次启动载入；
    // 旧的 Melox 双风格偏好也在这里一起迁移成统一的 Miuix + 可选玻璃参数。
    com.re.music.ui.design.GlassPrefs.load(LocalContext.current)
    // 启动稳定标记：能撑到这一帧之后就算这次起完整了，下次启动不再清壁纸
    val bootContext = LocalContext.current
    LaunchedEffect(Unit) {
        delay(2500)
        // 启动存活标记的磁盘读写放 IO：只是两个小文件，没必要占主线程。
        withContext(Dispatchers.IO) {
            quietly {
                java.io.File(bootContext.filesDir, com.re.music.MainActivity.BOOT_OK_FILE).createNewFile()
                // 归零「连续没起完整」的计数，否则几次正常的快进快出会攒到阈值，把壁纸误删
                java.io.File(bootContext.filesDir, com.re.music.MainActivity.BOOT_ATTEMPT_FILE)
                    .takeIf { it.exists() }?.writeText("0")
            }
        }
    }
    RemusicTheme {
        Box(Modifier.fillMaxSize()) {
            AppShell()
            // 开屏海报 + 首次免责声明：盖在整壳最上层，确认或倒计时结束后淡出
            SplashPosterHost(coldStart = coldStart, skipPoster = skipPoster)
        }
    }
}

/**
 * 外壳：一个 pager + 一层玻璃顶栏 + 一层玻璃底栏。
 *
 * 三层叠在同一个 Box 上，页面内容自己按 [PaddingValues] 留白，
 * 而不是让顶/底栏去挤压内容区 —— 这样顶栏的羽化带才能真的盖在列表上。
 *
 * 外层必须包 Scaffold：Miuix 的 Overlay* 组件靠它提供的弹层容器工作，
 * 不包的话 OverlayBottomSheet 根本弹不出来。
 */
@Composable
/**
 * 应用主外壳：持有跨二级页共享的会话状态、播放与曲库监听、路由栈与全局弹层。
 *
 * 函数内代码分区索引（顶部至底部固定顺序，搜索「①」～「⑧」可快速跳转）：
 * - ① 导航栈与返回手势：pushStack / openPush / closePush / 预返回进度
 * - ② 音效详情页内容构造：soundDetailContent（按模块 section 渲染）
 * - ③ 睡眠定时与外部请求监听：定时停止、桌面快捷方式、外部唤起播放页
 * - ④ 曲库扫描与删除确认：扫描调度、系统删除授权
 * - ⑤ 元数据覆盖与封面匹配：TrackOverrideStore 应用、本地封面回填、下载刷新
 * - ⑥ 歌词获取与同步：歌词加载、换源、队列切换歌词
 * - ⑦ 页面主体 Scaffold 与二级页 when：路由分支顺序与 PushRoute.kt 一致
 * - ⑧ 全局底部弹层：曲目操作表 TrackActionSheet 等
 *
 * 注意：内部局部 val / 局部 fun 存在声明顺序依赖（Kotlin 局部变量必须先声明后使用），
 * 调整段落位置时必须保持被引用项在引用点之前。
 */
private fun AppShell() {
    val colors = MiuixTheme.colorScheme

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    // NavItem 存 symbol（非 composable），Painter / ImageVector 在渲染处按需转换。
    val items = listOf(
        NavItem("曲库", MiuixIcons.Symbol.Music),
        NavItem("发现", MiuixIcons.Symbol.Search),
        NavItem("我的", MiuixIcons.Symbol.Profile),
    )
    val pagerState = rememberPagerState(pageCount = { items.size })
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val pagerNav = remember(pagerState, scope) { RootPagerState(pagerState, scope) }
    val selected = pagerNav.selectedPage
    val goToTab: (Int) -> Unit = { index -> pagerNav.animateToPage(index) }

    // 长按曲目弹出的操作表：visible 控制显隐，cachedTrack 保留内容供退场动画用
    var sheetVisible by remember { mutableStateOf(false) }
    var sheetTrack by remember { mutableStateOf<Track?>(null) }
    val sessionMetaOriginals = remember { HashMap<Long, TrackMetaModel.Fields>() }

    // 播放队列弹层（lab42）：和 Melox 一样是挂在 Scaffold 上的贴底抽屉，不是二级页
    var queueOpen by remember { mutableStateOf(false) }
    // 播放页「播放与音效」抽屉（v1.0.74）：倍速 + 音效广场内嵌，不再跳二级页
    var audioSheetOpen by remember { mutableStateOf(false) }
    var soundDetailFromDrawer by remember { mutableStateOf(false) }

    // A7 push 页：进入时下层缩放变暗、上层从右侧滑入并带圆角裁切
    var pushRoute by remember { mutableStateOf<PushRoute?>(null) }
    // 搜索页的关键词与结果：必须挂在这么高的层上。搜索页进播放页时会整页退出组合，
    // 页面内的 remember 会被销毁，返回就只能重搜（这是之前「点完歌回去搜索结果没了」的原因）。
    // 搜索页会话在下方 settings 初始化之后创建（需要读取上次在线来源）。
    // ════════════════════════════════════════════════════════════════
    // ① 导航栈与返回手势（pushStack / openPush / closePush / 预测性返回进度）
    // ════════════════════════════════════════════════════════════════
    var searchAnchor by remember { mutableStateOf<Rect?>(null) }
    var searchFocusOnOpen by remember { mutableStateOf(false) }
    var topSearchRect by remember { mutableStateOf(Rect.Zero) }
    // 设置页也走入口图标圆形铺开/缩回：记录设置图标在 root 中的外框作展开圆心
    var settingsAnchor by remember { mutableStateOf<Rect?>(null) }
    var topSettingsRect by remember { mutableStateOf(Rect.Zero) }
    var pushVisible by remember { mutableStateOf(false) }
    // 上一级 push 页，返回时逐层回退（播放页 → 音效 → 返回仍在播放页）
    val pushStack = remember { mutableStateListOf<PushRoute>() }
    // 退场时留在底层的「返回目标页」：让音效页滑出时直接露出播放页，而不是中途闪一下曲库
    var underRoute by remember { mutableStateOf<PushRoute?>(null) }
    // 目标页从底层提升为顶层时进度直接归位，避免再滑入一次
    var snapToTop by remember { mutableStateOf(false) }
    // 二级页之上再进一层时的独立进场进度（初值 1 = 已落位）。和 pushProgress 相乘使用：
    // 从外壳进时 pushProgress 0→1、这里恒为 1；栈式进时 pushProgress 恒为 1、这里 0→1。
    val entryProgress = remember { Animatable(1f) }
    // 跟踪栈式进场与播放页下滑退场协程：打断（重开 / 返回 / 预返回手势开始）时先取消旧动画并归位进度，
    // 避免旧协程继续改 entryProgress/sheetProgress 或事后清掉手势正在用的 underRoute。
    var entryAnimJob by remember { mutableStateOf<Job?>(null) }
    var sheetCloseJob by remember { mutableStateOf<Job?>(null) }
    // 播放页 sheet 的独立进度（lab19）：0 = 停在底部（等同迷你播放器位置），1 = 全屏。
    // 跟手时拖多少就多少，松手再由 sheetSpring 收口；其它 push 页完全不看这个值。
    val sheetProgress = remember { Animatable(1f) }
    // 进新页：把当前页压栈，返回时按栈回退
    // 分两种情况：
    // 1) 从外壳（首页/设置）进：pushVisible 由 false 变 true，靠下面的弹簧驱动整段进场。
    // 2) 已经在二级页上再进一层（播放页 → 音效广场）：pushVisible 一直是 true，
    //    光换 route 会让新页原地「闪现」、旧页同时消失。这时把旧页留作底层，
    //    用 entryProgress 单独驱动一次 0→1 的滑入。
    val openPush: (PushRoute) -> Unit = { route ->
        val prev = pushRoute
        soundDetailFromDrawer = false
        if (prev is PushRoute.TrackPage && route !is PushRoute.SoundDetail) {
            audioSheetOpen = false
        }
        if (!pushVisible && prev != null) {
            // 退场动画进行中重开：取消下滑/进场协程，按 PushStackMath 恢复正确返回栈，不重复压旧页
            sheetCloseJob?.cancel()
            sheetCloseJob = null
            entryAnimJob?.cancel()
            entryAnimJob = null
            val next = PushStackMath.resolveOpenDuringClose(
                route = route,
                current = prev,
                backStack = pushStack.toList(),
                under = underRoute,
            )
            pushRoute = next.current
            if (pushStack.toList() != next.backStack) {
                pushStack.clear()
                pushStack.addAll(next.backStack)
            }
            underRoute = next.under
            snapToTop = next.snapToTop
            pushVisible = next.visible
            scope.launch { sheetProgress.snapTo(1f) }
        } else if (prev == null) {
            pushRoute = route
            pushVisible = true
        } else {
            entryAnimJob?.cancel()
            pushStack.add(prev)
            underRoute = prev
            pushRoute = route
            entryAnimJob = scope.launch {
                entryProgress.snapTo(0f)
                entryProgress.animateTo(1f, pushTween)
                // 进场落位后撤掉底板：少一层页面持续重组，预返回仍从 pushStack 取目标页
                if (pushRoute == route && underRoute == prev) underRoute = null
            }
        }
    }
    // 退一层：有上一级就把它放到底层，当前页滑出的同时它就露出来，一次滑到位
    var sheetDragging by remember { mutableStateOf(false) }
    // 跟手期间的实时进度：直接写状态，不走 Animatable（每帧一次 snapTo 会排队、拖起来黏手）
    var sheetFollow by remember { mutableFloatStateOf(0f) }
    // 迷你封面 ↔ 播放页大封面共享 Morph 状态（第 1 口借鉴）：只在 sheet 0<进度<1 中段接管封面绘制
    val coverMorphState = remember { PlayerCoverMorphState() }
    // v1.0.150：从播放页音效抽屉进入三级详情时抽屉不再收起，而是在底层播放页原位保持开启；
    // 返回时直接把详情页推走露出抽屉，不再重开抽屉（旧的 restoreSoundDetailDrawer 延迟重开已移除）。

    // 搜索入口：把点击搜索框的锚点矩形交给 Search 路由做「从搜索框长出来 / 收回」的共享容器动画。
    val openSearch: (Rect?) -> Unit = { anchor ->
        searchAnchor = anchor
        searchFocusOnOpen = true
        openPush(PushRoute.Search)
    }
    val closePush: () -> Unit = {
        soundDetailFromDrawer = false
        if (pushRoute is PushRoute.TrackPage) {
            audioSheetOpen = false
        }
        entryAnimJob?.cancel()
        entryAnimJob = null
        scope.launch { entryProgress.snapTo(1f) }
        // 搜索页收起时先把键盘和焦点收掉：否则键盘要等路由销毁后才缩回去，
        // 中间会出现一次窗口重排的闪动。
        if (pushRoute is PushRoute.Search) {
            keyboardController?.hide()
            focusManager.clearFocus(force = true)
        }
        if (pushStack.isNotEmpty()) {
            underRoute = pushStack.removeAt(pushStack.lastIndex)
        }
        // 播放页退出：壳子缩回胶囊。用单调缓出而不是弹簧，避免收尾回弹闪一下；
        // 从页内下拉跟手交接时，先把当前跟手进度交给 sheetProgress 再撤掉 dragging，接续处不跳。
        if (pushRoute is PushRoute.TrackPage) {
            val startP = (if (sheetDragging) sheetFollow else sheetProgress.value).coerceIn(0f, 1f)
            sheetCloseJob?.cancel()
            sheetCloseJob = scope.launch {
                sheetProgress.snapTo(startP)
                sheetDragging = false
                sheetFollow = 0f
                sheetProgress.animateTo(0f, playerSheetCloseTween)
            }
        }
        pushVisible = false
    }
    val pushProgress = remember { Animatable(0f) }
    // 预返回跟手（Android 14+）：gestureProgress>=0 表示正在跟手（0..1 为系统给的手势进度），
    // -1 表示当前没有手势。几何完全由进度驱动，缩放与推开量同源 —— 上一版把手指绝对位移
    // 直接当 translationX，缩放同时在变，卡片看起来和手指“分离”，这次照 SetGo 的算法换掉。
    // 注意：这些必须包在 remember 里。直接写 `by mutableStateOf(...)` 每次重组都会新建
    // state 对象、值退回初值 —— 手势途中有任何重组（播放进度每秒都在更新）就会把进度冲掉，
    // 表现是卡片「卡在半空不动」或「突然弹回原位」。
    var gestureProgress by remember { mutableFloatStateOf(-1f) }
    var gestureStartY by remember { mutableFloatStateOf(0f) }
    var gestureTouchY by remember { mutableFloatStateOf(0f) }
    var gestureEdge by remember { mutableStateOf(BackEventCompat.EDGE_LEFT) }
    // 松手提交阶段：committing=true 时几何走“滑行到站”分支，commit 是线性时间比 0..1，
    // commitStartRemain 记住松手瞬间的「页面剩余度」，保证接续处不跳。
    var gestureCommitting by remember { mutableStateOf(false) }
    var commitStartRemain by remember { mutableFloatStateOf(1f) }
    var gestureCommit by remember { mutableFloatStateOf(0f) }

    fun resetGesture() {
        gestureProgress = -1f
        gestureCommitting = false
        commitStartRemain = 1f
        gestureCommit = 0f
        gestureStartY = 0f
        gestureTouchY = 0f
    }

    // 从播放页音效抽屉打开三级详情（如均衡器）时：抽屉在底层 TrackPage 原位开着，soundDetailFromDrawer 全程保持 true 直到落位，
    // 避免退场途中本分支条件翻转导致 PredictiveBackHandler 被销毁。audioSheetOpen 同样全程保持 true，不触发展开/收起动画。
    val drawerDetailActive = PushStackMath.isDrawerDetailActive(soundDetailFromDrawer, pushRoute, audioSheetOpen)
    val closeDrawerDetail: () -> Unit = {
        val plan = PushStackMath.resolveDrawerDetailReturn(pushRoute, pushStack.toList())
        if (plan == null) {
            closePush()
        } else {
            entryAnimJob?.cancel()
            entryAnimJob = null
            sheetCloseJob?.cancel()
            sheetCloseJob = null
            entryAnimJob = scope.launch {
                // 1) 让来源播放页（连同原位开着的音效抽屉）立刻铺在详情页下方
                pushStack.clear()
                pushStack.addAll(plan.remainingBackStack)
                underRoute = plan.under
                sheetProgress.snapTo(1f)
                pushProgress.snapTo(1f)
                entryProgress.snapTo(1f)
                // 2) 详情页按普通二级页语言缩小 + 右滑 + 尾段淡出；播放页与抽屉始终不动
                gestureTouchY = gestureStartY
                commitStartRemain = 1f
                gestureCommit = 0f
                gestureCommitting = true
                Animatable(0f).animateTo(1f, tween(300, easing = LinearEasing)) { gestureCommit = value }
                // 3) 详情页此时 alpha 已为 0：原子切回播放页（key 不变、常驻组合不重建），抽屉保持开启
                pushRoute = plan.target
                soundDetailFromDrawer = false
                underRoute = null
                pushProgress.snapTo(1f)
                entryProgress.snapTo(1f)
                sheetProgress.snapTo(1f)
                resetGesture()
                snapToTop = false
            }
        }
    }

    // 共享封面 Morph 的进度与播放页壳体展开进度同源：跟手/预测返回时也跟着缩回胶囊
    SideEffect {
        coverMorphState.progress = {
            PushStackMath.playerRevealBase(
                isTop = pushRoute is PushRoute.TrackPage,
                gestureProgress = gestureProgress,
                sheetDragging = sheetDragging,
                sheetFollow = sheetFollow,
                sheetProgress = sheetProgress.value,
            )
        }
    }

    // 桌面长按快捷方式清栈直达（v1.0.122）：清空二级页返回栈并取消进行中的进出场协程，
    // 直达目标页落位；按返回时 pushStack 为空、underRoute 为空，直接退回主外壳曲库 tab。
    val openPushClearStack: (PushRoute) -> Unit = { route ->
        sheetCloseJob?.cancel()
        sheetCloseJob = null
        entryAnimJob?.cancel()
        entryAnimJob = null
        pushStack.clear()
        soundDetailFromDrawer = false
        audioSheetOpen = false
        underRoute = null
        snapToTop = false
        sheetDragging = false
        resetGesture()
        pushRoute = route
        pushVisible = true
        scope.launch {
            entryProgress.snapTo(1f)
            pushProgress.snapTo(1f)
            sheetProgress.snapTo(1f)
            pagerState.scrollToPage(0)
        }
    }
    // 正常进出走缓动；返回后目标页提升为顶层时直接归位，不重播滑入。
    // 搜索/设置的圆形铺开用单调缓动：旧的欠阻尼曲线在 1→0 尾段会过冲到负值，
    // 圆被钳成 0 后又回弹露出一点，看起来就是「关闭时闪一下」。
    LaunchedEffect(pushVisible) {
        if (pushVisible && snapToTop) {
            snapToTop = false
            pushProgress.snapTo(1f)
        } else {
            val circular = pushRoute is PushRoute.Search || pushRoute is PushRoute.Settings
            pushProgress.animateTo(
                targetValue = if (pushVisible) 1f else 0f,
                animationSpec = if (circular) circleRevealTween else pushTween,
            )
        }
    }
    // 退场动画播完再释放页面内容：底层目标页提升为顶层，位置不变（进度已归位）
    // lab19：播放页还要等 sheetProgress 归零，否则进度停在半空时页面就没了。
    // 播放页的 pushProgress 只是被借用来管栈动画，实际几何由 sheetProgress 驱动，
    // 所以播放页只要等 sheet 收完就能释放，不必陪着走完 500ms 的 pushTween。
    LaunchedEffect(pushVisible, pushProgress.value, sheetProgress.value) {
        val isTrack = pushRoute is PushRoute.TrackPage
        val sheetDone = !isTrack || sheetProgress.value == 0f
        val pushDone = isTrack || pushProgress.value == 0f
        if (!pushVisible && pushDone && sheetDone) {
            sheetProgress.snapTo(1f)
            val restore = underRoute
            underRoute = null
            if (restore != null) {
                // 先把进度归位到 1 再切页/置可见：否则提升这一帧 pushProgress 还是 0，
                // 顶层 translationX=width 会把播放页整个推到屏幕外，下一帧才 snap 回来——表现为「闪一下」。
                pushProgress.snapTo(1f)
                pushRoute = restore
                snapToTop = true
                pushVisible = true
            } else {
                pushProgress.snapTo(0f)
                pushRoute = null
            }
            // 圆形铺开页彻底退场后再清锚点与聚焦标记，保证收起动画全程拿得到目标矩形
            searchAnchor = null
            searchFocusOnOpen = false
            settingsAnchor = null
        }
    }

    // 根页（曲库 / 发现 / 我的）的预测性返回：跟手把 pager 从当前页拉回曲库。
    // 跟手期间不能把中间页同步成 selected，否则顶栏标题和右上角按钮会跟着乱跳。
    var rootBackScrubbing by remember { mutableStateOf(false) }
    var rootBackStartPage by remember { mutableIntStateOf(0) }

    // 点击 / 程序翻页期间以乐观选中态为准；只有手指滑动或落位后才用真实页同步
    LaunchedEffect(pagerState.currentPage) {
        if (!rootBackScrubbing) pagerNav.syncPage(pagerState.currentPage)
    }

    val listStates = remember { List(items.size) { LazyListState() } }
    val currentList = listStates[pagerState.currentPage]

    // 返回键：先收 push 页，再回首页，首页才把返回交还给系统。
    // 第二个必须带 !pushVisible：否则从设置页(selected=2)进二级页时，两个 handler 同时 enabled，
    // 后注册的「回首页」会抢先消费返回事件，把底层 pager 滚回曲库，表现为「返回先到曲库、要按两次」。
    // 预返回：Android 14+ 用系统返回手势的进度流驱动顶层页缩小 + 沿手势方向推开，
    // 松手后 FastOutExtraSlowIn 滑行到站、尾部才淡出；中途取消弹性回弹。
    // 低版本没有手势进度，退回普通 BackHandler 一次性返回。
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        PredictiveBackHandler(enabled = pushVisible && !queueOpen && !drawerDetailActive) { backEvents ->
            var primed = false
            try {
                backEvents.collect { ev ->
                    if (!primed) {
                        primed = true
                        entryAnimJob?.cancel()
                        entryAnimJob = null
                        scope.launch { entryProgress.snapTo(1f) }
                        gestureStartY = ev.touchY
                        gestureEdge = ev.swipeEdge
                        // 跟手开始就把返回目标页放到底层，缩小时透出的正是它（如播放页），不是曲库
                        underRoute = if (pushStack.isNotEmpty()) pushStack.removeAt(pushStack.lastIndex) else null
                    }
                    gestureProgress = ev.progress.coerceIn(0f, 1f)
                    gestureTouchY = ev.touchY
                }
                // collect 正常结束 = 用户松手提交（或拉到头系统直接判定返回）。
                val restore = underRoute
                val circularRoute = pushRoute is PushRoute.Search || pushRoute is PushRoute.Settings
                if (circularRoute) {
                    // 搜索/设置退出走圆形缩回：恢复由 pushProgress 驱动（1 → 0），
                    // 不套普通二级页的卡片缩小+滑出，否则会在半空闪没。
                    // 关键：先把 pushProgress 对齐到松手瞬间的剩余半径，再撤掉手势进度；
                    // 否则撤手势后首帧会读到 pushProgress=1，圆先弹回全屏再缩——就是「闪一下」。
                    val startP = (1f - gestureProgress.coerceIn(0f, 1f)).coerceIn(0f, 1f)
                    if (pushRoute is PushRoute.Search) {
                        keyboardController?.hide()
                        focusManager.clearFocus(force = true)
                    }
                    entryAnimJob?.cancel()
                    entryAnimJob = null
                    entryProgress.snapTo(1f)
                    pushProgress.snapTo(startP)
                    gestureProgress = -1f
                    gestureCommitting = false
                    gestureCommit = 0f
                    pushProgress.animateTo(0f, tween(260))
                    // 先切页并把进度归位再收尾，避免切换帧闪一下。
                    if (restore != null) {
                        pushRoute = restore
                        pushProgress.snapTo(1f)
                    } else {
                        pushRoute = null
                        pushProgress.snapTo(0f)
                        pushVisible = false
                    }
                    underRoute = null
                    searchAnchor = null
                    searchFocusOnOpen = false
                    settingsAnchor = null
                    resetGesture()
                } else if (pushRoute is PushRoute.TrackPage) {
                    // 播放页退出：跟手阶段壳体已经跟着缩，松手后把 sheet 缓动到 0，
                    // 面板缩回胶囊后切回下层页面 / 关闭路由，避免整页滑出屏幕。
                    val startP = (1f - gestureProgress.coerceIn(0f, 1f)).coerceIn(0f, 1f)
                    entryAnimJob?.cancel()
                    entryAnimJob = null
                    sheetDragging = false
                    sheetCloseJob?.cancel()
                    sheetCloseJob = null
                    sheetProgress.snapTo(startP)
                    gestureProgress = -1f
                    gestureCommitting = false
                    gestureCommit = 0f
                    sheetProgress.animateTo(0f, playerSheetCloseTween)
                    if (restore != null) {
                        pushRoute = restore
                        pushProgress.snapTo(1f)
                        sheetProgress.snapTo(1f)
                        pushVisible = true
                    } else {
                        pushProgress.snapTo(0f)
                        pushRoute = null
                        sheetProgress.snapTo(1f)
                        pushVisible = false
                    }
                    underRoute = null
                    resetGesture()
                } else {
                commitStartRemain = 1f - backSpread(gestureProgress.coerceAtLeast(0f))
                gestureCommitting = true
                gestureCommit = 0f
                // 线性时间比：加速感由几何层的 t² 负责，缓动不能叠两次
                // 时长按剩余行程自适应：拉到头（remain≈0）时 190ms 就走掉，
                // 不会在屏幕边缘“赖着不动”；只轻轻扫一下才给足 380ms 的滑出感。
                val commitMs = (BACK_COMMIT_MS * (0.5f + 0.5f * commitStartRemain)).toInt()
                    .coerceIn(190, BACK_COMMIT_MS)
                Animatable(0f).animateTo(1f, tween(commitMs, easing = LinearEasing)) {
                    gestureCommit = value
                }
                // 顺序很重要：先切页再清手势状态。反过来会先渲染一帧「全屏 + 全不透明」的旧页。
                if (restore != null) {
                    // 目标页提升为顶层，位置归位（不走 pushVisible 动画，避免闪回）
                    pushRoute = restore
                    pushProgress.snapTo(1f)
                } else {
                    // 栈空（从主界面直接进的二级页）：顶层消失回主界面
                    pushRoute = null
                    pushProgress.snapTo(0f)
                    pushVisible = false
                }
                underRoute = null
                resetGesture()
                }
            } catch (e: CancellationException) {
                // 用户中途取消：进度与垂直偏移一起弹性回弹到原位，目标页压回栈
                gestureCommitting = false
                gestureCommit = 0f
                val startP = gestureProgress.coerceAtLeast(0f)
                val startY = gestureStartY
                val endY = gestureTouchY
                Animatable(0f).animateTo(1f, spring(stiffness = 1500f, dampingRatio = 1f)) {
                    val k = 1f - value
                    gestureProgress = startP * k
                    gestureTouchY = startY + (endY - startY) * k
                }
                underRoute?.let { pushStack.add(it) }
                underRoute = null
                resetGesture()
            }
        }
        // 根标签页的预测性返回：和二级页一样跟手，只是用根 pager 平移回曲库。
        PredictiveBackHandler(enabled = !pushVisible && selected != 0 && !queueOpen) { backEvents ->
            var startPage = pagerNav.selectedPage.coerceIn(1, items.lastIndex)
            var primed = false
            try {
                backEvents.collect { ev ->
                    if (!primed) {
                        primed = true
                        startPage = pagerNav.selectedPage.coerceIn(1, items.lastIndex)
                        rootBackStartPage = startPage
                        rootBackScrubbing = true
                    }
                    val progress = ev.progress.coerceIn(0f, 1f)
                    val position = (startPage * (1f - progress)).coerceIn(0f, startPage.toFloat())
                    val page = position.roundToInt().coerceIn(0, items.lastIndex)
                    val offset = (position - page).coerceIn(-0.5f, 0.5f)
                    pagerState.scrollToPage(page, offset)
                }
                // 松手提交：交给 RootPagerState 更新选中态并播放落位动画
                rootBackScrubbing = false
                pagerNav.animateToPage(0)
            } catch (e: CancellationException) {
                // 中途取消：用同一条根页弹簧退回原标签页
                try {
                    pagerState.animateScrollToPage(startPage, animationSpec = pageSpring)
                } finally {
                    rootBackScrubbing = false
                    pagerNav.syncPage(pagerState.currentPage)
                }
            } finally {
                rootBackScrubbing = false
                rootBackStartPage = 0
            }
        }
    } else {
        BackHandler(enabled = pushVisible && !queueOpen && !drawerDetailActive) {
            closePush()
        }
        BackHandler(enabled = !pushVisible && selected != 0 && !queueOpen) {
            goToTab(0)
        }
    }
    // 队列弹层压在一切之上：开着就先收它（后注册的 handler 优先级更高）
    BackHandler(enabled = queueOpen) {
        queueOpen = false
    }

    // 折叠进度：走完 titleTravel(28dp) 就满 —— 轻轻一滑标题就收到中间。
    // 列表不接 ScrollBehavior，内容照常自由滚动，不会出现「标题先翻完、内容才动」。
    val travelPx = with(LocalDensity.current) { TopBarMetrics.titleTravel.toPx() }
    val rampPx = with(LocalDensity.current) { TopBarMetrics.rampDistance.toPx() }
    val collapse = remember(currentList, travelPx) {
        derivedStateOf {
            if (currentList.firstVisibleItemIndex > 0) 1f
            else (currentList.firstVisibleItemScrollOffset / travelPx).coerceIn(0f, 1f)
        }
    }
    val bandRamp = remember(currentList, rampPx) {
        derivedStateOf {
            if (currentList.firstVisibleItemIndex > 0) 1f
            else (currentList.firstVisibleItemScrollOffset / rampPx).coerceIn(0f, 1f)
        }
    }

    // 壁纸判据（路径非空 + 文件真实存在）。Theme 那边放透明底色用的是同一条判据，
    // 两边必须一致：只判非空会出现「壁纸文件已被自愈删掉、底色却已经透明」的黑屏观感。
    //
    // v-1.0.44：`File.exists()` 是一次主线程 stat，原来直接写在组合体里，
    // 这页每 500ms 跟着播放进度重组一次就 stat 一次。改成按路径 key 缓存，
    // 路径换了才重查（换壁纸时路径一定变，自愈删文件也会把路径置空）。
    val wallpaperPath = ThemePrefs.wallpaperPathValue
    val wallpaperOn = remember(wallpaperPath) {
        wallpaperPath.isNotBlank() && java.io.File(wallpaperPath).exists()
    }

    // 顶栏背后要采样的内容层：先画页面底色，再画内容。
    // 低于 Android 13 的设备返回 null，所有玻璃表面自动退回实色。
    val backdropRaw: LayerBackdrop? = rememberGlassBackdrop(colors.background)

    // 壁纸开启时整条玻璃链路关掉（所有玻璃表面拿到的就是这个值）。
    // 原因：采样层会把整张壁纸 Bitmap 圈进同一棵子树，miuix 的 textureBlur 走 AGSL
    // RuntimeShader + RenderEffect，部分机型（含本机澎湃OS）在这一步直接把进程带走，
    // 而且崩在重绘/启动阶段，连崩溃兜底都写不出栈。
    // 退回实色兜底不影响可读性，只是少了毛玻璃——稳定性优先。
    // 全局「玻璃模式」关闭时同样整条链路停用：采样层不录、backdrop 为 null，
    // 顶栏 / 底栏 / 胶囊 / 卡片全部自动退回实色兜底。开关状态读 Compose state，切换即重组。
    // 注意：v1.0.141 起不再有界面风格开关；顶栏 / 底栏 / 迷你播放器 / 卡片统一按这里的
    // 全局玻璃开关与壁纸模式决定采样层，不按已废弃的 uiStyle 停用。
    val backdrop: LayerBackdrop? = if (wallpaperOn || !com.re.music.ui.design.GlassPrefs.enabledValue) null else backdropRaw
    // 玻璃材质统一入口（lab12）：算完就写进 holder，全站卡片/工具栏默认从这里取，
    // 不用逐页加参数；壁纸模式下这里就是 null，所有玻璃表面自动退实色。
    // 只在真的换了实例时才写：在组合里反复写 snapshot state 会把自己标脏。
    if (com.re.music.ui.design.GlassBackdropHolder.current !== backdrop) {
        com.re.music.ui.design.GlassBackdropHolder.current = backdrop
    }

    // 宽屏分支（≥600dp 用 NavigationRail 替掉底栏，对齐参考里的 isWideScreen）
    val adaptiveWindow = com.re.music.ui.design.rememberAdaptiveWindowSize()
    val isWide = adaptiveWindow.widthDp >= 600
    val railWidth = AdaptiveLayout.RailWidth
    // 内容列固定最大 720dp 居中：计算它在「扣除左侧 rail 后」的左右留白，
    // 顶栏和底部播放胶囊跟着内容列一起对齐，不再贴着整块屏幕拉满。
    val contentSideOffset = AdaptiveLayout.sideOffset(
        adaptiveWindow.widthDp.dp - if (isWide) railWidth else 0.dp,
    )

    // B1/B2：真库替换假数据。音频权限按系统版本选，33+ 顺带要通知权限（不然媒体通知不显示）。
    val context = LocalContext.current
    val audioPermission = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
    }
    val requestedPermissions = remember {
        buildList {
            add(audioPermission)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.toTypedArray()
    }
    var granted by remember {
        mutableStateOf(
            context.checkSelfPermission(audioPermission) == PackageManager.PERMISSION_GRANTED,
        )
    }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        granted = result[audioPermission] == true ||
            context.checkSelfPermission(audioPermission) == PackageManager.PERMISSION_GRANTED
    }

    // 回到前台时重读一次权限。
    //
    // 用户第一次点了拒绝（或 ROM 的授权弹窗直接吞掉请求）之后，只能自己去系统设置里打开；
    // 以前这里只在申请回调里更新 granted，手动开完权限切回来仍然是「未授权」——
    // 曲库空、扫描不跑，只有杀进程重启才恢复。这类“去设置里开一下”是 MIUI 上的常态。
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, audioPermission) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                granted = context.checkSelfPermission(audioPermission) ==
                    PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // 设置与音效：断点续播、均衡器开关都落在这里
    val settings = remember { SettingsStore(context) }
    // 搜索页会话：状态挂在这里跨 push 页存活，并恢复上次选中的在线来源（不自动发请求）。
    val searchSession = remember {
        val saved = Source.all.firstOrNull { it.name == settings.lastSearchSource }
        SearchSession(saved)
    }
    var tracks by remember { mutableStateOf<List<Track>>(emptyList()) }
    var folders by remember { mutableStateOf<List<MusicFolder>>(emptyList()) }
    var scanning by remember { mutableStateOf(false) }
    var scanTick by remember { mutableIntStateOf(0) }
    var externalScanTick by remember { mutableIntStateOf(0) }
    val scanMutex = remember { kotlinx.coroutines.sync.Mutex() }
    // 只有设置页那一行主动触发的扫描才转圈 + 完成后 toast；冷启动和规则页重扫不打扰用户。
    var rescanRequested by remember { mutableStateOf(false) }
    // 扫描时从曲库剔掉的「未解密加密文件」数，设置页解锁入口拿它显示引导
    var skippedEncrypted by remember { mutableIntStateOf(0) }
    // 扫描规则改了要重扫（scanTick）＋让设置页那行副标题刷新（scanRuleTick）。
    // settings 是普通对象，读它的属性不会触发重组，所以用这个计数当 key。
    var scanRuleTick by remember { mutableIntStateOf(0) }
    // 曲库就绪后触发一轮封面/歌词联网匹配（冷启动回填 + 扫描完成后各一次）
    var metaMatchTick by remember { mutableIntStateOf(0) }
    // 倍速与睡眠定时的档位表：统一从 SpeedLevels 取，避免设置页 / 播放页 / 标签出现两套档位
    val speedLevels = SpeedLevels
    var speedIndex by remember {
        val saved = settings.playbackSpeed
        val exact = speedLevels.indexOfFirst { kotlin.math.abs(it - saved) < 0.001f }
        // 旧版本可能存过非预设值（如 0.8）：落回最接近的档位，保证显示与实际倍速一致
        val nearest = if (exact >= 0) exact else speedLevels.indices.minByOrNull { kotlin.math.abs(speedLevels[it] - saved) } ?: 2
        mutableIntStateOf(nearest)
    }
    // 睡眠定时（v1.0.64）：设置页与播放页共用「截止时间戳」，不再各自维护档位/倒计时
    var sleepDeadlineMs by remember {
        mutableLongStateOf(settings.sleepDeadlineMs.takeIf { it > System.currentTimeMillis() } ?: 0L)
    }
    var sleepNowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    // 跳过静音（v1.0.57）：设置落盘，服务启动时按 SettingsStore 恢复，切换时走 Session 命令实时生效
    var skipSilenceOn by remember { mutableStateOf(settings.skipSilence) }
        // ReplayGain 响度均衡（v1.0.58）：开关落盘，服务冷启动时自己恢复
        var replayGainOn by remember { mutableStateOf(settings.replayGain) }

    // 播放页封面形状：0 默认 / 1 圆角矩形 / 2 圆形（落盘，重启保留）
    var coverShape by remember { mutableIntStateOf(settings.coverShape) }
    var progressGlow by remember { mutableStateOf(settings.progressGlowEnabled) }
    var coverFlipOn by remember { mutableStateOf(settings.coverFlipEnabled) }
    var immersiveCoverOn by remember { mutableStateOf(settings.immersiveCoverEnabled) }
    var miniLyricOn by remember { mutableStateOf(settings.miniLyricEnabled) }
    // 当前音效风格：DSP 的参数总线是单例，这里留一份 UI 态用来高亮卡片
    var soundStyleId by remember { mutableStateOf(settings.soundStyleId) }

    /** 「所有文件访问权限」可能在系统设置里被改动，回到 App 时重读一次。 */
    var allFilesGranted by remember { mutableStateOf(AllFilesAccess.granted()) }
    /** 解锁页的开关与扫描结果都写进 SharedPreferences，靠这个计数器触发重读。 */
    var unlockTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(pushVisible) { allFilesGranted = AllFilesAccess.granted() }
    val eq = remember { PresetEq() }

    // 空间小节（环绕 / 低音 / 混响）以前只有内存态，重启后开关和真实挂载会互相脱节：
    // 开关是灰的、virtualizerOn 却把环绕重新挂上了。这里挂一个落盘钩子，
    // 让「界面上看到的」和「session 0 上真的挂着的」永远同一份数据。
    // 幂等赋值：每轮重组写一次和写多次等价，不用再包 SideEffect。
    eq.onSpatialChanged = {
        settings.spatialEnabled = eq.spatialEnabled
        settings.spatialStrength = eq.virtualizerStrength
        settings.spatialBass = eq.bassStrength
        settings.spatialReverb = eq.reverbPreset
        settings.spatialPresetId = eq.spatialPresetId
        // 老字段一起写，避免别的入口（设置页那行旧开关）读到过期值
        settings.virtualizerOn = eq.virtualizerEnabled
    }

    /**
     * 系统效果链与 DSP 风格二选一：谁最后被手动操作，谁独占这条链。
     *
     * 两条链染的是同一段频谱，同时开会把同一频段抬两次；而且 DSP 的软限幅跑在
     * 系统 effects 之前，拦不住后者造成的削波。所以系统一侧一旦被操作，DSP 立刻归零。
     */
    val closeDspStyle: () -> Unit = {
        // 只有系统那层真的挂上了才让 DSP 退出；否则本机拒绝了全局效果，
        // 把 DSP 也关掉就变成「两头都空」，比双层染色更糟。
        if (eq.available) {
            SoundProfile.disable()
            if (SoundProfile.paramEq.enabled) {
                SoundProfile.setParamEq(SoundProfile.paramEq.copy(enabled = false), smooth = false)
                settings.paramEqJson = ParametricEqJson.encode(SoundProfile.paramEq)
            }
            settings.soundStyleId = SoundStyles.OFF_ID
            soundStyleId = SoundStyles.OFF_ID
        }
    }

    /** 系统均衡器总开关：设置页那一行和音效广场里的开关共用这一份逻辑。 */
    val toggleSystemEq: (Boolean) -> Unit = { on ->
        // 前置条件：系统均衡器（session 0 接口）必须真实挂载成功才接管音效（不需 Root/Shizuku）。
        // 旧版只写注释「挂上才退 DSP」却无条件 closeDspStyle()，本机不开放接口时会关掉内置音效且系统层为空。
        if (on) {
            eq.updateEqEnabled(true)
            val attached = eq.setEnabled(context, true)
            if (attached) {
                settings.eqEnabled = true
                closeDspStyle()
            } else {
                eq.setEnabled(context, false)
                eq.updateEqEnabled(false)
                settings.eqEnabled = false
                android.widget.Toast.makeText(
                    context,
                    "本机未开放系统均衡接口，开关保持关闭并保留当前应用音效",
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
            }
        } else {
            eq.setEnabled(context, false)
            eq.updateEqEnabled(false)
            settings.eqEnabled = false
        }
    }

    val accounts = remember { AccountStore(context) }
    // 播放回传：只负责"队列 + 发送"，是否启用由 SettingsStore.reportEnabled 决定
    val reporter = remember { ScrobbleReporter(context, accounts, settings) }
    // 设置项本身不是 Compose 状态，直接读 prefs 拨完开关界面不会动（v0.15.78 修）：
    // 用一个本地状态做单一事实来源，写入时两处一起更新
    var reportOn by remember { mutableStateOf(settings.reportEnabled) }
    val scriptStore = remember { ScriptStore(context) }
    // v-1.0.56：内置脚本补全（exists 3 次 + 首装写文件）挪到 IO，不在冷启动组合期碰磁盘
    LaunchedEffect(scriptStore) {
        withContext(Dispatchers.IO) { scriptStore.ensureBuiltins() }
    }
    val lxStore = remember { LxSourceStore(context) }
    // 音源健康度：SharedPreferences 持久化熔断状态，注入数据层避免它直接依赖 Context
    remember(context) {
        val hp = context.applicationContext.getSharedPreferences("remusic_source_health", android.content.Context.MODE_PRIVATE)
        SourceHealth.store = object : SourceHealth.Store {
            override fun load() = SourceHealth.Codec.decode(hp.getString("data", null))
            override fun save(records: Map<String, SourceHealth.Record>) =
                hp.edit().putString("data", SourceHealth.Codec.encode(records)).apply()
        }
        // v1.0.98：跨源智能换源的源优先级与单曲偏好持久化（SharedPreferences 注入，数据层不碰 Context）
        val sp = context.applicationContext.getSharedPreferences("remusic_stream_priority", android.content.Context.MODE_PRIVATE)
        StreamSourcePreferences.store = object : StreamSourcePreferences.Store {
            override fun loadOrder(): String = sp.getString("order", "") ?: ""
            @android.annotation.SuppressLint("UseKtx")
            override fun saveOrder(raw: String) {
                sp.edit().putString("order", raw).apply()
            }
            override fun loadPreferred(): String = sp.getString("preferred", "") ?: ""
            @android.annotation.SuppressLint("UseKtx")
            override fun savePreferred(raw: String) {
                sp.edit().putString("preferred", raw).apply()
            }
        }
        // v-1.0.56：init 的 JSON 解码挪到 LaunchedEffect(Unit) 的 IO 里，这里只注入 store
        true
    }

    // 收藏读写：SettingsStore 落盘，这里加个计数触发重组
    var favoriteTick by remember { mutableIntStateOf(0) }
    // 「我的歌单」快照（v1.0.69）：「我的」页直接平铺前几条，需要完整条目而非条数。
    // 首次读取与返回主页/切到「我的」时放 IO 刷新，避免 JSON 读盘压进首帧主线程。
    var myPlaylists by remember { mutableStateOf<List<MyPlaylistStore.Entry>>(emptyList()) }
    // 首次进入与从二级页返回时刷新即可；不要在切到「我的」的滑动途中读盘回写，
    // 否则 JSON 解析回来刚好撞上 Pager 动画，会掉一帧。
    LaunchedEffect(pushVisible) {
        if (!pushVisible) {
            myPlaylists = withContext(Dispatchers.IO) { MyPlaylistStore.all() }
        }
    }
    val favoriteIds = remember(tracks, favoriteTick) { settings.favorites() }
    val favoriteTracks = remember(tracks, favoriteIds) {
        tracks.filter { it.id in favoriteIds }
    }
    // 在线收藏快照（v1.0.64）：本地收藏仍走正 id 集合，在线收藏走 SettingsStore 的 JSON 快照
    val onlineFavorites = remember(favoriteTick) { settings.onlineFavorites() }
    LaunchedEffect(Unit) {
        // v-1.0.56：熔断状态的 JSON 恢复挪到 IO，不和首帧抢主线程
        withContext(Dispatchers.IO) {
            SourceHealth.init()
            StreamSourcePreferences.init()
        }
        // 音效风格：PlaybackService 里也会恢复一次（它可能先于 App 被拉起）
        if (settings.soundStyleId == SoundProfile.CUSTOM_ID) {
            // 「自定义」没有对应的 SoundStyle，只能从精调快照恢复
            if (!SoundProfile.restoreTuning(settings.soundTuning)) SoundProfile.disable()
        } else {
            SoundProfile.restore(settings.soundStyleId)
        }
        if (settings.paramEqJson.isNotBlank()) {
            ParametricEqJson.decode(settings.paramEqJson)?.let { saved ->
                SoundProfile.setParamEq(saved, smooth = false)
            }
        }
        soundStyleId = settings.soundStyleId

        // 系统 effect 与 DSP 只能留一条链（v-1.0.1）。
        //
        // 旧版本会把「DSP 风格」和「系统响度/均衡器」同时恢复，等于两层叠加；
        // 升级过来的用户 SharedPreferences 里可能还留着 loudnessMb=200（全景声那档），
        // 冷启动一恢复就是「明明关了音效还有电流声」。所以这里以 DSP 为准做一次收敛：
        // 只要选了任何 DSP 风格，系统那套一律旁路掉。
        if (settings.soundStyleId != SoundStyles.OFF_ID || SoundProfile.paramEq.isProcessingActive) {
            eq.bypass()
            settings.loudnessMb = 0
            settings.virtualizerOn = false
            settings.eqEnabled = false
        } else {
            if (settings.eqEnabled && !eq.setEnabled(context, true)) {
                // 冷启动恢复时本机系统均衡接口不可用：纠正落盘状态，不干扰内置音效恢复
                settings.eqEnabled = false
                eq.updateEqEnabled(false)
            }
            // 老数据里的响度值可能超过新上限，读的时候夹一下
            val mb = settings.loudnessMb.coerceIn(0, PresetEq.MAX_LOUDNESS_MB)
            if (mb != settings.loudnessMb) settings.loudnessMb = mb
            eq.setLoudness(mb)
            // 空间小节按落盘值整段恢复：强度 / 低音 / 混响 / 开关 / 预设高亮一起回来。
            // 以前只 eq.setVirtualizer(virtualizerOn)，强度被写死成 300、低音混响全丢，
            // 而且开关状态没人恢复 —— 界面显示关、实际在跑。
            eq.restoreSpatial(
                enabled = settings.spatialEnabled,
                strength = settings.spatialStrength,
                bassLevel = settings.spatialBass,
                reverb = settings.spatialReverb,
                presetId = settings.spatialPresetId,
            )
        }
        // 账号 Cookie 注入给在线搜索层：没登录时这里就是 null，行为与以前一致
        OnlineSearch.cookieProvider = { source -> accounts.cookie(source) }
        // 取流过程中补齐的 cookie（QQ 的 qm_keyst 自愈）要写回去，否则下次又缺
        OnlineSearch.cookieSink = { source, cookie -> accounts.save(source, cookie) }
        // 脚本源：每次搜索现取启用的脚本，导入/停用后不用重启
        OnlineSearch.scriptProvider = { scriptStore.enabled() }
            com.re.music.data.musicfree.MfRuntime.attachAppContext(context)
        // 洛雪源：v0.15.52 提到第一层（VIP 曲成功率最高），并在跨平台搜索后参与取流。
        // 这里不判空——provider 内部按 enabled() 遍历，没装源就是空循环；
        // 「有没有装」由 lxAvailable 单独回答，只在彻底失败时用来提示用户去装源。
        Resolve.lxProvider = { song -> lxStore.resolve(song) }
        Resolve.lxAvailable = { lxStore.enabled().isNotEmpty() }
    }
    DisposableEffect(eq) {
        onDispose { eq.release() }
    }

    // 播放：UI 只连服务里的 MediaSession，切后台/锁屏不断声
    // 封面缓存：尽早初始化（建磁盘缓存目录 + 首次超额清理），别等第一张封面才建
    remember(context) {
        RemoteArtCache.init(context)
        AlbumArtCache.init(context)
        // 在线歌词内存/磁盘缓存目录（v1.0.64）
        OnlineSearch.initLyricsCache(context)
        // 下载任务表（v1.0.64）：重开 App 恢复「正在下载 / 已下载」
        com.re.music.data.download.DownloadManager.init(context)
        // 「我的歌单」台账：账号同步 / 导入都写这里，早点把文件位置定下来
        MyPlaylistStore.init(context)
        // 听歌统计（v1.0.67）：先读盘，曲库首页与统计页进入即有数据
        com.re.music.data.stat.ListeningStatsStore.init(context)
        true
    }

    val player = remember(context) { PlaybackController(context) }
    val setPlaybackSpeed: (Float) -> Unit = { v ->
        val idx = speedLevels.indexOfFirst { kotlin.math.abs(it - v) < 0.001f }
        if (idx >= 0) {
            speedIndex = idx
            player.setSpeed(v)
            // 落盘：冷启动 LaunchedEffect(player) 会把它读回来
            settings.playbackSpeed = v
        }
    }

    /**
     * 音效广场正文（v1.0.74 抽出）：设置入口走整页（embedded=false），
     * 播放页「播放与音效」抽屉走嵌入正文（embedded=true），两处共用同一份回调逻辑。
     */
    // ════════════════════════════════════════════════════════════════
    // ② 音效详情页内容构造（soundDetailContent：按模块 section 独立成页）
    // ════════════════════════════════════════════════════════════════
    val resetAllAudioToNeutral: () -> Unit = {
        SoundProfile.disable()
            if (SoundProfile.paramEq.enabled) {
                SoundProfile.setParamEq(SoundProfile.paramEq.copy(enabled = false), smooth = false)
                settings.paramEqJson = ParametricEqJson.encode(SoundProfile.paramEq)
            }
            settings.soundStyleId = SoundStyles.OFF_ID
            settings.soundTuning = ""
            soundStyleId = SoundStyles.OFF_ID
            eq.bypass()
            settings.eqEnabled = false
            settings.loudnessMb = 0
            settings.virtualizerOn = false
    }

    val soundDetailContent: @Composable (String, Modifier) -> Unit = { section, mod ->
        SoundEffectsPage(
            eq = eq,
            player = player,
            currentStyleId = soundStyleId,
            section = section,
            onSelectStyle = { style ->
                // 风格只走 DSP 一条链（v-1.0.1）。
                //
                // 顺序很关键：先 release 系统句柄、再 apply DSP。若反过来，
                // DSP 参数一变会触发 ExoPlayer 重建渲染链，而这时 session 0 上
                // 还挂着系统效果，release 动作与重建撞在同一时刻，HyperOS 的
                // 音频 HAL 就会在全局混音输出上中断，抛「音乐无法播放」。
                eq.bypass()
                settings.loudnessMb = 0
                settings.virtualizerOn = false
                // 系统 EQ 与 DSP 的 10 段是同一件事：两个都开等于把同一频段抬两次
                settings.eqEnabled = false
                SoundProfile.apply(style)
                settings.soundStyleId = style.id
                soundStyleId = style.id
                // 选预设就不再是「自定义」，清掉精调快照免得起歧义
                settings.soundTuning = ""
            },
            onTune = { b, c, w, sp ->
                // 精调走的是「微调」路径：DSP 只重算系数、不清滤波器状态，
                // 否则滑块每动一帧都要淡入一次，拖一下就听不到了。
                //
                // 同样先把系统句柄 release 掉，再动 DSP，避免 release 与
                // 渲染链重建撞在同一时刻（见 onSelectStyle 的说明）。
                eq.bypass()
                settings.loudnessMb = 0
                settings.virtualizerOn = false
                settings.eqEnabled = false
                SoundProfile.setBass(b)
                SoundProfile.setClarity(c)
                SoundProfile.setWidth(w)
                SoundProfile.setSpace(sp)
                settings.soundStyleId = SoundProfile.CUSTOM_ID
                settings.soundTuning = SoundProfile.snapshot()
                soundStyleId = SoundProfile.CUSTOM_ID
            },
            // 动了系统效果链 = DSP 让位。落盘的 eqEnabled 必须写**真实状态**，
            // 不能一律写 true：以前这里是 `settings.eqEnabled = true`，
            // 于是只开「空间与低音」也会把均衡器落盘成开，重启后均衡器自己亮，
            // 音色被 10 段 EQ 一起改了 —— 用户看到的「开关串台」就是这个。
            onSystemEdited = {
                settings.eqEnabled = eq.eqActive
                closeDspStyle()
            },
            onToggleSystemEq = toggleSystemEq,
            onBandDb = { index, db ->
                // 拖频段也算均衡器接管：只有系统层真实挂载成功才落盘并让位 DSP，否则保持原音效并提示
                if (eq.setEnabled(context, true)) {
                    settings.eqEnabled = true
                    eq.setBandDb(index, db)
                    closeDspStyle()
                } else {
                    android.widget.Toast.makeText(
                        context,
                        "本机未开放系统均衡接口，系统频段调节未生效",
                        android.widget.Toast.LENGTH_SHORT,
                    ).show()
                }
            },
            onLoudness = { mb ->
                settings.loudnessMb = mb
                eq.setLoudness(mb)
            },
            onGraphicEqChange = { gains, smooth ->
                // Melox 式 10 段图形均衡器直接驱动 SoundProfile 原生 10 段 DSP（与音色风格共用同一链路）。
                // 顺序与 onTune / onSelectStyle 一致：先释放系统 EQ 句柄，再改 DSP，最后写快照落盘。
                eq.bypass()
                settings.loudnessMb = 0
                settings.virtualizerOn = false
                settings.eqEnabled = false
                // 旧参数均衡器 UI 已由 10 段纵向推子替代：首次接管时同步关闭旧 paramEq，防止两层 EQ 隐形叠加染色。
                if (SoundProfile.paramEq.enabled) {
                    SoundProfile.setParamEq(SoundProfile.paramEq.copy(enabled = false), smooth = false)
                    settings.paramEqJson = ParametricEqJson.encode(SoundProfile.paramEq)
                }
                SoundProfile.setGraphicGains(gains, smooth = smooth)
                settings.soundStyleId = SoundProfile.CUSTOM_ID
                soundStyleId = SoundProfile.CUSTOM_ID
                settings.soundTuning = SoundProfile.snapshot()
            },
            // 兜底：出问题时一键把所有处理（含系统句柄）真关掉
            onBypassAll = resetAllAudioToNeutral,
            onBack = {
                if (PushStackMath.isDrawerDetailActive(soundDetailFromDrawer, pushRoute, audioSheetOpen)) {
                    closeDrawerDetail()
                } else {
                    closePush()
                }
            },
            modifier = mod,
        )
    }
    // 在线收藏播放（v1.0.69 提取）：收藏二级页与「我的」页收藏预览共用
    val openOnlineFavorite: (com.re.music.data.online.OnlineFavorite) -> Unit = { fav ->
        val song = fav.toSong()
        if (song == null) {
            android.widget.Toast.makeText(context, "无法打开这条网络收藏", android.widget.Toast.LENGTH_SHORT).show()
        } else {
            scope.launch {
                android.widget.Toast.makeText(
                    context,
                    "正在解析：${fav.title}",
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
                val outcome = runCatching { Resolve.attempt(song) }.getOrNull()
                val url = outcome?.url
                if (url.isNullOrBlank()) {
                    android.widget.Toast.makeText(
                        context,
                        "播放失败：${outcome?.reason?.ifBlank { null } ?: "没有拿到直链"}",
                        android.widget.Toast.LENGTH_LONG,
                    ).show()
                } else {
                    val baseTrack = fav.toTrack()
                    val track = baseTrack.copy(
                        uri = url,
                        format = outcome.actualSource?.let { "在线 · ${it.label}" } ?: baseTrack.format,
                    )
                    player.playAll(listOf(track), 0)
                    openPush(PushRoute.TrackPage(track))
                }
            }
        }
    }
    // 睡眠定时：统一由截止时间戳驱动；Service 负责后台到点暂停，这里只同步 UI 状态。
    // ════════════════════════════════════════════════════════════════
    // ③ 睡眠定时与外部请求监听（播放控制、桌面快捷方式、播放页唤起请求）
    // ════════════════════════════════════════════════════════════════
    fun applySleepTimer(minutes: Int) {
        val deadline = if (minutes <= 0) 0L else System.currentTimeMillis() + minutes * 60_000L
        settings.sleepDeadlineMs = deadline
        settings.sleepPresetMinutes = if (minutes > 0) minutes else 0
        sleepDeadlineMs = deadline
        sleepNowMs = System.currentTimeMillis()
        player.setSleepTimer(deadline)
    }
    val sleepRemainingMinutes = remember(sleepDeadlineMs, sleepNowMs) {
        com.re.music.ui.design.sleepRemainingMinutes(sleepDeadlineMs, sleepNowMs)
    }
    LaunchedEffect(sleepDeadlineMs) {
        if (sleepDeadlineMs <= 0L) return@LaunchedEffect
        while (isActive) {
            val now = System.currentTimeMillis()
            sleepNowMs = now
            val stored = settings.sleepDeadlineMs
            if (stored != sleepDeadlineMs) {
                // Service 到点暂停后已清 0，或其它入口改了截止时间
                sleepDeadlineMs = stored
                break
            }
            if (now >= sleepDeadlineMs) {
                settings.sleepDeadlineMs = 0L
                settings.sleepPresetMinutes = 0
                sleepDeadlineMs = 0L
                player.pause()
                break
            }
            kotlinx.coroutines.delay(1000L)
        }
    }
    // 倍速 / 淡入淡出按落盘值摆回去。
    //
    // 这两个以前只在内存里：重启后倍速回 1.0×、淡入淡出变关，而设置页上明明写着用户开过。
    // 倍速要在 connect 之前写进字段 —— 连接完成时 connect() 会用 speed 组装 PlaybackParameters；
    // 就算晚于连接写也没问题，setSpeed 会立刻再写一次控制器。
    LaunchedEffect(player) {
        // 与设置页显示保持同一套档位（旧数据里的非预设值已在 speedIndex 初始化时落到最近档）
        player.setSpeed(speedLevels[speedIndex])
        player.updateFadeEnabled(settings.fadeEnabled)
        player.setFadeDuration(settings.fadeDurationMs)
    }
    // 播放器级错误不再静默：直链 403 / 超时这类问题，解析阶段是「地址拿到且探测通过」，
    // 真正打开时才失败，不弹出来用户只能看到「点了没反应」。
    LaunchedEffect(player.lastError) {
        val detail = player.lastError ?: return@LaunchedEffect
        android.widget.Toast.makeText(context, "播放失败：$detail", android.widget.Toast.LENGTH_LONG).show()
        player.clearError()
    }
    // 幂等赋值：每轮重组写一次和写多次等价，不用再包 SideEffect
    player.reporter = reporter

    // 播放页标题必须跟着「实际在播的那首」走。
    // 进播放页时路由里带的 track 是「点下去那一刻的那首」，而 next() / 上一首 / 自动续播
    // 只改 player.current、不碰路由 —— 以前就会出现在播放页里切歌后，标题还是上一首、
    // 声音已经是下一首（歌词也按旧 id 取，一起错位）。
    // 只认同一个队列内的切换：刚 playAll 进页时 Media3 的 current 可能还停在上一首，那一首
    // 不在新队列里，拿它覆盖会把用户点的歌改成上一首。
    LaunchedEffect(player.current?.id) {
        val route = pushRoute as? PushRoute.TrackPage ?: return@LaunchedEffect
        val now = player.current ?: return@LaunchedEffect
        if (now.id == route.track.id) return@LaunchedEffect
        if (player.queue.none { it.id == now.id }) return@LaunchedEffect
        pushRoute = route.copy(track = now)
    }

    // 通知栏点封面/标题 → 直接进播放页（v-1.0.28）。
    //
    // 分两步是因为冷启动时控制器还在异步连接：点通知那一刻 `player.current` 可能是 null，
    // 直接取就会把这个请求丢掉。所以先落一个「想看播放页」的意图，等 current 有值了再执行。
    var wantPlayerPage by remember { mutableStateOf(false) }
    LaunchedEffect(PlayerOpenRequest.tick) {
        if (PlayerOpenRequest.tick > 0) wantPlayerPage = true
    }
    LaunchedEffect(wantPlayerPage, player.current?.id) {
        if (!wantPlayerPage) return@LaunchedEffect
        val track = player.current ?: return@LaunchedEffect
        wantPlayerPage = false
        // 已经在播放页就不重复压栈
        if (pushRoute is PushRoute.TrackPage) return@LaunchedEffect
        openPush(PushRoute.TrackPage(track))
    }

    // 桌面长按图标快捷方式（全部音乐 / 搜索 / 播放）：冷启动与后台热启动共用这里，统一清栈直达。
    var searchShortcutAutoFocus by remember { mutableStateOf(false) }
    var wantShortcutPlayLibrary by remember { mutableStateOf(false) }
    LaunchedEffect(ShortcutLaunchRequest.tick) {
        if (ShortcutLaunchRequest.tick == 0) return@LaunchedEffect
        val action = ShortcutLaunchRequest.action ?: return@LaunchedEffect
        when (ShortcutActionModel.resolveTarget(action, hasCurrentTrack = player.current != null)) {
            ShortcutActionModel.Target.ALL_MUSIC -> {
                openPushClearStack(PushRoute.AllSongs)
            }
            ShortcutActionModel.Target.SEARCH -> {
                // 保留用户当前搜索源，清栈直达搜索页并聚焦弹键盘；锚点回退顶部区域
                searchAnchor = null
                searchShortcutAutoFocus = true
                openPushClearStack(PushRoute.Search)
            }
            ShortcutActionModel.Target.PLAYER_CURRENT -> {
                // 已有当前曲目：只恢复播放（不在播放则播，正在播不暂停），并清栈直达该曲目播放页
                if (!player.isPlaying) player.togglePlay()
                val cur = player.current
                if (cur != null) openPushClearStack(PushRoute.TrackPage(cur))
            }
            ShortcutActionModel.Target.PLAYER_LIBRARY -> {
                wantShortcutPlayLibrary = true
            }
        }
    }
    LaunchedEffect(wantShortcutPlayLibrary) {
        if (!wantShortcutPlayLibrary) return@LaunchedEffect
        // 冷启动尚无当前曲目时：等曲库缓存/权限扫描回来（最多 8 秒）播全部音乐第一首
        val ready = withTimeoutOrNull(8_000L) {
            snapshotFlow { tracks.isNotEmpty() }.first { it }
        } ?: false
        wantShortcutPlayLibrary = false
        if (!ready) {
            android.widget.Toast.makeText(
                context,
                "曲库暂无音乐或尚未授予媒体权限",
                android.widget.Toast.LENGTH_SHORT,
            ).show()
            return@LaunchedEffect
        }
        player.playAll(tracks, 0)
        openPushClearStack(PushRoute.TrackPage(tracks.first()))
    }

    // 最近在听：曲目一换就记一条历史，计数触发首页重组
    var recentsTick by remember { mutableStateOf(0) }
    LaunchedEffect(player.current?.id) {
        val track = player.current ?: return@LaunchedEffect
        settings.recordRecent(track)
        recentsTick++
    }

    // 主题取色入口：图片选色 / 系统壁纸取色。来源切换由设置页循环切档完成。
    val pickImageColor = rememberImageColorPicker()
    val pickWallpaperColor = rememberWallpaperColorPicker()
    // 主页壁纸：先选图 → 裁切预览页调构图 → 点「使用这张」才落盘
    var cropUri by remember { mutableStateOf<android.net.Uri?>(null) }
    // 裁切目标目录：主页壁纸 / 开屏海报，裁完按这个写进不同偏好
    var cropDir by remember { mutableStateOf("home_wallpaper") }
    // 上次崩溃的堆栈：启动时读一次（IO 线程读文件），有就弹一屏可复制的记录（v0.15.83）
    var crashText by remember { mutableStateOf<String?>(null) }
    var crashDialogShow by remember { mutableStateOf(false) }
    var crashClearOnDismiss by remember { mutableStateOf(false) }
    val pickHomeWallpaper = rememberHomeWallpaperPicker { uri ->
        cropDir = "home_wallpaper"
        cropUri = uri
    }
    val pickSplashPoster = rememberHomeWallpaperPicker { uri ->
        cropDir = "splash_poster"
        cropUri = uri
    }

    LaunchedEffect(Unit) {
        crashText = withContext(Dispatchers.IO) { readCrashLog(context) }
    }
    LaunchedEffect(crashText) {
        if (!crashText.isNullOrBlank()) {
            crashClearOnDismiss = false
            crashDialogShow = true
        }
    }

    // 跟随封面：当前曲目一换就异步取封面主色，写进 ThemePrefs 触发换主题（带插值渐变）。
    val themeSource by derivedStateOf { ThemePrefs.sourceValue }
    LaunchedEffect(player.current?.id, themeSource) {
        if (themeSource != 1) return@LaunchedEffect // 1 = 跟随封面
        val track = player.current ?: return@LaunchedEffect
        val argb = coverSeedFor(context, track.albumId, track.path, track.coverUrl)
        if (argb != null) ThemePrefs.setCoverSeed(argb)
    }
    // 最近播放：原来对每条最近 id 都 `tracks.firstOrNull{}` 线性扫一遍 —— R 条最近 × N 首曲目。
    // 5000 首的库就是 10 万次比较，而且元数据每次回填都会让 tracks 换引用、重跑一次。
    // 先建一次 id→Track 索引再查，降到 O(N + R)。
    val recentTracks = remember(tracks, recentsTick) {
        val index = HashMap<Long, Track>(tracks.size)
        for (t in tracks) index[t.id] = t
        settings.recentEntries().mapNotNull { entry ->
            when (entry) {
                is RecentEntry.Local -> index[entry.id]
                // 在线条目用快照还原成展示用 Track（uri 为空）；点击时重新解析直链
                is RecentEntry.Online -> entry.favorite.toTrack()
            }
        }
    }
    // 听歌统计（v1.0.67）：播放中每 5 秒刷新一次 UI；暂停/切歌/返回主页时也刷新
    var statsTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(player) {
        snapshotFlow { player.isPlaying }.collectLatest { playing ->
            if (!playing) return@collectLatest
            while (true) {
                kotlinx.coroutines.delay(5000)
                statsTick++
            }
        }
    }
    LaunchedEffect(player.current?.id, pushVisible) {
        statsTick++
    }
    val weekStats = remember(statsTick, tracks) {
        com.re.music.data.stat.ListeningStatsStore.aggregate(
            com.re.music.data.stat.ListeningStatsStore.weekKeys(System.currentTimeMillis()),
        )
    }
    val recentTopStats = remember(statsTick) {
        com.re.music.data.stat.ListeningStatsStore.recentTopTracks(
            dayCount = 14,
            nowMillis = System.currentTimeMillis(),
            limit = 50,
        )
    }
    val allTimeTopStats = remember(statsTick) {
        com.re.music.data.stat.ListeningStatsStore.allTimeTopTracks(20)
    }
    val mostPlayedStats = remember(allTimeTopStats) { allTimeTopStats.take(10) }
    val lastPlayedDays = remember(statsTick) {
        com.re.music.data.stat.ListeningStatsStore.lastPlayedDays()
    }
    val recentLocalIds = remember(recentsTick) { settings.recents() }
    // 账号登录摘要（「我的」顶部卡片）
    var accountSummary by remember { mutableStateOf("未登录 · 点击绑定网易云 / QQ 等平台") }
    var accountAvatarUrl by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(pushVisible) {
        val labels = Source.entries.filter { accounts.has(it) }.map { it.label }
        accountSummary = if (labels.isEmpty()) "未登录 · 点击绑定网易云 / QQ 等平台"
        else "已登录：${labels.joinToString(" / ")}"
        accountAvatarUrl = if (accounts.has(Source.QQ)) {
            com.re.music.data.online.qqAvatarUrlFromCookie(accounts.cookie(Source.QQ))
        } else {
            null
        }
    }
    // 收藏 M3U8 导入导出（v1.0.67 从设置页迁到收藏页右上角「更多」菜单）
    val exportM3u8Launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("audio/x-mpegurl"),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val msg = withContext(Dispatchers.IO) {
                    try {
                        val favs = settings.favorites()
                        val picked = tracks.filter { it.id in favs }
                        if (picked.isEmpty()) {
                            "收藏为空，没有可导出的曲目"
                        } else {
                            val text = M3u8Codec.encode(picked)
                            val out = context.contentResolver.openOutputStream(uri)
                            if (out == null) {
                                "无法打开导出文件"
                            } else {
                                out.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                                "已导出 ${picked.size} 首到 M3U8"
                            }
                        }
                    } catch (e: Exception) {
                        "导出失败：${e.message ?: "未知错误"}"
                    }
                }
                android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }
    val importM3u8Launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val msg = withContext(Dispatchers.IO) {
                    try {
                        val text = context.contentResolver.openInputStream(uri)
                            ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                        if (text == null) {
                            "无法读取所选文件"
                        } else {
                            val entries = M3u8Codec.parse(text)
                            if (entries.isEmpty()) {
                                "文件里没有可识别的曲目"
                            } else {
                                val ids = M3u8Codec.matchIds(entries, tracks)
                                val added = settings.addFavorites(ids)
                                when {
                                    ids.isEmpty() -> "没有匹配到本地曲目（共 ${entries.size} 条）"
                                    added == 0 -> "匹配到 ${ids.size} 首，均已在收藏中"
                                    else -> "已把匹配到的 $added 首加入收藏（共匹配 ${ids.size} 首）"
                                }
                            }
                        }
                    } catch (e: Exception) {
                        "导入失败：${e.message ?: "未知错误"}"
                    }
                }
                favoriteTick++
                android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }
    DisposableEffect(player) {
        player.connect()
        onDispose { player.release() }
    }
    // 播放中每 500ms 回填进度；进度每 2 秒落一次盘，暂停/切歌时再补一次
    // v-1.0.56：不再用 LaunchedEffect(player.isPlaying) 当 key —— 在组合期读 isPlaying，
    // 按一下暂停/播放就会让整份 AppShell 重组。改成只订阅一次 player，在协程里 snapshotFlow。
    LaunchedEffect(player) {
        snapshotFlow { player.isPlaying }.collectLatest { playing ->
            if (!playing) {
                // 暂停：补一次落盘
                player.current?.let { settings.saveProgress(it.id, player.positionMs) }
            } else {
                var tick = 0
                while (true) {
                    player.syncProgress()
                    if (tick % 4 == 0) {
                        player.current?.let { settings.saveProgress(it.id, player.positionMs) }
                    }
                    tick++
                    kotlinx.coroutines.delay(500)
                }
            }
        }
    }

    // 歌词：只在播放页加载，切换曲目时重新读同名 .lrc
    var lyrics by remember { mutableStateOf<List<LyricLine>>(emptyList()) }
    // v1.0.87：加载状态机，避免取词过程中把「暂无歌词」空态闪出来
    var lyricsLoading by remember { mutableStateOf(false) }
    var lyricsFailedFor by remember { mutableStateOf<Long?>(null) }
    // 网络从不可用恢复到可用时 +1，驱动当前失败曲目重试一次
    var networkTick by remember { mutableIntStateOf(0) }
    DisposableEffect(context) {
        val cm = runCatching { context.getSystemService(ConnectivityManager::class.java) }.getOrNull()
        if (cm == null) {
            onDispose { }
        } else {
            var available = runCatching { cm.activeNetwork != null }.getOrDefault(true)
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    if (!available) {
                        available = true
                        scope.launch(Dispatchers.Main.immediate) { networkTick++ }
                    }
                }
                override fun onLost(network: Network) {
                    available = false
                }
            }
            val request = NetworkRequest.Builder().build()
            val registered = runCatching {
                cm.registerNetworkCallback(request, callback)
                true
            }.getOrDefault(false)
            onDispose {
                if (registered) {
                    try {
                        cm.unregisterNetworkCallback(callback)
                    } catch (_: Throwable) {
                    }
                }
            }
        }
    }
    // v1.0.80：用户手动换源得到的歌词（曲目 id → 歌词）；重新获取或切歌后自然失效
    var manualLyric by remember { mutableStateOf<Pair<Long, List<LyricLine>>?>(null) }

    // 专辑数：设置页要用，且原来在 Composable 体内联 `tracks.map{}.distinct().size`
    // —— 那是不带 key 的普通表达式，**每次重组都重算一遍**（N 元列表分配 + 去重）。
    // 现在提成一个带 key 的派生值，曲目列表引用不变时零开销。
    val albumCount = remember(tracks) {
        val seen = HashSet<String>(tracks.size)
        for (t in tracks) seen.add(t.album)
        seen.size
    }

    // 外部曲库增删改自动刷新：监听 MediaStore Audio 变化，900ms 去抖合并（批量下载/拷歌只触发一次增量扫描）。
    // 退到后台期间攒下的变化标记 dirtyWhilePaused，回到前台 ON_START 后再触发，不在后台空扫耗电。
    DisposableEffect(context, granted) {
        if (!granted) return@DisposableEffect onDispose {}
        val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
        val activityLifecycle = (context as? androidx.lifecycle.LifecycleOwner)?.lifecycle
        var debounceJob: kotlinx.coroutines.Job? = null
        var dirtyWhilePaused = false
        fun scheduleExternalScan() {
            debounceJob?.cancel()
            debounceJob = scope.launch {
                kotlinx.coroutines.delay(900L)
                if (activityLifecycle == null || activityLifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) {
                    externalScanTick++
                } else {
                    dirtyWhilePaused = true
                }
            }
        }
        val lifecycleObserver = object : androidx.lifecycle.LifecycleEventObserver {
            override fun onStateChanged(source: androidx.lifecycle.LifecycleOwner, event: androidx.lifecycle.Lifecycle.Event) {
                if (event == androidx.lifecycle.Lifecycle.Event.ON_START && dirtyWhilePaused) {
                    dirtyWhilePaused = false
                    scheduleExternalScan()
                }
            }
        }
        activityLifecycle?.addObserver(lifecycleObserver)
        val observer = object : android.database.ContentObserver(mainHandler) {
            override fun onChange(selfChange: Boolean) {
                scheduleExternalScan()
            }

            override fun onChange(selfChange: Boolean, uri: android.net.Uri?) {
                scheduleExternalScan()
            }
        }
        val watchUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            android.provider.MediaStore.Audio.Media.getContentUri(android.provider.MediaStore.VOLUME_EXTERNAL)
        } else {
            android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }
        context.contentResolver.registerContentObserver(watchUri, true, observer)
        onDispose {
            debounceJob?.cancel()
            context.contentResolver.unregisterContentObserver(observer)
            activityLifecycle?.removeObserver(lifecycleObserver)
        }
    }

    // 第 6.2 口本地音频删除：Android 11+ 一律走 MediaStore.createDeleteRequest 系统确认弹窗，应用绝不静默删文件
    var pendingDeleteTracks by remember { mutableStateOf<List<Track>>(emptyList()) }
    val systemDeleteLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        val deleted = pendingDeleteTracks
        pendingDeleteTracks = emptyList()
        if (deleted.isEmpty()) return@rememberLauncherForActivityResult
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            val ids = deleted.map { it.id }.toSet()
            tracks = tracks.filterNot { it.id in ids }
            folders = MediaStoreScanner.foldersOf(tracks.filter { it.id > 0L })
            scanTick++
            android.widget.Toast.makeText(
                context,
                "已删除 ${deleted.size} 个音频文件",
                android.widget.Toast.LENGTH_SHORT,
            ).show()
        } else {
            android.widget.Toast.makeText(
                context,
                "未删除文件（已取消或系统未授权）",
                android.widget.Toast.LENGTH_SHORT,
            ).show()
        }
    }

    // ════════════════════════════════════════════════════════════════
    // ④ 曲库扫描调度、文件删除确认与元数据回填准备
    // ════════════════════════════════════════════════════════════════
    fun requestDeleteLocalTracks(list: List<Track>) {
        val targets = list
            .filter { com.re.music.data.track.MediaTrackDeleter.isDeletableLocalTrack(it) }
            .distinctBy { it.id }
        if (targets.isEmpty()) return
        // MediaStore.createDeleteRequest 要求 API 30（R）+；API 29 走下方兼容分支，不能卡在 Q 判空死路
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val sender = com.re.music.data.track.MediaTrackDeleter.createSystemDeleteSender(context, targets)
            if (sender == null) {
                android.widget.Toast.makeText(context, "无法调起系统删除授权", android.widget.Toast.LENGTH_SHORT).show()
                return
            }
            pendingDeleteTracks = targets
            systemDeleteLauncher.launch(
                androidx.activity.result.IntentSenderRequest.Builder(sender).build(),
            )
        } else {
            scope.launch {
                val okIds = com.re.music.data.track.MediaTrackDeleter.directDeleteLegacy(context, targets)
                withContext(Dispatchers.Main) {
                    if (okIds.isNotEmpty()) {
                        tracks = tracks.filterNot { it.id in okIds }
                        folders = MediaStoreScanner.foldersOf(tracks.filter { it.id > 0L })
                    }
                    scanTick++
                    val ok = okIds.size
                    android.widget.Toast.makeText(
                        context,
                        if (ok == targets.size) "已删除 $ok 个音频文件" else "已删除 $ok / ${targets.size} 个文件（部分被系统权限拦截）",
                        android.widget.Toast.LENGTH_SHORT,
                    ).show()
                }
            }
        }
    }

    LaunchedEffect(granted, scanTick, externalScanTick) {
        if (!granted) {
            // 没授权时点扫描行不会真的扫，别让「转圈 + 待 toast」状态残留到下次
            rescanRequested = false
            return@LaunchedEffect
        }
        // scanMutex 保证扫描不并发重入；新触发取消旧协程时，旧协程在批次边界让位并释放锁与 scanning，
        // 不会在两个协程里交叉覆盖 tracks 和缓存文件。
        scanMutex.withLock {
            try {
                // 每次扫描都重新读一遍规则：用户在「扫描规则」页改动后只需要 scanTick++。
                val rules = MediaStoreScanner.Rules(
                    minDurationMs = settings.minDurationSec * 1000L,
                    excludedFolders = settings.excludedFolders,
                )
                // 先拿上次持久化缓存垫上，大曲库冷启动不白屏
                if (tracks.isEmpty()) {
                    val cached = MediaStoreScanner.loadCache(context, rules)
                    if (cached.isNotEmpty()) {
                        tracks = TrackOverrideStore.applyAll(context, cached + UnlockRepository.listUnlocked(context))
                        folders = MediaStoreScanner.foldersOf(cached)
                    }
                }
                val manual = rescanRequested
                scanning = true
                val unlockedTracks = UnlockRepository.listUnlocked(context)
                val isInitialScan = metaMatchTick == 0
                val result = MediaStoreScanner.scanTwoStage(
                    context = context,
                    rules = rules,
                    previous = tracks,
                    forceFull = manual,
                    onQuickList = { quick ->
                        withContext(Dispatchers.Main) {
                            tracks = TrackOverrideStore.applyAll(context, quick + unlockedTracks)
                            folders = MediaStoreScanner.foldersOf(quick)
                        }
                    },
                    onEnrichBatch = { batch ->
                        withContext(Dispatchers.Main) {
                            val withOverrides = TrackOverrideStore.applyAll(context, batch)
                            // 部分批次是对已上屏曲目补 ReplayGain/验密文头，不新增 id 也必须原位合并刷新 UI；
                            // mergeTrackBatch 只原位替换批内 id、不误删未列出曲目，内容无变化时返回原引用。
                            val merged = com.re.music.data.library.mergeTrackBatch(tracks, withOverrides)
                            if (merged !== tracks) tracks = merged
                            withOverrides.forEach { player.applyTrackMeta(it) }
                        }
                    },
                )
                tracks = TrackOverrideStore.applyAll(context, result.tracks + unlockedTracks)
                folders = MediaStoreScanner.foldersOf(result.tracks)
                skippedEncrypted = MediaStoreScanner.lastSkippedEncrypted
                com.re.music.data.util.DiagLog.event(
                    "scan",
                    "两阶段扫描：快扫 ${result.quickMs}ms（复用 ${result.reusedCount}）+ 富化 ${result.enrichMs}ms" +
                        "（富化 ${result.enrichedCount}，+${result.delta.addedCount} ~${result.delta.modifiedCount} -${result.delta.deletedCount}）",
                )
                // 只有首轮或确有新增/修改曲目才触发联网封面/歌词匹配，纯删歌不再白白联网
                if (com.re.music.data.library.shouldRunMetaMatchAfterScan(result.delta, isInitialScan)) {
                    metaMatchTick++
                }
                if (rescanRequested) {
                    rescanRequested = false
                    android.widget.Toast.makeText(
                        context,
                        "曲库扫描完成 · ${result.tracks.size} 首 · ${folders.size} 个目录",
                        android.widget.Toast.LENGTH_SHORT,
                    ).show()
                }
            } finally {
                scanning = false
            }
        }
    }

    // ---- 本地曲目联网元数据匹配（封面 + 歌词）----
    // 匹配结果只改展示字段，通过这个函数把最新 Track 同步到曲库列表、播放队列和当前播放页。
    //
    // 批量版是主路径：一次 `tracks.map{}` 重建就能吃下整批补丁。
    // 逐首版只是它的单元素特例，留给「歌词页现匹配现取」那种确实只有一首的场景。
    // ════════════════════════════════════════════════════════════════
    // ⑤ 元数据覆盖应用、本地联网封面匹配与下载完成刷新
    // ════════════════════════════════════════════════════════════════
    fun applyMetaBatch(patch: Map<Long, com.re.music.data.Track>) {
        if (patch.isEmpty()) return
        tracks = tracks.map { patch[it.id] ?: it }
        patch.values.forEach { player.applyTrackMeta(it) }
        val route = pushRoute
        if (route is PushRoute.TrackPage) {
            val now = patch[route.track.id]
            if (now != null) pushRoute = route.copy(track = now)
        }
    }
    fun applyMeta(updated: com.re.music.data.Track) = applyMetaBatch(mapOf(updated.id to updated))

    fun merged(track: com.re.music.data.Track, m: LocalMatcher.Match): com.re.music.data.Track = track.copy(
        onlineId = m.onlineId,
        onlineSource = m.onlineSource,
        onlineExtra = m.onlineExtra,
        matchedCoverUrl = m.coverUrl,
        matchedAlbum = m.album,
        metaMatched = true,
    )

    // 每次扫描/冷启动走一轮：先同步回填已缓存的匹配（读盘、无网络），再后台限流补未匹配的。
    LaunchedEffect(metaMatchTick) {
        if (tracks.isEmpty()) return@LaunchedEffect
        // 1) 已落盘的匹配直接回填，封面/歌词立即可用。
        //
        // 这里刻意**先攒后写**：原来在循环里逐首调 applyMeta，而 applyMeta 每次都会
        // `tracks.map{}` 重建整张列表 —— 5000 首的库、上千首待回填时就是上千次全表拷贝，
        // 全在组合线程上做，冷启动会明显卡住。
        // 整批在 IO 里查：LocalMatcher.cachedAll 一次性读盘并完成整批 key 归一化/查表，
        // 避免逐首 cached() 的主线程↔IO 往返（5000 首库冷启动能省下数千次切换）。
        val patch = withContext(Dispatchers.IO) {
            val pending = tracks.filter { it.onlineId.isBlank() }
            val cached = LocalMatcher.cachedAll(context, pending)
            if (cached.isEmpty()) {
                emptyMap<Long, com.re.music.data.Track>()
            } else {
                val out = HashMap<Long, com.re.music.data.Track>(cached.size)
                for (t in pending) {
                    val m = cached[t.id] ?: continue
                    out[t.id] = merged(t, m)
                }
                out
            }
        }
        if (patch.isNotEmpty()) applyMetaBatch(patch)
        // 2) 未匹配的后台回填（v1.0.64）：
        //    - 跳过仍在负缓存 TTL 内/已试满 3 次的曲目，避免整库空转；
        //    - 优先当前正在播放的曲目；
        //    - 最多尝试 40 次（成功/失败都计数），每次间隔 150ms，并发 2 路，
        //      成功后攒够一批再提交，减少组合线程整表拷贝次数。
        withContext(Dispatchers.IO) {
            val candidates = LocalMatcher.backfillCandidates(
                context = context,
                tracks = tracks,
                prioritizeId = player.current?.id,
                limit = 60,
            )
            val cursor = java.util.concurrent.atomic.AtomicInteger(0)
            val attempted = java.util.concurrent.atomic.AtomicInteger(0)
            val results = java.util.concurrent.ConcurrentHashMap<Long, com.re.music.data.Track>()
            val flushLock = kotlinx.coroutines.sync.Mutex()
            suspend fun flushPending() {
                val batch = flushLock.withLock {
                    if (results.size < META_COMMIT_BATCH) return@withLock null
                    val copy = results.toMap()
                    results.clear()
                    copy
                } ?: return
                withContext(Dispatchers.Main) { applyMetaBatch(batch) }
            }
            coroutineScope {
                repeat(2) {
                    launch {
                        while (isActive) {
                            val index = cursor.getAndIncrement()
                            if (index >= candidates.size) break
                            val attemptNo = attempted.getAndIncrement()
                            if (attemptNo >= 40) break
                            val t = candidates[index]
                            val m = runCatching { LocalMatcher.match(context, t) }.getOrNull()
                            if (m != null) {
                                results[t.id] = merged(t, m)
                                flushPending()
                            }
                            delay(150)
                        }
                    }
                }
            }
            if (results.isNotEmpty()) {
                val batch = results.toMap()
                results.clear()
                withContext(Dispatchers.Main) { applyMetaBatch(batch) }
            }
            // 批量匹配结束：把 debounce 挂着的匹配结果立即落盘，再回写曲库缓存
            LocalMatcher.flush(context)
            val local = tracks.filter { it.uri.startsWith("content://media") }
            if (local.isNotEmpty()) MediaStoreScanner.saveCache(context, local)
        }
    }

    // 下完一首就重扫一次，新文件才会出现在曲库里
    LaunchedEffect(DownloadManager.completedCount) {
        if (DownloadManager.completedCount > 0) scanTick++
    }

    // 睡眠定时到点由 PlaybackService 暂停并清状态；这里只保留上面基于截止时间戳的状态同步。

    // 首次进入就弹授权，别让用户面对一个空页面不知道点哪
    LaunchedEffect(Unit) {
        if (!granted) {
            launcher.launch(requestedPermissions)
        }
    }

    // 扫描出曲目后，把上次播放的位置摆回来（不自动播，避免一开 App 就外放）。
    // key 必须是「曲库是否就绪」而不是整个 tracks：元数据匹配回填会不停换掉列表引用，
    // 用 tracks 当 key 会导致后台每次回填都重跑一次 restore → setMediaItems + prepare，
    // 正在播的歌被反复重置成「已暂停、回到上次进度」，也就是"一开播就自动暂停"。
    var restoredOnce by remember { mutableStateOf(false) }
    LaunchedEffect(tracks.isNotEmpty()) {
        if (restoredOnce || tracks.isEmpty()) return@LaunchedEffect
        restoredOnce = true
        // 不能再用 `savedId > 0`：解锁曲目的 id 是负数，那样等于解锁的曲子永远不恢复断点。
        // 直接拿 id 去曲库里找，找不到（在线曲目不在曲库里）自然就跳过。
        val index = tracks.indexOfFirst { it.id == settings.lastTrackId }
        if (index >= 0) {
            player.restore(tracks, index, settings.lastPositionMs)
        }
    }

    /** 破局部声明前向引用：预取 loader 通过这个引用调用后面声明的 [loadLyricsFor]。 */
    var loadLyricsImpl: suspend (Track) -> List<LyricLine> = { emptyList() }

    // v1.0.87：队列后 3 首歌词预取（内存 LRU，最多 2 路并发）
    val lyricsPreload = remember {
        LyricsPreloadManager(scope = scope, loader = { track -> loadLyricsImpl(track) })
    }
    val wordUpgradeInFlight = remember { mutableSetOf<Long>() }

    /** 本地歌曲跨源逐字/手动换源的独立缓存槽（前缀隔离，不会与真实酷狗歌曲撞 key）。 */
    fun localWordCacheSong(track: Track) = OnlineSong(
        source = Source.KUGOU,
        id = "local_word_v1_${track.id}",
        title = track.title,
        artist = track.artist,
        album = track.album,
        durationMs = track.durationMs,
    )

    /** 在线歌曲对应的 OnlineSong（本地歌曲返回 null）。 */
    fun onlineSongOf(track: Track): OnlineSong? {
        if (track.onlineId.isBlank()) return null
        return OnlineSong(
            source = runCatching { Source.valueOf(track.onlineSource) }.getOrDefault(Source.NETEASE),
            id = track.onlineId,
            title = track.title,
            artist = track.artist,
            album = track.album,
            durationMs = track.durationMs,
            extra = track.onlineExtra,
            mediaMid = track.onlineMediaMid,
        )
    }

    /**
     * v1.0.121：后台跨源严匹配补齐逐字歌词（酷狗 KRC / 网易 YRC）。
     * 命中后写 v2 缓存（checkedWord=true）、刷新预取缓存；若用户正看这首歌且未手动换源，就地升级为逐字歌词。
     */
    fun launchWordLyricUpgrade(
        track: Track,
        cacheTarget: OnlineSong,
        baseLines: List<LyricLine>,
        baseLabel: String,
    ) {
        if (!com.re.music.data.lyrics.LyricWordColoringPrefs.crossSourceEnabled) return
        if (!wordUpgradeInFlight.add(track.id)) return
        val preferKugou = com.re.music.data.lyrics.LyricWordColoringPrefs.preferKugouFirst
        scope.launch {
            try {
                val hit = OnlineSearch.findWordLyricsAcrossSources(
                    track.title, track.artist, track.durationMs, preferKugou,
                )
                if (hit != null) {
                    val wordLines = hit.first
                    val wSource = hit.second
                    OnlineSearch.storeLyricEntry(cacheTarget, wordLines, checkedWord = true, originLabel = wSource.label)
                    lyricsPreload.put(track.id, wordLines)
                    val curId = (pushRoute as? PushRoute.TrackPage)?.track?.id
                    if (curId == track.id && manualLyric?.first != track.id) {
                        lyrics = wordLines
                        com.re.music.data.lyrics.LyricOriginTracker.publish(wordLines, wSource.label, isWord = true)
                        android.widget.Toast.makeText(
                            context, "已补齐逐字歌词（${wSource.label}）", android.widget.Toast.LENGTH_SHORT,
                        ).show()
                    }
                } else {
                    OnlineSearch.storeLyricEntry(cacheTarget, baseLines, checkedWord = true, originLabel = baseLabel)
                }
            } finally {
                wordUpgradeInFlight.remove(track.id)
            }
        }
    }

    /**
     * 取某首歌的歌词（v1.0.121 重构）：
     * 本地自带/在线本源歌词先出，普通 LRC 后台严匹配跨源补逐字；手动换源持久化（标签带「（手动）」后缀）。
     */
    suspend fun loadLyricsFor(track: Track, force: Boolean): List<LyricLine> {
        val lyricOverride = com.re.music.data.track.TrackOverrideStore.lyricFor(context, track.id)
        if (lyricOverride.isNotBlank()) {
            val custom = LyricsLoader.parseText(lyricOverride)
            if (custom.isNotEmpty()) {
                com.re.music.data.lyrics.LyricOriginTracker.publish(
                    custom, "自定义歌词", isWord = WordLyricMatchModel.hasUsableWordTiming(custom),
                )
                return custom
            }
        }
        val song = onlineSongOf(track)
        val cacheTarget = song ?: localWordCacheSong(track)
        if (force) OnlineSearch.clearLyrics(cacheTarget)
        val cachedEntry = if (!force) OnlineSearch.cachedLyricEntry(cacheTarget) else null

        // 手动换源结果（跨重启保留）最优先
        if (cachedEntry != null && cachedEntry.checkedWord && cachedEntry.lines.isNotEmpty() &&
            cachedEntry.originLabel.endsWith("（手动）")
        ) {
            com.re.music.data.lyrics.LyricOriginTracker.publish(cachedEntry.lines, cachedEntry.originLabel, isWord = WordLyricMatchModel.hasUsableWordTiming(cachedEntry.lines))
            return cachedEntry.lines
        }

        if (song != null) {
            if (cachedEntry != null && cachedEntry.lines.isNotEmpty()) {
                val w = WordLyricMatchModel.hasUsableWordTiming(cachedEntry.lines)
                val label = cachedEntry.originLabel.ifBlank { song.source.label }
                com.re.music.data.lyrics.LyricOriginTracker.publish(cachedEntry.lines, label, isWord = w)
                if (!w && !cachedEntry.checkedWord) {
                    launchWordLyricUpgrade(track, cacheTarget, cachedEntry.lines, label)
                }
                return cachedEntry.lines
            }
            val own = OnlineSearch.fetchOwnLyrics(song)
            if (own.isNotEmpty()) {
                val w = WordLyricMatchModel.hasUsableWordTiming(own)
                com.re.music.data.lyrics.LyricOriginTracker.publish(own, song.source.label, isWord = w)
                if (w) {
                    OnlineSearch.storeLyricEntry(song, own, checkedWord = true, originLabel = song.source.label)
                } else {
                    OnlineSearch.storeLyricEntry(song, own, checkedWord = false, originLabel = song.source.label)
                    launchWordLyricUpgrade(track, song, own, song.source.label)
                }
                return own
            }
        } else {
            if (cachedEntry != null && cachedEntry.lines.isNotEmpty() && WordLyricMatchModel.hasUsableWordTiming(cachedEntry.lines)) {
                val label = cachedEntry.originLabel.ifBlank { "酷狗音乐" }
                com.re.music.data.lyrics.LyricOriginTracker.publish(cachedEntry.lines, label, isWord = true)
                return cachedEntry.lines
            }
            val localLrc = if (force) emptyList() else LyricsLoader.load(context, track.path, track.title, track.artist)
            if (localLrc.isNotEmpty()) {
                val w = WordLyricMatchModel.hasUsableWordTiming(localLrc)
                com.re.music.data.lyrics.LyricOriginTracker.publish(localLrc, "本地", isWord = w)
                if (!w && (cachedEntry == null || !cachedEntry.checkedWord)) {
                    launchWordLyricUpgrade(track, cacheTarget, localLrc, "本地")
                }
                return localLrc
            }
            if (force) {
                LocalMatcher.clearLyrics(context, track)
                LocalMatcher.clear(context, track)
            }
            if (!force) {
                val cached = LocalMatcher.cachedLyrics(context, track)
                if (cached.isNotEmpty()) {
                    val w = WordLyricMatchModel.hasUsableWordTiming(cached)
                    com.re.music.data.lyrics.LyricOriginTracker.publish(cached, "本地匹配", isWord = w)
                    if (!w && (cachedEntry == null || !cachedEntry.checkedWord)) {
                        launchWordLyricUpgrade(track, cacheTarget, cached, "本地匹配")
                    }
                    return cached
                }
            }
            val match = LocalMatcher.match(context, track)
            if (match != null) applyMeta(merged(track, match))
            val fetched = LocalMatcher.lyrics(context, track, match)
            if (fetched.isNotEmpty()) {
                val w = WordLyricMatchModel.hasUsableWordTiming(fetched)
                com.re.music.data.lyrics.LyricOriginTracker.publish(fetched, "本地匹配", isWord = w)
                if (!w) launchWordLyricUpgrade(track, cacheTarget, fetched, "本地匹配")
                return fetched
            }
        }

        // 本源/本地均无词：先跨源严匹配逐字，找不到再走原有跨源普通 LRC 兜底
        OnlineSearch.findWordLyricsAcrossSources(
            track.title, track.artist, track.durationMs, com.re.music.data.lyrics.LyricWordColoringPrefs.preferKugouFirst,
        )?.let { (wordLines, wSource) ->
            OnlineSearch.storeLyricEntry(cacheTarget, wordLines, checkedWord = true, originLabel = wSource.label)
            com.re.music.data.lyrics.LyricOriginTracker.publish(wordLines, wSource.label, isWord = true)
            return wordLines
        }
        val fallback = if (song != null) {
            OnlineSearch.lyrics(song, force = false)
        } else {
            LyricsLoader.load(context, track.path, track.title, track.artist)
        }
        if (fallback.isNotEmpty()) {
            OnlineSearch.storeLyricEntry(cacheTarget, fallback, checkedWord = true, originLabel = "跨源匹配")
        }
        com.re.music.data.lyrics.LyricOriginTracker.publish(fallback, "跨源匹配", isWord = WordLyricMatchModel.hasUsableWordTiming(fallback))
        return fallback
    }

    loadLyricsImpl = { track -> loadLyricsFor(track, false) }



    // ════════════════════════════════════════════════════════════════
    // ⑥ 歌词获取、换源与播放队列歌词同步
    // ════════════════════════════════════════════════════════════════
    fun refreshTrackLyrics(track: Track) {
        scope.launch {
            if (manualLyric?.first == track.id) manualLyric = null
            val routeId = (pushRoute as? PushRoute.TrackPage)?.track?.id
            if (routeId == track.id) {
                lyricsLoading = true
                lyricsFailedFor = null
            }
            val lines = runCatching { loadLyricsFor(track, true) }.getOrDefault(emptyList())
            if (lines.isNotEmpty()) {
                lyricsPreload.put(track.id, lines)
            } else {
                lyricsPreload.remove(track.id)
            }
            if (routeId == track.id) {
                lyrics = lines
                lyricsLoading = false
                lyricsFailedFor = if (lines.isEmpty()) track.id else null
            }
            android.widget.Toast.makeText(
                context,
                if (lines.isEmpty()) "没有找到歌词" else "歌词已重新获取",
                android.widget.Toast.LENGTH_SHORT,
            ).show()
        }
    }

    fun changeTrackLyricSource(track: Track, source: Source) {
        scope.launch {
            android.widget.Toast.makeText(
                context,
                "正在从${source.label}获取歌词…",
                android.widget.Toast.LENGTH_SHORT,
            ).show()
            val lines = withContext(Dispatchers.IO) {
                runCatching {
                    OnlineSearch.lyricsBySource(track.title, track.artist, track.durationMs, source)
                }.getOrDefault(emptyList())
            }
            if (lines.isEmpty()) {
                android.widget.Toast.makeText(
                    context,
                    "${source.label}未找到歌词",
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
                return@launch
            }
            manualLyric = track.id to lines
            val label = "${source.label}（手动）"
            lyricsPreload.put(track.id, lines)
            val persistTarget = onlineSongOf(track) ?: localWordCacheSong(track)
            OnlineSearch.storeLyricEntry(persistTarget, lines, checkedWord = true, originLabel = label)
            val routeId = (pushRoute as? PushRoute.TrackPage)?.track?.id
            if (routeId == track.id) {
                lyrics = lines
                com.re.music.data.lyrics.LyricOriginTracker.publish(lines, label, isWord = WordLyricMatchModel.hasUsableWordTiming(lines))
                lyricsLoading = false
                lyricsFailedFor = null
            }
            android.widget.Toast.makeText(
                context,
                "已切换到${source.label}歌词",
                android.widget.Toast.LENGTH_SHORT,
            ).show()
        }
    }

    // 队列/当前曲变化时预取后 3 首；离开播放页不取消，切歌时由管理器内部取消旧任务
    LaunchedEffect(player.current?.id, player.queue) {
        lyricsPreload.onCurrentChanged(player.queue, player.currentIndex)
    }
    DisposableEffect(Unit) {
        onDispose { lyricsPreload.cancel() }
    }

    // 播放页显示的曲目变了就换歌词：
    // 在线曲目走源接口；本地曲目先读同名 .lrc / 内嵌歌词，没有则用联网匹配到的歌词。
    // key 用曲目 id（不是整个 pushRoute）：匹配回填会重建 pushRoute，但同一首不该重复取词。
    // v1.0.87：先查预取缓存，未命中进入加载态；网络恢复时对失败曲目自动重试一轮。
    val lyricTrackId = (pushRoute as? PushRoute.TrackPage)?.track?.id ?: -1L
    var lastNetworkTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(lyricTrackId, metaMatchTick, networkTick) {
        val networkRetry = networkTick != lastNetworkTick
        lastNetworkTick = networkTick
        val route = pushRoute
        if (route !is PushRoute.TrackPage) {
            com.re.music.data.lyrics.LyricOriginTracker.clear()
            lyrics = emptyList()
            lyricsLoading = false
            lyricsFailedFor = null
            return@LaunchedEffect
        }
        // 用曲库里的最新副本：匹配回填后 onlineId/封面可能刚写入，route.track 还是旧的
        val track = tracks.firstOrNull { it.id == route.track.id } ?: route.track
        // 只有当前曲上一次确实没取到词，才因为网络恢复而重试
        if (networkRetry && lyricsFailedFor != track.id) return@LaunchedEffect
        val manual = manualLyric
        if (manual != null && manual.first == track.id) {
            lyrics = manual.second
            lyricsLoading = false
            lyricsFailedFor = null
            return@LaunchedEffect
        }
        val preloaded = lyricsPreload.cached(track.id)
        if (preloaded != null && preloaded.isNotEmpty()) {
            lyrics = preloaded
            val pw = WordLyricMatchModel.hasUsableWordTiming(preloaded)
            com.re.music.data.lyrics.LyricOriginTracker.publish(preloaded, if (pw) "逐字源" else "缓存", isWord = pw)
            lyricsLoading = false
            lyricsFailedFor = null
            return@LaunchedEffect
        }
        lyrics = emptyList()
        lyricsLoading = true
        lyricsFailedFor = null
        val lines = runCatching { loadLyricsFor(track, false) }.getOrDefault(emptyList())
        // 异步回来时用户可能已经切歌：只在还是同一首时回写，防串词
        val stillCurrent = (pushRoute as? PushRoute.TrackPage)?.track?.id == track.id
        if (!stillCurrent) return@LaunchedEffect
        lyrics = lines
        lyricsLoading = false
        if (lines.isNotEmpty()) {
            lyricsPreload.put(track.id, lines)
            lyricsFailedFor = null
        } else {
            lyricsFailedFor = track.id
        }
    }

    // 设置页要显示版本号，直接从安装包读，避免两处手写不一致
    val versionName = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "unknown"
    }

    // 顶栏自己持有大标题，所以内容从大标题区下方开始
    val pagePadding = PaddingValues(
        start = 0.dp,
        top = statusTop + TopBarMetrics.collapsedHeight + TopBarMetrics.largeTitleArea + 8.dp,
        bottom = if (isWide) {
            navBottom + 8.dp + MiniPlayerHeight + 12.dp
        } else {
            navBottom + 8.dp + GlassBarMetrics.height + 8.dp + MiniPlayerHeight + 12.dp
        },
    )

    // ════════════════════════════════════════════════════════════════
    // ⑦ 页面主体 Scaffold 与二级页路由 when（分支顺序与 PushRoute 声明一致）
    // ════════════════════════════════════════════════════════════════
    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(colors.background),
        ) {
            // 下层内容（v1.0.141 卡片缩放展开过渡）：
            // 程序化进出二级页时，根内容轻微缩小后退（1 → 0.96），让顶层新页像一张卡片从中心放大盖上来；
            // 返回时顶层收回，根内容同步放大回 1。播放页 sheet 与预测性返回手势仍保持根内容不动，
            // 避免和跟手卡片的两套缩放叠加（此前用户反馈「下面也跟着缩放」的根因就是手势期也参与了缩放）。
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val recede = when {
                            gestureCommitting || gestureProgress >= 0f -> 0f
                            pushRoute != null && pushRoute !is PushRoute.TrackPage ->
                                pushProgress.value.coerceIn(0f, 1f)
                            else -> 0f
                        }
                        val s = 1f - 0.04f * recede
                        scaleX = s
                        scaleY = s
                        translationX = 0f
                    },
            ) {
            Row(Modifier.fillMaxSize()) {
                if (isWide) {
                    NavigationRail {
                        items.forEachIndexed { index, item ->
                            NavigationRailItem(
                                selected = selected == index,
                                onClick = {
                                    goToTab(index)
                                },
                                icon = item.icon.toImageVector(),
                                label = item.label,
                            )
                        }
                    }
                }

                // 没设壁纸时保持 v0.15.63 的原样：采样层挂在 pager 上。
                // 设了壁纸就整条玻璃链路停用（backdrop 直接为 null），
                // 采样层也就不再往壁纸所在的子树挂——这是闪退的主嫌疑点。
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                ) {
                    // 主页壁纸垫在 pager 下面：三页共用一张，模糊/遮罩强度可调
                    if (wallpaperOn) {
                        HomeWallpaper(
                            path = ThemePrefs.wallpaperPathValue,
                            blurDp = ThemePrefs.wallpaperBlurValue,
                            scrim = ThemePrefs.wallpaperScrimValue,
                            dark = isInDarkTheme(),
                        )
                    }
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier
                            .fillMaxSize()
                            .then(
                                if (!wallpaperOn && backdrop != null) {
                                    Modifier.layerBackdrop(backdrop)
                                } else {
                                    Modifier
                                },
                            ),
                        beyondViewportPageCount = 2,
                        pageSpacing = 0.dp,
                        key = { it },
                        flingBehavior = PagerDefaults.flingBehavior(
                            state = pagerState,
                            snapAnimationSpec = pageSpring,
                        ),
                    ) { page ->
                        // 平板内容最大宽限制：三张根页面统一收进居中 720dp 内容列
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.TopCenter,
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .widthIn(max = AdaptiveLayout.ContentMaxWidth)
                                    .fillMaxWidth(),
                            ) {
                        when (page) {
                            0 -> LibraryPage(
                                tracks = tracks,
                                listState = listStates[0],
                                contentPadding = pagePadding,
                                isScanning = scanning,
                                onRequestPermission = { launcher.launch(requestedPermissions) },
                                onOpenDiscover = { goToTab(1) },
                                onOpenListeningStats = { openPush(PushRoute.ListeningStats) },
                                onOpenAllMusic = { openPush(PushRoute.AllSongs) },
                                recent = recentTracks,
                                mostPlayed = mostPlayedStats,
                                weekStats = weekStats,
                                favoriteIds = favoriteIds,
                                recentLocalIds = recentLocalIds,
                                recentTopTracks = recentTopStats,
                                allTimeTopTracks = allTimeTopStats,
                                lastPlayedDays = lastPlayedDays,
                                onTrackLongPress = {
                                    // 在线最近条目只有快照、没有本地文件，长按菜单里的本地播放/队列动作会走错分支
                                    val onlineOnly = it.onlineId.isNotBlank() &&
                                        it.onlineSource.isNotBlank() &&
                                        it.path.isBlank() &&
                                        it.uri.isBlank()
                                    if (onlineOnly) {
                                        android.widget.Toast.makeText(
                                            context,
                                            "网络歌曲：点击封面会重新解析播放",
                                            android.widget.Toast.LENGTH_SHORT,
                                        ).show()
                                    } else {
                                        sheetTrack = it
                                        sheetVisible = true
                                    }
                                },
                                onTrackOpen = {
                                    val onlineOnly = it.onlineId.isNotBlank() &&
                                        it.onlineSource.isNotBlank() &&
                                        it.path.isBlank() &&
                                        it.uri.isBlank()
                                    if (onlineOnly) {
                                        OnlineFavorite.fromTrack(it)?.let(openOnlineFavorite)
                                    } else {
                                        val index = tracks.indexOf(it)
                                        player.playAll(tracks, if (index >= 0) index else 0)
                                        openPush(PushRoute.TrackPage(it))
                                    }
                                },
                            )
                            1 -> DiscoverTab(
                                listState = listStates[1],
                                contentPadding = pagePadding,
                                onOpenCharts = { openPush(PushRoute.Charts) },
                                onOpenAccounts = { openPush(PushRoute.Accounts) },
                                onOpenOnlinePlaylist = { source, id ->
                                    openPush(PushRoute.OnlinePlaylist(source, id))
                                },
                                onPlayTracks = { list, index -> player.playAll(list, index) },
                                onAppendQueue = { player.appendToQueue(it) },
                                onPrependQueue = player::prependAll,
                                nowPlaying = player.current,
                            )
                            else -> MyPage(
                                listState = listStates[2],
                                contentPadding = pagePadding,
                                accountSummary = accountSummary,
                                accountAvatarUrl = accountAvatarUrl,
                                trackCount = tracks.size,
                                totalDurationMs = remember(tracks) { tracks.sumOf { it.durationMs } },
                                folderCount = folders.size,
                                localFavorites = favoriteTracks,
                                onlineFavorites = onlineFavorites,
                                playlists = myPlaylists,
                                downloadActive = com.re.music.data.download.DownloadManager.jobs.count {
                                    it.state == com.re.music.data.download.DownloadManager.State.QUEUED ||
                                        it.state == com.re.music.data.download.DownloadManager.State.RUNNING
                                },
                                downloadDone = com.re.music.data.download.DownloadManager.jobs.count {
                                    it.state == com.re.music.data.download.DownloadManager.State.DONE
                                },
                                actions = MyPageCallbacks(
                                    onOpenAccounts = { openPush(PushRoute.Accounts) },
                                    onOpenAllMusic = { openPush(PushRoute.AllSongs) },
                                    onOpenDuplicates = { openPush(PushRoute.Duplicates) },
                                    onOpenTaxonomy = { openPush(PushRoute.LibraryTaxonomy) },
                                    onOpenFolders = { openPush(PushRoute.Folders) },
                                    onOpenFavoritesTab = { openPush(PushRoute.Favorites(it)) },
                                    onOpenMyPlaylistsTab = { openPush(PushRoute.MyPlaylists(it)) },
                                    onOpenLocalPlaylists = { openPush(PushRoute.LocalPlaylists) },
                                    // v1.0.151：直达「发现」push 页首屏的「导入歌单」卡，返回直接回「我的」，且 pushVisible 变化自动刷新歌单快照
                                    onOpenImportPlaylist = { openPush(PushRoute.Discover) },
                                    onOpenFavoriteTrack = { track ->
                                        val index = tracks.indexOfFirst { it.id == track.id }
                                        player.playAll(tracks, if (index >= 0) index else 0)
                                        openPush(PushRoute.TrackPage(track))
                                    },
                                    onOpenOnlineFavorite = openOnlineFavorite,
                                    onOpenPlaylist = { source, id ->
                                        openPush(PushRoute.OnlinePlaylist(source, id))
                                    },
                                    onOpenDownloads = { openPush(PushRoute.Downloads) },
                                    onPlayAll = {
                                        if (tracks.isNotEmpty()) {
                                            player.playAll(tracks, 0)
                                            openPush(PushRoute.TrackPage(tracks.first()))
                                        }
                                    },
                                    onShuffleAll = {
                                        if (tracks.isNotEmpty()) {
                                            val shuffled = tracks.shuffled()
                                            player.playAll(shuffled, 0)
                                            openPush(PushRoute.TrackPage(shuffled.first()))
                                        }
                                    },
                                ),
                            )
                        }
                            }
                        }
                    }

                    GlassTopBar(
                        title = items[selected].label,
                        collapse = { collapse.value },
                        bandAlpha = { bandRamp.value },
                        backdrop = backdrop,
                        modifier = Modifier.align(Alignment.TopCenter),
                        // 顶栏在去掉 NavigationRail 后的 pager 区域内：背景玻璃带保持铺满，
                        // 只把大/小标题和右侧操作对齐到居中的内容列。
                        contentStartInset = contentSideOffset,
                        contentEndInset = contentSideOffset,
                        actions = {
                            // 曲库页与发现页右上角统一放搜索；「我的」右上角进设置。
                            when (selected) {
                                0, 1 -> IconButton(
                                    onClick = { openSearch(topSearchRect.takeIf { it.width > 0f && it.height > 0f }) },
                                    modifier = Modifier.onGloballyPositioned { topSearchRect = it.boundsInRoot() },
                                ) {
                                    Icon(
                                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Search),
                                        contentDescription = "搜索",
                                        modifier = Modifier.size(24.dp),
                                        tint = MiuixTheme.colorScheme.onBackground,
                                    )
                                }
                                2 -> IconButton(
                                    onClick = {
                                        settingsAnchor = topSettingsRect.takeIf { it.width > 0f && it.height > 0f }
                                        openPush(PushRoute.Settings)
                                    },
                                    modifier = Modifier.onGloballyPositioned { topSettingsRect = it.boundsInRoot() },
                                ) {
                                    Icon(
                                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Settings),
                                        contentDescription = "设置",
                                        modifier = Modifier.size(23.dp),
                                        tint = MiuixTheme.colorScheme.onBackground,
                                    )
                                }
                            }
                        },
                    )

                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .widthIn(max = AdaptiveLayout.ContentMaxWidth)
                            .fillMaxWidth()
                            // lab20：播放页升起时胶囊不再下沉/变透明——它就待在原位被 sheet 盖住，
                            // 之前那层"淡出 + 下移"正是"一大块慢慢透明挪走"的观感来源。
                            .padding(horizontal = 12.dp),
                    ) {
                        // v-1.0.56：胶囊宿主单独成一个 composable（PlayerDock，见 AppPlayerHosts.kt）。
                        // player.current / isPlaying / queue 的读取都关进它自己的重组作用域，暂停/切歌不再重组整份 AppShell。
                        CompositionLocalProvider(LocalPlayerCoverMorph provides coverMorphState) {
                        PlayerDock(
                            player = player,
                            tracks = tracks,
                            settings = settings,
                            favoriteTick = favoriteTick,
                            onFavoriteChanged = { favoriteTick++ },
                            backdrop = backdrop,
                            onOpen = {
                                val playing = player.current
                                if (playing != null && pushRoute !is PushRoute.TrackPage) {
                                    sheetDragging = false
                                    scope.launch {
                                        sheetProgress.snapTo(0f)
                                        openPush(PushRoute.TrackPage(playing))
                                        sheetProgress.animateTo(1f, playerSheetSpring)
                                    }
                                }
                            },
                            onOpenQueue = { queueOpen = true },
                            // lab19：上滑跟手——一开始竖向拖动就把播放页组合进来，进度由手指驱动
                            onExpandStart = {
                                val playing = player.current
                                if (playing != null && pushRoute !is PushRoute.TrackPage) {
                                    sheetFollow = 0f
                                    sheetDragging = true
                                    openPush(PushRoute.TrackPage(playing))
                                }
                            },
                            onExpandFraction = { f ->
                                if (sheetDragging && pushRoute is PushRoute.TrackPage) {
                                    sheetFollow = f.coerceIn(0f, 1f)
                                }
                            },
                            onExpandFinish = { f ->
                                if (sheetDragging && pushRoute is PushRoute.TrackPage) {
                                    val target = f.coerceIn(0f, 1f)
                                    sheetFollow = target
                                    scope.launch {
                                        // 先把手势值交给 Animatable，再撤掉 dragging，保证切换那一帧不跳
                                        sheetProgress.snapTo(target)
                                        sheetDragging = false
                                        if (target >= 0.35f) {
                                            sheetProgress.animateTo(1f, playerSheetSpring)
                                        } else {
                                            sheetProgress.animateTo(0f, playerSheetCloseTween)
                                            if (pushRoute is PushRoute.TrackPage) pushVisible = false
                                        }
                                    }
                                }
                            },
                            miniLyricEnabled = miniLyricOn,
                            lyricLoader = { target ->
                                lyricsPreload.cached(target.id) ?: runCatching { loadLyricsFor(target, false) }
                                    .getOrDefault(emptyList())
                                    .also { lines -> if (lines.isNotEmpty()) lyricsPreload.put(target.id, lines) }
                            },
                        )
                        }
                        Spacer(Modifier.height(8.dp))
                        if (!isWide) {
                            GlassNavBar(
                                items = items,
                                selectedIndex = selected,
                                onSelect = { index ->
                                    goToTab(index)
                                },
                                backdrop = backdrop,
                            )
                            Spacer(Modifier.height(navBottom + 8.dp))
                        } else {
                            Spacer(Modifier.height(navBottom + 8.dp))
                        }
                    }
                }
            }
            }

            // push 遮罩：下层压暗，压到 0.28 灰度；跟手/提交时随卡片推开程度一起淡出
            if (pushRoute != null) {
                val circularReveal = pushRoute is PushRoute.Search || pushRoute is PushRoute.Settings
                val scrimProgress = if (circularReveal) {
                    // 搜索/设置页的遮罩跟随圆形铺开/收回进度，而不是卡片推开进度
                    (if (gestureProgress >= 0f) 1f - gestureProgress else pushProgress.value * entryProgress.value)
                        .coerceIn(0f, 1f)
                } else when {
                    gestureCommitting -> (1f - gestureCommit).coerceIn(0f, 1f)
                    gestureProgress >= 0f -> 1f - backSpread(gestureProgress)
                    pushRoute is PushRoute.TrackPage -> if (sheetDragging) sheetFollow else sheetProgress.value
                    else -> pushProgress.value
                }
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.28f * scrimProgress)),
                )
            }

            // push 页本体：顶层从右侧滑入；返回时底层先放好目标页，避免中途露出曲库。
            // v1.0.135：栈内被盖住的页面按 key(route) 常驻不销毁（外层 alpha=0 隐藏），
            // 修复二级页再进一层返回后 remember 状态与 LazyListState 滚动位置被重置的问题。
            val pushLayers = buildList {
                addAll(pushStack)
                underRoute?.let { add(it) }
                pushRoute?.let { add(it) }
            }.distinct()
            pushLayers.forEach { route ->
                key(route) {
                val isTop = route == pushRoute
                val isVisibleLayer = isTop || route == underRoute
                CompositionLocalProvider(LocalPushLayerActive provides isVisibleLayer) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = if (isVisibleLayer) 1f else 0f }
                        .pointerInput(isVisibleLayer) {
                            if (!isVisibleLayer) {
                                awaitPointerEventScope {
                                    while (true) {
                                        val ev = awaitPointerEvent(PointerEventPass.Main)
                                        ev.changes.forEach { it.consume() }
                                    }
                                }
                            }
                        },
                ) {
                // 整屏高度（sheet 的位移基准）。offset 的 lambda 只有 Density 接收者、
                // 拿不到 size，所以这里先按窗口高度算好。
                val sheetTravelPx = with(LocalDensity.current) {
                    LocalConfiguration.current.screenHeightDp.dp.toPx()
                }
                val pageModifier = Modifier
                    .fillMaxSize()
                    // 挡「点穿」：push 栈里两层页面是兄弟节点，上层页面若在某个位置没有任何
                    // pointerInput（大标题、顶部留白、卡片间隙），Compose 命中测试会继续往下
                    // 找，直接命中下层页面的控件——点源中心的标题却弹出设置页的「播放倍速」
                    // 就是这么来的。这里给每层页面挂一个只观察 Final pass、从不消费的节点：
                    // 命中测试认到本层就停，不会去找下层兄弟；子节点的滚动/点击完全不受影响。
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent(PointerEventPass.Final)
                            }
                        }
                    }
                    .then(
                        if (isTop) {
                            Modifier
                                .graphicsLayer {
                                    val w = size.width
                                    val h = size.height
                                    val sign = if (gestureEdge == BackEventCompat.EDGE_RIGHT) -1f else 1f
                                    if (route is PushRoute.Search || route is PushRoute.Settings || route is PushRoute.TrackPage) {
                                        // 搜索/设置走内部圆形裁剪，播放页走胶囊容器展开，外层不做卡片缩放位移
                                        translationX = 0f
                                        translationY = 0f
                                        scaleX = 1f
                                        scaleY = 1f
                                        alpha = 1f
                                        shape = androidx.compose.ui.graphics.RectangleShape
                                        clip = false
                                    } else when {
                                        // ---- 松手提交：滑行到站 ----
                                        // scale 随进度继续缩，位移先接续松手位置、再 t² 加速滑出，
                                        // 淡出只占最后 35%，所以“缩小 + 滑出”全程可见。
                                        gestureCommitting -> {
                                            val t = gestureCommit.coerceIn(0f, 1f)
                                            // remain = 页面“剩余度”，松手值 → 0；FastOutExtraSlowIn 让它
                                            // 快启动、极慢收尾，缩小迅速到底、滑出慢慢“到站”。
                                            val remain = commitStartRemain * (1f - FastOutExtraSlowIn.transform(t))
                                            val base = BACK_MIN_SCALE + (1f - BACK_MIN_SCALE) * remain
                                            val settleShrink = 1f - 0.08f * (1f - remain)
                                            val s = snapScaleToPixel(base * settleShrink, w)
                                            scaleX = s
                                            scaleY = s
                                            // 位移接续松手位置（remain=commitStartRemain 时与跟手完全一致），
                                            // 再叠加 t² 二次加速滑出
                                            val followPx = sign * (1f - remain) * w * BACK_FOLLOW_WIDTH_RATIO
                                            val slide = sign * t * t * w * BACK_SLIDE_WIDTH_RATIO
                                            translationX = snapTranslationToPixel(followPx + slide, s, w)
                                            // 垂直偏移随提交线性归零，避免松手瞬间卡片往中间“弹”一下
                                            translationY = backVerticalShift(
                                                rawDelta = gestureTouchY - gestureStartY,
                                                height = h,
                                                scale = s,
                                                marginPx = BACK_EDGE_MARGIN.toPx(),
                                            ) * (1f - t)
                                            alpha = ((1f - t) / 0.35f).coerceIn(0f, 1f)
                                            shape = androidx.compose.foundation.shape.RoundedCornerShape(
                                                backCardCorner(1f - remain),
                                            )
                                            clip = true
                                        }
                                        // ---- 跟手：拉多少走多少（spread 0→1 线性映射到缩放与推开量）----
                                        gestureProgress >= 0f -> {
                                            val spread = backSpread(gestureProgress)
                                            val s = snapScaleToPixel(
                                                1f - (1f - BACK_MIN_SCALE) * spread,
                                                w,
                                            )
                                            scaleX = s
                                            scaleY = s
                                            translationX = snapTranslationToPixel(
                                                sign * spread * w * BACK_FOLLOW_WIDTH_RATIO,
                                                s,
                                                w,
                                            )
                                            translationY = backVerticalShift(
                                                rawDelta = gestureTouchY - gestureStartY,
                                                height = h,
                                                scale = s,
                                                marginPx = BACK_EDGE_MARGIN.toPx(),
                                            )
                                            // 跟手期间恒不透明：上一版尾段淡出会在卡片还没滑出去时就变透明，看着像闪
                                            alpha = 1f
                                            // 缩成卡片时四角一起圆起来，所有二级页 / 播放页统一
                                            shape = androidx.compose.foundation.shape.RoundedCornerShape(
                                                backCardCorner(spread),
                                            )
                                            clip = true
                                        }
                                        // ---- 静止 / 程序化进出 ----
                                        else -> {
                                            val p = pushProgress.value * entryProgress.value
                                            if (route is PushRoute.TrackPage) {
                                                // lab20：播放页不再整体等比缩放（那会像"一大块板子挪上来"），
                                                // 只做竖向位移 + 顶部圆角随进度收平：读起来是一张从胶囊位置
                                                // 往上顶开的 sheet，圆角从 28dp 收紧到 0 就是"边缘被屏幕吃掉了"。
                                                val p = (if (sheetDragging) sheetFollow else sheetProgress.value)
                                                    .coerceIn(0f, 1f) * entryProgress.value.coerceIn(0f, 1f)
                                                val e = sheetEase.transform(p)
                                                translationX = 0f
                                                // 升起/落回用这一条位移；播放页自己的顶栏下拉另有一套（页内处理）
                                                translationY = h * 1.02f * (1f - e)
                                                scaleX = 1f
                                                scaleY = 1f
                                                alpha = 1f
                                                val r = (28.dp * (1f - e)).coerceAtLeast(0.dp)
                                                shape = androidx.compose.foundation.shape.RoundedCornerShape(
                                                    topStart = r,
                                                    topEnd = r,
                                                    bottomStart = 0.dp,
                                                    bottomEnd = 0.dp,
                                                )
                                                clip = true
                                            } else {
                                                // 统一「卡片缩放展开」：新页从中心 0.92 放大到 1 并淡入，
                                                // 四角从 28dp 圆角收平；返回时反向缩回。搜索页走内部圆形裁剪动画。
                                                val cover = p.coerceIn(0f, 1f)
                                                val s = snapScaleToPixel(0.92f + 0.08f * cover, w)
                                                scaleX = s
                                                scaleY = s
                                                translationX = 0f
                                                translationY = (1f - cover) * h * 0.02f
                                                alpha = (cover / 0.60f).coerceIn(0f, 1f)
                                                val corner = (28.dp * (1f - cover)).coerceAtLeast(0.dp)
                                                if (corner > 0.dp) {
                                                    shape = androidx.compose.foundation.shape.RoundedCornerShape(corner)
                                                    clip = true
                                                } else {
                                                    shape = androidx.compose.ui.graphics.RectangleShape
                                                    clip = false
                                                }
                                            }
                                        }
                                    }
                                }
                        } else {
                            // 被压在顶层页下面的那一层：程序化展开时同步轻微缩小（1 → 0.96），
                            // 顶层收回时再放大回 1；预测性返回跟手期不动，避免两套缩放叠加。
                            Modifier.graphicsLayer {
                                val active = gestureCommitting || gestureProgress >= 0f
                                val recede = if (
                                    !active &&
                                    route !is PushRoute.TrackPage &&
                                    route == underRoute &&
                                    pushRoute != null &&
                                    pushRoute !is PushRoute.TrackPage
                                ) {
                                    minOf(pushProgress.value, entryProgress.value).coerceIn(0f, 1f)
                                } else {
                                    0f
                                }
                                val s = 1f - 0.04f * recede
                                scaleX = s
                                scaleY = s
                            }
                        }
                    )

                // 分支顺序与 PushRoute.kt 的 6 域声明顺序一一对应；新增二级页路由请按所属功能域插入对应位置。
                when (route) {
                    is PushRoute.TrackPage -> {
                        val pageBg = colors.background.let {
                            if (it.alpha < 0.99f) it.copy(alpha = 1f) else it
                        }
                        val playerRevealProgress: () -> Float = {
                            val base = PushStackMath.playerRevealBase(
                                isTop = isTop,
                                gestureProgress = gestureProgress,
                                sheetDragging = sheetDragging,
                                sheetFollow = sheetFollow,
                                sheetProgress = sheetProgress.value,
                            )
                            (base * (if (isTop) entryProgress.value.coerceIn(0f, 1f) else 1f))
                                .coerceIn(0f, 1f)
                        }
                        // 内嵌官方 miuix Scaffold 专门承载音效抽屉的弹层（renderInRootScaffold = false）：
                        // 抽屉画在播放页这一层内部，因此在详情页（上层 push 层）下面；
                        // 平时在播放页里仍是官方 OverlayBottomSheet 原样升起/下滑关闭。
                        Scaffold(
                            modifier = pageModifier,
                            containerColor = Color.Transparent,
                            contentWindowInsets = WindowInsets(
                                left = 0.dp,
                                top = 0.dp,
                                right = 0.dp,
                                bottom = 0.dp,
                            ),
                        ) { _ ->
                            Box(
                                // 播放页的升起/缩回由 [CapsuleRevealPage] 从底栏胶囊长出来、再缩回胶囊完成
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                CapsuleRevealPage(
                                    anchor = coverMorphState.miniBarRect,
                                    progress = playerRevealProgress,
                                    background = pageBg,
                                    modifier = Modifier.fillMaxSize(),
                                ) {
                                    CompositionLocalProvider(LocalPlayerCoverMorph provides coverMorphState) {
                                        TrackDetailHost(
                                            route = route,
                                            player = player,
                                            tracks = tracks,
                                            lyrics = lyrics,
                                            lyricsLoading = lyricsLoading,
                                            settings = settings,
                                            favoriteTick = favoriteTick,
                                            sleepMinutes = sleepRemainingMinutes,
                                            coverShape = coverShape,
                                            progressGlow = progressGlow,
                                            coverFlip = coverFlipOn,
                                            immersiveCover = immersiveCoverOn,
                                            onSelectSleep = { minutes -> applySleepTimer(minutes) },
                                            onFavoriteChanged = { favoriteTick++ },
                                            onMore = {
                                                sheetTrack = route.track
                                                sheetVisible = true
                                            },
                                            onOpenEq = {
                                                // 频段不再在进页面/抽屉时 refreshBands（SoundEffectsPage 注释：session 0 建句柄
                                                // 会跟正在播放的 ExoPlayer 抢全局混音，HyperOS 上可能弹「音乐无法播放」），
                                                // 真正点预设或打开开关时再按需 ensureCreated。
                                                audioSheetOpen = true
                                            },
                                            onBack = {
                                                if (audioSheetOpen) {
                                                    audioSheetOpen = false
                                                    soundDetailFromDrawer = false
                                                } else {
                                                    closePush()
                                                }
                                            },
                                            onDismissProgress = { p ->
                                                if (pushRoute is PushRoute.TrackPage) {
                                                    sheetDragging = true
                                                    sheetFollow = (1f - p.coerceIn(0f, 1f)).coerceIn(0f, 1f)
                                                }
                                            },
                                            onDismissEnd = {
                                                if (pushRoute is PushRoute.TrackPage) {
                                                    sheetDragging = false
                                                    sheetFollow = 0f
                                                }
                                            },
                                            externalDismiss = true,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }
                                }

                                TrackAudioSheet(
                                    show = audioSheetOpen,
                                    speedLevels = speedLevels,
                                    speedValue = speedLevels[speedIndex],
                                    onSelectSpeed = setPlaybackSpeed,
                                    eq = eq,
                                    player = player,
                                    currentStyleId = soundStyleId,
                                    onOpenModule = { section ->
                                        // 抽屉保持开启留在播放页原位，只把详情页推到上层；返回时详情页直接推走即见抽屉。
                                        openPush(PushRoute.SoundDetail(section))
                                        soundDetailFromDrawer = true
                                        audioSheetOpen = true
                                    },
                                    onBypassAll = resetAllAudioToNeutral,
                                    onDismiss = {
                                        soundDetailFromDrawer = false
                                        audioSheetOpen = false
                                    },
                                    renderInRootScaffold = false,
                                )
                            }
                        }
                    }

                    is PushRoute.Eq, is PushRoute.SoundEffects -> SoundEffectsHubPage(
                        eq = eq,
                        player = player,
                        currentStyleId = soundStyleId,
                        onOpenModule = { section -> openPush(PushRoute.SoundDetail(section)) },
                        onBypassAll = resetAllAudioToNeutral,
                        onBack = { closePush() },
                        modifier = pageModifier,
                    )

                    is PushRoute.SoundDetail -> {
                        if (drawerDetailActive) {
                            // 播放页音效抽屉 → 详情页的专属返回：在本分支内注册（晚于底层抽屉 handler 与全局 handler），
                            // NavigationEventProcessor 会优先锁定本 handler，抽屉全程收不到手势事件、原位不动。
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                                PredictiveBackHandler(enabled = true) { backEvents ->
                                    var primed = false
                                    try {
                                        backEvents.collect { ev ->
                                            val p = ev.progress.coerceIn(0f, 1f)
                                            if (!primed) {
                                                primed = true
                                                entryAnimJob?.cancel()
                                                entryAnimJob = null
                                                entryProgress.snapTo(1f)
                                                pushProgress.snapTo(1f)
                                                gestureStartY = ev.touchY
                                                gestureTouchY = ev.touchY
                                                gestureEdge = ev.swipeEdge
                                                val plan = PushStackMath.resolveDrawerDetailReturn(
                                                    current = pushRoute,
                                                    backStack = pushStack.toList(),
                                                )
                                                if (plan != null) {
                                                    pushStack.clear()
                                                    pushStack.addAll(plan.remainingBackStack)
                                                    underRoute = plan.under
                                                }
                                            }
                                            gestureProgress = p
                                            gestureTouchY = ev.touchY
                                        }
                                        // 松手提交：详情页继续滑出淡出，落位后直接把原播放页设为顶层（它本来就铺在下面）
                                        val restore = underRoute as? PushRoute.TrackPage
                                        if (restore != null && pushRoute is PushRoute.SoundDetail) {
                                            commitStartRemain = 1f - backSpread(gestureProgress.coerceAtLeast(0f))
                                            gestureCommitting = true
                                            gestureCommit = 0f
                                            val commitMs = (BACK_COMMIT_MS * (0.5f + 0.5f * commitStartRemain)).toInt()
                                                .coerceIn(190, BACK_COMMIT_MS)
                                            Animatable(0f).animateTo(1f, tween(commitMs, easing = LinearEasing)) {
                                                gestureCommit = value
                                            }
                                            pushRoute = restore
                                            soundDetailFromDrawer = false
                                            underRoute = null
                                            pushProgress.snapTo(1f)
                                            entryProgress.snapTo(1f)
                                            sheetProgress.snapTo(1f)
                                            resetGesture()
                                            snapToTop = false
                                        } else {
                                            val u = underRoute
                                            if (u != null && pushStack.lastOrNull() != u) pushStack.add(u)
                                            underRoute = null
                                            resetGesture()
                                            closePush()
                                        }
                                    } catch (e: CancellationException) {
                                        // 中途取消：详情页弹性复原，TrackPage 收回栈中（抽屉一直开着）；清态期间保持标记 true
                                        gestureCommitting = false
                                        gestureCommit = 0f
                                        val startP = gestureProgress.coerceAtLeast(0f)
                                        val startY = gestureStartY
                                        val endY = gestureTouchY
                                        Animatable(0f).animateTo(1f, spring(stiffness = 1500f, dampingRatio = 1f)) {
                                            val k = 1f - value
                                            gestureProgress = startP * k
                                            gestureTouchY = startY + (endY - startY) * k
                                        }
                                        val u = underRoute
                                        if (u != null && pushStack.lastOrNull() != u) pushStack.add(u)
                                        underRoute = null
                                        resetGesture()
                                    }
                                }
                            } else {
                                BackHandler(enabled = true) { closeDrawerDetail() }
                            }
                        }
                        if (SoundSections.isValid(route.section)) {
                            soundDetailContent(route.section, pageModifier)
                        } else {
                            SoundEffectsHubPage(
                                eq = eq,
                                player = player,
                                currentStyleId = soundStyleId,
                                onOpenModule = { section -> openPush(PushRoute.SoundDetail(section)) },
                                onBypassAll = resetAllAudioToNeutral,
                                onBack = { closePush() },
                                modifier = pageModifier,
                            )
                        }
                    }

                    is PushRoute.Folders -> FoldersListPage(
                        folders = folders,
                        onBack = { closePush() },
                        onOpen = { folder -> openPush(PushRoute.FolderPage(folder)) },
                        onOpenSearch = { anchor -> openSearch(anchor) },
                        modifier = pageModifier,
                    )

                    is PushRoute.FolderPage -> {
                        // 目录页的曲目：带 key 缓存。原来是不带 key 的内联 filter，
                        // 每次重组（包括播放进度 500ms 一次）都要重扫整库做字符串切分。
                        val folderTracks = remember(tracks, route.folder.path) {
                            tracks.filter { it.path.substringBeforeLast('/') == route.folder.path }
                        }
                        FolderTracksPage(
                            folderName = route.folder.path.substringAfterLast('/')
                                .ifBlank { route.folder.path },
                            folderPath = route.folder.path,
                            tracks = folderTracks,
                            onBack = { closePush() },
                            onTrackOpen = { track ->
                                val index = folderTracks.indexOf(track)
                                player.playAll(folderTracks, if (index >= 0) index else 0)
                                openPush(PushRoute.TrackPage(track))
                            },
                            onTrackOpenInList = { track, ordered ->
                                val index = ordered.indexOf(track)
                                player.playAll(ordered, if (index >= 0) index else 0)
                                openPush(PushRoute.TrackPage(track))
                            },
                            onTrackLongPress = {
                                sheetTrack = it
                                sheetVisible = true
                            },
                            modifier = pageModifier,
                        )
                    }

                    is PushRoute.AllSongs -> AllSongsPage(
                        tracks = tracks,
                        mergeByAlbumArtist = settings.libraryMergeAlbumArtist,
                        nowPlayingId = player.current?.id,
                        onBack = { closePush() },
                        onPlay = { list, index ->
                            player.playAll(list, index)
                            openPush(PushRoute.TrackPage(list[index]))
                        },
                        onLongPress = {
                            sheetTrack = it
                            sheetVisible = true
                        },
                        onEnqueue = { player.appendToQueue(it) },
                        modifier = pageModifier,
                    )

                    is PushRoute.LibraryTaxonomy -> com.re.music.feature.library.LibraryTaxonomyPage(
                        tracks = tracks,
                        settings = settings,
                        onBack = { closePush() },
                        onOpenAlbum = { key, title, mergeFlag ->
                            openPush(PushRoute.AlbumTracks(key, title, mergeFlag))
                        },
                        onOpenArtist = { name, splitOn, protectedRaw ->
                            openPush(PushRoute.ArtistTracks(name, splitOn, protectedRaw))
                        },
                        modifier = pageModifier,
                    )

                    is PushRoute.AlbumTracks -> {
                        val albumTracks = remember(tracks, route.key, route.mergeByAlbumArtist) {
                            tracks.filter {
                                com.re.music.data.library.isLocalTaxonomyTrack(it) &&
                                    com.re.music.data.library.albumGroupKeyOf(it, route.mergeByAlbumArtist) == route.key
                            }
                        }
                        com.re.music.feature.library.FolderTracksPage(
                            folderName = route.title,
                            folderPath = "",
                            tracks = albumTracks,
                            onBack = { closePush() },
                            onTrackOpen = { track ->
                                val index = albumTracks.indexOf(track)
                                player.playAll(albumTracks, if (index >= 0) index else 0)
                                openPush(PushRoute.TrackPage(track))
                            },
                            onTrackLongPress = {
                                sheetTrack = it
                                sheetVisible = true
                            },
                            modifier = pageModifier,
                        )
                    }

                    is PushRoute.ArtistTracks -> {
                        val protectedSet = remember(route.protectedRaw) { com.re.music.data.library.parseProtectedArtistNames(route.protectedRaw) }
                        val artistTracks = remember(tracks, route.name, route.splitEnabled, protectedSet) {
                            tracks.filter {
                                com.re.music.data.library.isLocalTaxonomyTrack(it) &&
                                    com.re.music.data.library.matchesArtist(it, route.name, route.splitEnabled, protectedSet)
                            }
                        }
                        com.re.music.feature.library.FolderTracksPage(
                            folderName = route.name,
                            folderPath = "",
                            tracks = artistTracks,
                            onBack = { closePush() },
                            onTrackOpen = { track ->
                                val index = artistTracks.indexOf(track)
                                player.playAll(artistTracks, if (index >= 0) index else 0)
                                openPush(PushRoute.TrackPage(track))
                            },
                            onTrackLongPress = {
                                sheetTrack = it
                                sheetVisible = true
                            },
                            modifier = pageModifier,
                        )
                    }

                    is PushRoute.Duplicates -> com.re.music.feature.library.DuplicatesPage(
                        tracks = tracks,
                        onBack = { closePush() },
                        onRequestDeleteTracks = { list -> requestDeleteLocalTracks(list) },
                        onPlay = { list, index ->
                            player.playAll(list, index)
                            openPush(PushRoute.TrackPage(list[index]))
                        },
                        modifier = pageModifier,
                    )

                    is PushRoute.Downloads -> DownloadsPage(
                        onBack = { closePush() },
                        modifier = pageModifier,
                    )

                    is PushRoute.Unlock -> UnlockScreen(
                        onBack = { closePush() },
                        onUnlocked = { newTracks ->
                            // 解锁产物直接进当前曲库队列，选完就能播
                            val existing = tracks.map { it.id }.toSet()
                            tracks = TrackOverrideStore.applyAll(context, tracks + newTracks.filter { it.id !in existing })
                            pushVisible = false
                        },
                        keepOriginal = settings.unlockKeepOriginal,
                        keepBackup = settings.unlockKeepBackup,
                        autoReplace = settings.unlockAutoReplace,
                        onToggleKeepOriginal = {
                            settings.unlockKeepOriginal = !settings.unlockKeepOriginal
                            unlockTick++
                        },
                        onToggleKeepBackup = {
                            settings.unlockKeepBackup = !settings.unlockKeepBackup
                            unlockTick++
                        },
                        onToggleAutoReplace = {
                            settings.unlockAutoReplace = !settings.unlockAutoReplace
                            unlockTick++
                        },
                        onSweepDone = { found ->
                            settings.lastUnlockSweepMs = System.currentTimeMillis()
                            settings.lastUnlockSweepFound = found
                            unlockTick++
                        },
                        modifier = pageModifier,
                    )

                    is PushRoute.Favorites -> FavoritesPage(
                        tracks = favoriteTracks,
                        online = onlineFavorites,
                        initialTab = route.tab,
                        onBack = { closePush() },
                        onOpen = { track ->
                            val index = tracks.indexOfFirst { it.id == track.id }
                            player.playAll(tracks, if (index >= 0) index else 0)
                            openPush(PushRoute.TrackPage(track))
                        },
                        onOpenOnline = openOnlineFavorite,
                        onRemoveOnline = { fav ->
                            settings.removeOnlineFavorite(fav.key)
                            favoriteTick++
                        },
                        onExportM3u8 = { exportM3u8Launcher.launch("remusic-favorites.m3u8") },
                        onImportM3u8 = { importM3u8Launcher.launch(arrayOf("*/*")) },
                        modifier = pageModifier,
                    )

                    // 音效入口层与详情层分离（v1.0.134 对标 Melox 三级结构）：
                    // 设置里的「音效」落到整页模块中心 SoundEffectsHubPage，点模块压栈进 SoundDetail 详情页；
                    // 播放页的「播放与音效」是底部模块抽屉（TrackAudioSheet），点模块先关抽屉再压栈进详情页。

                    is PushRoute.Accounts -> AccountsPage(
                        accountStore = accounts,
                        onBack = { closePush() },
                        modifier = pageModifier,
                    )

                    is PushRoute.Playlists -> BottomCapsuleBox(
                        player = player,
                        settings = settings,
                        backdrop = backdrop,
                        favoriteTick = favoriteTick,
                        onFavoriteChanged = { favoriteTick++ },
                        onOpenTrack = { openPush(PushRoute.TrackPage(it)) },
                        onOpenQueue = { queueOpen = true },
                        modifier = pageModifier,
                    ) {
                        PlaylistsPage(
                            onBack = { closePush() },
                            onPlayTracks = { list, index -> player.playAll(list, index) },
                            onAppendQueue = { player.appendToQueue(it) },
                            onPrependQueue = player::prependAll,
                            nowPlaying = player.current,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }

                    is PushRoute.Extensions -> com.re.music.feature.settings.ExtensionsPage(
                        currentTrack = player.current,
                        currentLyrics = lyrics,
                        onBack = { closePush() },
                        onPlayTracks = { list, index -> player.playAll(list, index) },
                        modifier = pageModifier,
                    )

                    is PushRoute.LocalPlaylists -> com.re.music.feature.playlist.LocalPlaylistsPage(
                        localTracks = tracks,
                        onBack = { closePush() },
                        onPlayTracks = { list, index -> player.playAll(list, index) },
                        modifier = pageModifier,
                    )

                    is PushRoute.MyPlaylists -> MyPlaylistsPage(
                        initialTab = route.tab,
                        onBack = { closePush() },
                        onOpen = { source, id -> openPush(PushRoute.OnlinePlaylist(source, id)) },
                        onOpenAccounts = { openPush(PushRoute.Accounts) },
                        onOpenDiscover = {
                            closePush()
                            goToTab(1)
                        },
                        modifier = pageModifier,
                    )

                    is PushRoute.Discover -> BottomCapsuleBox(
                        player = player,
                        settings = settings,
                        backdrop = backdrop,
                        favoriteTick = favoriteTick,
                        onFavoriteChanged = { favoriteTick++ },
                        onOpenTrack = { openPush(PushRoute.TrackPage(it)) },
                        onOpenQueue = { queueOpen = true },
                        modifier = pageModifier,
                    ) {
                        DiscoverPage(
                            onBack = { closePush() },
                            onOpenAccounts = {
                                openPush(PushRoute.Accounts)
                            },
                            onPlayTracks = { list, index -> player.playAll(list, index) },
                            onAppendQueue = { player.appendToQueue(it) },
                            onPrependQueue = player::prependAll,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }

// 胶囊叠在底部：列表页点完歌不跳页，但播放状态和上/下一首要够得着

                    is PushRoute.Charts -> BottomCapsuleBox(
                        player = player,
                        settings = settings,
                        backdrop = backdrop,
                        favoriteTick = favoriteTick,
                        onFavoriteChanged = { favoriteTick++ },
                        onOpenTrack = { openPush(PushRoute.TrackPage(it)) },
                        onOpenQueue = { queueOpen = true },
                        modifier = pageModifier,
                    ) {
                        ChartsPage(
                            onBack = { closePush() },
                            onPlayTracks = { list, index -> player.playAll(list, index) },
                            onAppendQueue = { player.appendToQueue(it) },
                            onPrependQueue = player::prependAll,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }

                    is PushRoute.OnlinePlaylist -> BottomCapsuleBox(
                        player = player,
                        settings = settings,
                        backdrop = backdrop,
                        favoriteTick = favoriteTick,
                        onFavoriteChanged = { favoriteTick++ },
                        onOpenTrack = { openPush(PushRoute.TrackPage(it)) },
                        onOpenQueue = { queueOpen = true },
                        modifier = pageModifier,
                    ) {
                        OnlinePlaylistPage(
                            source = route.source,
                            id = route.id,
                            onBack = { closePush() },
                            // 在线歌单点歌**不跳播放页**（v0.15.55）：留在列表里看「正在播放」，
                            // 也不必每点一首就多压一层返回。队列由列表本身供给，上/下一首可用。
                            onPlayTracks = { list, index -> player.playAll(list, index) },
                            onAppendQueue = { player.appendToQueue(it) },
                            onPrependQueue = player::prependAll,
                            nowPlaying = player.current,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }

                    is PushRoute.Search -> {
                        // 搜索页「圆形铺开」：从右上角搜索图标中心画圆展开，收起时缩回图标；
                        // 底板与内容封装在 [CircularRevealPage] 里，搜索路由与会话保持原样。
                        val searchBg = MiuixTheme.colorScheme.background.let {
                            if (it.alpha < 0.99f) it.copy(alpha = 1f) else it
                        }
                        val revealProgress: () -> Float = {
                            if (!isTop) {
                                // 作为下层页面被恢复时（例如从搜索里进播放页再返回），
                                // 圆形铺开已经完成，不能再跟着顶层页的 pushProgress / 手势进度缩圆。
                                1f
                            } else {
                                (if (gestureProgress >= 0f) 1f - gestureProgress else pushProgress.value * entryProgress.value)
                                    .coerceIn(0f, 1f)
                            }
                        }
                        CircularRevealPage(
                            anchor = searchAnchor,
                            progress = revealProgress,
                            background = searchBg,
                            modifier = pageModifier,
                        ) {
                                SearchScreen(
                                    localTracks = tracks,
                                    session = searchSession,
                                    autoFocus = searchShortcutAutoFocus || searchFocusOnOpen,
                                    onAutoFocusConsumed = {
                                        searchShortcutAutoFocus = false
                                        searchFocusOnOpen = false
                                    },
                                    onBack = { closePush() },
                        onPlayLocal = { track ->
                            val index = tracks.indexOfFirst { it.id == track.id }
                            player.playAll(tracks, if (index >= 0) index else 0)
                            openPush(PushRoute.TrackPage(track))
                        },
                        onPlayOnline = { song, url ->
                            val track = OnlineTracks.of(song, url)
                            // 在线单曲独立成队：本地曲库不掺进在线队列，避免下一首跳回本地
                            player.playAll(listOf(track), 0)
                            openPush(PushRoute.TrackPage(track))
                        },
                        onDownload = { song ->
                            android.widget.Toast.makeText(
                                context,
                                "正在解析下载地址：${song.title}",
                                android.widget.Toast.LENGTH_SHORT,
                            ).show()
                            scope.launch {
                                val outcome = runCatching { Resolve.attempt(song) }.getOrNull()
                                val url = outcome?.url
                                if (url.isNullOrBlank()) {
                                    // 解不出直链就不建任务，避免出现"永远排队"的假任务；
                                    // 但一定要把原因弹出来，否则用户只看到「点了没反应」
                                    android.widget.Toast.makeText(
                                        context,
                                        "下载失败：${outcome?.reason?.ifBlank { null } ?: "没有拿到直链"}",
                                        android.widget.Toast.LENGTH_LONG,
                                    ).show()
                                } else {
                                    DownloadManager.enqueue(
                                        context = context,
                                        url = url,
                                        title = song.title,
                                        artist = song.artist,
                                        source = song.source.label,
                                        song = song,
                                    )
                                    android.widget.Toast.makeText(
                                        context,
                                        "已加入下载队列：${song.title}",
                                        android.widget.Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            }
                        },
                        onRememberOnlineSource = { source ->
                                        settings.lastSearchSource = source.name
                                    },
                                    modifier = Modifier.fillMaxSize(),
                                )
                        }
                    }

                    is PushRoute.Sources -> SourcesPage(
                        store = lxStore,
                        onBack = { closePush() },
                        modifier = pageModifier,
                    )

                    is PushRoute.Plugins -> PluginsPage(
                        store = scriptStore,
                        onBack = { closePush() },
                        modifier = pageModifier,
                    )

                    is PushRoute.Personalize -> PersonalizePage(
                        onBack = { closePush() },
                        onPickImage = pickImageColor,
                        onPickWallpaper = pickWallpaperColor,
                        onPickHomeWallpaper = pickHomeWallpaper,
                        onPickSplashPoster = pickSplashPoster,
                        coverShape = coverShape,
                        onSelectCoverShape = { v ->
                            coverShape = v
                            settings.coverShape = v
                        },
                        progressGlow = progressGlow,
                        onToggleProgressGlow = { on ->
                            progressGlow = on
                            settings.progressGlowEnabled = on
                        },
                        coverFlip = coverFlipOn,
                        onToggleCoverFlip = { on ->
                            coverFlipOn = on
                            settings.coverFlipEnabled = on
                        },
                        immersiveCover = immersiveCoverOn,
                        onToggleImmersiveCover = { on ->
                            immersiveCoverOn = on
                            settings.immersiveCoverEnabled = on
                        },
                        miniLyric = miniLyricOn,
                        onToggleMiniLyric = { on ->
                            miniLyricOn = on
                            settings.miniLyricEnabled = on
                        },
                        modifier = pageModifier,
                    )

                    is PushRoute.LyricsSettings -> LyricsSettingsPage(
                        onBack = { closePush() },
                        modifier = pageModifier,
                    )

                    is PushRoute.DownloadBackup -> DownloadBackupPage(
                        onBack = { closePush() },
                        onAfterDataRestored = {
                            skipSilenceOn = settings.skipSilence
                            replayGainOn = settings.replayGain
                            favoriteTick++
                            rescanRequested = true
                            scanTick++
                        },
                        modifier = pageModifier,
                    )

                    is PushRoute.ListeningStats -> Box(pageModifier) {
                        ListeningStatsPage(
                            tracks = tracks,
                            onBack = { closePush() },
                            onOpenTrack = { stat ->
                                val track = if (stat.localTrackId != 0L) {
                                    tracks.firstOrNull { it.id == stat.localTrackId }
                                } else {
                                    tracks.firstOrNull { it.title == stat.title && it.artist == stat.artist }
                                }
                                if (track != null) {
                                    val idx = tracks.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
                                    player.playAll(tracks, idx)
                                    openPush(PushRoute.TrackPage(track))
                                } else {
                                    android.widget.Toast.makeText(
                                        context,
                                        "这首歌已不在本地曲库",
                                        android.widget.Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            },
                        )
                    }

                    is PushRoute.ScanRules -> ScanRulesPage(
                        minDurationSec = settings.minDurationSec,
                        excludedFolders = settings.excludedFolders,
                        folders = folders,
                        totalTracks = tracks.size,
                        onBack = { closePush() },
                        onMinDurationChange = { seconds ->
                            settings.minDurationSec = seconds
                            scanRuleTick++
                            scanTick++
                        },
                        onToggleFolder = { path ->
                            val current = settings.excludedFolders
                            settings.excludedFolders =
                                if (path in current) current - path else current + path
                            scanRuleTick++
                            scanTick++
                        },
                        onClearExcluded = {
                            // 一键把排除集清空：被挡掉的目录下次扫描都会重新收进来
                            settings.excludedFolders = emptySet()
                            scanRuleTick++
                            scanTick++
                        },
                        onRescan = {
                            closePush()
                            scanTick++
                        },
                        modifier = pageModifier,
                    )

                    is PushRoute.Settings -> {
                        // 设置页与搜索页一样，从右上角设置图标圆形铺开，退出时缩回图标
                        val settingsBg = MiuixTheme.colorScheme.background.let {
                            if (it.alpha < 0.99f) it.copy(alpha = 1f) else it
                        }
                        val settingsReveal: () -> Float = {
                            if (!isTop) {
                                // 从设置里的二级页返回时，设置页是被恢复的下层页面，
                                // 必须整页露出；只有设置页自己作为顶层退出时才走圆形缩回。
                                1f
                            } else {
                                (if (gestureProgress >= 0f) 1f - gestureProgress else pushProgress.value * entryProgress.value)
                                    .coerceIn(0f, 1f)
                            }
                        }
                        CircularRevealPage(
                            anchor = settingsAnchor,
                            progress = settingsReveal,
                            background = settingsBg,
                            modifier = pageModifier,
                        ) {
                        SettingsPage(
                        modifier = Modifier.fillMaxSize(),
                        trackCount = tracks.size,
                        albumCount = albumCount,
                        folderCount = folders.size,
                        versionName = versionName,
                        rescanning = rescanRequested && scanning,
                        soundStyleName = SoundStyles.byId(soundStyleId)?.name ?: "原声",
                        reportSummary = if (reportOn) {
                            val last = settings.reportLastResult
                            if (last.isBlank()) "已开启 · 还没发过" else "已开启 · $last"
                        } else {
                            "默认关闭 · 只上报在线曲目"
                        },
                        skipSilence = skipSilenceOn,
                        replayGain = replayGainOn,
                        personalizeSummary = "${ThemePrefs.modeLabel()} · ${
                            when (ThemePrefs.sourceValue) {
                                4 -> "#" + String.format(
                                    "%06X",
                                    ThemePrefs.customSeedValue and 0xFFFFFF,
                                )
                                0 -> ThemePrefs.presetLabel()
                                else -> ThemePrefs.sourceLabel()
                            }
                        }",
                        scanRuleSummary = remember(scanRuleTick, tracks.size) {
                            settings.scanRuleSummary()
                        },
                        allFilesLabel = if (skippedEncrypted > 0) {
                            "$skippedEncrypted 个待解锁"
                        } else if (allFilesGranted) {
                            "已授予"
                        } else {
                            "未授予"
                        },
                        actions = SettingsCallbacks(
                            onBack = { closePush() },
                            onAfterDataRestored = {
                                skipSilenceOn = settings.skipSilence
                                replayGainOn = settings.replayGain
                                favoriteTick++
                                rescanRequested = true
                                scanTick++
                            },
                            onRescan = { rescanRequested = true; scanTick++ },
                            onOpenSoundEffects = { openPush(PushRoute.SoundEffects) },
                            onOpenLyrics = { openPush(PushRoute.LyricsSettings) },
                            onOpenDownloadBackup = { openPush(PushRoute.DownloadBackup) },
                            onOpenExtensions = { openPush(PushRoute.Extensions) },
                            onOpenReport = { openPush(PushRoute.Report) },
                            onToggleSkipSilence = {
                                val next = !skipSilenceOn
                                skipSilenceOn = next
                                settings.skipSilence = next
                                player.setSkipSilence(next)
                            },
                            onToggleReplayGain = {
                                val next = !replayGainOn
                                replayGainOn = next
                                settings.replayGain = next
                                player.setReplayGain(next)
                            },
                            onOpenUnlock = { openPush(PushRoute.Unlock) },
                            onOpenPlugins = { openPush(PushRoute.Plugins) },
                            onOpenSources = { openPush(PushRoute.Sources) },
                            onOpenAbout = { openPush(PushRoute.About) },
                            onOpenPersonalize = { openPush(PushRoute.Personalize) },
                            onOpenScanRules = { openPush(PushRoute.ScanRules) },
                        ),
                    )
                        }
                    }

                    is PushRoute.Report -> ReportPage(
                        enabled = reportOn,
                        onToggle = { on ->
                            reportOn = on
                            settings.reportEnabled = on
                            // 打开时立刻把积压的发出去，用户不用等下一首歌
                            if (on) reporter.flush()
                        },
                        // 队列长度与「最近一次」都从偏好/队列现读，页面自己按秒轮询刷新
                        pendingCount = { reporter.pendingCount() },
                        lastResult = { settings.reportLastResult },
                        lastAt = { settings.reportLastAt },
                        reporter = reporter,
                        currentTrack = player.current,
                        onBack = { closePush() },
                        modifier = pageModifier,
                    )

                    is PushRoute.About -> AboutPage(
                        onBack = { closePush() },
                        modifier = pageModifier,
                    )
                }
                }
                }
                }
            }
        }

        // 第 1 口共享封面 Morph：盖在 push 层之上、抽屉/壁纸预览之下，只画封面位图
        if (pushRoute is PushRoute.TrackPage) {
            PlayerCoverMorphOverlay(state = coverMorphState)
        }

        // 壁纸裁切预览：选完图先在这里确认构图，最顶层，盖住顶栏底栏
        // 必须放在 OverlayBottomSheet 之外：那个 sheet 收起时内容不组合，放里面就永远看不到
        val pendingCrop = cropUri
        if (pendingCrop != null) {
            WallpaperCropOverlay(
                uri = pendingCrop,
                dirName = cropDir,
                onCancel = { cropUri = null },
                onDone = { path ->
                    cropUri = null
                    if (cropDir == "splash_poster") {
                        ThemePrefs.setSplashPosterPath(path)
                    } else {
                        val old = ThemePrefs.wallpaperPathValue
                        ThemePrefs.setWallpaper(path)
                        if (old.isNotBlank() && old != path) quietly { java.io.File(old).delete() }
                    }
                },
            )
        }

        // 上次崩溃的回执：常驻挂载让 OverlayDialog 自己跑平滑退场；与说明弹窗互斥由 CrashDialog 展示状态自管。
        // 05：仅明确点「关闭并清除这条记录」才删除落盘日志；点遮罩/返回只关弹窗，不误删未导出的崩溃栈。
        CrashDialog(
            show = crashDialogShow,
            text = crashText.orEmpty(),
            onDismissRequest = {
                crashClearOnDismiss = false
                crashDialogShow = false
            },
            onConfirmClose = {
                crashClearOnDismiss = true
                crashDialogShow = false
            },
            onDismissFinished = {
                if (!crashDialogShow) {
                    if (crashClearOnDismiss) {
                        clearCrashLog(context)
                        crashClearOnDismiss = false
                    }
                    crashText = null
                }
            },
        )

        // 播放队列：Melox 的贴底抽屉形态 —— 压在当前界面上，不是二级页
        QueuePage(
            show = queueOpen,
            queue = player.queue,
            currentIndex = player.currentIndex,
            onDismiss = { queueOpen = false },
            onJump = { player.jumpTo(it) },
            onRemove = { player.removeAt(it) },
            onMove = { from, to -> player.moveInQueue(from, to) },
            onClearUpcoming = {
                // 只清当前之后的部分：从队尾往前删，避免下标位移
                for (i in player.queue.lastIndex downTo player.currentIndex + 1) {
                    player.removeAt(i)
                }
            },
        )

        // 播放与音效抽屉（TrackAudioSheet）已移入上方 TrackPage 分支的内嵌 Scaffold 弹层：
        // 平时在播放页原位弹起，点模块进均衡器等详情时留在底层保持开启，返回时单段直达、不重开。

        // 曲目操作表：Miuix 的 Overlay 组件，挂在 Scaffold 的弹层容器里。
        // 内容常驻、只切 show —— 收起时组合不被销毁，退场动画才能播完。
        // ════════════════════════════════════════════════════════════
        // ⑧ 全局底部弹层与曲目操作菜单（TrackActionSheet）
        // ════════════════════════════════════════════════════════════
        OverlayBottomSheet(
            show = sheetVisible,
            onDismissRequest = { sheetVisible = false },
        ) {
            sheetTrack?.let { selected ->
                val current = tracks.firstOrNull { it.id == selected.id } ?: selected
                TrackActionSheet(
                    track = current,
                    onDismiss = { sheetVisible = false },
                    onPlay = {
                        val index = tracks.indexOf(current)
                        player.playAll(tracks, if (index >= 0) index else 0)
                        sheetVisible = false
                    },
                    favorite = settings.isTrackFavorite(current),
                    onToggleFavorite = {
                        settings.toggleTrackFavorite(current)
                        favoriteTick++
                    },
                    // v0.15.48：下面两项以前只关菜单、什么都不做
                    onPlayNext = { player.playNext(current) },
                    onDownload = run {
                        val spec = TrackActionModel.downloadSpec(current)
                        if (spec == null) {
                            null
                        } else {
                            {
                                DownloadManager.enqueue(
                                    context = context,
                                    url = spec.url,
                                    title = spec.title,
                                    artist = spec.artist,
                                    source = spec.sourceLabel,
                                    song = spec.song,
                                )
                            }
                        }
                    },
                    onRefreshLyrics = { refreshTrackLyrics(current) },
                    onLyricOverrideSaved = { refreshTrackLyrics(current) },
                    onPickLyricSource = { source -> changeTrackLyricSource(current, source) },
                    onEditMetadata = { fields ->
                        val base = tracks.firstOrNull { it.id == current.id } ?: current
                        val outcome = TrackActionModel.resolveMetadataEdit(
                            base = base,
                            input = fields,
                            sessionOriginal = sessionMetaOriginals[base.id],
                            localSave = { target, f ->
                                val saved = TrackOverrideStore.save(
                                    context, target, f.title, f.artist, f.album, f.albumArtist,
                                    f.genre, f.year, f.trackNumber,
                                    f.composer, f.lyricist, f.rating,
                                )
                                saved to !TrackOverrideStore.hasOverride(context, target.id)
                            },
                        )
                        outcome.sessionOriginalToCache?.let { sessionMetaOriginals[base.id] = it }
                        applyMeta(outcome.updated)
                        android.widget.Toast.makeText(
                            context,
                            outcome.toastText,
                            android.widget.Toast.LENGTH_SHORT,
                        ).show()
                    },
                    editMetaPersistent = current.id > 0L,
                    onShare = { TrackShareLauncher.share(context, current) },
                    onDeleteFile = if (com.re.music.data.track.MediaTrackDeleter.isDeletableLocalTrack(current)) {
                        { requestDeleteLocalTracks(listOf(current)) }
                    } else {
                        null
                    },
                )
            }
        }
    }
}
