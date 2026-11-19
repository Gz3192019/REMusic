package com.re.music.data.unlock

/**
 * 酷狗 .kgm / .kgma / .vpr 解密。
 *
 * 容器：16 字节 magic + LE32 音频起点 + LE32 版本 + LE32 key slot
 *       + 16 字节 fileKey + 16 字节 masterKey，音频从音频起点开始。
 *
 * 每个字节：plain = T(maskV2(i) ^ enc ^ fileKey[i % 17])，VPR 再多异或一个 vprKey。
 * 其中 T(x) = x ^ ((x & 0x0F) << 4)。
 *
 * 移植自 Flutter 版 `media_unlock/lib/src/kgm/kgm_decryptor.dart`。
 */
internal object KgmDecryptor {

    data class Result(val audio: ByteArray, val isVpr: Boolean)

    private fun startsWith(data: ByteArray, prefix: IntArray): Boolean {
        if (data.size < prefix.size) return false
        for (i in prefix.indices) {
            if ((data[i].toInt() and 0xFF) != prefix[i]) return false
        }
        return true
    }

    fun looksLike(data: ByteArray): Boolean =
        startsWith(data, KgmTables.MAGIC) || startsWith(data, KgmTables.VPR_MAGIC)

    fun isVpr(data: ByteArray): Boolean = startsWith(data, KgmTables.VPR_MAGIC)

    private fun le32(b: ByteArray, off: Int): Int =
        (b[off].toInt() and 0xFF) or
            ((b[off + 1].toInt() and 0xFF) shl 8) or
            ((b[off + 2].toInt() and 0xFF) shl 16) or
            ((b[off + 3].toInt() and 0xFF) shl 24)

    /** maskV1：按每 8 位一段逐层异或两张表。 */
    private fun maskV1(offset: Int): Int {
        var o = offset
        var v = 0
        while (o >= 0x11) {
            v = v xor KgmTables.TABLE1[o % KgmTables.SIZE]
            o = o ushr 4
            v = v xor KgmTables.TABLE2[o % KgmTables.SIZE]
            o = o ushr 4
        }
        return v
    }

    private fun lowerHalfXor(x: Int): Int = x xor ((x and 0x0F) shl 4)

    /** KGM 版本解密。0 偏移是「音频数据的第一个字节」，不是文件绝对偏移。 */
    fun decrypt(data: ByteArray): Result {
        if (!looksLike(data)) throw IllegalArgumentException("不是 KGM/VPR 文件")
        if (data.size < 0x3C) throw IllegalArgumentException("文件过短，不是完整 KGM 容器")

        val isVpr = isVpr(data)
        val headerLen = le32(data, 0x10)
        if (headerLen < 0x3C || headerLen > data.size) {
            throw IllegalArgumentException("KGM 音频起点非法: $headerLen")
        }

        val key17 = IntArray(17)
        for (i in 0 until 16) {
            key17[i] = data[0x1C + i].toInt() and 0xFF
        }
        key17[16] = 0

        val src = data.copyOfRange(headerLen, data.size)
        val out = ByteArray(src.size)

        // 每 16 字节共享同一个 maskV1(i shr 4)，30MB 文件从「几十秒」降到毫秒级
        var i = 0
        while (i < src.size) {
            val m1 = maskV1(i shr 4)
            val end = minOf(i + 16, src.size)
            for (k in i until end) {
                var x = KgmTables.TABLE_V2[k % KgmTables.SIZE] xor m1
                x = x xor (src[k].toInt() and 0xFF)
                x = x xor key17[k % 17]
                var plain = lowerHalfXor(x)
                if (isVpr) plain = plain xor KgmTables.VPR_KEY[k % 17]
                out[k] = plain.toByte()
            }
            i = end
        }
        return Result(out, isVpr)
    }
}
