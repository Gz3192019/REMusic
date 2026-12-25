package com.re.music.feature.library

import com.re.music.feature.player.PlayerFormKind
import com.re.music.feature.player.immersiveSmoothstep
import com.re.music.feature.player.resolvePlayerForm
import com.re.music.feature.player.rightFeatherStops
import com.re.music.feature.player.verticalFeatherStops
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerFormModelTest {

    @Test
    fun kindResolutionCoversLandscapeTabletCompactAndMultiWindow() {
        assertEquals(PlayerFormKind.PORTRAIT, resolvePlayerForm(400, 800, false, false).kind)
        assertEquals(PlayerFormKind.PHONE_LANDSCAPE, resolvePlayerForm(800, 390, false, false).kind)
        assertEquals(PlayerFormKind.TABLET_SPLIT, resolvePlayerForm(960, 540, false, false).kind)
        assertEquals(PlayerFormKind.COMPACT_WINDOW, resolvePlayerForm(380, 560, false, false).kind)
        assertEquals(PlayerFormKind.COMPACT_WINDOW, resolvePlayerForm(390, 780, false, true).kind)
        // 小窗判定优先于手机横屏（紧凑多窗口不受宽高比干扰走紧凑单列）
        assertEquals(PlayerFormKind.COMPACT_WINDOW, resolvePlayerForm(520, 480, false, true).kind)
    }

    @Test
    fun immersiveAllowedOnlyInPortraitAndPhoneLandscapeAndDisablesFlip() {
        val portrait = resolvePlayerForm(400, 800, true, false)
        assertTrue(portrait.immersiveActive)
        assertFalse(portrait.immersiveLandscape)
        assertFalse(portrait.coverFlipEnabled)

        val land = resolvePlayerForm(800, 390, true, false)
        assertTrue(land.immersiveActive)
        assertTrue(land.immersiveLandscape)
        assertFalse(land.coverFlipEnabled)

        assertFalse(resolvePlayerForm(960, 540, true, false).immersiveActive)
        assertFalse(resolvePlayerForm(800, 1280, true, false).immersiveActive)
        assertFalse(resolvePlayerForm(380, 560, true, false).immersiveActive)
        assertFalse(resolvePlayerForm(400, 800, false, false).immersiveActive)
        assertTrue(resolvePlayerForm(400, 800, false, false).coverFlipEnabled)
    }

    @Test
    fun bottomBarHiddenOnlyInCompactWindow() {
        assertTrue(resolvePlayerForm(400, 800, false, false).showBottomIconBar)
        assertTrue(resolvePlayerForm(800, 390, false, false).showBottomIconBar)
        assertTrue(resolvePlayerForm(960, 540, false, false).showBottomIconBar)
        assertFalse(resolvePlayerForm(380, 560, false, false).showBottomIconBar)
        assertFalse(resolvePlayerForm(390, 780, false, true).showBottomIconBar)
    }

    @Test
    fun smoothstepEndpointsAndSymmetry() {
        assertEquals(0f, immersiveSmoothstep(-1f), 0.0001f)
        assertEquals(0f, immersiveSmoothstep(0f), 0.0001f)
        assertEquals(0.5f, immersiveSmoothstep(0.5f), 0.0001f)
        assertEquals(1f, immersiveSmoothstep(1f), 0.0001f)
        assertEquals(1f, immersiveSmoothstep(2f), 0.0001f)
        assertEquals(immersiveSmoothstep(0.25f), 1f - immersiveSmoothstep(0.75f), 0.0001f)
    }

    @Test
    fun verticalFeatherStopsMonotonicAndSymmetric() {
        val stops = verticalFeatherStops(0.14f)
        assertEquals(25, stops.size)
        assertEquals(0f, stops.first().first, 0.0001f)
        assertEquals(0f, stops.first().second, 0.0001f)
        assertEquals(1f, stops.last().first, 0.0001f)
        assertEquals(0f, stops.last().second, 0.0001f)
        for (i in 1 until stops.size) {
            assertTrue("位置需严格递增", stops[i].first > stops[i - 1].first)
        }
        // 首尾对称
        for (i in 0 until stops.size / 2) {
            assertEquals(stops[i].second, stops[stops.size - 1 - i].second, 0.001f)
        }
        assertEquals(2, verticalFeatherStops(0f).size)
        assertEquals(1f, verticalFeatherStops(0f).first().second, 0.0001f)
    }

    @Test
    fun rightFeatherStopsKeepSolidThenFadeOut() {
        val stops = rightFeatherStops(0.28f)
        assertEquals(0f, stops.first().first, 0.0001f)
        assertEquals(1f, stops.first().second, 0.0001f)
        assertEquals(1f, stops.last().first, 0.0001f)
        assertEquals(0f, stops.last().second, 0.0001f)
        for (i in 1 until stops.size) {
            assertTrue(stops[i].first > stops[i - 1].first)
            assertTrue(stops[i].second <= stops[i - 1].second + 0.0001f)
        }
        // 72% 处仍为实色
        val solidEnd = stops.first { it.first > 0.71f && it.first < 0.73f }
        assertEquals(1f, solidEnd.second, 0.001f)
    }
}
