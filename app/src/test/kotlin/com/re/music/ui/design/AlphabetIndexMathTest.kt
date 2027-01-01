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
}
