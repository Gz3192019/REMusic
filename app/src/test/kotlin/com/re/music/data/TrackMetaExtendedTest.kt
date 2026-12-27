package com.re.music.data

import com.re.music.data.track.TrackMetaModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackMetaExtendedTest {

    private val orig = TrackMetaModel.Fields(
        title = "原曲名",
        artist = "原歌手",
        album = "原专辑",
        composer = "原作词人",
        lyricist = "原词作人",
        rating = 0,
    )

    @Test
    fun `composer lyricist rating override and clear`() {
        val input = orig.copy(composer = " 周杰伦 ", lyricist = "方文山", rating = 5)
        val res = TrackMetaModel.resolve(input, orig)
        assertFalse(res.isNoOverride)
        assertEquals("周杰伦", res.overrideFields.composer)
        assertEquals("方文山", res.overrideFields.lyricist)
        assertEquals(5, res.overrideFields.rating)
        assertEquals(5, res.effective.rating)

        val track = Track(id = 7L, title = "原曲名", artist = "原歌手", album = "原专辑", durationMs = 1000, format = "FLAC")
        val applied = TrackMetaModel.applyResolution(track, res)
        assertEquals("周杰伦", applied.composer)
        assertEquals("方文山", applied.lyricist)
        assertEquals(5, applied.rating)

        val cleared = TrackMetaModel.resolve(orig.copy(composer = "原作词人", lyricist = "原词作人", rating = 0), orig)
        assertTrue(cleared.isNoOverride)
        val restored = TrackMetaModel.applyResolution(applied, cleared)
        assertEquals("原曲名", restored.title)
        assertEquals(0, restored.rating)
    }

    @Test
    fun `invalid rating treated as no override`() {
        assertEquals(0, TrackMetaModel.sanitizeRating(-1))
        assertEquals(0, TrackMetaModel.sanitizeRating(6))
        assertEquals(3, TrackMetaModel.sanitizeRating(3))
        val res = TrackMetaModel.resolve(orig.copy(rating = 99), orig)
        assertTrue(res.isNoOverride)
    }
}
