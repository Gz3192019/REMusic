package com.re.music.feature.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackSwipeModelTest {
    @Test
    fun verticalDominance_requiresTouchSlopAndVerticalLead() {
        val slop = 24f
        assertFalse("未过 touchSlop 不锁定", isVerticalSwipeDominant(0f, 18f, slop))
        assertFalse("水平占优交给 pager 看歌词", isVerticalSwipeDominant(40f, 35f, slop))
        assertFalse("斜 45 度相等不抢水平手势", isVerticalSwipeDominant(30f, 30f, slop))
        assertTrue("纵向明显占优锁定切歌", isVerticalSwipeDominant(12f, 50f, slop))
        assertTrue("向上纵向滑动同样成立", isVerticalSwipeDominant(8f, -60f, slop))
    }

    @Test
    fun resolveAction_mapsUpSwipeToNextAndDownSwipeToPrevious() {
        assertEquals(SWIPE_SONG_NEXT, resolveVerticalSwipeSongAction(-80f, 64f, hasNext = true, hasPrevious = true))
        assertEquals(SWIPE_SONG_PREVIOUS, resolveVerticalSwipeSongAction(80f, 64f, hasNext = true, hasPrevious = true))
        assertEquals(SWIPE_SONG_NONE, resolveVerticalSwipeSongAction(30f, 64f, hasNext = true, hasPrevious = true))
    }

    @Test
    fun resolveAction_respectsQueueBoundaries() {
        assertEquals("队列末尾上滑不触发下一首", SWIPE_SONG_NONE, resolveVerticalSwipeSongAction(-100f, 64f, hasNext = false, hasPrevious = true))
        assertEquals("队列开头下滑不触发上一首", SWIPE_SONG_NONE, resolveVerticalSwipeSongAction(100f, 64f, hasNext = true, hasPrevious = false))
    }
}
