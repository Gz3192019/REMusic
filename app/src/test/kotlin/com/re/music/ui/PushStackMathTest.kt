package com.re.music.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PushStackMathTest {

    private fun trackPage(id: Long) = PushRoute.TrackPage(
        com.re.music.data.Track(
            id = id,
            title = "歌$id",
            artist = "歌手",
            album = "专辑",
            durationMs = 180_000L,
            format = "mp3",
        ),
    )

    @Test
    fun reopenSameUnderPage_restoresWithoutAddingStack() {
        val pageA = PushRoute.Folders
        val oldTop = trackPage(1L)
        val out = PushStackMath.resolveOpenDuringClose(
            route = pageA,
            current = oldTop,
            backStack = listOf(PushRoute.Settings),
            under = pageA,
        )
        assertEquals(pageA, out.current)
        assertEquals(listOf(PushRoute.Settings), out.backStack)
        assertNull(out.under)
        assertTrue(out.visible)
        assertTrue(out.snapToTop)
    }

    @Test
    fun reopenDifferentPage_putsUnderBackOnStackAndDropsClosingOldTop() {
        val folderPage = PushRoute.Folders
        val oldTrack = trackPage(1L)
        val newTrack = trackPage(2L)
        val out = PushStackMath.resolveOpenDuringClose(
            route = newTrack,
            current = oldTrack,
            backStack = listOf(PushRoute.Settings),
            under = folderPage,
        )
        assertEquals(newTrack, out.current)
        // under 原本已被 closePush 弹出；恢复回栈顶作为新页的返回落点，且旧 TrackPage 绝不重复入栈
        assertEquals(listOf(PushRoute.Settings, folderPage), out.backStack)
        assertNull(out.under)
        assertTrue(out.visible)
    }

    @Test
    fun reopenWhenUnderIsNull_doesNotTouchBackStack() {
        val newPage = PushRoute.Settings
        val out = PushStackMath.resolveOpenDuringClose(
            route = newPage,
            current = trackPage(9L),
            backStack = emptyList(),
            under = null,
        )
        assertEquals(newPage, out.current)
        assertTrue(out.backStack.isEmpty())
        assertNull(out.under)
        assertTrue(out.visible)
        assertTrue(out.snapToTop)
    }

    @Test
    fun repeatedInterruptDoesNotGrowStack() {
        val base = trackPage(10L)
        val s1 = PushStackMath.resolveOpenDuringClose(
            route = base,
            current = trackPage(11L),
            backStack = listOf(PushRoute.Folders),
            under = null,
        )
        // 模拟紧接着又对同一个栈再次打断打开同一页（now under=null, backStack 未膨胀）
        val s2 = PushStackMath.resolveOpenDuringClose(
            route = base,
            current = s1.current!!,
            backStack = s1.backStack,
            under = s1.under,
        )
        assertEquals(listOf(PushRoute.Folders), s2.backStack)
        assertEquals(base, s2.current)
    }

    @Test
    fun reopenUnderEqualsRouteWithNonEmptyStack_keepsStackUntouched() {
        val restore = PushRoute.MyPlaylists(tab = 1)
        val out = PushStackMath.resolveOpenDuringClose(
            route = restore,
            current = PushRoute.Search,
            backStack = listOf(PushRoute.Folders, PushRoute.Settings),
            under = restore,
        )
        assertEquals(listOf(PushRoute.Folders, PushRoute.Settings), out.backStack)
        assertEquals(restore, out.current)
        assertNull(out.under)
    }
}
