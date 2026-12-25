package com.re.music.data.unlock

import java.nio.charset.StandardCharsets

/**
 * EKey → 主密钥（master key）。
 *
 * EKey 是 QQ 音乐写在文件尾部的加密串，分两种形态：
 * * V1：单层 TEA，密钥由固定 simple_key 与 EKey 头 8 字节交错而成；
 * * V2：外层再套一层 TEA，解完去掉 NUL，再按 V1 解一次。
 *
 * 移植自 Flutter 版 `media_unlock/lib/src/qmc/ekey.dart`。
 */
internal object QmcEkey {



    /** 解密 EKey 得到主密钥。支持 V1 与 "QQMusic EncV2,Key:" 前缀的 V2。 */
    fun decrypt(ekey: String): ByteArray {
        var e = ekey.trim()
        val plainPrefix = "QQMusic EncV2,Key:"
        val hasV2 = e.startsWith(QmcConstants.EKEY_V2_PREFIX) || e.startsWith(plainPrefix)
        if (hasV2) {
            e = if (e.startsWith(plainPrefix)) {
                e.substring(plainPrefix.length)
            } else {
                e.substring(QmcConstants.EKEY_V2_PREFIX.length)
            }
            var payload = b64decode(e)
            payload = TcTea.cbcDecrypt(
                payload,
                QmcConstants.EKEY_V2_KEY1.map { it.toByte() }.toByteArray(),
            )
            payload = TcTea.cbcDecrypt(
                payload,
                QmcConstants.EKEY_V2_KEY2.map { it.toByte() }.toByteArray(),
            )
            val zero = payload.indexOfFirst { it.toInt() == 0 }
            if (zero >= 0) payload = payload.copyOfRange(0, zero)
            return ekeyV1(String(payload, StandardCharsets.ISO_8859_1))
        }
        return ekeyV1(e)
    }

    private fun b64decode(s: String): ByteArray = B64.decode(s)

    private fun ekeyV1(ekey: String): ByteArray {
        val raw = b64decode(ekey)
        if (raw.size < 8) throw IllegalArgumentException("EKey 解码后不足 8 字节")
        val header = raw.copyOfRange(0, 8)
        val cipher = raw.copyOfRange(8, raw.size)
        val teaKey = ByteArray(16)
        val simple = TcTea.simpleKey
        for (i in 0 until 8) {
            teaKey[i * 2] = simple[i].toByte()
            teaKey[i * 2 + 1] = header[i]
        }
        val plain = TcTea.cbcDecrypt(cipher, teaKey)
        val out = ByteArray(header.size + plain.size)
        System.arraycopy(header, 0, out, 0, 8)
        System.arraycopy(plain, 0, out, 8, plain.size)
        return out
    }
}
