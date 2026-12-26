package com.re.music

import com.re.music.data.Track
import com.re.music.data.lyrics.LyricLine
import com.re.music.data.lyrics.LyricWord
import com.re.music.data.track.TrackMetaModel
import com.re.music.play.lyric.SystemLyricModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v1.0.124：桌面歌词逐字进度/双行文本 + 元信息扩展字段（流派/年份/音轨号）纯逻辑测试。 */
class DesktopLyricAndMetaTest {

    private fun lineWithWords(): LyricLine = LyricLine(
        timeMs = 1_000L,
        text = "你好世界",
        endMs = 5_000L,
        words = listOf(
            LyricWord("你", 1_000L, 2_000L),
            LyricWord("好", 2_000L, 3_000L),
            LyricWord("世", 3_000L, 4_000L),
            LyricWord("界", 4_000L, 5_000L),
        ),
    )

    @Test
    fun karaokeProgressUsesWordTimestampsAndFallsBackToLineSpan() {
        val line = lineWithWords()
        assertEquals(0f, SystemLyricModel.karaokeProgress(line, 500L), 0.001f)
        // 500ms 进入第二个词（共 4 个等长词，前 1 词满 + 第 2 词一半 = 1.5/4 = 0.375）
        assertEquals(0.375f, SystemLyricModel.karaokeProgress(line, 2_500L), 0.001f)
        assertEquals(1f, SystemLyricModel.karaokeProgress(line, 9_000L), 0.001f)
        assertEquals(0f, SystemLyricModel.karaokeProgress(null, 3_000L), 0.001f)

        val plain = LyricLine(timeMs = 1_000L, text = "普通句", endMs = 5_000L)
        assertEquals(0.5f, SystemLyricModel.karaokeProgress(plain, 3_000L), 0.001f)
    }

    @Test
    fun desktopLyricTextPrefersTranslationThenNextAndHandlesIntro() {
        val lines = listOf(
            LyricLine(timeMs = 1_000L, text = "第一句", translation = "First"),
            LyricLine(timeMs = 4_000L, text = "第二句"),
        )
        val (p0, s0) = SystemLyricModel.desktopLyricText("歌名", "歌手", lines, -1, 200L, showSecondary = true)
        assertEquals("歌名", p0)
        assertEquals("第一句", s0)

        val (p1, s1) = SystemLyricModel.desktopLyricText("歌名", "歌手", lines, 0, 1_200L, showSecondary = true)
        assertEquals("第一句", p1)
        assertEquals("First", s1)

        val (_, sLast) = SystemLyricModel.desktopLyricText("歌名", "歌手", lines, 1, 4_500L, showSecondary = true)
        assertEquals("歌手", sLast)

        val (_, noSub) = SystemLyricModel.desktopLyricText("歌名", "歌手", lines, 0, 1_200L, showSecondary = false)
        assertEquals("", noSub)
    }

    @Test
    fun sanitizeYearAndTrackNumberValidationAndNormalization() {
        assertEquals("", TrackMetaModel.sanitizeYear("  "))
        assertEquals("2024", TrackMetaModel.sanitizeYear("2024"))
        assertNull(TrackMetaModel.sanitizeYear("24"))
        assertNull(TrackMetaModel.sanitizeYear("abcd"))
        assertNull(TrackMetaModel.sanitizeYear("999"))
        assertNull(TrackMetaModel.sanitizeYear("3000"))

        assertEquals("", TrackMetaModel.sanitizeTrackNumber(""))
        assertEquals("3", TrackMetaModel.sanitizeTrackNumber("03"))
        assertEquals("3/12", TrackMetaModel.sanitizeTrackNumber(" 03/12 "))
        assertNull(TrackMetaModel.sanitizeTrackNumber("0"))
        assertNull(TrackMetaModel.sanitizeTrackNumber("abc"))
        assertNull(TrackMetaModel.sanitizeTrackNumber("1/2/3"))
        assertNull(TrackMetaModel.sanitizeTrackNumber("12345"))
    }

    private val baseTrack = Track(
        id = 7L,
        title = "原歌名",
        artist = "原歌手",
        album = "原专辑",
        durationMs = 180_000L,
        format = "mp3",
        albumArtist = "原专辑艺人",
        genre = "流行",
        year = "2020",
        trackNumber = "1",
    )

    @Test
    fun extendedFieldsResolveAndBlankClearsBackToOriginal() {
        val orig = TrackMetaModel.of(baseTrack)
        val res = TrackMetaModel.resolve(
            orig.copy(genre = " Rock ", year = "2024", trackNumber = "03/12"),
            orig,
        )
        assertFalse(res.isNoOverride)
        assertEquals("Rock", res.overrideFields.genre)
        assertEquals("2024", res.overrideFields.year)
        assertEquals("3/12", res.overrideFields.trackNumber)
        assertEquals("", res.overrideFields.title)

        val applied = TrackMetaModel.applyResolution(baseTrack, res)
        assertEquals("Rock", applied.genre)
        assertEquals("2024", applied.year)
        assertEquals("3/12", applied.trackNumber)
        assertEquals("原歌名", applied.title)

        // 输入规范化后与原值一致（03 vs 3）不记覆盖
        val sameNorm = TrackMetaModel.resolve(
            orig.copy(year = "2020", trackNumber = "01"),
            orig.copy(trackNumber = "1"),
        )
        assertEquals("", sameNorm.overrideFields.trackNumber)

        // 全空输入清除全部覆盖
        val cleared = TrackMetaModel.resolve(TrackMetaModel.Fields(), orig)
        assertTrue(cleared.isNoOverride)
        val restored = TrackMetaModel.applyResolution(applied, cleared)
        assertEquals("流行", restored.genre)
        assertEquals("2020", restored.year)
        assertEquals("1", restored.trackNumber)
        assertNotNull(restored)
    }
}
