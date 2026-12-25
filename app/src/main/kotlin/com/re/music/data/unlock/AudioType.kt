package com.re.music.data.unlock

import com.re.music.data.util.DiagLog

/**
 * 从解密后的字节流嗅探真实音频格式。
 *
 * 为什么不能靠扩展名：`.mflac` 里可能装的是 MP3，`.qmc0` 也可能是 OGG。
 * 只有文件头说了算，这也决定了输出文件该叫什么后缀。
 *
 * 移植自 Flutter 版 `media_unlock/lib/src/core/audio_type.dart`，逻辑逐行对应。
 */
internal object AudioType {

    /** 需要更多头部字节才能判断（例如 ID3 标签后面才是帧头）。 */
    class NeedMoreHeader(val needed: Int) : Exception("need $needed bytes")

    private val MAGIC = mapOf(
        "fLaC" to "flac",
        "OggS" to "ogg",
        "FRM8" to "dff",
        "RIFF" to "wav",
        "MAC " to "ape",
    )

    private val BITRATES_MPEG1 = arrayOf(
        intArrayOf(0, 32, 64, 96, 128, 160, 192, 224, 256, 288, 320, 352, 384, 416, 448),
        intArrayOf(0, 32, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 384),
        intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320),
    )

    private val BITRATES_MPEG2 = arrayOf(
        intArrayOf(0, 32, 48, 56, 64, 80, 96, 112, 128, 144, 160, 176, 192, 224, 256),
        intArrayOf(0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160),
        intArrayOf(0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160),
    )

    private val SAMPLE_RATES = mapOf(
        0x3 to intArrayOf(44100, 48000, 32000),
        0x2 to intArrayOf(22050, 24000, 16000),
        0x0 to intArrayOf(11025, 12000, 8000),
    )

    private fun ascii(b: ByteArray, off: Int, len: Int): String {
        val sb = StringBuilder(len)
        for (i in 0 until len) {
            if (off + i >= b.size) break
            sb.append((b[off + i].toInt() and 0xFF).toChar())
        }
        return sb.toString()
    }

    private fun startsWith(b: ByteArray, off: Int, prefix: IntArray): Boolean {
        if (b.size < off + prefix.size) return false
        for (i in prefix.indices) {
            if ((b[off + i].toInt() and 0xFF) != prefix[i]) return false
        }
        return true
    }

    private fun u32(b: ByteArray, off: Int): Long =
        ((b[off].toLong() and 0xFF) shl 24) or
            ((b[off + 1].toLong() and 0xFF) shl 16) or
            ((b[off + 2].toLong() and 0xFF) shl 8) or
            (b[off + 3].toLong() and 0xFF)

    private fun syncSafeInt(b: ByteArray, off: Int): Int {
        for (i in 0 until 4) {
            if ((b[off + i].toInt() and 0x80) != 0) return 0
        }
        return ((b[off].toInt() and 0x7F) shl 21) or
            ((b[off + 1].toInt() and 0x7F) shl 14) or
            ((b[off + 2].toInt() and 0x7F) shl 7) or
            (b[off + 3].toInt() and 0x7F)
    }

    private fun id3OrApeSize(buf: ByteArray, offset: Int): Int {
        if (buf.size < offset + 10) throw NeedMoreHeader(offset + 10)
        if (startsWith(buf, offset, intArrayOf(0x54, 0x41, 0x47))) return 128 // TAG
        if (startsWith(buf, offset, intArrayOf(0x49, 0x44, 0x33))) {
            return 10 + syncSafeInt(buf, offset + 6)
        }
        if (startsWith(
                buf,
                offset,
                intArrayOf(0x41, 0x50, 0x45, 0x54, 0x41, 0x47, 0x45, 0x58), // APETAGEX
            )
        ) {
            if (buf.size < offset + 32) throw NeedMoreHeader(offset + 32)
            val extra = (buf[offset + 0x0C].toInt() and 0xFF) or
                ((buf[offset + 0x0D].toInt() and 0xFF) shl 8) or
                ((buf[offset + 0x0E].toInt() and 0xFF) shl 16) or
                ((buf[offset + 0x0F].toInt() and 0xFF) shl 24)
            return 32 + extra
        }
        return 0
    }

    fun headerMetadataSize(buf: ByteArray, start: Int = 0): Int {
        var offset = start
        for (i in 0 until 5) {
            val len = id3OrApeSize(buf, offset)
            if (len == 0) break
            offset += len
        }
        return offset
    }

    /** 解析 MP3 帧头，返回整帧长度；不是合法帧返回 null。 */
    private fun mp3FrameSize(h: Long): Int? {
        if ((h shr 21) and 0x7FF != 0x7FFL) return null
        val version = ((h shr 19) and 0x3).toInt()
        if (version == 0x1) return null
        val layer = ((h shr 17) and 0x3).toInt()
        if (layer == 0x0) return null
        val bitrateIdx = ((h shr 12) and 0xF).toInt()
        if (bitrateIdx == 0 || bitrateIdx == 15) return null
        val srIdx = ((h shr 10) and 0x3).toInt()
        if (srIdx == 0x3) return null
        val padding = ((h shr 9) and 0x1).toInt()

        val layerIndex = when (layer) {
            0x3 -> 0
            0x2 -> 1
            else -> 2
        }
        val chosen = if (version == 0x3) {
            BITRATES_MPEG1[layerIndex]
        } else {
            BITRATES_MPEG2[2]
        }
        val kbps = if (bitrateIdx < chosen.size) chosen[bitrateIdx] else 0
        if (kbps == 0) return null
        val sampleRate = SAMPLE_RATES[version]?.getOrNull(srIdx) ?: return null
        val bitrate = kbps * 1000L

        if (layer == 0x3) return (((12 * bitrate) / sampleRate) + padding).toInt() * 4
        if (version == 0x3) return (((144 * bitrate) / sampleRate) + padding).toInt()
        return (((72 * bitrate) / sampleRate) + padding).toInt()
    }

    /** 统计能连续串起来的 MP3 帧数，≥3 认为确实是 MP3。 */
    private fun mp3ChainLength(buf: ByteArray, base: Int, limit: Int): Int {
        val n = minOf(buf.size - base, limit)
        if (n < 4) return 0
        val next = IntArray(n)
        for (i in 0 until n - 4) {
            val h = u32(buf, base + i)
            val fs = mp3FrameSize(h)
            if (fs != null && fs > 0) next[i] = i + fs
        }
        var best = 0
        for (i in 0 until n - 4) {
            var cnt = 0
            var j = i
            while (j < n && next[j] != 0) {
                cnt++
                j = next[j]
            }
            if (cnt > best) best = cnt
        }
        return best
    }

    /** 在已给足数据的缓冲上判断格式；数据不够时抛 [NeedMoreHeader]。 */
    fun detectType(data: ByteArray): String {
        val offset = headerMetadataSize(data, 0)
        if (data.size < offset + 0x10) throw NeedMoreHeader(offset + 0x10)

        MAGIC[ascii(data, offset, 4)]?.let { return it }

        val h = u32(data, offset)
        if ((h and 0xFFF60000L) == 0xFFF00000L) return "aac"
        if (h == 0x1A45DFA3L) return "mka"

        if (mp3ChainLength(data, offset, 0x4000) >= 3) return "mp3"

        if (data.size - offset >= 12 && ascii(data, offset + 4, 4) == "ftyp") {
            val major = ascii(data, offset + 8, 4)
            if (major == "isom" || major == "iso2" || major == "MSNV") return "mp4"
            if (major == "NDAS") return "m4a"
            val major3 = ascii(data, offset + 8, 3)
            if (major3 == "M4A") return "m4a"
            if (major3 == "M4B") return "m4b"
            if (major3 == "mp4") return "mp4"
        }

        if (data.size < 4096) throw NeedMoreHeader(4096)
        return "bin"
    }

    /** 带自增长重试的格式嗅探，最终返回扩展名；认不出时返回 "bin"。 */
    fun detectExtension(data: ByteArray): String {
        var needed = 0x100
        var ext = "bin"
        while (needed != 0) {
            try {
                val slice = if (data.size >= needed) data.copyOfRange(0, needed) else data
                ext = detectType(slice)
                needed = 0
            } catch (e: NeedMoreHeader) {
                if (data.size >= e.needed && e.needed > 0) {
                    needed = e.needed
                } else {
                    needed = 0
                    ext = "bin"
                }
            } catch (e: RuntimeException) {
                needed = 0
                ext = "bin"
                DiagLog.event("unlock", "格式嗅探异常：${e.javaClass.simpleName}: ${e.message ?: "无消息"}")
            }
        }
        return ext
    }

    /** 快速判断一段字节看起来像不像音频（用于验证密钥是否正确）。 */
    fun looksLikeAudio(data: ByteArray): Boolean {
        if (data.size < 0x20) return false
        return try {
            detectType(data.copyOfRange(0, 0x20)) != "bin"
        } catch (e: NeedMoreHeader) {
            true // 有 ID3/APE 头说明确实是音频
        } catch (e: RuntimeException) {
            // 走到这里说明这段字节连头都认不出：换钥失败时会用它判「解出来的是不是噪声」，
            // 留痕才能区分「密钥错了」和「这文件本身就不是音频」。
            DiagLog.event("unlock", "音频头校验异常：${e.javaClass.simpleName}: ${e.message ?: "无消息"}")
            false
        }
    }
}
