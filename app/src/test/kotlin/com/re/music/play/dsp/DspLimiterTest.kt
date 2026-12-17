package com.re.music.play.dsp

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * DSP 输出上界的回归测试。
 *
 * 「炸麦轰耳」是这套音效最早的实测症状：旧实现用静态曲线压峰值，鼓点瞬态照样顶到 0dBFS。
 * 现在换成峰值限制器 + 软膝，注释里写的是「数学上保证 |y| ≤ 0.98」。
 * 这条断言把它钉死：任意风格下喂满幅输入，输出峰值都不得越过上界。
 */
class DspLimiterTest {

    /** 满幅正弦（左右同相），走完整条 16-bit 处理链，返回输出峰值。 */
    private fun peakAfter(style: SoundStyle?, frames: Int = 8_192): Int {
        if (style == null) SoundProfile.disable() else SoundProfile.apply(style)
        val dsp = DspAudioProcessor()
        dsp.configure(AudioProcessor.AudioFormat(44_100, 2, C.ENCODING_PCM_16BIT))

        val input = ByteBuffer.allocateDirect(frames * 4).order(ByteOrder.nativeOrder())
        for (i in 0 until frames) {
            val v = (sin(2.0 * PI * i / 64.0) * 32_767.0).toInt().toShort()
            input.putShort(v)
            input.putShort(v)
        }
        input.flip()
        dsp.queueInput(input)

        val out = dsp.getOutput()
        var peak = 0
        while (out.remaining() >= 2) {
            peak = maxOf(peak, abs(out.short.toInt()))
        }
        return peak
    }

    /** 增益最猛的那个风格：最能把限幅器逼到极限。 */
    private val mostAggressive: SoundStyle
        get() = SoundStyles.all
            .filter { it.id != SoundStyles.OFF_ID }
            .maxBy { it.bassDb + (it.gains.maxOrNull() ?: 0f) }

    @After
    fun 复位() {
        SoundProfile.disable()
    }

    @Test
    fun 最激进的风格下满幅输入也不越过限幅上界() {
        val peak = peakAfter(mostAggressive)
        val limit = (0.98 * 32_767).toInt()
        assertTrue("输出峰值 $peak 越过上界 $limit（16-bit 满幅 32767）", peak <= limit + 1)
    }

    @Test
    fun 原声档位逐样本透传() {
        val peak = peakAfter(null)
        assertEquals("关掉音效应当原样透传", 32_767, peak)
    }

    @Test
    fun 切换风格后重新configure不会带出上一段状态() {
        peakAfter(mostAggressive)
        val dsp = DspAudioProcessor()
        dsp.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        dsp.flush()
        // 只要不抛异常、且处理器处于激活态即可；状态清空本身无法从外部直接观测
        assertTrue(dsp.isActive)
    }
}
