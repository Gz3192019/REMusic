package com.re.music.data.library

import android.media.MediaExtractor
import android.media.MediaFormat
import com.re.music.quietly
import java.io.File
import java.io.RandomAccessFile

/**
 * 一个本地音频文件的真实规格。
 *
 * 为什么要自己读文件头：`Track.format` 只有扩展名（FLAC / MP3），说明不了位深——
 * FLAC 是容器，16 位（CD 抓轨，绝大多数）和 24 位（Hi-Res）共用同一个后缀，
 * 差别写在 STREAMINFO 里。而 media3 的 [androidx.media3.common.Format] 对压缩音频
 * 也不带位深（那是解码之后才有的东西）。想知道「我这堆 flac 到底是不是 24 位」，
 * 只能把文件头读出来。
 *
 * 只读前几十个字节，不建解码器，纯 IO，可以放心在后台线程调。
 */
data class AudioQuality(
    /** 容器/编码：FLAC / WAV / MP3 / AAC ... */
    val container: String,
    /** 位深。有损格式没有这个概念，为 null。 */
    val bitDepth: Int?,
    /** 采样率 Hz。 */
    val sampleRate: Int?,
    val channels: Int?,
    /** 码率 kbps。无损格式通常不给（看位深和采样率就够了）。 */
    val bitrateKbps: Int?,
) {
    /** 「24 bit / 96 kHz」这类规格串，不知道的项直接省略。 */
    val spec: String
        get() = buildList {
            bitDepth?.let { add("$it bit") }
            sampleRate?.let { add("${formatHz(it)} kHz") }
            if (bitDepth == null && bitrateKbps != null) add("$bitrateKbps kbps")
        }.joinToString(" / ")

    /** 界面上一行：`FLAC · 24 bit / 96 kHz`。 */
    val summary: String
        get() = if (spec.isBlank()) container else "$container · $spec"

    /** 是否高解析（24 位及以上）。界面用它决定要不要高亮。 */
    val isHiRes: Boolean get() = (bitDepth ?: 0) >= 24

    companion object {
        fun formatHz(hz: Int): String {
            val k = hz / 1000.0
            return if (k % 1.0 == 0.0) k.toInt().toString() else String.format("%.1f", k)
        }
    }
}

object AudioQualityReader {

    /** 读不到就返回 null，界面显示「—」。任何异常都吞掉，不能因为读文件头把详情页搞崩。 */
    fun read(path: String?): AudioQuality? {
        if (path.isNullOrBlank()) return null
        val file = File(path)
        if (!file.isFile || file.length() < 16) return null
        return runCatching {
            when (file.extension.lowercase()) {
                "flac" -> readFlac(file)
                "wav", "wave" -> readWav(file)
                "mp3" -> readMp3(file)
                "m4a", "mp4", "aac", "alac" -> readViaExtractor(file)
                else -> readViaExtractor(file)
            }
        }.getOrNull()
    }

    // ---------------------------------------------------------------- FLAC

    /**
     * FLAC 的 `STREAMINFO` 是第一个 metadata block，34 字节，紧跟在 `fLaC` + 4 字节块头之后。
     *
     * 里面第 10..17 字节（相对 STREAMINFO 起点）是打包好的位域：
     * ```
     * 采样率   20 bit
     * 声道-1    3 bit
     * 位深-1    5 bit
     * 总采样数 36 bit
     * ```
     * 这个布局是 FLAC 规范写死的，不依赖任何设备实现。
     */
    private fun readFlac(file: File): AudioQuality? {
        RandomAccessFile(file, "r").use { raf ->
            val magic = ByteArray(4)
            raf.readFully(magic)
            if (String(magic, Charsets.US_ASCII) != "fLaC") return null

            val blockHeader = ByteArray(4)
            raf.readFully(blockHeader)
            // 低 7 位是块类型，0 = STREAMINFO；最高位是「最后一个块」标记
            if ((blockHeader[0].toInt() and 0x7F) != 0) return null

            val info = ByteArray(18)
            raf.readFully(info)

            val b10 = info[10].toInt() and 0xFF
            val b11 = info[11].toInt() and 0xFF
            val b12 = info[12].toInt() and 0xFF
            val b13 = info[13].toInt() and 0xFF

            val sampleRate = (b10 shl 12) or (b11 shl 4) or (b12 shr 4)
            val channels = ((b12 and 0x0E) shr 1) + 1
            val bitDepth = (((b12 and 0x01) shl 4) or (b13 shr 4)) + 1

            return AudioQuality(
                container = "FLAC",
                bitDepth = bitDepth.takeIf { it in 4..32 },
                sampleRate = sampleRate.takeIf { it in 8000..768000 },
                channels = channels,
                bitrateKbps = null,
            )
        }
    }

    // ----------------------------------------------------------------- WAV

    private fun readWav(file: File): AudioQuality? {
        RandomAccessFile(file, "r").use { raf ->
            val head = ByteArray(12)
            raf.readFully(head)
            if (String(head, 0, 4, Charsets.US_ASCII) != "RIFF") return null
            if (String(head, 8, 4, Charsets.US_ASCII) != "WAVE") return null

            while (raf.filePointer + 8 <= raf.length()) {
                val hdr = ByteArray(8)
                raf.readFully(hdr)
                val id = String(hdr, 0, 4, Charsets.US_ASCII)
                val size = leInt(hdr, 4)
                if (size < 0) return null
                if (id == "fmt ") {
                    val fmt = ByteArray(minOf(size, 16))
                    raf.readFully(fmt)
                    if (fmt.size < 16) return null
                    val channels = leShort(fmt, 2)
                    val sampleRate = leInt(fmt, 4)
                    val bits = leShort(fmt, 14)
                    return AudioQuality(
                        container = "WAV",
                        bitDepth = bits.takeIf { it in 4..64 },
                        sampleRate = sampleRate.takeIf { it in 8000..768000 },
                        channels = channels.takeIf { it > 0 },
                        bitrateKbps = null,
                    )
                }
                // chunk 按偶数字节对齐
                raf.seek(raf.filePointer + size + (size and 1))
            }
        }
        return null
    }

    // ----------------------------------------------------------------- MP3

    /** MP3 帧头。码率表按 MPEG 版本 × 层，这里只需要 Layer III（现实里几乎全是它）。 */
    private fun readMp3(file: File): AudioQuality? {
        RandomAccessFile(file, "r").use { raf ->
            var start = 0L
            if (raf.length() >= 10) {
                val id3 = ByteArray(10)
                raf.readFully(id3)
                if (id3[0] == 'I'.code.toByte() && id3[1] == 'D'.code.toByte() && id3[2] == '3'.code.toByte()) {
                    // ID3v2 头里的长度是 synchsafe（每字节只用低 7 位）
                    val size = ((id3[6].toInt() and 0x7F) shl 21) or
                        ((id3[7].toInt() and 0x7F) shl 14) or
                        ((id3[8].toInt() and 0x7F) shl 7) or
                        (id3[9].toInt() and 0x7F)
                    start = 10L + size
                }
            }
            raf.seek(start)
            val buf = ByteArray(8192)
            val n = raf.read(buf)
            var i = 0
            while (i + 4 <= n) {
                if ((buf[i].toInt() and 0xFF) == 0xFF && (buf[i + 1].toInt() and 0xE0) == 0xE0) {
                    val h = ((buf[i].toInt() and 0xFF) shl 24) or
                        ((buf[i + 1].toInt() and 0xFF) shl 16) or
                        ((buf[i + 2].toInt() and 0xFF) shl 8) or
                        (buf[i + 3].toInt() and 0xFF)
                    parseMp3Header(h)?.let { return it }
                }
                i++
            }
        }
        return null
    }

    private fun parseMp3Header(h: Int): AudioQuality? {
        val versionBits = (h shr 19) and 0x03 // 3=MPEG1, 2=MPEG2, 0=MPEG2.5
        val layerBits = (h shr 17) and 0x03 // 1=Layer3
        val brIndex = (h shr 12) and 0x0F
        val srIndex = (h shr 10) and 0x03
        if (brIndex == 0 || brIndex == 0x0F || srIndex == 0x03 || versionBits == 1) return null
        if (layerBits != 1) return null

        val mpeg1 = versionBits == 3
        val bitrate = if (mpeg1) {
            intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 0)[brIndex]
        } else {
            intArrayOf(0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160, 0)[brIndex]
        }
        val sampleRate = when (versionBits) {
            3 -> intArrayOf(44100, 48000, 32000)[srIndex]
            2 -> intArrayOf(22050, 24000, 16000)[srIndex]
            else -> intArrayOf(11025, 12000, 8000)[srIndex]
        }
        if (bitrate == 0) return null
        return AudioQuality(
            container = "MP3",
            bitDepth = null,
            sampleRate = sampleRate,
            channels = null,
            bitrateKbps = bitrate,
        )
    }

    // ------------------------------------------------------- 其它容器兜底

    /**
     * m4a / alac / aac 等容器格式太碎（mp4 box 递归），交给系统的 [MediaExtractor] 解析，
     * 它只读容器不建解码器，开销很小。拿不到位深（压缩音频本来就没有）。
     */
    private fun readViaExtractor(file: File): AudioQuality? {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(file.absolutePath)
            if (extractor.trackCount <= 0) return null
            val fmt = extractor.getTrackFormat(0)
            val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
            val sampleRate = fmt.intOrNull(MediaFormat.KEY_SAMPLE_RATE)
            val channels = fmt.intOrNull(MediaFormat.KEY_CHANNEL_COUNT)
            val bitrate = fmt.intOrNull(MediaFormat.KEY_BIT_RATE)
            AudioQuality(
                container = containerOf(mime, file.extension),
                bitDepth = null,
                sampleRate = sampleRate,
                channels = channels,
                bitrateKbps = bitrate?.takeIf { it > 0 }?.let { it / 1000 },
            )
        } catch (_: Throwable) {
            null
        } finally {
            quietly { extractor.release() }
        }
    }

    private fun containerOf(mime: String, ext: String): String = when {
        mime.contains("alac") -> "ALAC"
        mime.contains("flac") -> "FLAC"
        mime.contains("mp4a") || mime.contains("aac") -> "AAC"
        mime.contains("opus") -> "OPUS"
        mime.contains("vorbis") -> "VORBIS"
        mime.contains("mpeg") -> "MP3"
        ext.isNotBlank() -> ext.uppercase()
        else -> "音频"
    }

    private fun MediaFormat.intOrNull(key: String): Int? =
        if (containsKey(key)) runCatching { getInteger(key) }.getOrNull() else null

    private fun leShort(b: ByteArray, off: Int): Int =
        (b[off].toInt() and 0xFF) or ((b[off + 1].toInt() and 0xFF) shl 8)

    private fun leInt(b: ByteArray, off: Int): Int =
        (b[off].toInt() and 0xFF) or
            ((b[off + 1].toInt() and 0xFF) shl 8) or
            ((b[off + 2].toInt() and 0xFF) shl 16) or
            ((b[off + 3].toInt() and 0xFF) shl 24)
}
