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


private tailrec fun Context.findPlayerActivity(): Activity? {
    val self = this
    if (self is Activity) return self
    return if (self is ContextWrapper) self.baseContext.findPlayerActivity() else null
}
