package com.re.music.play.dsp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ParametricEqExtendedTypeTest {

    @Test
    fun eightFilterTypesHaveUniqueKeysAndLabels() {
        assertEquals(8, ParamEqFilterType.entries.size)
        assertEquals(8, ParamEqFilterType.entries.map { it.jsonKey }.distinct().size)
        assertEquals(8, ParamEqFilterType.entries.map { it.shortLabel }.distinct().size)
        assertTrue(ParamEqFilterType.PEAK.usesGain)
        assertFalse(ParamEqFilterType.LOW_PASS.usesGain)
        assertEquals(ParamEqFilterType.LOW_PASS, ParamEqFilterType.fromJsonKey("low_pass"))
        assertEquals(ParamEqFilterType.LOW_PASS, ParamEqFilterType.fromJsonKey("lowpass"))
        assertEquals(ParamEqFilterType.LOW_PASS, ParamEqFilterType.fromJsonKey("LPF"))
        assertEquals(ParamEqFilterType.HIGH_PASS, ParamEqFilterType.fromJsonKey("hpf"))
        assertEquals(ParamEqFilterType.NOTCH, ParamEqFilterType.fromJsonKey("notch"))
        assertEquals(ParamEqFilterType.ALL_PASS, ParamEqFilterType.fromJsonKey("allpass"))
    }

    @Test
    fun lowPassAndHighPassCutoffWorkEvenAtZeroGain() {
        val lp = ParamEqBand(ParamEqFilterType.LOW_PASS, freqHz = 2_000f, gainDb = 0f, q = 0.707f)
        assertFalse("低通在 0dB 增益下也不应视为中性直通", lp.isNeutral)
        val lpC = designParametricBiquad(lp, 48_000)
        assertFalse(lpC.isIdentity)
        assertEquals(0.0, biquadMagnitudeDb(lpC, 300.0, 48_000), 1.0)
        assertTrue("15kHz 应被低通明显衰减", biquadMagnitudeDb(lpC, 15_000.0, 48_000) < -20.0)
        // 增益字段对低通系数完全无影响
        assertEquals(lpC, designParametricBiquad(lp.copy(gainDb = 12f), 48_000))

        val hp = ParamEqBand(ParamEqFilterType.HIGH_PASS, freqHz = 3_000f, gainDb = 0f, q = 0.707f)
        assertFalse(hp.isNeutral)
        val hpC = designParametricBiquad(hp, 48_000)
        assertTrue("200Hz 应被高通明显衰减", biquadMagnitudeDb(hpC, 200.0, 48_000) < -15.0)
        assertEquals(0.0, biquadMagnitudeDb(hpC, 10_000.0, 48_000), 1.0)
    }

    @Test
    fun bandPassAndNotchShapeFrequencyAtZeroGain() {
        val bp = ParamEqBand(ParamEqFilterType.BAND_PASS, freqHz = 1_000f, q = 2f)
        assertFalse(bp.isNeutral)
        val bpC = designParametricBiquad(bp, 48_000)
        assertEquals(0.0, biquadMagnitudeDb(bpC, 1_000.0, 48_000), 0.5)
        assertTrue(biquadMagnitudeDb(bpC, 100.0, 48_000) < -15.0)
        assertTrue(biquadMagnitudeDb(bpC, 10_000.0, 48_000) < -15.0)

        val notch = ParamEqBand(ParamEqFilterType.NOTCH, freqHz = 50f, q = 5f)
        assertFalse(notch.isNeutral)
        val nC = designParametricBiquad(notch, 48_000)
        assertTrue("50Hz 陷波中心处应深陷", biquadMagnitudeDb(nC, 50.0, 48_000) < -25.0)
        assertEquals(0.0, biquadMagnitudeDb(nC, 2_000.0, 48_000), 0.5)
        assertTrue("有开启陷波的配置 isProcessingActive 必须为 true", ParametricEqConfig(enabled = true, bands = listOf(notch)).isProcessingActive)
    }

    @Test
    fun allPassChangesPhaseCoefficientsButKeepsFlatMagnitude() {
        val ap = ParamEqBand(ParamEqFilterType.ALL_PASS, freqHz = 1_000f, gainDb = 0f, q = 1.414f)
        assertFalse(ap.isNeutral)
        val c = designParametricBiquad(ap, 48_000)
        assertFalse(c.isIdentity)
        for (f in doubleArrayOf(100.0, 1_000.0, 5_000.0, 12_000.0)) {
            assertEquals(0.0, biquadMagnitudeDb(c, f, 48_000), 0.05)
        }
        assertTrue(ParametricEqConfig(enabled = true, bands = listOf(ap)).isProcessingActive)
        assertTrue(ParamEqBand(ParamEqFilterType.PEAK, gainDb = 0f).isNeutral)
    }

    @Test
    fun jsonRoundTripAndAliasesPreserveAllEightTypes() {
        val bands = ParamEqFilterType.entries.mapIndexed { i, t ->
            ParamEqBand(type = t, freqHz = (200 + i * 900).toFloat(), gainDb = if (t.usesGain) 4f else 0f, q = 1.2f)
        }
        val cfg = ParametricEqConfig(enabled = true, preampDb = -1f, bands = bands)
        val decoded = ParametricEqJson.decode(ParametricEqJson.encode(cfg, "扩展预设"))
        assertNotNull(decoded)
        assertEquals(cfg, decoded)
        val apoNum = """{"bands":[{"type":1,"freq":100},{"type":2,"freq":8000}]}"""
        val apoDecoded = ParametricEqJson.decode(apoNum)
        assertNotNull(apoDecoded)
        assertEquals(ParamEqFilterType.LOW_SHELF, apoDecoded!!.bands[0].type)
        assertEquals(ParamEqFilterType.HIGH_SHELF, apoDecoded.bands[1].type)
    }
}
