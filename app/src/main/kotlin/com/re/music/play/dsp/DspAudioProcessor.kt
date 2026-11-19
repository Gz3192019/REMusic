package com.re.music.play.dsp

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.ShortBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 自研音效 DSP：插在 ExoPlayer 解出 PCM 之后、写进 AudioTrack 之前。
 *
 * 为什么自己写而不是全交给 `android.media.audiofx`：
 * - 系统 [android.media.audiofx.Equalizer] 的频段由厂商决定（常见 5 段，有的 3 段），
 *   而且挂在音频 session 上，机型之间表现差得很远；
 * - DSP 能做到系统 effect 做不到的事：立体声宽度（mid/side）、精确 10 段 biquad、
 *   按样本的软限幅 —— 「杜比全景声」这类听感主要靠这三样拼出来。
 *
 * 实现约束（音频线程上跑，一帧都不能卡）：
 * - 只处理 16-bit PCM；其它编码（float、24-bit）直接判为不适用，退回系统原样输出；
 * - 系数只在 [SoundProfile.revision] 变化时重算，逐样本路径里没有除法、没有分配；
 * - 所有状态都在本对象里，[flush]/[reset] 会清干净，切歌不会带上上一首的残余。
 */
class DspAudioProcessor : AudioProcessor {

    /** 10 段 EQ + 低音搁架 + 清晰度峰值。 */
    private val sectionCount = DSP_BANDS.size + 2

    private var sampleRate = 0
    private var channelCount = 0

    /** 当前输入格式是否被支持；不支持时 [isActive] 为 false，整条链会跳过我们。 */
    private var supported = false

    private var outputBuffer: ByteBuffer = AudioProcessor.EMPTY_BUFFER
    private var inputEnded = false

    /** 归一化后的 biquad 系数，每段 5 个：[b0, b1, b2, a1, a2]。 */
    private val coef = DoubleArray(sectionCount * 5)

    /** 每段每声道的两个延迟单元（DF2T）。 */
    private var z1 = DoubleArray(sectionCount * 2)
    private var z2 = DoubleArray(sectionCount * 2)

    private var lastRevision = -1
    private val frame = DoubleArray(2)

    override fun configure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val ok = inputAudioFormat.encoding == C.ENCODING_PCM_16BIT &&
            inputAudioFormat.channelCount in 1..2 &&
            inputAudioFormat.sampleRate > 0
        if (!ok) {
            supported = false
            return AudioProcessor.AudioFormat.NOT_SET
        }
        sampleRate = inputAudioFormat.sampleRate
        channelCount = inputAudioFormat.channelCount
        z1 = DoubleArray(sectionCount * channelCount)
        z2 = DoubleArray(sectionCount * channelCount)
        lastRevision = -1
        supported = true
        outputBuffer = AudioProcessor.EMPTY_BUFFER
        rebuildIfNeeded()
        return inputAudioFormat
    }

    override fun isActive(): Boolean = supported

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return
        // 上一块还没被取走就丢掉这一块：AudioProcessor 的契约是 output 必须先被消费
        if (outputBuffer.hasRemaining()) {
            inputBuffer.position(inputBuffer.limit())
            return
        }
        val out = ByteBuffer.allocateDirect(remaining).order(ByteOrder.nativeOrder())
        out.put(inputBuffer)
        out.flip()

        // supported 为 false（没经过 configure，或格式不支持）时一律透传：
        // channelCount 是 0 的话下面按帧处理会除零，这条判断同时也是护栏。
        if (SoundProfile.enabled && supported && channelCount > 0) {
            process(out)
        }

        outputBuffer = out
    }

    override fun queueEndOfStream() {
        inputEnded = true
    }

    override fun getOutput(): ByteBuffer = outputBuffer

    override fun isEnded(): Boolean = inputEnded && outputBuffer === AudioProcessor.EMPTY_BUFFER

    override fun flush() {
        outputBuffer = AudioProcessor.EMPTY_BUFFER
        inputEnded = false
        z1.fill(0.0)
        z2.fill(0.0)
        lastRevision = -1
    }

    override fun reset() {
        flush()
        supported = false
        sampleRate = 0
        channelCount = 0
    }

    override fun getDurationAfterProcessorApplied(durationUs: Long): Long = durationUs

    // ------------------------------------------------------------------ 处理

    private fun process(buffer: ByteBuffer) {
        // 参数换了就在这块开头重算一次，逐样本路径里不再查版本号
        rebuildIfNeeded()
        val shorts: ShortBuffer = buffer.order(ByteOrder.nativeOrder()).asShortBuffer()
        val total = shorts.remaining()
        if (total < channelCount) return
        val frames = total / channelCount
        val ch = channelCount
        val width = SoundProfile.width.toDouble()
        val useWidth = ch == 2 && abs(width - 1.0) > 0.001
        val limiter = SoundProfile.limiter

        for (f in 0 until frames) {
            val base = f * ch
            for (c in 0 until ch) {
                frame[c] = shorts.get(base + c) / 32768.0
            }
            if (useWidth) {
                val mid = (frame[0] + frame[1]) * 0.5
                val side = (frame[0] - frame[1]) * 0.5 * width
                frame[0] = mid + side
                frame[1] = mid - side
            }
            for (c in 0 until ch) {
                var x = frame[c]
                for (s in 0 until sectionCount) {
                    val k = s * 5
                    val st = s * ch + c
                    val y = coef[k] * x + z1[st]
                    z1[st] = coef[k + 1] * x - coef[k + 3] * y + z2[st]
                    z2[st] = coef[k + 2] * x - coef[k + 4] * y
                    x = y
                }
                if (limiter) x = softLimit(x)
                frame[c] = x
            }
            for (c in 0 until ch) {
                val v = (frame[c] * 32767.0).toInt().coerceIn(-32768, 32767)
                shorts.put(base + c, v.toShort())
            }
        }
        // 采样率和声道数在 configure 时定死，这里只把位置摆回 0 供下游读取
        buffer.position(0)
        buffer.limit(total * 2)
    }

    /** 软限幅：0.85 以下原样，以上按指数曲线压向 1.0，听感比硬削波干净。 */
    private fun softLimit(x: Double): Double {
        val a = abs(x)
        if (a <= 0.85) return x
        val shaped = 0.85 + 0.15 * (1.0 - exp(-(a - 0.85) / 0.15))
        return if (x < 0) -shaped else shaped
    }

    // ------------------------------------------------------------------ 系数

    private fun rebuildIfNeeded() {
        val rev = SoundProfile.revision
        if (rev == lastRevision) return
        lastRevision = rev
        val fs = sampleRate.toDouble()
        if (fs <= 0.0) return

        val gains = SoundProfile.gains
        var s = 0
        for (i in DSP_BANDS.indices) {
            val db = gains.getOrElse(i) { 0f }.toDouble()
            val freq = DSP_BANDS[i].toDouble().coerceAtMost(fs * 0.45)
            writePeaking(s, freq, db, 1.0, fs)
            s++
        }
        writeLowShelf(s, 120.0, SoundProfile.bassDb.toDouble(), fs)
        s++
        writePeaking(s, 2800.0.coerceAtMost(fs * 0.45), SoundProfile.clarityDb.toDouble(), 1.0, fs)
    }

    private fun writePeaking(section: Int, freq: Double, db: Double, q: Double, fs: Double) {
        if (abs(db) < 0.01) {
            writeUnity(section)
            return
        }
        val a = Math.pow(10.0, db / 40.0)
        val w0 = 2.0 * PI * freq / fs
        val alpha = sin(w0) / (2.0 * q)
        val cosw = cos(w0)
        val b0 = 1.0 + alpha * a
        val b1 = -2.0 * cosw
        val b2 = 1.0 - alpha * a
        val a0 = 1.0 + alpha / a
        val a1 = -2.0 * cosw
        val a2 = 1.0 - alpha / a
        writeSection(section, b0, b1, b2, a0, a1, a2)
    }

    private fun writeLowShelf(section: Int, freq: Double, db: Double, fs: Double) {
        if (abs(db) < 0.01) {
            writeUnity(section)
            return
        }
        val a = Math.pow(10.0, db / 40.0)
        val w0 = 2.0 * PI * freq.coerceAtMost(fs * 0.45) / fs
        val cosw = cos(w0)
        val sinw = sin(w0)
        val alpha = sinw / 2.0 * sqrt(2.0)
        val beta = 2.0 * sqrt(a) * alpha
        val b0 = a * ((a + 1.0) - (a - 1.0) * cosw + beta)
        val b1 = 2.0 * a * ((a - 1.0) - (a + 1.0) * cosw)
        val b2 = a * ((a + 1.0) - (a - 1.0) * cosw - beta)
        val a0 = (a + 1.0) + (a - 1.0) * cosw + beta
        val a1 = -2.0 * ((a - 1.0) + (a + 1.0) * cosw)
        val a2 = (a + 1.0) + (a - 1.0) * cosw - beta
        writeSection(section, b0, b1, b2, a0, a1, a2)
    }

    private fun writeUnity(section: Int) {
        val k = section * 5
        coef[k] = 1.0
        coef[k + 1] = 0.0
        coef[k + 2] = 0.0
        coef[k + 3] = 0.0
        coef[k + 4] = 0.0
    }

    private fun writeSection(
        section: Int,
        b0: Double,
        b1: Double,
        b2: Double,
        a0: Double,
        a1: Double,
        a2: Double,
    ) {
        if (a0 == 0.0) {
            writeUnity(section)
            return
        }
        val k = section * 5
        coef[k] = b0 / a0
        coef[k + 1] = b1 / a0
        coef[k + 2] = b2 / a0
        coef[k + 3] = a1 / a0
        coef[k + 4] = a2 / a0
    }
}
