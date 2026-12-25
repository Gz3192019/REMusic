package com.re.music.data.unlock

import java.nio.charset.StandardCharsets

/**
 * 解析 QMC 文件尾部的元数据块，判定加密版本、裁剪长度与 EKey。
 *
 * 四代尾部格式，识别顺序不能乱（PcV1Legacy 是兜底，必须放最后）：
 *   Android STag   → 只有元数据，密钥在服务端
 *   Android QTag   → 内嵌 EKey，可离线解
 *   PC MusicEx     → 只有元数据（客户端 ≥19.57），密钥不进磁盘
 *   PC V1 Legacy   → 内嵌 EKey，经典 .mflac/.mgg
 *
 * 移植自 Flutter 版 `media_unlock/lib/src/qmc/footer.dart`。
 */
internal object QmcFooter {

    enum class Type(val label: String) {
        STAG("STag"),
        QTAG("QTag"),
        MUSIC_EX("PcV2MusicEx"),
        PC_V1_LEGACY("PcV1Legacy"),
    }

    data class Info(
        /** 需要从文件尾部裁掉的字节数（含尾部标识本身）。 */
        val size: Int,
        val type: Type,
        /** 内嵌的 EKey 字符串；null 表示该文件没有内嵌密钥。 */
        val ekey: String? = null,
        val resourceId: Int? = null,
        val mediaMid: String? = null,
        val mediaFilename: String? = null,
    ) {
        val hasEmbeddedKey: Boolean get() = ekey != null
    }

    class ParseException(message: String) : Exception(message)

    private val STAG_TAG = intArrayOf(0x53, 0x54, 0x61, 0x67) // 'STag'

    private val QTAG_TAG = intArrayOf(0x51, 0x54, 0x61, 0x67) // 'QTag'

    private val MUSIC_EX_TAG = intArrayOf(0x6D, 0x75, 0x73, 0x69, 0x63, 0x65, 0x78, 0x00) // 'musicex\0'

    /** 解析文件尾片段（建议传入最后 1024 字节）。无法识别时返回 null。 */
    fun parse(tail: ByteArray): Info? {
        if (tail.size < 8) return null

        if (endsWith(tail, STAG_TAG)) {
            val footer = tail.copyOfRange(0, tail.size - 4)
            if (footer.size < 4) throw ParseException("STag 过短")
            val payload = footer.copyOfRange(0, footer.size - 4)
            val payloadLen = be32(footer, footer.size - 4)
            if (payloadLen > payload.size) throw ParseException("STag 长度不一致")
            val csv = String(
                payload.copyOfRange((payload.size - payloadLen).toInt(), payload.size),
                StandardCharsets.UTF_8,
            )
            val parts = csv.split(',').map { it.trim() }
            if (parts.size < 3) throw ParseException("STag CSV 格式错误")
            val rid = parts[0].toIntOrNull() ?: throw ParseException("STag ID 非法: ${parts[0]}")
            return Info(
                size = (payloadLen + 8).toInt(),
                type = Type.STAG,
                resourceId = rid,
                mediaMid = parts[2],
            )
        }

        if (endsWith(tail, QTAG_TAG)) {
            val footer = tail.copyOfRange(0, tail.size - 4)
            if (footer.size < 4) throw ParseException("QTag 过短")
            val payload = footer.copyOfRange(0, footer.size - 4)
            val payloadLen = be32(footer, footer.size - 4)
            if (payloadLen > payload.size) throw ParseException("QTag 长度不一致")
            val csv = String(
                payload.copyOfRange((payload.size - payloadLen).toInt(), payload.size),
                StandardCharsets.UTF_8,
            )
            val parts = csv.split(',').map { it.trim() }
            if (parts.size < 3) throw ParseException("QTag CSV 格式错误")
            val ekey = parts[0]
            val rid = parts[1].toIntOrNull()
            if (!isBase64Text(ekey.toByteArray(StandardCharsets.UTF_8))) {
                throw ParseException("QTag EKey 非法")
            }
            if (ekey.length < 16) throw ParseException("QTag EKey 过短")
            return Info(
                size = (payloadLen + 8).toInt(),
                type = Type.QTAG,
                ekey = ekey,
                resourceId = rid,
            )
        }

        if (endsWith(tail, MUSIC_EX_TAG)) {
            val payload = tail.copyOfRange(0, tail.size - 8)
            if (payload.size < 8) throw ParseException("MusicEx 过短")
            val data = payload.copyOfRange(0, payload.size - 4)
            val version = le32(payload, payload.size - 4)
            if (version != 1L) throw ParseException("MusicEx 版本不支持: $version")
            val payload2 = data.copyOfRange(0, data.size - 4)
            val payloadLen = le32(data, data.size - 4)
            if (payloadLen != 0xC0L) {
                throw ParseException("MusicEx 长度非法: 0x${java.lang.Long.toHexString(payloadLen)}")
            }
            val innerLen = (payloadLen - 0x10).toInt()
            if (innerLen > payload2.size || innerLen < 172) {
                throw ParseException("MusicEx 内部结构过短")
            }
            val inner = payload2.copyOfRange(payload2.size - innerLen, payload2.size)
            val mid = readUtf16le(inner.copyOfRange(12, minOf(72, inner.size)))
            val filename = readUtf16le(inner.copyOfRange(72, minOf(172, inner.size)))
            return Info(
                size = payloadLen.toInt(),
                type = Type.MUSIC_EX,
                mediaMid = mid,
                mediaFilename = filename,
            )
        }

        // 兜底：PC V1 Legacy
        val payload = tail.copyOfRange(0, tail.size - 4)
        val payloadLen = le32(tail, tail.size - 4)
        if (payloadLen > 0x500L) return null
        if (payloadLen == 0L || payloadLen > payload.size) return null
        var ekeyBytes = payload.copyOfRange((payload.size - payloadLen).toInt(), payload.size)
        val zero = ekeyBytes.indexOfFirst { it.toInt() == 0 }
        if (zero >= 0) ekeyBytes = ekeyBytes.copyOfRange(0, zero)
        if (ekeyBytes.size < 16 || !isBase64Text(ekeyBytes)) return null
        return Info(
            size = (payloadLen + 4).toInt(),
            type = Type.PC_V1_LEGACY,
            ekey = String(ekeyBytes, StandardCharsets.UTF_8),
        )
    }

    private fun endsWith(data: ByteArray, suffix: IntArray): Boolean {
        if (data.size < suffix.size) return false
        val start = data.size - suffix.size
        for (i in suffix.indices) {
            if ((data[start + i].toInt() and 0xFF) != suffix[i]) return false
        }
        return true
    }

    private fun isBase64Text(s: ByteArray): Boolean {
        for (raw in s) {
            val c = raw.toInt() and 0xFF
            val ok = (c in 0x41..0x5A) || (c in 0x61..0x7A) || (c in 0x30..0x39) ||
                c == 0x2B || c == 0x2F || c == 0x2D || c == 0x5F ||
                c == 0x3D || c == 0x20 || c == 0x0A || c == 0x0D
            if (!ok) return false
        }
        return true
    }

    // Dart 的 int 是 64 位，读 32 位无符号数不会溢出成负数；这里必须用 Long，
    // 否则 0x6E94xxxx 这类尾部长度会被读成负数，后面 copyOfRange 直接炸。
    private fun be32(b: ByteArray, off: Int): Long =
        ((b[off].toLong() and 0xFF) shl 24) or
            ((b[off + 1].toLong() and 0xFF) shl 16) or
            ((b[off + 2].toLong() and 0xFF) shl 8) or
            (b[off + 3].toLong() and 0xFF)

    private fun le32(b: ByteArray, off: Int): Long =
        (b[off].toLong() and 0xFF) or
            ((b[off + 1].toLong() and 0xFF) shl 8) or
            ((b[off + 2].toLong() and 0xFF) shl 16) or
            ((b[off + 3].toLong() and 0xFF) shl 24)

    private fun readUtf16le(data: ByteArray): String {
        val sb = StringBuilder()
        var i = 0
        while (i + 1 < data.size) {
            if (data[i].toInt() == 0 && data[i + 1].toInt() == 0) break
            val lo = data[i].toInt() and 0xFF
            val hi = data[i + 1].toInt() and 0xFF
            if (hi == 0 && lo in 1..127) {
                sb.append(lo.toChar())
            } else {
                break
            }
            i += 2
        }
        return sb.toString()
    }
}
