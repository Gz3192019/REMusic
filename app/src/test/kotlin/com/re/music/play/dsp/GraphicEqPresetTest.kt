package com.re.music.play.dsp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GraphicEqPresetTest {

    @Test
    fun everyNonCustomPresetHasTenFiniteGainsWithinRange() {
        assertEquals(10, DSP_BANDS.size)
        assertEquals(8, GraphicEqPreset.entries.size)
        for (preset in GraphicEqPreset.entries) {
            val gains = preset.presetGains
            if (preset == GraphicEqPreset.CUSTOM) {
                assertTrue(gains == null)
                continue
            }
            requireNotNull(gains)
            assertEquals("$preset size", 10, gains.size)
            for (g in gains) {
                assertTrue("$preset gain $g out of range", g in GRAPHIC_EQ_MIN_DB..GRAPHIC_EQ_MAX_DB)
                assertEquals("$preset gain $g not on 0.5dB step", 0.0, ((g * 2f) % 1f).toDouble(), 1e-4)
            }
        }
    }

    @Test
    fun snapClampsRangeAndAlignsHalfDbWithoutNegativeZero() {
        assertEquals(6f, snapGraphicEqGain(99f), 1e-5f)
        assertEquals(-6f, snapGraphicEqGain(-42f), 1e-5f)
        assertEquals(3.5f, snapGraphicEqGain(3.4f), 1e-5f)
        assertEquals(3.5f, snapGraphicEqGain(3.26f), 1e-5f)
        assertEquals(0f, snapGraphicEqGain(-0.1f), 1e-5f)
        assertEquals(0, java.lang.Float.floatToRawIntBits(snapGraphicEqGain(-0.1f)))
        assertEquals(0f, snapGraphicEqGain(Float.NaN), 1e-5f)
    }

    @Test
    fun presetMatchingRecognizesExactPresetsAndFallsBackToCustom() {
        for (preset in GraphicEqPreset.entries) {
            val gains = preset.presetGains ?: List(10) { 0f }
            val expected = if (preset == GraphicEqPreset.CUSTOM) GraphicEqPreset.CUSTOM else preset
            assertEquals(expected, matchGraphicEqPreset(gains))
        }
        val perturbed = GraphicEqPreset.ROCK.presetGains!!.toMutableList()
        perturbed[3] = perturbed[3] + 0.5f
        assertEquals(GraphicEqPreset.CUSTOM, matchGraphicEqPreset(perturbed))
        // 手动调回与某预设完全一致时重新识别为该预设
        assertEquals(GraphicEqPreset.POP, matchGraphicEqPreset(GraphicEqPreset.POP.presetGains!!))
    }

    @Test
    fun compactFrequencyLabelsAreShortAndReadable() {
        val expected = listOf("31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")
        val actual = DSP_BANDS.map { graphicFreqShortLabel(it) }
        assertEquals(expected, actual)
        // 最短窄屏（列宽约 26dp）下每格标签都不超过 4 字符
        for (label in actual) assertTrue(label.length <= 4)
    }

    @Test
    fun gainAndFullFrequencyLabelsAreCleanAndLocaleStable() {
        assertEquals("0", graphicGainLabel(0f))
        assertEquals("0", graphicGainLabel(-0.0f))
        assertEquals("+3.5", graphicGainLabel(3.5f))
        assertEquals("-2", graphicGainLabel(-2f))
        assertEquals("+6", graphicGainLabel(6f))
        assertEquals("31 Hz", graphicFreqFullLabel(31f))
        assertEquals("1 kHz", graphicFreqFullLabel(1000f))
        assertEquals("16 kHz", graphicFreqFullLabel(16000f))
    }

    @Test
    fun snapshotRoundTripPreservesGraphicGainsAndCustomStyleId() {
        val backupEnabled = SoundProfile.enabled
        val backupStyle = SoundProfile.styleId
        val backupSnapshot = SoundProfile.snapshot()
        try {
            val target = GraphicEqPreset.ROCK.presetGains!!
            SoundProfile.setGraphicGains(target, smooth = false)
            assertEquals(SoundProfile.CUSTOM_ID, SoundProfile.styleId)
            assertTrue(SoundProfile.enabled)
            val restoredOk = SoundProfile.restoreTuning(SoundProfile.snapshot())
            assertTrue(restoredOk)
            assertTrue(SoundProfile.enabled)
            assertEquals(SoundProfile.CUSTOM_ID, SoundProfile.styleId)
            target.forEachIndexed { i, v ->
                assertEquals(v, SoundProfile.gains[i], 1e-4f)
            }
        } finally {
            SoundProfile.restoreTuning(backupSnapshot)
            if (backupStyle != SoundProfile.CUSTOM_ID) SoundProfile.restore(backupStyle)
            if (!backupEnabled) SoundProfile.disable()
        }
    }
}
