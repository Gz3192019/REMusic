package com.re.music.data

import com.re.music.data.online.Source
import com.re.music.data.track.TrackActionModel
import com.re.music.data.track.TrackMetaModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackActionModelTest {

    private fun localTrack(id: Long = 101L) = Track(
        id = id,
        title = "原歌名",
        artist = "原歌手",
        album = "原专辑",
        durationMs = 180_000L,
        format = "mp3",
        uri = "content://media/external/audio/media/101",
    )

    private fun onlineTrack() = Track(
        id = -42L,
        title = "在线歌",
        artist = "网络歌手",
        album = "在线专辑",
        durationMs = 210_000L,
        format = "mp3",
        uri = "https://cdn.example.com/a.mp3",
        onlineId = "song-mid-1",
        onlineSource = "QQ",
        onlineExtra = "extra-1",
        onlineMediaMid = "media-mid-9",
        coverUrl = "",
        matchedCoverUrl = "https://img.example.com/matched.jpg",
    )

    @Test
    fun localEdit_savedOutcome_keepsToastAndDoesNotCacheSessionOriginal() {
        val base = localTrack()
        val input = TrackMetaModel.Fields("新歌名", "", "", "")
        val outcome = TrackActionModel.resolveMetadataEdit(
            base = base,
            input = input,
            sessionOriginal = null,
            localSave = { track, f -> track.copy(title = f.title) to false },
        )
        assertEquals("新歌名", outcome.updated.title)
        assertEquals(TrackActionModel.TOAST_LOCAL_SAVED, outcome.toastText)
        assertFalse(outcome.restoredOriginal)
        assertNull(outcome.sessionOriginalToCache)
    }

    @Test
    fun localEdit_clearedOverride_reportsRestored() {
        val base = localTrack()
        val outcome = TrackActionModel.resolveMetadataEdit(
            base = base,
            input = TrackMetaModel.Fields(base.title, base.artist, base.album, ""),
            sessionOriginal = null,
            localSave = { track, _ -> track to true },
        )
        assertEquals(TrackActionModel.TOAST_RESTORED, outcome.toastText)
        assertTrue(outcome.restoredOriginal)
    }

    @Test
    fun onlineEdit_neverCallsLocalSave_andRecordsSessionOriginalOnce() {
        val base = onlineTrack()
        var localCalled = false
        val failingLocal: (Track, TrackMetaModel.Fields) -> Pair<Track, Boolean> = { _, _ ->
            localCalled = true
            throw AssertionError("online edit must not touch local override store")
        }

        val first = TrackActionModel.resolveMetadataEdit(
            base = base,
            input = TrackMetaModel.Fields("  新标题  ", "网络歌手", "", ""),
            sessionOriginal = null,
            localSave = failingLocal,
        )
        assertFalse(localCalled)
        assertEquals("新标题", first.updated.title)
        assertEquals("在线歌", first.sessionOriginalToCache?.title)
        assertEquals(TrackActionModel.TOAST_ONLINE_SAVED, first.toastText)
        assertFalse(first.restoredOriginal)

        // 第二次编辑：沿用第一次保存的会话原标签（即便 base 已被覆盖成新标题）
        val editedBase = first.updated
        val second = TrackActionModel.resolveMetadataEdit(
            base = editedBase,
            input = TrackMetaModel.Fields("在线歌", "网络歌手", "在线专辑", ""),
            sessionOriginal = first.sessionOriginalToCache,
            localSave = failingLocal,
        )
        assertFalse(localCalled)
        assertTrue(second.restoredOriginal)
        assertEquals(TrackActionModel.TOAST_RESTORED, second.toastText)
        assertEquals("在线歌", second.updated.title)
        assertNull(second.sessionOriginalToCache)
    }

    @Test
    fun onlineEdit_blankTitleFallsBackToOriginalTitle() {
        val base = onlineTrack()
        val outcome = TrackActionModel.resolveMetadataEdit(
            base = base,
            input = TrackMetaModel.Fields("   ", "新歌手", "在线专辑", ""),
            sessionOriginal = null,
            localSave = { _, _ -> error("not expected") },
        )
        assertEquals("在线歌", outcome.updated.title)
        assertEquals("新歌手", outcome.updated.artist)
    }

    @Test
    fun downloadSpec_rejectsLocalAndNonHttp() {
        assertNull(TrackActionModel.downloadSpec(localTrack()))
        assertNull(
            TrackActionModel.downloadSpec(onlineTrack().copy(uri = "file:///sdcard/a.mp3")),
        )
    }

    @Test
    fun downloadSpec_mapsOnlineFieldsAndFallbacks() {
        val spec = TrackActionModel.downloadSpec(onlineTrack())
        assertNotNull(spec)
        spec!!
        assertEquals("https://cdn.example.com/a.mp3", spec.url)
        assertEquals("QQ", spec.sourceLabel)
        val song = spec.song
        assertNotNull(song)
        song!!
        assertEquals(Source.QQ, song.source)
        assertEquals("song-mid-1", song.id)
        assertEquals("media-mid-9", song.mediaMid)
        assertEquals("extra-1", song.extra)
        // coverUrl 为空时回落 matchedCoverUrl
        assertEquals("https://img.example.com/matched.jpg", song.coverUrl)
    }

    @Test
    fun downloadSpec_unknownOrMissingSourceFallsBack() {
        // onlineSource 不是枚举名（如中文显示名）时，与原 runCatching + getOrDefault 一致回落 NETEASE
        val unknown = TrackActionModel.downloadSpec(onlineTrack().copy(onlineSource = "未知源"))
        assertEquals(Source.NETEASE, unknown?.song?.source)
        assertEquals("未知源", unknown?.sourceLabel)

        // onlineSource 为空串时不构造 OnlineSong（与原 isNotBlank 判断一致），sourceLabel 回落「在线」
        val blank = TrackActionModel.downloadSpec(onlineTrack().copy(onlineSource = "", onlineId = ""))
        assertNull(blank?.song)
        assertEquals("在线", blank?.sourceLabel)
    }
}
