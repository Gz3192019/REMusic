package com.re.music.data

import android.content.Context

/**
 * 极轻量设置存储：SharedPreferences 就够，不引 DataStore。
 *
 * 存的东西分四类：①播放进度（上次的曲目与位置）；②音效开关与增益；
 * ③主题偏好（明暗模式 / 取色来源 / 色板 / 种子 / 染色强度）；④收藏与最近在听。
 * 值都在主线程读写，`apply()` 落盘是异步的，不会卡 UI。
 */
class SettingsStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("remusic", Context.MODE_PRIVATE)

    var lastTrackId: Long
        get() = prefs.getLong(KEY_TRACK_ID, -1L)
        private set(value) = prefs.edit().putLong(KEY_TRACK_ID, value).apply()

    var lastPositionMs: Long
        get() = prefs.getLong(KEY_POSITION, 0L)
        private set(value) = prefs.edit().putLong(KEY_POSITION, value).apply()

    var eqEnabled: Boolean
        get() = prefs.getBoolean(KEY_EQ, false)
        set(value) = prefs.edit().putBoolean(KEY_EQ, value).apply()

    /** 响度增强增益（毫贝），0 = 关闭。 */
    var loudnessMb: Int
        get() = prefs.getInt(KEY_LOUDNESS, 0)
        set(value) = prefs.edit().putInt(KEY_LOUDNESS, value).apply()

    /** 环绕声开关。 */
    var virtualizerOn: Boolean
        get() = prefs.getBoolean(KEY_VIRTUALIZER, false)
        set(value) = prefs.edit().putBoolean(KEY_VIRTUALIZER, value).apply()

    /**
     * 明暗模式：0=跟随系统，1=始终亮色，2=始终暗色。
     * 只存整数，主题计算在 ThemePrefs；这里独立持久化，重启后仍在。
     */
    var themeMode: Int
        get() = prefs.getInt(KEY_THEME_MODE, 0).coerceIn(0, 2)
        set(value) = prefs.edit().putInt(KEY_THEME_MODE, value.coerceIn(0, 2)).apply()

    /**
     * 强调色：0=默认(Miuix 原色)，1=红，2=蓝，3=绿，4=青，5=紫。
     * 兼容旧版本字段；新版的取色来源/色板/染色强度见下面几项。
     */
    var accentId: Int
        get() = prefs.getInt(KEY_ACCENT, 0).coerceIn(0, 5)
        set(value) = prefs.edit().putInt(KEY_ACCENT, value.coerceIn(0, 5)).apply()

    /** 取色来源：0=固定色板，1=跟随封面，2=图片，3=系统壁纸，4=自选颜色。 */
    var accentMode: Int
        get() = prefs.getInt(KEY_ACCENT_MODE, 0).coerceIn(0, 4)
        set(value) = prefs.edit().putInt(KEY_ACCENT_MODE, value.coerceIn(0, 4)).apply()

    /** 固定色板的 id（miuix / amber / ...）。 */
    var accentPresetId: String
        get() = prefs.getString(KEY_ACCENT_PRESET, "miuix") ?: "miuix"
        set(value) = prefs.edit().putString(KEY_ACCENT_PRESET, value).apply()

    /** 图片/壁纸取色得到的种子 ARGB；0 = 还没取到。 */
    var accentImageSeed: Int
        get() = prefs.getInt(KEY_ACCENT_IMAGE_SEED, 0)
        set(value) = prefs.edit().putInt(KEY_ACCENT_IMAGE_SEED, value).apply()

    /**
     * 用户在个性化页自选的种子 ARGB（source=4 时用）。
     * 与图片/壁纸取色分开存，切回「自定义」时能立刻还原上次手挑的颜色。
     */
    var accentCustomSeed: Int
        get() = prefs.getInt(KEY_ACCENT_CUSTOM_SEED, 0)
        set(value) = prefs.edit().putInt(KEY_ACCENT_CUSTOM_SEED, value).apply()

    /** 染色强度 0..1：0=只有控件带色，1=整屏底色带色相。存 0..1000。 */
    var accentTint: Float
        get() = prefs.getInt(KEY_ACCENT_TINT, 0) / 1000f
        set(value) = prefs.edit().putInt(KEY_ACCENT_TINT, (value.coerceIn(0f, 1f) * 1000).toInt()).apply()

    fun saveProgress(trackId: Long, positionMs: Long) {
        if (trackId <= 0L) return
        // 合并成一次 apply：原来分两次写，播放中每 2 秒落一次盘就是两轮写 + 两轮监听通知
        prefs.edit()
            .putLong(KEY_TRACK_ID, trackId)
            .putLong(KEY_POSITION, positionMs)
            .apply()
    }

    // ---------- 收藏 ----------

    /**
     * 收藏的曲目 id（只收本地曲目；在线曲目的 id 是负的且随会话变化，存了没意义）。
     * 集合缓存在内存（companion 里，跨实例共享），首次访问解析一次即可。
     */
    fun favorites(): Set<Long> = favoriteCache ?: prefs.getStringSet(KEY_FAVORITES, emptySet())
        .orEmpty()
        .mapNotNull { it.toLongOrNull() }
        .toSet()
        .also { favoriteCache = it }

    fun isFavorite(trackId: Long): Boolean = trackId in favorites()

    /** 切换收藏，返回切换后的状态（true = 已收藏）。 */
    fun toggleFavorite(trackId: Long): Boolean {
        if (trackId <= 0L) return false
        val current = favorites()
        val next = if (trackId in current) current - trackId else current + trackId
        favoriteCache = next
        prefs.edit()
            .putStringSet(KEY_FAVORITES, next.map { it.toString() }.toSet())
            .apply()
        return trackId in next
    }

    // ---------- 最近在听 ----------

    /** 最近播放的本地曲目 id，最新的在前，最多 [RECENTS_LIMIT] 条。 */
    fun recents(): List<Long> =
        prefs.getString(KEY_RECENTS, "")
            .orEmpty()
            .split(',')
            .mapNotNull { it.toLongOrNull() }
            .distinct()
            .take(RECENTS_LIMIT)

    /** 记一条播放历史（只记本地曲目，在线曲目 id 为负且随会话变化）。 */
    fun recordRecent(trackId: Long) {
        if (trackId <= 0L) return
        val next = (listOf(trackId) + recents()).distinct().take(RECENTS_LIMIT)
        prefs.edit().putString(KEY_RECENTS, next.joinToString(",")).apply()
    }

    private companion object {
        const val KEY_TRACK_ID = "last_track_id"
        const val KEY_POSITION = "last_position"
        const val KEY_EQ = "eq_enabled"
        const val KEY_LOUDNESS = "loudness_mb"
        const val KEY_VIRTUALIZER = "virtualizer_on"
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_ACCENT = "accent_id"
        const val KEY_ACCENT_MODE = "accent_mode"
        const val KEY_ACCENT_PRESET = "accent_preset"
        const val KEY_ACCENT_IMAGE_SEED = "accent_image_seed"
        const val KEY_ACCENT_CUSTOM_SEED = "accent_custom_seed"
        const val KEY_ACCENT_TINT = "accent_tint"
        const val KEY_FAVORITES = "favorites"
        const val KEY_RECENTS = "recents"
        const val RECENTS_LIMIT = 20

        /** 收藏集合的内存缓存；companion 里跨实例共享（全 App 有两处 new SettingsStore）。 */
        @Volatile
        private var favoriteCache: Set<Long>? = null
    }
}
