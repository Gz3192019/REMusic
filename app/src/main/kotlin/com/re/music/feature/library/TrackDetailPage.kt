package com.re.music.feature.library

import android.os.Build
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
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.ImageBitmap
import kotlin.math.PI
import kotlin.math.sin
import androidx.compose.ui.graphics.vector.ImageVector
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
import androidx.compose.ui.unit.Dp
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.ChevronBackward
import top.yukonga.miuix.kmp.icon.extended.ChevronForward
import top.yukonga.miuix.kmp.icon.extended.ExpandMore
import top.yukonga.miuix.kmp.icon.extended.Favorites
import top.yukonga.miuix.kmp.icon.extended.FavoritesFill
import top.yukonga.miuix.kmp.icon.extended.More
import top.yukonga.miuix.kmp.icon.extended.NotesFill
import top.yukonga.miuix.kmp.icon.extended.Pause
import top.yukonga.miuix.kmp.icon.extended.Play
import top.yukonga.miuix.kmp.icon.extended.Playlist
import top.yukonga.miuix.kmp.icon.extended.Timer
import top.yukonga.miuix.kmp.icon.extended.Tune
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
    positionMs: Long,
    durationMs: Long,
    hasNext: Boolean,
    hasPrevious: Boolean,
    lyrics: List<LyricLine> = emptyList(),
    queue: List<Track> = emptyList(),
    currentIndex: Int = 0,
    eqEnabled: Boolean = false,
    favorite: Boolean = false,
    shuffle: Boolean = false,
    /** 0 = 关，1 = 列表循环，2 = 单曲循环。 */
    repeatMode: Int = 0,
    sourceLabel: String = "本地音乐",
    speedLabel: String = "1.0x",
    sleepLabel: String = "定时",
    onToggleFavorite: () -> Unit = {},
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Long) -> Unit,
    onQueueTrackClick: (Track) -> Unit = {},
    onOpenQueue: () -> Unit = {},
    onOpenEq: () -> Unit = {},
    onToggleShuffle: () -> Unit = {},
    onCycleRepeat: () -> Unit = {},
    onCycleSpeed: () -> Unit = {},
    onCycleSleep: () -> Unit = {},
    onMore: () -> Unit = {},
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val duration = if (durationMs > 0) durationMs else track.durationMs
    val art = rememberAlbumArt(track.albumId, track.path, track.coverUrl, track.matchedCoverUrl)
    // Melox 播放页只有两页：封面 | 歌词（歌曲信息挪进「更多」操作表里的「查看文件信息」）
    val pagerState = rememberPagerState { 2 }
    val scope = rememberCoroutineScope()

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

        val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        // Melox：有安全区时底行离安全区 12dp，没有安全区时离底边 32dp
        val panelBottom = if (navBottom > 0.dp) navBottom + 12.dp else 32.dp

        Column(Modifier.fillMaxSize()) {
            // ── 顶部：照 Melox `PlayerHeader`。title3 粗体、行高 32sp；歌手 footnote1、行高 20sp、
            //    前景色 60%；内容宽 = 屏宽 − 56dp、上限 560dp，整体居中；行距 1dp。
            Box(
                Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(top = 16.dp)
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
                                        // 不要在这里把 dismissDrag 清 0：清了会在页面真正移除前先弹回原位一帧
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
                            // 只接「往下拉」，往上不抢手势
                            if (dismissDrag > 0f || dragAmount > 0f) {
                                change.consume()
                                dismissDrag = (dismissDrag + dragAmount).coerceAtLeast(0f)
                            }
                        }
                    }
                    // 标题栏左右滑切歌（照 Melox PlayerHeaderGestures：阈值 48dp、结束给触感）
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
                Column(
                    Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth()
                        .widthIn(max = 560.dp)
                        .padding(horizontal = 28.dp)
                        .playerChrome(chromeAlpha.value, chromeVisible, wakeChrome),
                    horizontalAlignment = Alignment.Start,
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Text(
                        text = track.title,
                        style = MiuixTheme.textStyles.title3.copy(lineHeight = 32.sp),
                        fontWeight = FontWeight.Bold,
                        color = colors.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Start,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = track.artist.ifBlank { "未知艺术家" },
                        style = MiuixTheme.textStyles.footnote1.copy(lineHeight = 20.sp),
                        color = colors.onBackground.copy(alpha = 0.6f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Start,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            // 封面 | 歌词 | 歌曲信息（Melox 没有页码点，横向滑动切换）
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) { page ->
                when (page) {
                    0 -> ArtworkPage(
                        track = track,
                        art = art,
                        isPlaying = isPlaying,
                        hasNext = hasNext,
                        hasPrevious = hasPrevious,
                        lyrics = lyrics,
                        positionMs = positionMs,
                        onNext = onNext,
                        onPrevious = onPrevious,
                    )

                    1 -> LyricsPanel(
                        lyrics = lyrics,
                        positionMs = positionMs,
                        isPlaying = isPlaying,
                        onSeek = onSeek,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = Insets.page)
                            .padding(top = 8.dp),
                    )
                }
            }

            // ── 底部详情区：进度 47dp 区块 → 主控制 72dp → 20dp → 功能行 → 安全区
            Column(
                Modifier
                    .fillMaxWidth()
                    .playerChrome(chromeAlpha.value, chromeVisible, wakeChrome),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                PlayerProgress(
                    positionMs = positionMs,
                    durationMs = duration,
                    hasTrack = true,
                    onSeek = onSeek,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 560.dp)
                        .padding(horizontal = 28.dp),
                )
                PrimaryControlsRow(
                    isPlaying = isPlaying,
                    hasNext = hasNext,
                    hasPrevious = hasPrevious,
                    onTogglePlay = onTogglePlay,
                    onNext = onNext,
                    onPrevious = onPrevious,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 560.dp)
                        .padding(horizontal = 28.dp),
                )
                Spacer(Modifier.height(20.dp))
                FunctionRow(
                    shuffle = shuffle,
                    repeatMode = repeatMode,
                    eqEnabled = eqEnabled,
                    sleepLabel = sleepLabel,
                    onCyclePlaybackMode = {
                        // 顺序(列表循环) → 单曲 → 随机 → 顺序，与 Melox 的三态一致
                        when {
                            shuffle -> {
                                onToggleShuffle()
                                if (repeatMode != 1) onCycleRepeat()
                            }
                            repeatMode == 2 -> onToggleShuffle()
                            else -> onCycleRepeat()
                        }
                    },
                    onCycleSleep = onCycleSleep,
                    onOpenEq = onOpenEq,
                    onOpenQueue = onOpenQueue,
                    onMore = onMore,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                )
                Spacer(Modifier.height(panelBottom))
            }
        }
    }
}

/** 封面页：封面 + 封面下的三行歌词预览（有歌词时）。标题/歌手在顶栏，进度与控制由底部负责。 */
@Composable
private fun ArtworkPage(
    track: Track,
    art: androidx.compose.ui.graphics.ImageBitmap?,
    isPlaying: Boolean,
    hasNext: Boolean,
    hasPrevious: Boolean,
    lyrics: List<LyricLine>,
    positionMs: Long,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val scope = rememberCoroutineScope()
    // 上下滑换歌（老版行为，保留）：跟手位移 → 推出去 / 拉回来两段动画
    val swipeAnim = remember { Animatable(0f) }
    var swipeDrag by remember { mutableFloatStateOf(0f) }
    var swiping by remember { mutableStateOf(false) }
    val shownSwipe = if (swiping) swipeAnim.value else swipeDrag

    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Melox：内容宽 = 屏宽 − 56dp（上限 560dp），封面再按可用高收一刀；播放态四周 6dp，暂停态 24dp
        val contentWidth = minOf(maxWidth - 56.dp, 560.dp).coerceAtLeast(0.dp)
        val side = minOf(contentWidth, maxHeight).coerceAtLeast(0.dp)
        val innerPadding = if (isPlaying) 6.dp else 24.dp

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
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .size(side)
                        // Melox 的封面带一圈 16dp 模糊投影（`PLAYBACK_ARTWORK_SHADOW_BLUR_RADIUS`），
                        // 这里用系统阴影近似，别让封面硬贴在流场背景上
                        .shadow(
                            elevation = 16.dp,
                            shape = RoundedCornerShape(12.dp),
                            clip = false,
                            ambientColor = Color.Black.copy(alpha = 0.45f),
                            spotColor = Color.Black.copy(alpha = 0.45f),
                        )
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surface),
                    contentAlignment = Alignment.Center,
                ) {
                    FlippingArtwork(
                        art = art,
                        fallbackText = track.title.take(1),
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                    )
                }

                // Melox 封面页下面挂三行歌词（上一句 / 当前句 / 下一句），只在有歌词时出现
                if (lyrics.isNotEmpty()) {
                    val current = lyrics.indexOfLast { it.timeMs <= positionMs }.coerceAtLeast(0)
                    Spacer(Modifier.height(18.dp))
                    Column(
                        Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf(current - 1, current, current + 1).forEach { index ->
                            val line = lyrics.getOrNull(index) ?: return@forEach
                            Text(
                                text = line.text,
                                fontSize = if (index == current) 16.sp else 14.sp,
                                color = colors.onBackground.copy(
                                    alpha = when {
                                        index < current -> 0.40f
                                        index > current -> 0.45f
                                        else -> 0.95f
                                    },
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 进度条：照 Melox `PlayerProgress`。
 *
 * - 整块高 47dp（`PLAYER_PROGRESS_IDLE_BOTTOM` 15dp + 到主控制行 32dp）；
 * - 触摸目标 24dp，静止 6dp、按下 12dp 并左右各撑 8dp（`spring(0.85/550)`），松手弹回；
 * - 没有圆头滑块，整条就是指示器本体；前景取前景色 60%，轨道取前景色 30% × 60%；
 * - 时间文字 footnote1，压在 23dp 处（条下 8dp），左右各贴边。
 */
@Composable
private fun PlayerProgress(
    positionMs: Long,
    durationMs: Long,
    hasTrack: Boolean,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val emphasis = colors.onBackground
    val indicator = emphasis.copy(alpha = 0.6f)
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
        label = "playerProgressHeight",
    )
    val barExpansion by animateDpAsState(
        targetValue = if (seeking) 8.dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 550f),
        label = "playerProgressWidth",
    )

    Box(modifier.height(47.dp)) {
        BoxWithConstraints(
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
            val trackWidth = maxWidth
            LinearProgressIndicator(
                progress = { fraction },
                colors = ProgressIndicatorDefaults.progressIndicatorColors(
                    foregroundColor = if (hasTrack) indicator else indicator.copy(alpha = 0.36f),
                    backgroundColor = indicator.copy(alpha = 0.18f),
                ),
                height = barHeight,
                modifier = Modifier.width(trackWidth + barExpansion),
            )
        }
        Row(
            Modifier
                .fillMaxWidth()
                .offset(y = 23.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = playerProgressTime(displayed.toLong()),
                style = MiuixTheme.textStyles.footnote1,
                color = emphasis.copy(alpha = 0.6f),
            )
            Text(
                text = playerProgressTime(durationMs),
                style = MiuixTheme.textStyles.footnote1,
                color = emphasis.copy(alpha = 0.6f),
            )
        }
    }
}

private fun playerProgressTime(ms: Long): String {
    val text = trackDuration(ms.coerceAtLeast(0L))
    return if (ms.coerceAtLeast(0L) < 600_000L) "0$text" else text
}

/**
 * 主控制行：照 Melox `playerPrimaryControlLayout`。
 *
 * 左右键可见图标 26dp / 触摸 56dp，中间播放键图标 42dp / 触摸 72dp，
 * 相邻触摸区至少 12dp；可用宽度够时四段等距平分，否则退化成居中的触摸组。
 * 播放键是**裸图标**（Melox 没有实心圆底），按下整体缩到 0.94。
 */
@Composable
private fun PrimaryControlsRow(
    isPlaying: Boolean,
    hasNext: Boolean,
    hasPrevious: Boolean,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val tint = colors.onBackground

    BoxWithConstraints(modifier.height(72.dp)) {
        val sideIcon = 26.dp
        val playIcon = 42.dp
        val sideTouch = 56.dp
        val playTouch = 72.dp
        val minGap = 12.dp + (sideTouch - sideIcon) / 2f + (playTouch - playIcon) / 2f
        val equalGap = ((maxWidth - sideIcon * 2f - playIcon) / 4f).coerceAtLeast(0.dp)

        val previousTouchOffset: Dp
        val playPauseTouchOffset: Dp
        val nextTouchOffset: Dp
        if (equalGap >= minGap) {
            previousTouchOffset = equalGap - (sideTouch - sideIcon) / 2f
            playPauseTouchOffset = equalGap * 2f + sideIcon - (playTouch - playIcon) / 2f
            nextTouchOffset = equalGap * 3f + sideIcon + playIcon - (sideTouch - sideIcon) / 2f
        } else {
            val groupWidth = sideTouch * 2f + playTouch + minGap * 2f
            previousTouchOffset = ((maxWidth - groupWidth) / 2f).coerceAtLeast(0.dp)
            playPauseTouchOffset = previousTouchOffset + sideTouch + minGap
            nextTouchOffset = playPauseTouchOffset + playTouch + minGap
        }

        Box(
            Modifier
                .align(Alignment.CenterStart)
                .offset(x = previousTouchOffset)
                .size(sideTouch)
                .clickable(enabled = hasPrevious, onClick = onPrevious),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = PlayerGlyphs.SkipPrevious,
                contentDescription = "上一首",
                modifier = Modifier.size(sideIcon),
                tint = if (hasPrevious) tint else tint.copy(alpha = 0.3f),
            )
        }

        // 播放键：裸图标 + 按压 0.94 缓动（Melox PlayerControlPressFeedback / IconTransition）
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
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .offset(x = playPauseTouchOffset)
                .size(playTouch)
                .graphicsLayer {
                    scaleX = pressScale
                    scaleY = pressScale
                }
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                ) { onTogglePlay() },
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
                    modifier = Modifier.size(playIcon),
                    tint = tint,
                )
            }
        }

        Box(
            Modifier
                .align(Alignment.CenterStart)
                .offset(x = nextTouchOffset)
                .size(sideTouch)
                .clickable(enabled = hasNext, onClick = onNext),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = PlayerGlyphs.SkipNext,
                contentDescription = "下一首",
                modifier = Modifier.size(sideIcon),
                tint = if (hasNext) tint else tint.copy(alpha = 0.3f),
            )
        }
    }
}

/**
 * 功能行：照 Melox `PlayerDetails` 的第二排——五颗 28dp 图标、等距排开、前景色 60%。
 * 顺序与 Melox 截图一致：播放模式 / 定时 / 音效 / 播放队列 / 更多（竖三点）。
 */
@Composable
private fun FunctionRow(
    shuffle: Boolean,
    repeatMode: Int,
    eqEnabled: Boolean,
    sleepLabel: String,
    onCyclePlaybackMode: () -> Unit,
    onCycleSleep: () -> Unit,
    onOpenEq: () -> Unit,
    onOpenQueue: () -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val tint = colors.onBackground.copy(alpha = 0.6f)

    Row(
        modifier,
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FunctionIconButton(onClick = onCyclePlaybackMode) {
            Icon(
                imageVector = when {
                    shuffle -> PlayerGlyphs.Shuffle
                    repeatMode == 2 -> PlayerGlyphs.RepeatOne
                    else -> PlayerGlyphs.Repeat
                },
                contentDescription = "播放模式",
                modifier = Modifier.size(28.dp),
                tint = tint,
            )
        }
        FunctionIconButton(onClick = onCycleSleep) {
            Icon(
                imageVector = MiuixIcons.Timer,
                contentDescription = sleepLabel,
                modifier = Modifier.size(28.dp),
                tint = tint,
            )
        }
        FunctionIconButton(onClick = onOpenEq) {
            Icon(
                imageVector = PlayerGlyphs.Tune,
                contentDescription = "音效",
                modifier = Modifier.size(28.dp),
                tint = if (eqEnabled) colors.primary.copy(alpha = 0.9f) else tint,
            )
        }
        FunctionIconButton(onClick = onOpenQueue) {
            Icon(
                imageVector = MiuixIcons.Playlist,
                contentDescription = "播放队列",
                modifier = Modifier.size(28.dp),
                tint = tint,
            )
        }
        FunctionIconButton(onClick = onMore) {
            Icon(
                imageVector = MiuixIcons.More,
                contentDescription = "歌曲操作",
                modifier = Modifier.size(28.dp),
                tint = tint,
            )
        }
    }
}

@Composable
private fun FunctionIconButton(onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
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

@Composable
private fun PillTool(
    text: String,
    icon: ImageVector?,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val highlight = rememberMeloxHighlight(spotRadius = 48.dp)
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            // 不用 surface：浅色主题下它是纯白，压在洗色背景上就是三块白板。
            // 改用「前景色 7%」的淡淡蒙版，深浅色主题下都只是轻轻托一层，不抢封面。
            .background(colors.onBackground.copy(alpha = 0.07f))
            .clickable(interactionSource = interaction, indication = null) { onClick() }
            .glassPress(interaction)
            .then(highlight.modifier)
            .then(highlight.gestureModifier)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(15.dp),
                tint = colors.onBackgroundVariant,
            )
            Spacer(Modifier.width(5.dp))
        }
        Text(text = text, fontSize = 11.5.sp, color = colors.onBackgroundVariant)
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
    positionMs: Long,
    isPlaying: Boolean,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    // 进度回填只有 ~500ms 一次（PlaybackController.syncProgress），逐字点亮要帧级时钟：
    // 以最近的 positionMs 为锚、播放中用帧时间补齐，暂停就停在锚点，不虚推。
    var smoothPosition by remember { mutableLongStateOf(positionMs) }
    LaunchedEffect(positionMs, isPlaying) {
        smoothPosition = positionMs
        if (!isPlaying) return@LaunchedEffect
        val anchorMs = positionMs
        var anchorAt = 0L
        while (true) {
            val now = withFrameNanos { it }
            if (anchorAt == 0L) anchorAt = now
            smoothPosition = anchorMs + (now - anchorAt) / 1_000_000L
        }
    }
    val currentIndex = if (lyrics.isEmpty()) {
        0
    } else {
        lyrics.indexOfLast { it.timeMs <= positionMs }.coerceAtLeast(0)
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
) {
    val progress = fill.coerceIn(0f, 1f)
    val litCount = (text.length * progress).roundToInt().coerceIn(0, text.length)
    val styled = remember(text, litCount, baseColor, fillColor) {
        buildAnnotatedString {
            if (litCount > 0) {
                withStyle(SpanStyle(color = fillColor)) {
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
                contentScale = ContentScale.Crop,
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










