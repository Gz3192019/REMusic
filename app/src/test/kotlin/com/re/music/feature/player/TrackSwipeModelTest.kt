package com.re.music.feature.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackSwipeModelTest {
    @Test
    fun verticalDominance_requiresTouchSlopAndSteepAngle() {
        val slop = 24f
        // 未过 touchSlop * 1.5（36px）不锁定
        assertFalse("未过放大 touchSlop 不锁定", isVerticalSwipeDominant(0f, 34f, slop))
        assertFalse("纵向刚过 touchSlop 但倍数不足", isVerticalSwipeDominant(10f, 34f, slop))
        assertFalse("水平占优交给 pager 看歌词", isVerticalSwipeDominant(40f, 35f, slop))
        assertFalse("斜 45 度不锁垂直", isVerticalSwipeDominant(30f, 30f, slop))
        // 比例阈值 1.5 倍：dy=100 时 dx=75（1.33 倍）仍太斜，dx=60（1.67 倍）锁定
        assertFalse("横向占比偏高仍视为斜滑", isVerticalSwipeDominant(75f, 100f, slop))
        assertTrue("纵向达到横向 1.5 倍以上锁定", isVerticalSwipeDominant(60f, 100f, slop))
        assertTrue("向上纵向滑动同样成立", isVerticalSwipeDominant(10f, -120f, slop))
    }

    @Test
    fun resolveAction_mapsUpSwipeToNextAndDownSwipeToPrevious() {
        val threshold = 96f * 3f // 96dp 在 3x 密度屏上约 288px
        assertEquals(SWIPE_SONG_NONE, resolveVerticalSwipeSongAction(-threshold + 10f, threshold, true, true))
        assertEquals(SWIPE_SONG_NEXT, resolveVerticalSwipeSongAction(-threshold - 10f, threshold, true, true))
        assertEquals(SWIPE_SONG_PREVIOUS, resolveVerticalSwipeSongAction(threshold + 10f, threshold, true, true))
        assertEquals(SWIPE_SONG_NONE, resolveVerticalSwipeSongAction(40f, threshold, true, true))
    }

    @Test
    fun resolveAction_respectsQueueBoundaries() {
        assertEquals("队列末尾上滑不触发下一首", SWIPE_SONG_NONE, resolveVerticalSwipeSongAction(-400f, 280f, hasNext = false, hasPrevious = true))
        assertEquals("队列开头下滑不触发上一首", SWIPE_SONG_NONE, resolveVerticalSwipeSongAction(400f, 280f, hasNext = true, hasPrevious = false))
    }
}
