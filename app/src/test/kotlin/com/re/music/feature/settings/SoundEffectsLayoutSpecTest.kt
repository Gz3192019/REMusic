package com.re.music.feature.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SoundEffectsLayoutSpecTest {

    @Test
    fun `adaptive columns fit preferred count on normal phone width`() {
        assertEquals(
            4,
            adaptiveGridColumns(
                availableWidthDp = 337f,
                preferredColumns = 4,
                minCellWidthDp = 60f,
                fontScale = 1f,
            ),
        )
        assertEquals(
            5,
            adaptiveGridColumns(
                availableWidthDp = 337f,
                preferredColumns = 5,
                minCellWidthDp = 42f,
                fontScale = 1f,
            ),
        )
        assertEquals(
            3,
            adaptiveGridColumns(
                availableWidthDp = 337f,
                preferredColumns = 3,
                minCellWidthDp = 84f,
                fontScale = 1f,
            ),
        )
    }

    @Test
    fun `narrow widths and large font scale reduce column count instead of squeezing text`() {
        assertEquals(
            2,
            adaptiveGridColumns(
                availableWidthDp = 180f,
                preferredColumns = 4,
                minCellWidthDp = 60f,
                fontScale = 1f,
            ),
        )
        assertEquals(
            3,
            adaptiveGridColumns(
                availableWidthDp = 337f,
                preferredColumns = 4,
                minCellWidthDp = 60f,
                fontScale = 1.4f,
            ),
        )
        // 频段 5 列在大字体下自动降列，避免数字与频率挤压
        assertTrue(
            adaptiveGridColumns(
                availableWidthDp = 337f,
                preferredColumns = 5,
                minCellWidthDp = 42f,
                fontScale = 1.5f,
            ) < 5,
        )
    }

    @Test
    fun `degenerate inputs stay bounded and never return zero or negative columns`() {
        assertEquals(1, adaptiveGridColumns(0f, 4, 60f))
        assertEquals(1, adaptiveGridColumns(-50f, 4, 60f))
        assertEquals(1, adaptiveGridColumns(Float.NaN, 4, 60f))
        assertEquals(1, adaptiveGridColumns(300f, 0, 60f))
        assertEquals(4, adaptiveGridColumns(5_000f, 4, 60f))
    }

    @Test
    fun `compact band frequency labels stay within four characters`() {
        assertEquals("60", compactBandFreq(60f))
        assertEquals("999", compactBandFreq(999f))
        assertEquals("1k", compactBandFreq(1_000f))
        assertEquals("1.5k", compactBandFreq(1_500f))
        assertEquals("10k", compactBandFreq(10_000f))
        assertEquals("20k", compactBandFreq(20_000f))
        assertEquals("0", compactBandFreq(0f))
        assertEquals("0", compactBandFreq(Float.NaN))
        assertTrue(compactBandFreq(15_600f).length <= 4)
    }

    @Test
    fun `style taglines are short for all built-in styles and fall back for custom`() {
        val ids = listOf("off", "atmos", "dtsx", "vocal", "bass", "wide3d", "hifi", "edm", "night", "outdoor", "car")
        for (id in ids) {
            val tag = soundStyleTagline(id, "很长很长的默认副标题文案")
            assertTrue(tag.isNotBlank())
            assertTrue("tag for $id should fit single line: $tag", tag.length <= 5)
        }
        assertEquals("自定义回退", soundStyleTagline("unknown", "自定义回退"))
    }

    @Test
    fun `sound sections list five distinct modules with non-blank titles`() {
        assertEquals(5, SoundSections.all.size)
        assertEquals(5, SoundSections.all.toSet().size)
        for (section in SoundSections.all) {
            assertTrue(SoundSections.isValid(section))
            assertTrue(SoundSections.titleOf(section).isNotBlank())
        }
    }

    @Test
    fun `sound sections reject unknown routes and give fallback title`() {
        assertFalse(SoundSections.isValid(""))
        assertFalse(SoundSections.isValid("parametric"))
        assertFalse(SoundSections.isValid("unknown"))
        assertEquals("音效", SoundSections.titleOf("unknown"))
    }

    @Test
    fun `sound module feature notes are non-blank and unique for five sections`() {
        val notes = SoundSections.all.map { soundModuleNote(it) }
        for (note in notes) assertTrue(note.isNotBlank())
        assertEquals(SoundSections.all.size, notes.toSet().size)
        assertEquals("", soundModuleNote("unknown"))
    }

    @Test
    fun `adaptive hub grid keeps two columns at normal and slightly larger font`() {
        assertEquals(2, adaptiveGridColumns(336f, 2, 136f, 12f, 1.0f))
        assertEquals(2, adaptiveGridColumns(336f, 2, 136f, 12f, 1.15f))
        assertEquals(1, adaptiveGridColumns(336f, 2, 136f, 12f, 1.35f))
    }
}
