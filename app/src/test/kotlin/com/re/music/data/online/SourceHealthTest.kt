package com.re.music.data.online

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 音源熔断的回归测试。
 *
 * 这套逻辑决定「哪些源参与搜索与跨源兜底」，判错的后果很直接：
 * 把好源误熔断 = 少一条兜底路；把业务拒绝当成故障 = 源被冤枉下线。
 * 全是纯状态机，不需要真机与网络。
 */
class SourceHealthTest {

    @Before
    fun 清空全局状态() {
        SourceHealth.store = null
        SourceHealth.resetAll()
        // resetAll 改为防抖落盘后会留下一个待写任务；清掉它，避免跨用例延迟写盘
        SourceHealth.flush()
    }

    @Test
    fun 连续三次硬失败才熔断() {
        repeat(SourceHealth.FAIL_THRESHOLD - 1) {
            SourceHealth.recordHardFail(Source.KUGOU, "超时")
        }
        assertTrue("未到阈值不应熔断", SourceHealth.isUsable(Source.KUGOU))

        SourceHealth.recordHardFail(Source.KUGOU, "超时")
        assertFalse("到阈值应熔断", SourceHealth.isUsable(Source.KUGOU))
        assertTrue(SourceHealth.status(Source.KUGOU).cooling)
    }

    @Test
    fun 业务性拒绝不计入失败也不熔断() {
        repeat(SourceHealth.FAIL_THRESHOLD * 2) {
            SourceHealth.recordBusinessReason(Source.QQ, "需要付费")
        }
        assertTrue("VIP/下架是这首歌的问题，不是源废了", SourceHealth.isUsable(Source.QQ))
        assertEquals(0, SourceHealth.status(Source.QQ).failures)
        assertEquals("需要付费", SourceHealth.status(Source.QQ).lastReason)
    }

    @Test
    fun 成功一次就清空连续失败计数() {
        repeat(2) { SourceHealth.recordHardFail(Source.KUWO, "超时") }
        SourceHealth.recordSuccess(Source.KUWO)
        assertEquals(0, SourceHealth.status(Source.KUWO).failures)

        // 清零之后要重新攒满阈值才会熔断
        repeat(SourceHealth.FAIL_THRESHOLD - 1) {
            SourceHealth.recordHardFail(Source.KUWO, "超时")
        }
        assertTrue(SourceHealth.isUsable(Source.KUWO))
    }

    @Test
    fun 自测失败直接熔断一轮() {
        SourceHealth.recordTest(Source.MIGU, ok = false, reason = "取不到直链")
        assertFalse(SourceHealth.isUsable(Source.MIGU))
        assertFalse(SourceHealth.status(Source.MIGU).testOk)
    }

    @Test
    fun 自测通过立即解除熔断() {
        SourceHealth.recordTest(Source.MIGU, ok = false, reason = "取不到直链")
        SourceHealth.recordTest(Source.MIGU, ok = true, reason = "")
        assertTrue(SourceHealth.isUsable(Source.MIGU))
        assertEquals(0, SourceHealth.status(Source.MIGU).failures)
    }

    @Test
    fun usable_保持传入顺序并剔除熔断中的源() {
        SourceHealth.recordTest(Source.QQ, ok = false, reason = "接口失效")
        val order = listOf(Source.KUWO, Source.QQ, Source.MIGU)
        assertEquals(listOf(Source.KUWO, Source.MIGU), SourceHealth.usable(order))
    }

    @Test
    fun 手动恢复清空熔断与计数() {
        repeat(SourceHealth.FAIL_THRESHOLD) { SourceHealth.recordHardFail(Source.NETEASE, "超时") }
        SourceHealth.reset(Source.NETEASE)
        assertTrue(SourceHealth.isUsable(Source.NETEASE))
        assertEquals(0, SourceHealth.status(Source.NETEASE).failures)
    }

    @Test
    fun 一次成功要清掉旧的失败原因() {
        // v1.0.138：此前 recordSuccess 只清 failures/cooledUntil，lastReason 会一直挂着，
        // 源已经恢复健康，源中心却还显示上一次的「超时 / 需要付费」误导用户
        SourceHealth.recordBusinessReason(Source.QQ, "需要付费")
        SourceHealth.recordHardFail(Source.KUWO, "超时")
        SourceHealth.recordSuccess(Source.QQ)
        SourceHealth.recordSuccess(Source.KUWO)
        assertEquals("", SourceHealth.status(Source.QQ).lastReason)
        assertEquals("", SourceHealth.status(Source.KUWO).lastReason)
        assertEquals(0, SourceHealth.status(Source.KUWO).failures)
        assertEquals(1, SourceHealth.status(Source.KUWO).successes)
    }
}
