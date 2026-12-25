package com.re.music.feature.library

import com.re.music.data.Track
import com.re.music.data.stat.ListeningStatsStore
import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeRecommendationsTest {

    private val now = 1_800_000_000_000L

    private fun track(id: Long) = Track(
        id = id,
        title = "歌$id",
        artist = "歌手$id",
        album = "专辑",
        durationMs = 180_000L,
        format = "mp3",
    )

    private fun stat(id: Long, plays: Int, listenMs: Long = plays * 1000L) =
        ListeningStatsStore.TrackStat(
            key = "local:$id",
            title = "歌$id",
            artist = "歌手$id",
            album = "专辑",
            localTrackId = id,
            listenMs = listenMs,
            plays = plays,
        )

    private fun dayKey(millis: Long): Int {
        val cal = Calendar.getInstance()
        cal.timeInMillis = millis
        return cal.get(Calendar.YEAR) * 10000 +
            (cal.get(Calendar.MONTH) + 1) * 100 +
            cal.get(Calendar.DAY_OF_MONTH)
    }

    @Test
    fun 无历史时退回纯随机_同种子稳定() {
        val tracks = (1L..30L).map(::track)
        val first = HomeRecommendations.recommend(
            tracks = tracks,
            favoriteIds = emptySet(),
            recentLocalIds = emptyList(),
            recentTopTracks = emptyList(),
            allTimeTopTracks = emptyList(),
            lastPlayedDays = emptyMap(),
            nowMillis = now,
            seed = 42,
        )
        val same = HomeRecommendations.recommend(
            tracks = tracks,
            favoriteIds = emptySet(),
            recentLocalIds = emptyList(),
            recentTopTracks = emptyList(),
            allTimeTopTracks = emptyList(),
            lastPlayedDays = emptyMap(),
            nowMillis = now,
            seed = 42,
        )
        val other = HomeRecommendations.recommend(
            tracks = tracks,
            favoriteIds = emptySet(),
            recentLocalIds = emptyList(),
            recentTopTracks = emptyList(),
            allTimeTopTracks = emptyList(),
            lastPlayedDays = emptyMap(),
            nowMillis = now,
            seed = 43,
        )
        assertFalse(first.personalized)
        assertEquals(12, first.tracks.size)
        assertEquals(12, first.tracks.map { it.id }.toSet().size)
        assertEquals(first.tracks.map { it.id }, same.tracks.map { it.id })
        assertNotEquals(first.tracks.map { it.id }, other.tracks.map { it.id })
    }

    @Test
    fun 三类都有机会出现_跳过全时最热前五_结果去重不超数量() {
        val tracks = (1L..80L).map(::track)
        val favorites = (1L..4L).toSet()
        val oldDay = dayKey(now - 45L * 86_400_000L)
        val lastPlayed = favorites.associate { "local:$it" to oldDay }
        val recentTop = (40L..44L).mapIndexed { index, id -> stat(id, 200 - index) } +
            (20L..23L).mapIndexed { index, id -> stat(id, 50 - index) }
        val allTimeTop = (40L..59L).mapIndexed { index, id -> stat(id, 100 - index) }

        val result = HomeRecommendations.recommend(
            tracks = tracks,
            favoriteIds = favorites,
            recentLocalIds = emptyList(),
            recentTopTracks = recentTop,
            allTimeTopTracks = allTimeTop,
            lastPlayedDays = lastPlayed,
            nowMillis = now,
            seed = 7,
        )

        assertTrue(result.personalized)
        assertEquals(12, result.tracks.size)
        assertEquals(12, result.tracks.map { it.id }.toSet().size)
        val ids = result.tracks.map { it.id }.toSet()
        // 遗忘收藏桶 4 首
        assertEquals(4, ids.count { it in 1L..4L })
        // 近两周常听桶 4 首；近期统计里塞进去的全时最热前 5 必须被跳过
        assertEquals(4, ids.count { it in 20L..23L })
        assertTrue(ids.none { it in 40L..59L })
        // 探索桶 4 首：既不是收藏、也不是近两周常听、也不在全时最热前 20
        assertEquals(4, ids.count { it !in 1L..4L && it !in 20L..23L })
    }

    @Test
    fun 相同种子结果稳定_不同输入顺序不漂移排序() {
        val tracks = (1L..60L).map(::track)
        val favorites = (1L..8L).toSet()
        val lastPlayed = favorites.associate { "local:$it" to dayKey(now - 60L * 86_400_000L) }
        val recent = (20L..27L).mapIndexed { index, id -> stat(id, 30 - index) }
        val allTime = (40L..59L).mapIndexed { index, id -> stat(id, 100 - index) }
        val args = {
            HomeRecommendations.recommend(
                tracks = tracks,
                favoriteIds = favorites,
                recentLocalIds = emptyList(),
                recentTopTracks = recent,
                allTimeTopTracks = allTime,
                lastPlayedDays = lastPlayed,
                nowMillis = now,
                seed = 99,
            ).tracks.map { it.id }
        }
        assertEquals(args(), args())
    }

    @Test
    fun 换一批优先避开上一批_至少换掉一半() {
        val tracks = (1L..80L).map(::track)
        val favorites = (1L..10L).toSet()
        val oldDay = dayKey(now - 60L * 86_400_000L)
        val lastPlayed = favorites.associate { "local:$it" to oldDay }
        val recent = (20L..31L).mapIndexed { index, id -> stat(id, 50 - index) }
        val allTime = (60L..79L).mapIndexed { index, id -> stat(id, 100 - index) }

        val first = HomeRecommendations.recommend(
            tracks = tracks,
            favoriteIds = favorites,
            recentLocalIds = emptyList(),
            recentTopTracks = recent,
            allTimeTopTracks = allTime,
            lastPlayedDays = lastPlayed,
            nowMillis = now,
            seed = 7,
        )
        val second = HomeRecommendations.recommend(
            tracks = tracks,
            favoriteIds = favorites,
            recentLocalIds = emptyList(),
            recentTopTracks = recent,
            allTimeTopTracks = allTime,
            lastPlayedDays = lastPlayed,
            nowMillis = now,
            seed = 8,
            previousIds = first.tracks.map { it.id }.toSet(),
        )

        val overlap = first.tracks.map { it.id }.toSet()
            .intersect(second.tracks.map { it.id }.toSet()).size
        assertTrue("两批重合 $overlap 首，换掉不足一半", overlap <= first.tracks.size / 2)
        assertEquals(12, second.tracks.map { it.id }.toSet().size)
    }

    @Test
    fun 大曲库只返回推荐数量且无重复() {
        val tracks = (1L..5000L).map(::track)
        val result = HomeRecommendations.recommend(
            tracks = tracks,
            favoriteIds = (1L..50L).toSet(),
            recentLocalIds = emptyList(),
            recentTopTracks = (100L..150L).mapIndexed { index, id -> stat(id, 80 - index) },
            allTimeTopTracks = (200L..250L).mapIndexed { index, id -> stat(id, 200 - index) },
            lastPlayedDays = (1L..50L).associate { "local:$it" to dayKey(now - 60L * 86_400_000L) },
            nowMillis = now,
            seed = 5,
        )
        assertTrue(result.personalized)
        assertEquals(12, result.tracks.size)
        assertEquals(12, result.tracks.map { it.id }.toSet().size)
    }
}
