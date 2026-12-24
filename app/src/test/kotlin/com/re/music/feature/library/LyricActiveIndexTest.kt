package com.re.music.feature.library

import com.re.music.data.LyricLine
import org.junit.Assert.assertEquals
import org.junit.Test

/** v1.0.95：歌词行索引与点击 seek 同步推进 smoothPosition 的纯函数测试。 */
class LyricActiveIndexTest {

    private val lines = listOf(
        LyricLine(timeMs = 1_000L, text = "第一句"),
        LyricLine(timeMs = 4_000L, text = "第二句"),
        LyricLine(timeMs = 9_000L, text = "第三句"),
        LyricLine(timeMs = 15_000L, text = "第四句"),
    )

    @Test
    fun emptyLyricsReturnsZero() {
        assertEquals(0, activeLyricIndex(emptyList(), 5_000L))
    }

    @Test
    fun beforeFirstLineClampsToZero() {
        assertEquals(0, activeLyricIndex(lines, 0L))
    }

    @Test
    fun exactTimestampPicksThatLine() {
        assertEquals(0, activeLyricIndex(lines, 1_000L))
        assertEquals(1, activeLyricIndex(lines, 4_000L))
        assertEquals(2, activeLyricIndex(lines, 9_000L))
    }

    @Test
    fun betweenLinesPicksPrecedingLine() {
        assertEquals(1, activeLyricIndex(lines, 6_500L))
        assertEquals(3, activeLyricIndex(lines, 99_000L))
    }

    @Test
    fun seekJumpForwardOrBackMapsImmediatelyToTargetLine() {
        // 点击第 4 句（15s）时同步写入 smoothPosition，currentIndex 立即变 3，不会先跳回旧行
        val targetLine = lines[3]
        val jumped = targetLine.timeMs
        assertEquals(3, activeLyricIndex(lines, jumped))
        // 再点回第 2 句（4s）立即变 1
        assertEquals(1, activeLyricIndex(lines, lines[1].timeMs))
    }
}
