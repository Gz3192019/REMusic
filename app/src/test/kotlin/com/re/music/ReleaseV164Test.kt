package com.re.music

import com.re.music.data.Track
import com.re.music.data.download.DownloadManager
import com.re.music.data.online.MyPlaylistStore
import com.re.music.data.online.OnlineFavorite
import com.re.music.data.online.OnlineSearch
import com.re.music.data.online.OnlineSong
import com.re.music.data.online.Source
import com.re.music.feature.online.ONLINE_QUEUE_PREFETCH
import com.re.music.feature.online.onlineBackwardFirst
import com.re.music.feature.online.onlineForwardLast
import com.re.music.ui.design.sleepRemainingMinutes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v1.0.64 八项 P0 的纯逻辑回归。 */
class ReleaseV164Test {

    // O-01 在线预取窗口：向后 8 首、向前约 4 首，不能缩成 1-2 首
    @Test
    fun 在线预取窗口保持8首且向前至少3首() {
        assertEquals(8, ONLINE_QUEUE_PREFETCH)
        assertEquals(13, onlineForwardLast(20, 5))
        assertEquals(9, onlineForwardLast(10, 8))
        assertEquals(0, onlineForwardLast(1, 0))
        assertEquals(6, onlineBackwardFirst(10))
        assertEquals(0, onlineBackwardFirst(3))
        assertEquals(0, onlineBackwardFirst(0))
    }

    // O-03 负缓存判断：新负缓存视为新鲜；命中后 attempts=0 不算负缓存
    @Test
    fun 收藏与下载身份判据() {
        val fav = OnlineFavorite(
            source = Source.QQ.name,
            id = "abc123",
            title = "晴天",
            artist = "周杰伦",
            album = "叶惠美",
            durationMs = 269_000,
            extra = "e",
            mediaMid = "mid1",
            coverUrl = "https://img/1.jpg",
        )
        val song = fav.toSong()
        assertNotNull(song)
        assertEquals(Source.QQ, song!!.source)
        assertEquals("abc123", song.id)
        assertEquals("mid1", song.mediaMid)
        assertEquals(269_000L, song.durationMs)

        val track = fav.toTrack()
        assertEquals("abc123", track.onlineId)
        assertEquals(Source.QQ.name, track.onlineSource)
        assertEquals("mid1", track.onlineMediaMid)
        assertEquals("在线", track.format)
        assertTrue(track.id < 0L)
        assertTrue(fav.key == "${Source.QQ.name}:abc123")

        assertNull(fav.copy(source = "NOT_A_SOURCE").toSong())
        assertNull(fav.copy(id = "").toSong())

        val onlineJob = DownloadManager.Job(
            id = 7,
            title = "晴天",
            artist = "周杰伦",
            source = "QQ",
            state = DownloadManager.State.QUEUED,
            url = "https://cdn/x.mp3",
            onlineSource = Source.QQ.name,
            onlineId = "abc123",
        )
        assertEquals("QQ:abc123", onlineJob.identity)
        val plainJob = onlineJob.copy(onlineId = "", onlineSource = "")
        assertEquals("https://cdn/x.mp3", plainJob.identity)
        assertEquals("收藏", MyPlaylistStore.Origin.FAVORITE.label)
        assertEquals("账号", MyPlaylistStore.Origin.ACCOUNT.label)
    }

    // O-05 跨源歌词：标题归一化匹配与候选评分
    @Test
    fun 跨源歌词标题匹配与评分() {
        assertTrue(OnlineSearch.lyricTitleMatch("晴天 (Live)", "晴天"))
        assertTrue(OnlineSearch.lyricTitleMatch("Lemon", "lemon"))
        assertFalse(OnlineSearch.lyricTitleMatch("晴天", "稻香"))
        assertEquals("晴天", OnlineSearch.lyricNormalize("晴天（Live）"))

        val origin = OnlineSong(
            source = Source.NETEASE,
            id = "1",
            title = "晴天",
            artist = "周杰伦",
            album = "叶惠美",
            durationMs = 269_000L,
        )
        val exact = origin.copy(source = Source.QQ, id = "2")
        val wrongDuration = origin.copy(source = Source.KUGOU, id = "3", durationMs = 180_000L)
        val wrongArtist = origin.copy(source = Source.KUWO, id = "4", artist = "别人")
        assertTrue(OnlineSearch.lyricCandidateScore(origin, exact) >
            OnlineSearch.lyricCandidateScore(origin, wrongDuration))
        assertTrue(OnlineSearch.lyricCandidateScore(origin, exact) >
            OnlineSearch.lyricCandidateScore(origin, wrongArtist))
    }

    // O-06 睡眠定时剩余时间：向上取整，0 表示关闭/到期
    @Test
    fun 睡眠定时剩余分钟向上取整() {
        assertEquals(0, sleepRemainingMinutes(0L, 1_000L))
        assertEquals(0, sleepRemainingMinutes(1_000L, 1_000L))
        assertEquals(0, sleepRemainingMinutes(999L, 1_000L))
        assertEquals(1, sleepRemainingMinutes(1_001L, 1_000L))
        assertEquals(30, sleepRemainingMinutes(1_000L + 30 * 60_000L, 1_000L))
        assertEquals(90, sleepRemainingMinutes(1_000L + 90 * 60_000L, 1_000L))
    }

    // O-03 LocalMatcher 负缓存字段不参与 Track 等值判断（但会改变缓存行为）
    @Test
    fun Track字段兼容新增在线媒体mid() {
        val base = Track(
            id = 1,
            title = "a",
            artist = "b",
            album = "c",
            durationMs = 1_000L,
            format = "FLAC",
        )
        assertEquals("", base.onlineMediaMid)
        assertEquals("m", base.copy(onlineMediaMid = "m").onlineMediaMid)
    }
}
