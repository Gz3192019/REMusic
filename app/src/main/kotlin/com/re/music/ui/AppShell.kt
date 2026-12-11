package com.re.music.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.BackEventCompat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.round
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp
import com.re.music.PlayerOpenRequest
import com.re.music.data.LyricLine
import com.re.music.data.LyricsLoader
import com.re.music.data.MediaStoreScanner
import com.re.music.data.MusicFolder
import com.re.music.data.SampleLibrary
import com.re.music.data.SettingsStore
import com.re.music.data.Track
import com.re.music.data.online.AccountStore
import com.re.music.data.online.LocalMatcher
import com.re.music.data.online.MyPlaylistStore
import com.re.music.data.online.OnlineSearch
import com.re.music.data.online.OnlineTracks
import com.re.music.data.online.Resolve
import com.re.music.data.online.SourceHealth
import com.re.music.data.download.DownloadManager
import com.re.music.data.online.OnlineSong
import com.re.music.data.online.Source
import com.re.music.data.plugin.LxSourceStore
import com.re.music.data.plugin.ScriptStore
import com.re.music.data.report.ScrobbleReporter
import com.re.music.data.unlock.AllFilesAccess
import com.re.music.data.unlock.UnlockRepository
import com.re.music.clearCrashLog
import com.re.music.readCrashLog
import com.re.music.feature.account.AccountsPage
import com.re.music.feature.folders.FoldersPage
import com.re.music.feature.library.AllSongsPage
import com.re.music.feature.library.FolderTracksPage
import com.re.music.feature.library.LibraryPage
import com.re.music.feature.download.DownloadsPage
import com.re.music.feature.library.FavoritesPage
import com.re.music.feature.library.QueuePage
import com.re.music.feature.library.TrackActionSheet
import com.re.music.feature.online.ChartsPage
import com.re.music.feature.online.DiscoverPage
import com.re.music.feature.online.MyPlaylistsPage
import com.re.music.feature.online.OnlinePlaylistPage
import com.re.music.feature.online.PlaylistsPage
import com.re.music.feature.plugin.PluginsPage
import com.re.music.feature.plugin.SourcesPage
import com.re.music.feature.library.TrackDetailPage
import com.re.music.feature.settings.AboutPage
import com.re.music.feature.settings.PersonalizePage
import com.re.music.feature.settings.ReportPage
import com.re.music.feature.settings.ScanRulesPage
import com.re.music.feature.settings.SettingsPage
import com.re.music.feature.settings.SoundEffectsPage
import com.re.music.feature.search.SearchPage as SearchScreen
import com.re.music.feature.search.SearchSession
import com.re.music.feature.unlock.UnlockPage as UnlockScreen
import com.re.music.play.PlaybackController
import com.re.music.play.PresetEq
import com.re.music.play.dsp.SoundProfile
import com.re.music.play.dsp.SoundStyles
import com.re.music.ui.design.GlassBarMetrics
import com.re.music.ui.design.Radii
import com.re.music.ui.design.TopBarMetrics
import com.re.music.ui.shell.AlbumArtCache
import com.re.music.ui.shell.GlassNavBar
import com.re.music.ui.shell.GlassLabPage
import com.re.music.ui.shell.GlassTopBar
import com.re.music.ui.shell.MiniPlayer
import com.re.music.ui.shell.MiniPlayerHeight
import com.re.music.ui.shell.NavItem
import com.re.music.ui.shell.HomeWallpaper
import com.re.music.ui.shell.RemoteArtCache
import com.re.music.ui.shell.CrashDialog
import com.re.music.ui.shell.IntroDialog
import com.re.music.ui.shell.WallpaperCropOverlay
import com.re.music.ui.shell.rememberGlassBackdrop
import com.re.music.ui.shell.rememberHomeWallpaperPicker
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.basic.NavigationRail
import top.yukonga.miuix.kmp.basic.NavigationRailItem
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Folder
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.icon.symbol.Music1
import top.yukonga.miuix.kmp.icon.symbol.Favorites
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 翻页弹簧：临界阻尼、刚度偏硬 —— 点一下立刻到位，不飘。 */
private val pageSpring = spring<Float>(dampingRatio = 0.85f, stiffness = 420f)

/** push 页进场弹簧：参考系统的侧滑手感，略带回弹但不拖沓。 */
private val pushSpring = spring<Float>(dampingRatio = 0.9f, stiffness = 380f)

/** 播放页 sheet 的位移缓动：起手快、落地稳，避免和弹簧叠加后过冲（lab18）。 */
private val sheetEase = androidx.compose.animation.core.FastOutSlowInEasing

/** sheet 收口的弹簧：临界阻尼、响应 0.2s（照 Melox 的 folmeSpring(1f, 0.2f)）。 */
private val sheetSpring = spring<Float>(dampingRatio = 1f, stiffness = 700f)

// ---------------------------------------------------------------- 预返回动画参数
// 算法照抄 StegoTank（SetGo）的 AospSuiteTransition / CrossActivityPredictive:
// 卡片跟着手势缩放 + 沿手势方向推开，松手后滑行到站、尾部才淡出。

/**
 * 官方 FastOutExtraSlowIn：快启动、极慢收尾（分段三次贝塞尔，节点在 (1/6, 0.4)）。
 * 松手后页面是“滑行到站”而不是“嗖”一下到位。
 */
private val FastOutExtraSlowIn: Easing = run {
    val knotX = 0.166666f
    val knotY = 0.4f
    val first = CubicBezierEasing(0.05f / knotX, 0f, 0.133333f / knotX, 0.06f / knotY)
    val second = CubicBezierEasing(
        (0.208333f - knotX) / (1f - knotX),
        (0.82f - knotY) / (1f - knotY),
        (0.25f - knotX) / (1f - knotX),
        (1f - knotY) / (1f - knotY),
    )
    Easing { fraction ->
        if (fraction < knotX) knotY * first.transform(fraction / knotX)
        else knotY + (1f - knotY) * second.transform((fraction - knotX) / (1f - knotX))
    }
}

/**
 * 系统手势进度（0..1）→ 卡片「被推开」的程度（0..1）。线性，拉多少走多少。
 *
 * **方向别搞反**：SetGo 里的 progress 是「顶层页剩余可见度」（1=全屏，0=完全退出），
 * 而 Android 的 `BackEvent.progress` 是「返回进度」（0=刚摸到边缘，1=拉到底），两者互补。
 * 直接把返回进度喂进 `MIN + (1-MIN)*x` 就会变成「越拉越大、拉到头回到全屏」，
 * 表现正是「拉到卡片回原位」「卡在半空」。
 *
 * 这里也不做 SetGo 的 BackGestureEasing 整形：那条曲线会让卡片明显落后手指，
 * 而这里要的是严格跟手。
 */
private fun backSpread(progress: Float): Float = progress.coerceIn(0f, 1f)

/** 跟手到底时卡片的最小缩放。 */
private const val BACK_MIN_SCALE = 0.68f

/** 跟手到底时卡片沿手势方向的推开量（占屏宽比例）。 */
private const val BACK_FOLLOW_WIDTH_RATIO = 0.26f

/** 松手提交的滑出时长（毫秒），与 [FastOutExtraSlowIn] 配合。 */
private const val BACK_COMMIT_MS = 380

/** 松手提交时二次加速滑出的终点（占屏宽比例）。 */
private const val BACK_SLIDE_WIDTH_RATIO = 0.8f

/** 垂直跟手时卡片与屏幕边缘至少留出的空隙。 */
private val BACK_EDGE_MARGIN = 8.dp

/** scale 吸附到整像素，防子像素模糊。 */
private fun snapScaleToPixel(scale: Float, extent: Float): Float =
    if (extent <= 0f) scale else round(scale * extent) / extent

/** 左边缘吸附到整像素（translation 相应微调）。 */
private fun snapTranslationToPixel(translation: Float, scale: Float, extent: Float): Float {
    if (extent <= 0f) return translation
    val edge = extent * (1f - scale) / 2f + translation
    return round(edge) - extent * (1f - scale) / 2f
}

/**
 * 垂直跟手：页面跟随手指上下轻微漂移。
 * 位移量受「缩小后多出来的空隙」限制，所以不会飘出屏幕，也不会跟着手指抖。
 */
private fun backVerticalShift(rawDelta: Float, height: Float, scale: Float, marginPx: Float): Float {
    if (height <= 0f) return 0f
    val half = height / 2f
    val ratio = min(half, abs(rawDelta)) / half
    // 1 - (1-r)² 缓入：小位移时几乎不动，越远越明显
    val damped = 1f - (1f - ratio) * (1f - ratio)
    val maxShift = ((height - height * scale) / 2f - marginPx).coerceAtLeast(0f)
    return maxShift * damped * (if (rawDelta < 0f) -1f else 1f)
}

/** push 页：播放页、文件夹内容页、解锁页、在线搜索页。 */
private sealed interface PushRoute {
    data class TrackPage(val track: Track) : PushRoute
    data class FolderPage(val folder: MusicFolder) : PushRoute
    /** 解锁加密音乐页。 */
    data object Unlock : PushRoute
    /** 在线搜索页。 */
    data object Search : PushRoute
    /** 账号登录页（D5）。 */
    data object Accounts : PushRoute
    /** 我喜欢的（收藏）。 */
    data object Favorites : PushRoute
    /** 脚本插件。 */
    data object Plugins : PushRoute
    /** 网络歌单（网易云账号）。 */
    data object Playlists : PushRoute
    /** 我的歌单：账号同步 + 发现页导入的合集（v0.15.47）。 */
    data object MyPlaylists : PushRoute
    /** 下载队列。 */
    data object Downloads : PushRoute
    /** 排行榜。 */
    data object Charts : PushRoute
    /** 发现页：每日推荐 / 推荐歌单 / 歌单导入（v0.15.6）。 */
    data object Discover : PushRoute
    /** 全部歌曲（含专辑筛选，v0.15.11）。 */
    data object AllSongs : PushRoute
    /** 网络歌单详情（从曲库首页的「网络歌单」卡片进，v0.15.12）。 */
    data class OnlinePlaylist(val source: Source, val id: String) : PushRoute
    /** 源中心：洛雪社区源的检测与安装（v0.15.7）。 */
    data object Sources : PushRoute
    /** 音效页（从播放页右上角调音图标进，v0.15.18）。 */
    data object Eq : PushRoute
    /** 音效中心：风格预设 + 设备杜比/DTS 探测（v0.15.57）。 */
    data object SoundEffects : PushRoute
    /** 个性化调色台（自选颜色 / 染色强度 / 明暗 / 取色来源，v0.15.29）。 */
    data object Personalize : PushRoute
    /** 扫描规则：忽略短音频 + 排除目录（v0.15.50）。 */
    data object ScanRules : PushRoute

    /** 播放记录回传（v0.15.76）。 */
    data object Report : PushRoute
    /** 关于页（设置顶栏右上角进，v0.15.62）。 */
    data object About : PushRoute
    /** 玻璃实验室：玻璃材质开关与液态玻璃效果对照（正式功能）。 */
    data object GlassLab : PushRoute
}

@Composable
fun RemusicApp() {
    // 载入持久化的主题偏好（明暗 + 强调色）；改偏好走 ThemePrefs 的 Compose State，自动重组。
    ThemePrefs.load(LocalContext.current)
    // 启动稳定标记：能撑到这一帧之后就算这次起完整了，下次启动不再清壁纸
    val bootContext = LocalContext.current
    LaunchedEffect(Unit) {
        delay(2500)
        runCatching {
            java.io.File(bootContext.filesDir, com.re.music.MainActivity.BOOT_OK_FILE).createNewFile()
            // 归零「连续没起完整」的计数，否则几次正常的快进快出会攒到阈值，把壁纸误删
            java.io.File(bootContext.filesDir, com.re.music.MainActivity.BOOT_ATTEMPT_FILE)
                .takeIf { it.exists() }?.writeText("0")
        }
    }
    RemusicTheme {
        AppShell()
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
private fun AppShell() {
    val colors = MiuixTheme.colorScheme

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    // NavItem 存 symbol（非 composable），Painter / ImageVector 在渲染处按需转换。
    val items = listOf(
        NavItem("曲库", MiuixIcons.Symbol.Music1),
        NavItem("文件夹", MiuixIcons.Symbol.Folder),
        NavItem("设置", MiuixIcons.Symbol.Settings),
    )
    val pagerState = rememberPagerState(pageCount = { items.size })
    val scope = rememberCoroutineScope()
    var selected by remember { mutableIntStateOf(0) }

    // 长按曲目弹出的操作表：visible 控制显隐，cachedTrack 保留内容供退场动画用
    var sheetVisible by remember { mutableStateOf(false) }
    var sheetTrack by remember { mutableStateOf<Track?>(null) }

    // 播放队列弹层（lab42）：和 Melox 一样是挂在 Scaffold 上的贴底抽屉，不是二级页
    var queueOpen by remember { mutableStateOf(false) }

    // A7 push 页：进入时下层缩放变暗、上层从右侧滑入并带圆角裁切
    var pushRoute by remember { mutableStateOf<PushRoute?>(null) }
    // 搜索页的关键词与结果：必须挂在这么高的层上。搜索页进播放页时会整页退出组合，
    // 页面内的 remember 会被销毁，返回就只能重搜（这是之前「点完歌回去搜索结果没了」的原因）。
    val searchSession = remember { SearchSession() }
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
    // 进新页：把当前页压栈，返回时按栈回退
    // 分两种情况：
    // 1) 从外壳（首页/设置）进：pushVisible 由 false 变 true，靠下面的弹簧驱动整段进场。
    // 2) 已经在二级页上再进一层（播放页 → 音效广场）：pushVisible 一直是 true，
    //    光换 route 会让新页原地「闪现」、旧页同时消失。这时把旧页留作底层，
    //    用 entryProgress 单独驱动一次 0→1 的滑入。
    val openPush: (PushRoute) -> Unit = { route ->
        val prev = pushRoute
        if (prev == null) {
            pushRoute = route
            pushVisible = true
        } else {
            pushStack.add(prev)
            underRoute = prev
            pushRoute = route
            scope.launch {
                entryProgress.snapTo(0f)
                entryProgress.animateTo(1f, pushSpring)
                // 进场落位后撤掉底板：少一层页面持续重组，预返回仍从 pushStack 取目标页
                if (pushRoute == route && underRoute == prev) underRoute = null
            }
        }
    }
    // 退一层：有上一级就把它放到底层，当前页滑出的同时它就露出来，一次滑到位
    // 播放页 sheet 的独立进度（lab19）：0 = 停在底部（等同迷你播放器位置），1 = 全屏。
    // 跟手时拖多少就多少，松手再由 sheetSpring 收口；其它 push 页完全不看这个值。
    val sheetProgress = remember { Animatable(1f) }
    var sheetDragging by remember { mutableStateOf(false) }
    // 跟手期间的实时进度：直接写状态，不走 Animatable（每帧一次 snapTo 会排队、拖起来黏手）
    var sheetFollow by remember { mutableFloatStateOf(0f) }
    val closePush: () -> Unit = {
        if (pushStack.isNotEmpty()) {
            underRoute = pushStack.removeAt(pushStack.lastIndex)
        }
        // 播放页退出时进度也一起往下走，否则几何停在 1、页面会瞬间消失
        if (pushRoute is PushRoute.TrackPage) {
            sheetDragging = false
            scope.launch { sheetProgress.animateTo(0f, sheetSpring) }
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
    var gestureProgress by remember { mutableStateOf(-1f) }
    var gestureStartY by remember { mutableStateOf(0f) }
    var gestureTouchY by remember { mutableStateOf(0f) }
    var gestureEdge by remember { mutableStateOf(BackEventCompat.EDGE_LEFT) }
    // 松手提交阶段：committing=true 时几何走“滑行到站”分支，commit 是线性时间比 0..1，
    // commitStartRemain 记住松手瞬间的「页面剩余度」，保证接续处不跳。
    var gestureCommitting by remember { mutableStateOf(false) }
    var commitStartRemain by remember { mutableStateOf(1f) }
    var gestureCommit by remember { mutableStateOf(0f) }

    fun resetGesture() {
        gestureProgress = -1f
        gestureCommitting = false
        commitStartRemain = 1f
        gestureCommit = 0f
        gestureStartY = 0f
        gestureTouchY = 0f
    }
    // 正常进出走弹簧动画；返回后目标页提升为顶层时直接归位，不重播滑入
    LaunchedEffect(pushVisible) {
        if (pushVisible && snapToTop) {
            snapToTop = false
            pushProgress.snapTo(1f)
        } else {
            pushProgress.animateTo(if (pushVisible) 1f else 0f, pushSpring)
        }
    }
    // 退场动画播完再释放页面内容：底层目标页提升为顶层，位置不变（进度已归位）
    // lab19：播放页还要等 sheetProgress 归零，否则进度停在半空时页面就没了。
    LaunchedEffect(pushVisible, pushProgress.value, sheetProgress.value) {
        val sheetDone = pushRoute !is PushRoute.TrackPage || sheetProgress.value == 0f
        if (!pushVisible && pushProgress.value == 0f && sheetDone) {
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
                pushRoute = null
            }
        }
    }

    // pager 真正落位后再同步选中态：点击时先变色（乐观更新），动画结束后以真实页为准
    LaunchedEffect(pagerState.currentPage) {
        selected = pagerState.currentPage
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
        PredictiveBackHandler(enabled = pushVisible && !queueOpen) { backEvents ->
            var primed = false
            try {
                backEvents.collect { ev ->
                    if (!primed) {
                        primed = true
                        gestureStartY = ev.touchY
                        gestureEdge = ev.swipeEdge
                        // 跟手开始就把返回目标页放到底层，缩小时透出的正是它（如播放页），不是曲库
                        underRoute = if (pushStack.isNotEmpty()) pushStack.removeAt(pushStack.lastIndex) else null
                    }
                    gestureProgress = ev.progress.coerceIn(0f, 1f)
                    gestureTouchY = ev.touchY
                }
                // collect 正常结束 = 用户松手提交（或拉到头系统直接判定返回）：接着滑出去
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
                val restore = underRoute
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
    } else {
        BackHandler(enabled = pushVisible && !queueOpen) {
            closePush()
        }
    }
    BackHandler(enabled = !pushVisible && selected != 0 && !queueOpen) {
        selected = 0
        scope.launch {
            pagerState.animateScrollToPage(0, animationSpec = pageSpring)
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
    val wallpaperOn = ThemePrefs.wallpaperPathValue.let {
        it.isNotBlank() && java.io.File(it).exists()
    }

    // 顶栏背后要采样的内容层：先画页面底色，再画内容。
    // 低于 Android 13 的设备返回 null，所有玻璃表面自动退回实色。
    val backdropRaw: LayerBackdrop? = rememberGlassBackdrop(colors.background)

    // 壁纸开启时整条玻璃链路关掉（所有玻璃表面拿到的就是这个值）。
    // 原因：采样层会把整张壁纸 Bitmap 圈进同一棵子树，miuix 的 textureBlur 走 AGSL
    // RuntimeShader + RenderEffect，部分机型（含本机澎湃OS）在这一步直接把进程带走，
    // 而且崩在重绘/启动阶段，连崩溃兜底都写不出栈。
    // 退回实色兜底不影响可读性，只是少了毛玻璃——稳定性优先。
    val backdrop: LayerBackdrop? = if (wallpaperOn) null else backdropRaw
    // 玻璃材质统一入口（lab12）：算完就写进 holder，全站卡片/工具栏默认从这里取，
    // 不用逐页加参数；壁纸模式下这里就是 null，所有玻璃表面自动退实色。
    // 只在真的换了实例时才写：在组合里反复写 snapshot state 会把自己标脏。
    if (com.re.music.ui.design.GlassBackdropHolder.current !== backdrop) {
        com.re.music.ui.design.GlassBackdropHolder.current = backdrop
    }

    // 宽屏分支（≥600dp 用 NavigationRail 替掉底栏，对齐参考里的 isWideScreen）
    val isWide = LocalConfiguration.current.screenWidthDp >= 600
    val railWidth = 80.dp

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
    var tracks by remember { mutableStateOf<List<Track>>(emptyList()) }
    var folders by remember { mutableStateOf<List<MusicFolder>>(emptyList()) }
    var scanning by remember { mutableStateOf(false) }
    var scanTick by remember { mutableIntStateOf(0) }
    // 只有设置页那一行主动触发的扫描才转圈 + 完成后 toast；冷启动和规则页重扫不打扰用户。
    var rescanRequested by remember { mutableStateOf(false) }
    // 扫描时从曲库剔掉的「未解密加密文件」数，设置页解锁入口拿它显示引导
    var skippedEncrypted by remember { mutableIntStateOf(0) }
    // 扫描规则改了要重扫（scanTick）＋让设置页那行副标题刷新（scanRuleTick）。
    // settings 是普通对象，读它的属性不会触发重组，所以用这个计数当 key。
    var scanRuleTick by remember { mutableIntStateOf(0) }
    // 曲库就绪后触发一轮封面/歌词联网匹配（冷启动回填 + 扫描完成后各一次）
    var metaMatchTick by remember { mutableIntStateOf(0) }
    // 倍速与睡眠定时的档位表：设置页点一下切一档，不弹二级面板
    val speedLevels = remember { listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f) }
    var speedIndex by remember {
        val saved = settings.playbackSpeed
        val idx = speedLevels.indexOfFirst { kotlin.math.abs(it - saved) < 0.001f }
        mutableIntStateOf(if (idx >= 0) idx else 2)
    }
    val sleepLevels = remember { listOf(0, 15, 30, 45, 60, 90, 120) }
    var sleepIndex by remember { mutableIntStateOf(0) }
    var sleepMinutes by remember { mutableIntStateOf(0) }
    // 选同一个档位也要重置倒计时：sleepMinutes 值没变，光靠它做 key 的
    // LaunchedEffect 不会重启，用户「再点一次 30 分钟想重新计时」会毫无反应。
    var sleepRestart by remember { mutableIntStateOf(0) }

    // 播放页封面形状：0 默认 / 1 圆角矩形 / 2 圆形（落盘，重启保留）
    var coverShape by remember { mutableIntStateOf(settings.coverShape) }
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
            settings.soundStyleId = SoundStyles.OFF_ID
            soundStyleId = SoundStyles.OFF_ID
        }
    }

    /** 系统均衡器总开关：设置页那一行和音效广场里的开关共用这一份逻辑。 */
    val toggleSystemEq: (Boolean) -> Unit = { on ->
        // 子开关（PresetEq.eqEnabled）也要跟着总开关走：
        // 只开总开关而子开关是关的，照样听不出变化；关的时候也应该把子开关一起关掉，
        // 否则界面上「均衡器」那颗开关读的是 eqActive（= enabled && eqEnabled），会一直亮着。
        eq.updateEqEnabled(on)
        settings.eqEnabled = on
        eq.setEnabled(context, on)
        // 只有系统那层真的挂上了才让 DSP 退出，否则两头都空
        if (on) closeDspStyle()
    }
    val accounts = remember { AccountStore(context) }
    // 播放回传：只负责"队列 + 发送"，是否启用由 SettingsStore.reportEnabled 决定
    val reporter = remember { ScrobbleReporter(context, accounts, settings) }
    // 设置项本身不是 Compose 状态，直接读 prefs 拨完开关界面不会动（v0.15.78 修）：
    // 用一个本地状态做单一事实来源，写入时两处一起更新
    var reportOn by remember { mutableStateOf(settings.reportEnabled) }
    val scriptStore = remember { ScriptStore(context).also { it.ensureBuiltins() } }
    val lxStore = remember { LxSourceStore(context) }
    // 音源健康度：SharedPreferences 持久化熔断状态，注入数据层避免它直接依赖 Context
    remember(context) {
        val hp = context.applicationContext.getSharedPreferences("remusic_source_health", android.content.Context.MODE_PRIVATE)
        SourceHealth.store = object : SourceHealth.Store {
            override fun load() = SourceHealth.Codec.decode(hp.getString("data", null))
            override fun save(records: Map<String, SourceHealth.Record>) =
                hp.edit().putString("data", SourceHealth.Codec.encode(records)).apply()
        }
        SourceHealth.init()
        true
    }

    // 收藏读写：SettingsStore 落盘，这里加个计数触发重组
    var favoriteTick by remember { mutableStateOf(0) }
    val favoriteTracks = remember(tracks, favoriteTick) {
        val ids = settings.favorites()
        tracks.filter { it.id in ids }
    }
    LaunchedEffect(Unit) {
        // 音效风格：PlaybackService 里也会恢复一次（它可能先于 App 被拉起）
        if (settings.soundStyleId == SoundProfile.CUSTOM_ID) {
            // 「自定义」没有对应的 SoundStyle，只能从精调快照恢复
            if (!SoundProfile.restoreTuning(settings.soundTuning)) SoundProfile.disable()
        } else {
            SoundProfile.restore(settings.soundStyleId)
        }
        soundStyleId = settings.soundStyleId

        // 系统 effect 与 DSP 只能留一条链（v-1.0.1）。
        //
        // 旧版本会把「DSP 风格」和「系统响度/均衡器」同时恢复，等于两层叠加；
        // 升级过来的用户 SharedPreferences 里可能还留着 loudnessMb=200（全景声那档），
        // 冷启动一恢复就是「明明关了音效还有电流声」。所以这里以 DSP 为准做一次收敛：
        // 只要选了任何 DSP 风格，系统那套一律旁路掉。
        if (settings.soundStyleId != SoundStyles.OFF_ID) {
            eq.bypass()
            settings.loudnessMb = 0
            settings.virtualizerOn = false
            settings.eqEnabled = false
        } else {
            if (settings.eqEnabled) eq.setEnabled(context, true)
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
        // 「我的歌单」台账：账号同步 / 导入都写这里，早点把文件位置定下来
        MyPlaylistStore.init(context)
        true
    }

    val player = remember(context) { PlaybackController(context) }
    // 倍速 / 淡入淡出按落盘值摆回去。
    //
    // 这两个以前只在内存里：重启后倍速回 1.0×、淡入淡出变关，而设置页上明明写着用户开过。
    // 倍速要在 connect 之前写进字段 —— 连接完成时 connect() 会用 speed 组装 PlaybackParameters；
    // 就算晚于连接写也没问题，setSpeed 会立刻再写一次控制器。
    LaunchedEffect(player) {
        player.setSpeed(settings.playbackSpeed)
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
    // 首次进入的说明弹窗：带免责声明的新版用独立键 intro_v2_accepted，
    // 老用户身上的 intro_accepted 早就是 true，沿用旧键就永远不弹了（v0.15.79）
    var introSeen by remember { mutableStateOf(settings.introV2Accepted) }
    // 上次崩溃的堆栈：启动时读一次（IO 线程读文件），有就弹一屏可复制的记录（v0.15.83）
    var crashText by remember { mutableStateOf<String?>(null) }
    val pickHomeWallpaper = rememberHomeWallpaperPicker { uri -> cropUri = uri }

    LaunchedEffect(Unit) {
        crashText = withContext(Dispatchers.IO) { readCrashLog(context) }
    }

    // 跟随封面：当前曲目一换就异步取封面主色，写进 ThemePrefs 触发换主题（带插值渐变）。
    val themeSource by derivedStateOf { ThemePrefs.sourceValue }
    LaunchedEffect(player.current?.id, themeSource) {
        if (themeSource != 1) return@LaunchedEffect // 1 = 跟随封面
        val track = player.current ?: return@LaunchedEffect
        val argb = coverSeedFor(context, track.albumId, track.path, track.coverUrl)
        if (argb != null) ThemePrefs.setCoverSeed(argb)
    }
    val recentTracks = remember(tracks, recentsTick) {
        settings.recents().mapNotNull { id -> tracks.firstOrNull { it.id == id } }
    }
    DisposableEffect(player) {
        player.connect()
        onDispose { player.release() }
    }
    // 播放中每 500ms 回填进度；进度每 2 秒落一次盘，暂停/切歌时再补一次
    LaunchedEffect(player.isPlaying) {
        var tick = 0
        while (player.isPlaying) {
            player.syncProgress()
            if (tick % 4 == 0) {
                player.current?.let { settings.saveProgress(it.id, player.positionMs) }
            }
            tick++
            kotlinx.coroutines.delay(500)
        }
        player.current?.let { settings.saveProgress(it.id, player.positionMs) }
    }

    // 歌词：只在播放页加载，切换曲目时重新读同名 .lrc
    var lyrics by remember { mutableStateOf<List<LyricLine>>(emptyList()) }

    // 副标题跟着真实库走：曲目数、专辑数、目录数
    val subtitles = remember(tracks, folders) {
        listOf(
            "共 ${tracks.size} 首 · 本地 ${tracks.map { it.album }.distinct().size} 张专辑",
            "已扫描 ${folders.size} 个目录",
            "本地曲库 · ${tracks.size} 首 · ${tracks.map { it.album }.distinct().size} 张专辑",
        )
    }

    LaunchedEffect(granted, scanTick) {
        if (!granted) {
            // 没授权时点扫描行不会真的扫，别让「转圈 + 待 toast」状态残留到下次
            rescanRequested = false
            return@LaunchedEffect
        }
        // 每次扫描都重新读一遍规则：用户在「扫描规则」页改动后只需要 scanTick++，
        // 不必把 minDuration / excludedFolders 复制成 Compose State 再同步。
        val rules = MediaStoreScanner.Rules(
            minDurationMs = settings.minDurationSec * 1000L,
            excludedFolders = settings.excludedFolders,
        )
        // 先拿上次的结果垫上，别让大曲库用户等几秒白屏
        if (tracks.isEmpty()) {
            val cached = MediaStoreScanner.loadCache(context, rules)
            if (cached.isNotEmpty()) {
                tracks = cached + UnlockRepository.listUnlocked(context)
                folders = MediaStoreScanner.foldersOf(cached)
            }
        }
        scanning = true
        val scanned = MediaStoreScanner.scan(context, rules)
        skippedEncrypted = MediaStoreScanner.lastSkippedEncrypted
        val unlockedTracks = UnlockRepository.listUnlocked(context)
        tracks = scanned + unlockedTracks
        folders = MediaStoreScanner.foldersOf(scanned)
        MediaStoreScanner.saveCache(context, scanned)
        scanning = false
        if (rescanRequested) {
            rescanRequested = false
            android.widget.Toast.makeText(
                context,
                "曲库扫描完成 · ${scanned.size} 首 · ${folders.size} 个目录",
                android.widget.Toast.LENGTH_SHORT,
            ).show()
        }
        metaMatchTick++
    }

    // ---- 本地曲目联网元数据匹配（封面 + 歌词）----
    // 匹配结果只改展示字段，通过这个函数把最新 Track 同步到曲库列表、播放队列和当前播放页。
    fun applyMeta(updated: com.re.music.data.Track) {
        tracks = tracks.map { if (it.id == updated.id) updated else it }
        player.applyTrackMeta(updated)
        val route = pushRoute
        if (route is PushRoute.TrackPage && route.track.id == updated.id) {
            pushRoute = route.copy(track = updated)
        }
    }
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
        val patch = HashMap<Long, com.re.music.data.Track>()
        for (t in tracks) {
            if (t.onlineId.isNotBlank()) continue
            val cached = LocalMatcher.cached(context, t)
            if (cached != null) patch[t.id] = merged(t, cached)
        }
        if (patch.isNotEmpty()) {
            tracks = tracks.map { patch[it.id] ?: it }
            patch.values.forEach { player.applyTrackMeta(it) }
            val route = pushRoute
            val now = (route as? PushRoute.TrackPage)?.track?.let { patch[it.id] }
            if (route is PushRoute.TrackPage && now != null) pushRoute = route.copy(track = now)
        }
        // 2) 未匹配的后台串行补齐：限总量 + 间隔，避免冷启动对整库狂发请求
        withContext(Dispatchers.IO) {
            var done = 0
            for (t in tracks.filter { it.onlineId.isBlank() && !it.metaMatched }) {
                if (!isActive || done >= 40) break
                val m = LocalMatcher.match(context, t)
                if (m != null) {
                    withContext(Dispatchers.Main) { applyMeta(merged(t, m)) }
                    done++
                }
                yield()
                kotlinx.coroutines.delay(150)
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

    // 睡眠定时：改一次就重置倒计时，到点只暂停不切播放态
    LaunchedEffect(sleepMinutes, sleepRestart) {
        if (sleepMinutes > 0) {
            delay(sleepMinutes * 60_000L)
            player.pause()
            sleepMinutes = 0
            sleepIndex = 0
        }
    }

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

    // 播放页显示的曲目变了就换歌词：
    // 在线曲目走源接口；本地曲目先读同名 .lrc，没有则用联网匹配到的歌词（缓存优先、在线兜底）。
    // key 用曲目 id（不是整个 pushRoute）：匹配回填会重建 pushRoute，但同一首不该重复取词
    val lyricTrackId = (pushRoute as? PushRoute.TrackPage)?.track?.id ?: -1L
    LaunchedEffect(lyricTrackId, metaMatchTick) {
        val route = pushRoute
        lyrics = if (route is PushRoute.TrackPage) {
            // 用曲库里的最新副本：匹配回填后 onlineId/封面可能刚写入，route.track 还是旧的
            val track = tracks.firstOrNull { it.id == route.track.id } ?: route.track
            if (track.onlineId.isNotBlank()) {
                runCatching {
                    OnlineSearch.lyrics(
                        OnlineSong(
                            source = runCatching { Source.valueOf(track.onlineSource) }.getOrDefault(Source.NETEASE),
                            id = track.onlineId,
                            title = track.title,
                            artist = track.artist,
                            album = track.album,
                            durationMs = track.durationMs,
                            extra = track.onlineExtra,
                        ),
                    )
                }.getOrDefault(emptyList())
            } else {
                val localLrc = LyricsLoader.load(context, track.path, track.title, track.artist)
                if (localLrc.isNotEmpty()) {
                    localLrc
                } else {
                    // 本地无同名 .lrc：读联网歌词缓存；没有则现匹配现取（匹配器内部已限流/落盘）
                    val cached = LocalMatcher.cachedLyrics(context, track)
                    if (cached.isNotEmpty()) {
                        cached
                    } else {
                        val match = LocalMatcher.match(context, track)
                        if (match != null) applyMeta(merged(track, match))
                        LocalMatcher.lyrics(context, track, match)
                    }
                }
            }
        } else {
            emptyList()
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
        start = if (isWide) railWidth + 8.dp else 0.dp,
        top = statusTop + TopBarMetrics.collapsedHeight + TopBarMetrics.largeTitleArea + 8.dp,
        bottom = if (isWide) {
            navBottom + 8.dp + MiniPlayerHeight + 12.dp
        } else {
            navBottom + 8.dp + GlassBarMetrics.height + 8.dp + MiniPlayerHeight + 12.dp
        },
    )

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(colors.background),
        ) {
            // 下层内容：**不缩放**。
            // 以前这里按 pushProgress 把整层缩到 0.94 做「上一层压下去」的层次感，
            // 但预测性返回时顶层卡片自己就在缩，下层再跟着缩/松手后弹回 1.0，
            // 屏幕上同时有两套缩放在动，看着很别扭（用户反馈："下面的也会跟着缩放，好不舒服"）。
            // 现在只有顶层卡片缩放，下层始终满屏不动——和系统返回手势的观感一致。
            Row(Modifier.fillMaxSize()) {
                if (isWide) {
                    NavigationRail {
                        items.forEachIndexed { index, item ->
                            NavigationRailItem(
                                selected = selected == index,
                                onClick = {
                                    if (index != selected) {
                                        selected = index
                                        scope.launch {
                                            pagerState.animateScrollToPage(index, animationSpec = pageSpring)
                                        }
                                    }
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
                    ) { page ->
                        when (page) {
                            0 -> LibraryPage(
                                tracks = tracks,
                                listState = listStates[0],
                                contentPadding = pagePadding,
                                collapse = collapse.value,
                                isScanning = scanning,
                                onRequestPermission = { launcher.launch(requestedPermissions) },
                                onOpenSearch = {
                                    openPush(PushRoute.Search)
                                },
                                onOpenAllSongs = {
                                    openPush(PushRoute.AllSongs)
                                },
                                // v0.15.47：原来的「文件夹」入口点了没反应 —— 它只改了
                                // selected（底部导航高亮），没切 pager，画面根本没动。现在换成
                                // 「我的歌单」并走 push，不再经手 tab 索引。
                                onOpenMyPlaylists = { openPush(PushRoute.MyPlaylists) },
                                myPlaylistCount = MyPlaylistStore.all().size,
                                onOpenDiscover = {
                                    openPush(PushRoute.Discover)
                                },
                                onOpenCharts = {
                                    openPush(PushRoute.Charts)
                                },
                                onOpenPlaylists = {
                                    openPush(PushRoute.Playlists)
                                },
                                onOpenFavorites = {
                                    openPush(PushRoute.Favorites)
                                },
                                onOpenPlaylist = { source, id ->
                                    openPush(PushRoute.OnlinePlaylist(source, id))
                                },
                                onPlayTracks = { list, index ->
                                    player.playAll(list, index)
                                    openPush(PushRoute.TrackPage(list[index]))
                                },
                                recent = recentTracks,
                                onTrackLongPress = {
                                    sheetTrack = it
                                    sheetVisible = true
                                },
                                onTrackOpen = {
                                    val index = tracks.indexOf(it)
                                    player.playAll(tracks, if (index >= 0) index else 0)
                                    openPush(PushRoute.TrackPage(it))
                                },
                            )
                            1 -> FoldersPage(
                                folders = folders,
                                listState = listStates[1],
                                contentPadding = pagePadding,
                                onOpen = { folder ->
                                    openPush(PushRoute.FolderPage(folder))
                                },
                                onOpenSearch = { openPush(PushRoute.Search) },
                            )
                            else -> SettingsPage(
                                listState = listStates[2],
                                contentPadding = pagePadding,
                                backdrop = backdrop,
                                trackCount = tracks.size,
                                albumCount = tracks.map { it.album }.distinct().size,
                                folderCount = folders.size,
                                versionName = versionName,
                                onRescan = { rescanRequested = true; scanTick++ },
                                rescanning = rescanRequested && scanning,
                                soundStyleName = SoundStyles.byId(soundStyleId)?.name ?: "原声",
                                onOpenSoundEffects = { openPush(PushRoute.SoundEffects) },
                                reportSummary = if (reportOn) {
                                    val last = settings.reportLastResult
                                    if (last.isBlank()) "已开启 · 还没发过" else "已开启 · $last"
                                } else {
                                    "默认关闭 · 只上报在线曲目"
                                },
                                onOpenReport = { openPush(PushRoute.Report) },
                                onOpenUnlock = {
                                    openPush(PushRoute.Unlock)
                                },
                                onOpenAccounts = {
                                    openPush(PushRoute.Accounts)
                                },
                                onOpenPlugins = {
                                    openPush(PushRoute.Plugins)
                                },
                                onOpenDownloads = {
                                    openPush(PushRoute.Downloads)
                                },
                                onOpenSources = {
                                    openPush(PushRoute.Sources)
                                },
                                personalizeSummary = "${ThemePrefs.modeLabel()} · ${
                                    if (ThemePrefs.sourceValue == 4) "#" + String.format(
                                        "%06X",
                                        ThemePrefs.customSeedValue and 0xFFFFFF
                                    ) else ThemePrefs.presetLabel()
                                }",
                                onOpenPersonalize = { openPush(PushRoute.Personalize) },
                                onOpenGlassLab = { openPush(PushRoute.GlassLab) },
                                scanRuleSummary = remember(scanRuleTick, tracks.size) {
                                    settings.scanRuleSummary()
                                },
                                onOpenScanRules = { openPush(PushRoute.ScanRules) },
                                onPickImage = pickImageColor,
                                onPickWallpaper = pickWallpaperColor,
                                speedLabel = formatSpeed(speedIndex),
                                speedValue = speedLevels[speedIndex],
                                onSelectSpeed = { v ->
                                    val idx = speedLevels.indexOfFirst { kotlin.math.abs(it - v) < 0.001f }
                                    if (idx >= 0) {
                                        speedIndex = idx
                                        player.setSpeed(v)
                                    }
                                },
                                sleepLabel = if (sleepMinutes == 0) "关闭" else "$sleepMinutes 分钟",
                                sleepValue = sleepMinutes,
                                onSelectSleep = { m ->
                                    // 同档位再点一次 = 重新计时（见 sleepRestart 的说明）
                                    if (m == sleepMinutes && m > 0) sleepRestart++
                                    sleepMinutes = m
                                },
                                unlockSummary = remember(unlockTick, allFilesGranted, skippedEncrypted) {
                                    // 扫描时剔掉的未解密文件优先提示：它们就是「点了播不了」的那批，
                                    // 让用户一眼知道要去解锁页，而不是以为曲库少歌了。
                                    if (skippedEncrypted > 0) {
                                        "曲库外有 $skippedEncrypted 个加密文件待解锁 · 点此处理"
                                    } else {
                                        settings.unlockSummary(allFilesGranted)
                                    }
                                },
                                allFilesLabel = if (allFilesGranted) "已授予" else "未授予",
                                onOpenAllFiles = {
                                    runCatching {
                                        context.startActivity(
                                            AllFilesAccess.intent(context)
                                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                        )
                                    }
                                },
                            )
                        }
                    }

                    GlassTopBar(
                        title = items[selected].label,
                        subtitle = subtitles[selected],
                        collapse = { collapse.value },
                        bandAlpha = { bandRamp.value },
                        backdrop = backdrop,
                        modifier = Modifier.align(Alignment.TopCenter),
                        actions = {
                            // 搜索只在「曲库」这一页收进顶栏：搜索条随上滑折叠成图标。
                            // 其它页（文件夹 / 设置）不显示搜索；设置页右上角换成「关于」。
                            when (selected) {
                                0 -> IconButton(
                                    onClick = { openPush(PushRoute.Search) },
                                    enabled = collapse.value > 0.35f,
                                    modifier = Modifier.graphicsLayer {
                                        alpha = ((collapse.value - 0.3f) / 0.7f).coerceIn(0f, 1f)
                                    },
                                ) {
                                    Icon(
                                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Search),
                                        contentDescription = "搜索",
                                        modifier = Modifier.size(24.dp),
                                        tint = MiuixTheme.colorScheme.onBackground,
                                    )
                                }
                                2 -> IconButton(onClick = { openPush(PushRoute.About) }) {
                                    Icon(
                                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Info),
                                        contentDescription = "关于",
                                        modifier = Modifier.size(22.dp),
                                        tint = MiuixTheme.colorScheme.onBackground,
                                    )
                                }
                            }
                        },
                    )

                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            // lab20：播放页升起时胶囊不再下沉/变透明——它就待在原位被 sheet 盖住，
                            // 之前那层"淡出 + 下移"正是"一大块慢慢透明挪走"的观感来源。
                            .padding(horizontal = 12.dp),
                    ) {
                        // 滑动切歌时的目标预览：从队列里取当前曲目前后各一首
                        val queueList = player.queue
                        val currentIndexInQueue = player.current?.let { now ->
                            queueList.indexOfFirst { it.id == now.id }
                        } ?: -1
                        val nextTrack = if (queueList.isNotEmpty() && currentIndexInQueue >= 0) {
                            queueList.getOrNull(currentIndexInQueue + 1)
                                ?: if (queueList.size > 1) queueList.first() else null
                        } else {
                            null
                        }
                        val previousTrack = if (queueList.isNotEmpty() && currentIndexInQueue >= 0) {
                            queueList.getOrNull(currentIndexInQueue - 1)
                                ?: if (queueList.size > 1) queueList.last() else null
                        } else {
                            null
                        }
                        MiniPlayer(
                            track = player.current ?: tracks.firstOrNull() ?: SampleLibrary.nowPlaying,
                            isPlaying = player.isPlaying,
                            progress = {
                                if (player.durationMs > 0) {
                                    (player.positionMs.toFloat() / player.durationMs.toFloat())
                                        .coerceIn(0f, 1f)
                                } else {
                                    0f
                                }
                            },
                            onTogglePlay = { player.togglePlay() },
                            onPrevious = { player.previous() },
                            onNext = { player.next() },
                            favorite = player.current?.let { it.id > 0L && settings.isFavorite(it.id) } ?: false,
                            onToggleFavorite = {
                                player.current?.let {
                                    if (it.id > 0L) {
                                        settings.toggleFavorite(it.id)
                                        favoriteTick++
                                    }
                                }
                            },
                            onOpen = {
                                val playing = player.current
                                if (playing != null && pushRoute !is PushRoute.TrackPage) {
                                    sheetDragging = false
                                    scope.launch {
                                        sheetProgress.snapTo(0f)
                                        openPush(PushRoute.TrackPage(playing))
                                        sheetProgress.animateTo(1f, sheetSpring)
                                    }
                                }
                            },
                            // 胶囊右侧队列入口（lab40）：上/下一首按钮已去掉，队列从这里进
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
                                            sheetProgress.animateTo(1f, sheetSpring)
                                        } else {
                                            sheetProgress.animateTo(0f, sheetSpring)
                                            if (pushRoute is PushRoute.TrackPage) pushVisible = false
                                        }
                                    }
                                }
                            },
                            backdrop = backdrop,
                            nextTrack = nextTrack,
                            previousTrack = previousTrack,
                        )
                        Spacer(Modifier.height(8.dp))
                        if (!isWide) {
                            GlassNavBar(
                                items = items,
                                selectedIndex = selected,
                                onSelect = { index ->
                                    if (index != selected) {
                                        selected = index
                                        scope.launch {
                                            pagerState.animateScrollToPage(index, animationSpec = pageSpring)
                                        }
                                    }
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

            // push 遮罩：下层压暗，压到 0.28 灰度；跟手/提交时随卡片推开程度一起淡出
            if (pushRoute != null) {
                val scrimProgress = when {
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

            // push 页本体：顶层从右侧滑入；返回时底层先放好目标页，避免中途露出曲库
            val pushLayers = listOfNotNull(underRoute, pushRoute)
            pushLayers.forEachIndexed { index, route ->
                val isTop = index == pushLayers.lastIndex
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
                                    when {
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
                                                translationX = w * (1f - p)
                                                scaleX = 1f
                                                scaleY = 1f
                                                translationY = 0f
                                                alpha = 1f
                                            }
                                        }
                                    }
                                }
                                .clip(RoundedCornerShape(Radii.lg))
                        } else Modifier
                    )

                when (route) {
                    is PushRoute.TrackPage -> Box(
                        // lab24：下拉收起**只保留播放页自己那一套**（TrackDetailPage 的顶栏下拉，
                        // 它在自己的图层里做 translationY，页面自带的颜色底跟着一起走，不会
                        // 出现"面板不动把下层盖死"或收尾闪白）。这里原来还有一条"顶部 200dp 带
                        // 下滑"的重复手势，两套同时抢拖动：页内那套 14% 屏高就 pop，导致拖一下就
                        // 直接关、跟手感全无。已删除，外层只负责升起/落回的位移。
                        modifier = pageModifier,
                    ) {
                    // lab24：真因——播放页（TrackDetailPage）**自己就带「顶栏下拉收起」**：
                    // 它在自己的图层里做 translationY + 缩放 + 不透明底（colors.background），
                    // 所以往下拖时它整块走、底色也跟着走。我们在外面再铺一层实心底板，那层不吃
                    // 它内部的位移，就留在原地把曲库盖死（"看不到下层"），收尾又闪一下。
                    // 结论：外面不再铺任何底板，页面自带的底就是那张不透明面；这里只保留
                    // 「从胶囊升起时内容显影」，下拉期间恒为 1（不能再淡，否则又见半透明）。
                    Box(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                alpha = if (sheetDragging) {
                                    1f
                                } else {
                                    // entryProgress 只驱动「顶层新页」的滑入（播放页 → 音效广场）。
                                    // 底层播放页是这次进场的底板，绝不能跟着它一起淡出：
                                    // 否则进场第一帧顶层还在屏幕外（translationX = width）、
                                    // 底层 alpha 已是 0，中间露出曲库 —— 就是「闪一下」。
                                    val p = sheetProgress.value *
                                        (if (isTop) entryProgress.value.coerceIn(0f, 1f) else 1f)
                                    ((p - 0.05f) / 0.20f).coerceIn(0f, 1f)
                                }
                            },
                    ) {
                    TrackDetailPage(
                        track = route.track,
                        isPlaying = player.isPlaying,
                        positionMs = { player.positionMs },
                        durationMs = player.durationMs,
                        hasNext = player.hasNext,
                        hasPrevious = player.hasPrevious,
                        lyrics = lyrics,
                        currentIndex = if (player.queue.isEmpty()) {
                            tracks.indexOfFirst { it.id == route.track.id }.let { if (it < 0) 0 else it }
                        } else {
                            player.currentIndex
                        },
                        favorite = route.track.id > 0L && settings.isFavorite(route.track.id),
                        shuffle = player.shuffle,
                        repeatMode = player.repeatMode,
                        onCyclePlayMode = { player.cyclePlayMode() },
                        
                        sourceLabel = if (route.track.id > 0L) "来自 曲库" else "来自 在线",
                        speedLevels = speedLevels,
                        speedValue = speedLevels[speedIndex],
                        onSelectSpeed = { v ->
                            val idx = speedLevels.indexOfFirst { kotlin.math.abs(it - v) < 0.001f }
                            if (idx >= 0) {
                                speedIndex = idx
                                player.setSpeed(v)
                                // 落盘：冷启动 LaunchedEffect(player) 会把它读回来
                                settings.playbackSpeed = v
                            }
                        },
                        sleepLevels = sleepLevels,
                        sleepValue = sleepMinutes,
                        coverShape = coverShape,
                        onSelectSleep = { m ->
                            if (m == sleepMinutes && m > 0) sleepRestart++
                            sleepMinutes = m
                            val idx = sleepLevels.indexOfFirst { it == m }
                            if (idx >= 0) sleepIndex = idx
                        },
                        onToggleFavorite = {
                            settings.toggleFavorite(route.track.id)
                            favoriteTick++
                        },
                        onMore = {
                            sheetTrack = route.track
                            sheetVisible = true
                        },
                        onTogglePlay = { player.togglePlay() },
                        onNext = { player.next() },
                        onPrevious = { player.previous() },
                        onSeek = { ms -> player.seekTo(ms) },
                        onOpenQueue = {
                            queueOpen = true
                        },
                        onOpenEq = {
                            // 只把频段读数刷出来（refreshBands 内部会 ensureCreated），
                            // **不再自动打开系统均衡器**：一打开就等于和 DSP 风格同时染色。
                            // 要不要开由音效广场里那个开关决定，互斥也在那边处理。
                            eq.refreshBands()
                            openPush(PushRoute.Eq)
                        },
                        onBack = { closePush() },
                        // 几何由页面自己的下拉手势 + 外层的升起进度负责，这里只铺满
                        modifier = Modifier.fillMaxSize(),
                    )
                    }
                    }

                    is PushRoute.Accounts -> AccountsPage(
                        accountStore = accounts,
                        onBack = { closePush() },
                        modifier = pageModifier,
                    )

                    is PushRoute.Favorites -> FavoritesPage(
                        tracks = favoriteTracks,
                        onBack = { closePush() },
                        onOpen = { track ->
                            val index = tracks.indexOfFirst { it.id == track.id }
                            player.playAll(tracks, if (index >= 0) index else 0)
                            openPush(PushRoute.TrackPage(track))
                        },
                        modifier = pageModifier,
                    )

                    // 音效只有一个页面：设置里的「音效」和播放页右上角的调音图标
                    // 都落到同一个音效广场，风格与系统均衡器在一屏里平铺，不再分栏。
                    is PushRoute.Eq, is PushRoute.SoundEffects -> SoundEffectsPage(
                        eq = eq,
                        player = player,
                        currentStyleId = soundStyleId,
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
                            // 拖频段也算均衡器接管：开关落盘为开，DSP 风格让位
                            settings.eqEnabled = true
                            eq.setBandDb(index, db)
                            closeDspStyle()
                        },
                        onLoudness = { mb ->
                            settings.loudnessMb = mb
                            eq.setLoudness(mb)
                        },
                        // 兜底：出问题时一键把所有处理（含系统句柄）真关掉
                        onBypassAll = {
                            SoundProfile.disable()
                            settings.soundStyleId = SoundStyles.OFF_ID
                            settings.soundTuning = ""
                            soundStyleId = SoundStyles.OFF_ID
                            eq.bypass()
                            settings.eqEnabled = false
                            settings.loudnessMb = 0
                            settings.virtualizerOn = false
                        },
                        onBack = { closePush() },
                        modifier = pageModifier,
                    )

                    is PushRoute.Personalize -> PersonalizePage(
                        onBack = { closePush() },
                        onPickImage = pickImageColor,
                        onPickWallpaper = pickWallpaperColor,
                        onPickHomeWallpaper = pickHomeWallpaper,
                        coverShape = coverShape,
                        onSelectCoverShape = { v ->
                            coverShape = v
                            settings.coverShape = v
                        },
                        modifier = pageModifier,
                    )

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
                    )

                    is PushRoute.About -> AboutPage(
                        onBack = { closePush() },
                        modifier = pageModifier,
                    )

                    is PushRoute.GlassLab -> GlassLabPage(
                        onBack = { closePush() },
                        modifier = pageModifier,
                    )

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

                    is PushRoute.Plugins -> PluginsPage(
                        store = scriptStore,
                        onBack = { closePush() },
                        modifier = pageModifier,
                    )

                    is PushRoute.Downloads -> DownloadsPage(
                        onBack = { closePush() },
                        modifier = pageModifier,
                    )

                    is PushRoute.Charts -> Box(pageModifier) {
                        ChartsPage(
                            onBack = { closePush() },
                            onPlayTracks = { list, index -> player.playAll(list, index) },
                            onAppendQueue = { player.appendToQueue(it) },
                            onPrependQueue = { list -> list.asReversed().forEach(player::prependToQueue) },
                            modifier = Modifier.fillMaxSize(),
                        )
                        PlaybackCapsule(
                            player = player,
                            settings = settings,
                            backdrop = backdrop,
                            favoriteTick = favoriteTick,
                            onFavoriteChanged = { favoriteTick++ },
                            onOpen = {
                                player.current?.let { openPush(PushRoute.TrackPage(it)) }
                            },
                            onQueue = { queueOpen = true },
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        )
                    }

                    is PushRoute.Discover -> Box(pageModifier) {
                        DiscoverPage(
                            onBack = { closePush() },
                            onOpenAccounts = {
                                openPush(PushRoute.Accounts)
                            },
                            onPlayTracks = { list, index -> player.playAll(list, index) },
                            onAppendQueue = { player.appendToQueue(it) },
                            onPrependQueue = { list -> list.asReversed().forEach(player::prependToQueue) },
                            modifier = Modifier.fillMaxSize(),
                        )
                        PlaybackCapsule(
                            player = player,
                            settings = settings,
                            backdrop = backdrop,
                            favoriteTick = favoriteTick,
                            onFavoriteChanged = { favoriteTick++ },
                            onOpen = {
                                player.current?.let { openPush(PushRoute.TrackPage(it)) }
                            },
                            onQueue = { queueOpen = true },
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        )
                    }

                    is PushRoute.OnlinePlaylist -> Box(pageModifier) {
                        OnlinePlaylistPage(
                            source = route.source,
                            id = route.id,
                            onBack = { closePush() },
                            // 在线歌单点歌**不跳播放页**（v0.15.55）：留在列表里看「正在播放」，
                            // 也不必每点一首就多压一层返回。队列由列表本身供给，上/下一首可用。
                            onPlayTracks = { list, index -> player.playAll(list, index) },
                            onAppendQueue = { player.appendToQueue(it) },
                            onPrependQueue = { list -> list.asReversed().forEach(player::prependToQueue) },
                            nowPlaying = player.current,
                            modifier = Modifier.fillMaxSize(),
                        )
                        // 胶囊叠在底部：列表页点完歌不跳页，但播放状态和上/下一首要够得着
                        PlaybackCapsule(
                            player = player,
                            settings = settings,
                            backdrop = backdrop,
                            favoriteTick = favoriteTick,
                            onFavoriteChanged = { favoriteTick++ },
                            onOpen = {
                                player.current?.let { openPush(PushRoute.TrackPage(it)) }
                            },
                            onQueue = { queueOpen = true },
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        )
                    }

                    is PushRoute.AllSongs -> AllSongsPage(
                        tracks = tracks,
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

                    is PushRoute.Sources -> SourcesPage(
                        store = lxStore,
                        onBack = { closePush() },
                        modifier = pageModifier,
                    )

                    is PushRoute.MyPlaylists -> MyPlaylistsPage(
                        onBack = { closePush() },
                        onOpen = { source, id -> openPush(PushRoute.OnlinePlaylist(source, id)) },
                        onOpenAccounts = { openPush(PushRoute.Accounts) },
                        onOpenDiscover = { openPush(PushRoute.Discover) },
                        modifier = pageModifier,
                    )

                    is PushRoute.Playlists -> Box(pageModifier) {
                        PlaylistsPage(
                            onBack = { closePush() },
                            onPlayTracks = { list, index -> player.playAll(list, index) },
                            onAppendQueue = { player.appendToQueue(it) },
                            onPrependQueue = { list -> list.asReversed().forEach(player::prependToQueue) },
                            nowPlaying = player.current,
                            modifier = Modifier.fillMaxSize(),
                        )
                        PlaybackCapsule(
                            player = player,
                            settings = settings,
                            backdrop = backdrop,
                            favoriteTick = favoriteTick,
                            onFavoriteChanged = { favoriteTick++ },
                            onOpen = {
                                player.current?.let { openPush(PushRoute.TrackPage(it)) }
                            },
                            onQueue = { queueOpen = true },
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        )
                    }

                    is PushRoute.Unlock -> UnlockScreen(
                        onBack = { closePush() },
                        onUnlocked = { newTracks ->
                            // 解锁产物直接进当前曲库队列，选完就能播
                            val existing = tracks.map { it.id }.toSet()
                            tracks = tracks + newTracks.filter { it.id !in existing }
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

                    is PushRoute.Search -> SearchScreen(
                        localTracks = tracks,
                        session = searchSession,
                        onBack = { closePush() },
                        onPlayLocal = { track ->
                            val index = tracks.indexOfFirst { it.id == track.id }
                            player.playAll(tracks, if (index >= 0) index else 0)
                            openPush(PushRoute.TrackPage(track))
                        },
                        onPlayOnline = { song, url ->
                            val track = onlineTrack(song, url)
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
                                    )
                                    android.widget.Toast.makeText(
                                        context,
                                        "已加入下载：${song.title}",
                                        android.widget.Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            }
                        },
                        modifier = pageModifier,
                    )

                    is PushRoute.FolderPage -> {
                        val folderTracks = tracks.filter {
                            it.path.substringBeforeLast('/') == route.folder.path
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
                            onTrackLongPress = {
                                sheetTrack = it
                                sheetVisible = true
                            },
                            modifier = pageModifier,
                        )
                    }
                }
            }
        }

        // 壁纸裁切预览：选完图先在这里确认构图，最顶层，盖住顶栏底栏
        // 必须放在 OverlayBottomSheet 之外：那个 sheet 收起时内容不组合，放里面就永远看不到
        val pendingCrop = cropUri
        if (pendingCrop != null) {
            WallpaperCropOverlay(
                uri = pendingCrop,
                onCancel = { cropUri = null },
                onDone = { path ->
                    cropUri = null
                    val old = ThemePrefs.wallpaperPathValue
                    ThemePrefs.setWallpaper(path)
                    if (old.isNotBlank() && old != path) runCatching { java.io.File(old).delete() }
                },
            )
        }

        // 上次崩溃的回执：启动时读到落盘的堆栈就弹，能复制 / 另存成文件
        // 与说明弹窗互斥，避免两屏 Dialog 叠在一起（崩溃优先，说明等下次再看）
        val pendingCrash = crashText
        if (pendingCrash != null) {
            CrashDialog(
                text = pendingCrash,
                onClose = {
                    crashText = null
                    clearCrashLog(context)
                },
            )
        }

        // 首次进入的说明：正文要滑到最后一行、并且满 10 秒，两个条件都满足才能点「确定」
        if (!introSeen && pendingCrash == null) {
            IntroDialog(
                onConfirm = {
                    introSeen = true
                    settings.introV2Accepted = true
                    // 老键一并写掉，避免以后换回旧逻辑又弹一次
                    settings.introAccepted = true
                },
            )
        }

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

        // 曲目操作表：Miuix 的 Overlay 组件，挂在 Scaffold 的弹层容器里。
        // 内容常驻、只切 show —— 收起时组合不被销毁，退场动画才能播完。
        OverlayBottomSheet(
            show = sheetVisible,
            onDismissRequest = { sheetVisible = false },
        ) {
            sheetTrack?.let { current ->
                TrackActionSheet(
                    track = current,
                    onDismiss = { sheetVisible = false },
                    onPlay = {
                        val index = tracks.indexOf(current)
                        player.playAll(tracks, if (index >= 0) index else 0)
                        sheetVisible = false
                    },
                    favorite = settings.isFavorite(current.id),
                    onToggleFavorite = {
                        settings.toggleFavorite(current.id)
                        favoriteTick++
                    },
                    // v0.15.48：下面两项以前只关菜单、什么都不做
                    onPlayNext = { player.playNext(current) },
                    onDownload = if (current.id < 0L && current.uri.startsWith("http")) {
                        {
                            DownloadManager.enqueue(
                                context = context,
                                url = current.uri,
                                title = current.title,
                                artist = current.artist,
                                source = current.onlineSource.ifBlank { "在线" },
                            )
                        }
                    } else {
                        null
                    },
                )
            }
        }
    }
}

/** 在线搜索结果 → 可播 Track。id 用「源 + 源内 id」派生并取负，和本地/解锁的 id 都错开。 */
/** 倍速标签统一成 1 位小数 + ×（0.75 这种两小时的保留两位）。 */
private fun formatSpeed(index: Int): String {
    val value = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)[index]
    val text = if (value == 0.75f || value == 1.25f) "%.2f".format(value) else "%.1f".format(value)
    return text + "×"
}

/** 在线曲目 → Track 的统一入口（实现挪到 data 层，页面侧也能直接用）。 */
private fun onlineTrack(song: OnlineSong, url: String): Track = OnlineTracks.of(song, url)

/**
 * push 页里的音乐胶囊（v0.15.56）。
 *
 * 以前胶囊只挂在下层 Tab 壳里，一旦压上 push 页（在线歌单详情 / 榜单 / 发现）就被整块盖住，
 * 用户在列表里点完歌，看不到在播什么、也按不到上下一首。这里把同一个胶囊叠在 push 页底部。
 * 页面本体改用 `Modifier.fillMaxSize()`，列表底部留白由各页自己加，免得最后一行被压住。
 */
@Composable
private fun PlaybackCapsule(
    player: PlaybackController,
    settings: SettingsStore,
    backdrop: LayerBackdrop?,
    favoriteTick: Int,
    onFavoriteChanged: () -> Unit,
    onOpen: () -> Unit,
    onQueue: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val current = player.current ?: return
    val favorite = remember(favoriteTick, current.id) {
        current.id > 0L && settings.isFavorite(current.id)
    }
    MiniPlayer(
        track = current,
        isPlaying = player.isPlaying,
        progress = {
            if (player.durationMs > 0) {
                (player.positionMs.toFloat() / player.durationMs.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
        },
        favorite = favorite,
        onTogglePlay = { player.togglePlay() },
        onPrevious = { player.previous() },
        onNext = { player.next() },
        onToggleFavorite = {
            if (current.id > 0L) {
                settings.toggleFavorite(current.id)
                onFavoriteChanged()
            }
        },
        onOpen = onOpen,
        onOpenQueue = onQueue,
        backdrop = backdrop,
        modifier = modifier,
    )
}


















