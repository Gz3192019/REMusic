package com.re.music.ui

import com.re.music.ui.design.GlassMath
import org.junit.Assert.assertEquals
import org.junit.Test

class GlassMathTest {

    @Test
    fun defaultBlurKeepsBaseRadius() {
        assertEquals(1f, GlassMath.blurScale(GlassMath.DEFAULT_BLUR), 0.0001f)
        assertEquals(25f, GlassMath.blurOf(25f, GlassMath.DEFAULT_BLUR), 0.0001f)
        assertEquals(80f, GlassMath.blurOf(80f, GlassMath.DEFAULT_BLUR), 0.0001f)
        assertEquals(28f, GlassMath.blurOf(28f, GlassMath.DEFAULT_BLUR), 0.0001f)
    }

    @Test
    fun blurScalesProportionallyAndClamps() {
        assertEquals(0f, GlassMath.blurOf(80f, 0f), 0.0001f)
        assertEquals(56f, GlassMath.blurOf(80f, 17.5f), 0.0001f)
        assertEquals(100f, GlassMath.blurOf(80f, 40f), 0.0001f)
        assertEquals(40f, GlassMath.blurOf(25f, 40f), 0.0001f)
        // 超出范围先夹紧再缩放
        assertEquals(40f, GlassMath.blurOf(25f, 999f), 0.0001f)
        assertEquals(0f, GlassMath.blurOf(25f, -5f), 0.0001f)
    }

    @Test
    fun defaultOpacityKeepsBaseAlpha() {
        assertEquals(0.44f, GlassMath.fillAlpha(0.44f, GlassMath.DEFAULT_OPACITY), 0.0001f)
        assertEquals(0.3f, GlassMath.fillAlpha(0.3f, GlassMath.DEFAULT_OPACITY), 0.0001f)
        assertEquals(0.92f, GlassMath.fillAlpha(0.92f, GlassMath.DEFAULT_OPACITY), 0.0001f)
    }

    @Test
    fun opacityExtremesAreSolidAndClear() {
        assertEquals(1f, GlassMath.fillAlpha(0.44f, 1f), 0.0001f)
        assertEquals(1f, GlassMath.fillAlpha(0.08f, 1f), 0.0001f)
        assertEquals(0f, GlassMath.fillAlpha(0.44f, 0f), 0.0001f)
        // 半程线性：0.44 缩到 0 的一半
        assertEquals(0.22f, GlassMath.fillAlpha(0.44f, 0.22f), 0.0001f)
    }

    @Test
    fun transparencyIsInverseOfOpacity() {
        assertEquals(0.56f, GlassMath.transparencyOf(0.44f), 0.0001f)
        assertEquals(0f, GlassMath.transparencyOf(1f), 0.0001f)
        assertEquals(1f, GlassMath.transparencyOf(0f), 0.0001f)
        for (t in listOf(0f, 0.25f, 0.56f, 1f)) {
            assertEquals(t, GlassMath.transparencyOf(GlassMath.opacityOf(t)), 0.0001f)
        }
    }

    @Test
    fun collapseFractionClampsAndHandlesZeroHeight() {
        assertEquals(0f, GlassMath.collapseFraction(0, 120), 0.0001f)
        assertEquals(0.5f, GlassMath.collapseFraction(60, 120), 0.0001f)
        assertEquals(1f, GlassMath.collapseFraction(200, 120), 0.0001f)
        assertEquals(0f, GlassMath.collapseFraction(60, 0), 0.0001f)
        assertEquals(0f, GlassMath.collapseFraction(60, -10), 0.0001f)
    }
}
