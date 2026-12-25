package com.re.music.data.unlock

import android.content.Context

/**
 * QMC 的 EKey 保管。
 *
 * 两种来源都存这里：
 * 1. **手动填写**（[setManual]）：用户自己粘的 base64 ekey，作为兜底，优先用于没有 media_mid 的文件；
 * 2. **按 media_mid 缓存**（[put]）：从 QQ 音乐接口换回来的 ekey，同一首歌以后再解就不用再联网。
 *
 * 只存 ekey 字符串，不存 cookie，也不对外暴露歌曲信息。
 */
object EkeyStore {

    private const val PREFS = "remusic_ekey"
    private const val KEY_MANUAL = "manual"
    private const val PREFIX_MID = "mid_"

    /** 用户手填的 ekey；没填过返回 null。 */
    fun manual(context: Context): String? =
        prefs(context).getString(KEY_MANUAL, null)?.trim()?.takeIf { it.isNotEmpty() }

    fun setManual(context: Context, value: String?) {
        val trimmed = value?.trim().orEmpty()
        val editor = prefs(context).edit()
        if (trimmed.isEmpty()) editor.remove(KEY_MANUAL) else editor.putString(KEY_MANUAL, trimmed)
        editor.apply()
    }

    /** 按 media_mid 取的 ekey。 */
    fun byMediaMid(context: Context, mediaMid: String?): String? {
        if (mediaMid.isNullOrBlank()) return null
        return prefs(context).getString(PREFIX_MID + mediaMid, null)?.takeIf { it.isNotBlank() }
    }

    fun put(context: Context, mediaMid: String, ekey: String) {
        if (mediaMid.isBlank() || ekey.isBlank()) return
        prefs(context).edit().putString(PREFIX_MID + mediaMid, ekey).apply()
    }

    /** 已缓存的 ekey 条数，设置页/解锁页拿来显示"已记住 N 首"。 */
    fun cachedCount(context: Context): Int =
        prefs(context).all.keys.count { it.startsWith(PREFIX_MID) }

    /** 清空全部 ekey（手动 + 缓存），不动其它偏好。 */
    fun clearAll(context: Context) {
        prefs(context).edit().clear().apply()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

}
