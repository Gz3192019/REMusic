package com.re.music.ui

import com.re.music.ui.design.accumulateTopBarScroll
import org.junit.Assert.assertEquals
import org.junit.Test

/** 二级页顶栏折叠回归：页面滚深后必须保留真实偏移，回滚不能立刻触发标题展开。 */
class TopBarScrollRegressionTest {
    @Test
    fun deepScrollKeepsFullOffsetInsteadOfClampingToRamp() {
        var offset = 0f
        // 向上滑动（内容向上走，consumed.y < 0），累计 200px，远超 32px 的 ramp。
        repeat(10) { offset = accumulateTopBarScroll(offset, -20f) }
        assertEquals(200f, offset, 0.001f)
    }

    @Test
    fun scrollingBackDownStartsFromRealDepth() {
        var offset = 200f
        // 回滚 40px 后仍在页面深处（160px），顶栏折叠进度应保持满值。
        repeat(2) { offset = accumulateTopBarScroll(offset, 20f) }
        assertEquals(160f, offset, 0.001f)
    }

    @Test
    fun offsetStopsAtTop() {
        var offset = 60f
        offset = accumulateTopBarScroll(offset, 100f)
        assertEquals(0f, offset, 0.001f)
    }
}