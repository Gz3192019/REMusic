package com.re.music.data.unlock

/**
 * 自带 base64 解码。
 *
 * 为什么不用 &lt;android.util.Base64&gt;：那样解密核心就绑死在 Android 上，
 * 单元测试跑不了 JVM；而 java.util.Base64 要 API 26，minSdk 24 用不了。
 * 这点代码自己写最省事：容忍缺 `=` 填充、URL-safe 变体与换行。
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
}
