package com.re.music.play

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import com.re.music.data.DiagLog

/**
 * 只做一件事：把「播放器交给音频输出层的格式」记进诊断日志。
 *
 * 起因是一个反复出现的争论——「我们的源很多是 flac，位深到底有没有被砍」。
 * 光看文件后缀答不了：flac 是容器，位深写在 STREAMINFO 里，可能是 16 位（CD 抓轨，
 * 绝大多数）也可能是 24 位（Hi-Res）。而 media3 对非 raw 音频是按
 * [androidx.media3.common.MimeTypes.getEncoding] 推编码的，FLAC 一律当 16 位处理；
 * MediaCodec 的 FLAC 解码器在多数机型上也只输出 16 位。
 *
 * 与其猜，不如把这一行记下来：装好后放一首 flac，连点版本号抓日志，
 * `[sink]` 那条就是解码器交出来的真实格式。`pcm=未标注` 说明容器没写位深，
 * 此时以 [com.re.music.play.dsp.DspAudioProcessor] 的 `[dsp] configure` 那条为准
 * ——它记录的是处理链真正收到的 PCM 编码。
 *
 * 用 [ForwardingAudioSink] 包一层而不是重写 AudioSink：默认实现全部转发，
 * 只覆盖 [configure] 一个方法，不会因为漏实现某个回调而改变播放行为。
 */
@OptIn(UnstableApi::class)
class DiagAudioSink(sink: AudioSink) : ForwardingAudioSink(sink) {

    override fun configure(
        inputFormat: Format,
        specifiedBufferSize: Int,
        outputChannels: IntArray?,
    ) {
        // 诊断不能反过来把播放搞挂：任何异常都吞掉，照常往下走
        runCatching {
            // 高解析 PCM（24/32 位或浮点）会走 DefaultAudioSink 的浮点路径，
            // 那条路径不加载自定义处理器 —— 也就是音效在这首歌上不生效。
            // 把结论直接写进日志，省得以后又从「音效怎么没反应」开始猜。
            val hiRes = Util.isEncodingHighResolutionPcm(inputFormat.pcmEncoding)
            DiagLog.event(
                "sink",
                "解码输出 mime=${inputFormat.sampleMimeType ?: "-"} " +
                    "codecs=${inputFormat.codecs ?: "-"} " +
                    "sr=${inputFormat.sampleRate} ch=${inputFormat.channelCount} " +
                    "pcm=${pcmName(inputFormat.pcmEncoding)} " +
                    "bitrate=${inputFormat.bitrate} " +
                    "path=${if (hiRes) "直通(音效不生效)" else "音效路径"}",
            )
        }
        super.configure(inputFormat, specifiedBufferSize, outputChannels)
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
