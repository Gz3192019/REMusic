package com.re.music.ui.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerCoverMorphTest {

    private val mini = MorphRect(24f, 1400f, 74f, 1450f)
    private val target = MorphRect(32f, 220f, 328f, 516f)

    @Test
    fun flightWindowExcludesBothEndpointsAndMissingData() {
        assertFalse(shouldDrawPlayerCoverMorph(0f, mini, target, true))
        assertFalse(shouldDrawPlayerCoverMorph(1f, mini, target, true))
        assertFalse(shouldDrawPlayerCoverMorph(-0.1f, mini, target, true))
        assertTrue(shouldDrawPlayerCoverMorph(0.5f, mini, target, true))
        assertFalse(shouldDrawPlayerCoverMorph(0.5f, null, target, true))
        assertFalse(shouldDrawPlayerCoverMorph(0.5f, mini, MorphRect(0f, 0f, 0f, 0f), true))
        assertFalse(shouldDrawPlayerCoverMorph(0.5f, mini, target, hasArt = false))
    }

    @Test
    fun frameHitsExactEndpointsAndLiquidLagsHorizontally() {
        assertEquals(mini.left, playerCoverMorphFrame(mini, target, 0f).left, 0.01f)
        assertEquals(mini.top, playerCoverMorphFrame(mini, target, 0f).top, 0.01f)
        assertEquals(target.right, playerCoverMorphFrame(mini, target, 1f).right, 0.01f)
        assertEquals(target.bottom, playerCoverMorphFrame(mini, target, 1f).bottom, 0.01f)

        // 中段横向展开稍滞后于纵向上升：半高处宽度仍窄于纯线性中点，但高度差已过一半
        val mid = playerCoverMorphFrame(mini, target, 0.5f)
        val midLinearWidth = (mini.width + target.width) / 2f
        assertTrue(mid.width < midLinearWidth)
        assertTrue(mid.top < (mini.top + target.top) / 2f + 1f)
        // 任何进度下矩形宽正高正
        for (i in 1..19) {
            val r = playerCoverMorphFrame(mini, target, i / 20f)
            assertTrue(r.width > 0f && r.height > 0f)
        }
    }

    @Test
    fun cornerRadiusInterpolatesFromCircleToTarget() {
        assertEquals(25f, playerCoverMorphRadius(50f, 50f, 0f), 0.01f)
        assertEquals(25f, playerCoverMorphRadius(50f, 25f, 0f), 0.01f)
        assertEquals(12f, playerCoverMorphRadius(50f, 12f, 1f), 0.01f)
        assertTrue(playerCoverMorphRadius(50f, 12f, 0.5f) in 12f..25f)
    }

    @Test
    fun cropAndFitSamplingMatchContentScale() {
        // 2:1 横图进正方形，Crop 取中间正方形
        val (srcCrop, dstCrop) = playerCoverMorphSample(
            200, 100, MorphRect(10f, 20f, 110f, 120f), crop = true,
        )
        assertEquals(50f, srcCrop.left, 0.01f)
        assertEquals(100f, srcCrop.width, 0.01f)
        assertEquals(10f, dstCrop.left, 0.01f)
        assertEquals(100f, dstCrop.width, 0.01f)

        // Fit 在正方形内上下留白居中
        val (srcFit, dstFit) = playerCoverMorphSample(
            200, 100, MorphRect(10f, 20f, 110f, 120f), crop = false,
        )
        assertEquals(200f, srcFit.width, 0.01f)
        assertEquals(100f, dstFit.width, 0.01f)
        assertEquals(50f, dstFit.height, 0.01f)
        assertEquals(45f, dstFit.top, 0.01f)
    }
}
