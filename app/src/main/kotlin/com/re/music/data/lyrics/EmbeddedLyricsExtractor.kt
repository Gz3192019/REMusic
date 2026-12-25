package com.re.music.data.lyrics

import java.io.File
import java.io.RandomAccessFile
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets

/**
 * 从本地音频文件里读内嵌歌词（v1.0.87）。
 *
 * 参考 YumaPlayer 的 `EmbeddedLyricsExtractor` 的格式覆盖，但实现独立：
 * - ID3v2：USLT（非同步）/ SYLT（同步，毫秒时间戳）
 * - MP4 / M4A：`©lyr`
 * - FLAC / Ogg / Opus：Vorbis Comment 的 `LYRICS` / `UNSYNCEDLYRICS` / `SYNCEDLYRICS`
 *
 * 约束：
 * - 只用 `RandomAccessFile` 做有界读取，不整首读完；解析失败返回 null，绝不抛到播放链路；
 * - 只返回带时间轴、能被 `LyricsLoader.parseText` 解析出行的内容；纯文本歌词暂不接，
 *   避免把整段未打轴的文字当成同步歌词去自动滚动。
 */
object EmbeddedLyricsExtractor {

    private const val MAX_ID3_TAG_BYTES = 4 * 1024 * 1024
    private const val MAX_OGG_SCAN = 2 * 1024 * 1024
    private const val MAX_METADATA_BYTES = 2 * 1024 * 1024
    private const val MAX_MP4_DEPTH = 6
    private const val MAX_MP4_BOXES = 4096L

    private val GB18030: Charset = runCatching { Charset.forName("GB18030") }
        .getOrDefault(StandardCharsets.ISO_8859_1)

    fun extract(path: String): String? {
        if (path.isBlank()) return null
        val file = File(path)
        if (!file.isFile || file.length() < 12L) return null
        return runCatching {
            val head = ByteArray(12)
            RandomAccessFile(file, "r").use { raf ->
                val read = raf.read(head)
                if (read < 4) return@use null
                when {
                    head.startsWithAscii("ID3") -> extractId3(file)
                    head.startsWithAscii("fLaC") -> extractFlac(file)
                    head.startsWithAscii("OggS") -> extractOgg(file)
                    read >= 8 && head.ascii(4, 4) == "ftyp" -> extractMp4(file)
                    else -> {
                        // 有些封装把 ID3 放在别的容器前面，仍尝试一次；MP4 没有 ftyp 时按扩展名兜底
                        extractId3(file) ?: if (file.extension.lowercase() in MP4_EXTENSIONS) extractMp4(file) else null
                    }
                }
            }
        }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }
    }

    // ---------------- ID3v2 ----------------

    private fun extractId3(file: File): String? = RandomAccessFile(file, "r").use { raf ->
        if (raf.length() < 10L) return@use null
        val header = ByteArray(10)
        raf.readFully(header)
        if (!header.startsWithAscii("ID3")) return@use null
        val version = header[3].toInt() and 0xFF
        if (version !in 2..4) return@use null
        val flags = header[5].toInt() and 0xFF
        val declaredSize = synchsafeSize(header, 6)
        if (declaredSize <= 0) return@use null
        val tagSize = declaredSize.coerceAtMost(MAX_ID3_TAG_BYTES)
        val body = ByteArray(tagSize)
        var read = 0
        while (read < tagSize) {
            val n = raf.read(body, read, tagSize - read)
            if (n <= 0) break
            read += n
        }
        if (read <= 0) return@use null
        val bytes = if (flags and 0x80 != 0) removeUnsynchronization(body.copyOf(read)) else body.copyOf(read)
        parseId3Frames(bytes, version)
    }

    private fun parseId3Frames(bytes: ByteArray, version: Int): String? {
        var offset = 0
        var synced: String? = null
        var unsynced: String? = null
        val headerSize = if (version == 2) 6 else 10
        while (offset + headerSize <= bytes.size) {
            val idLen = if (version == 2) 3 else 4
            val id = bytes.ascii(offset, idLen)
            if (id.isBlank() || id[0] == '\u0000') break
            val size = when {
                version == 2 -> ((bytes[offset + 3].toInt() and 0xFF) shl 16) or
                    ((bytes[offset + 4].toInt() and 0xFF) shl 8) or
                    (bytes[offset + 5].toInt() and 0xFF)
                version == 4 -> synchsafeSize(bytes, offset + 4)
                else -> int32(bytes, offset + 4)
            }
            if (size <= 0 || offset + headerSize + size > bytes.size) break
            val payload = bytes.copyOfRange(offset + headerSize, offset + headerSize + size)
            when (id) {
                "USLT", "ULT" -> unsynced = decodeUnsynchronizedLyricsFrame(payload) ?: unsynced
                "SYLT", "SLT" -> synced = decodeSynchronizedLyricsFrame(payload) ?: synced
            }
            offset += headerSize + size
        }
        return synced?.takeIf { it.isNotBlank() } ?: unsynced?.takeIf { it.isNotBlank() }
    }

    private fun decodeUnsynchronizedLyricsFrame(bytes: ByteArray): String? {
        if (bytes.size < 5) return null
        val encoding = bytes[0].toInt() and 0xFF
        val descriptorEnd = findTerminator(bytes, 4, encoding) ?: return null
        val textStart = descriptorEnd + terminatorLength(encoding)
        if (textStart >= bytes.size) return null
        return decodeId3Text(bytes, textStart, bytes.size - textStart, encoding)
    }

    /**
     * SYLT 结构：encoding(1) language(3) timestampFormat(1) contentType(1) descriptor(terminated)，
     * 之后重复「text(terminated) + timestamp(4)」。只接受 timestampFormat=2（毫秒）。
     */
    private fun decodeSynchronizedLyricsFrame(bytes: ByteArray): String? {
        if (bytes.size < 6) return null
        val encoding = bytes[0].toInt() and 0xFF
        val timestampFormat = bytes[4].toInt() and 0xFF
        if (timestampFormat != 2) return null
        val descriptorEnd = findTerminator(bytes, 6, encoding) ?: return null
        var offset = descriptorEnd + terminatorLength(encoding)
        val out = StringBuilder()
        var guard = 0
        while (offset < bytes.size && guard++ < 10_000) {
            val textEnd = findTerminator(bytes, offset, encoding) ?: break
            val text = decodeId3Text(bytes, offset, textEnd - offset, encoding).trim()
            val tsStart = textEnd + terminatorLength(encoding)
            if (tsStart + 4 > bytes.size) break
            val timeMs = int32(bytes, tsStart).toLong() and 0xFFFFFFFFL
            if (text.isNotEmpty()) {
                out.append(lrcTimestamp(timeMs)).append(text).append('\n')
            }
            offset = tsStart + 4
        }
        return out.toString().trim().takeIf { it.isNotEmpty() }
    }

    private fun findTerminator(bytes: ByteArray, start: Int, encoding: Int): Int? {
        val wide = encoding == 1 || encoding == 2
        if (!wide) {
            var i = start
            while (i < bytes.size) {
                if (bytes[i].toInt() == 0) return i
                i++
            }
            return null
        }
        var i = start
        while (i + 1 < bytes.size) {
            if (bytes[i].toInt() == 0 && bytes[i + 1].toInt() == 0 && (i - start) % 2 == 0) return i
            i += 2
        }
        return null
    }

    private fun terminatorLength(encoding: Int): Int = if (encoding == 1 || encoding == 2) 2 else 1

    private fun decodeId3Text(bytes: ByteArray, start: Int, length: Int, encoding: Int): String {
        if (length <= 0) return ""
        val raw = bytes.copyOfRange(start, start + length)
        val charset = when (encoding) {
            1 -> StandardCharsets.UTF_16
            2 -> StandardCharsets.UTF_16BE
            3 -> StandardCharsets.UTF_8
            else -> if (raw.any { (it.toInt() and 0xFF) >= 0x80 }) GB18030 else StandardCharsets.ISO_8859_1
        }
        return String(raw, charset)
            .replace("\uFEFF", "")
            .trimEnd('\u0000')
            .trim()
    }

    private fun removeUnsynchronization(raw: ByteArray): ByteArray {
        val out = ByteArray(raw.size)
        var w = 0
        var i = 0
        while (i < raw.size) {
            out[w++] = raw[i]
            if (raw[i].toInt() == 0xFF && i + 1 < raw.size && raw[i + 1].toInt() == 0) {
                i += 2
            } else {
                i++
            }
        }
        return out.copyOf(w)
    }

    // ---------------- FLAC ----------------

    private fun extractFlac(file: File): String? = RandomAccessFile(file, "r").use { raf ->
        if (raf.length() < 8L) return@use null
        raf.seek(4)
        val header = ByteArray(4)
        while (true) {
            if (raf.read(header) < 4) break
            val last = (header[0].toInt() and 0x80) != 0
            val type = header[0].toInt() and 0x7F
            val length = ((header[1].toInt() and 0xFF) shl 16) or
                ((header[2].toInt() and 0xFF) shl 8) or
                (header[3].toInt() and 0xFF)
            val dataStart = raf.filePointer
            if (type == 4) {
                val bytes = readBounded(raf, length)
                return@use parseVorbisComment(bytes)
            }
            val next = dataStart + length
            if (next <= dataStart || next >= raf.length()) break
            raf.seek(next)
            if (last) break
        }
        null
    }

    private fun parseVorbisComment(bytes: ByteArray): String? {
        if (bytes.size < 8) return null
        var p = 0
        val vendorLen = u32le(bytes, p)?.toInt()?.coerceAtLeast(0) ?: return null
        p += 4
        if (p + vendorLen > bytes.size) return null
        p += vendorLen
        if (p + 4 > bytes.size) return null
        val count = u32le(bytes, p)?.toInt()?.coerceAtLeast(0) ?: return null
        p += 4
        var synced: String? = null
        var plain: String? = null
        var i = 0
        while (i < count && i < 4096 && p + 4 <= bytes.size) {
            val len = u32le(bytes, p)?.toInt()?.coerceAtLeast(0) ?: break
            p += 4
            if (len <= 0 || p + len > bytes.size) break
            val entry = String(bytes, p, len, StandardCharsets.UTF_8)
            p += len
            val eq = entry.indexOf('=')
            if (eq <= 0) continue
            val key = entry.substring(0, eq).trim().uppercase()
            val value = entry.substring(eq + 1).trim()
            if (value.isBlank()) continue
            when (key) {
                "SYNCEDLYRICS" -> synced = synced ?: value
                "LYRICS", "UNSYNCEDLYRICS", "LYRIC" -> plain = plain ?: value
            }
            i++
        }
        return synced ?: plain
    }

    // ---------------- Ogg / Opus ----------------

    private fun extractOgg(file: File): String? = RandomAccessFile(file, "r").use { raf ->
        val size = minOf(raf.length(), MAX_OGG_SCAN.toLong()).toInt()
        if (size <= 0) return@use null
        val bytes = ByteArray(size)
        var read = 0
        while (read < size) {
            val n = raf.read(bytes, read, size - read)
            if (n <= 0) break
            read += n
        }
        val vorbisMagic = byteArrayOf(0x03, 'v'.code.toByte(), 'o'.code.toByte(), 'r'.code.toByte(), 'b'.code.toByte(), 'i'.code.toByte(), 's'.code.toByte())
        val opusMagic = "OpusTags".toByteArray(StandardCharsets.US_ASCII)
        val start = indexOf(bytes, vorbisMagic, 0, read).takeIf { it >= 0 }?.plus(vorbisMagic.size)
            ?: indexOf(bytes, opusMagic, 0, read).takeIf { it >= 0 }?.plus(opusMagic.size)
            ?: return@use null
        if (start >= read) return@use null
        parseVorbisComment(bytes.copyOfRange(start, read))
    }

    // ---------------- MP4 / M4A ----------------

    private fun extractMp4(file: File): String? = RandomAccessFile(file, "r").use { raf ->
        val boxes = longArrayOf(0L)
        findMp4Lyrics(raf, 0L, raf.length(), 0, boxes)
    }

    private fun findMp4Lyrics(
        raf: RandomAccessFile,
        start: Long,
        end: Long,
        depth: Int,
        boxes: LongArray,
    ): String? {
        if (depth > MAX_MP4_DEPTH || start < 0 || start + 8 > end) return null
        var offset = start
        while (offset + 8 <= end) {
            if (++boxes[0] > MAX_MP4_BOXES) return null
            val header = ByteArray(8)
            raf.seek(offset)
            if (raf.read(header) < 8) return null
            var size = u32(header, 0)
            val type = header.ascii(4, 4)
            var headerLen = 8
            if (size == 1L) {
                if (offset + 16 > end) return null
                val ext = ByteArray(8)
                raf.readFully(ext)
                size = int64(ext, 0)
                headerLen = 16
            } else if (size == 0L) {
                size = end - offset
            }
            if (size < headerLen || offset + size > end) return null
            val dataStart = offset + headerLen
            val dataEnd = offset + size
            if (type == "©lyr") {
                val text = readMp4DataText(raf, dataStart, dataEnd)
                if (!text.isNullOrBlank()) return text
            } else if (type in MP4_CONTAINERS) {
                val childStart = if (type == "meta") dataStart + 4 else dataStart
                if (childStart < dataEnd) {
                    val found = findMp4Lyrics(raf, childStart, dataEnd, depth + 1, boxes)
                    if (found != null) return found
                }
            }
            offset += size
        }
        return null
    }

    private fun readMp4DataText(raf: RandomAccessFile, start: Long, end: Long): String? {
        var offset = start
        while (offset + 8 <= end) {
            val header = ByteArray(8)
            raf.seek(offset)
            if (raf.read(header) < 8) return null
            val size = u32(header, 0)
            val type = header.ascii(4, 4)
            if (size < 8 || offset + size > end) return null
            if (type == "data") {
                val payloadStart = offset + 8
                val payloadLen = (offset + size - payloadStart).toInt()
                if (payloadLen < 8) return null
                val payload = ByteArray(payloadLen)
                raf.seek(payloadStart)
                raf.readFully(payload)
                val dataType = int32(payload, 0)
                val charset = when (dataType) {
                    2 -> StandardCharsets.UTF_16BE
                    else -> StandardCharsets.UTF_8
                }
                return String(payload, 8, payloadLen - 8, charset)
                    .replace("\uFEFF", "")
                    .trimEnd('\u0000')
                    .trim()
            }
            offset += size
        }
        // 少数封装把 ©lyr 直接当文本盒子放，没有 data 子盒
        if (end - start in 1..MAX_METADATA_BYTES) {
            val raw = readBounded(raf, (end - start).toInt())
            return String(raw, StandardCharsets.UTF_8).replace("\uFEFF", "").trimEnd('\u0000').trim()
        }
        return null
    }

    // ---------------- helpers ----------------

    private fun readBounded(raf: RandomAccessFile, length: Int): ByteArray {
        val cap = length.coerceIn(0, MAX_METADATA_BYTES)
        val bytes = ByteArray(cap)
        var read = 0
        while (read < cap) {
            val n = raf.read(bytes, read, cap - read)
            if (n <= 0) break
            read += n
        }
        return if (read == cap) bytes else bytes.copyOf(read)
    }

    private fun lrcTimestamp(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        val min = safe / 60_000L
        val sec = (safe % 60_000L) / 1000L
        val centis = (safe % 1000L) / 10L
        return "[%02d:%02d.%02d]".format(min, sec, centis)
    }

    private fun indexOf(haystack: ByteArray, needle: ByteArray, from: Int, to: Int): Int {
        if (needle.isEmpty() || from + needle.size > to) return -1
        outer@ for (i in from..(to - needle.size)) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return i
        }
        return -1
    }

    private fun ByteArray.startsWithAscii(prefix: String): Boolean {
        if (size < prefix.length) return false
        for (i in prefix.indices) if (this[i].toInt() != prefix[i].code) return false
        return true
    }

    private fun ByteArray.ascii(offset: Int, length: Int): String {
        if (offset < 0 || length <= 0 || offset + length > size) return ""
        return String(this, offset, length, StandardCharsets.ISO_8859_1)
    }

    private fun synchsafeSize(bytes: ByteArray, offset: Int): Int {
        if (offset + 4 > bytes.size) return 0
        return ((bytes[offset].toInt() and 0x7F) shl 21) or
            ((bytes[offset + 1].toInt() and 0x7F) shl 14) or
            ((bytes[offset + 2].toInt() and 0x7F) shl 7) or
            (bytes[offset + 3].toInt() and 0x7F)
    }

    private fun int32(bytes: ByteArray, offset: Int): Int {
        if (offset + 4 > bytes.size) return 0
        return ((bytes[offset].toInt() and 0xFF) shl 24) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
            (bytes[offset + 3].toInt() and 0xFF)
    }

    private fun u32(bytes: ByteArray, offset: Int): Long = int32(bytes, offset).toLong() and 0xFFFFFFFFL

    private fun u32le(bytes: ByteArray, offset: Int): Long? {
        if (offset + 4 > bytes.size) return null
        return ((bytes[offset].toLong() and 0xFF)) or
            ((bytes[offset + 1].toLong() and 0xFF) shl 8) or
            ((bytes[offset + 2].toLong() and 0xFF) shl 16) or
            ((bytes[offset + 3].toLong() and 0xFF) shl 24)
    }

    private fun int64(bytes: ByteArray, offset: Int): Long {
        if (offset + 8 > bytes.size) return 0L
        var value = 0L
        for (i in 0 until 8) value = (value shl 8) or (bytes[offset + i].toLong() and 0xFF)
        return value
    }

    private val MP4_EXTENSIONS = setOf("m4a", "mp4", "m4b", "mov", "3gp")
    private val MP4_CONTAINERS = setOf("moov", "udta", "meta", "ilst")
}
