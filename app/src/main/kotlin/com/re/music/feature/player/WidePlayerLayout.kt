package com.re.music.feature.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.data.Track
import com.re.music.data.lyrics.LyricLine
import com.re.music.data.track.TrackText
import com.re.music.ui.design.PlayerGlyphs
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Favorites
import top.yukonga.miuix.kmp.icon.symbol.FavoritesFill
import top.yukonga.miuix.kmp.icon.symbol.Playlist
import top.yukonga.miuix.kmp.icon.symbol.Timer
import top.yukonga.miuix.kmp.icon.symbol.Audio
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.runtime.getValue

/**
 * 平板横屏播放页（v1.0.83）：左右双栏。
 * 左栏：返回/标题/收藏 + 封面 + 进度条与播放控制；右栏：歌词 + 底部功能图标。
 * 不再保留竖屏的封面/歌词横滑，避免宽屏上大片留白。
 */
@Composable
internal fun WidePlayerLayout(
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
                        .then(if (art == null) Modifier.background(colors.surface) else Modifier),
                    contentAlignment = Alignment.Center,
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
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Audio),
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
