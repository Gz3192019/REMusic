package com.re.music.data.unlock

import java.nio.charset.StandardCharsets

/**
 * 喜马拉雅 .xm 解密。
 *
 * `.xm` 是**喜马拉雅**的加密音频格式（虾米 2021 年已停服，没有这套格式）。
 * 文件本身是带 ID3v2 头的容器：
 *
 *   [ID3v2 帧：TIT2/TRCK/TSRC/TSSE/TSIZ/...] + [密文(TSIZ 长度)] + [尾部明文]
 *
 * 三段解密：
 *   1. AES-256-CBC，固定 key，IV 取 TSRC(ISRC) 的 hex；解完只取开头的可打印 ASCII
 *   2. 该 ASCII 是 base64 → 解码 → AES-192-CBC（key 由 TRCK 补 padding 得出）→ 去 PKCS7
 *   3. base64(TSSE + 上一步结果) → 音频，再拼回文件尾部剩余字节
 *
 * 移植自 Flutter 版 `media_unlock/lib/src/xm/xm_decryptor.dart`。
 */
internal object XmDecryptor {

    private val STAGE1_KEY = "ximalayaximalayaximalayaximalaya".toByteArray(StandardCharsets.US_ASCII)

    const val KEY_PADDING = "123456781234567812345678"

    data class Result(val audio: ByteArray, val frames: Map<String, String>)

    fun looksLike(data: ByteArray): Boolean {
        if (data.size < 20) return false
        if (data[0].toInt() != 0x49 || data[1].toInt() != 0x44 || data[2].toInt() != 0x33) return false
        return try {
            val frames = readId3(data).frames
            frames.containsKey("TSIZ") && frames.containsKey("TSSE") &&
                (frames.containsKey("TRCK") || frames.containsKey("TRSN"))
        } catch (e: Exception) {
            false
        }
    }

    private class Id3(val frames: Map<String, String>, val totalSize: Int)

    fun decrypt(data: ByteArray): Result {
        val id3 = readId3(data)
        val frames = id3.frames
        val tsiz = frames["TSIZ"]?.trim()?.toIntOrNull()
        if (tsiz == null || tsiz <= 0) throw IllegalArgumentException("XM 缺少 TSIZ（密文长度）")
        if (id3.totalSize + tsiz > data.size) throw IllegalArgumentException("XM 密文长度越界")

        val enc = data.copyOfRange(id3.totalSize, id3.totalSize + tsiz)
        val rest = data.copyOfRange(id3.totalSize + tsiz, data.size)

        val iv1 = ivFromHex(frames["TSRC"] ?: frames["TENC"] ?: "")
        val stage1 = Aes.cbcDecryptNoPadding(STAGE1_KEY, iv1, enc)
        val printable = printablePrefix(stage1)
        if (printable.isEmpty()) {
            throw IllegalArgumentException("XM 第一阶段解密结果不是 base64 文本（IV 可能不对）")
        }

        val stage2In = b64(String(printable, StandardCharsets.US_ASCII))
        val trackId = (frames["TRCK"] ?: "").trim()
        if (trackId.isEmpty()) throw IllegalArgumentException("XM 缺少 TRCK（音轨号）")
        val trackKey = trackKey(trackId)
        val stage2 = Aes.pkcs7Unpad(
            Aes.cbcDecryptNoPadding(trackKey, trackKey.copyOfRange(0, 16), stage2In),
        )

        val combined = (frames["TSSE"] ?: "") + String(stage2, StandardCharsets.ISO_8859_1)
        val audio = b64(combined)

        val out = ByteArray(audio.size + rest.size)
        System.arraycopy(audio, 0, out, 0, audio.size)
        System.arraycopy(rest, 0, out, audio.size, rest.size)
        return Result(out, frames)
    }

    private fun syncSafe(b: ByteArray, off: Int): Int {
        for (i in 0 until 4) {
            if ((b[off + i].toInt() and 0x80) != 0) throw IllegalArgumentException("ID3 长度字段非法")
        }
        return ((b[off].toInt() and 0x7F) shl 21) or
            ((b[off + 1].toInt() and 0x7F) shl 14) or
            ((b[off + 2].toInt() and 0x7F) shl 7) or
            (b[off + 3].toInt() and 0x7F)
    }

    private fun decodeText(content: ByteArray): String {
        if (content.isEmpty()) return ""
        val enc = content[0].toInt() and 0xFF
        val body = content.copyOfRange(1, content.size)
        return when (enc) {
            1 -> {
                if (body.size >= 2 && (body[0].toInt() and 0xFF) == 0xFF && (body[1].toInt() and 0xFF) == 0xFE) {
                    utf16(body.copyOfRange(2, body.size), little = true)
                } else if (body.size >= 2 && (body[0].toInt() and 0xFF) == 0xFE && (body[1].toInt() and 0xFF) == 0xFF) {
                    utf16(body.copyOfRange(2, body.size), little = false)
                } else {
                    utf16(body, little = true)
                }
            }
            2 -> utf16(body, little = false)
            3 -> String(body, StandardCharsets.UTF_8)
            else -> String(body, StandardCharsets.ISO_8859_1)
        }
    }

    private fun utf16(b: ByteArray, little: Boolean): String {
        val sb = StringBuilder()
        var i = 0
        while (i + 1 < b.size) {
            val c = if (little) {
                (b[i].toInt() and 0xFF) or ((b[i + 1].toInt() and 0xFF) shl 8)
            } else {
                ((b[i].toInt() and 0xFF) shl 8) or (b[i + 1].toInt() and 0xFF)
            }
            if (c == 0) break
            sb.append(c.toChar())
            i += 2
        }
        return sb.toString()
    }

    private fun readId3(data: ByteArray): Id3 {
        if (data.size < 10 || data[0].toInt() != 0x49 || data[1].toInt() != 0x44 || data[2].toInt() != 0x33) {
            throw IllegalArgumentException("没有 ID3v2 头")
        }
        val version = data[3].toInt() and 0xFF
        val flags = data[5].toInt() and 0xFF
        val tagSize = syncSafe(data, 6)
        var headerSize = 10 + tagSize
        if (version >= 4 && (flags and 0x10) != 0) headerSize += 10 // footer
        if (headerSize > data.size) throw IllegalArgumentException("ID3 长度超过文件")

        val frames = mutableMapOf<String, String>()
        var pos = 10
        while (pos + 10 <= 10 + tagSize) {
            if (data[pos].toInt() == 0) break
            val id = String(data, pos, 4, StandardCharsets.ISO_8859_1)
            val size = if (version >= 4) {
                syncSafe(data, pos + 4)
            } else {
                ((data[pos + 4].toInt() and 0xFF) shl 24) or
                    ((data[pos + 5].toInt() and 0xFF) shl 16) or
                    ((data[pos + 6].toInt() and 0xFF) shl 8) or
                    (data[pos + 7].toInt() and 0xFF)
            }
            if (size <= 0 || pos + 10 + size > data.size) break
            frames[id] = decodeText(data.copyOfRange(pos + 10, pos + 10 + size))
            pos += 10 + size
        }
        return Id3(frames, headerSize)
    }

    private fun printablePrefix(data: ByteArray): ByteArray {
        for (i in data.indices) {
            val b = data[i].toInt() and 0xFF
            if (b < 0x20 || b > 0x7E) return data.copyOfRange(0, i)
        }
        return data
    }

    private fun ivFromHex(text: String): ByteArray {
        val t = text.trim()
        if (t.isEmpty()) return ByteArray(16)
        val hex = Regex("^[0-9a-fA-F]+$")
        if (t.length >= 32 && hex.matches(t)) {
            return ByteArray(16) { i ->
                t.substring(i * 2, i * 2 + 2).toInt(16).toByte()
            }
        }
        // 退化为取前 16 字节 UTF-8 并补零
        val raw = t.toByteArray(StandardCharsets.UTF_8)
        val out = ByteArray(16)
        System.arraycopy(raw, 0, out, 0, minOf(raw.size, 16))
        return out
    }

    private fun b64(text: String): ByteArray = B64.decode(text)

    /** trackKey = 用 "123456781234567812345678" 补到 24 字节（AES-192）。 */
    private fun trackKey(trackId: String): ByteArray {
        if (trackId.length >= 24) {
            return trackId.substring(0, 24).toByteArray(StandardCharsets.US_ASCII)
        }
        val prefix = KEY_PADDING.substring(0, 24 - trackId.length)
        return (prefix + trackId).toByteArray(StandardCharsets.US_ASCII)
    }
}
