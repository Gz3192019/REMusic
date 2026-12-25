package com.re.music.data.online

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** v1.0.89：在线直链内存缓存（TTL / LRU / 失效 / URL 有效期提示）。 */
class SourceUrlCacheTest {

    private fun key(id: String = "1", source: Source = Source.NETEASE, quality: String = "") =
        SourceUrlCache.Key(source, id, quality)

    @Test
    fun 命中与过期即删() {
        var now = 0L
        val cache = SourceUrlCache(maxEntries = 8, defaultTtlMs = 10_000L, now = { now })
        cache.put(key(), "https://cdn.example/a.mp3")

        assertEquals("https://cdn.example/a.mp3", cache.get(key()))
        now = 9_999L
        assertEquals("https://cdn.example/a.mp3", cache.get(key()))
        now = 10_000L
        assertNull(cache.get(key()))
        assertEquals(0, cache.size())
    }

    @Test
    fun 平台有效期更短取更短值_更长仍受默认上限约束() {
        var now = 0L
        val cache = SourceUrlCache(maxEntries = 8, defaultTtlMs = 10_000L, now = { now })

        cache.put(key("short"), "https://cdn.example/short.mp3", platformTtlMs = 3_000L)
        now = 2_999L
        assertEquals("https://cdn.example/short.mp3", cache.get(key("short")))
        now = 3_000L
        assertNull(cache.get(key("short")))

        cache.put(key("long"), "https://cdn.example/long.mp3", platformTtlMs = 60_000L)
        now = 12_999L
        assertEquals("https://cdn.example/long.mp3", cache.get(key("long")))
        now = 13_000L
        assertNull(cache.get(key("long")))
    }

    @Test
    fun 超过上限按LRU淘汰() {
        val cache = SourceUrlCache(maxEntries = 2, defaultTtlMs = 10_000L, now = { 0L })
        cache.put(key("a"), "https://cdn.example/a.mp3")
        cache.put(key("b"), "https://cdn.example/b.mp3")
        // 访问 a，让 b 变成最久未用
        assertEquals("https://cdn.example/a.mp3", cache.get(key("a")))
        cache.put(key("c"), "https://cdn.example/c.mp3")

        assertNull(cache.get(key("b")))
        assertEquals("https://cdn.example/a.mp3", cache.get(key("a")))
        assertEquals("https://cdn.example/c.mp3", cache.get(key("c")))
    }

    @Test
    fun 空地址与已过期平台Ttl不写入() {
        val cache = SourceUrlCache(maxEntries = 8, defaultTtlMs = 10_000L, now = { 0L })
        cache.put(key("empty"), "   ")
        cache.put(key("expired"), "https://cdn.example/x.mp3", platformTtlMs = 0L)
        assertNull(cache.get(key("empty")))
        assertNull(cache.get(key("expired")))
        assertEquals(0, cache.size())
    }

    @Test
    fun key包含来源与预留音质位() {
        val cache = SourceUrlCache(maxEntries = 8, defaultTtlMs = 10_000L, now = { 0L })
        cache.put(key("1", Source.NETEASE, "standard"), "https://cdn.example/standard.mp3")
        cache.put(key("1", Source.NETEASE, "high"), "https://cdn.example/high.mp3")
        cache.put(key("1", Source.QQ, "standard"), "https://cdn.example/qq.mp3")

        assertEquals("https://cdn.example/standard.mp3", cache.get(key("1", Source.NETEASE, "standard")))
        assertEquals("https://cdn.example/high.mp3", cache.get(key("1", Source.NETEASE, "high")))
        assertEquals("https://cdn.example/qq.mp3", cache.get(key("1", Source.QQ, "standard")))
    }

    @Test
    fun 按源失效只清该平台并递增版本() {
        var now = 0L
        val cache = SourceUrlCache(maxEntries = 8, defaultTtlMs = 10_000L, now = { now })
        cache.put(key("1", Source.QQ), "https://cdn.example/qq1.mp3")
        cache.put(key("2", Source.NETEASE), "https://cdn.example/ne2.mp3")
        val before = cache.version()

        cache.invalidateSource(Source.QQ)
        assertNull(cache.get(key("1", Source.QQ)))
        assertEquals("https://cdn.example/ne2.mp3", cache.get(key("2", Source.NETEASE)))
        assertNotEquals(before, cache.version())

        cache.clear()
        assertNull(cache.get(key("2", Source.NETEASE)))
        assertEquals(0, cache.size())
    }

    @Test
    fun 从URL显式过期参数换算TTL() {
        val nowSec = 1_893_456_000L - 120L
        val nowMs = nowSec * 1000L
        assertEquals(
            120_000L,
            urlExpiryTtlMs("https://cdn.example/a.mp3?expire=1893456000&sign=abc", nowMs),
        )
        assertEquals(
            120_000L,
            urlExpiryTtlMs("https://cdn.example/a.mp3?Expires=1893456000000", nowMs),
        )
        // 不把签名里的 t= 误当有效期
        assertNull(urlExpiryTtlMs("https://cdn.example/a.mp3?t=1893456000", nowMs))
        assertNull(urlExpiryTtlMs("https://cdn.example/a.mp3", nowMs))
        // 已过期的显式有效期返回负数，put 时直接丢弃
        val expired = urlExpiryTtlMs("https://cdn.example/a.mp3?deadline=1893455880", nowMs)
        assertEquals(0L, expired)
    }
}
