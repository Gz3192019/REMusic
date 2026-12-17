package com.re.music.feature.search

import com.re.music.data.Track
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 本地曲库搜索匹配口径的回归测试（v-1.0.47）。
 *
 * 搜索页把整库过滤挪到后台线程时抽出了 [filterLocalTracks]，这里锁住行为：
 * 三个字段任一命中即可、大小写不敏感、空白查询不返回全库、结果保持原顺序。
 */
class LocalTrackFilterTest {

    private fun track(id: Long, title: String, artist: String = "某歌手", album: String = "某专辑") =
        Track(
            id = id,
            title = title,
            artist = artist,
            album = album,
            durationMs = 200_000L,
            format = "flac",
        )

    private val library = listOf(
        track(1, "晴天", "周杰伦", "叶惠美"),
        track(2, "七里香", "周杰伦", "七里香"),
        track(3, "海阔天空", "Beyond", "乐与怒"),
        track(4, "Blue Sky", "Someone", "Jazz Album"),
        track(5, "稻香", "周杰伦", "魔杰座"),
    )

    @Test
    fun 按标题命中() {
        assertEquals(listOf(1L), filterLocalTracks(library, "晴天").map { it.id })
    }

    @Test
    fun 按歌手命中() {
        assertEquals(listOf(1L, 2L, 5L), filterLocalTracks(library, "周杰伦").map { it.id })
    }

    @Test
    fun 按专辑命中() {
        assertEquals(listOf(3L), filterLocalTracks(library, "乐与怒").map { it.id })
    }

    @Test
    fun 忽略大小写() {
        assertEquals(listOf(3L), filterLocalTracks(library, "beyond").map { it.id })
        assertEquals(listOf(4L), filterLocalTracks(library, "blue sky").map { it.id })
        assertEquals(listOf(4L), filterLocalTracks(library, "JAZZ").map { it.id })
    }

    @Test
    fun 空白查询返回空而不是全库() {
        assertEquals(emptyList<Track>(), filterLocalTracks(library, "   "))
        assertEquals(emptyList<Track>(), filterLocalTracks(library, ""))
    }

    @Test
    fun 无匹配返回空并保持原顺序() {
        assertEquals(emptyList<Track>(), filterLocalTracks(library, "不存在的歌"))
        // 命中的多条必须按曲库原顺序返回（不能是随机或按字段命中顺序）
        assertEquals(listOf(1L, 2L, 5L), filterLocalTracks(library, "周杰伦").map { it.id })
    }
}
