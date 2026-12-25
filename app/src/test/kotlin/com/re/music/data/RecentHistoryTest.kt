package com.re.music.data

import com.re.music.data.library.RecentEntry
import com.re.music.data.library.RecentHistory
import com.re.music.data.online.OnlineFavorite
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecentHistoryTest {

    private fun fav(id: String, source: String = "QQ", title: String = "歌$id") = OnlineFavorite(
        source = source,
        id = id,
        title = title,
        artist = "歌手$id",
        album = "专辑$id",
        durationMs = 123_000L,
        extra = "extra-$id",
        mediaMid = "mid-$id",
        coverUrl = "https://cover/$id.jpg",
        addedAt = 1000L,
    )

    @Test
    fun encodeDecodeKeepsMixedOrderAndFields() {
        val entries = listOf(
            RecentEntry.Online(fav("a")),
            RecentEntry.Local(42L),
            RecentEntry.Online(fav("b", source = "NETEASE")),
            RecentEntry.Local(-7L),
        )
        val decoded = RecentHistory.decode(RecentHistory.encode(entries), 20)
        assertEquals(entries, decoded)
    }

    @Test
    fun recordLocalMovesToFrontAndDedupes() {
        val entries = listOf(
            RecentEntry.Online(fav("a")),
            RecentEntry.Local(42L),
            RecentEntry.Local(7L),
        )
        val next = RecentHistory.recordLocal(entries, 7L, 20)
        assertEquals(
            listOf(
                RecentEntry.Local(7L),
                RecentEntry.Online(fav("a")),
                RecentEntry.Local(42L),
            ),
            next,
        )
    }

    @Test
    fun recordOnlineMovesToFrontAndRefreshesSnapshot() {
        val entries = listOf(
            RecentEntry.Local(42L),
            RecentEntry.Online(fav("a", title = "旧标题")),
            RecentEntry.Online(fav("b")),
        )
        val next = RecentHistory.recordOnline(entries, fav("a", title = "新标题"), 20)
        assertEquals(3, next.size)
        assertEquals(RecentEntry.Online(fav("a", title = "新标题")), next[0])
        assertEquals(RecentEntry.Local(42L), next[1])
        assertEquals(RecentEntry.Online(fav("b")), next[2])
    }

    @Test
    fun limitIsAppliedToMixedTimeline() {
        val entries = buildList {
            repeat(5) { add(RecentEntry.Local((it + 1).toLong())) }
            repeat(5) { add(RecentEntry.Online(fav("s$it"))) }
        }
        val next = RecentHistory.recordLocal(entries, 99L, 4)
        assertEquals(4, next.size)
        assertEquals(RecentEntry.Local(99L), next[0])
        assertTrue(next.drop(1).all { it is RecentEntry.Local || it is RecentEntry.Online })
    }

    @Test
    fun legacyLocalMigratesFromCommaCsv() {
        val entries = RecentHistory.legacyLocal("12,34,12,-5,0,-1,bad", 20)
        assertEquals(
            listOf(
                RecentEntry.Local(12L),
                RecentEntry.Local(34L),
                RecentEntry.Local(-5L),
            ),
            entries,
        )
    }

    @Test
    fun invalidJsonAndUnknownTypesAreSkipped() {
        assertEquals(emptyList<RecentEntry>(), RecentHistory.decode("{bad", 20))
        val raw = """[{"type":"unknown"},{"type":"local","id":8},{"type":"online","source":"","id":""}]"""
        assertEquals(listOf<RecentEntry>(RecentEntry.Local(8L)), RecentHistory.decode(raw, 20))
    }

    @Test
    fun fromTrackBuildsSnapshotForOnlineAndRejectsLocal() {
        val onlineTrack = fav("q1").toTrack()
        val snapshot = OnlineFavorite.fromTrack(onlineTrack)
        assertEquals("QQ", snapshot?.source)
        assertEquals("q1", snapshot?.id)
        assertEquals("歌q1", snapshot?.title)
        assertEquals("https://cover/q1.jpg", snapshot?.coverUrl)

        val local = Track(
            id = 5L,
            title = "本地",
            artist = "本地歌手",
            album = "本地专辑",
            durationMs = 1_000L,
            format = "MP3",
            uri = "content://media/5",
            path = "/music/a.mp3",
        )
        assertEquals(null, OnlineFavorite.fromTrack(local))
    }
}
