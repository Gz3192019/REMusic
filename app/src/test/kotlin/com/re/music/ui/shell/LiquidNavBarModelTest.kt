package com.re.music.ui.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiquidNavBarModelTest {

    @Test
    fun switchOffDisablesLensEvenWithBackdrop() {
        val spec = resolveLiquidNavBarSpec(
            switchOn = false,
            glassEnabled = true,
            hasBackdrop = true,
            runtimeShaderSupported = true,
        )
        assertFalse(spec.lensActive)
        assertFalse(spec.indicatorDroplet)
        assertEquals(NAV_BAR_FROSTED_BLUR_DP, spec.barBlurDp, 1e-5f)
        assertEquals(0f, spec.barRefractionAmountDp, 1e-5f)
    }

    @Test
    fun glassOffOrMissingBackdropFallsBack() {
        assertFalse(resolveLiquidNavBarSpec(true, false, true, true).lensActive)
        assertFalse(resolveLiquidNavBarSpec(true, true, false, true).lensActive)
    }

    @Test
    fun unsupportedShaderFallsBack() {
        assertFalse(resolveLiquidNavBarSpec(true, true, true, false).lensActive)
    }

    @Test
    fun allPrerequisitesEnableDropletLens() {
        val spec = resolveLiquidNavBarSpec(true, true, true, true)
        assertTrue(spec.lensActive)
        assertTrue(spec.indicatorDroplet)
        assertTrue(spec.barBlurDp < NAV_BAR_FROSTED_BLUR_DP)
        assertTrue(spec.barRefractionAmountDp > 0f)
        assertTrue(spec.barChromaticAberration > 0f)
    }

    @Test
    fun dropletPressStrengthensLensAndThinsTint() {
        val rest = lensDropletFrame(0f, 0f)
        val mid = lensDropletFrame(0.5f, 0f)
        val pressed = lensDropletFrame(1f, 0f)
        assertTrue(rest.refractionHeightDp < mid.refractionHeightDp && mid.refractionHeightDp < pressed.refractionHeightDp)
        assertTrue(rest.refractionAmountDp < mid.refractionAmountDp && mid.refractionAmountDp < pressed.refractionAmountDp)
        assertTrue(rest.chromaticAberration < pressed.chromaticAberration)
        assertTrue(rest.tintAlpha > mid.tintAlpha && mid.tintAlpha > pressed.tintAlpha)
        assertEquals(1f, pressed.scaleX, 1e-5f)
        assertEquals(1f, pressed.scaleY, 1e-5f)
        // 越界输入被夹紧
        assertEquals(rest, lensDropletFrame(-1f, 0f))
        assertEquals(pressed, lensDropletFrame(5f, 0f))
    }

    @Test
    fun dropletVelocityStretchIsSymmetricAndCapped() {
        val vPos = lensDropletFrame(0.5f, 1400f)
        val vNeg = lensDropletFrame(0.5f, -1400f)
        assertEquals(vPos, vNeg)
        assertTrue(vPos.scaleX > 1f && vPos.scaleY < 1f)
        val huge = lensDropletFrame(0.5f, 1_000_000f)
        assertEquals(1.20f, huge.scaleX, 1e-5f)
        assertEquals(0.88f, huge.scaleY, 1e-5f)
        assertTrue(lensDropletFrame(0.5f, -1_000_000f).scaleY >= 0.78f)
    }

    @Test
    fun roundedRectSdfSignAndBoundary() {
        // 胶囊 100x40，半径 20
        assertEquals(-20f, roundedRectSdf(0f, 0f, 50f, 20f, 20f), 1e-4f)
        assertEquals(0f, roundedRectSdf(50f, 0f, 50f, 20f, 20f), 1e-4f)
        assertEquals(10f, roundedRectSdf(60f, 0f, 50f, 20f, 20f), 1e-4f)
        // 斜角点超出半径时 SDF 为正
        assertTrue(roundedRectSdf(50f, 20f, 50f, 20f, 20f) > 0f)
    }
}
