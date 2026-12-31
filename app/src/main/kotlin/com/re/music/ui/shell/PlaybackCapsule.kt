package com.re.music.ui.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.re.music.data.SettingsStore
import com.re.music.data.Track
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
    val favorite = remember(favoriteTick, current.id, current.onlineId) {
        settings.isTrackFavorite(current)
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
            settings.toggleTrackFavorite(current)
            onFavoriteChanged()
        },
        onOpen = onOpen,
        onOpenQueue = onQueue,
        backdrop = backdrop,
        modifier = modifier,
        miniLyric = "",
    )
}

/**
 * 带底部悬浮音乐胶囊的 push 页容器。
 *
 * 把原先在榜单 / 发现 / 在线歌单 / 歌单页重复 4 份的 Box + PlaybackCapsule 参数模板收口到这里；
 * 内容照常放进同一个 Box 布局，胶囊仍对齐 BottomCenter，行为与原实现一致。
 */
@Composable
internal fun BottomCapsuleBox(
    player: PlaybackController,
    settings: SettingsStore,
    backdrop: LayerBackdrop?,
    favoriteTick: Int,
    onFavoriteChanged: () -> Unit,
    onOpenTrack: (Track) -> Unit,
    onOpenQueue: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier = modifier) {
        content()
        PlaybackCapsule(
            player = player,
            settings = settings,
            backdrop = backdrop,
            favoriteTick = favoriteTick,
            onFavoriteChanged = onFavoriteChanged,
            onOpen = {
                player.current?.let { onOpenTrack(it) }
            },
            onQueue = onOpenQueue,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
        )
    }
}

/**
 * 带悬浮音乐胶囊 push 页的列表底部预留高度：
 * 胶囊本体高 [MiniPlayerHeight] + 胶囊底部间距 10.dp + 列表额外呼吸位 16.dp + 系统导航栏高度。
 * 胶囊自身加了 navigationBarsPadding，因此三键导航/手势条下最后一张卡片都能完整滚到胶囊上方（07）。
 */
internal val CapsuleListBottomPadding: Dp
    @Composable
    get() = MiniPlayerHeight + 10.dp + 16.dp +
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
