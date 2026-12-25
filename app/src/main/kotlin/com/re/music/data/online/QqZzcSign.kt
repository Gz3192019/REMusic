package com.re.music.data.online

import java.security.MessageDigest

/**
 * QQ 音乐 Android 端请求的 `zzc` 签名。
 *
 * 请求体（JSON 原文）先算 SHA-1，再按三路变换拼成签名，作为 URL 查询参数 `?sign=`：
 * 1. 取摘要十六进制的 7 个固定位置拼成 part1；
 * 2. 另取 8 个固定位置拼成 part3（末尾段）；
 * 3. 摘要前 20 字节逐字节异或一张固定表，再做 base64 并去掉 `+ / =`，成 part2。
 *
 * 结果格式 `zzc{part1}{part2}{part3}`，全小写。
 *
 * 这张表与下标来自公开的 QQMusicApi 实现，本机实测：带正确签名时 `musicu.fcg` 的
 * `req.code=0`（鉴权层通过）；换不到 EKey 时卡在业务层 `result=101404`，
 * 属于资源归属/权益问题，与签名无关。
 *
 * v1.0.73 去留确认：**保留为 Android 协议签名备用实现**（主流程暂未调用，单测
 * [QqZzcSignTest] 继续守住算法）；以后接 musicu 系接口可直接复用，不再删除。
 */
@Suppress("unused")
object QqZzcSign {
    private val part1Indexes = intArrayOf(23, 14, 6, 36, 16, 7, 19)
    private val part2Indexes = intArrayOf(16, 1, 32, 12, 19, 27, 8, 5)
    private val scramble = intArrayOf(
        89, 39, 179, 150, 218, 82, 58, 252, 177, 52,
        186, 123, 120, 64, 242, 133, 143, 161, 121, 179,
    )

    /** 对请求体原文签名。空串的验证向量：zzcf0e03e5gx4qeiq5cfgdyqwu7sdqfsb5fro3aa45053 */
    fun sign(payload: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(payload.toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02X".format(it) }

        val part1 = buildString(part1Indexes.size) {
            for (i in part1Indexes) append(hex[i])
        }
        val part3 = buildString(part2Indexes.size) {
            for (i in part2Indexes) append(hex[i])
        }

        val scrambled = ByteArray(scramble.size) { i ->
            (scramble[i] xor hex.substring(i * 2, i * 2 + 2).toInt(16)).toByte()
        }
        val part2 = base64NoWrap(scrambled)
            .replace("+", "")
            .replace("/", "")
            .replace("=", "")

        return ("zzc$part1$part2$part3").lowercase()
    }


    private const val B64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

    /** 把签名附加到 musicu.fcg 的 URL 上。 */
    fun url(payload: String): String =
        "https://u.y.qq.com/cgi-bin/musicu.fcg?format=json&sign=${sign(payload)}"

    /**
     * 标准字母表、不换行的 Base64。
     *
     * 不用 `android.util.Base64`：它在单元测试里是 stub，一调用就抛 "not mocked"，
     * 签名这条链的三个向量测试因此一直跑不起来（v1.0.40 之前没人跑过 testDebugUnitTest）。
     * 自己实现还有一个好处：签名算法从此不依赖任何 Android 运行时行为。
     */
    private fun base64NoWrap(bytes: ByteArray): String {
        val sb = StringBuilder((bytes.size + 2) / 3 * 4)
        var i = 0
        while (i + 2 < bytes.size) {
            val n = ((bytes[i].toInt() and 0xFF) shl 16) or
                ((bytes[i + 1].toInt() and 0xFF) shl 8) or
                (bytes[i + 2].toInt() and 0xFF)
            sb.append(B64[(n shr 18) and 0x3F])
            sb.append(B64[(n shr 12) and 0x3F])
            sb.append(B64[(n shr 6) and 0x3F])
            sb.append(B64[n and 0x3F])
            i += 3
        }
        when (bytes.size - i) {
            1 -> {
                val n = (bytes[i].toInt() and 0xFF) shl 16
                sb.append(B64[(n shr 18) and 0x3F])
                sb.append(B64[(n shr 12) and 0x3F])
                sb.append("==")
            }
            2 -> {
                val n = ((bytes[i].toInt() and 0xFF) shl 16) or
                    ((bytes[i + 1].toInt() and 0xFF) shl 8)
                sb.append(B64[(n shr 18) and 0x3F])
                sb.append(B64[(n shr 12) and 0x3F])
                sb.append(B64[(n shr 6) and 0x3F])
                sb.append('=')
            }
        }
        return sb.toString()
    }
}
