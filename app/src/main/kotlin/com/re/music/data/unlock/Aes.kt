package com.re.music.data.unlock

import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * AES 封装：只用到 ECB/PKCS5 与 CBC/NoPadding 两种模式，直接借 JCE，不自己实现轮函数。
 *
 * Dart 版那套手写 AES 是为了跨平台一致；Android 上 JCE 是硬件加速的，
 * 30 MB 文件解密比纯 Kotlin 逐字节快一个数量级。
 */
internal object Aes {

    fun ecbDecryptPkcs5(key: ByteArray, cipherText: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"))
        return cipher.doFinal(cipherText)
    }

    /**
     * CBC 解密，不做 padding —— 与 Dart 版一致：不足 16 字节的尾巴用 0 补齐再解，
     * 调用方自己截取有效部分（XM 只取开头的可打印 ASCII）。
     */
    fun cbcDecryptNoPadding(key: ByteArray, iv: ByteArray, data: ByteArray): ByteArray {
        val padded = if (data.size % 16 == 0) data else {
            val out = ByteArray(((data.size + 15) / 16) * 16)
            System.arraycopy(data, 0, out, 0, data.size)
            out
        }
        val cipher = Cipher.getInstance("AES/CBC/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        return cipher.doFinal(padded)
    }

    fun pkcs7Unpad(b: ByteArray): ByteArray {
        if (b.isEmpty()) return b
        val pad = b[b.size - 1].toInt() and 0xFF
        if (pad <= 0 || pad > b.size) return b
        return b.copyOfRange(0, b.size - pad)
    }

    fun pkcs7UnpadSafe(b: ByteArray): ByteArray = pkcs7Unpad(b)
}
