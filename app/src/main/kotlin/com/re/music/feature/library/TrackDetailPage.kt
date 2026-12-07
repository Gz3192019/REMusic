package com.re.music.feature.library

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.re.music.ui.design.glassPress
import com.re.music.ui.playback.DynamicFlowBackground
import com.re.music.ui.playback.rememberDynamicFlowBackgroundState
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.lerp
import kotlin.math.PI
import kotlin.math.sin
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.TextUnit
import com.re.music.data.LyricLine
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.filter
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import com.re.music.data.Track
import com.re.music.data.TrackText
import com.re.music.ui.design.Insets
import com.re.music.ui.design.GlassMotion
import com.re.music.ui.design.PlayerGlyphs
import com.re.music.ui.design.playerChrome
import com.re.music.ui.design.rememberMeloxHighlight
import com.re.music.ui.design.rememberPlayerChromeAlpha
import com.re.music.ui.design.boostSaturation
import com.re.music.ui.design.rememberArtworkColor
import com.re.music.ui.isInDarkTheme
import com.re.music.ui.shell.rememberAlbumArt
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ExpandMore1
import top.yukonga.miuix.kmp.icon.symbol.Favorites
import top.yukonga.miuix.kmp.icon.symbol.FavoritesFill
import top.yukonga.miuix.kmp.icon.symbol.NotesFill
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.icon.symbol.Pause
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.icon.symbol.Playlist
import top.yukonga.miuix.kmp.icon.symbol.Timer
import top.yukonga.miuix.kmp.icon.symbol.Tune
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 播放页（v0.15.16 按老版 Flutter REmusic 的 player_page 结构重做，再按 Miuix 打磨）。
 *
 * 老版结构原样保留：
 * 背景洗色 → 顶栏（收起 / 正在播放·专辑 / 更多 + 音效）→ 两页指示（封面 | 歌词）→
 * 封面页（大封面 + 标题/歌手 + 更多、进度条与时间、五键控制）→ 底部（心形、播放队列、
 * 倍速、定时、看歌词）。
 * 打磨点是数值和交互：封面带主色光晕、两页横滑、进度条是粗胶囊可点可拖、
 * 随机/循环两颗自绘图标与播放引擎联动。
 */
@Composable
fun TrackDetailPage(
    track: Track,
    isPlaying: Boolean,
    /** 进度用 lambda 传入：外壳不读 positionMs，避免播放中每 500ms 重组整个 AppShell。 */
    positionMs: () -> Long,
    durationMs: Long,
    hasNext: Boolean,
    hasPrevious: Boolean,
    lyrics: List<LyricLine> = emptyList(),
    currentIndex: Int = 0,
    favorite: Boolean = false,
    shuffle: Boolean = false,
    /** 0 = 关，1 = 列表循环，2 = 单曲循环。 */
    repeatMode: Int = 0,
    sourceLabel: String = "本地音乐",
    onToggleFavorite: () -> Unit = {},
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Long) -> Unit,
    onOpenQueue: () -> Unit = {},
    onOpenEq: () -> Unit = {},
    /** 单键三态：顺序 / 单曲循环 / 随机。 */
    onCyclePlayMode: () -> Unit = {},
    /** 倍速可选档位与当前值（底栏胶囊点开弹层选择）。 */
    speedLevels: List<Float> = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f),
    speedValue: Float = 1.0f,
    onSelectSpeed: (Float) -> Unit = {},
    /** 定时可选分钟数（0 = 关闭）与当前值。 */
    sleepLevels: List<Int> = listOf(15, 30, 45, 60, 90, 120),
    sleepValue: Int = 0,
    onSelectSleep: (Int) -> Unit = {},
    /** 播放页大封面形状：0 默认（原比例）/ 1 圆角矩形 / 2 圆形。 */
    coverShape: Int = 0,
    onMore: () -> Unit = {},
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val duration = if (durationMs > 0) durationMs else track.durationMs
    val art = rememberAlbumArt(track.albumId, track.path, track.coverUrl, track.matchedCoverUrl)
    val pagerState = rememberPagerState { 3 }
    val scope = rememberCoroutineScope()
    var showSpeedPicker by remember { mutableStateOf(false) }
    var showSleepPicker by remember { mutableStateOf(false) }

    // 顶栏下拉收起（老版行为）：跟手位移 + 松手回弹，超过 14% 屏高就 pop
    val dismissAnim = remember { Animatable(0f) }
    var dismissDrag by remember { mutableFloatStateOf(0f) }
    var dismissing by remember { mutableStateOf(false) }
    var stageHeight by remember { mutableFloatStateOf(1f) }
    val shownDismiss = if (dismissing) dismissAnim.value else dismissDrag
    val dismissT = (shownDismiss / (stageHeight * 0.42f)).coerceIn(0f, 1f)

    // lab30：撤掉 lab26 那套「播放中空闲 3 秒自动淡出顶栏/指示/底栏」。
    // 真机上它把唯一的「收起」入口也一起收走了，用户找不到回到曲库的路，底部的
    // 播放队列 / 倍速 / 定时 / 看歌词 也一起消失 —— 这种"聪明"得不偿失。
    // 现在 chrome 恒显示（保留 alpha 机制，之后若做成开关再启用）。
    val chromeVisible = true
    val chromeAlpha = rememberPlayerChromeAlpha(true)
    val wakeChrome: () -> Unit = {}
    val haptics = LocalHapticFeedback.current

    Box(
        modifier
            .fillMaxSize()
            .onSizeChanged { stageHeight = it.height.toFloat() }
            .graphicsLayer {
                translationY = shownDismiss
                val scale = 1f - dismissT * 0.055f
                scaleX = scale
                scaleY = scale
                // lab25：下拉过程中**恒不透明**。原来按 dismissT 淡到 0.68，
                // 手指拖到一半时页面下半截会透出底下的胶囊/底栏，看着就是"不透明底"。
                alpha = 1f
            }
            .background(colors.background),
    ) {
        // 取色洗底（全版本）：Melox 的播放页背景是「封面色提饱和 → 往背景色渐隐」。
        // 本项目此前低版本（无 RenderEffect）只能看到纯 background，没有跟封面有关的色；
        // 这里补一层取色渐变，Android 12 以下也有主题色可看，12+ 再叠模糊封面增强。
        // 顶部权重刻意压低（0.16 / 0.10）：顶栏文字压在背景上，取色一浓就糊。
        val dark = isInDarkTheme()
        val wash = rememberArtworkColor(art)?.boostSaturation(2.0f)
        if (wash != null) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to wash.copy(alpha = if (dark) 0.16f else 0.10f),
                            0.42f to wash.copy(alpha = if (dark) 0.34f else 0.26f),
                            1.0f to colors.background,
                        ),
                    ),
            )
        }

        // 动态流背景：Melox 的播放页背景不是「一张静态模糊封面」，而是每帧重算的多层流场
        //（5×5 网格扭曲 + 6 套模板 + 30fps + 逐帧抖动，纯 android.graphics 软件绘制，API 24 起可用）。
        // 整个模块从 Melox 的 ui/component/playback/DynamicFlowBackground.kt 移植，常量一个没改。
        // 它自己带一层上下遮罩，所以我们原来那层「模糊封面」不再需要。
        val flowState = rememberDynamicFlowBackgroundState()
        DynamicFlowBackground(
            state = flowState,
            artwork = art?.asAndroidBitmap(),
            animate = isPlaying,
            modifier = Modifier.fillMaxSize(),
            dark = isInDarkTheme(),
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.42f to colors.background.copy(alpha = 0.6f),
                        0.9f to colors.background,
                    ),
                ),
        )

        // 顶栏护底：背景取色 + 模糊封面在顶部会压低文字对比度，
        // 这里压一层与页面底色同色的渐隐（亮色主题就是白色纱），只盖到顶栏下方一点。
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(140.dp)
                .background(
                    Brush.verticalGradient(
                        0.0f to colors.background.copy(alpha = 0.55f),
                        0.55f to colors.background.copy(alpha = 0.22f),
                        1.0f to Color.Transparent,
                    ),
                ),
        )

        Column(Modifier.fillMaxSize()) {
            // 顶栏：收起 / 正在播放·专辑 / 更多 + 音效
            //
            // 标题必须落在屏幕中线上。左边 1 个按钮、右边 2 个，放进 Row 里靠 weight 撑开时
            // 拿到的是「剩余空间」的中点，会比屏幕中线偏左半个按钮（40dp/2=20dp）——
            // 这就是之前「正在播放」看着不居中的原因。改成 Box 层叠：标题自己铺满整宽
            // 再左右留出按钮宽度，两个按钮组各自贴边，谁也不参与中间区域的尺寸分配。
            Box(
                Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .height(52.dp)
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragEnd = {
                                dismissing = true
                                if (dismissDrag > stageHeight * 0.14f) {
                                    scope.launch {
                                        dismissAnim.snapTo(dismissDrag)
                                        dismissAnim.animateTo(
                                            targetValue = stageHeight,
                                            animationSpec = tween(220, easing = FastOutSlowInEasing),
                                        )
                                        // lab25：**不要**在通知 pop 之后把 dismissDrag 清 0。
                                        // 清了就会在页面真正被移除之前先弹回原位一帧，
                                        // 也就是用户看到的"收回去后又蹦出来一下"。
                                        // 这里保持 dismissing = true / dismissAnim = 屏高，
                                        // 让页面一直停在屏幕外，由外层把它摘掉。
                                        onBack()
                                    }
                                } else {
                                    scope.launch {
                                        dismissAnim.snapTo(dismissDrag)
                                        dismissAnim.animateTo(
                                            targetValue = 0f,
                                            animationSpec = spring(
                                                dampingRatio = 0.85f,
                                                stiffness = Spring.StiffnessMediumLow,
                                            ),
                                        )
                                        dismissDrag = 0f
                                        dismissing = false
                                    }
                                }
                            },
                            onDragCancel = {
                                dismissing = true
                                scope.launch {
                                    dismissAnim.snapTo(dismissDrag)
                                    dismissAnim.animateTo(
                                        targetValue = 0f,
                                        animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
                                    )
                                    dismissDrag = 0f
                                    dismissing = false
                                }
                            },
                        ) { change, dragAmount ->
                            // 只接「往下拉」，往上不抢列表手势
                            if (dismissDrag > 0f || dragAmount > 0f) {
                                change.consume()
                                dismissDrag = (dismissDrag + dragAmount).coerceAtLeast(0f)
                            }
                        }
                    }
                    // lab26：标题栏左右滑切歌（照 Melox PlayerHeaderGestures：阈值 48dp、结束给触感）
                    .pointerInput(hasNext, hasPrevious) {
                        val thresholdPx = 48.dp.toPx()
                        var distance = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { distance = 0f },
                            onDragCancel = { distance = 0f },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                distance += dragAmount
                            },
                            onDragEnd = {
                                when {
                                    distance >= thresholdPx && hasPrevious -> {
                                        haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
                                        onPrevious()
                                    }
                                    distance <= -thresholdPx && hasNext -> {
                                        haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
                                        onNext()
                                    }
                                }
                                distance = 0f
                            },
                        )
                    },
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .playerChrome(chromeAlpha.value, chromeVisible, wakeChrome),
                ) {
                // 标题：铺满整宽后左右各留 96dp（> 两侧按钮总宽 84dp），文字因此始终以屏幕中线为中心
                Column(
                    Modifier
                        .align(Alignment.Center)
                        .fillMaxWidth()
                        .padding(horizontal = 96.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "正在播放",
                        fontSize = 10.5.sp,
                        color = colors.onBackgroundVariant.copy(alpha = 0.8f),
                        letterSpacing = 1.4.sp,
                    )
                    Spacer(Modifier.height(2.dp))
                    // 副标题给「歌手 · 专辑」而不是只有一个专辑：文件里的 album 常是打包工具名
                    // （实测「J Ⅲ MP3 Player」），TrackText 会把这类值挡掉；歌手始终是准的。
                    Text(
                        text = TrackText.artistAlbum(track, fallback = sourceLabel),
                        fontSize = 12.5.sp,
                        color = colors.onBackgroundVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
                Row(
                    Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RoundIconButton(onClick = onBack) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.ExpandMore1),
                            contentDescription = "收起",
                            modifier = Modifier.size(26.dp),
                        )
                    }
                }
                Row(
                    Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RoundIconButton(onClick = onMore) {
                        Icon(
                            imageVector = PlayerGlyphs.MoreHoriz,
                            contentDescription = "更多",
                            modifier = Modifier.size(22.dp),
                            tint = colors.onBackground,
                        )
                    }
                    RoundIconButton(onClick = onOpenEq) {
                        Icon(
                            imageVector = PlayerGlyphs.Tune,
                            contentDescription = "音效",
                            modifier = Modifier.size(22.dp),
                            tint = colors.onBackground,
                        )
                    }
                }
                }
            }

            // 三页指示：封面 | 歌词 | 歌曲信息，宽度和颜色都带弹性动画（照老版 AnimatedContainer + spring）
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(22.dp)
                    .playerChrome(chromeAlpha.value, chromeVisible, wakeChrome),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(pagerState.pageCount) { index ->
                    val active = pagerState.currentPage == index
                    val width by animateDpAsState(
                        targetValue = if (active) 20.dp else 7.dp,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                        label = "dotWidth",
                    )
                    val tint by animateColorAsState(
                        targetValue = if (active) {
                            colors.primary
                        } else {
                            colors.onBackgroundVariant.copy(alpha = 0.38f)
                        },
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        label = "dotColor",
                    )
                    Box(
                        Modifier
                            .padding(horizontal = 4.dp)
                            .size(width = width, height = 4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(tint)
                            .clickable { scope.launch { pagerState.animateScrollToPage(index) } },
                    )
                }
            }

            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) { page ->
                when (page) {
                    0 -> {
                        // 封面这页上下滑动换歌（照老版：跟手位移 → 推出去 / 拉回来两段动画）
                        val swipeAnim = remember { Animatable(0f) }
                        var swipeDrag by remember { mutableFloatStateOf(0f) }
                        var swiping by remember { mutableStateOf(false) }
                        val shownSwipe = if (swiping) swipeAnim.value else swipeDrag

                        Box(
                            Modifier
                                .fillMaxSize()
                                .pointerInput(hasNext, hasPrevious) {
                                    val h = size.height.toFloat()
                                    detectVerticalDragGestures(
                                        onDragEnd = {
                                            swiping = true
                                            scope.launch {
                                                if (swipeDrag < -h * 0.14f && hasNext) {
                                                    swipeAnim.snapTo(swipeDrag)
                                                    swipeAnim.animateTo(-h, tween(150, easing = FastOutLinearInEasing))
                                                    onNext()
                                                    swipeAnim.snapTo(h)
                                                    swipeAnim.animateTo(0f, tween(200, easing = LinearOutSlowInEasing))
                                                } else if (swipeDrag > h * 0.14f && hasPrevious) {
                                                    swipeAnim.snapTo(swipeDrag)
                                                    swipeAnim.animateTo(h, tween(150, easing = FastOutLinearInEasing))
                                                    onPrevious()
                                                    swipeAnim.snapTo(-h)
                                                    swipeAnim.animateTo(0f, tween(200, easing = LinearOutSlowInEasing))
                                                } else {
                                                    swipeAnim.snapTo(swipeDrag)
                                                    swipeAnim.animateTo(
                                                        targetValue = 0f,
                                                        animationSpec = spring(
                                                            dampingRatio = 0.8f,
                                                            stiffness = Spring.StiffnessMediumLow,
                                                        ),
                                                    )
                                                }
                                                swipeDrag = 0f
                                                swiping = false
                                            }
                                        },
                                        onDragCancel = {
                                            swiping = true
                                            scope.launch {
                                                swipeAnim.snapTo(swipeDrag)
                                                swipeAnim.animateTo(
                                                    targetValue = 0f,
                                                    animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow),
                                                )
                                                swipeDrag = 0f
                                                swiping = false
                                            }
                                        },
                                    ) { change, dragAmount ->
                                        change.consume()
                                        swipeDrag = (swipeDrag + dragAmount).coerceIn(-h, h)
                                    }
                                }
                                .graphicsLayer { translationY = shownSwipe },
                        ) {
                            CoverFace(
                                track = track,
                                art = art,
                                positionProvider = positionMs,
                                durationMs = duration,
                                isPlaying = isPlaying,
                                hasNext = hasNext,
                                hasPrevious = hasPrevious,
                                shuffle = shuffle,
                                repeatMode = repeatMode,
                                onTogglePlay = onTogglePlay,
                                onNext = onNext,
                                onPrevious = onPrevious,
                                onSeek = onSeek,
                                onMore = onMore,
                                onCyclePlayMode = onCyclePlayMode,
                                favorite = favorite,
                                onToggleFavorite = onToggleFavorite,
                                coverShape = coverShape,
                            )                        }
                    }

                    1 -> LyricsPanel(
                        lyrics = lyrics,
                        positionProvider = positionMs,
                        isPlaying = isPlaying,
                        onSeek = onSeek,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = Insets.page)
                            .padding(top = 8.dp),
                    )

                    else -> TrackInfoPage(
                        track = track,
                        sourceLabel = sourceLabel,
                        durationMs = duration,
                        art = art,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            // 底栏：播放队列 / 倍速 / 定时 / 看歌词 —— 跟 Melox 一样只留图标，不写字
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Insets.page)
                    .padding(top = 2.dp, bottom = 8.dp)
                    .playerChrome(chromeAlpha.value, chromeVisible, wakeChrome),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                RoundIconButton(onClick = onOpenQueue) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Playlist),
                        contentDescription = "播放队列",
                        modifier = Modifier.size(26.dp),
                        tint = colors.onBackgroundVariant,
                    )
                }
                // 倍速、定时都改成弹层选择（列表样式跟设置页一致），不再点一下轮换一档
                RoundIconButton(onClick = { showSpeedPicker = true }) {
                    Icon(
                        imageVector = PlayerGlyphs.Speed,
                        contentDescription = "播放倍速",
                        modifier = Modifier.size(26.dp),
                        tint = if (kotlin.math.abs(speedValue - 1f) > 0.001f) colors.primary else colors.onBackgroundVariant,
                    )
                }
                RoundIconButton(onClick = { showSleepPicker = true }) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Timer),
                        contentDescription = "定时关闭",
                        modifier = Modifier.size(26.dp),
                        tint = if (sleepValue > 0) colors.primary else colors.onBackgroundVariant,
                    )
                }
                RoundIconButton(
                    onClick = { scope.launch { pagerState.animateScrollToPage(1) } },
                ) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.NotesFill),
                        contentDescription = "看歌词",
                        modifier = Modifier.size(26.dp),
                        tint = if (pagerState.currentPage == 1) colors.primary else colors.onBackgroundVariant,
                    )
                }
            }
        }

        // 倍速 / 定时的选择弹层（从底部升起）
        if (showSpeedPicker || showSleepPicker) {
            OptionPickerSheet(
                title = if (showSpeedPicker) "播放倍速" else "定时关闭",
                options = if (showSpeedPicker) {
                    speedLevels.distinct().sorted().map { v ->
                        OptionEntry(
                            label = speedOptionLabel(v),
                            selected = kotlin.math.abs(v - speedValue) < 0.001f,
                            onSelect = {
                                onSelectSpeed(v)
                                showSpeedPicker = false
                            },
                        )
                    }
                } else {
                    (listOf(0) + sleepLevels).distinct().sorted().map { m ->
                        OptionEntry(
                            label = if (m == 0) "关闭" else "$m 分钟",
                            selected = m == sleepValue,
                            onSelect = {
                                onSelectSleep(m)
                                showSleepPicker = false
                            },
                        )
                    }
                },
                onDismiss = {
                    showSpeedPicker = false
                    showSleepPicker = false
                },
            )
        }
    }
}

/** 封面那一页：大封面 + 标题/歌手 + 更多 + 进度 + 五键控制。 */
@Composable
private fun CoverFace(
    track: Track,
    art: androidx.compose.ui.graphics.ImageBitmap?,
    positionProvider: () -> Long,
    durationMs: Long,
    isPlaying: Boolean,
    hasNext: Boolean,
    hasPrevious: Boolean,
    shuffle: Boolean,
    repeatMode: Int,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Long) -> Unit,
    onMore: () -> Unit,
    onCyclePlayMode: () -> Unit,
    favorite: Boolean = false,
    onToggleFavorite: () -> Unit = {},
    /** 0 默认（原比例）/ 1 圆角矩形 / 2 圆形 —— 照 Melox 的 CoverShape。 */
    coverShape: Int = 0,
) {
    val colors = MiuixTheme.colorScheme

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .padding(horizontal = Insets.page),
    ) {
        // 封面取宽高里更小的那一档，小屏也不会把控件挤出屏幕
        val side = minOf(maxWidth * 0.9f, maxHeight * 0.56f, 340.dp)

        Column(
            Modifier
                .fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.weight(1f))
            // 形状三选一（Melox CoverShape）：默认保留原比例，圆角矩形/圆形都先方形裁切再套形状
            val coverClip = when (coverShape) {
                2 -> CircleShape
                1 -> RoundedCornerShape(12.dp)
                else -> RoundedCornerShape(26.dp)
            }
            val coverScale = if (coverShape == 0) ContentScale.Fit else ContentScale.Crop
            Box(
                Modifier
                    .size(side)
                    .aspectRatio(1f)
                    .clip(coverClip)
                    .background(colors.surface),
                contentAlignment = Alignment.Center,
            ) {
            FlippingArtwork(
                art = art,
                fallbackText = track.title.take(1),
                contentScale = coverScale,
                modifier = Modifier.fillMaxSize(),
            )
            }

            Spacer(Modifier.height(26.dp))

            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = track.artist.ifBlank { "未知艺术家" },
                        fontSize = 13.sp,
                        color = colors.onBackgroundVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                RoundIconButton(onClick = onMore) {
                    Icon(PlayerGlyphs.MoreHoriz, contentDescription = "歌曲操作", modifier = Modifier.size(24.dp))
                }
            }

            Spacer(Modifier.height(14.dp))

            ScrubBar(
                positionProvider = positionProvider,
                durationMs = durationMs,
                onSeek = onSeek,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(8.dp))

            // 四键控制：播放模式（顺序 / 单曲循环 / 随机 三态合一） / 上一首 / 72dp 主键 / 下一首，
            // 「下一首」右边再挂一颗喜欢
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // 随机、循环、单首循环不再分两颗：一颗按 顺序 → 单曲 → 随机 → 顺序 轮转
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .clickable { onCyclePlayMode() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = when {
                            shuffle -> PlayerGlyphs.Shuffle
                            repeatMode == 1 -> PlayerGlyphs.RepeatOne   // ExoPlayer: REPEAT_MODE_ONE = 1
                            else -> PlayerGlyphs.Repeat
                        },
                        contentDescription = when {
                            shuffle -> "随机播放"
                            repeatMode == 1 -> "单曲循环"
                            else -> "顺序播放"
                        },
                        // Melox 的做法：25dp、次级控件色（前景 60%），三态全靠图标本身的形状区分，不上主色
                        modifier = Modifier.size(25.dp),
                        tint = colors.onBackground.copy(alpha = 0.6f),
                    )
                }
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .clickable(enabled = hasPrevious) { onPrevious() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = PlayerGlyphs.SkipPrevious,
                        contentDescription = "上一首",
                        modifier = Modifier.size(32.dp),
                        tint = if (hasPrevious) colors.onBackground else colors.onBackgroundVariant,
                    )
                }
                // 主键照老版 _PlayButton：72dp 主色圆 + 光晕 + 40dp 图标。
                // lab17：按压与图标切换的数值改成 Melox 的 `PlayerControlPressFeedback` /
                // `playerControlIconTransition`——0.94 缓入缓出（按下 100 / 松开 140），
                // 图标 180ms 延迟 130 缩放淡入 + 旧图标 120ms 缩到 0.5，不再用弹性 spring。
                val interaction = remember { MutableInteractionSource() }
                val pressed by interaction.collectIsPressedAsState()
                val pressScale by animateFloatAsState(
                    targetValue = GlassMotion.playerControlPressScale(pressed),
                    animationSpec = tween(
                        durationMillis = GlassMotion.playerControlPressDuration(pressed),
                        easing = LinearOutSlowInEasing,
                    ),
                    label = "playPress",
                )
                val playHighlight = rememberMeloxHighlight(spotRadius = 72.dp)
                Box(contentAlignment = Alignment.Center) {
                    Box(
                        Modifier
                            .size(72.dp)
                            .graphicsLayer {
                                scaleX = pressScale
                                scaleY = pressScale
                            }
                            .clip(CircleShape)
                            .background(colors.primary)
                            .then(playHighlight.modifier)
                            .clickable(
                                interactionSource = interaction,
                                indication = null,
                            ) { onTogglePlay() }
                            .then(playHighlight.gestureModifier),
                        contentAlignment = Alignment.Center,
                    ) {
                        AnimatedContent(
                            targetState = isPlaying,
                            transitionSpec = { GlassMotion.playerControlIcon() },
                            label = "playIcon",
                        ) { playing ->
                            Icon(
                                imageVector = if (playing) PlayerGlyphs.Pause else PlayerGlyphs.Play,
                                contentDescription = if (playing) "暂停" else "播放",
                                modifier = Modifier.size(36.dp),
                                tint = colors.background,
                            )
                        }
                    }
                }
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .clickable(enabled = hasNext) { onNext() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = PlayerGlyphs.SkipNext,
                        contentDescription = "下一首",
                        modifier = Modifier.size(32.dp),
                        tint = if (hasNext) colors.onBackground else colors.onBackgroundVariant,
                    )
                }

                // 喜欢：放在「下一首」右边（用户要求的位置）
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .clickable { onToggleFavorite() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = rememberSymbolPainter(if (favorite) MiuixIcons.Symbol.FavoritesFill else MiuixIcons.Symbol.Favorites),
                        contentDescription = if (favorite) "取消收藏" else "收藏",
                        modifier = Modifier.size(22.dp),
                        tint = if (favorite) colors.primary else colors.onBackgroundVariant,
                    )
                }
            }

            Spacer(Modifier.weight(1f))
        }
    }
}

/** 随机图标：两条交叉线 + 右端箭头，主色高亮代表开启。 */

@Composable
private fun RoundIconButton(onClick: () -> Unit, enabled: Boolean = true, content: @Composable () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val highlight = rememberMeloxHighlight(spotRadius = 40.dp)
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            // Melox 的玻璃控件没有水波，只有「按下去整块缩一点」；这里去掉 ripple 改接 glassPress
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            )
            .glassPress(interaction, enabled = enabled)
            .then(highlight.modifier)
            .then(highlight.gestureModifier),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/**
 * 进度条：照 Melox 的 `PlayerProgress` 观感（Miuix 线性指示器 + 按下加粗）。
 *
 * 之前是 8dp 轨道 + 18dp 圆头，视觉上像老式滑块。Melox 的做法是：
 * - 静止 **6dp**，按下拉到 **12dp** 并左右各撑出 4dp（`spring(0.85/550)`），松手弹回；
 * - 没有圆头滑块，整条就是指示器本体；
 * - 前景取主色 @60%，轨道取前景 @30%（同一色系的淡色，不是灰）；
 * - 触摸目标 24dp，按下即跳转，拖动跟手，松手才真的 seek。
 */
@Composable
private fun ScrubBar(
    positionProvider: () -> Long,
    durationMs: Long,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val positionMs = positionProvider()
    val safeDuration = durationMs.coerceAtLeast(1L)
    var seekingMs by remember { mutableFloatStateOf(positionMs.toFloat()) }
    var seeking by remember { mutableStateOf(false) }
    val displayed = if (seeking) {
        seekingMs.coerceIn(0f, safeDuration.toFloat())
    } else {
        positionMs.coerceIn(0L, safeDuration).toFloat()
    }
    val fraction = (displayed / safeDuration.toFloat()).coerceIn(0f, 1f)

    val barHeight by animateDpAsState(
        targetValue = if (seeking) 12.dp else 6.dp,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 550f),
        label = "scrubHeight",
    )
    val barExpansion by animateDpAsState(
        targetValue = if (seeking) 8.dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 550f),
        label = "scrubExpansion",
    )
    val indicator = colors.primary.copy(alpha = 0.6f)

    Column(modifier) {
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .height(24.dp),
        ) {
            val trackWidth = maxWidth
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(24.dp)
                    .pointerInput(safeDuration) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            fun positionAt(x: Float): Long {
                                val f = if (size.width == 0) 0f else (x / size.width).coerceIn(0f, 1f)
                                seekingMs = f * safeDuration.toFloat()
                                return seekingMs.roundToLong()
                            }
                            positionAt(down.position.x)
                            seeking = true
                            down.consume()
                            var completed = false
                            try {
                                completed = drag(down.id) { change ->
                                    positionAt(change.position.x)
                                    change.consume()
                                }
                                if (completed) onSeek(seekingMs.roundToLong())
                            } finally {
                                seeking = false
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                LinearProgressIndicator(
                    progress = { fraction },
                    colors = ProgressIndicatorDefaults.progressIndicatorColors(
                        foregroundColor = indicator,
                        backgroundColor = indicator.copy(alpha = 0.3f),
                    ),
                    height = barHeight,
                    modifier = Modifier.width(trackWidth + barExpansion),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                text = trackDuration(displayed.toLong()),
                fontSize = 11.5.sp,
                color = colors.onBackgroundVariant,
            )
            Text(
                text = trackDuration(durationMs),
                fontSize = 11.5.sp,
                color = colors.onBackgroundVariant,
            )
        }
    }
}

/**
 * 歌词页。
 *
 * 交互（v0.15.41）：
 * - 上下滑只是**翻看歌词**，不改进度；浏览时暂停自动跟随，不会一松手就被弹回当前句。
 * - 想跳到某一句，就滑到它、再**点那一行**，进度直接跳过去。
 * - 浏览期间右下给「回到当前」，点一下回到正在唱的那句。
 *
 * 排版：当前行最大（21sp），上下相邻依次缩小（17 / 15.5 / 14.5sp）并按距离淡出，
 * 字号与透明度都用 [animateFloatAsState] 过渡，滚过一句是连续缩放而不是硬切。
 */
@Composable
private fun LyricsPanel(
    lyrics: List<LyricLine>,
    positionProvider: () -> Long,
    isPlaying: Boolean,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val positionMs = positionProvider()
    // 进度回填只有 ~500ms 一次（PlaybackController.syncProgress），逐字点亮要帧级时钟：
    // 以最近的 positionMs 为锚、播放中用帧时间补齐，暂停就停在锚点，不虚推。
    //
    // 关键：锚点不能随 positionMs 每 500ms 重置。否则 smoothPosition 会一次次被粗进度
    // 硬覆盖回去，扫光在两句之间一顿一顿（用户反馈「扫光不同步」）。
    // 正确做法：锚只在「开始播放 / 切歌 / 歌词重载」时重建；positionMs 刷新时只做
    // 漂移校准——用粗进度减掉播放中已推的增量，收敛累计误差，但不产生跳变。
    var smoothPosition by remember { mutableLongStateOf(positionMs) }
    // 用「歌词身份」而不是 positionMs 作 key：切歌（lyrics 变化）才重建锚，
    // positionMs 每 500ms 刷新只做漂移校准，不再把帧级时钟硬跳回去。
    LaunchedEffect(lyrics, isPlaying) {
        if (!isPlaying) {
            smoothPosition = positionProvider()
            return@LaunchedEffect
        }
        var anchorMs = positionProvider()
        var anchorAt = 0L
        smoothPosition = anchorMs
        var lastCoarse = anchorMs
        while (true) {
            val now = withFrameNanos { it }
            if (anchorAt == 0L) anchorAt = now
            smoothPosition = anchorMs + (now - anchorAt) / 1_000_000L
            // 粗进度刷新：只在差异大到一帧时才重设锚（校准漂移），日常采样抖动不理会
            val coarse = positionProvider()
            if (coarse != lastCoarse) {
                lastCoarse = coarse
                val drift = coarse - smoothPosition
                if (kotlin.math.abs(drift) > 40L) {
                    anchorMs = coarse
                    anchorAt = now
                    smoothPosition = coarse
                }
            }
        }
    }
    val currentIndex = if (lyrics.isEmpty()) {
        0
    } else {
        lyrics.indexOfLast { it.timeMs <= smoothPosition }.coerceAtLeast(0)
    }
    val listState = rememberLazyListState()

    // 手指是否按在歌词上（按住期间不自动跟随，否则列表会跟手指抢）
    var fingerDown by remember { mutableStateOf(false) }
    // 用户手动翻过歌词后进入浏览模式：不再自动跟随，等他点某一行或点「回到当前」
    var browsing by remember { mutableStateOf(false) }
    // 浏览时视口中线对准的行 = 放大的那一行
    var focusIndex by remember { mutableIntStateOf(0) }
    // 点「回到当前」/ 点某一行后，即使 currentIndex 没变也要重新对齐
    var alignTick by remember { mutableIntStateOf(0) }

    val latestLyrics by rememberUpdatedState(lyrics)
    val latestSeek by rememberUpdatedState(onSeek)

    val shownIndex = if (browsing) focusIndex.coerceIn(0, (lyrics.size - 1).coerceAtLeast(0)) else currentIndex

    // 视口中线对应的歌词行
    fun centeredIndex(): Int {
        val info = listState.layoutInfo
        val visible = info.visibleItemsInfo
        if (visible.isEmpty()) return -1
        val center = (info.viewportStartOffset + info.viewportEndOffset) / 2
        return visible.minByOrNull { abs(it.offset + it.size / 2 - center) }?.index ?: -1
    }

    // 浏览时放大行跟着视口中线走（snapshotFlow 读 layoutInfo，列表滚一下就重发）
    LaunchedEffect(listState, browsing) {
        if (!browsing) return@LaunchedEffect
        focusIndex = centeredIndex().coerceAtLeast(0)
        snapshotFlow { centeredIndex() }
            .filter { it >= 0 }
            .collect { focusIndex = it }
    }

    // 换歌 / 歌词重载：退出浏览模式并归位，否则列表会停在上首歌的位置
    LaunchedEffect(lyrics) {
        browsing = false
        fingerDown = false
        alignTick++
    }

    /**
     * 自动跟随（v0.15.42 换掉 animateScrollToItem）。
     *
     * 原写法是 `animateScrollToItem(index, scrollOffset = -target)`：负 offset 一越界就被
     * clamp，而 animateScrollToItem 内部是带过冲的弹簧——所以每推进一句列表都先冲上去一截
     * 再回弹，就是用户说的「有段往上的反弹」。
     *
     * 现在自己算「当前行中心 → 视口 34% 锚点」的像素差，逐帧 `scrollBy` 走一条
     * FastOutSlowIn 曲线：缓动可控、不过冲，滚到边界就是停住，不会再弹。
     */
    LaunchedEffect(currentIndex, alignTick, fingerDown, browsing) {
        if (latestLyrics.isEmpty() || fingerDown || browsing) return@LaunchedEffect

        // 手写 tween：Animatable 的 block 不是 suspend 的，调不了 scrollBy
        suspend fun slide(delta: Float) {
            if (abs(delta) < 1.5f) return
            // 跟随弹簧（lab9）：照 Melox 的 lyricCenteringSpringStiffness——
            // 刚度 80 × (1000ms / 相邻两句间隔)²，上限 1200，阻尼 1（不过冲）。
            // 唱得越快句间越密，弹簧越硬，滚动就始终贴着下一句的时间。
            val gapMs = latestLyrics.getOrNull(currentIndex + 1)?.timeMs
                ?.let { it - latestLyrics[currentIndex].timeMs }
            val stiffness = lyricCenteringSpringStiffness(gapMs)
            var applied = 0f
            coroutineScope {
                val anim = Animatable(0f)
                launch {
                    anim.animateTo(delta, spring(dampingRatio = 1f, stiffness = stiffness))
                }
                snapshotFlow { anim.value }.collect { value ->
                    val step = value - applied
                    applied = value
                    if (step != 0f) listState.scrollBy(step)
                }
            }
        }

        fun anchor(): Pair<Float, Float>? {
            val info = listState.layoutInfo
            val vp = info.viewportEndOffset - info.viewportStartOffset
            if (vp <= 0) return null
            val line = info.viewportStartOffset + vp * 0.34f
            val item = info.visibleItemsInfo.firstOrNull { it.index == currentIndex }
            val center = if (item == null) -1f else item.offset + item.size / 2f
            return line to center
        }

        val (line, center) = anchor() ?: return@LaunchedEffect
        if (center < 0f) {
            // 目标行不在可见区（首次进入 / 大跨度切歌）：先硬定位，等一帧再对齐
            listState.scrollToItem(currentIndex)
            withFrameNanos { }
            val again = anchor() ?: return@LaunchedEffect
            if (again.second >= 0f) slide(again.second - again.first)
        } else {
            slide(center - line)
        }
    }

    // 手势观察：只看不消费，滚动仍由 LazyColumn 自己处理，所以是真正跟手的。
    // 只用来判断“用户手动翻了歌词” → 退出自动跟随。
    val dragThresholdPx = with(LocalDensity.current) { 18.dp.toPx() }
    Box(modifier) {
        if (lyrics.isEmpty()) {
            Text(
                text = "暂无歌词",
                fontSize = 14.sp,
                color = colors.onBackgroundVariant,
                modifier = Modifier.align(Alignment.Center),
            )
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            var startX = 0f
                            var startY = 0f
                            var armed = false
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Final)
                                val change = event.changes.firstOrNull() ?: continue
                                when (event.type) {
                                    PointerEventType.Press -> {
                                        startX = change.position.x
                                        startY = change.position.y
                                        armed = false
                                        fingerDown = true
                                    }

                                    PointerEventType.Move -> {
                                        if (!armed) {
                                            val dy = abs(change.position.y - startY)
                                            val dx = abs(change.position.x - startX)
                                            // 竖直位移占优才算“翻歌词”，横滑留给翻页
                                            if (dy > dragThresholdPx && dy > dx * 1.2f) armed = true
                                        }
                                    }

                                    else -> {
                                        // Release / Cancel：真的翻过才进浏览模式，轻点不动就不管
                                        if (armed && !browsing) browsing = true
                                        armed = false
                                        fingerDown = false
                                    }
                                }
                            }
                        }
                    },
            ) {
                itemsIndexed(lyrics, key = { index, _ -> index }) { index, line ->
                    // 放大的是“视线焦点”：正常跟随播放行，浏览歌词时跟视口中线
                    val dist = abs(index - shownIndex)
                    val active = dist == 0
                    val isPlayingLine = index == currentIndex

                    // 字号与透明度按距离分级，animateFloatAsState 让它连续过渡
                    // v0.15.42 整体再放大一档：当前行 24sp，相邻 19/17sp，其余 15.5sp
                    val targetSp = when (dist) {
                        0 -> 24f
                        1 -> 19f
                        2 -> 17f
                        else -> 15.5f
                    }
                    val fontSp by animateFloatAsState(targetSp, tween(240), label = "lyricFont")
                    val targetAlpha = when (dist) {
                        0 -> 1f
                        1 -> 0.85f
                        2 -> 0.6f
                        else -> 0.38f
                    }
                    val textAlpha by animateFloatAsState(targetAlpha, tween(240), label = "lyricAlpha")
                    // lab15：整段距离模糊全删。用户两轮都说「糊、丑」，且 blurEffect 是 RenderEffect，
                    // 和这套机器上的着色器崩是同一类风险；层次改由字号 + 透明度承担。
                    // 本句演唱进度（0→1）：译文行只跟着它整体提亮，绝不参与逐字扫动。
                    val lineProgress = when {
                        isPlayingLine -> {
                            val span = line.spanMs.coerceAtLeast(1L)
                            ((smoothPosition - line.timeMs).toFloat() / span).coerceIn(0f, 1f)
                        }
                        line.timeMs < smoothPosition -> 1f
                        else -> 0f
                    }
                    val barHeight by animateDpAsState(
                        when {
                            isPlayingLine -> 30.dp
                            active -> 18.dp
                            else -> 0.dp
                        },
                        tween(240),
                        label = "lyricBar",
                    )

                    Row(
                        Modifier
                            .fillMaxWidth()
                            // 固定最小行高：短句和长句的高度差不要太大，滚动时不会一顿一顿
                            .heightIn(min = 46.dp)
                            .padding(vertical = 4.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (active) colors.onBackgroundVariant.copy(alpha = 0.08f)
                                else Color.Transparent,
                            )
                            // 点这一行 = 进度跳到这里；顺带退出浏览模式，恢复自动跟随
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) {
                                browsing = false
                                latestSeek(line.timeMs)
                                alignTick++
                            },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .width(3.dp)
                                .height(barHeight)
                                .clip(RoundedCornerShape(2.dp))
                                .background(
                                    when {
                                        isPlayingLine -> colors.primary
                                        active -> colors.primary.copy(alpha = 0.35f)
                                        else -> Color.Transparent
                                    },
                                ),
                        )
                        Column(
                            Modifier
                                .padding(horizontal = 10.dp, vertical = 2.dp),
                        ) {
                            LyricTextWipe(
                                text = line.text,
                                fontSize = fontSp.sp,
                                fontWeight = if (active || isPlayingLine) FontWeight.SemiBold else FontWeight.Normal,
                                baseColor = if (isPlayingLine) {
                                    colors.primary.copy(alpha = 0.38f)
                                } else {
                                    colors.onBackground.copy(alpha = textAlpha)
                                },
                                fillColor = colors.primary,
                                // 正在唱的那句：按行内时间（有逐字标签就按词）从左往右点亮
                                fill = if (isPlayingLine) lyricFill(line, smoothPosition) else 0f,
                                // 当前句开启扫光：一束高光追着唱到的字走，其余句保持静态纯色
                                sweep = isPlayingLine,
                            )
                            // 双语：同时间戳的第二条文本挂在下面一行。
                            // 字号固定 16sp / 行高 22sp（照 Melox LYRIC_TRANSLATION_*），不随当前行缩放。
                            // lab15：译文只做「整句」透明度联动（本句唱到几成就亮几分），
                            // 不再跟着原文逐字扫——否则看起来是上下两排一起走。
                            line.translation?.takeIf { it.isNotBlank() }?.let { translation ->
                                val transAlpha = when {
                                    isPlayingLine -> 0.52f + 0.33f * lineProgress
                                    lineProgress >= 1f -> 0.85f
                                    else -> 0.48f
                                }
                                Text(
                                    text = translation,
                                    fontSize = 16.sp,
                                    lineHeight = 22.sp,
                                    fontWeight = FontWeight.Normal,
                                    color = colors.onBackgroundVariant.copy(alpha = transAlpha * textAlpha),
                                    modifier = Modifier.padding(top = 2.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        // 浏览歌词时给一个回位入口，不然滑远了就不知道现在唱到哪
        if (browsing) {
            Row(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 26.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surface.copy(alpha = 0.94f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        browsing = false
                        alignTick++
                    }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(text = "回到当前", fontSize = 12.sp, color = colors.primary)
                Text(
                    text = trackDuration(positionMs),
                    fontSize = 12.sp,
                    color = colors.onBackgroundVariant,
                )
            }
        }

        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(22.dp)
                .background(Brush.verticalGradient(0f to Color.Transparent, 1f to colors.background)),
        )
    }
}

/** 第三页：歌曲信息（本地看文件与格式，在线看来源与 id）。 */
@Composable
private fun TrackInfoPage(
    track: Track,
    sourceLabel: String,
    durationMs: Long,
    art: androidx.compose.ui.graphics.ImageBitmap?,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val fileSize = remember(track.path) {
        if (track.path.isBlank()) "" else {
            runCatching {
                val bytes = java.io.File(track.path).length()
                if (bytes <= 0) "" else String.format("%.1f MB", bytes / 1024f / 1024f)
            }.getOrDefault("")
        }
    }

    Column(
        modifier.padding(horizontal = Insets.page),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(12.dp))
        Box(
            Modifier
                .size(96.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(colors.surface),
            contentAlignment = Alignment.Center,
        ) {
            if (art != null) {
                Image(bitmap = art, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Text(text = track.title.take(1), fontSize = 28.sp, fontWeight = FontWeight.Bold, color = colors.primary)
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = track.title,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = track.artist.ifBlank { "未知艺术家" },
            fontSize = 12.sp,
            color = colors.onBackgroundVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        Spacer(Modifier.height(14.dp))
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(colors.surface.copy(alpha = 0.75f))
                .padding(horizontal = 16.dp, vertical = 6.dp),
        ) {
            InfoRow("专辑", track.album.ifBlank { "—" })
            InfoRow("来源", if (track.onlineSource.isNotBlank()) track.onlineSource else sourceLabel)
            InfoRow("时长", trackDuration(durationMs))
            InfoRow("格式", track.format.ifBlank { "—" }.uppercase())
            if (fileSize.isNotBlank()) InfoRow("大小", fileSize)
            if (track.onlineId.isNotBlank()) InfoRow("在线 id", track.onlineId)
            if (track.path.isNotBlank()) InfoRow("路径", track.path, singleLine = false)
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String, singleLine: Boolean = true) {
    val colors = MiuixTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, fontSize = 12.sp, color = colors.onBackgroundVariant, modifier = Modifier.width(64.dp))
        Text(
            text = value,
            fontSize = 12.sp,
            color = colors.onBackground,
            maxLines = if (singleLine) 1 else 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

private fun trackDuration(ms: Long): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    val min = totalSec / 60
    val sec = totalSec % 60
    return "$min:${sec.toString().padStart(2, '0')}"
}

/**
 * 逐字点亮的歌词文本（lab16 重做）。
 *
 * 旧实现是「两层同字重叠 + `clipRect(right = 宽度 × 进度)`」，那个做法有两个硬伤：
 *  1. 只按横向裁，句子一旦折行（长句、双语占宽），上下两行是同一个横向进度一起亮——
 *     看起来就是「两行一起走」，不是一个字一个字扫。
 *  2. 裁切基于整个 `Text` 的宽度，标点、英文窄字符会跳着亮，节奏不均匀。
 *
 * 现在改成按**字符数**上色：`AnnotatedString` 前缀 N 个字用主色、其余用暗色，
 * N = 字符数 × 进度。折行、中英混排、标点全部按阅读顺序逐个点亮，天然没有横向裁切问题，
 * 也省掉一层离屏裁切。
 */
@Composable
private fun LyricTextWipe(
    text: String,
    fontSize: TextUnit,
    fontWeight: FontWeight,
    baseColor: Color,
    fillColor: Color,
    fill: Float,
    /** 当前句开启扫光：已点亮部分用渐变（主色 → 高光尖端），而不是纯色。 */
    sweep: Boolean = false,
) {
    val progress = fill.coerceIn(0f, 1f)
    val litCount = (text.length * progress).roundToInt().coerceIn(0, text.length)
    val styled = remember(text, litCount, baseColor, fillColor, sweep) {
        buildAnnotatedString {
            if (litCount > 0) {
                val brush = if (sweep && litCount > 1) {
                    // 扫光：已唱字整体是主色，但「当前字」那一段叠一层提亮高光，
                    // 像一束光追着唱到的字走。高光带宽度约整句的 20%，位置随 fill 精确移动。
                    val head = progress.coerceIn(0f, 1f)
                    val bandHalf = 0.10f
                    val hiStart = (head - bandHalf).coerceIn(0f, 0.9f)
                    val hiPeak = head.coerceIn(hiStart + 0.001f, 1f)
                    val hiEnd = (head + bandHalf).coerceIn(hiStart + 0.002f, 1f)
                    val glow = fillColor.copy(alpha = 0.95f)
                    val highlight = lerp(fillColor, Color.White, 0.45f)
                    Brush.horizontalGradient(
                        colorStops = arrayOf(
                            0f to fillColor,
                            hiStart to fillColor,
                            hiPeak to highlight,
                            hiEnd to fillColor,
                            1f to fillColor,
                        ),
                    )
                } else {
                    null
                }
                withStyle(
                    if (brush != null) {
                        SpanStyle(brush = brush)
                    } else {
                        SpanStyle(color = fillColor)
                    },
                ) {
                    append(text.substring(0, litCount))
                }
            }
            if (litCount < text.length) {
                withStyle(SpanStyle(color = baseColor)) {
                    append(text.substring(litCount))
                }
            }
        }
    }
    Text(text = styled, fontSize = fontSize, fontWeight = fontWeight)
}

/** 当前行的点亮进度：有逐字时间就按词累加字符数，没有就按整行时长线性插值。 */private fun lyricFill(line: LyricLine, positionMs: Long): Float {
    if (line.text.isBlank()) return 0f
    val words = line.words
    if (words.isEmpty()) {
        return ((positionMs - line.timeMs).toFloat() / line.spanMs).coerceIn(0f, 1f)
    }
    val total = line.text.length.toFloat().coerceAtLeast(1f)
    var filled = 0f
    words.forEach { word ->
        val chars = word.text.length.toFloat()
        filled += when {
            positionMs >= word.endMs -> chars
            positionMs <= word.startMs -> 0f
            else -> chars * (
                (positionMs - word.startMs).toFloat() / (word.endMs - word.startMs).coerceAtLeast(1L)
                )
        }
    }
    return (filled / total).coerceIn(0f, 1f)
}

/**
 * 歌词跟随弹簧的刚度，照 Melox `lyricCenteringSpringStiffness`：
 * 基准 80，按「1000ms / 相邻两句间隔」的平方放大（唱得越快越硬），封顶 1200。
 * 间隔取不到（最后一句 / 时间乱序）就退回基准，保证永远是一根阻尼 1 的弹簧。
 */
private fun lyricCenteringSpringStiffness(gapMs: Long?): Float {
    val gap = gapMs?.takeIf { it > 0L } ?: return LYRIC_CENTERING_BASE_STIFFNESS
    val ratio = (LYRIC_CENTERING_REFERENCE_INTERVAL_MS / gap.toFloat()).coerceAtLeast(1f)
    return (LYRIC_CENTERING_BASE_STIFFNESS * ratio * ratio)
        .coerceAtMost(LYRIC_CENTERING_MAX_STIFFNESS)
}

private const val LYRIC_CENTERING_BASE_STIFFNESS = 80f
private const val LYRIC_CENTERING_REFERENCE_INTERVAL_MS = 1_000f
private const val LYRIC_CENTERING_MAX_STIFFNESS = 1_200f

/**
 * 封面翻转（lab10，照 Melox 的 ArtworkFlipAnimation）。
 *
 * 换歌时整块封面绕 Y 轴翻 180°：先冲到 1.04 再被阻尼 1 / 刚度 100 的弹簧收回到 1.0
 * （Melox 的 ARTWORK_FLIP_OVERSHOOT + spring(1f, 100f)）。翻到侧面（sin(π·p) 最大）时压
 * 一点透明度遮住「只剩一条边」那一瞬；cameraDistance 照它家的 maxOf(w,h) × 3 / 72。
 * 连续同专辑的下一首共用同一张位图时不翻（跟 Melox「identical artwork」一致）。
 */
@Composable
private fun FlippingArtwork(
    art: ImageBitmap?,
    fallbackText: String,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
) {
    val colors = MiuixTheme.colorScheme
    var frontArt by remember { mutableStateOf(art) }
    var backArt by remember { mutableStateOf<ImageBitmap?>(null) }
    val progress = remember { Animatable(1f) }

    LaunchedEffect(art) {
        if (progress.isRunning) {
            // 翻到一半新封面才加载完：只更新背面，不打断这一轮
            backArt = art
            return@LaunchedEffect
        }
        if (art == null) {
            frontArt = null
            return@LaunchedEffect
        }
        if (frontArt == null) {
            // 首张封面直接落位，不从黑底翻过来
            frontArt = art
            progress.snapTo(1f)
            return@LaunchedEffect
        }
        if (art === frontArt) return@LaunchedEffect
        backArt = art
        progress.snapTo(0f)
        progress.animateTo(1.04f, tween(420, easing = FastOutSlowInEasing))
        progress.animateTo(
            1f,
            spring(dampingRatio = 1f, stiffness = 100f, visibilityThreshold = 0.001f),
        )
        frontArt = backArt
        backArt = null
        progress.snapTo(1f)
    }

    val p = progress.value
    val showBack = p >= 0.5f
    val sideOnAlpha = 1f - 0.55f * sin(PI * p.coerceIn(0f, 1f)).toFloat()
    val rotation = if (showBack) 180f * p - 180f else 180f * p

    Box(
        modifier.graphicsLayer {
            rotationY = rotation
            cameraDistance = maxOf(size.width, size.height, 1f) * 3f / 72f
            alpha = sideOnAlpha.coerceIn(0f, 1f)
        },
        contentAlignment = Alignment.Center,
    ) {
        // lab32：p 走到 1 时 showBack 恒 true，而首张封面 / 翻页收尾这两个分支都会把
        // backArt 置空，于是一直去取「背面」= null，播放页就只剩那个首字占位（用户看到的「A」）。
        // 背面为空时回落到正面即可：此时 rotation 刚好是 0，画面就是正对着的封面。
        val current = if (showBack) (backArt ?: frontArt) else frontArt
        if (current != null) {
            Image(
                bitmap = current,
                contentDescription = null,
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                text = fallbackText,
                fontSize = 56.sp,
                fontWeight = FontWeight.Bold,
                color = colors.primary,
            )
        }
    }
}











/** 选项弹层的一行。 */
private data class OptionEntry(
    val label: String,
    val selected: Boolean,
    val onSelect: () -> Unit,
)

private fun speedOptionLabel(v: Float): String {
    val text = if (v % 1f == 0f) v.toInt().toString() else v.toString().trimEnd('0')
    return "${text}x"
}

/**
 * 倍速 / 定时的底部选择弹层（"跟设置那样"）：压暗背景 + 圆角顶边 + 列表 + 选中打勾。
 * 进来时从底部升 48dp 并淡入；点背景关闭，点某一项即选中并关闭。
 */
@Composable
private fun OptionPickerSheet(
    title: String,
    options: List<OptionEntry>,
    onDismiss: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val t by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(240, easing = FastOutSlowInEasing),
        label = "pickerIn",
    )
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.32f * t))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { onDismiss() },
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    translationY = (1f - t) * 48.dp.toPx()
                    alpha = t
                }
                .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
                .background(colors.surface)
                .clickable(enabled = false) {}
                .padding(horizontal = 20.dp)
                .padding(top = 18.dp, bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                fontSize = 17.sp,
                fontWeight = FontWeight.Medium,
                color = colors.onBackground,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            options.forEach { entry ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { entry.onSelect() },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = entry.label,
                        fontSize = 15.sp,
                        color = colors.onBackground,
                        modifier = Modifier.weight(1f),
                    )
                    if (entry.selected) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Ok),
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                            tint = colors.primary,
                        )
                    }
                }
            }
        }
    }
}
