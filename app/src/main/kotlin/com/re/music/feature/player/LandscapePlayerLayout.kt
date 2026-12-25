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
 * 手机横屏专属布局（第 5.3 口，参考 Megurine `LandscapePlayerLayout` 思路独立实现，不拷代码）：
 * - 非沉浸：左侧大封面（点按切换右侧歌词 / 控制面板，长按呼出封面编辑层），右侧顶栏（返回/标题/收藏/切换）
 *   + 中部歌词或完整控制面板 + 歌词态常驻迷你播放条；横屏高度小也能从容放下全部控制键。
 * - 沉浸封面：封面以屏幕高度为边长在左侧满高出血、右缘 28% smoothstep 羽化融入背景，右侧叠歌词/控制。
 */
@Composable
internal fun LandscapeFormLayout(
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
internal fun CoverFace(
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
