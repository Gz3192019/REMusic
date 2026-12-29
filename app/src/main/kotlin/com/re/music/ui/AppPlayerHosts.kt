package com.re.music.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.re.music.data.SampleLibrary
import com.re.music.data.SettingsStore
import com.re.music.data.Track
import com.re.music.data.lyrics.LyricLine
import com.re.music.feature.player.TrackDetailPage
import com.re.music.play.PlaybackController
import com.re.music.ui.shell.MiniPlayer
import com.re.music.ui.shell.rememberMiniLyricLine
import top.yukonga.miuix.kmp.blur.LayerBackdrop

/**
 * 底部迷你播放器宿主（v-1.0.56 从 AppShell 抽出）。
 *
 * 目的：把 `player.current` / `player.isPlaying` / `player.queue` 这些状态读取
 * 关进独立 composable 的重组作用域。以前它们直接写在 2000 多行的 AppShell 组合体里，
 * 按一下暂停、切一首歌都会让整个 AppShell 重新执行一遍；现在只重组这颗胶囊。
 */
@Composable
internal fun PlayerDock(
    player: PlaybackController,
    tracks: List<Track>,
    settings: SettingsStore,
    favoriteTick: Int,
    onFavoriteChanged: () -> Unit,
    backdrop: LayerBackdrop?,
    onOpen: () -> Unit,
    onOpenQueue: () -> Unit,
    onExpandStart: () -> Unit,
    onExpandFraction: (Float) -> Unit,
    onExpandFinish: (Float) -> Unit,
    miniLyricEnabled: Boolean,
    lyricLoader: suspend (Track) -> List<LyricLine>,
) {
    // 滑动切歌时的目标预览：从队列里取当前曲目前后各一首。
    // 带 key 的派生值：队列或当前曲目不变时不再重扫 indexOfFirst。
    val queueList = player.queue
    val current = player.current
    val currentInQueue = current?.id
    val neighbors = remember(queueList, currentInQueue) {
        val at = if (currentInQueue == null) -1
        else queueList.indexOfFirst { it.id == currentInQueue }
        if (at < 0) null else at
    }
    val nextTrack = neighbors?.let { at ->
        queueList.getOrNull(at + 1)
            ?: if (queueList.size > 1) queueList.first() else null
    }
    val previousTrack = neighbors?.let { at ->
        queueList.getOrNull(at - 1)
            ?: if (queueList.size > 1) queueList.last() else null
    }
    val favorite = remember(favoriteTick, current?.id, current?.onlineId) {
        current?.let { settings.isTrackFavorite(it) } ?: false
    }
    val miniLyric = rememberMiniLyricLine(
        track = current ?: tracks.firstOrNull() ?: SampleLibrary.nowPlaying,
        enabled = miniLyricEnabled && current != null,
        positionMs = { player.positionMs },
        isPlaying = player.isPlaying,
        loader = lyricLoader,
    )

    MiniPlayer(
        track = current ?: tracks.firstOrNull() ?: SampleLibrary.nowPlaying,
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
        favorite = favorite,
        onToggleFavorite = {
            current?.let {
                settings.toggleTrackFavorite(it)
                onFavoriteChanged()
            }
        },
        onOpen = onOpen,
        onOpenQueue = onOpenQueue,
        onExpandStart = onExpandStart,
        onExpandFraction = onExpandFraction,
        onExpandFinish = onExpandFinish,
        backdrop = backdrop,
        nextTrack = nextTrack,
        previousTrack = previousTrack,
        miniLyric = miniLyric,
    )
}

/**
 * 播放页宿主（v-1.0.56 从 AppShell 抽出）。
 *
 * `player.isPlaying` / `durationMs` / `hasNext` / `hasPrevious` / `shuffle` / `repeatMode` /
 * `currentIndex` 都在这里读：暂停、切歌、切循环或随机只重组这一层，不再牵动 AppShell 整棵组合。
 * `positionMs` 仍以 lambda 传入，内部只在进度条 / 歌词的绘制阶段读。
 */
@Composable
internal fun TrackDetailHost(
    route: PushRoute.TrackPage,
    player: PlaybackController,
    tracks: List<Track>,
    lyrics: List<LyricLine>,
    lyricsLoading: Boolean,
    settings: SettingsStore,
    favoriteTick: Int,
    sleepMinutes: Int,
    coverShape: Int,
    progressGlow: Boolean,
    coverFlip: Boolean,
    immersiveCover: Boolean,
    onSelectSleep: (Int) -> Unit,
    onFavoriteChanged: () -> Unit,
    onMore: () -> Unit,
    onOpenEq: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onDismissProgress: (Float) -> Unit = {},
    onDismissEnd: () -> Unit = {},
    externalDismiss: Boolean = false,
) {
    val track = route.track
    TrackDetailPage(
        track = track,
        isPlaying = player.isPlaying,
        positionMs = { player.positionMs },
        durationMs = player.durationMs,
        hasNext = player.hasNext,
        hasPrevious = player.hasPrevious,
        lyrics = lyrics,
        lyricsLoading = lyricsLoading,
        currentIndex = if (player.queue.isEmpty()) {
            // 组合期求值的参数：原来每次重组都对整库 O(N) 扫一遍 indexOfFirst。
            // 队列为空只在没播放时出现；tracks / 曲目 id 变了才需要重查。
            remember(tracks, track.id) {
                tracks.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
            }
        } else {
            player.currentIndex
        },
        favorite = remember(favoriteTick, track.id, track.onlineId) {
            settings.isTrackFavorite(track)
        },
        shuffle = player.shuffle,
        repeatMode = player.repeatMode,
        onCyclePlayMode = { player.cyclePlayMode() },
        sourceLabel = if (track.id > 0L) "来自 曲库" else "来自 在线",
        sleepValue = sleepMinutes,
        coverShape = coverShape,
        onSelectSleep = onSelectSleep,
        onToggleFavorite = {
            settings.toggleTrackFavorite(track)
            onFavoriteChanged()
        },
        onMore = onMore,
        onTogglePlay = { player.togglePlay() },
        onNext = { player.next() },
        onPrevious = { player.previous() },
        onSeek = { ms -> player.seekTo(ms) },
        onOpenEq = onOpenEq,
        onBack = onBack,
        onDismissProgress = onDismissProgress,
        onDismissEnd = onDismissEnd,
        externalDismiss = externalDismiss,
        progressGlow = progressGlow,
        coverFlip = coverFlip,
        immersiveCover = immersiveCover,
        modifier = modifier,
    )
}
