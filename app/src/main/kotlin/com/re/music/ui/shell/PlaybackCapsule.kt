package com.re.music.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.re.music.data.SettingsStore
import com.re.music.play.PlaybackController
import top.yukonga.miuix.kmp.blur.LayerBackdrop

/**
 * 倍速档位唯一数据源（v1.0.61 修复）。
 *
 * 设置页、播放页倍速弹层、默认值回填都必须共用这一份——之前设置页弹窗仍是旧的 5 档，
 * `formatSpeed(index)` 也按 5 档取下标，而实际 `speedLevels` 已是 7 档（含 0.5× / 1.75×），
 * 结果设置页把 0.5× 显示成 0.75×、把 1.75× 显示成 2.0×，选 2.0× 还会下标越界。
 */
internal val SpeedLevels: List<Float> = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)

/**
 * 倍速标签统一格式：一位小数 + ×，需要两位小数的档位（0.75 / 1.25 / 1.75）保留两位。
 *
 * 抽出来是为了能单测：早年「0.75× 显示成 0.8×」就是这里没测。
 */
internal fun formatSpeedLabel(value: Float): String {
    val hundredths = kotlin.math.round(value * 100f).toInt()
    val text = if (hundredths % 10 == 0) {
        String.format(java.util.Locale.ROOT, "%.1f", value)
    } else {
        String.format(java.util.Locale.ROOT, "%.2f", value)
    }
    return "$text×"
}

/** 按档位下标格式化；越界时回落 1.0×，避免脏下标把设置页弄崩。 */
internal fun formatSpeed(index: Int): String {
    val value = SpeedLevels.getOrNull(index) ?: 1.0f
    return formatSpeedLabel(value)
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
