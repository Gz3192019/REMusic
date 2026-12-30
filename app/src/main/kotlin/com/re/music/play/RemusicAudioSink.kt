package com.re.music.play

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import com.re.music.data.util.DiagLog
import com.re.music.play.dsp.DspAudioProcessor
import com.re.music.quietly
import java.nio.ByteBuffer

/**
 * AudioSink 包装层。干两件事：
 *
 * 1. **诊断**：记下解码器交出来的真实格式（`pcm=` 是「位深有没有被砍」的唯一可靠证据）。
 * 2. **给高解析源补音效**：media3 的 `DefaultAudioSink.configure()` 里，浮点路径只挂
 *    `ToFloatPcmAudioProcessor`，**不加载自定义 AudioProcessor**；所以 24 位 / 浮点输入
 *    到不了 [DspAudioProcessor.queueInput]。但那几种数据会先经过
 *    [AudioSink.handleBuffer]——解码器输出之后、DefaultAudioSink 自己处理之前的拦截点。
 *    在这里用同一个 DSP 实例原地处理，等于把「直通」和「音效」两个原本互斥的选项合到了一起。
 *
 * 16 位输入仍然由 [DspAudioProcessor] 作为 AudioProcessor 处理，这里刻意不碰，
 * 否则会处理两遍（EQ 叠两次、限制器压两次）。
 *
 * 用 [ForwardingAudioSink] 而不是重写整个 AudioSink：默认实现全部转发，
 * 只覆盖三个方法，不会因为漏实现某个回调而改变播放行为。
 */
@OptIn(UnstableApi::class)
class RemusicAudioSink(
    sink: AudioSink,
    private val dsp: DspAudioProcessor,
    /**
     * 构建时传进来的 `enableFloatOutput`（= 高解析直通开关）。
     *
     * 这个标志决定 DefaultAudioSink 走哪条路，也就决定**我们自己该不该插手**：
     * - 开：24 位/浮点输入走浮点路径，自定义 AudioProcessor 不会被加载 → 必须由这里补处理；
     * - 关：DefaultAudioSink 把 24 位转成 16 位、走整数路径，[DspAudioProcessor] 已经作为
     *   AudioProcessor 挂在链上了 → 这里再处理一遍就是**双份音效**（EQ 抬两次、限制器压两次）。
     *
     * 之前没有这个判断，只要 pcm 是 24 位就处理，于是"关掉直通"的用户听到的是失真。
     */
    private val floatOutputEnabled: Boolean,
    /**
     * 交叉淡化包络增益（v1.0.122）：挂在 sink 出口原地缩放，16/24/32bit 与 float 路径都只乘一次；
     * 默认 gain=1 时零开销直通，不受 DefaultAudioSink 浮点路径跳过 AudioProcessor 链的影响。
     */
    private val crossfadeGain: CrossfadeGain? = null,
) : ForwardingAudioSink(sink) {

    private var encoding = C.ENCODING_INVALID
    private var channels = 0
    private var sampleRate = 0

    /** 与 DefaultAudioSink 的 `shouldUseFloatOutput` 对齐：只有这条边才需要 sink 层补。 */
    private fun handledHere(): Boolean =
        floatOutputEnabled && Util.isEncodingHighResolutionPcm(encoding)

    override fun configure(config: AudioSink.AudioSinkConfig) {
        // Media3 1.10+ 把 Format/bufferSize/channels 收进 AudioSinkConfig，ForwardingAudioSink 的旧三参 configure 已 final。
        val inputFormat = config.format
        encoding = inputFormat.pcmEncoding
        channels = inputFormat.channelCount
        sampleRate = inputFormat.sampleRate
        // 诊断不能反过来把播放搞挂：任何异常都吞掉，照常往下走
        quietly {
            val handled = handledHere()
            DiagLog.event(
                "sink",
                "解码输出 mime=${inputFormat.sampleMimeType ?: "-"} " +
                    "codecs=${inputFormat.codecs ?: "-"} " +
                    "sr=${inputFormat.sampleRate} ch=${inputFormat.channelCount} " +
                    "pcm=${pcmName(encoding)} " +
                    "bitrate=${inputFormat.bitrate} " +
                    "path=${when {
                        handled -> "直通+sink 层音效"
                        Util.isEncodingHighResolutionPcm(encoding) -> "直通已关，转 16 位走处理器音效"
                        else -> "处理器音效"
                    }}",
            )
        }
        super.configure(config)
    }

    override fun handleBuffer(
        buffer: ByteBuffer,
        presentationTimeUs: Long,
        encodedAccessUnitCount: Int,
    ): Boolean {
        // 只有「浮点路径 + 高解析输入」这一种组合才在 sink 层处理；
        // 其它情况 DSP 已经作为 AudioProcessor 跑过了（16 位源、或直通关掉后的 24 位源）。
        if (handledHere()) {
            when (encoding) {
                C.ENCODING_PCM_FLOAT -> {
                    dsp.attachDirect(sampleRate, channels)
                    dsp.processFloat(buffer)
                }
                C.ENCODING_PCM_24BIT -> {
                    dsp.attachDirect(sampleRate, channels)
                    dsp.processPacked24(buffer)
                }
                // 32 位整型（少数 WAV）也属于高解析，但 DSP 没有对应 IO 层：
                // 交给下面原样输出，宁可不染色，也不要按 24 位去解一份错的数据。
            }
        }
        // 交叉淡化增益在所有 DSP 之后、写 AudioTrack 之前统一乘一次（不动 Player.volume）
        crossfadeGain?.applyInPlace(buffer, encoding)
        return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
    }

    override fun flush() {
        dsp.resetDirect()
        super.flush()
    }

    override fun reset() {
        dsp.resetDirect()
        super.reset()
    }

    private fun pcmName(encoding: Int): String = when (encoding) {
        C.ENCODING_PCM_8BIT -> "8bit"
        C.ENCODING_PCM_16BIT -> "16bit"
        C.ENCODING_PCM_24BIT -> "24bit"
        C.ENCODING_PCM_32BIT -> "32bit"
        C.ENCODING_PCM_FLOAT -> "float"
        C.ENCODING_INVALID -> "未标注"
        else -> "未知($encoding)"
    }
}
