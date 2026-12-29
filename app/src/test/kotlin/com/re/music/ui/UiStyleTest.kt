package com.re.music.ui

import com.re.music.ui.design.GlassMath
import com.re.music.ui.design.GlassPrefs
import com.re.music.ui.design.UiStylePrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UiStyleTest {

    @Test
    fun `unified ui is always miuix`() {
        assertTrue(UiStylePrefs.isMiuix())
        assertFalse(UiStylePrefs.isMelox())
    }

    @Test
    fun `card glass follows global switch and card toggle`() {
        val oldEnabled = GlassPrefs.enabledValue
        val oldCards = GlassPrefs.cardGlassValue
        try {
            GlassPrefs.setCardGlass(true)
            GlassPrefs.setEnabled(true)
            assertTrue(UiStylePrefs.glassActive())
            GlassPrefs.setEnabled(false)
            assertFalse(UiStylePrefs.glassActive())
            GlassPrefs.setEnabled(true)
            GlassPrefs.setCardGlass(false)
            assertFalse(UiStylePrefs.glassActive())
        } finally {
            GlassPrefs.setEnabled(oldEnabled)
            GlassPrefs.setCardGlass(oldCards)
        }
    }

    @Test
    fun `nav bar presets clamp and stay independent`() {
        val oldStyle = GlassPrefs.navBarStyleValue
        val oldHeight = GlassPrefs.navLensHeightValue
        val oldBlur = GlassPrefs.navFrostBlurValue
        try {
            GlassPrefs.setNavBarStyle(GlassMath.NAV_FROSTED)
            assertEquals(GlassMath.NAV_FROSTED, GlassPrefs.navBarStyleValue)
            assertFalse(GlassPrefs.liquidLensNavValue)
            GlassPrefs.setNavBarStyle(99)
            assertEquals(GlassMath.NAV_SOLID, GlassPrefs.navBarStyleValue)
            GlassPrefs.setLensHeight(999f)
            assertEquals(GlassMath.MAX_NAV_LENS_HEIGHT, GlassPrefs.navLensHeightValue)
            GlassPrefs.setFrostBlur(-5f)
            assertEquals(0f, GlassPrefs.navFrostBlurValue)
            // 切回液态预设后折射高度仍保留
            GlassPrefs.setNavBarStyle(GlassMath.NAV_LIQUID)
            assertEquals(GlassMath.MAX_NAV_LENS_HEIGHT, GlassPrefs.navLensHeightValue)
        } finally {
            GlassPrefs.setNavBarStyle(oldStyle)
            GlassPrefs.setLensHeight(oldHeight)
            GlassPrefs.setFrostBlur(oldBlur)
        }
    }
}