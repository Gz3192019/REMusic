package com.re.music.data.library

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.charset.Charset

/**
 * 从音频文件标签里读 ReplayGain / R128 响度增益（v1.0.58）。
 *
 * 只读文件头 / 元数据区，不解码音频，纯 JVM 代码（不碰 Android API），方便单测。
 * 支持：
 * - MP3（ID3v2.2 / 2.3 / 2.4 的 `TXXX` 与 `RVA2`，以及无 ID3v2 时的 APEx 尾标签常见位置不处理）；
 * - FLAC（`VORBIS_COMMENT` 元数据块）；
 * - Ogg Vorbis / Ogg Opus（`vorbis` / `OpusTags` 注释头）；
 * - MP4 / M4A（`moov → udta → meta → ilst → ----` 自由表单项）。
 *
 * 键名统一按小写匹配：`replaygain_track_gain` / `replaygain_album_gain`，
 * 另外把 Opus 的 `r128_track_gain`（Q7.8 定点、相对 -23 LUFS）换算到 -18 LUFS 口径。
 * 任何读取失败都静默返回 null，绝不因为标签写坏而影响扫库。
 */
data class ReplayGainInfo(
    val trackGainDb: Float? = null,
    val albumGainDb: Float? = null,
) {
    /** 播放时采用的增益：曲目增益优先，没有就退回专辑增益。 */
    val preferredDb: Float? get() = trackGainDb ?: albumGainDb

    val isEmpty: Boolean get() = trackGainDb == null && albumGainDb == null
}

object ReplayGainTags {

    /** 元数据区最多读这么多字节，防止被坏标签长度拖进几十 MB 的读取。 */
    private const val MAX_TAG_BYTES = 2 * 1024 * 1024

    /** 读取文件里的响度标签；无标签或任何异常都返回 null。 */
    fun read(file: File): ReplayGainInfo? {
        if (!file.isFile || !file.canRead()) return null
        return try {
            if (file.length() < 8L) return null
            RandomAccessFile(file, "r").use { raf -> read(raf) }
        } catch (_: Throwable) {
            null
        }
    }

    /** 从已打开的随机读文件读；调用方负责关闭。 */
    fun read(raf: RandomAccessFile): ReplayGainInfo? = try {
        val len = raf.length()
        val head = readAt(raf, 0L, minOf(12L, len).toInt())
        when {
            head.size >= 10 && head[0] == 'I'.code.toByte() && head[1] == 'D'.code.toByte() && head[2] == '3'.code.toByte() ->
                parseId3(raf, len)
            head.size >= 4 && ascii(head, 0, 4) == "fLaC" -> parseFlac(raf, 0L, len)
            head.size >= 4 && ascii(head, 0, 4) == "OggS" -> parseOgg(raf, len)
            head.size >= 8 && ascii(head, 4, 4) == "ftyp" -> parseMp4(raf, len)
            else -> null
        }
    } catch (_: Throwable) {
        null
    }

    // ------------------------------------------------------------------ ID3v2

    private fun parseId3(raf: RandomAccessFile, fileLen: Long): ReplayGainInfo? {
        val h = readAt(raf, 0L, 10)
        if (h.size < 10 || h[0] != 'I'.code.toByte() || h[1] != 'D'.code.toByte() || h[2] != '3'.code.toByte()) return null
        val major = h[3].toInt() and 0xFF
        if (major !in 2..4) return null
        val flags = h[5].toInt() and 0xFF
        val tagSize = syncSafe(h, 6)
        if (tagSize <= 0) return null
        // 带 footer 时标签体不含 footer 的 10 字节，这里只读 body 区域
        val bodyLen = minOf(tagSize.toLong(), fileLen - 10L, MAX_TAG_BYTES.toLong()).toInt().coerceAtLeast(0)
        val body = readAt(raf, 10L, bodyLen)
        val end = body.size
        val out = Collector()
        val put = out.viaId3OrVorbis()
        var p = 0
        // v2.3 / v2.4 的扩展头：跳过（大小字段本身已含扩展头，直接解析会错位）
        if ((flags and 0x40) != 0 && major >= 3 && p + 4 <= end) {
            val extSize = if (major >= 4) syncSafe(body, 0) else beU32(body, 0)
            if (extSize in 4 until end) p += extSize
        }
        while (p < end) {
            if (body[p].toInt() == 0) break
            if (major == 2) {
                if (p + 6 > end) break
                val id = ascii(body, p, 3)
                val size = be24(body, p + 3)
                val dataStart = p + 6
                if (size <= 0 || dataStart + size > end) break
                if (id == "TXX") parseTxxx(body, dataStart, dataStart + size, put)
                p = dataStart + size
            } else {
                if (p + 10 > end) break
                val id = ascii(body, p, 4)
                if (id[0] == '\u0000') break
                val size = if (major >= 4) syncSafe(body, p + 4) else beU32(body, p + 4)
                val dataStart = p + 10
                if (size <= 0 || dataStart + size > end) break
                val dataEnd = dataStart + size
                when (id) {
                    "TXXX" -> parseTxxx(body, dataStart, dataEnd, put)
                    "RVA2" -> parseRva2(body, dataStart, dataEnd, out)
                }
                p = dataEnd
            }
        }
        return out.toInfo()
    }

    private fun parseTxxx(bytes: ByteArray, start: Int, end: Int, put: (String, String) -> Unit) {
        if (start >= end) return
        val enc = bytes[start].toInt() and 0xFF
        val (desc, valueStart) = readNullTerminated(bytes, start + 1, end, enc)
        if (valueStart > end) return
        val value = decodeText(bytes, valueStart, end, enc)
        put(desc, value)
    }

    /** ID3v2.3/2.4 的 RVA2：只取 master channel（类型 1），单位 1/512 dB。 */
    private fun parseRva2(bytes: ByteArray, start: Int, end: Int, out: Collector) {
        var p = start
        while (p < end && bytes[p].toInt() != 0) p++
        p++ // 跳过 identifier 末尾的 0
        while (p + 3 <= end) {
            val channel = bytes[p].toInt() and 0xFF
            p++
            val raw = ((bytes[p].toInt() and 0xFF) shl 8) or (bytes[p + 1].toInt() and 0xFF)
            val adj = if (raw >= 0x8000) raw - 0x10000 else raw
            p += 2
            if (p >= end) break
            val peakBits = bytes[p].toInt() and 0xFF
            p++
            p += (peakBits + 7) / 8
            if (channel == 1) {
                val db = adj / 512f
                if (out.track == null) out.track = db
                break
            }
        }
    }

    // ------------------------------------------------------------------ FLAC

    private fun parseFlac(raf: RandomAccessFile, start: Long, fileLen: Long): ReplayGainInfo? {
        var p = start + 4L
        var guard = 0
        while (p + 4L <= fileLen && guard++ < 64) {
            val h = readAt(raf, p, 4)
            if (h.size < 4) break
            val last = (h[0].toInt() and 0x80) != 0
            val type = h[0].toInt() and 0x7F
            val size = be24(h, 1)
            p += 4L
            if (size < 0 || p + size > fileLen) break
            if (type == 4) {
                val data = readAt(raf, p, minOf(size.toLong(), MAX_TAG_BYTES.toLong()).toInt())
                return parseVorbisCommentBlock(data, 0, data.size)
            }
            p += size
            if (last) break
        }
        return null
    }

    // ------------------------------------------------------------------ Ogg

    private fun parseOgg(raf: RandomAccessFile, fileLen: Long): ReplayGainInfo? {
        val packets = ArrayList<ByteArray>(3)
        var current = ByteArrayOutputStream()
        var off = 0L
        var pages = 0
        while (off + 27L <= fileLen && pages < 64 && packets.size < 3) {
            val h = readAt(raf, off, 27)
            if (h.size < 27 || ascii(h, 0, 4) != "OggS") break
            val segs = h[26].toInt() and 0xFF
            val table = readAt(raf, off + 27L, segs)
            if (table.size < segs) break
            var payloadSize = 0
            for (i in 0 until segs) payloadSize += table[i].toInt() and 0xFF
            // 300KB 以内才读正文；大封面页跳过，不影响前两个头包
            if (payloadSize > 300 * 1024) break
            val payload = readAt(raf, off + 27L + segs, payloadSize)
            if (payload.size < payloadSize) break
            var d = 0
            for (i in 0 until segs) {
                val lace = table[i].toInt() and 0xFF
                if (lace > 0) {
                    current.write(payload, d, lace)
                    d += lace
                }
                if (lace < 255) {
                    packets += current.toByteArray()
                    current = ByteArrayOutputStream()
                    if (packets.size >= 3) break
                }
            }
            off += 27L + segs + payloadSize
            pages++
        }
        if (packets.size < 2) return null
        val second = packets[1]
        // Vorbis: 0x03 "vorbis" + vorbis comment
        if (second.size > 7 && second[0].toInt() == 3 && ascii(second, 1, 6) == "vorbis") {
            return parseVorbisCommentBlock(second, 7, second.size)
        }
        // Opus: "OpusTags" + vorbis comment
        if (second.size > 8 && ascii(second, 0, 8) == "OpusTags") {
            return parseVorbisCommentBlock(second, 8, second.size)
        }
        return null
    }

    // ------------------------------------------------------------------ Vorbis comment

    private fun parseVorbisCommentBlock(bytes: ByteArray, start: Int, end: Int): ReplayGainInfo? {
        val out = Collector()
        var p = start
        if (p + 4 > end) return null
        val vendorLen = le32(bytes, p)
        p += 4
        if (vendorLen < 0 || p + vendorLen + 4 > end) return null
        p += vendorLen
        val count = le32(bytes, p)
        p += 4
        if (count < 0 || count > 4096) return null
        val put = out.viaId3OrVorbis()
        for (i in 0 until count) {
            if (p + 4 > end) break
            val len = le32(bytes, p)
            p += 4
            if (len <= 0 || p + len > end) break
            val entry = String(bytes, p, len, Charsets.UTF_8)
            p += len
            val eq = entry.indexOf('=')
            if (eq > 0) put(entry.substring(0, eq), entry.substring(eq + 1))
        }
        return out.toInfo()
    }

    // ------------------------------------------------------------------ MP4 / M4A

    private fun parseMp4(raf: RandomAccessFile, fileLen: Long): ReplayGainInfo? {
        val out = Collector()
        walkBoxes(raf, 0L, fileLen, 0, out)
        return out.toInfo()
    }

    private fun walkBoxes(raf: RandomAccessFile, start: Long, end: Long, depth: Int, out: Collector) {
        if (depth > 8) return
        var pos = start
        while (pos + 8L <= end) {
            val h = readAt(raf, pos, 8)
            if (h.size < 8) break
            var size = beU32(h, 0).toLong() and 0xFFFFFFFFL
            val type = ascii(h, 4, 4)
            var header = 8L
            if (size == 1L) {
                val big = readAt(raf, pos + 8L, 8)
                if (big.size < 8) break
                size = be64(big, 0)
                header = 16L
            } else if (size == 0L) {
                size = end - pos
            }
            if (size < header || pos + size > end) break
            val ps = pos + header
            val pe = pos + size
            when {
                type == "moov" || type == "udta" || type == "ilst" -> walkBoxes(raf, ps, pe, depth + 1, out)
                type == "meta" -> {
                    // ISO meta 是 FullBox：4 字节 version/flags 后才是子 box
                    walkBoxes(raf, ps + 4L, pe, depth + 1, out)
                }
                type == "----" -> parseFreeform(raf, ps, pe, out)
            }
            pos += size
        }
    }

    private fun parseFreeform(raf: RandomAccessFile, start: Long, end: Long, out: Collector) {
        var pos = start
        var name = ""
        var value = ""
        while (pos + 8L <= end) {
            val h = readAt(raf, pos, 8)
            if (h.size < 8) break
            val size = beU32(h, 0).toLong() and 0xFFFFFFFFL
            val type = ascii(h, 4, 4)
            if (size < 8L || pos + size > end) break
            val payloadLen = (size - 8L).coerceAtMost(64 * 1024L).toInt()
            val payload = readAt(raf, pos + 8L, payloadLen)
            when (type) {
                "name" -> if (payload.size > 4) name = String(payload, 4, payload.size - 4, Charsets.UTF_8).trim('\u0000')
                "data" -> if (payload.size > 8) value = String(payload, 8, payload.size - 8, Charsets.UTF_8).trim('\u0000')
            }
            pos += size
        }
        if (name.isNotEmpty() && value.isNotEmpty()) out.viaMp4()(name, value)
    }

    // ------------------------------------------------------------------ 标签汇总

    private class Collector {
        var track: Float? = null
        var album: Float? = null

        /** ID3 TXXX / Vorbis 注释里的标准键。 */
        fun viaId3OrVorbis(): (String, String) -> Unit = { key, value ->
            when (key.trim().lowercase()) {
                "replaygain_track_gain" -> parseGainValue(value)?.let { track = it }
                "replaygain_album_gain" -> parseGainValue(value)?.let { album = it }
                // Opus R128：Q7.8 定点、相对 -23 LUFS；换到 ReplayGain 的 -18 LUFS 基准要 +5 dB
                "r128_track_gain" -> parseGainValue(value)?.let { track = it / 256f + 5f }
            }
        }

        /** MP4 freeform 的 name 可能是任意大小写，只认带 replaygain 的键。 */
        fun viaMp4(): (String, String) -> Unit = { key, value ->
            val k = key.trim().lowercase()
            when {
                k.contains("replaygain_track_gain") || k == "replaygain_track_gain" ->
                    parseGainValue(value)?.let { track = it }
                k.contains("replaygain_album_gain") || k == "replaygain_album_gain" ->
                    parseGainValue(value)?.let { album = it }
            }
        }

        fun toInfo(): ReplayGainInfo? =
            if (track == null && album == null) null else ReplayGainInfo(track, album)
    }

    /** 解析「-7.25 dB」「+3.1dB」这类文本；只取第一个带符号小数（R128 的整数也能解析）。 */
    internal fun parseGainValue(raw: String): Float? {
        val m = GAIN_RE.find(raw) ?: return null
        val v = m.value.toFloatOrNull() ?: return null
        return if (v.isFinite()) v else null
    }

    private val GAIN_RE = Regex("[-+]?\\d+(?:\\.\\d+)?")

    // ------------------------------------------------------------------ 字节工具

    private fun readAt(raf: RandomAccessFile, offset: Long, len: Int): ByteArray {
        if (len <= 0 || offset < 0 || offset >= raf.length()) return ByteArray(0)
        val safeLen = minOf(len.toLong(), raf.length() - offset).toInt()
        val buf = ByteArray(safeLen)
        raf.seek(offset)
        raf.readFully(buf, 0, safeLen)
        return buf
    }

    private fun ascii(bytes: ByteArray, off: Int, len: Int): String =
        if (off < 0 || len < 0 || off + len > bytes.size) "" else String(bytes, off, len, Charsets.ISO_8859_1)

    private fun be24(bytes: ByteArray, off: Int): Int =
        ((bytes[off].toInt() and 0xFF) shl 16) or
            ((bytes[off + 1].toInt() and 0xFF) shl 8) or
            (bytes[off + 2].toInt() and 0xFF)

    private fun beU32(bytes: ByteArray, off: Int): Int =
        ((bytes[off].toInt() and 0xFF) shl 24) or
            ((bytes[off + 1].toInt() and 0xFF) shl 16) or
            ((bytes[off + 2].toInt() and 0xFF) shl 8) or
            (bytes[off + 3].toInt() and 0xFF)

    private fun le32(bytes: ByteArray, off: Int): Int =
        (bytes[off].toInt() and 0xFF) or
            ((bytes[off + 1].toInt() and 0xFF) shl 8) or
            ((bytes[off + 2].toInt() and 0xFF) shl 16) or
            ((bytes[off + 3].toInt() and 0xFF) shl 24)

    private fun be64(bytes: ByteArray, off: Int): Long {
        var v = 0L
        for (i in 0 until 8) v = (v shl 8) or (bytes[off + i].toLong() and 0xFF)
        return v
    }

    private fun syncSafe(bytes: ByteArray, off: Int): Int =
        ((bytes[off].toInt() and 0x7F) shl 21) or
            ((bytes[off + 1].toInt() and 0x7F) shl 14) or
            ((bytes[off + 2].toInt() and 0x7F) shl 7) or
            (bytes[off + 3].toInt() and 0x7F)

    private fun charsetOf(encoding: Int): Charset = when (encoding) {
        1 -> Charsets.UTF_16
        2 -> Charsets.UTF_16BE
        3 -> Charsets.UTF_8
        else -> Charsets.ISO_8859_1
    }

    private fun decodeText(bytes: ByteArray, start: Int, end: Int, encoding: Int): String {
        if (end <= start) return ""
        val cs = charsetOf(encoding)
        return try {
            String(bytes, start, end - start, cs)
        } catch (_: Throwable) {
            String(bytes, start, end - start, Charsets.ISO_8859_1)
        }
    }

    /** 读以空字符结尾的字符串，返回（文本，下一段起始位置）。UTF-16 按 2 字节对齐找 00 00。 */
    private fun readNullTerminated(bytes: ByteArray, start: Int, end: Int, encoding: Int): Pair<String, Int> {
        if (encoding == 1 || encoding == 2) {
            var p = start
            while (p + 1 < end) {
                if (bytes[p].toInt() == 0 && bytes[p + 1].toInt() == 0) {
                    return decodeText(bytes, start, p, encoding) to (p + 2)
                }
                p += 2
            }
            return decodeText(bytes, start, end, encoding) to end
        }
        var p = start
        while (p < end && bytes[p].toInt() != 0) p++
        return decodeText(bytes, start, p, encoding) to (if (p < end) p + 1 else end)
    }
}
