package com.re.music.data

import com.re.music.data.library.MediaStoreScanner
import com.re.music.data.lyrics.LyricLine
import com.re.music.data.lyrics.LyricWord
import com.re.music.data.online.LocalMatcher
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 缓存字段映射的回归测试。
 *
 * 两条映射都是「手写字段列表」实现的，历史上各漏过一次：
 * - 曲库缓存漏了 `matchedAlbum`，而 `metaMatched` 还在、又挡住重新匹配，坏标签永久残留；
 * - 歌词缓存只存时间与文本，翻译行、行尾时间、逐字时间全丢，缓存命中即降级。
 *
 * 往返断言保证「写进去什么、读出来还是什么」，再加一条字段存在性断言防止回退。
 */
class CacheMappingTest {

    private val sample = Track(
        id = 42L,
        title = "晴天",
        artist = "周杰伦",
        album = "J Ⅲ MP3 Player",
        durationMs = 269_000L,
        format = "FLAC",
        albumId = 7L,
        uri = "content://media/external/audio/media/42",
        path = "/storage/emulated/0/Music/晴天.flac",
        onlineId = "12345",
        onlineSource = "NETEASE",
        onlineExtra = "extra",
        matchedCoverUrl = "https://example.com/cover.jpg",
        matchedAlbum = "叶惠美",
        metaMatched = true,
        dateModified = 1_762_000_000L,
    )

    @Test
    fun 曲库缓存往返逐字段相等() {
        val back = MediaStoreScanner.trackFromCache(MediaStoreScanner.trackToCache(sample))
        assertEquals(sample, back)
    }

    @Test
    fun matchedAlbum_必须出现在缓存里() {
        val json = MediaStoreScanner.trackToCache(sample)
        assertEquals("叶惠美", json.optString("matchedAlbum"))
    }

    @Test
    fun dateModified_必须出现在缓存里() {
        // 增量扫描的判据。缓存里没有它，冷启动后每一行都会被当成「变了」而全量重查，
        // 增量等于白做。
        val json = MediaStoreScanner.trackToCache(sample)
        assertEquals(1_762_000_000L, json.optLong("dateModified"))
        assertEquals(1_762_000_000L, MediaStoreScanner.trackFromCache(json).dateModified)
    }

    @Test
    fun 旧格式缓存的匹配标记降级以便重新匹配() {
        val json = MediaStoreScanner.trackToCache(sample)
        val back = MediaStoreScanner.trackFromCache(json, legacy = true)
        assertFalse(
            "旧缓存缺 matchedAlbum，metaMatched 必须降级成 false，否则这批曲目永远不会再匹配",
            back.metaMatched,
        )
        // 字段本身照常读出，不因为降级而丢数据
        assertEquals("叶惠美", back.matchedAlbum)
    }

    @Test
    fun 歌词行往返保留翻译与逐字时间() {
        val line = LyricLine(
            timeMs = 10_000L,
            text = "你好",
            translation = "hello",
            endMs = 12_000L,
            words = listOf(
                LyricWord("你", 10_000L, 10_500L),
                LyricWord("好", 10_500L, 12_000L),
            ),
        )
        val back = LocalMatcher.lyricLineFromCache(LocalMatcher.lyricLineToCache(line))
        assertEquals(line, back)
    }

    @Test
    fun 旧歌词缓存只有时间与文本时走默认值() {
        val back = LocalMatcher.lyricLineFromCache(JSONObject().put("t", 1_000L).put("x", "词"))
        assertEquals(1_000L, back.timeMs)
        assertEquals("词", back.text)
        assertNull(back.translation)
        assertEquals("endMs 缺省回落到起始时间", 1_000L, back.endMs)
        assertTrue(back.words.isEmpty())
    }
}
