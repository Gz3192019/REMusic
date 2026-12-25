package com.re.music.ui.shell

import com.re.music.data.lyrics.LyricLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MiniLyricLineTest {

    private val lines = listOf(
        LyricLine(timeMs = 1_000L, text = "第一句", translation = "First line"),
        LyricLine(timeMs = 5_000L, text = "第二句", translation = "Second line"),
        LyricLine(timeMs = 9_000L, text = "  第三句  ", translation = null),
    )

    @Test
    fun beforeFirstLineReturnsEmptySoArtistFallsBack() {
        assertEquals("", miniLyricLineAt(lines, 0L))
        assertEquals("", miniLyricLineAt(lines, 999L))
        assertEquals("第一句", miniLyricLineAt(lines, 1_000L))
    }

    @Test
    fun gapBetweenLinesKeepsCurrentLineAndNeverUsesTranslation() {
        assertEquals("第一句", miniLyricLineAt(lines, 4_999L))
        assertEquals("第二句", miniLyricLineAt(lines, 5_000L))
        assertEquals("第二句", miniLyricLineAt(lines, 8_999L))
        assertEquals("第三句", miniLyricLineAt(lines, 12_000L))
        // 任何时刻都不应出现 translation 字段内容
        for (t in 0L..20_000L step 250L) {
            val out = miniLyricLineAt(lines, t)
            assertTrue(out != "First line" && out != "Second line")
        }
    }

    @Test
    fun emptyLyricsReturnsEmpty() {
        assertEquals("", miniLyricLineAt(emptyList(), 10_000L))
    }
}
