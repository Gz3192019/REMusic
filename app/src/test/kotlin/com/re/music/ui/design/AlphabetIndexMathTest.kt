package com.re.music.ui.design

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AlphabetIndexMathTest {

    @Test
    fun preferredPitchNotExceededWhenSpaceIsPlenty() {
        // 27 格、可用高 500dp（density=2.75 -> 1375px），首选格高 41.25px
        val cell = AlphabetIndexMath.cellPitchPx(
            preferredCellPx = 41.25f,
            availableHeightPx = 1375f,
            count = 27,
        )
        assertEquals(41, cell)
        assertTrue(cell * 27 <= 1375f)
    }

    @Test
    fun compressedPitchNeverOverflowsAvailableHeight() {
        // 27 格挤在 280dp（density=2.75 -> 770px）里：770/27 = 28.518...，必须向下取整确保总高不溢出
        val cell = AlphabetIndexMath.cellPitchPx(
            preferredCellPx = 41.25f,
            availableHeightPx = 770f,
            count = 27,
        )
        assertTrue("cell=$cell must satisfy cell*27 <= 770", cell * 27 <= 770)
    }

    @Test
    fun tinyHeightStillReturnsPositivePitch() {
        assertEquals(1, AlphabetIndexMath.cellPitchPx(41.25f, 3f, 27))
        assertEquals(1, AlphabetIndexMath.cellPitchPx(41.25f, 0f, 27))
    }

    @Test
    fun indexAtMapsBoundariesPrecisely() {
        val cell = 41
        val count = 27
        assertEquals(0, AlphabetIndexMath.indexAt(0f, cell, count))
        assertEquals(0, AlphabetIndexMath.indexAt(cell - 1f, cell, count))
        assertEquals(1, AlphabetIndexMath.indexAt(cell.toFloat(), cell, count))
        // 第 0 项 (#) 与最后一项 (Z)
        assertEquals(26, AlphabetIndexMath.indexAt(cell * 26f, cell, count))
        assertEquals(26, AlphabetIndexMath.indexAt(cell * 27f - 1f, cell, count))
        // 手指滑出字母列上下边界时钳位到首尾项，不越界崩溃
        assertEquals(0, AlphabetIndexMath.indexAt(-100f, cell, count))
        assertEquals(26, AlphabetIndexMath.indexAt(cell * 27f + 500f, cell, count))
    }

    @Test
    fun indexAtHandlesEmptyInputSafely() {
        assertEquals(0, AlphabetIndexMath.indexAt(50f, 0, 0))
        assertEquals(0, AlphabetIndexMath.indexAt(50f, 0, 5))
    }

    @Test
    fun adaptivePitchStretchesToFillLargePhoneScreen() {
        // 大屏 650dp 可视高（density=3 -> 1950px），27 格均分 72.2px，超过基准 45px（15dp）但未达封顶 90px（30dp）：
        // 应自动拉伸到 72px 铺满可视区（总高 1944 <= 1950），不再只是 45px*27=1215px 半屏短条
        val cell = AlphabetIndexMath.cellPitchPx(
            preferredCellPx = 45f,
            availableHeightPx = 1950f,
            count = 27,
            maxCellPx = 90f,
        )
        assertEquals(72, cell)
        assertTrue(cell > 45)
        assertTrue(cell * 27 <= 1950)
    }

    @Test
    fun adaptivePitchCapsOnVeryTallTabletScreen() {
        // 超大平板高度 4000px，均分 148px 超过封顶 90px，必须封顶在 90px
        val cell = AlphabetIndexMath.cellPitchPx(
            preferredCellPx = 45f,
            availableHeightPx = 4000f,
            count = 27,
            maxCellPx = 90f,
        )
        assertEquals(90, cell)
        assertTrue(cell * 27 <= 4000f)
    }

    @Test
    fun adaptivePitchNeverOverflowsAcrossHeightsOrInfiniteBounds() {
        for (h in floatArrayOf(1f, 10f, 200f, 770f, 1375f, 1950f, 3000f)) {
            val cell = AlphabetIndexMath.cellPitchPx(45f, h, 27, 90f)
            assertTrue("cell=$cell must fit in h=$h", cell >= 1 && cell * 27 <= maxOf(h, 27f))
        }
        // 无界约束回退 1，不抛异常不溢出
        assertEquals(1, AlphabetIndexMath.cellPitchPx(45f, Float.POSITIVE_INFINITY, 27, 90f))
    }
}
