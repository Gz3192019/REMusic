package com.re.music.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.re.music.data.Track
import com.re.music.data.lyrics.LyricLine
import kotlinx.coroutines.delay

/**
 * 播放栏单行歌词（借鉴第 5.1 口，只显示原文当前句、不做翻译）：
 * - 时间轴按 [LyricLine.timeMs] 升序匹配：pos < 第一句时间时返回空串（前奏回落显示歌手），
 *   句间空隙保持当前句，纯音乐/无词返回空串。
 * - 采样只在播放中进行（每 350ms 一次），且**字符串真正变化才写状态**，一首歌按 40 句算整首只重组约 40 次。
 */
internal fun miniLyricLineAt(lines: List<LyricLine>, positionMs: Long): String {
    if (lines.isEmpty()) return ""
    // 二分找最后一个 timeMs <= positionMs 的行（容忍偶发未排序的文本源，先按 timeMs 找上界）
    var lo = 0
    var hi = lines.lastIndex
    var found = -1
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (lines[mid].timeMs <= positionMs) {
            found = mid
            lo = mid + 1
        } else {
            hi = mid - 1
        }
    }
    if (found < 0) return ""
    return lines[found].text.trim()
}

/**
 * 给底部迷你播放栏加载并跟随当前句歌词：
 * - 换曲或开关切换时重新走 [loader]（内部先查歌词预取缓存，命中零网络请求）；
 * - 仅播放中轮询时间推进当前句；暂停时立即对齐一次当前位置即停表，零后台唤醒。
 */
@Composable
internal fun rememberMiniLyricLine(
    track: Track,
    enabled: Boolean,
    positionMs: () -> Long,
    isPlaying: Boolean,
    loader: suspend (Track) -> List<LyricLine>,
): String {
    val currentLoader by rememberUpdatedState(loader)
    var lines by remember(track.id, enabled) { mutableStateOf<List<LyricLine>>(emptyList()) }
    var line by remember(track.id, enabled) { mutableStateOf("") }

    LaunchedEffect(track.id, enabled) {
        if (!enabled) {
            lines = emptyList()
            line = ""
            return@LaunchedEffect
        }
        val loaded = runCatching { currentLoader(track) }.getOrDefault(emptyList())
        lines = loaded
        line = miniLyricLineAt(loaded, positionMs())
    }

    LaunchedEffect(track.id, enabled, isPlaying, lines) {
        if (!enabled || lines.isEmpty()) {
            line = ""
            return@LaunchedEffect
        }
        line = miniLyricLineAt(lines, positionMs())
        if (isPlaying) {
            while (true) {
                delay(350L)
                val next = miniLyricLineAt(lines, positionMs())
                if (next != line) line = next
            }
        }
    }

    return if (enabled) line else ""
}
