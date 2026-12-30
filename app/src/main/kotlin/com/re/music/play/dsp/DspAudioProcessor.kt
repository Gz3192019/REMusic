package com.re.music.play.dsp

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import com.re.music.data.util.DiagLog
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.ShortBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 自研音效 DSP：插在 ExoPlayer 解出 PCM 之后、写进 AudioTrack 之前。
 *
 * v-1.0.1 重写，针对「电流声 / 炸麦轰耳」两处实测症状。旧实现的四个问题：
 *
 * 1. **软限幅不是限幅器**。旧代码是 `if (|x|>0.85) 指数压向 1.0` 的静态曲线，
 *    没有包络也没有释放：鼓点那一下的瞬态照样顶到 0dBFS，听感就是「轰」。
 *    现在换成**峰值限制器**（0.5ms attack、100ms release、stereo link），
 *    后面再串一级软膝，数学上保证 |y| ≤ 0.98，不可能削波。
 * 2. **参数突变不清状态**。切风格时 biquad 系数换了但 z1/z2 还是旧值，
 *    新系数配旧状态会冲出很大的一下 —— 这就是「切个音效炸一下」。
 *    现在参数一变就清状态 + 3ms 淡入，把跳变抹掉。
 * 3. **没有 DC 阻断**。低音搁架 +8dB 长时间把直流分量推起来，扬声器偏在一边，
 *    听感是持续的「嗡嗡/嘶嘶」。现在 EQ 之后串一个 20Hz 一阶高通。
 * 4. **输出缓冲每次新分配，且下游没取走就丢整块**。丢块 = 音频空洞，就是咔哒声；
 *    每块 allocateDirect 又给 GC 添压力。现在复用缓冲 + 排队，一块都不丢。
 *
 * 另外补了 **pre-gain**（按最大提升量的一半衰减，留出余量让限制器少干活）
 * 和 **宽度能量补偿**（mid/side 拉宽后除以 sqrt(width)，音量不会跟着变）。
 *
 * 实现约束（音频线程上跑，一帧都不能卡）：
 * - 作为 AudioProcessor 时只吃 16-bit PCM（media3 整数路径链首就是 ToInt16，
 *   到这里的必然已是 16 位）；24 位 / 浮点由 [com.re.music.play.RemusicAudioSink]
 *   在 handleBuffer 里直接调 [processFloat] / [processPacked24]，算法与状态完全共用；
 * - 系数只在 [SoundProfile.revision] 变化时重算，逐样本路径里没有除法、没有分配；
 * - 所有状态都在本对象里，[flush]/[reset] 清干净，切歌不带上一首的残余。
 */
class DspAudioProcessor : AudioProcessor {

    /** 10 段图形 EQ + 低音搁架 + 清晰度峰值 + 参数均衡器段。 */
    private val sectionCount = DSP_BANDS.size + 2 + MAX_PARAM_BANDS

    private var sampleRate = 0
    private var channelCount = 0

    /** 当前输入格式是否被支持；不支持时 [isActive] 为 false，整条链会跳过我们。 */
    private var supported = false
    private var inputEnded = false

    /** 已处理待下游取走的块。media3 的契约是「先消费、再喂新的」，队列能兜住偶发的滞后。 */
    private val pending = ArrayDeque<ByteBuffer>()

    /** 回收池：块大小在播放中基本恒定，复用能省掉每块的 direct 分配。 */
    private val spare = ArrayDeque<ByteBuffer>()

    /** 归一化后的 biquad 系数，每段 5 个：[b0, b1, b2, a1, a2]。 */
    private val coef = DoubleArray(sectionCount * 5)

    /** 每段每声道的两个延迟单元（DF2T）。 */
    private var z1 = DoubleArray(0)
    private var z2 = DoubleArray(0)

    private var lastRevision = -1
    private val frame = DoubleArray(2)

    // ---------- 空间处理状态（v-1.0.29） ----------
    //
    // 旧版所谓的「空间」只有一个 mid/side 整体缩放（width），那不是空间：
    // 把 L-R 的差值整体放大，只会让本来就宽的频段更宽、让居中的人声相对变薄，
    // 听感是「两边响中间空」，不是「有空间」。
    //
    // 真正的做法分三步，而且**全部只作用在 side（L-R）声道上**——这一点很关键：
    // side 在单声道求和时会被抵消，所以动它天然单声道兼容，
    // 不会像给左右声道加延迟那样产生梳状滤波（那是「糊」的来源）。

    /** side 声道的两级一阶低通状态，用来把低频从中高频里分出来。 */
    private var sideLp1 = 0.0
    private var sideLp2 = 0.0
    private var lpCoef = 0.0

    /** side 早期反射延迟线：两个抽头模拟小房间的前几次反射，给出深度感。 */
    private var delayBuf = DoubleArray(0)
    private var delayPos = 0
    private var tap1 = 0
    private var tap2 = 0

    /**
     * DSP 出过一次错就整场退回原声。
     *
     * 这一层是 v-1.0.27 加的保险：处理链里任何一个下标/缓冲错误都会抛 RuntimeException，
     * 而 `AudioProcessor` 抛异常的后果是**整首歌直接播放失败**（media3 只会报一句
     * `Unexpected runtime error`）。音效是锦上添花，绝不能把播放搞挂——出错就透传。
     */
    private var failed = false

    /** 批量读写的短整型中转缓冲，避免逐样本跨 JNI 读 [ShortBuffer]。块大小播放中恒定，扩容只发生一两次。 */
    private var ioBuf = ShortArray(0)

    // ---------- 增益与保护状态 ----------

    /** 按最大提升量的一半做衰减，给限制器留余量（half-gain compensation）。 */
    private var preGain = 1.0

    /** 宽度带来的整体增益补偿，1/sqrt(width)，避免拉宽后整体变响。 */
    private var width = 1.0
    private var widthComp = 1.0

    /** 空间强度 0..1：0 = 完全不动 side 结构，1 = 低频全单声道 + 满反射。 */
    private var space = 0.0

    /** `1 - space`，低频保留系数。每帧都要用，缓存成字段避免逐样本做减法。 */
    private var monoScale = 1.0

    /** 当前是否需要动空间结构（仅立体声、且宽度或空间偏离中性时才值得跑）。 */
    private var useSpace = false

    /** 限制器当前增益，1.0 = 不压。stereo link：两声道共用一个，声像不会跑。 */
    private var limGain = 1.0
    private var limAttack = 0.0
    private var limRelease = 0.0

    /** DC blocker 状态（每声道一对）。 */
    private val dcX = DoubleArray(2)
    private val dcY = DoubleArray(2)
    private var dcR = 0.0

    /** 参数切换后的淡入帧数，跨块递减。 */
    private var rampRemain = 0
    private var rampTotal = 1

    override fun configure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val ok = inputAudioFormat.encoding == C.ENCODING_PCM_16BIT &&
            inputAudioFormat.channelCount in 1..2 &&
            inputAudioFormat.sampleRate > 0
        // 记下处理链真正收到的 PCM 格式：这是「位深有没有被砍」的唯一可靠证据。
        // media3 的整数路径会先插一个 ToInt16PcmAudioProcessor，所以这里理应永远是 16bit；
        // 一旦某天打出 24bit/float，说明链路变了，音效的输入前提也要跟着改。
        DiagLog.event(
            "dsp",
            "configure encoding=${encodingName(inputAudioFormat.encoding)} " +
                "sr=${inputAudioFormat.sampleRate} ch=${inputAudioFormat.channelCount} " +
                "ok=$ok",
        )
        if (!ok) {
            supported = false
            return AudioProcessor.AudioFormat.NOT_SET
        }
        sampleRate = inputAudioFormat.sampleRate
        channelCount = inputAudioFormat.channelCount
        z1 = DoubleArray(sectionCount * channelCount)
        z2 = DoubleArray(sectionCount * channelCount)
        // 20ms 的延迟线够放两个抽头（7ms / 13ms），再长就是回声不是反射了
        delayBuf = DoubleArray((sampleRate * 0.02).toInt().coerceAtLeast(64))
        tap1 = (sampleRate * 0.007).toInt()
        tap2 = (sampleRate * 0.013).toInt()
        delayPos = 0
        sideLp1 = 0.0
        sideLp2 = 0.0
        lastRevision = -1
        supported = true
        // 新格式 = 重新给 DSP 一次机会（换歌/换采样率时重试，而不是一次失败终生透传）
        failed = false
        pending.clear()
        rampRemain = 0
        resetProtection()
        updateSpatialFlags()
        return inputAudioFormat
    }

    /**
     * 恒为 [supported]。
     *
     * 刻意**不随开关变化**：`isActive` 一变，media3 会重建整条渲染链，
     * 重建本身就会「咔」一声，比音效本身明显得多。开关只影响 [queueInput] 里是否处理。
     */
    override fun isActive(): Boolean = supported

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        // 回收下游已经消费完的块（同一时刻只有一个能被消费，逐个清即可）
        while (pending.isNotEmpty() && !pending.first().hasRemaining()) {
            recycle(pending.removeFirst())
        }

        val out = obtain(remaining)
        out.put(inputBuffer)
        out.flip()

        // supported 为 false（没经过 configure / 格式不支持）或用户选了「原声」且没开 ReplayGain 时透传
        if (supported && channelCount > 0 && dspActive() && !failed) {
            // process() 只改 samples 数组、最后一步才写回 out，所以中途抛异常时
            // out 里还是原始 PCM —— 直接跳过写回就是干净的透传，不会出爆音。
            try {
                rebuildIfNeeded()
                process(out)
            } catch (t: Throwable) {
                failed = true
                resetProtection()
                z1.fill(0.0)
                z2.fill(0.0)
                DiagLog.event(
                    "dsp",
                    "处理异常已退回原声：${t.javaClass.simpleName} ${t.message.orEmpty()}",
                )
            }
        }
        pending.addLast(out)
    }

    override fun queueEndOfStream() {
        inputEnded = true
    }

    override fun getOutput(): ByteBuffer = pending.firstOrNull() ?: AudioProcessor.EMPTY_BUFFER

    override fun isEnded(): Boolean = inputEnded && pending.none { it.hasRemaining() }

    // Media3 1.11 把无参 flush() 标为弃用并改为向 flush(StreamMetadata) 分发；
    // 无参 override 保留委托是为了直接调用 dsp.flush() 的旧调用点/单测不走到接口默认抛 IllegalStateException 的分支。
    @Suppress("OVERRIDE_DEPRECATION")
    override fun flush() = flush(AudioProcessor.StreamMetadata.DEFAULT)

    override fun flush(streamMetadata: AudioProcessor.StreamMetadata) {
        while (pending.isNotEmpty()) recycle(pending.removeFirst())
        inputEnded = false
        z1.fill(0.0)
        z2.fill(0.0)
        // 延迟线必须一起清：切歌时留着上一首的残余，下一首开头会听到一拍回声
        delayBuf.fill(0.0)
        delayPos = 0
        sideLp1 = 0.0
        sideLp2 = 0.0
        lastRevision = -1
        rampRemain = 0
        resetProtection()
    }

    override fun reset() {
        flush(AudioProcessor.StreamMetadata.DEFAULT)
        supported = false
        sampleRate = 0
        channelCount = 0
        spare.clear()
    }

    override fun getDurationAfterProcessorApplied(durationUs: Long): Long = durationUs

    // ------------------------------------------------------------------ 处理

    /**
     * 16 位 PCM 的 IO 层：批量读进本地数组 → 逐帧过 [processFrame] → 量化写回。
     *
     * 算法全在 [processFrame] 里，跟位深无关。24 位 / 浮点分别走 [processPacked24] /
     * [processFloat]，用的是同一套滤波器状态与限幅器 —— 换位深不会让音效手感变样。
     */
    private fun process(buffer: ByteBuffer) {
        val shorts: ShortBuffer = buffer.order(ByteOrder.nativeOrder()).asShortBuffer()
        val total = shorts.remaining()
        val ch = channelCount
        if (total < ch) return

        val frames = total / ch
        // 一次性批量读进本地数组，循环内不再跨 JNI 取数；结束时一次性写回。
        if (ioBuf.size < total) ioBuf = ShortArray(total)
        val samples = ioBuf
        shorts.get(samples, 0, total)

        for (f in 0 until frames) {
            val base = f * ch
            for (c in 0 until ch) {
                frame[c] = samples[base + c] / 32768.0
            }
            processFrame(ch)
            for (c in 0 until ch) {
                samples[base + c] = (frame[c] * 32767.0).toInt().coerceIn(-32768, 32767).toShort()
            }
        }
        // get() 已经把 short 视图的 position 推到 limit 了，直接 put 会顶到末尾报
        // BufferOverflowException —— 而这个异常会顺着 AudioProcessor 抛到播放线程，
        // 表现就是「选音效/切风格立刻弹『音乐无法播放』」。写回前必须把位置摆回 0。
        shorts.position(0)
        shorts.put(samples, 0, total)
    }

    /**
     * 处理一帧：输入输出都在 [frame]（-1..1 归一化），就地改写。
     *
     * 刻意不碰任何 ByteBuffer —— 这样 16 位 / 24 位 / 浮点三条 IO 路径共用同一份算法，
     * 状态（biquad 延迟、限制器增益、空间延迟线）也天然共享。
     */
    private fun processFrame(ch: Int) {
        val sp = space
        val pg = preGain
        val wc = widthComp
        val w = width
        val mono = monoScale

        // 1) 空间处理：低频单声道化 + 分频段加宽 + side 早期反射
        //
        // 三步都在 mid/side 域做，且只改 side：
        //   a. side 分频（两级一阶低通 ≈12dB/oct @150Hz），低频那部分按 space 衰减到 0
        //      —— 低频不再左右飘，中高频的宽度才立得住，也顺带稳住了声像；
        //   b. 中高频 side 按 width 放大（低频不跟着放大，人声不会被推薄）；
        //   c. 把 side 的中高频送进两个短抽头（7ms / 13ms）再混回来，
        //      模拟小房间的前几次反射，给出深度感。
        //      side 在单声道求和时本来就会抵消，所以这层不会破坏单声道兼容性。
        if (useSpace) {
            val mid = (frame[0] + frame[1]) * 0.5
            var side = (frame[0] - frame[1]) * 0.5

            sideLp1 += lpCoef * (side - sideLp1)
            sideLp2 += lpCoef * (sideLp1 - sideLp2)
            val low = sideLp2
            val high = side - low

            val lowOut = low * mono
            var highOut = high * w

            if (sp > 0.01 && delayBuf.isNotEmpty()) {
                val d1 = readTap(tap1)
                val d2 = readTap(tap2)
                highOut += (d1 * 0.5 + d2 * 0.28) * sp * 0.8
                writeDelay(high)
            }

            side = (lowOut + highOut) * wc
            frame[0] = mid + side
            frame[1] = mid - side
        }

        // 2) 串联 biquad + DC 阻断 + pre-gain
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
            // 一阶高通：y = x - x[-1] + R*y[-1]，砍掉 20Hz 以下的直流与次声
            val yh = x - dcX[c] + dcR * dcY[c]
            dcX[c] = x
            dcY[c] = yh
            frame[c] = yh * pg
        }

        // 3) 峰值限制器（stereo link）→ 软膝兜底 → 参数切换淡入
        var peak = 0.0
        for (c in 0 until ch) {
            val a = abs(frame[c])
            if (a > peak) peak = a
        }
        if (peak > 0.0) {
            val need = if (peak > CEILING) CEILING / peak else 1.0
            limGain = if (need < limGain) {
                // attack：向目标压过去，0.5ms 时刻到位，避免单样本硬拐
                limGain + (need - limGain) * limAttack
            } else {
                // release：缓慢放回 1.0
                limGain + (1.0 - limGain) * limRelease
            }
        }
        val ramp = if (rampRemain > 0) {
            1.0 - rampRemain.toDouble() / rampTotal
        } else {
            1.0
        }
        if (rampRemain > 0) rampRemain--

        for (c in 0 until ch) {
            frame[c] = softKnee(frame[c] * limGain) * ramp
        }
    }

    // ------------------------------------------------------- 高解析直通路径
    //
    // media3 的 DefaultAudioSink 里，24 位 / 浮点输入走的是「浮点路径」，
    // 而那条路**不加载自定义 AudioProcessor**（源码 configure()：
    // 浮点分支只 addAll(toFloatPcmAvailableAudioProcessors)，没有
    // audioProcessorChain.getAudioProcessors()）。所以这几种输入到不了 [queueInput]。
    //
    // 但它们会先经过 AudioSink.handleBuffer —— 那是解码器输出之后、
    // DefaultAudioSink 自己处理之前的拦截点。下面几个方法就是给那一层用的：
    // 手动初始化状态（不走 AudioProcessor 生命周期），原地处理，
    // 然后把原格式的数据交还给 DefaultAudioSink 继续输出。
    //
    // 结果：24 位源既保住了位深（全程 double 运算、输出仍是 float/24bit），
    // 又吃到了同一套音效。

    /** 供 sink 层直通路径按需初始化。重复调用同一格式是空操作。 */
    fun attachDirect(sampleRate: Int, channels: Int) {
        if (supported && this.sampleRate == sampleRate && this.channelCount == channels) {
            // 状态可以复用，但 AudioProcessor 那条路的在途块要清掉，
            // 否则 getOutput() 还会吐出上一首 16 位路径没被消费的缓冲。
            while (pending.isNotEmpty()) recycle(pending.removeFirst())
            return
        }
        if (channels !in 1..2 || sampleRate <= 0) {
            supported = false
            return
        }
        this.sampleRate = sampleRate
        this.channelCount = channels
        z1 = DoubleArray(sectionCount * channels)
        z2 = DoubleArray(sectionCount * channels)
        delayBuf = DoubleArray((sampleRate * 0.02).toInt().coerceAtLeast(64))
        tap1 = (sampleRate * 0.007).toInt()
        tap2 = (sampleRate * 0.013).toInt()
        delayPos = 0
        sideLp1 = 0.0
        sideLp2 = 0.0
        lastRevision = -1
        supported = true
        failed = false
        rampRemain = 0
        resetProtection()
        updateSpatialFlags()
    }

    /** 直通路径的状态复位（切歌 / seek 时调，避免上一首的残余串进来）。 */
    fun resetDirect() {
        if (!supported) return
        z1.fill(0.0)
        z2.fill(0.0)
        delayBuf.fill(0.0)
        delayPos = 0
        sideLp1 = 0.0
        sideLp2 = 0.0
        lastRevision = -1
        rampRemain = 0
        resetProtection()
    }

    /** 原地处理一段浮点 PCM（32-bit float，-1..1）。用绝对索引读写，不动 position。 */
    fun processFloat(buffer: ByteBuffer) {
        if (!supported || failed || !dspActive()) return
        val ch = channelCount
        if (ch <= 0) return
        try {
            rebuildIfNeeded()
            val fb = buffer.order(ByteOrder.nativeOrder()).asFloatBuffer()
            val start = fb.position()
            val frames = fb.remaining() / ch
            for (f in 0 until frames) {
                val base = start + f * ch
                for (c in 0 until ch) frame[c] = fb.get(base + c).toDouble()
                processFrame(ch)
                for (c in 0 until ch) fb.put(base + c, frame[c].toFloat())
            }
        } catch (t: Throwable) {
            failSoft(t)
        }
    }

    /** 原地处理 24-bit packed PCM（每样本 3 字节小端，符号扩展后按 2^23 归一化）。 */
    fun processPacked24(buffer: ByteBuffer) {
        if (!supported || failed || !dspActive()) return
        val ch = channelCount
        if (ch <= 0) return
        try {
            rebuildIfNeeded()
            val start = buffer.position()
            val samples = (buffer.limit() - start) / 3
            val frames = samples / ch
            for (f in 0 until frames) {
                for (c in 0 until ch) {
                    val i = start + (f * ch + c) * 3
                    var v = (buffer.get(i).toInt() and 0xFF) or
                        ((buffer.get(i + 1).toInt() and 0xFF) shl 8) or
                        ((buffer.get(i + 2).toInt() and 0xFF) shl 16)
                    if (v >= 0x800000) v -= 0x1000000
                    frame[c] = v / 8388608.0
                }
                processFrame(ch)
                for (c in 0 until ch) {
                    val i = start + (f * ch + c) * 3
                    val q = (frame[c] * 8388607.0).toInt().coerceIn(-8388608, 8388607)
                    buffer.put(i, (q and 0xFF).toByte())
                    buffer.put(i + 1, ((q shr 8) and 0xFF).toByte())
                    buffer.put(i + 2, ((q shr 16) and 0xFF).toByte())
                }
            }
        } catch (t: Throwable) {
            failSoft(t)
        }
    }

    private fun failSoft(t: Throwable) {
        failed = true
        resetProtection()
        z1.fill(0.0)
        z2.fill(0.0)
        DiagLog.event(
            "dsp",
            "直通处理异常已退回原声：${t.javaClass.simpleName} ${t.message.orEmpty()}",
        )
    }

    /**
     * 有没有任何理由跑 DSP：选了音效风格，或单开了 ReplayGain 响度均衡。
     *
     * ReplayGain 在「原声」下也要跑——此时 EQ 系数全是单位增益，只施加增益与限制器。
     */
    private fun dspActive(): Boolean =
        SoundProfile.enabled || SoundProfile.replayGainDb != 0f || SoundProfile.paramEq.isProcessingActive

    /** 按当前声道数与参数决定要不要跑空间处理。 */
    private fun updateSpatialFlags() {
        monoScale = 1.0 - space
        useSpace = channelCount == 2 && (abs(width - 1.0) > 0.005 || space > 0.01)
    }

    /**
     * 软膝：0.85 以下线性，以上按指数曲线压向 0.98 并**封顶**。
     *
     * 上限 0.98 是硬保证 —— 即使限制器在 attack 的 0.5ms 里漏掉一个瞬态，
     * 这里也不会让样本越过满刻度，所以扬声器上不会有削波产生的方波边缘。
     */
    private fun softKnee(x: Double): Double {
        val a = abs(x)
        if (a <= KNEE) return x
        val shaped = KNEE + (CEILING - KNEE) * (1.0 - exp(-(a - KNEE) / (CEILING - KNEE)))
        return if (x < 0.0) -shaped else shaped
    }

    private fun resetProtection() {
        limGain = 1.0
        dcX.fill(0.0)
        dcY.fill(0.0)
        if (sampleRate > 0) {
            val fs = sampleRate.toDouble()
            limAttack = 1.0 - exp(-1.0 / (ATTACK_SEC * fs))
            limRelease = 1.0 - exp(-1.0 / (RELEASE_SEC * fs))
            dcR = 1.0 - 2.0 * PI * DC_HZ / fs
            lpCoef = 1.0 - exp(-2.0 * PI * SIDE_SPLIT_HZ / fs)
        }
    }

    private fun encodingName(encoding: Int): String = when (encoding) {
        C.ENCODING_PCM_8BIT -> "8bit"
        C.ENCODING_PCM_16BIT -> "16bit"
        C.ENCODING_PCM_24BIT -> "24bit"
        C.ENCODING_PCM_32BIT -> "32bit"
        C.ENCODING_PCM_FLOAT -> "float"
        else -> "未知($encoding)"
    }

    /** 读延迟线上的某个抽头（相对当前写入位置回退 [tapSamples] 个样本）。 */
    private fun readTap(tapSamples: Int): Double {
        if (delayBuf.isEmpty()) return 0.0
        var idx = delayPos - tapSamples
        if (idx < 0) idx += delayBuf.size
        return delayBuf[idx]
    }

    private fun writeDelay(value: Double) {
        if (delayBuf.isEmpty()) return
        delayBuf[delayPos] = value
        delayPos++
        if (delayPos >= delayBuf.size) delayPos = 0
    }

    // ------------------------------------------------------------------ 缓冲

    private fun obtain(size: Int): ByteBuffer {
        while (spare.isNotEmpty()) {
            val b = spare.removeLast()
            if (b.capacity() >= size) {
                b.clear()
                b.limit(size)
                return b
            }
        }
        return ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder())
    }

    private fun recycle(buffer: ByteBuffer) {
        // 池子不需要太大：正常时序下同时在途的最多一两块
        if (spare.size < 4) {
            buffer.clear()
            spare.addLast(buffer)
        }
    }

    // ------------------------------------------------------------------ 系数

    private fun rebuildIfNeeded() {
        val rev = SoundProfile.revision
        if (rev == lastRevision) return
        val first = lastRevision < 0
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
        s++

        // 参数均衡器（第 7.1 口）：追加在图形 EQ 之后，未启用/空位写单位 biquad（输出严格直通）。
        val peq = SoundProfile.paramEq
        val peqOn = peq.enabled
        for (i in 0 until MAX_PARAM_BANDS) {
            val band = if (peqOn && i < peq.bands.size) peq.bands[i] else null
            if (band == null) {
                writeUnity(s)
            } else {
                val bc = designParametricBiquad(band, sampleRate)
                val k = s * 5
                coef[k] = bc.b0
                coef[k + 1] = bc.b1
                coef[k + 2] = bc.b2
                coef[k + 3] = bc.a1
                coef[k + 4] = bc.a2
            }
            s++
        }

        width = SoundProfile.width.toDouble().coerceIn(0.5, MAX_WIDTH.toDouble())
        widthComp = 1.0 / sqrt(max(1.0, width))
        space = SoundProfile.space.toDouble().coerceIn(0.0, 1.0)
        updateSpatialFlags()

        // 留余量：最大提升量的一半拿来衰减。加倍补偿会让「提升感」全没了，
        // 完全不补又让限制器一直在压、动态被吃光，取一半是听感与安全的折中。
        val maxBand = (gains.maxOrNull() ?: 0f).toDouble()
        val maxBoost = max(0.0, max(maxBand, SoundProfile.bassDb.toDouble())) +
            max(0.0, min(maxBand, SoundProfile.bassDb.toDouble())) * 0.5
        val paramPreampDb = if (peqOn) peq.preampDb.toDouble() else 0.0
        preGain = Math.pow(10.0, -maxBoost * 0.5 / 20.0) *
            Math.pow(10.0, (SoundProfile.replayGainDb.toDouble() + paramPreampDb) / 20.0)

        // 换风格：清滤波器状态，再淡入 3ms。
        // 不清的话新系数配旧状态会冲出非常大的第一下 —— 切风格「炸一下」就是这么来的。
        //
        // 拖滑块微调不清：那种变化每帧都在发生，清一次就等于打断一次声音，
        // 拖一下会听到上百次淡入（半响不响）。微调只换系数，状态保持连续才是对的。
        if (!first && !SoundProfile.tuningOnly) {
            z1.fill(0.0)
            z2.fill(0.0)
            limGain = 1.0
            rampTotal = (sampleRate * RAMP_SEC).toInt().coerceIn(32, 4096)
            rampRemain = rampTotal
        }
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
        writeSection(
            section,
            b0 = 1.0 + alpha * a,
            b1 = -2.0 * cosw,
            b2 = 1.0 - alpha * a,
            a0 = 1.0 + alpha / a,
            a1 = -2.0 * cosw,
            a2 = 1.0 - alpha / a,
        )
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
        writeSection(
            section,
            b0 = a * ((a + 1.0) - (a - 1.0) * cosw + beta),
            b1 = 2.0 * a * ((a - 1.0) - (a + 1.0) * cosw),
            b2 = a * ((a + 1.0) - (a - 1.0) * cosw - beta),
            a0 = (a + 1.0) + (a - 1.0) * cosw + beta,
            a1 = -2.0 * ((a - 1.0) + (a + 1.0) * cosw),
            a2 = (a + 1.0) + (a - 1.0) * cosw - beta,
        )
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
        // a0 为 0 或非有限值（采样率极低时可能出现）就退化成直通，绝不把坏系数写进滤镜
        if (a0 == 0.0 || !a0.isFinite() || !b0.isFinite() || !a1.isFinite() || !a2.isFinite()) {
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

    companion object {
        /** 限制器的目标天花板（-1dBFS）。 */
        private const val CEILING = 0.891

        /** 软膝起点。 */
        private const val KNEE = 0.85

        /** 限制器时间常数。attack 要快但不能是 0（0 会产生单样本硬拐，反而更脏）。 */
        private const val ATTACK_SEC = 0.0005
        private const val RELEASE_SEC = 0.100

        /** DC blocker 转折频率。 */
        private const val DC_HZ = 20.0

        /**
         * side 声道的低/高频分界。
         *
         * 150Hz 是母带处理里常用的分界：再低会把男声基频也算进「低频」而被单声道化，
         * 再高则低频单声道化起不到稳住声像的作用。
         */
        private const val SIDE_SPLIT_HZ = 150.0

        /** 参数切换时的淡入时长。 */
        private const val RAMP_SEC = 0.003

        /** 宽度上限：超过 1.45 后反相成分放大得过头，人声会被推塌。 */
        const val MAX_WIDTH = 1.45f
    }
}
