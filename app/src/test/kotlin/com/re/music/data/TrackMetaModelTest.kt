package com.re.music.data

import com.re.music.data.track.TrackMetaModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackMetaModelTest {

    private val orig = TrackMetaModel.Fields(
        title = "晴天",
        artist = "周杰伦",
        album = "叶惠美",
        albumArtist = "周杰伦",
    )

    @Test
    fun partialEditOnlyStoresChangedFieldsAndBlanksKeepOriginal() {
        val res = TrackMetaModel.resolve(
            TrackMetaModel.Fields(title = " 晴天 (Live) ", artist = "", album = "", albumArtist = ""),
            orig,
        )
        assertFalse(res.isNoOverride)
        assertEquals("晴天 (Live)", res.overrideFields.title)
        assertEquals("", res.overrideFields.artist)
        assertEquals("晴天 (Live)", res.effective.title)
        assertEquals("周杰伦", res.effective.artist)
        assertEquals("叶惠美", res.effective.album)
        assertEquals("周杰伦", res.effective.albumArtist)
    }

    @Test
    fun clearingTitleRestoresOriginalTitleInsteadOfEmptyOrBlocking() {
        val res = TrackMetaModel.resolve(
            TrackMetaModel.Fields(title = "  ", artist = "新歌手", album = "叶惠美", albumArtist = "周杰伦"),
            orig,
        )
        assertFalse(res.isNoOverride)
        assertEquals("", res.overrideFields.title)
        assertEquals("晴天", res.effective.title)
        assertEquals("新歌手", res.effective.artist)
    }

    @Test
    fun allFieldsEqualOriginalOrBlankClearsOverride() {
        val sameValues = TrackMetaModel.resolve(
            TrackMetaModel.Fields(title = "晴天", artist = "周杰伦", album = "叶惠美", albumArtist = "周杰伦"),
            orig,
        )
        assertTrue(sameValues.isNoOverride)

        val allBlank = TrackMetaModel.resolve(
            TrackMetaModel.Fields("", "", "", ""),
            orig,
        )
        assertTrue(allBlank.isNoOverride)
        assertEquals(orig, allBlank.effective)
    }

    @Test
    fun albumArtistIsIndependentFromArtistAndBlankFallsBackToOriginal() {
        val res = TrackMetaModel.resolve(
            TrackMetaModel.Fields(title = "歌", artist = "群星 A、B", album = "合集", albumArtist = "群星"),
            orig,
        )
        assertFalse(res.isNoOverride)
        assertEquals("群星 A、B", res.effective.artist)
        assertEquals("群星", res.effective.albumArtist)
        assertEquals("群星", res.overrideFields.albumArtist)
    }

    @Test
    fun applyResolutionSyncsMatchedAlbumAndRestoresOnClear() {
        val track = Track(
            id = 10L,
            title = "晴天",
            artist = "周杰伦",
            album = "叶惠美",
            durationMs = 240_000L,
            format = "flac",
            matchedAlbum = "联网匹配专辑",
            albumArtist = "周杰伦",
        )
        val edited = TrackMetaModel.resolve(
            TrackMetaModel.Fields(title = "新名", artist = "", album = "新专辑", albumArtist = ""),
            orig,
        )
        val t1 = TrackMetaModel.applyResolution(track, edited, origMatchedAlbum = "联网匹配专辑")
        assertEquals("新名", t1.title)
        assertEquals("周杰伦", t1.artist)
        assertEquals("新专辑", t1.album)
        assertEquals("新专辑", t1.matchedAlbum)

        val cleared = TrackMetaModel.resolve(TrackMetaModel.Fields("", "", "", ""), orig)
        val t2 = TrackMetaModel.applyResolution(t1, cleared, origMatchedAlbum = "联网匹配专辑")
        assertEquals(track, t2)
    }
}
