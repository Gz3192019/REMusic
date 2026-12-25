package com.re.music.data.unlock

import kotlin.math.abs
import kotlin.math.tan

/**
 * Tencent 变种 TEA（tc_tea）的 CBC 解密。
 *
 * 与标准 TEA 的差异在两处，都会影响正确性：
 * 1. 分组链接不是标准 CBC —— 每块先与 iv2 异或，解密后再与 iv1 异或，
 *    然后 iv1 取密文块、iv2 取本轮 ECB 输出；
 * 2. 明文头里藏了 padding 长度（首字节低 3 位），尾部固定 7 个 0 字节。
 *
 * 移植自 Flutter 版 `media_unlock/lib/src/qmc/tea.dart`。
 */
internal object TcTea {

    private const val M32 = 0xFFFFFFFFL





    /**
     * tc_tea CBC 解密，返回去掉头尾 padding 的明文。
     * [key16] 必须是 16 字节；[cipher] 长度需为 8 的倍数且不少于 10。
     */
    fun cbcDecrypt(cipher: ByteArray, key16: ByteArray): ByteArray {
        require(key16.size == 16) { "TEA key 必须是 16 字节，实际 ${key16.size}" }
        require(cipher.size % 8 == 0 && cipher.size >= 10) { "TEA 密文长度非法: ${cipher.size}" }

        val k = LongArray(4) { i ->
            ((key16[i * 4].toLong() and 0xFF) shl 24) or
                ((key16[i * 4 + 1].toLong() and 0xFF) shl 16) or
                ((key16[i * 4 + 2].toLong() and 0xFF) shl 8) or
                (key16[i * 4 + 3].toLong() and 0xFF)
        }

        var iv1 = ByteArray(8)
        var iv2 = ByteArray(8)
        val out = ByteArray(cipher.size)

        var off = 0
        while (off < cipher.size) {
            val block = cipher.copyOfRange(off, off + 8)
            val result = xor8(block, iv2)
            val nextIv2 = decryptBlock(result, k)
            val plain = xor8(nextIv2, iv1)
            System.arraycopy(plain, 0, out, off, 8)
            iv1 = block
            iv2 = nextIv2
            off += 8
        }

        val padSize = out[0].toInt() and 0x07
        val start = 1 + padSize + QmcConstants.TEA_SALT_LEN
        val end = cipher.size - QmcConstants.TEA_ZERO_LEN
        require(start <= end) { "TEA padding 非法" }
        for (i in end until out.size) {
            require(out[i].toInt() == 0) { "TEA 尾部校验失败（不是 0 填充）" }
        }
        return out.copyOfRange(start, end)
    }


    val simpleKey: IntArray by lazy {
        val step = f32(0.1)
        val out = IntArray(8)
        for (i in 0 until 8) {
            var v = f32(106.0 + f32(i * step))
            v = f32(abs(tan(v)))
            v = f32(v * 100.0)
            out[i] = v.toInt().coerceIn(0, 255)
        }
        out
    }

    private fun round(value: Long, s: Long, k1: Long, k2: Long): Long {
        val left = (((value shl 4) and M32) + k1) and M32
        val right = ((value ushr 5) + k2) and M32
        val mid = (s + value) and M32
        return left xor mid xor right
    }

    private fun u32Be(b: ByteArray, off: Int): Long =
        ((b[off].toLong() and 0xFF) shl 24) or
            ((b[off + 1].toLong() and 0xFF) shl 16) or
            ((b[off + 2].toLong() and 0xFF) shl 8) or
            (b[off + 3].toLong() and 0xFF)

    private fun putU32Be(b: ByteArray, off: Int, v: Long) {
        b[off] = ((v ushr 24) and 0xFF).toByte()
        b[off + 1] = ((v ushr 16) and 0xFF).toByte()
        b[off + 2] = ((v ushr 8) and 0xFF).toByte()
        b[off + 3] = (v and 0xFF).toByte()
    }

    /** 对单个 8 字节块做 ECB 解密，返回新的 8 字节块。 */
    private fun decryptBlock(block: ByteArray, k: LongArray): ByteArray {
        var y = u32Be(block, 0)
        var z = u32Be(block, 4)
        var s = (QmcConstants.TEA_DELTA.toLong() * QmcConstants.TEA_ROUNDS) and M32
        for (i in 0 until QmcConstants.TEA_ROUNDS) {
            z = (z - round(y, s, k[2], k[3])) and M32
            y = (y - round(z, s, k[0], k[1])) and M32
            s = (s - QmcConstants.TEA_DELTA.toLong()) and M32
        }
        val out = ByteArray(8)
        putU32Be(out, 0, y)
        putU32Be(out, 4, z)
        return out
    }

    private fun xor8(a: ByteArray, b: ByteArray): ByteArray {
        val out = ByteArray(8)
        for (i in 0 until 8) {
            out[i] = (a[i].toInt() xor b[i].toInt()).toByte()
        }
        return out
    }

    /**
     * Rust 侧 `make_simple_key::<8>()` 的等价实现。
     * 用 Float 中转复现 Rust f32 的舍入，最终应得 [105, 86, 70, 56, 43, 32, 21, 11]。
     */
    private fun f32(v: Double): Double = v.toFloat().toDouble()
}
