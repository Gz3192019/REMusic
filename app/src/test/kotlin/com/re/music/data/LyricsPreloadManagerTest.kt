package com.re.music.data

import com.re.music.data.lyrics.LyricLine
import com.re.music.data.lyrics.LyricsPreloadManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class LyricsPreloadManagerTest {

    private fun track(id: Long) = Track(
        id = id,
        title = "歌$id",
        artist = "歌手",
        album = "专辑",
        durationMs = 180_000L,
        format = "mp3",
    )

    @Test
    fun 只预取队列后三首并写入缓存() = runBlocking {
        val queue = (1L..6L).map(::track)
        val loaded = java.util.Collections.synchronizedList(mutableListOf<Long>())
        val manager = LyricsPreloadManager(
            scope = this,
            loader = { t ->
                loaded.add(t.id)
                listOf(LyricLine(1000, "歌词${t.id}"))
            },
            preloadCount = 3,
            maxConcurrency = 1,
        )
        manager.onCurrentChanged(queue, 1)
        withTimeout(3000) {
            while (listOf(3L, 4L, 5L).any { manager.cached(it) == null }) delay(10)
        }
        assertEquals(listOf(3L, 4L, 5L), loaded.sorted())
        assertNotNull(manager.cached(3))
        assertNull(manager.cached(2))
        assertNull(manager.cached(6))
    }

    @Test
    fun 新切歌取消旧预取且不污染新队列() = runBlocking {
        val first = (1L..4L).map(::track)
        val second = (10L..13L).map(::track)
        val manager = LyricsPreloadManager(
            scope = this,
            loader = { t ->
                if (t.id <= 4L) delay(300)
                listOf(LyricLine(1000, "歌词${t.id}"))
            },
            preloadCount = 2,
            maxConcurrency = 2,
        )
        manager.onCurrentChanged(first, 0)
        delay(20)
        manager.onCurrentChanged(second, 0)
        withTimeout(3000) {
            while (listOf(11L, 12L).any { manager.cached(it) == null }) delay(10)
        }
        assertNull(manager.cached(2))
        assertNull(manager.cached(3))
        assertNotNull(manager.cached(11))
    }

    @Test
    fun 尾曲与空队列不启动预取() = runBlocking {
        var calls = 0
        val manager = LyricsPreloadManager(scope = this, loader = { calls++; emptyList() })
        manager.onCurrentChanged(emptyList(), 0)
        manager.onCurrentChanged(listOf(track(1)), 0)
        delay(100)
        assertEquals(0, calls)
    }

    @Test
    fun 缓存超过容量按LRU淘汰() = runBlocking {
        val manager = LyricsPreloadManager(
            scope = this,
            loader = { emptyList() },
            cacheCapacity = 2,
        )
        val line = listOf(LyricLine(1000, "x"))
        manager.put(1, line)
        manager.put(2, line)
        assertEquals(line, manager.cached(1)) // 访问 1，让 2 变成最旧
        manager.put(3, line)
        assertNotNull(manager.cached(1))
        assertNull(manager.cached(2))
        assertNotNull(manager.cached(3))
    }
}
