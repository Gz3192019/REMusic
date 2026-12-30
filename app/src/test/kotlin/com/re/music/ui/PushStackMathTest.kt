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

    @Test
    fun nonTopTrackPage_ignoresChildBackGestureProgress() {
        // 音效详情页侧滑返回时，底层播放页（isTop = false）不能跟着缩回胶囊，否则露出主页
        val underBase = PushStackMath.playerRevealBase(
            isTop = false,
            gestureProgress = 0.7f,
            sheetDragging = true,
            sheetFollow = 0.3f,
            sheetProgress = 1f,
        )
        assertEquals(1f, underBase, 0.0001f)
        // 顶层播放页自身侧滑返回时仍正常跟手缩回胶囊
        val topBase = PushStackMath.playerRevealBase(
            isTop = true,
            gestureProgress = 0.25f,
            sheetDragging = false,
            sheetFollow = 0f,
            sheetProgress = 1f,
        )
        assertEquals(0.75f, topBase, 0.0001f)
        // 无手势时统一取 sheetProgress
        assertEquals(
            0.4f,
            PushStackMath.playerRevealBase(
                isTop = true,
                gestureProgress = -1f,
                sheetDragging = false,
                sheetFollow = 0f,
                sheetProgress = 0.4f,
            ),
            0.0001f,
        )
    }

    @Test
    fun drawerDetailReturn_goesStraightToSourceTrackPageWithoutDuplicatingStack() {
        val player = trackPage(42L)
        val beforeStack = listOf(PushRoute.Settings, player)
        val detail = PushRoute.SoundDetail("eq")
        val plan = PushStackMath.resolveDrawerDetailReturn(current = detail, backStack = beforeStack)
        requireNotNull(plan)
        assertEquals(player, plan.target)
        assertEquals(player, plan.under)
        assertEquals(listOf(PushRoute.Settings), plan.remainingBackStack)
        // 落位：under 提升为 pushRoute、pushStack 用 remainingBackStack —— 栈里不再残留同一 TrackPage
        val landedStack = (plan.remainingBackStack + plan.under).distinct()
        assertEquals(1, landedStack.count { it is PushRoute.TrackPage })
        org.junit.Assert.assertFalse(plan.remainingBackStack.contains(player))
    }

    @Test
    fun drawerDetailReturn_rejectsNonDrawerStackOrNonDetailTop() {
        // 从设置→音效中心进入的详情页：栈顶是 SoundEffects，不是 TrackPage，不适用抽屉直达
        assertNull(
            PushStackMath.resolveDrawerDetailReturn(
                current = PushRoute.SoundDetail("eq"),
                backStack = listOf(PushRoute.SoundEffects),
            ),
        )
        // 当前顶层已经不是详情页时返回 null
        assertNull(
            PushStackMath.resolveDrawerDetailReturn(
                current = trackPage(1L),
                backStack = listOf(trackPage(1L)),
            ),
        )
    }

    @Test
    fun isDrawerDetailActive_requiresAllThreeFlags() {
        val detail = PushRoute.SoundDetail("eq")
        assertTrue(PushStackMath.isDrawerDetailActive(fromDrawer = true, current = detail, sheetOpen = true))
        org.junit.Assert.assertFalse(
            PushStackMath.isDrawerDetailActive(fromDrawer = false, current = detail, sheetOpen = true),
        )
        org.junit.Assert.assertFalse(
            PushStackMath.isDrawerDetailActive(fromDrawer = true, current = detail, sheetOpen = false),
        )
        org.junit.Assert.assertFalse(
            PushStackMath.isDrawerDetailActive(fromDrawer = true, current = PushRoute.SoundEffects, sheetOpen = true),
        )
    }
}
