package com.re.music.data

import com.re.music.data.track.CoverOverrideMap
import com.re.music.data.track.computeCoverSampleSize
import com.re.music.data.track.coverOverrideKey
import com.re.music.data.track.dedupeCoverUrls
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverOverrideStoreTest {

    @Test
    fun keyUsesOnlineIdentityOrLocalPathFallback() {
        assertEquals("online|网易云|abc123", coverOverrideKey("网易云", "abc123", "", 7L))
        assertEquals("local|D:/音乐/歌.mp3", coverOverrideKey("", "", "D:/音乐/歌.mp3", 7L))
        assertEquals("local|99", coverOverrideKey("", "", "", 99L))
    }

    @Test
    fun mapEnforcesLruAndRoundTripsEscapedUrlsAndPaths() {
        val map = CoverOverrideMap(maxEntries = 3)
        map.put("a", "http://example.com/1.jpg?x=1&y=2")
        map.put("b", "D:/音乐/封面=中文.jpg")
        map.put("c", "第三行\n换行值")
        assertEquals(1, map.put("d", "http://example.com/4.jpg").size)
        assertEquals(0, map.get("a").length)
        assertEquals("D:/音乐/封面=中文.jpg", map.get("b"))

        val encoded = map.encode()
        encoded.lines().forEach { line -> assertEquals(1, line.count { it == '=' }) }

        val restored = CoverOverrideMap(3)
        restored.loadRaw(encoded)
        assertEquals(encoded, restored.encode())
        // 覆盖已存在的键不淘汰其他键
        restored.put("b", "new-value")
        assertEquals("new-value", restored.get("b"))
        assertEquals("第三行\n换行值", restored.get("c"))
    }

    @Test
    fun sampleSizeAndDedupeUrlsBehave() {
        assertEquals(1, computeCoverSampleSize(800, 600, 1024))
        assertEquals(2, computeCoverSampleSize(4000, 3000, 1024))
        assertEquals(4, computeCoverSampleSize(4096, 4096, 1024))
        assertEquals(1, computeCoverSampleSize(0, 500, 1024))

        val urls = listOf(" a ", "", "a", "b", "  c\n", "a")
        assertEquals(listOf("a", "b", "c"), dedupeCoverUrls(urls, limit = 5))
        assertEquals(listOf("a", "b"), dedupeCoverUrls(urls, limit = 2))
    }
}
