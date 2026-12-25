package com.re.music.play.dsp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ParametricEqModelTest {

    private fun assertNear(expected: Double, actual: Double, tolerance: Double, message: String = "") {
        assertTrue("$message 期望 $expected 附近，实际 $actual", abs(expected - actual) <= tolerance)
    }

    @Test
    fun bandSanitizeClampsNaNAndOutOfRange() {
        val b = ParamEqBand(
            type = ParamEqFilterType.PEAK,
            freqHz = Float.NaN,
            gainDb = Float.POSITIVE_INFINITY,
            q = 99f,
        ).sanitized()
        assertEquals(1_000f, b.freqHz, 0.001f)
        assertEquals(0f, b.gainDb, 0.001f)
        assertEquals(6f, b.q, 0.001f)
        val low = ParamEqBand(freqHz = 1f, gainDb = -50f, q = 0.01f).sanitized()
        assertEquals(20f, low.freqHz, 0.001f)
        assertEquals(-12f, low.gainDb, 0.001f)
        assertEquals(0.3f, low.q, 0.001f)
        assertEquals(20_000f, ParamEqBand(freqHz = 99_000f).sanitized().freqHz, 0.001f)
    }

    @Test
    fun peakBiquadBoostsCenterByGainDbAndBypassesWhenDisabled() {
        val band = ParamEqBand(ParamEqFilterType.PEAK, freqHz = 1_000f, gainDb = 6f, q = 1.414f)
        val c = designParametricBiquad(band, 48_000)
        assertNear(6.0, biquadMagnitudeDb(c, 1_000.0, 48_000), 0.15, "峰值中心增益")
        assertNear(0.0, biquadMagnitudeDb(c, 40.0, 48_000), 0.2, "远离中心低频")
        assertTrue(designParametricBiquad(band.copy(enabled = false), 48_000).isIdentity)
        assertTrue(designParametricBiquad(band.copy(gainDb = 0f), 48_000).isIdentity)
    }

    @Test
    fun lowShelfBoostsBassAndHighShelfBoostsTreble() {
        val ls = designParametricBiquad(ParamEqBand(ParamEqFilterType.LOW_SHELF, 100f, 9f, 0.707f), 48_000)
        assertNear(9.0, biquadMagnitudeDb(ls, 20.0, 48_000), 0.5, "低架低频")
        assertNear(0.0, biquadMagnitudeDb(ls, 8_000.0, 48_000), 0.3, "低架高频保持")

        val hs = designParametricBiquad(ParamEqBand(ParamEqFilterType.HIGH_SHELF, 3_000f, -9f, 0.707f), 48_000)
        assertNear(-9.0, biquadMagnitudeDb(hs, 18_000.0, 48_000), 0.6, "高架高频衰减")
        assertNear(0.0, biquadMagnitudeDb(hs, 30.0, 48_000), 0.3, "高架低频保持")
    }

    @Test
    fun biquadsRemainJuryStableAcrossFullParameterGrid() {
        // Jury 二阶稳定性充要条件：|a2| < 1、1 + a1 + a2 > 0、1 - a1 + a2 > 0。
        val sampleRates = intArrayOf(32_000, 44_100, 48_000, 96_000, 192_000)
        val freqs = floatArrayOf(20f, 50f, 200f, 1_000f, 5_000f, 18_000f, 20_000f)
        val gains = floatArrayOf(-12f, -3f, 0f, 3f, 12f)
        val qs = floatArrayOf(0.3f, 1.0f, 6.0f)
        var checked = 0
        for (sr in sampleRates) {
            for (type in ParamEqFilterType.entries) {
                for (f in freqs) {
                    for (g in gains) {
                        for (q in qs) {
                            val c = designParametricBiquad(ParamEqBand(type, f, g, q), sr)
                            assertTrue(
                                "系数必须有限 type=$type f=$f g=$g q=$q sr=$sr -> $c",
                                c.b0.isFinite() && c.b1.isFinite() && c.b2.isFinite() && c.a1.isFinite() && c.a2.isFinite(),
                            )
                            assertTrue("|a2|<1 at $c", abs(c.a2) < 1.0)
                            assertTrue("1+a1+a2>0 at $c", 1.0 + c.a1 + c.a2 > 0.0)
                            assertTrue("1-a1+a2>0 at $c", 1.0 - c.a1 + c.a2 > 0.0)
                            checked++
                        }
                    }
                }
            }
        }
        assertTrue("覆盖组合数应足够多，实际 $checked", checked >= 1_500)
    }

    @Test
    fun impulseResponseDecaysWithoutBlowup() {
        val c = designParametricBiquad(ParamEqBand(ParamEqFilterType.HIGH_SHELF, 500f, 12f, 5.9f), 44_100)
        var z1 = 0.0
        var z2 = 0.0
        var maxAbs = 0.0
        for (n in 0 until 8192) {
            val x = if (n == 0) 1.0 else 0.0
            val y = c.b0 * x + z1
            z1 = c.b1 * x - c.a1 * y + z2
            z2 = c.b2 * x - c.a2 * y
            if (n > 4096) maxAbs = maxOf(maxAbs, abs(y))
        }
        assertTrue("8k 样本后残余必须衰减到近 0，实际 max=$maxAbs", maxAbs < 1e-6)
    }

    @Test
    fun configSanitizeCapsBandsAndPreamp() {
        val cfg = ParametricEqConfig(
            enabled = true,
            preampDb = 30f,
            bands = List(15) { ParamEqBand(gainDb = 2f) },
        ).sanitized()
        assertEquals(MAX_PARAM_BANDS, cfg.bands.size)
        assertEquals(12f, cfg.preampDb, 0.001f)
        assertTrue(cfg.isProcessingActive)
        assertFalse(ParametricEqConfig(enabled = true).isProcessingActive)
        assertFalse(ParametricEqConfig(enabled = false, preampDb = -6f).isProcessingActive)
    }

    @Test
    fun jsonRoundTripPreservesConfig() {
        val original = ParametricEqConfig(
            enabled = false,
            preampDb = -3.5f,
            bands = listOf(
                ParamEqBand(ParamEqFilterType.LOW_SHELF, 80f, 4.5f, 0.8f, enabled = true),
                ParamEqBand(ParamEqFilterType.PEAK, 2_340f, -5.25f, 2.2f, enabled = false),
                ParamEqBand(ParamEqFilterType.HIGH_SHELF, 12_500f, 3.25f, 1.1f, enabled = true),
            ),
        )
        val decoded = ParametricEqJson.decode(ParametricEqJson.encode(original))
        assertEquals(original, decoded)
    }

    @Test
    fun jsonDecodeRejectsMalformedAndFutureOrForeignFiles() {
        val oneBand = """{"type":"peak","freqHz":1000,"gainDb":3}"""
        assertNull(ParametricEqJson.decode("not json at all"))
        assertNull(ParametricEqJson.decode("""[]"""))
        assertNull(ParametricEqJson.decode("""{}"""))
        assertNull(ParametricEqJson.decode("""{"bands":[]}"""))
        assertNull(ParametricEqJson.decode("""{"version":99,"bands":[$oneBand]}"""))
        assertNull(ParametricEqJson.decode("""{"schema":"com.other.eq","version":1,"bands":[$oneBand]}"""))
        assertNull(ParametricEqJson.decode("""{"bands":[{"type":"mystery","freqHz":500,"gainDb":2}]}"""))
        assertNull(ParametricEqJson.decode("a".repeat(70_000)))
    }

    @Test
    fun jsonDecodeAcceptsFieldAliasesAndSkipsOnlyBadBands() {
        val json = """
            {
              "preamp": -2.5,
              "bands": [
                {"type": "LOW_SHELF", "frequency": 80, "gain": 4, "q": 0.8},
                {"type": "unknown_filter", "freq": 300, "gain": 5},
                {"type": "high_shelf", "freqHz": 9000, "gainDb": 30, "q": 0.05}
              ]
            }
        """.trimIndent()
        val decoded = ParametricEqJson.decode(json)
        assertNotNull(decoded)
        decoded!!
        assertEquals(2, decoded.bands.size)
        assertEquals(ParamEqFilterType.LOW_SHELF, decoded.bands[0].type)
        assertEquals(80f, decoded.bands[0].freqHz, 0.01f)
        assertEquals(4f, decoded.bands[0].gainDb, 0.01f)
        // 超出 ±12dB 的增益夹到上限，Q 夹到下限
        assertEquals(12f, decoded.bands[1].gainDb, 0.001f)
        assertEquals(0.3f, decoded.bands[1].q, 0.001f)
        assertEquals(-2.5f, decoded.preampDb, 0.001f)
    }

    @Test
    fun logFrequencySliderRoundTripsAndResponseSums() {
        for (f in floatArrayOf(20f, 50f, 100f, 440f, 1_000f, 5_000f, 20_000f)) {
            val back = paramSliderToFreq(paramFreqToSlider(f))
            assertNear(f.toDouble(), back.toDouble(), f * 0.03, "对数频率映射 $f -> $back")
        }
        val cfg = ParametricEqConfig(
            enabled = true,
            preampDb = -4f,
            bands = listOf(
                ParamEqBand(ParamEqFilterType.PEAK, 1_000f, 5f, 1.414f, enabled = true),
                ParamEqBand(ParamEqFilterType.PEAK, 2_000f, 8f, 1.414f, enabled = false),
            ),
        )
        val total = parametricEqResponseDb(cfg, 1_000.0, 48_000)
        assertNear(1.0, total, 0.15, "总响应 = 前级 -4 + 开启段 +5，关闭段不计")
        assertEquals(0.0, parametricEqResponseDb(cfg.copy(enabled = false), 1_000.0, 48_000), 0.0001)
        assertEquals("2.5kHz", formatParamFreq(2_500f))
        assertEquals("63Hz", formatParamFreq(63f))
    }
}
