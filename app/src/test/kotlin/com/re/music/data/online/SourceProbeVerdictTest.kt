package com.re.music.data.online

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 源中心自测结论的回归测试（v-1.0.46）。
 *
 * 实测酷狗对「晴天 / 起风了」的样本候选全回「需要付费」；这类业务拒绝只说明
 * 样本曲不可播，不说明源坏了。verdict 必须把它判成「无法判定」而不是「不可用」。
 */
class SourceProbeVerdictTest {

    private val rejected = SourceProbe.SampleOutcome.Rejected("需要付费")
    private val noHits = SourceProbe.SampleOutcome.NoHits
    private val broken = SourceProbe.SampleOutcome.Broken("HTTP 500")

    @Test
    fun 全为业务拒绝时判无法判定且不熔断() {
        val v = SourceProbe.verdict(listOf(rejected, rejected, rejected))
        assertEquals(SourceProbe.Verdict.INCONCLUSIVE, v)
    }

    @Test
    fun 业务拒绝混搜不到也判无法判定() {
        val v = SourceProbe.verdict(listOf(noHits, rejected, noHits))
        assertEquals(SourceProbe.Verdict.INCONCLUSIVE, v)
    }

    @Test
    fun 任一样本链路故障就判不可用() {
        val v = SourceProbe.verdict(listOf(rejected, broken, noHits))
        assertEquals(SourceProbe.Verdict.CONDEMNED, v)
    }

    @Test
    fun 全部搜不到判不可用() {
        val v = SourceProbe.verdict(listOf(noHits, noHits, noHits))
        assertEquals(SourceProbe.Verdict.CONDEMNED, v)
    }

    @Test
    fun 任一样本可播即健康() {
        val v = SourceProbe.verdict(listOf(broken, SourceProbe.SampleOutcome.Playable))
        assertEquals(SourceProbe.Verdict.HEALTHY, v)
    }
}
