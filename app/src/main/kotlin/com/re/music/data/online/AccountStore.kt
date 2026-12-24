package com.re.music.data.online

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 从 QQ 音乐 Cookie 里取 QQ 号：`uin=o0123456` / `p_uin=o0123456` / `uin=123456`。
 * 只接受 5 位以上数字，避免把 `0` 当成有效账号。
 */
internal fun qqUinFromCookie(cookie: String?): String? {
    if (cookie.isNullOrBlank()) return null
    val match = Regex("""(?:^|;\s*)(?:p_)?uin=o?0*(\d{5,})""").find(cookie) ?: return null
    return match.groupValues[1].takeIf { it != "0" }
}

/** 已登录 QQ 的头像地址；拿不到 uin 时返回 null，由调用方保留默认图标。 */
internal fun qqAvatarUrlFromCookie(cookie: String?): String? =
    qqUinFromCookie(cookie)?.let { "https://q1.qlogo.cn/g?b=qq&nk=$it&s=100" }

/**
 * 各平台账号的 Cookie 保管。
 *
 * 用 Android Keystore 里的 AES-GCM 密钥加密后再落 SharedPreferences：
 * 明文 cookie 一旦泄漏就等于把账号给出去了，这条不能省。
 * 少数机型 Keystore 不可用（或用户清过密钥）时降级成明文并加前缀标记，
 * 读取时按前缀分支，不会因为解密失败整段丢数据。
 */
class AccountStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("remusic_accounts", Context.MODE_PRIVATE)

    fun save(source: Source, cookie: String) {
        val trimmed = cookie.trim()
        if (trimmed.isEmpty()) {
            clear(source)
            return
        }
        val changed = cookie(source) != trimmed
        val payload = runCatching { "enc:" + encrypt(trimmed) }.getOrElse { "plain:" + trimmed }
        prefs.edit().putString(keyOf(source), payload).apply()
        // v1.0.89：登录/切号/凭证自愈后，旧直链可能绑着旧 Cookie，清掉该平台缓存
        if (changed) Resolve.invalidateSource(source)
    }

    fun cookie(source: Source): String? {
        val payload = prefs.getString(keyOf(source), null) ?: return null
        return when {
            payload.startsWith("enc:") -> runCatching {
                decrypt(payload.removePrefix("enc:"))
            }.getOrNull()
            payload.startsWith("plain:") -> payload.removePrefix("plain:")
            else -> payload
        }?.takeIf { it.isNotBlank() }
    }

    fun has(source: Source): Boolean = cookie(source) != null

    fun clear(source: Source) {
        prefs.edit().remove(keyOf(source)).apply()
        Resolve.invalidateSource(source)
    }

    private fun keyOf(source: Source) = "cookie_${source.name.lowercase()}"

    // ---------- Keystore 加解密 ----------

    private fun secretKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val iv = cipher.iv
        val body = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        // 把 iv 和密文拼一起，解的时候再拆
        return Base64.encodeToString(iv + body, Base64.NO_WRAP)
    }

    private fun decrypt(payload: String): String {
        val raw = Base64.decode(payload, Base64.NO_WRAP)
        val iv = raw.copyOfRange(0, 12)
        val body = raw.copyOfRange(12, raw.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(body), Charsets.UTF_8)
    }

    private companion object {
        const val ALIAS = "remusic_account_key"
    }
}
