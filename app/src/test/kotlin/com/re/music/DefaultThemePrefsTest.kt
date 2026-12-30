package com.re.music

import com.re.music.ui.ThemePrefs
import com.re.music.ui.design.Accent
import com.re.music.ui.design.AccentPresets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** v1.0.148 默认主题一键恢复与配色来源状态回归（纯 JVM，store 未初始化时不落盘）。 */
class DefaultThemePrefsTest {

    @Test
    fun `默认主题判定只认亮色加固定色板澎湃蓝加零染色`() {
        try {
            ThemePrefs.resetToDefaultTheme()
            assertTrue(ThemePrefs.isDefaultThemeColor())
            assertEquals(1, ThemePrefs.modeValue)
            assertEquals(0, ThemePrefs.sourceValue)
            assertEquals(AccentPresets.DEFAULT_ID, ThemePrefs.presetIdValue)
            assertEquals(0f, ThemePrefs.tintValue, 0.0001f)

            ThemePrefs.setTint(0.2f)
            assertFalse(ThemePrefs.isDefaultThemeColor())

            ThemePrefs.resetToDefaultTheme()
            ThemePrefs.setSource(4)
            assertFalse(ThemePrefs.isDefaultThemeColor())

            ThemePrefs.resetToDefaultTheme()
            ThemePrefs.setMode(2)
            assertFalse(ThemePrefs.isDefaultThemeColor())
        } finally {
            ThemePrefs.setMode(0)
            ThemePrefs.setSource(0)
            ThemePrefs.setTint(0f)
        }
    }

    @Test
    fun `恢复默认主题后种子色回到澎湃蓝`() {
        try {
            ThemePrefs.setCustomSeed(0xFFFF0000.toInt())
            assertEquals(4, ThemePrefs.sourceValue)
            assertFalse(ThemePrefs.isDefaultThemeColor())

            ThemePrefs.resetToDefaultTheme()
            assertEquals(Accent.BRAND_SEED, ThemePrefs.seedColor())
        } finally {
            ThemePrefs.setMode(0)
            ThemePrefs.setSource(0)
            ThemePrefs.setTint(0f)
        }
    }
}
