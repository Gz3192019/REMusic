package com.re.music.play

import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.annotation.OptIn
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(UnstableApi::class)
class CrossfadeModelTest {

    @Test
    fun equalPowerCurveEndpointsAndMidpoint() {
        val (in0, out0) = CrossfadeMath.equalPowerGains(0f)
        assertEquals(0f, in0, 1e-4f)
        assertEquals(1f, out0, 1e-4f)

        val (in1, out1) = CrossfadeMath.equalPowerGains(1f)
        assertEquals(1f, in1, 1e-4f)
        assertEquals(0f, out1, 1e-4f)

        val (inMid, outMid) = CrossfadeMath.equalPowerGains(0.5f)
        // 等功率：任意 progress 下 sin²+cos² = 1，中点约 0.707 而非线性 0.5
        assertEquals(1.0f, inMid * inMid + outMid * outMid, 1e-4f)
        assertEquals(0.7071f, inMid, 1e-3f)
        assertEquals(0.7071f, outMid, 1e-3f)
    }

    @Test
    fun canStartCrossfadeRespectsGuards() {
        val base = CrossfadeMath.canStartCrossfade(
            enabled = true,
            isPlaying = true,
            durationMs = 200_000L,
            positionMs = 196_000L,
            fadeMs = 3_000L,
            repeatMode = 1,
            nextIndex = 1,
            currentIndex = 0,
        )
        assertTrue(base)
        assertFalse(CrossfadeMath.canStartCrossfade(false, true, 200_000L, 196_000L, 3_000L, 1, 1, 0))
        assertFalse(CrossfadeMath.canStartCrossfade(true, false, 200_000L, 196_000L, 3_000L, 1, 1, 0))
        // 单曲循环不 crossfade
        assertFalse(CrossfadeMath.canStartCrossfade(true, true, 200_000L, 196_000L, 3_000L, 2, 1, 0))
        // 目标等于当前 index（与自身重叠）禁止
        assertFalse(CrossfadeMath.canStartCrossfade(true, true, 200_000L, 196_000L, 3_000L, 1, 0, 0))
        // 无下一首禁止
        assertFalse(CrossfadeMath.canStartCrossfade(true, true, 200_000L, 196_000L, 3_000L, 0, -1, 0))
        // 极短音频不 crossfade
        assertFalse(CrossfadeMath.canStartCrossfade(true, true, 3_200L, 1_000L, 3_000L, 1, 1, 0))
        // duration 未知（Long.MIN_VALUE）不溢出误判
        assertFalse(
            CrossfadeMath.canStartCrossfade(
                true, true, Long.MIN_VALUE, 1_000L, 3_000L, 1, 1, 0,
            ),
        )
    }

    @Test
    fun prepareAndStartWindows() {
        assertTrue(CrossfadeMath.shouldPrepare(4_000L, fadeMs = 3_000L, leadMs = 1_200L))
        assertFalse(CrossfadeMath.shouldPrepare(4_300L, fadeMs = 3_000L, leadMs = 1_200L))
        assertTrue(CrossfadeMath.shouldStart(3_000L, fadeMs = 3_000L))
        assertFalse(CrossfadeMath.shouldStart(3_050L, fadeMs = 3_000L))
        assertFalse(CrossfadeMath.shouldStart(-10L, fadeMs = 3_000L))
    }

    @Test
    fun crossfadeGainScales16BitInPlaceWithoutMovingPosition() {
        val buf = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(0, 123) // 前置哨兵字节，不在 position..limit 范围内
        buf.position(2)
        buf.putShort(1000)
        buf.putShort(-1000)
        buf.putShort(32_767)
        buf.putShort(-32_768)
        buf.position(2)
        buf.limit(10)
        val gain = CrossfadeGain().apply { this.gain = 0.5f }

        val handled = gain.applyInPlace(buf, C.ENCODING_PCM_16BIT)
        assertTrue(handled == 4)
        assertEquals(2, buf.position())
        assertEquals(10, buf.limit())
        assertEquals(123.toShort(), buf.getShort(0)) // 哨兵未被改动
        assertEquals(500.toShort(), buf.getShort(2))
        assertEquals((-500).toShort(), buf.getShort(4))
        assertEquals(16_384.toShort(), buf.getShort(6))
        assertEquals((-16_384).toShort(), buf.getShort(8))
    }

    @Test
    fun crossfadeGainZeroSilencesFloatAndClamps() {
        val zeroBuf = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
        repeat(4) { zeroBuf.putFloat(0.8f) }
        val zeroGain = CrossfadeGain().apply { gain = 0f }
        zeroBuf.rewind()
        zeroGain.applyInPlace(zeroBuf, C.ENCODING_PCM_FLOAT)
        for (i in 0 until 4) {
            assertEquals(0f, zeroBuf.getFloat(i * 4), 1e-6f)
        }

        val halfBuf = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
        halfBuf.putFloat(0.8f)
        halfBuf.putFloat(-0.5f)
        halfBuf.putFloat(2.5f)
        halfBuf.putFloat(-2.5f)
        val halfGain = CrossfadeGain().apply { gain = 0.5f }
        halfBuf.rewind()
        halfGain.applyInPlace(halfBuf, C.ENCODING_PCM_FLOAT)
        assertEquals(0.4f, halfBuf.getFloat(0), 1e-4f)
        assertEquals(-0.25f, halfBuf.getFloat(4), 1e-4f)
        assertEquals(1.0f, halfBuf.getFloat(8), 1e-4f) // 限幅 [-1, 1]
        assertEquals(-1.0f, halfBuf.getFloat(12), 1e-4f)
    }

    @Test
    fun crossfadeGainScales24BitSignedAndBypassAtUnity() {
        val values = intArrayOf(8_388_607, -8_388_608, 100_000, -100_000)
        val buf = ByteBuffer.allocate(values.size * 3).order(ByteOrder.LITTLE_ENDIAN)
        values.forEachIndexed { i, v ->
            val pos = i * 3
            buf.put(pos, (v and 0xFF).toByte())
            buf.put(pos + 1, ((v shr 8) and 0xFF).toByte())
            buf.put(pos + 2, ((v shr 16) and 0xFF).toByte())
        }
        val unity = CrossfadeGain().apply { gain = 1f }
        assertEquals(0, unity.applyInPlace(buf, C.ENCODING_PCM_24BIT))

        val half = CrossfadeGain().apply { gain = 0.5f }
        half.applyInPlace(buf, C.ENCODING_PCM_24BIT)
        for (i in values.indices) {
            val pos = i * 3
            var raw = (buf.get(pos).toInt() and 0xFF) or
                ((buf.get(pos + 1).toInt() and 0xFF) shl 8) or
                (buf.get(pos + 2).toInt() shl 16)
            if (raw and 0x80_0000 != 0) raw = raw or -0x1_00_00_00
            val expected = (values[i] * 0.5f).toInt()
            assertTrue(abs(raw - expected) <= 1)
        }
    }
}
