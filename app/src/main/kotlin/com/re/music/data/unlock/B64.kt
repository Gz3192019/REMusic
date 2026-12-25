package com.re.music.data.unlock

/**
 * 自带纯 JVM base64 编解码。
 *
 * 为什么不用 &lt;android.util.Base64&gt;：那样解密核心就绑死在 Android 上，
 * 单元测试跑不了 JVM；而 java.util.Base64 要 API 26，minSdk 24 用不了。
 * 解码容忍缺 `=` 填充、URL-safe 变体与换行；编码默认标准字母表带 `=` 填充且不换行
 * （等价 `java.util.Base64.getEncoder()` / `android.util.Base64.NO_WRAP`）。
 */
internal object B64 {

    private val DECODE = IntArray(128) { -1 }.also { table ->
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
        alphabet.forEachIndexed { i, c -> table[c.code] = i }
        table['-'.code] = 62
        table['_'.code] = 63
    }

    fun decode(text: String): ByteArray {
        val clean = StringBuilder(text.length)
        for (c in text) {
            if (c == '\n' || c == '\r' || c == ' ' || c == '\t') continue
            if (c == '=') break
            clean.append(c)
        }
        val n = clean.length
        if (n % 4 == 1) throw IllegalArgumentException("base64 长度非法: $n")

        val out = ByteArray(n * 3 / 4)
        var acc = 0
        var bits = 0
        var idx = 0
        for (i in 0 until n) {
            val code = clean[i].code
            val v = if (code < 128) DECODE[code] else -1
            if (v < 0) throw IllegalArgumentException("base64 非法字符: ${clean[i]}")
            acc = (acc shl 6) or v
            bits += 6
            if (bits >= 8) {
                bits -= 8
                out[idx++] = ((acc shr bits) and 0xFF).toByte()
            }
        }
        return if (idx == out.size) out else out.copyOfRange(0, idx)
    }

    fun encode(bytes: ByteArray, urlSafe: Boolean = false): String {
        val alphabet = if (urlSafe) URL_ALPHABET else STD_ALPHABET
        val out = StringBuilder((bytes.size + 2) / 3 * 4)
        var i = 0
        while (i < bytes.size) {
            val b0 = bytes[i].toInt() and 0xFF
            val b1 = if (i + 1 < bytes.size) bytes[i + 1].toInt() and 0xFF else 0
            val b2 = if (i + 2 < bytes.size) bytes[i + 2].toInt() and 0xFF else 0
            val triple = (b0 shl 16) or (b1 shl 8) or b2
            out.append(alphabet[(triple shr 18) and 63])
            out.append(alphabet[(triple shr 12) and 63])
            if (i + 1 < bytes.size) out.append(alphabet[(triple shr 6) and 63]) else out.append('=')
            if (i + 2 < bytes.size) out.append(alphabet[triple and 63]) else out.append('=')
            i += 3
        }
        return out.toString()
    }

    private val STD_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".toCharArray()
    private val URL_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_".toCharArray()
}
