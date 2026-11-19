package com.re.music.data.unlock

import kotlin.math.min

/**
 * QMC 的两种流密码：Map（短密钥，128 字节循环）与 RC4（长密钥，分段）。
 *
 * 二者本质都是逐字节异或，因此加解密同一个函数。
 * 移植自 Flutter 版 `media_unlock/lib/src/qmc/cipher.dart`。
 */
internal object QmcCipher {

    /**
     * 按 QMC1 规则用 128 字节密钥流异或。
     *
     * 注意 Rust 的边界语义：偏移 ≤ 0x7FFF 时索引是 `offset % 128`；
     * 一旦超过 0x7FFF，先对 0x7FFF 取模再取索引 —— 也就是偏移 0x8000 用的是
     * key[1] 而不是 key[0]，写错这里前 32KB 之后的音频会全部变成噪声。
     */
    fun qmc1Transform(data: ByteArray, offset: Int, key: IntArray): ByteArray {
        val out = data.copyOf()
        var pos = offset
        var i = 0
        while (i < out.size) {
            val take: Int
            var phase: Int
            if (pos <= QmcConstants.V1_OFFSET_BOUNDARY) {
                take = min(0x8000 - pos, out.size - i)
                phase = pos % QmcConstants.V1_KEY_SIZE
            } else {
                val r = pos % QmcConstants.V1_OFFSET_BOUNDARY
                take = min(QmcConstants.V1_OFFSET_BOUNDARY - r, out.size - i)
                phase = r % QmcConstants.V1_KEY_SIZE
            }
            var kk = phase
            for (j in 0 until take) {
                out[i + j] = (out[i + j].toInt() xor key[kk]).toByte()
                kk = (kk + 1) and (QmcConstants.V1_KEY_SIZE - 1)
            }
            i += take
            pos += take
        }
        return out
    }

    /** 把任意长度的长密钥压成 128 字节。 */
    fun keyCompress(longKey: IntArray): IntArray {
        val n = longKey.size
        require(n > 0) { "Map 密钥为空" }
        val out = IntArray(QmcConstants.V1_KEY_SIZE)
        for (i in 0 until QmcConstants.V1_KEY_SIZE) {
            val idx = (i * i + 71214) % n
            val k = longKey[idx]
            val shift = (idx + 4) % 8
            out[i] = ((k shl shift) or (k shr shift)) and 0xFF
        }
        return out
    }

    /** RC4 的哈希，用于推导每段的跳过长度。 */
    private fun qmc2Hash(key: IntArray): Double {
        var h = 1L
        for (v in key) {
            if (v == 0) continue
            val nxt = (h * v) and 0xFFFFFFFFL
            if (nxt == 0L || nxt <= h) break
            h = nxt
        }
        return h.toDouble()
    }

    /**
     * 段密钥偏移。
     *
     * 必须用 Long 返回：hash/denom*100 可能到 1e15 量级，
     * Dart 的 truncate() 得到 64 位整数后取模；Kotlin 的 Double.toInt()
     * 会饱和成 Int.MAX_VALUE，取模结果完全不同 —— 这是最容易踩的一个坑。
     */
    private fun segmentKey(id: Int, seed: Int, hash: Double): Long {
        if (seed == 0) return 0L
        val denom = (id + 1) * seed
        return (hash / denom * 100.0).toLong()
    }

    private class MapCipher(masterKey: IntArray) {
        private val key = keyCompress(masterKey)
        fun decrypt(data: ByteArray, offset: Int = 0) = qmc1Transform(data, offset, key)
    }

    /** 改造版 RC4：状态长度等于密钥长度（不是 256），状态项是 u8 会溢出回绕。 */
    private class Rc4State(key: IntArray) {
        val n = key.size
        val state = ByteArray(n)
        var i = 0
        var j = 0

        init {
            for (idx in 0 until n) {
                state[idx] = (idx and 0xFF).toByte()
            }
            var jj = 0
            for (idx in 0 until n) {
                jj = (jj + (state[idx].toInt() and 0xFF) + key[idx % n]) % n
                val t = state[idx]
                state[idx] = state[jj]
                state[jj] = t
            }
        }

        fun generate(): Int {
            i = (i + 1) % n
            j = (j + (state[i].toInt() and 0xFF)) % n
            val t = state[i]
            state[i] = state[j]
            state[j] = t
            return state[((state[i].toInt() and 0xFF) + (state[j].toInt() and 0xFF)) % n].toInt() and 0xFF
        }
    }

    /** 长密钥（>300 字节）密码，按 0x80 / 0x1400 分段。 */
    private class Rc4Cipher(keyArray: IntArray) {
        val key: IntArray = keyArray.copyOf()
        val hash: Double = qmc2Hash(keyArray)
        val keyStream: IntArray

        init {
            val rc4 = Rc4State(keyArray)
            keyStream = IntArray(QmcConstants.RC4_STREAM_CACHE) { rc4.generate() }
        }

        fun decrypt(data: ByteArray, offset: Int = 0): ByteArray {
            val out = data.copyOf()
            val n = out.size
            if (n == 0) return out
            var pos = offset
            var start = 0

            if (pos < QmcConstants.RC4_FIRST_SEGMENT) {
                val take = min(QmcConstants.RC4_FIRST_SEGMENT - pos, n - start)
                firstSegment(out, start, take, pos)
                start += take
                pos += take
            }
            if (start < n && pos % QmcConstants.RC4_OTHER_SEGMENT != 0) {
                val take = min(QmcConstants.RC4_OTHER_SEGMENT - (pos % QmcConstants.RC4_OTHER_SEGMENT), n - start)
                if (take > 0) {
                    otherSegment(out, start, take, pos)
                    start += take
                    pos += take
                }
            }
            while (start < n) {
                val take = min(QmcConstants.RC4_OTHER_SEGMENT, n - start)
                otherSegment(out, start, take, pos)
                start += take
                pos += take
            }
            return out
        }

        private fun firstSegment(buf: ByteArray, start: Int, length: Int, offset: Int) {
            val n = key.size
            for (j in 0 until length) {
                val o = offset + j
                val idx = (segmentKey(o, key[o % n], hash) % n.toLong()).toInt()
                buf[start + j] = (buf[start + j].toInt() xor key[idx]).toByte()
            }
        }

        private fun otherSegment(buf: ByteArray, start: Int, length: Int, offset: Int) {
            val n = key.size
            val segId = offset / QmcConstants.RC4_OTHER_SEGMENT
            val blockOff = offset % QmcConstants.RC4_OTHER_SEGMENT
            val seed = key[segId % n]
            val skip = (segmentKey(segId, seed, hash) and 0x1FFL).toInt()
            val base = skip + blockOff
            for (j in 0 until length) {
                buf[start + j] = (buf[start + j].toInt() xor keyStream[base + j]).toByte()
            }
        }
    }

    /** QMC 流密码统一接口，[decrypt] 的 [offset] 是该段在文件中的绝对偏移。 */
    interface Cipher {
        fun decrypt(data: ByteArray, offset: Int = 0): ByteArray
    }

    fun make(masterKey: ByteArray): Cipher =
        make(masterKey.map { it.toInt() and 0xFF }.toIntArray())

    fun make(masterKey: IntArray): Cipher {
        require(masterKey.isNotEmpty()) { "主密钥为空" }
        return if (masterKey.size <= QmcConstants.MAP_KEY_MAX_LEN) {
            object : Cipher {
                private val inner = MapCipher(masterKey)
                override fun decrypt(data: ByteArray, offset: Int) = inner.decrypt(data, offset)
            }
        } else {
            object : Cipher {
                private val inner = Rc4Cipher(masterKey)
                override fun decrypt(data: ByteArray, offset: Int) = inner.decrypt(data, offset)
            }
        }
    }
}
