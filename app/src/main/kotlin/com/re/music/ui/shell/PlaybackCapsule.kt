package com.re.music.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.re.music.data.SettingsStore
import com.re.music.play.PlaybackController
import top.yukonga.miuix.kmp.blur.LayerBackdrop

/**
 * 倍速标签统一成 1 位小数 + ×（0.75 / 1.25 这种保留两位）。
 *
 * 抽出来是为了能单测：这条纯粹是格式化，早年「0.75× 显示成 0.8×」就是这里没测。
 */
internal fun formatSpeed(index: Int): String {
    val value = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)[index]
    val text = if (value == 0.75f || value == 1.25f) "%.2f".format(value) else "%.1f".format(value)
    return text + "×"
}

/**
 * push 页里的音乐胶囊（v0.15.56）。
 *
 * 以前胶囊只挂在下层 Tab 壳里，一旦压上 push 页（在线歌单详情 / 榜单 / 发现）就被整块盖住，
 * 用户在列表里点完歌，看不到在播什么、也按不到上下一首。这里把同一个胶囊叠在 push 页底部。
 * 页面本体改用 `Modifier.fillMaxSize()`，列表底部留白由各页自己加，免得最后一行被压住。
 *
 * `progress` 用 lambda 传：胶囊自己读 `player.positionMs`，外壳不读，
 * 播放中每 500ms 只重组胶囊而不是整个 AppShell。
 */
@Composable
internal fun PlaybackCapsule(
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
