package com.re.music.ui

import com.re.music.ui.design.UiStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UiStyleTest {

    @Test
    fun `glass only active in melox style with global switch on`() {
        assertTrue(UiStyle.glassActive(glassEnabled = true, style = UiStyle.MELOX))
        assertFalse(UiStyle.glassActive(glassEnabled = false, style = UiStyle.MELOX))
        assertFalse(UiStyle.glassActive(glassEnabled = true, style = UiStyle.MIUIX))
        assertFalse(UiStyle.glassActive(glassEnabled = false, style = UiStyle.MIUIX))
    }

    @Test
    fun `style labels are user facing`() {
        assertEquals("Miuix 原生", UiStyle.label(UiStyle.MIUIX))
        assertEquals("Melox 玻璃", UiStyle.label(UiStyle.MELOX))
    }

    @Test
    fun `summaries describe both styles`() {
        assertTrue(UiStyle.summary(UiStyle.MIUIX).contains("Miuix 官方色板"))
        assertTrue(UiStyle.summary(UiStyle.MELOX).contains("玻璃材质"))
    }
}
