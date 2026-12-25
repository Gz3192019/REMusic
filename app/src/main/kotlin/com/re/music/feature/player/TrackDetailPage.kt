package com.re.music.feature.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.data.Track
import com.re.music.data.lyrics.LyricLine
import com.re.music.data.track.CoverOverrideStore
import com.re.music.data.track.TrackText
import com.re.music.data.track.importCoverFromUri
import com.re.music.data.track.saveCoverToGallery
import com.re.music.ui.design.AdaptiveLayout
import com.re.music.ui.design.Insets
import com.re.music.ui.design.PlayerGlyphs
import com.re.music.ui.design.boostSaturation
import com.re.music.ui.design.rememberArtworkColor
import com.re.music.ui.isInDarkTheme
import com.re.music.ui.playback.DynamicFlowBackground
import com.re.music.ui.playback.rememberDynamicFlowBackgroundState
import com.re.music.ui.shell.LocalPlayerCoverMorph
import com.re.music.ui.shell.rememberAlbumArt
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Favorites
import top.yukonga.miuix.kmp.icon.symbol.FavoritesFill
import top.yukonga.miuix.kmp.icon.symbol.NotesFill
import top.yukonga.miuix.kmp.icon.symbol.Playlist
import top.yukonga.miuix.kmp.icon.symbol.Timer
import top.yukonga.miuix.kmp.icon.symbol.Tune
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 播放页（v1.0.74 按 Melox Portrait 播放页重排版）。
 *
 * 结构（照 Melox `FullPlayerScreen` 竖屏）：
 * - 顶栏不再有「收起 / 正在播放 / 更多 / 音效」四颗按钮：左上直接是大标题 + 歌手/专辑，
 *   右上只留收藏；左右滑顶栏切歌（48dp 阈值 + 震动），下拉收起（只接向下）。
 * - 主体是两页横滑 pager：**封面页 | 歌词页**，不再有第三页「歌曲信息」和圆点指示器；
 *   歌曲信息 / 下一首播放 / 下载都在「更多」抽屉（[TrackActionSheet]）里。
 * - 封面页：大圆角封面（播放时弹簧放大、暂停时稍微收回，照 Melox 的 artworkPadding），
 *   换歌绕 Y 轴定向翻转；下面依次是 Melox 进度条、三颗主控制（上一首 / 纯图标播放键 /
 *   下一首，主键不再套彩色圆底）、底部六颗细线图标（播放模式 / 定时 / 音效与倍速 / 歌词 /
 *   队列 / 更多）。
 * - 播放页不再有二级页：定时是抽屉（[SleepTimerSheet]），音效与倍速是抽屉（AppShell
 *   `TrackAudioSheet` 内嵌音效广场），队列 / 歌曲操作原本就是 BottomSheet 抽屉。
 * - 封面页上下滑不再是换歌，改成跟顶栏一致的下拉收起（Melox 的 sheet dismiss 手感）。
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
    lyricsLoading: Boolean = false,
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
    /** 睡眠定时剩余分钟数（0 = 关闭），与设置页共用同一个选择器与状态。 */
    sleepValue: Int = 0,
    onSelectSleep: (Int) -> Unit = {},
    /** 播放页大封面形状：0 默认（原比例）/ 1 圆角矩形 / 2 圆形。 */
    coverShape: Int = 0,
    progressGlow: Boolean,
    coverFlip: Boolean,
    immersiveCover: Boolean,
    onMore: () -> Unit = {},
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    // 平板横屏（≥840dp 且横向）：封面/控制与歌词左右分栏，不再用竖屏横滑 pager
    val configuration = com.re.music.ui.design.rememberAdaptiveWindowSize()
    val formContext = LocalContext.current
    val formActivity = remember(formContext) { formContext.findPlayerActivity() }
    val inPlayerMultiWindow = formActivity?.isInMultiWindowMode == true || formActivity?.isInPictureInPictureMode == true
    val form = resolvePlayerForm(
        widthDp = configuration.widthDp,
        heightDp = configuration.heightDp,
        immersiveCoverSetting = immersiveCover,
        inMultiWindow = inPlayerMultiWindow,
    )
    val compactWindow = form.kind == PlayerFormKind.COMPACT_WINDOW
    val widePlayer = form.kind == PlayerFormKind.TABLET_SPLIT
    val duration = if (durationMs > 0) durationMs else track.durationMs
    val coverContext = LocalContext.current
    remember(coverContext) { CoverOverrideStore.init(coverContext); true }
    val overrideCover = CoverOverrideStore.overrideOf(track)
    val art = rememberAlbumArt(
        track.albumId,
        track.path,
        track.coverUrl,
        track.matchedCoverUrl,
        overrideCover = overrideCover,
    )
    val pagerState = rememberPagerState { 2 }
    val scope = rememberCoroutineScope()
    var showSleepPicker by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    var coverActionsVisible by remember(track.id) { mutableStateOf(false) }
    var showCoverPicker by remember { mutableStateOf(false) }
    LaunchedEffect(widePlayer) { coverActionsVisible = false }
    LaunchedEffect(pagerState.currentPage) { if (pagerState.currentPage != 0) coverActionsVisible = false }
    val coverActionHandlers = CoverActionHandlers(
        visible = coverActionsVisible,
        hasOverride = overrideCover.isNotBlank(),
        onToggle = { on ->
            if (on) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            coverActionsVisible = on
        },
        onSave = {
            scope.launch {
                val ok = saveCoverToGallery(coverContext, art, track.title)
                Toast.makeText(
                    coverContext,
                    if (ok) "已保存封面到相册" else "保存失败：暂无可用封面",
                    Toast.LENGTH_SHORT,
                ).show()
            }
        },
        onPick = { showCoverPicker = true },
        onRestore = {
            CoverOverrideStore.remove(coverContext, track)
            Toast.makeText(coverContext, "已还原默认封面", Toast.LENGTH_SHORT).show()
        },
    )
    // Melox 式共享封面：大封面缩成歌词页顶栏左上角的小封面（48dp / 10dp 圆角）。
    // source 在封面页（记录静止位置，忽略 pager 滚动）；target 是顶栏左侧的 48dp 槽位。
    var rootCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var coverSourceRect by remember { mutableStateOf(Rect.Zero) }
    var lyricsCoverTargetRect by remember { mutableStateOf(Rect.Zero) }
    val coverMorph = LocalPlayerCoverMorph.current
    SideEffect {
        coverMorph?.let {
            it.targetCornerDp = if (coverShape == 1) 12f else 18f
            it.targetCircle = coverShape == 2
            it.targetCrop = coverShape != 0
        }
    }

    // 切歌方向：驱动封面翻转方向（下一首向左翻、上一首向右翻）
    val directionHolder = remember { intArrayOf(1, currentIndex) }
    val flipDirection = remember(track.id, currentIndex) {
        val previous = directionHolder[1]
        val direction = if (currentIndex < previous) -1 else 1
        directionHolder[0] = direction
        directionHolder[1] = currentIndex
        direction
    }

    // 下拉收起：跟手位移 + 松手回弹，超过 14% 屏高就 pop
    val dismissAnim = remember { Animatable(0f) }
    var dismissDrag by remember { mutableFloatStateOf(0f) }
    var dismissing by remember { mutableStateOf(false) }
    var stageHeight by remember { mutableFloatStateOf(1f) }
    val shownDismiss = if (dismissing) dismissAnim.value else dismissDrag
    val dismissT = (shownDismiss / (stageHeight * 0.42f)).coerceIn(0f, 1f)
    val dismissGesture = Modifier.pointerInput(stageHeight) {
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
            if (dismissDrag > 0f || dragAmount > 0f) {
                change.consume()
                dismissDrag = (dismissDrag + dragAmount).coerceAtLeast(0f)
            }
        }
    }

    Box(
        modifier
            .fillMaxSize()
            .onSizeChanged { stageHeight = it.height.toFloat() }
            .onGloballyPositioned { rootCoordinates = it }
            .graphicsLayer {
                translationY = shownDismiss
                val scale = 1f - dismissT * 0.055f
                scaleX = scale
                scaleY = scale
                alpha = 1f
            }
            .background(colors.background),
    ) {
        // 封面色洗底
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

        // 动态流背景（Melox DynamicFlowBackground 移植）
        val flowState = rememberDynamicFlowBackgroundState()
        DynamicFlowBackground(
            state = flowState,
            artwork = art?.asAndroidBitmap(),
            animate = isPlaying && (widePlayer || pagerState.settledPage == 0),
            // v1.0.80：动态流背景整体加一层轻度模糊，边缘更柔和不抢歌词
            modifier = Modifier.fillMaxSize().blur(16.dp),
            dark = dark,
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

        // 顶部护底，保证左上标题在取色/流场背景上仍清晰
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(132.dp)
                .background(
                    Brush.verticalGradient(
                        0.0f to colors.background.copy(alpha = 0.55f),
                        0.55f to colors.background.copy(alpha = 0.22f),
                        1.0f to Color.Transparent,
                    ),
                ),
        )

        if (widePlayer) {
            WidePlayerLayout(
                track = track,
                art = art,
                direction = flipDirection,
                coverShape = coverShape,
                rootCoordinates = { rootCoordinates },
                onArtworkSlotBounds = { rect -> coverMorph?.let { m -> m.targetRestRect = rect } },
                coverAlpha = { if (coverMorph?.inFlight() == true) 0f else 1f },
                isPlaying = isPlaying,
                positionProvider = positionMs,
                progressGlow = progressGlow,
                flipEnabled = coverFlip,
                actions = coverActionHandlers,
                durationMs = duration,
                hasNext = hasNext,
                hasPrevious = hasPrevious,
                lyrics = lyrics,
                lyricsLoading = lyricsLoading,
                favorite = favorite,
                shuffle = shuffle,
                repeatMode = repeatMode,
                sleepValue = sleepValue,
                onToggleFavorite = onToggleFavorite,
                onTogglePlay = onTogglePlay,
                onNext = onNext,
                onPrevious = onPrevious,
                onSeek = onSeek,
                onOpenQueue = onOpenQueue,
                onOpenEq = onOpenEq,
                onCyclePlayMode = onCyclePlayMode,
                onShowSleep = { showSleepPicker = true },
                onMore = onMore,
                onBack = onBack,
                modifier = Modifier.fillMaxSize(),
            )
        } else if (form.kind == PlayerFormKind.PHONE_LANDSCAPE) {
            LandscapeFormLayout(
                track = track,
                art = art,
                direction = flipDirection,
                coverShape = coverShape,
                flipEnabled = coverFlip,
                progressGlow = progressGlow,
                isPlaying = isPlaying,
                positionProvider = positionMs,
                durationMs = duration,
                hasNext = hasNext,
                hasPrevious = hasPrevious,
                lyrics = lyrics,
                lyricsLoading = lyricsLoading,
                favorite = favorite,
                shuffle = shuffle,
                repeatMode = repeatMode,
                sleepValue = sleepValue,
                immersiveLandscape = form.immersiveLandscape,
                onToggleFavorite = onToggleFavorite,
                onTogglePlay = onTogglePlay,
                onNext = onNext,
                onPrevious = onPrevious,
                onSeek = onSeek,
                onOpenQueue = onOpenQueue,
                onOpenEq = onOpenEq,
                onCyclePlayMode = onCyclePlayMode,
                onShowSleep = { showSleepPicker = true },
                onMore = onMore,
                onBack = onBack,
                rootCoordinates = { rootCoordinates },
                onArtworkSlotBounds = { rect ->
                    coverSourceRect = rect
                    coverMorph?.targetRestRect = rect
                },
                coverAlpha = { if (coverMorph?.inFlight() == true) 0f else 1f },
                actions = coverActionHandlers,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
        Column(Modifier.fillMaxSize()) {
            // 顶栏：左上标题 + 歌手/专辑，右上收藏；左右滑切歌、下拉收起。
            // 封面页标题居中；滑向歌词页时标题随进度向右靠（Melox 式封面缩小上移 + 标题右移衔接）。
            val headerProgress = {
                (pagerState.currentPage + pagerState.currentPageOffsetFraction).coerceIn(0f, 1f)
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = if (compactWindow) 46.dp else 56.dp)
                    .background(
                        // v1.0.80：顶栏下缘羽化护底，向下渐隐到透明，歌词/封面滚过来不会硬切
                        Brush.verticalGradient(
                            0.0f to colors.background.copy(alpha = 0.62f),
                            0.55f to colors.background.copy(alpha = 0.30f),
                            1.0f to Color.Transparent,
                        ),
                    )
                    .statusBarsPadding()
                    .padding(top = 8.dp, bottom = if (compactWindow) 8.dp else 18.dp)
                    .then(dismissGesture)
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
                // 歌词页顶栏左上角的小封面落点（共享封面会飞到这儿停住）
                Box(
                    Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 20.dp)
                        .size(48.dp)
                        .onGloballyPositioned { coords ->
                            val root = rootCoordinates
                            if (root != null) {
                                val pos = root.localPositionOf(coords, includeMotionFrameOfReference = false)
                                lyricsCoverTargetRect = Rect(
                                    pos.x,
                                    pos.y,
                                    pos.x + coords.size.width,
                                    pos.y + coords.size.height,
                                )
                            }
                        },
                )
                AnimatedContent(
                    targetState = track,
                    transitionSpec = {
                        fadeIn(tween(200)) togetherWith fadeOut(tween(130))
                    },
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                    label = "playerHeader",
                ) { shown ->
                    Column(
                        Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        // Melox PlayerHeader：每行各自从「整行居中」插值到「贴小封面左侧对齐」，
                        // 不是整个文字区一起平移。大标题与小字最终左对齐在同一条 x 上。
                        AlignedHeaderLine(
                            text = shown.title.ifBlank { "未知曲目" },
                            fontSize = 22.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onBackground,
                            progress = headerProgress,
                        )
                        Spacer(Modifier.height(3.dp))
                        AlignedHeaderLine(
                            text = TrackText.artistAlbum(shown).ifBlank { "未知艺术家" },
                            fontSize = 13.sp,
                            color = colors.onBackgroundVariant,
                            progress = headerProgress,
                        )
                    }
                }
                Box(Modifier.align(Alignment.CenterEnd).padding(end = 10.dp)) {
                    PlayerIconButton(
                        onClick = onToggleFavorite,
                        size = 46.dp,
                    ) {
                        Icon(
                            painter = rememberSymbolPainter(
                                if (favorite) MiuixIcons.Symbol.FavoritesFill else MiuixIcons.Symbol.Favorites,
                            ),
                            contentDescription = if (favorite) "取消收藏" else "收藏",
                            modifier = Modifier.size(25.dp),
                            tint = if (favorite) colors.primary else colors.onBackgroundVariant,
                        )
                    }
                }
            }

            // 两页横滑：封面 | 歌词（Melox 没有圆点指示器和第三页）
            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 1,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) { page ->
                // 封面→歌词切页过渡：歌词页随进度淡入/轻缩放；封面页的缩小上移在 CoverFace 内单独做
                val pageTransition = Modifier.graphicsLayer {
                    if (page != 0) {
                        val progress = (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                            .coerceIn(0f, 1f)
                        val enter = 1f - progress
                        val s = 1f - 0.06f * enter
                        scaleX = s
                        scaleY = s
                        alpha = 1f - 0.55f * enter
                    }
                }
                when (page) {
                    0 -> CoverFace(
                        compact = compactWindow,
                        immersive = form.immersiveActive,
                        positionProvider = positionMs,
                        progressGlow = progressGlow,
                        durationMs = duration,
                        isPlaying = isPlaying,
                        hasNext = hasNext,
                        hasPrevious = hasPrevious,
                        onTogglePlay = onTogglePlay,
                        onNext = onNext,
                        onPrevious = onPrevious,
                        onSeek = onSeek,
                        rootCoordinates = { rootCoordinates },
                        onArtworkSlotBounds = { rect ->
                            coverSourceRect = rect
                            coverMorph?.targetRestRect = rect
                        },
                        pageProgress = {
                            (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                                .coerceIn(0f, 1f)
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .then(dismissGesture),
                    )

                    else -> LyricsPanel(
                        lyrics = lyrics,
                        loading = lyricsLoading,
                        positionProvider = positionMs,
                        isPlaying = isPlaying,
                        onSeek = onSeek,
                        modifier = Modifier
                            .fillMaxSize()
                            .then(pageTransition)
                            .padding(horizontal = Insets.page)
                            .padding(top = 8.dp),
                    )
                }
            }

            // 底部细线图标栏（照 Melox：全部无文字；保留咱们自己的收藏用顶栏心形、歌词用词本键；紧凑小窗收起）
            if (form.showBottomIconBar) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp)
                    .padding(top = 2.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                val modeIcon = when {
                    shuffle -> PlayerGlyphs.Shuffle
                    repeatMode == 1 -> PlayerGlyphs.RepeatOne
                    else -> PlayerGlyphs.Repeat
                }
                BottomPlayerButton(
                    onClick = onCyclePlayMode,
                    description = when {
                        shuffle -> "随机播放"
                        repeatMode == 1 -> "单曲循环"
                        else -> "列表循环"
                    },
                    active = shuffle || repeatMode != 0,
                ) { tint ->
                    Icon(
                        imageVector = modeIcon,
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                        tint = tint,
                    )
                }
                BottomPlayerButton(
                    onClick = { showSleepPicker = true },
                    description = if (sleepValue > 0) "定时关闭 · 剩余 $sleepValue 分钟" else "定时关闭",
                    active = sleepValue > 0,
                ) { tint ->
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Timer),
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                        tint = tint,
                    )
                }
                BottomPlayerButton(
                    onClick = onOpenEq,
                    description = "播放与音效",
                    active = false,
                ) { tint ->
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Tune),
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                        tint = tint,
                    )
                }
                BottomPlayerButton(
                    onClick = {
                        scope.launch {
                            pagerState.animateScrollToPage(if (pagerState.currentPage == 1) 0 else 1)
                        }
                    },
                    description = "歌词",
                    active = pagerState.currentPage == 1,
                ) { tint ->
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.NotesFill),
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                        tint = tint,
                    )
                }
                BottomPlayerButton(
                    onClick = onOpenQueue,
                    description = "播放队列",
                    active = false,
                ) { tint ->
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Playlist),
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                        tint = tint,
                    )
                }
                BottomPlayerButton(
                    onClick = onMore,
                    description = "更多",
                    active = false,
                ) { tint ->
                    Icon(
                        imageVector = PlayerGlyphs.MoreHoriz,
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                        tint = tint,
                    )
                }
            }
            }
        }

        // 共享封面层：盖在 pager 之上（跨页不被裁切），从大封面插值飞到顶栏小封面
        SharedArtwork(
            art = art,
            fallbackText = track.title.ifBlank { "音乐" }.take(1),
            direction = flipDirection,
            flipEnabled = coverFlip && form.coverFlipEnabled,
            actions = coverActionHandlers,
            coverShape = coverShape,
            isPlaying = isPlaying,
            sourceRect = coverSourceRect,
            targetRect = lyricsCoverTargetRect,
            progress = {
                (pagerState.currentPage + pagerState.currentPageOffsetFraction).coerceIn(0f, 1f)
            },
            layerAlpha = { if (coverMorph?.inFlight() == true) 0f else 1f },
            immersive = form.immersiveActive,
        )
        }

        // 睡眠定时：抽屉式弹出（不再用 Dialog，与 Melox 的 SleepTimerSheet 一致）
        SleepTimerSheet(
            show = showSleepPicker,
            currentMinutes = sleepValue,
            onConfirm = { minutes ->
                onSelectSleep(minutes)
                showSleepPicker = false
            },
            onDismiss = { showSleepPicker = false },
        )

        CoverPickerSheet(
            show = showCoverPicker,
            track = track,
            hasOverride = overrideCover.isNotBlank(),
            onPickLocalUri = { uri ->
                scope.launch {
                    val ok = importCoverFromUri(coverContext, uri, track)
                    Toast.makeText(
                        coverContext,
                        if (ok) "封面已更新" else "图片读取失败，请换一张试试",
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            },
            onPickOnlineUrl = { url ->
                CoverOverrideStore.put(coverContext, track, url)
                showCoverPicker = false
                Toast.makeText(coverContext, "封面已更新", Toast.LENGTH_SHORT).show()
            },
            onRestore = {
                CoverOverrideStore.remove(coverContext, track)
                showCoverPicker = false
                Toast.makeText(coverContext, "已还原默认封面", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { showCoverPicker = false },
        )
    }
}

/**
 * 平板横屏播放页（v1.0.83）：左右双栏。
 * 左栏：返回/标题/收藏 + 封面 + 进度条与播放控制；右栏：歌词 + 底部功能图标。
 * 不再保留竖屏的封面/歌词横滑，避免宽屏上大片留白。
 */
@Composable
private fun WidePlayerLayout(
    track: Track,
    art: ImageBitmap?,
    direction: Int,
    coverShape: Int,
    rootCoordinates: () -> LayoutCoordinates?,
    onArtworkSlotBounds: (Rect) -> Unit,
    coverAlpha: () -> Float,
    isPlaying: Boolean,
    positionProvider: () -> Long,
    progressGlow: Boolean,
    flipEnabled: Boolean,
    actions: CoverActionHandlers,
    durationMs: Long,
    hasNext: Boolean,
    hasPrevious: Boolean,
    lyrics: List<LyricLine>,
    lyricsLoading: Boolean,
    favorite: Boolean,
    shuffle: Boolean,
    repeatMode: Int,
    sleepValue: Int,
    onToggleFavorite: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Long) -> Unit,
    onOpenQueue: () -> Unit,
    onOpenEq: () -> Unit,
    onCyclePlayMode: () -> Unit,
    onShowSleep: () -> Unit,
    onMore: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val artShrink by animateFloatAsState(
        targetValue = if (isPlaying) 0f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 200f),
        label = "wideArtShrink",
    )
    val artShape = when (coverShape) {
        2 -> CircleShape
        1 -> RoundedCornerShape(12.dp)
        else -> RoundedCornerShape(18.dp)
    }
    val artScale = if (coverShape == 0) ContentScale.Fit else ContentScale.Crop
    val modeIcon = when {
        shuffle -> PlayerGlyphs.Shuffle
        repeatMode == 1 -> PlayerGlyphs.RepeatOne
        else -> PlayerGlyphs.Repeat
    }

    Row(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 左栏：封面 + 曲目信息 + 进度/播放控制
        Column(
            modifier = Modifier
                .weight(0.46f)
                .fillMaxHeight()
                .padding(end = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PlayerIconButton(onClick = onBack, size = 44.dp) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Back),
                        contentDescription = "返回",
                        modifier = Modifier.size(24.dp),
                        tint = colors.onBackground,
                    )
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp),
                ) {
                    Text(
                        text = track.title.ifBlank { "未知曲目" },
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = TrackText.artistAlbum(track).ifBlank { "未知艺术家" },
                        fontSize = 13.sp,
                        color = colors.onBackgroundVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                PlayerIconButton(onClick = onToggleFavorite, size = 46.dp) {
                    Icon(
                        painter = rememberSymbolPainter(
                            if (favorite) MiuixIcons.Symbol.FavoritesFill else MiuixIcons.Symbol.Favorites,
                        ),
                        contentDescription = if (favorite) "取消收藏" else "收藏",
                        modifier = Modifier.size(24.dp),
                        tint = if (favorite) colors.primary else colors.onBackgroundVariant,
                    )
                }
            }

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                val side = minOf(maxWidth * 0.90f, maxHeight * 0.94f, 420.dp)
                Box(
                    modifier = Modifier
                        .size(side)
                        .aspectRatio(1f)
                        .onGloballyPositioned { coords ->
                            val root = rootCoordinates()
                            if (root != null) {
                                val pos = root.localPositionOf(
                                    coords,
                                    includeMotionFrameOfReference = false,
                                )
                                onArtworkSlotBounds(
                                    Rect(
                                        pos.x,
                                        pos.y,
                                        pos.x + coords.size.width,
                                        pos.y + coords.size.height,
                                    ),
                                )
                            }
                        }
                        .clip(artShape)
                        .then(if (art == null) Modifier.background(colors.surface) else Modifier)
                        .pointerInput(track.id, actions.visible) {
                            detectTapGestures(
                                onTap = { if (actions.visible) actions.onToggle(false) },
                                onLongPress = { actions.onToggle(true) },
                            )
                        },                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val shrink = 1f - artShrink * 0.05f
                                scaleX = shrink
                                scaleY = shrink
                                alpha = coverAlpha()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        FlippingArtwork(
                            art = art,
                            fallbackText = track.title.ifBlank { "音乐" }.take(1),
                            direction = direction,
                            flipEnabled = flipEnabled,
                            contentScale = artScale,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    CoverActionOverlay(
                        handlers = actions,
                        onDismiss = { actions.onToggle(false) },
                        visibilityFraction = { 1f },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            ScrubBar(
                positionProvider = positionProvider,
                durationMs = durationMs,
                onSeek = onSeek,
                glow = progressGlow,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PlayerIconButton(
                    onClick = onPrevious,
                    enabled = hasPrevious,
                    size = 58.dp,
                ) {
                    Icon(
                        imageVector = PlayerGlyphs.SkipPrevious,
                        contentDescription = "上一首",
                        modifier = Modifier.size(30.dp),
                        tint = colors.onBackground.copy(alpha = if (hasPrevious) 0.92f else 0.3f),
                    )
                }
                PlayerIconButton(
                    onClick = onTogglePlay,
                    size = 74.dp,
                    pressScale = 0.92f,
                ) {
                    AnimatedContent(
                        targetState = isPlaying,
                        transitionSpec = {
                            (scaleIn(
                                animationSpec = spring(dampingRatio = 0.7f, stiffness = 500f),
                                initialScale = 0.55f,
                            ) + fadeIn(tween(120))) togetherWith
                                (scaleOut(tween(90), targetScale = 0.55f) + fadeOut(tween(90)))
                        },
                        label = "widePlayPause",
                    ) { playing ->
                        Icon(
                            imageVector = if (playing) PlayerGlyphs.Pause else PlayerGlyphs.Play,
                            contentDescription = if (playing) "暂停" else "播放",
                            modifier = Modifier.size(48.dp),
                            tint = colors.onBackground,
                        )
                    }
                }
                PlayerIconButton(
                    onClick = onNext,
                    enabled = hasNext,
                    size = 58.dp,
                ) {
                    Icon(
                        imageVector = PlayerGlyphs.SkipNext,
                        contentDescription = "下一首",
                        modifier = Modifier.size(30.dp),
                        tint = colors.onBackground.copy(alpha = if (hasNext) 0.92f else 0.3f),
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
        }

        // 右栏：歌词 + 底部功能入口
        Column(
            modifier = Modifier
                .weight(0.54f)
                .fillMaxHeight()
                .padding(start = 10.dp),
        ) {
            LyricsPanel(
                lyrics = lyrics,
                loading = lyricsLoading,
                positionProvider = positionProvider,
                isPlaying = isPlaying,
                onSeek = onSeek,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(top = 8.dp),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                BottomPlayerButton(
                    onClick = onCyclePlayMode,
                    description = when {
                        shuffle -> "随机播放"
                        repeatMode == 1 -> "单曲循环"
                        else -> "列表循环"
                    },
                    active = shuffle || repeatMode != 0,
                ) { tint ->
                    Icon(
                        imageVector = modeIcon,
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                        tint = tint,
                    )
                }
                BottomPlayerButton(
                    onClick = onShowSleep,
                    description = if (sleepValue > 0) "定时关闭 · 剩余 $sleepValue 分钟" else "定时关闭",
                    active = sleepValue > 0,
                ) { tint ->
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Timer),
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                        tint = tint,
                    )
                }
                BottomPlayerButton(
                    onClick = onOpenEq,
                    description = "播放与音效",
                    active = false,
                ) { tint ->
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Tune),
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                        tint = tint,
                    )
                }
                BottomPlayerButton(
                    onClick = onOpenQueue,
                    description = "播放队列",
                    active = false,
                ) { tint ->
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Playlist),
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                        tint = tint,
                    )
                }
                BottomPlayerButton(
                    onClick = onMore,
                    description = "更多",
                    active = false,
                ) { tint ->
                    Icon(
                        imageVector = PlayerGlyphs.MoreHoriz,
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                        tint = tint,
                    )
                }
            }
        }
    }
}

private fun playerVerticalFeatherBrush(feather: Float): Brush {
    val stops = verticalFeatherStops(feather)
    return Brush.verticalGradient(
        *stops.map { (pos, alpha) -> pos to Color.Black.copy(alpha = alpha) }.toTypedArray(),
    )
}

private fun playerRightFeatherBrush(): Brush {
    val stops = rightFeatherStops(IMMERSIVE_LANDSCAPE_FEATHER)
    return Brush.horizontalGradient(
        *stops.map { (pos, alpha) -> pos to Color.Black.copy(alpha = alpha) }.toTypedArray(),
    )
}

private tailrec fun Context.findPlayerActivity(): Activity? {
    val self = this
    if (self is Activity) return self
    return if (self is ContextWrapper) self.baseContext.findPlayerActivity() else null
}

/**
 * 手机横屏专属布局（第 5.3 口，参考 Megurine `LandscapePlayerLayout` 思路独立实现，不拷代码）：
 * - 非沉浸：左侧大封面（点按切换右侧歌词 / 控制面板，长按呼出封面编辑层），右侧顶栏（返回/标题/收藏/切换）
 *   + 中部歌词或完整控制面板 + 歌词态常驻迷你播放条；横屏高度小也能从容放下全部控制键。
 * - 沉浸封面：封面以屏幕高度为边长在左侧满高出血、右缘 28% smoothstep 羽化融入背景，右侧叠歌词/控制。
 */
@Composable
private fun LandscapeFormLayout(
    track: Track,
    art: ImageBitmap?,
    direction: Int,
    coverShape: Int,
    flipEnabled: Boolean,
    progressGlow: Boolean,
    isPlaying: Boolean,
    positionProvider: () -> Long,
    durationMs: Long,
    hasNext: Boolean,
    hasPrevious: Boolean,
    lyrics: List<LyricLine>,
    lyricsLoading: Boolean,
    favorite: Boolean,
    shuffle: Boolean,
    repeatMode: Int,
    sleepValue: Int,
    immersiveLandscape: Boolean,
    onToggleFavorite: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Long) -> Unit,
    onOpenQueue: () -> Unit,
    onOpenEq: () -> Unit,
    onCyclePlayMode: () -> Unit,
    onShowSleep: () -> Unit,
    onMore: () -> Unit,
    onBack: () -> Unit,
    rootCoordinates: () -> LayoutCoordinates?,
    onArtworkSlotBounds: (Rect) -> Unit,
    coverAlpha: () -> Float,
    actions: CoverActionHandlers,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    var lyricsVisible by remember(track.id) { mutableStateOf(true) }
    val artShape = when (coverShape) {
        2 -> CircleShape
        1 -> RoundedCornerShape(12.dp)
        else -> RoundedCornerShape(18.dp)
    }
    val artScale = if (coverShape == 0 && !immersiveLandscape) ContentScale.Fit else ContentScale.Crop

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val screenHeightDp = maxHeight

        if (immersiveLandscape) {
            // 满高左出血封面：超出右侧主内容 12dp 处开始向右羽化（28% 宽渐变尾）
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .size(screenHeightDp)
                    .graphicsLayer {
                        compositingStrategy = CompositingStrategy.Offscreen
                        alpha = coverAlpha()
                    }
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            brush = playerRightFeatherBrush(),
                            blendMode = BlendMode.DstIn,
                        )
                    },
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(actions.visible) {
                            detectTapGestures(
                                onTap = {
                                    if (actions.visible) {
                                        actions.onToggle(false)
                                    } else {
                                        haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
                                        lyricsVisible = !lyricsVisible
                                    }
                                },
                                onLongPress = { actions.onToggle(true) },
                            )
                        },
                ) {
                    FlippingArtwork(
                        art = art,
                        fallbackText = track.title.ifBlank { "音乐" }.take(1),
                        direction = direction,
                        flipEnabled = false,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 22.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (immersiveLandscape) {
                // 预留左封面出血占位（留出羽化过渡尾，让右栏文字落在实色羽化外区域）
                Spacer(Modifier.width(screenHeightDp * 0.86f))
            } else {
                BoxWithConstraints(
                    modifier = Modifier
                        .weight(0.42f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.Center,
                ) {
                    val side = minOf(maxWidth * 0.92f, maxHeight * 0.86f, 320.dp)
                    Box(
                        modifier = Modifier
                            .size(side)
                            .clip(artShape)
                            .graphicsLayer { alpha = coverAlpha() }
                            .onGloballyPositioned { coords ->
                                val root = rootCoordinates()
                                if (root != null) {
                                    val pos = root.localPositionOf(coords, includeMotionFrameOfReference = false)
                                    onArtworkSlotBounds(
                                        Rect(pos.x, pos.y, pos.x + coords.size.width, pos.y + coords.size.height),
                                    )
                                }
                            }
                            .pointerInput(actions.visible) {
                                detectTapGestures(
                                    onTap = {
                                        if (actions.visible) {
                                            actions.onToggle(false)
                                        } else {
                                            haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
                                            lyricsVisible = !lyricsVisible
                                        }
                                    },
                                    onLongPress = { actions.onToggle(true) },
                                )
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (art == null) {
                            Box(Modifier.fillMaxSize().background(colors.surface))
                        }
                        FlippingArtwork(
                            art = art,
                            fallbackText = track.title.ifBlank { "音乐" }.take(1),
                            direction = direction,
                            flipEnabled = flipEnabled,
                            contentScale = artScale,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }

            Spacer(Modifier.width(if (immersiveLandscape) 8.dp else 20.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PlayerIconButton(onClick = onBack, size = 40.dp) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Back),
                            contentDescription = "返回",
                            modifier = Modifier.size(22.dp),
                            tint = colors.onBackground,
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
                    ) {
                        Text(
                            text = track.title.ifBlank { "未知曲目" },
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = TrackText.artistAlbum(track).ifBlank { "未知艺术家" },
                            fontSize = 12.sp,
                            color = colors.onBackgroundVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    PlayerIconButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
                            lyricsVisible = !lyricsVisible
                        },
                        size = 40.dp,
                    ) {
                        Icon(
                            painter = rememberSymbolPainter(
                                if (lyricsVisible) MiuixIcons.Symbol.Tune else MiuixIcons.Symbol.NotesFill,
                            ),
                            contentDescription = if (lyricsVisible) "显示完整控制面板" else "显示歌词",
                            modifier = Modifier.size(22.dp),
                            tint = colors.primary,
                        )
                    }
                    PlayerIconButton(onClick = onToggleFavorite, size = 40.dp) {
                        Icon(
                            painter = rememberSymbolPainter(
                                if (favorite) MiuixIcons.Symbol.FavoritesFill else MiuixIcons.Symbol.Favorites,
                            ),
                            contentDescription = if (favorite) "取消收藏" else "收藏",
                            modifier = Modifier.size(22.dp),
                            tint = if (favorite) colors.primary else colors.onBackgroundVariant,
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) {
                    Crossfade(
                        targetState = lyricsVisible,
                        animationSpec = tween(260, easing = FastOutSlowInEasing),
                        label = "landscapeRightContent",
                    ) { showLyrics ->
                        if (showLyrics) {
                            LyricsPanel(
                                lyrics = lyrics,
                                loading = lyricsLoading,
                                positionProvider = positionProvider,
                                isPlaying = isPlaying,
                                onSeek = onSeek,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Column(
                                modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp),
                                verticalArrangement = Arrangement.SpaceEvenly,
                            ) {
                                ScrubBar(
                                    positionProvider = positionProvider,
                                    durationMs = durationMs,
                                    onSeek = onSeek,
                                    glow = progressGlow,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceEvenly,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    PlayerIconButton(onClick = onPrevious, enabled = hasPrevious, size = 56.dp) {
                                        Icon(
                                            imageVector = PlayerGlyphs.SkipPrevious,
                                            contentDescription = "上一首",
                                            modifier = Modifier.size(28.dp),
                                            tint = colors.onBackground.copy(alpha = if (hasPrevious) 0.92f else 0.3f),
                                        )
                                    }
                                    PlayerIconButton(onClick = onTogglePlay, size = 72.dp, pressScale = 0.92f) {
                                        Icon(
                                            imageVector = if (isPlaying) PlayerGlyphs.Pause else PlayerGlyphs.Play,
                                            contentDescription = if (isPlaying) "暂停" else "播放",
                                            modifier = Modifier.size(48.dp),
                                            tint = colors.onBackground,
                                        )
                                    }
                                    PlayerIconButton(onClick = onNext, enabled = hasNext, size = 56.dp) {
                                        Icon(
                                            imageVector = PlayerGlyphs.SkipNext,
                                            contentDescription = "下一首",
                                            modifier = Modifier.size(28.dp),
                                            tint = colors.onBackground.copy(alpha = if (hasNext) 0.92f else 0.3f),
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    val modeIcon = when {
                                        shuffle -> PlayerGlyphs.Shuffle
                                        repeatMode == 1 -> PlayerGlyphs.RepeatOne
                                        else -> PlayerGlyphs.Repeat
                                    }
                                    BottomPlayerButton(
                                        onClick = onCyclePlayMode,
                                        description = when {
                                            shuffle -> "随机播放"
                                            repeatMode == 1 -> "单曲循环"
                                            else -> "列表循环"
                                        },
                                        active = shuffle || repeatMode != 0,
                                    ) { tint ->
                                        Icon(
                                            imageVector = modeIcon,
                                            contentDescription = null,
                                            modifier = Modifier.size(24.dp),
                                            tint = tint,
                                        )
                                    }
                                    BottomPlayerButton(
                                        onClick = onShowSleep,
                                        description = "定时关闭",
                                        active = sleepValue > 0,
                                    ) { tint ->
                                        Icon(
                                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Timer),
                                            contentDescription = null,
                                            modifier = Modifier.size(24.dp),
                                            tint = tint,
                                        )
                                    }
                                    BottomPlayerButton(
                                        onClick = onOpenEq,
                                        description = "播放与音效",
                                        active = false,
                                    ) { tint ->
                                        Icon(
                                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Tune),
                                            contentDescription = null,
                                            modifier = Modifier.size(24.dp),
                                            tint = tint,
                                        )
                                    }
                                    BottomPlayerButton(
                                        onClick = onOpenQueue,
                                        description = "播放队列",
                                        active = false,
                                    ) { tint ->
                                        Icon(
                                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Playlist),
                                            contentDescription = null,
                                            modifier = Modifier.size(24.dp),
                                            tint = tint,
                                        )
                                    }
                                    BottomPlayerButton(
                                        onClick = onMore,
                                        description = "更多",
                                        active = false,
                                    ) { tint ->
                                        Icon(
                                            imageVector = PlayerGlyphs.MoreHoriz,
                                            contentDescription = null,
                                            modifier = Modifier.size(24.dp),
                                            tint = tint,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (lyricsVisible) {
                    // 歌词态常驻迷你播放条：看歌词时也能直接暂停/切歌/拖进度
                    Row(
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            ScrubBar(
                                positionProvider = positionProvider,
                                durationMs = durationMs,
                                onSeek = onSeek,
                                glow = progressGlow,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        PlayerIconButton(onClick = onPrevious, enabled = hasPrevious, size = 36.dp) {
                            Icon(
                                imageVector = PlayerGlyphs.SkipPrevious,
                                contentDescription = "上一首",
                                modifier = Modifier.size(22.dp),
                                tint = colors.onBackgroundVariant,
                            )
                        }
                        PlayerIconButton(onClick = onTogglePlay, size = 46.dp) {
                            Icon(
                                imageVector = if (isPlaying) PlayerGlyphs.Pause else PlayerGlyphs.Play,
                                contentDescription = if (isPlaying) "暂停" else "播放",
                                modifier = Modifier.size(28.dp),
                                tint = colors.onBackground,
                            )
                        }
                        PlayerIconButton(onClick = onNext, enabled = hasNext, size = 36.dp) {
                            Icon(
                                imageVector = PlayerGlyphs.SkipNext,
                                contentDescription = "下一首",
                                modifier = Modifier.size(22.dp),
                                tint = colors.onBackgroundVariant,
                            )
                        }
                    }
                }
            }
        }

        CoverActionOverlay(
            handlers = actions,
            onDismiss = { actions.onToggle(false) },
            visibilityFraction = { 1f },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/** 封面页：给共享封面留位 + 进度条 + 三颗主控制（标题与收藏已提到顶栏）。 */
@Composable
private fun CoverFace(
    positionProvider: () -> Long,
    progressGlow: Boolean,
    durationMs: Long,
    isPlaying: Boolean,
    hasNext: Boolean,
    hasPrevious: Boolean,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Long) -> Unit,
    rootCoordinates: () -> LayoutCoordinates?,
    onArtworkSlotBounds: (Rect) -> Unit,
    compact: Boolean,
    immersive: Boolean,
    modifier: Modifier = Modifier,
    /** 0 = 封面页，1 = 歌词页；只读 pager 进度驱动控件淡出，不触发重组。 */
    pageProgress: () -> Float = { 0f },
) {
    val colors = MiuixTheme.colorScheme

    BoxWithConstraints(modifier) {
        val side = when {
            immersive -> maxWidth
            compact -> minOf(maxWidth * 0.72f, maxHeight * 0.40f, 220.dp)
            else -> minOf(maxWidth * 0.86f, maxHeight * 0.60f, 360.dp)
        }
        val slotModifier = (if (immersive) Modifier.fillMaxWidth() else Modifier.size(side))
            .aspectRatio(1f)
            .onGloballyPositioned { coords ->
                val root = rootCoordinates()
                if (root != null) {
                    val pos = root.localPositionOf(coords, includeMotionFrameOfReference = false)
                    onArtworkSlotBounds(
                        Rect(pos.x, pos.y, pos.x + coords.size.width, pos.y + coords.size.height),
                    )
                }
            }

        if (immersive) {
            // 底部渐隐护底：满屏封面上控制键保持可读，滑向歌词页时随 pager 进度淡出
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(230.dp)
                    .graphicsLayer { alpha = (1f - pageProgress() * 1.4f).coerceIn(0f, 1f) }
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.55f to colors.background.copy(alpha = 0.55f),
                            1f to colors.background.copy(alpha = 0.85f),
                        ),
                    ),
            )
        }

        Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.weight(if (immersive) 0.42f else if (compact) 0.30f else 0.85f))
            // 只留空位，真正封面由共享封面层画（跨页不被裁切、可飞入顶栏）
            Box(slotModifier)
            Spacer(Modifier.weight(if (immersive) 1f else if (compact) 0.28f else 0.55f))

            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = if (compact) 16.dp else 22.dp)
                    .graphicsLayer {
                        alpha = (1f - pageProgress() * 1.25f).coerceIn(0f, 1f)
                    },
            ) {
                ScrubBar(
                    positionProvider = positionProvider,
                    durationMs = durationMs,
                    onSeek = onSeek,
                    glow = progressGlow,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(if (compact) 6.dp else 14.dp))

                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PlayerIconButton(
                        onClick = onPrevious,
                        enabled = hasPrevious,
                        size = if (compact) 52.dp else 64.dp,
                    ) {
                        Icon(
                            imageVector = PlayerGlyphs.SkipPrevious,
                            contentDescription = "上一首",
                            modifier = Modifier.size(if (compact) 26.dp else 32.dp),
                            tint = colors.onBackground.copy(alpha = if (hasPrevious) 0.92f else 0.3f),
                        )
                    }
                    PlayerIconButton(
                        onClick = onTogglePlay,
                        size = if (compact) 66.dp else 82.dp,
                        pressScale = 0.92f,
                    ) {
                        AnimatedContent(
                            targetState = isPlaying,
                            transitionSpec = {
                                (scaleIn(
                                    animationSpec = spring(dampingRatio = 0.7f, stiffness = 500f),
                                    initialScale = 0.55f,
                                ) + fadeIn(tween(120))) togetherWith
                                    (scaleOut(tween(90), targetScale = 0.55f) + fadeOut(tween(90)))
                            },
                            label = "playPause",
                        ) { playing ->
                            Icon(
                                imageVector = if (playing) PlayerGlyphs.Pause else PlayerGlyphs.Play,
                                contentDescription = if (playing) "暂停" else "播放",
                                modifier = Modifier.size(if (compact) 44.dp else 54.dp),
                                tint = colors.onBackground,
                            )
                        }
                    }
                    PlayerIconButton(
                        onClick = onNext,
                        enabled = hasNext,
                        size = if (compact) 52.dp else 64.dp,
                    ) {
                        Icon(
                            imageVector = PlayerGlyphs.SkipNext,
                            contentDescription = "下一首",
                            modifier = Modifier.size(if (compact) 26.dp else 32.dp),
                            tint = colors.onBackground.copy(alpha = if (hasNext) 0.92f else 0.3f),
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
            Spacer(Modifier.weight(if (compact) 0.08f else 0.18f))
        }
    }
}
/** 底栏细线图标按钮：Melox 的按下缩放手感，激活态用主题色。 */
@Composable
private fun BottomPlayerButton(
    onClick: () -> Unit,
    description: String,
    active: Boolean,
    content: @Composable (Color) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 500f),
        label = "bottomPress",
    )
    val tint = if (active) colors.primary else colors.onBackgroundVariant.copy(alpha = 0.82f)
    Box(
        Modifier
            .size(46.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClickLabel = description,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        content(tint)
    }
}

/** 播放页主控制按钮：纯图标 + 按下缩放，不再画圆底。 */
@Composable
private fun PlayerIconButton(
    onClick: () -> Unit,
    enabled: Boolean = true,
    size: Dp = 48.dp,
    pressScale: Float = 0.90f,
    content: @Composable () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) pressScale else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 520f),
        label = "iconPress",
    )
    Box(
        Modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

internal fun trackDuration(ms: Long): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    val min = totalSec / 60
    val sec = totalSec % 60
    return "$min:${sec.toString().padStart(2, '0')}"
}

/**
 * 顶栏单行文字（照 Melox `playerLyricsHeaderTextOffset`）：
 * p=0 每行各自在整屏居中；p=1 每行起点都落到小封面右侧 `20 + 48 + 12 = 80dp`
 * （即歌词页大标题与小字左对齐，而不是整块文字区居中或偏移）。
 */
@Composable
private fun AlignedHeaderLine(
    text: String,
    fontSize: androidx.compose.ui.unit.TextUnit,
    color: Color,
    progress: () -> Float,
    modifier: Modifier = Modifier,
    fontWeight: FontWeight? = null,
) {
    val density = LocalDensity.current
    val coverInsetPx = with(density) { (20.dp + 48.dp + 12.dp).roundToPx() }
    val rightReservePx = with(density) { 56.dp.roundToPx() }
    Layout(
        modifier = modifier.fillMaxWidth(),
        content = {
            Text(
                text = text,
                fontSize = fontSize,
                fontWeight = fontWeight,
                color = color,
                textAlign = TextAlign.Start,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                softWrap = false,
            )
        },
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val maxTextWidth = (width - coverInsetPx - rightReservePx).coerceAtLeast(0)
        val placeable = measurables.single().measure(
            Constraints(
                minWidth = 0,
                maxWidth = maxTextWidth,
                minHeight = 0,
                maxHeight = constraints.maxHeight,
            ),
        )
        val p = progress().coerceIn(0f, 1f)
        val centeredStart = ((width - placeable.width) / 2f).coerceAtLeast(0f)
        val x = (centeredStart + (coverInsetPx - centeredStart) * p).roundToInt()
        layout(width, placeable.height) {
            placeable.placeRelative(x, 0)
        }
    }
}

/**
 * 共享封面层（v1.0.77，按 Melox `drawPortraitLyricsCover` 的真实动画重做）。
 *
 * 封面页大封面 → 歌词页顶栏左上角 48dp 小封面（10dp 圆角、垂直居中）：
 * 对封面矩形与目标矩形做位置/尺寸插值，跟手缩小并飞入顶栏左侧；不再淡出没了。
 * 封面画在 pager 之外的覆盖层，跨页不会被 pager 裁掉，滑到歌词页后缩略图常驻。
 */
@Composable
private fun SharedArtwork(
    art: ImageBitmap?,
    fallbackText: String,
    direction: Int,
    coverShape: Int,
    isPlaying: Boolean,
    sourceRect: Rect,
    targetRect: Rect,
    progress: () -> Float,
    layerAlpha: () -> Float,
    flipEnabled: Boolean,
    actions: CoverActionHandlers,
    immersive: Boolean,
    modifier: Modifier = Modifier,
) {
    if (sourceRect.width <= 0f || sourceRect.height <= 0f || targetRect.width <= 0f) return
    val colors = MiuixTheme.colorScheme
    val density = LocalDensity.current
    // Melox artworkPadding：播放时展开，暂停时轻轻收回（沿用 graphicsLayer 缩放防负 padding 崩溃）
    val artShrink by animateFloatAsState(
        targetValue = if (isPlaying) 0f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 200f),
        label = "sharedArtShrink",
    )
    val coverScale = if (immersive || coverShape != 0) ContentScale.Crop else ContentScale.Fit
    val sourceWidthDp = with(density) { sourceRect.width.toDp() }
    val sourceHeightDp = with(density) { sourceRect.height.toDp() }
    val startCornerPx = when {
        immersive -> 0f
        coverShape == 2 -> sourceRect.width / 2f
        coverShape == 1 -> with(density) { 12.dp.toPx() }
        else -> with(density) { 18.dp.toPx() }
    }
    val targetCornerPx = with(density) { 10.dp.toPx() }
    val currentActions by rememberUpdatedState(actions)

    Box(
        modifier
            .offset {
                val f = sharedArtworkFrame(sourceRect, targetRect, progress())
                IntOffset(f.left.roundToInt(), f.top.roundToInt())
            }
            .size(sourceWidthDp, sourceHeightDp)
            .graphicsLayer {
                val p = progress().coerceIn(0f, 1f)
                val f = sharedArtworkFrame(sourceRect, targetRect, p)
                val s = (f.width / sourceRect.width).coerceAtLeast(0.01f)
                scaleX = s
                scaleY = s
                alpha = layerAlpha()
                transformOrigin = TransformOrigin(0f, 0f)
                // 可见圆角从大封面圆角过渡到小封面 10dp（除以缩放，抵消图层缩放）
                val visibleCornerPx = startCornerPx + (targetCornerPx - startCornerPx) * p
                shape = RoundedCornerShape((visibleCornerPx / s).toDp())
                clip = true
            }
            .then(
                if (immersive) {
                    Modifier
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            val p = progress().coerceIn(0f, 1f)
                            val feather = IMMERSIVE_PORTRAIT_FEATHER * (1f - p)
                            if (feather > 0.001f) {
                                drawRect(
                                    brush = playerVerticalFeatherBrush(feather),
                                    blendMode = BlendMode.DstIn,
                                )
                            }
                        }
                } else {
                    Modifier
                },
            )
            // 有封面时不垫 surface 底色：缩放/圆角裁剪抗锯齿会在图边漏出一圈白边
            .then(if (art == null) Modifier.background(colors.surface) else Modifier)
            .pointerInput(actions.visible) {
                detectTapGestures(
                    onTap = { if (currentActions.visible) currentActions.onToggle(false) },
                    onLongPress = {
                        if (progress() < 0.2f) currentActions.onToggle(true)
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        val shrink = 1f - artShrink * 0.06f
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = shrink
                    scaleY = shrink
                    transformOrigin = TransformOrigin(0.5f, 0.5f)
                },
            contentAlignment = Alignment.Center,
        ) {
            FlippingArtwork(
                art = art,
                fallbackText = fallbackText,
                direction = direction,
                flipEnabled = flipEnabled && !immersive,
                contentScale = coverScale,
                modifier = Modifier.fillMaxSize(),
            )
        }
        CoverActionOverlay(
            handlers = actions,
            onDismiss = { actions.onToggle(false) },
            visibilityFraction = { (1f - progress() * 4f).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/** Melox `portraitLyricsArtworkFrame`：等比缩到目标尺寸，矩形从封面原位置插值到目标位置。 */
private fun sharedArtworkFrame(artwork: Rect, target: Rect, progress: Float): Rect {
    if (artwork.width <= 0f || artwork.height <= 0f || target.width <= 0f || target.height <= 0f) {
        return artwork
    }
    if (progress <= 0f) return artwork
    val p = progress.coerceIn(0f, 1f)
    val scale = minOf(target.width / artwork.width, target.height / artwork.height, 1f)
    val scaledWidth = artwork.width * scale
    val scaledHeight = artwork.height * scale
    val width = artwork.width + (scaledWidth - artwork.width) * p
    val height = artwork.height + (scaledHeight - artwork.height) * p
    val centerX = artwork.center.x + (target.center.x - artwork.center.x) * p
    val centerY = artwork.center.y + (target.center.y - artwork.center.y) * p
    return Rect(
        left = centerX - width / 2f,
        top = centerY - height / 2f,
        right = centerX + width / 2f,
        bottom = centerY + height / 2f,
    )
}

/**
 * 封面翻转（第 5.2 口升级版，参考 Megurine `CoverFlip.kt` 思路独立实现，不拷代码）。
 *
 * 相比 v1.0.74 旧版改进：
 * - 以背面非空为「翻转中」标记：连切 A→B→A 且未过半时用 [flipTransitionPlan] 判定 [FlipTransitionAction.REVERSE]
 *   原路折返，不再卡背面；目标在背面队列中重复时忽略，不重启动画。
 * - 帧几何交给纯 JVM [coverFlipFrame]：背面从 ±90° 回到 0° 自然不镜像，spring(1f, 100f) 过冲收边。
 * - `flipEnabled = false` 时切到 `AnimatedContent` 360ms 淡入淡出，尊重个性化「封面翻转」开关。
 */
@Composable
private fun FlippingArtwork(
    art: ImageBitmap?,
    fallbackText: String,
    direction: Int,
    flipEnabled: Boolean,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
) {
    val colors = MiuixTheme.colorScheme

    if (!flipEnabled) {
        AnimatedContent(
            targetState = art,
            transitionSpec = {
                (fadeIn(tween(360, easing = FastOutSlowInEasing)) togetherWith
                    fadeOut(tween(360, easing = FastOutSlowInEasing)))
            },
            label = "coverFade",
            modifier = modifier,
        ) { target ->
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                CoverStillArt(
                    art = target,
                    fallbackText = fallbackText,
                    contentScale = contentScale,
                    placeholderColor = colors.primary,
                )
            }
        }
        return
    }

    var frontArt by remember { mutableStateOf(art) }
    var backArt by remember { mutableStateOf<ImageBitmap?>(null) }
    var flipDir by remember { mutableIntStateOf(if (direction < 0) -1 else 1) }
    val progress = remember { Animatable(1f) }
    val latestDirection by rememberUpdatedState(direction)

    LaunchedEffect(art, flipEnabled) {
        if (art == null) {
            if (backArt == null) frontArt = null
            return@LaunchedEffect
        }
        if (frontArt == null) {
            frontArt = art
            backArt = null
            progress.snapTo(1f)
            return@LaunchedEffect
        }
        val plan = flipTransitionPlan(
            isFlipping = backArt != null,
            progress = progress.value,
            targetIsFront = art === frontArt,
            targetIsBack = art === backArt,
        )
        when (plan) {
            FlipTransitionAction.IGNORE -> return@LaunchedEffect
            FlipTransitionAction.REVERSE -> {
                val backDur = (400f * progress.value.coerceIn(0f, 1f)).toInt().coerceAtLeast(60)
                progress.animateTo(0f, tween(backDur, easing = FastOutSlowInEasing))
                backArt = null
            }
            FlipTransitionAction.START, FlipTransitionAction.RETARGET -> {
                if (plan == FlipTransitionAction.START) {
                    flipDir = if (latestDirection < 0) -1 else 1
                    progress.snapTo(0f)
                }
                backArt = art
                val remainingMs = (420f * (1f - progress.value.coerceIn(0f, 1f))).toInt().coerceAtLeast(80)
                progress.animateTo(1.04f, tween(remainingMs, easing = FastOutSlowInEasing))
                progress.animateTo(
                    1f,
                    spring(dampingRatio = 1f, stiffness = 100f, visibilityThreshold = 0.001f),
                )
                frontArt = backArt
                backArt = null
                progress.snapTo(1f)
            }
        }
    }

    val frame = coverFlipFrame(if (backArt != null) progress.value else 1f, flipDir)
    val current = if (frame.showBack) (backArt ?: frontArt) else frontArt
    Box(
        modifier = modifier.graphicsLayer {
            rotationY = frame.rotationY
            cameraDistance = maxOf(size.width, size.height, 1f) * 3f / 72f
            alpha = frame.sideOnAlpha.coerceIn(0f, 1f)
        },
        contentAlignment = Alignment.Center,
    ) {
        CoverStillArt(
            art = current,
            fallbackText = fallbackText,
            contentScale = contentScale,
            placeholderColor = colors.primary,
        )
    }
}

@Composable
private fun CoverStillArt(
    art: ImageBitmap?,
    fallbackText: String,
    contentScale: ContentScale,
    placeholderColor: Color,
) {
    if (art != null) {
        Image(
            bitmap = art,
            contentDescription = null,
            contentScale = contentScale,
            modifier = Modifier.fillMaxSize(),
        )
    } else {
        Text(
            text = fallbackText,
            fontSize = 56.sp,
            fontWeight = FontWeight.Bold,
            color = placeholderColor,
        )
    }
}
