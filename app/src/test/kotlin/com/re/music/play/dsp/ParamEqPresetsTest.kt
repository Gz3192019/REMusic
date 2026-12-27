package com.re.music.play.dsp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ParamEqPresetsTest {

    @Test
    fun `all built-in presets are valid and safe`() {
        assertTrue(ParamEqPresets.presets.size >= 6)
        assertEquals(ParamEqPresets.presets.map { it.id }.toSet().size, ParamEqPresets.presets.size)
        for (preset in ParamEqPresets.presets) {
            val base = ParametricEqConfig(enabled = false, preampDb = 0f, bands = defaultParamEqBands())
            val applied = preset.applyTo(base)
            assertTrue(applied.enabled)
            assertEquals(preset.preampDb, applied.preampDb, 0.001f)
            assertEquals(preset.bands.size, applied.bands.size)
            assertTrue(applied.bands.size in 1..MAX_PARAM_BANDS)
            for (b in applied.bands) {
                assertEquals(b, b.sanitized())
                assertTrue(b.type.usesGain)
                assertTrue(b.freqHz in 20f..20_000f)
            }
            assertTrue(preset.preampDb <= 0f)
        }
    }
}
