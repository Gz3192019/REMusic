package com.re.music.play

import com.re.music.data.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** v1.0.72（O-20）：播放器 MediaItem extras 里的 Track 快照可完整往返，重建后在线曲目字段不丢。 */
class TrackSnapshotTest {

    @Test
    fun `在线曲目快照完整往返`() {
        val track = Track(
            id = 42L,
            title = "晴天",
            artist = "周杰伦",
            album = "叶惠美",
            durationMs = 269_000L,
            format = "mp3",
            albumId = 7L,
            uri = "https://example.com/a.mp3",
            path = "",
            coverUrl = "https://example.com/cover.jpg",
            onlineId = "186016",
            onlineSource = "QQ",
            onlineExtra = "extra",
            onlineMediaMid = "media-mid",
            matchedCoverUrl = "https://example.com/matched.jpg",
            matchedAlbum = "匹配专辑",
            metaMatched = true,
            addedAt = 1700000000L,
            dateModified = 1700000001L,
            replayGainDb = -5.5f,
            replayGainScanned = true,
        )
        val decoded = TrackSnapshot.decode(TrackSnapshot.encode(track))
        assertEquals(track, decoded)
    }

    @Test
    fun `坏快照或缺少关键字段返回 null`() {
        assertNull(TrackSnapshot.decode(null))
        assertNull(TrackSnapshot.decode(""))
        assertNull(TrackSnapshot.decode("not-json"))
        assertNull(TrackSnapshot.decode("""{"id":1}"""))
        assertNull(TrackSnapshot.decode("""{"id":-1,"title":"x"}"""))
    }
}
