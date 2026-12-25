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

internal fun playerVerticalFeatherBrush(feather: Float): Brush {
    val stops = verticalFeatherStops(feather)
    return Brush.verticalGradient(
        *stops.map { (pos, alpha) -> pos to Color.Black.copy(alpha = alpha) }.toTypedArray(),
    )
}


internal fun playerRightFeatherBrush(): Brush {
    val stops = rightFeatherStops(IMMERSIVE_LANDSCAPE_FEATHER)
    return Brush.horizontalGradient(
        *stops.map { (pos, alpha) -> pos to Color.Black.copy(alpha = alpha) }.toTypedArray(),
    )
}


/**
 * 共享封面层（v1.0.77，按 Melox `drawPortraitLyricsCover` 的真实动画重做）。
 *
 * 封面页大封面 → 歌词页顶栏左上角 48dp 小封面（10dp 圆角、垂直居中）：
 * 对封面矩形与目标矩形做位置/尺寸插值，跟手缩小并飞入顶栏左侧；不再淡出没了。
 * 封面画在 pager 之外的覆盖层，跨页不会被 pager 裁掉，滑到歌词页后缩略图常驻。
 */
@Composable
internal fun SharedArtwork(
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
internal fun sharedArtworkFrame(artwork: Rect, target: Rect, progress: Float): Rect {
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
internal fun FlippingArtwork(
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
internal fun CoverStillArt(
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
