package com.re.music.play

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import com.re.music.data.DiagLog
import com.re.music.play.dsp.DspAudioProcessor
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
) : ForwardingAudioSink(sink) {

    private var encoding = C.ENCODING_INVALID
    private var channels = 0
    private var sampleRate = 0

    override fun configure(
        inputFormat: Format,
        specifiedBufferSize: Int,
        outputChannels: IntArray?,
    ) {
        encoding = inputFormat.pcmEncoding
        channels = inputFormat.channelCount
        sampleRate = inputFormat.sampleRate
        // 诊断不能反过来把播放搞挂：任何异常都吞掉，照常往下走
        runCatching {
            val hiRes = Util.isEncodingHighResolutionPcm(encoding)
            DiagLog.event(
                "sink",
                "解码输出 mime=${inputFormat.sampleMimeType ?: "-"} " +
                    "codecs=${inputFormat.codecs ?: "-"} " +
                    "sr=${inputFormat.sampleRate} ch=${inputFormat.channelCount} " +
                    "pcm=${pcmName(encoding)} " +
                    "bitrate=${inputFormat.bitrate} " +
                    "path=${if (hiRes) "直通+音效" else "音效路径"}",
            )
        }
        super.configure(inputFormat, specifiedBufferSize, outputChannels)
    }

    override fun handleBuffer(
        buffer: ByteBuffer,
        presentationTimeUs: Long,
        encodedAccessUnitCount: Int,
    ): Boolean {
        when (encoding) {
            C.ENCODING_PCM_FLOAT -> {
                dsp.attachDirect(sampleRate, channels)
                dsp.processFloat(buffer)
            }
            C.ENCODING_PCM_24BIT -> {
                dsp.attachDirect(sampleRate, channels)
                dsp.processPacked24(buffer)
            }
        }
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
