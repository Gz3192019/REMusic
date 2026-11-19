package com.re.music.data.unlock

import java.nio.charset.StandardCharsets

/**
 * 网易云音乐 .ncm 解密。
 *
 * 容器结构：
 *   "CTENFDAM" + 2 字节版本
 *   LE32 keyLen       + keyBlob XOR 0x64   ← AES-128-ECB 密文
 *   LE32 metaLen      + metaBlob XOR 0x63  ← 歌曲信息 JSON 的 base64
 *   4 字节 CRC32 + 1 字节空隙
 *   LE32 coverSpace   + LE32 coverLen      + 封面数据（补齐到 coverSpace）
 *   音频（RC4 密钥流异或）
 *
 * 主密钥 = AES-128-ECB(coreKey, keyBlob) 去掉 PKCS7 填充后取 [17:]，
 * 那 17 字节是 `neteasecloudmusic`；剩下的才是 RC4 密钥。
 *
 * 移植自 Flutter 版 `media_unlock/lib/src/ncm/ncm_decryptor.dart`。
 */
internal object NcmDecryptor {

    /** 网易云客户端的固定 core key，ASCII = "hzHRAmso5kInbaxW"。 */
    private val CORE_KEY = "hzHRAmso5kInbaxW".toByteArray(StandardCharsets.US_ASCII)

    private val MAGIC = intArrayOf(0x43, 0x54, 0x45, 0x4E, 0x46, 0x44, 0x41, 0x4D) // CTENFDAM

    data class Result(
        val audio: ByteArray,
        val masterKey: ByteArray,
        val cover: ByteArray?,
        val metaJson: String?,
    )

    fun looksLike(data: ByteArray): Boolean {
        if (data.size < 10) return false
        for (i in MAGIC.indices) {
            if ((data[i].toInt() and 0xFF) != MAGIC[i]) return false
        }
        return true
    }

    private fun le32(b: ByteArray, off: Int): Long =
        (b[off].toLong() and 0xFF) or
            ((b[off + 1].toLong() and 0xFF) shl 8) or
            ((b[off + 2].toLong() and 0xFF) shl 16) or
            ((b[off + 3].toLong() and 0xFF) shl 24)

    /** 生成 256 字节 RC4 密钥流（网易云变体：状态仍是 256，但 PRGA 起点偏移 1）。 */
    private fun keyStream(key: ByteArray): IntArray {
        require(key.isNotEmpty()) { "NCM 主密钥不能为空" }
        val s = IntArray(256) { it }
        var j = 0
        for (i in 0 until 256) {
            j = (j + s[i] + (key[i % key.size].toInt() and 0xFF)) and 0xFF
            val t = s[i]
            s[i] = s[j]
            s[j] = t
        }
        val ks = IntArray(256)
        for (i in 1..256) {
            val ii = i and 0xFF
            val si = s[ii]
            val sj = s[(ii + si) and 0xFF]
            ks[i - 1] = s[(si + sj) and 0xFF]
        }
        return ks
    }

    fun decrypt(data: ByteArray): Result {
        if (!looksLike(data)) throw IllegalArgumentException("不是 NCM 文件")

        var pos = 10

        fun readLen(): Int {
            if (pos + 4 > data.size) throw IllegalArgumentException("NCM 头部被截断")
            val v = le32(data, pos)
            pos += 4
            if (v < 0 || pos + v > data.size) throw IllegalArgumentException("NCM 长度字段越界")
            return v.toInt()
        }

        val keyLen = readLen()
        val keyBlob = ByteArray(keyLen) { i -> ((data[pos + i].toInt() and 0xFF) xor 0x64).toByte() }
        pos += keyLen

        val metaLen = readLen()
        val metaBlob = ByteArray(metaLen) { i -> ((data[pos + i].toInt() and 0xFF) xor 0x63).toByte() }
        pos += metaLen

        val metaJson = if (metaLen > 22) {
            runCatching { String(metaBlob, StandardCharsets.UTF_8) }.getOrNull()
        } else {
            null
        }

        // 4 字节 CRC32 + 1 字节空隙
        pos += 5
        val coverSpace = readLen()
        val coverLen = readLen()
        val coverOff = pos
        pos += coverSpace
        if (pos > data.size) throw IllegalArgumentException("NCM 封面区越界")

        // JCE 的 PKCS5 已经替我们把填充去掉了，这里不能再 unpad 一次
        val masterRaw = Aes.ecbDecryptPkcs5(CORE_KEY, keyBlob)
        if (masterRaw.size <= 17) throw IllegalArgumentException("NCM 主密钥长度异常")
        val master = masterRaw.copyOfRange(17, masterRaw.size)

        val ks = keyStream(master)
        val audioIn = data.copyOfRange(pos, data.size)
        val audio = ByteArray(audioIn.size) { i ->
            ((audioIn[i].toInt() and 0xFF) xor ks[i and 0xFF]).toByte()
        }

        val cover = if (coverLen > 0) {
            data.copyOfRange(coverOff, minOf(coverOff + coverLen, data.size))
        } else {
            null
        }

        return Result(audio, master, cover, metaJson)
    }
}
