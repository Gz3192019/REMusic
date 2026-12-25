package com.re.music.data

import com.re.music.data.library.DuplicateMode
import com.re.music.data.library.findDuplicateReport
import com.re.music.data.library.formatBytesShort
import com.re.music.data.library.isLocalMediaFileTrack
import com.re.music.data.track.MediaTrackDeleter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DuplicateDetectModelTest {

    private fun t(
        id: Long,
        title: String,
        artist: String = "周杰伦",
        format: String = "flac",
        size: Long = 10_000_000L,
        dur: Long = 200_000L,
        path: String = "/music/$id.$format",
    ) = Track(id, title, artist, "叶惠美", dur, format, path = path, fileSize = size)

    @Test
    fun groupsByNameArtistDurationWithoutTransitiveChaining() {
        // 100s / 102s 相差 2s 聚成一组；104s 与首项 100s 相差 4s 超出 2.5s 容差，不能靠链式传递并进去
        val list = listOf(
            t(1, "晴天", dur = 100_000),
            t(2, "晴天", dur = 102_000),
            t(3, "晴天", dur = 104_000),
            t(4, "晴天", dur = 260_000), // 时长差太远单独不成组
        )
        val r = findDuplicateReport(list, DuplicateMode.NAME_ARTIST_DURATION)
        assertEquals(1, r.groups.size)
        assertEquals(setOf(1L, 2L), r.groups[0].tracks.map { it.id }.toSet())
    }

    @Test
    fun keeperPrefersLosslessThenNonCopyNameThenLargerSize() {
        val list = listOf(
            t(1, "七里香", format = "mp3", size = 40_000_000L),
            t(2, "七里香", format = "flac", size = 30_000_000L, path = "/music/七里香 (1).flac"),
            t(3, "七里香", format = "flac", size = 28_000_000L, path = "/music/七里香.flac"),
        )
        val r = findDuplicateReport(list, DuplicateMode.NAME_ARTIST_DURATION)
        assertEquals(1, r.groups.size)
        val g = r.groups[0]
        assertEquals(3L, g.keepId) // 无损 + 非 (1) 副本命名优先，即使体积略小
        assertFalse(r.suggestedIds.contains(3L))
        assertTrue(r.suggestedIds.containsAll(setOf(1L, 2L)))
        assertEquals(70_000_000L, r.suggestedBytes)
    }

    @Test
    fun sameSizeFindsRenamedFilesAndExcludesOnlineAndTiny() {
        val list = listOf(
            t(1, "Song A", size = 12_345_678, path = "/music/a.flac"),
            t(2, "另一首歌名", artist = "别的", size = 12_345_678, path = "/music/b.flac"),
            t(3, "tiny", size = 200, path = "/music/tiny.mp3"),
            t(4, "tiny2", size = 200, path = "/music/tiny2.mp3"),
            t(-5, "online", size = 12_345_678, path = ""),
            t(6, "online2", size = 12_345_678, path = "").copy(onlineId = "123", onlineSource = "netease", uri = ""),
        )
        val r = findDuplicateReport(list, DuplicateMode.SAME_SIZE)
        assertEquals(1, r.groups.size)
        assertEquals(setOf(1L, 2L), r.groups[0].tracks.map { it.id }.toSet())
    }

    @Test
    fun matchedOnlineIdLocalTracksRemainDedupAndDeleteCandidates() {
        // 本地文件联网匹配封面后 onlineId 非空但 path/uri 仍指向本地：必须纳入去重且允许删除
        val localMatched = t(11, "晴天").copy(onlineId = "123456", onlineSource = "netease", uri = "content://media/external/audio/media/11")
        val localCopy = t(12, "晴天").copy(onlineId = "123456", onlineSource = "netease", uri = "content://media/external/audio/media/12")
        val pureOnline = t(13, "晴天", path = "").copy(onlineId = "123456", onlineSource = "netease", uri = "https://cdn.example.com/13.mp3")
        val httpUriTrack = Track(14, "流媒体", "周杰伦", "叶惠美", 200_000L, "mp3", path = "", uri = "http://example.com/a.mp3", onlineId = "abc")

        assertTrue(isLocalMediaFileTrack(localMatched))
        assertTrue(MediaTrackDeleter.isDeletableLocalTrack(localMatched))
        assertFalse(isLocalMediaFileTrack(pureOnline))
        assertFalse(MediaTrackDeleter.isDeletableLocalTrack(pureOnline))
        assertFalse(isLocalMediaFileTrack(httpUriTrack))

        val r = findDuplicateReport(listOf(localMatched, localCopy, pureOnline), DuplicateMode.NAME_ARTIST_DURATION)
        assertEquals(1, r.groups.size)
        assertEquals(setOf(11L, 12L), r.groups[0].tracks.map { it.id }.toSet())
    }

    @Test
    fun formatBytesShortReadable() {
        assertEquals("1 KB", formatBytesShort(512))
        assertTrue(formatBytesShort(5 * 1024 * 1024).endsWith("MB"))
        assertTrue(formatBytesShort(2L * 1024 * 1024 * 1024).endsWith("GB"))
    }
}
