package com.re.music.data.online

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

/**
 * `searchAll` 并行聚合的回归测试（v-1.0.46）。
 *
 * 关注三件事：
 * 1. 按传入源顺序归并，不受各源返回快慢影响（rank 的稳定口径）；
 * 2. 多源确实并行发起（耗时为最慢一路而不是相加）；
 * 3. 单源异常只丢自己，不拖垮整次搜索。
 */
class OnlineSearchParallelTest {

    private fun song(source: Source, id: String, title: String = "晴天", artist: String = "周杰伦") =
        OnlineSong(source, id, title, artist, "", 0L)

    @Test
    fun 并行搜索按传入源顺序归并() = runBlocking {
        val sources = listOf(Source.NETEASE, Source.KUGOU, Source.KUWO)
        // 先发的睡得久、后发的先回：结果顺序仍必须是传入顺序
        val result = OnlineSearch.searchUsable("晴天", 12, sources) { source, _, _ ->
            when (source) {
                Source.NETEASE -> {
                    delay(90)
                    listOf(song(source, "n1"))
                }
                Source.KUGOU -> {
                    delay(45)
                    listOf(song(source, "k1"))
                }
                else -> listOf(song(source, "w1"))
            }
        }
        assertEquals(listOf("n1", "k1", "w1"), result.map { it.id })
    }

    @Test
    fun 多源确实并发执行() = runBlocking {
        val active = AtomicInteger(0)
        val peak = AtomicInteger(0)
        val sources = listOf(Source.NETEASE, Source.KUGOU, Source.KUWO, Source.QQ)
        OnlineSearch.searchUsable("晴天", 12, sources) { source, _, _ ->
            val now = active.incrementAndGet()
            peak.updateAndGet { maxOf(it, now) }
            delay(60)
            active.decrementAndGet()
            listOf(song(source, source.name))
        }
        assertTrue("期望多源同时在飞，实际峰值=${peak.get()}", peak.get() >= 2)
    }

    @Test
    fun 单源异常只丢自己() = runBlocking {
        val sources = listOf(Source.NETEASE, Source.KUGOU, Source.KUWO)
        val result = OnlineSearch.searchUsable("晴天", 12, sources) { source, _, _ ->
            when (source) {
                Source.KUGOU -> throw IllegalStateException("超时")
                Source.NETEASE -> listOf(song(source, "n1"))
                else -> listOf(song(source, "w1"))
            }
        }
        assertEquals(listOf("n1", "w1"), result.map { it.id })
    }

    @Test
    fun 空关键字或空源列表直接返回空() = runBlocking {
        val touched = AtomicInteger(0)
        val fetch: suspend (Source, String, Int) -> List<OnlineSong> = { source, _, _ ->
            touched.incrementAndGet()
            listOf(song(source, "x"))
        }
        assertEquals(emptyList<OnlineSong>(), OnlineSearch.searchUsable("  ", 12, listOf(Source.KUGOU), fetch))
        assertEquals(emptyList<OnlineSong>(), OnlineSearch.searchUsable("晴天", 12, emptyList(), fetch))
        assertEquals("不应发起任何搜索", 0, touched.get())
    }
}
