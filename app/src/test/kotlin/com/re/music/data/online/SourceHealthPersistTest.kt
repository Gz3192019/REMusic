package com.re.music.data.online

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * SourceHealth 落盘防抖的回归测试（v1.0.48）。
 *
 * 原来每次记健康度都整表编码 JSON 写一次 SharedPreferences；跨源兜底一首歌会连续
 * 记十几条业务原因。防抖后同一窗口内只允许写一次，且窗口到期 / flush 时必须写出完整字段。
 */
class SourceHealthPersistTest {

    private class CountingStore : SourceHealth.Store {
        var saves = 0
        var last: Map<String, SourceHealth.Record> = emptyMap()
        override fun load(): Map<String, SourceHealth.Record> = emptyMap()
        override fun save(records: Map<String, SourceHealth.Record>) {
            saves += 1
            last = records
        }
    }

    @Before
    fun 清空全局状态() {
        SourceHealth.store = null
        SourceHealth.resetAll()
        SourceHealth.flush()
    }

    @After
    fun 收尾() {
        SourceHealth.flush()
        SourceHealth.store = null
    }

    @Test
    fun 连续记录合并为一次落盘() {
        val store = CountingStore()
        SourceHealth.store = store
        repeat(50) { i -> SourceHealth.recordBusinessReason(Source.QQ, "需要付费 $i") }
        assertEquals("防抖窗口内不应每次写盘", 0, store.saves)

        SourceHealth.flush()
        assertEquals(1, store.saves)
        assertEquals("需要付费 49", store.last["QQ"]?.lastReason)
    }

    @Test
    fun 防抖到期自动落盘且字段完整() {
        val store = CountingStore()
        SourceHealth.store = store
        SourceHealth.recordHardFail(Source.KUGOU, "超时")
        SourceHealth.recordSuccess(Source.NETEASE)
        SourceHealth.recordTest(Source.MIGU, ok = true, reason = "")

        val deadline = System.currentTimeMillis() + 3_000
        while (store.saves == 0 && System.currentTimeMillis() < deadline) {
            Thread.sleep(10)
        }
        assertEquals("防抖到期应自动落盘一次", 1, store.saves)

        // 字段要完整：连续失败计数、成功计数、自测结果
        val kg = store.last["KUGOU"]
        assertEquals(1, kg?.failures)
        assertEquals("超时", kg?.lastReason)
        val ne = store.last["NETEASE"]
        assertEquals(1, ne?.successes)
        val mg = store.last["MIGU"]
        assertTrue(mg?.testOk == true)
    }

    @Test
    fun 重置后落盘写入空状态() {
        val store = CountingStore()
        SourceHealth.store = store
        SourceHealth.recordHardFail(Source.QQ, "x")
        SourceHealth.flush()
        assertEquals(1, store.saves)

        SourceHealth.resetAll()
        SourceHealth.flush()
        assertEquals(2, store.saves)
        assertTrue("resetAll 后应写入空表", store.last.isEmpty())
    }
}
