package com.re.music.data.online

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 取流失败归类的回归测试（v-1.0.46）。
 *
 * 酷狗 / 咪咕在取流失败时抛异常；如果一律按硬失败计，连续遇到几首 VIP 曲
 * 就会把健康源熔断 10 分钟（这正是「源中心显示不可用」的成因之一）。
 * 业务拒绝必须只归为 business，不写 failures；请求层异常才计硬失败。
 */
class OnlineSearchFailureKindTest {

    @Before
    fun 清空全局状态() {
        SourceHealth.store = null
        SourceHealth.resetAll()
    }

    @Test
    fun 业务拒绝标记为business且不计硬失败() {
        val a = OnlineSearch.attemptFromFailure(
            Source.KUGOU,
            "酷狗：没有返回播放地址",
            OnlineSearch.BusinessReject("酷狗：需要付费"),
        )
        assertTrue(a.business)
        assertEquals("酷狗：需要付费", a.reason)
        assertEquals(0, SourceHealth.status(Source.KUGOU).failures)
        assertTrue(SourceHealth.isUsable(Source.KUGOU))
    }

    @Test
    fun 连续业务拒绝不会熔断() {
        repeat(10) {
            OnlineSearch.attemptFromFailure(
                Source.MIGU,
                "default",
                OnlineSearch.BusinessReject("咪咕：没有免费播放地址（VIP/版权限制）"),
            )
        }
        assertEquals(0, SourceHealth.status(Source.MIGU).failures)
        assertTrue(SourceHealth.isUsable(Source.MIGU))
    }

    @Test
    fun 请求层异常计硬失败且标记为非business() {
        val a = OnlineSearch.attemptFromFailure(
            Source.KUGOU,
            "酷狗：没有返回播放地址",
            java.io.IOException("timeout"),
        )
        assertFalse(a.business)
        assertEquals("timeout", a.reason)
        assertEquals(1, SourceHealth.status(Source.KUGOU).failures)
    }
}
