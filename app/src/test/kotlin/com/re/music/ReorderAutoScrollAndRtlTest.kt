package com.re.music

import com.re.music.ui.design.computeDragEdgeScrollVelocity
import com.re.music.ui.design.dragEdgeFrameDelta
import com.re.music.ui.design.shouldMirrorDirectionalIcon
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 审查报告 20.1（RTL 方向镜像判断）与 20.2（拖拽边缘自动滚动速度/帧时间换算）纯 JVM 单测。 */
class ReorderAutoScrollAndRtlTest {

    @Test
    fun directionalIconMirrorsOnlyWhenRtlAndEnabled() {
        assertEquals(false, shouldMirrorDirectionalIcon(isRtl = false, enabled = true))
        assertEquals(true, shouldMirrorDirectionalIcon(isRtl = true, enabled = true))
        assertEquals(false, shouldMirrorDirectionalIcon(isRtl = true, enabled = false))
        assertEquals(false, shouldMirrorDirectionalIcon(isRtl = false, enabled = false))
    }

    @Test
    fun edgeVelocityIsZeroInMiddleAndAtExactZoneBoundary() {
        // 视口 [0, 600]，热区 100：上热区 [0,100)，下热区 (500,600]
        assertEquals(0f, computeDragEdgeScrollVelocity(300f, 0f, 600f, 100f, 420f), 0.001f)
        assertEquals(0f, computeDragEdgeScrollVelocity(100f, 0f, 600f, 100f, 420f), 0.001f)
        assertEquals(0f, computeDragEdgeScrollVelocity(500f, 0f, 600f, 100f, 420f), 0.001f)
    }

    @Test
    fun edgeVelocityDirectionAndProportionAreCorrect() {
        val maxV = 420f
        // 上边缘：越靠顶越负，贴到顶满速
        assertEquals(-maxV, computeDragEdgeScrollVelocity(0f, 0f, 600f, 100f, maxV), 0.001f)
        assertEquals(-0.5f * maxV, computeDragEdgeScrollVelocity(50f, 0f, 600f, 100f, maxV), 0.001f)
        assertEquals(-0.25f * maxV, computeDragEdgeScrollVelocity(75f, 0f, 600f, 100f, maxV), 0.001f)
        // 下边缘：越靠底越正，贴到底满速
        assertEquals(maxV, computeDragEdgeScrollVelocity(600f, 0f, 600f, 100f, maxV), 0.001f)
        assertEquals(0.5f * maxV, computeDragEdgeScrollVelocity(550f, 0f, 600f, 100f, maxV), 0.001f)
        // 手指滑出视口外继续满速滚
        assertEquals(-maxV, computeDragEdgeScrollVelocity(-20f, 0f, 600f, 100f, maxV), 0.001f)
        assertEquals(maxV, computeDragEdgeScrollVelocity(650f, 0f, 600f, 100f, maxV), 0.001f)
    }

    @Test
    fun edgeVelocityHandlesNonPositiveAndOverlappingZonesSafely() {
        assertEquals(0f, computeDragEdgeScrollVelocity(50f, 0f, 600f, 0f, 420f), 0.001f)
        assertEquals(0f, computeDragEdgeScrollVelocity(50f, 0f, 600f, 100f, 0f), 0.001f)
        assertEquals(0f, computeDragEdgeScrollVelocity(50f, 600f, 600f, 100f, 420f), 0.001f)
        assertEquals(0f, computeDragEdgeScrollVelocity(Float.NaN, 0f, 600f, 100f, 420f), 0.001f)

        // 矮视口 0..100，热区 80 发生重叠：上半区向上、下半区向下，不出现方向串扰
        val up = computeDragEdgeScrollVelocity(10f, 0f, 100f, 80f, 420f)
        val down = computeDragEdgeScrollVelocity(90f, 0f, 100f, 80f, 420f)
        assertTrue(up < 0f)
        assertTrue(down > 0f)
    }

    @Test
    fun frameDeltaIsRefreshRateIndependentAndClampsStutters() {
        val v = 420f
        val d60 = dragEdgeFrameDelta(v, 16_666_667L)
        val d120 = dragEdgeFrameDelta(v, 8_333_333L)
        assertEquals(d60, d120 * 2f, 0.01f)
        // 一秒累计滚动距离（60 帧 vs 120 帧）应基本一致
        var sum60 = 0f
        repeat(60) { sum60 += dragEdgeFrameDelta(v, 16_666_667L) }
        var sum120 = 0f
        repeat(120) { sum120 += dragEdgeFrameDelta(v, 8_333_333L) }
        assertEquals(sum60, sum120, 0.05f)
        assertEquals(v, sum60, 0.5f)

        assertEquals(0f, dragEdgeFrameDelta(v, 0L), 0.001f)
        assertEquals(0f, dragEdgeFrameDelta(v, -100L), 0.001f)
        assertEquals(0f, dragEdgeFrameDelta(0f, 16_666_667L), 0.001f)
        // 1 秒卡顿只按 64ms 补位移，不瞬间跳整秒距离
        assertEquals(v * 0.064f, dragEdgeFrameDelta(v, 1_000_000_000L), 0.01f)
    }
}
