package com.re.music.data

import androidx.core.content.edit
import android.content.Context
import com.re.music.data.library.RecentEntry
import com.re.music.data.library.RecentHistory
import com.re.music.data.online.OnlineFavorite
import com.re.music.data.online.OnlineFavoriteJson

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
        get() = prefs.getLong(KEY_TRACK_ID, NO_TRACK_ID)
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
     * 「空间与低音」小节开关：管环绕 + 低音增强 + 混响三项。
     *
     * 与 [virtualizerOn] 的区别：那个只是环绕一项的老字段，这个是整小节电源。
     * 单独存一份是因为以前只有内存态 —— 重启后开关是灰的、环绕却已经被
     * [virtualizerOn] 重新挂上，界面与实际效果对不上。
     */
    var spatialEnabled: Boolean
        get() = prefs.getBoolean(KEY_SPATIAL_ON, false)
        set(value) = prefs.edit().putBoolean(KEY_SPATIAL_ON, value).apply()

    /** 空间环绕强度 0..1000（Virtualizer strength）。 */
    var spatialStrength: Int
        get() = prefs.getInt(KEY_SPATIAL_STRENGTH, 0).coerceIn(0, 1000)
        set(value) = prefs.edit().putInt(KEY_SPATIAL_STRENGTH, value.coerceIn(0, 1000)).apply()

    /** 系统低音增强 strength 0..1000（BassBoost）。 */
    var spatialBass: Int
        get() = prefs.getInt(KEY_SPATIAL_BASS, 0).coerceIn(0, 1000)
        set(value) = prefs.edit().putInt(KEY_SPATIAL_BASS, value.coerceIn(0, 1000)).apply()

    /** 混响档位：0=关，1..6（PresetReverb）。 */
    var spatialReverb: Int
        get() = prefs.getInt(KEY_SPATIAL_REVERB, 0).coerceIn(0, 6)
        set(value) = prefs.edit().putInt(KEY_SPATIAL_REVERB, value.coerceIn(0, 6)).apply()

    /** 声场预设 id，只用于高亮当前 chip。 */
    var spatialPresetId: String
        get() = prefs.getString(KEY_SPATIAL_PRESET, "headphone") ?: "headphone"
        set(value) = prefs.edit().putString(KEY_SPATIAL_PRESET, value).apply()

    /**
     * 高解析直通：把 24/32 位音源按浮点原样送到 AudioTrack，不再降成 16 位。
     *
     * 为什么是个开关而不是默认行为：media3 的 [androidx.media3.exoplayer.audio.DefaultAudioSink]
     * 里这两条路是互斥的（1.7.1 源码 configure()）——
     * 整数路径先插 `ToInt16PcmAudioProcessor` 再挂自定义处理器，24 位必被砍；
     * 浮点路径只挂 `ToFloatPcmAudioProcessor`，**完全不加载自定义处理器**。
     * 也就是说「保住 24 位」和「音效生效」只能二选一，没法自动两全。
     *
     * 开启后：16 位音源不受影响（`isEncodingHighResolutionPcm` 为 false，仍走整数路径、
     * 音效照常）；24 位音源走直通，位深保真，但这首歌上音效不生效。
     * 关闭后：一律 16 位，音效在所有曲目上可用。
     *
     * 改这一项要重建播放器（[androidx.media3.exoplayer.ExoPlayer] 的 renderers 是构建期固定的），
     * 所以界面提示「下次启动生效」。
     */
    var hiresPassthrough: Boolean
        get() = prefs.getBoolean(KEY_HIRES_PASSTHROUGH, true)
        set(value) = prefs.edit().putBoolean(KEY_HIRES_PASSTHROUGH, value).apply()

    /** 音效风格 id（[com.re.music.play.dsp.SoundStyles] 里的 id），"off" = 不处理。 */
    var soundStyleId: String
        get() = prefs.getString(KEY_SOUND_STYLE, "off") ?: "off"
        set(value) = prefs.edit().putString(KEY_SOUND_STYLE, value).apply()

    /**
     * 播放倍速（0.5..2.0）。
     *
     * 以前只活在 PlaybackController 的字段里，冷启动一律回 1.0× —— 用户明明调过，
     * 重启就"自己变回正常速度"，看起来像开关没记住。
     */
    var playbackSpeed: Float
        get() = prefs.getFloat(KEY_SPEED, 1.0f).coerceIn(0.5f, 2.0f)
        set(value) = prefs.edit().putFloat(KEY_SPEED, value.coerceIn(0.5f, 2.0f)).apply()

    /** 淡入淡出开关（起播淡入、暂停淡出）。 */
    var fadeEnabled: Boolean
        get() = prefs.getBoolean(KEY_FADE, false)
        set(value) = prefs.edit().putBoolean(KEY_FADE, value).apply()

    /** 搜索页上次选中的在线来源（Source.name）；空串表示还没选过。 */
    var lastSearchSource: String
        get() = prefs.getString(KEY_SEARCH_SOURCE, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_SEARCH_SOURCE, value).apply()

    /** 每日推荐上次选中的源（NETEASE / KUGOU / QQ）；空串表示自动选择。 */
    var lastDailySource: String
        get() = prefs.getString(KEY_DAILY_SOURCE, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_DAILY_SOURCE, value).apply()

    /**
     * 酷狗免登录日推用的访客设备身份：持久化保证同一天多次进入拿到的是同一份日推。
     * 有登录 Cookie 里的 dfid/mid 时接口侧优先用 Cookie，不会用到这两个值。
     */
    fun kugouGuestDevice(): Pair<String, String> {
        var dfid = prefs.getString(KEY_KG_GUEST_DFID, "").orEmpty()
        var mid = prefs.getString(KEY_KG_GUEST_MID, "").orEmpty()
        if (dfid.length < 20 || mid.length != 32) {
            val chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
            val rnd = java.security.SecureRandom()
            dfid = buildString(24) { repeat(24) { append(chars[rnd.nextInt(chars.length)]) } }
            val raw = buildString(32) { repeat(32) { append(chars[rnd.nextInt(chars.length)]) } }
            mid = md5HexLocal(raw)
            val editor = prefs.edit()
            editor.putString(KEY_KG_GUEST_DFID, dfid)
            editor.putString(KEY_KG_GUEST_MID, mid)
            editor.apply()
        }
        return dfid to mid
    }

    private fun md5HexLocal(text: String): String {
        val digest = java.security.MessageDigest.getInstance("MD5").digest(text.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    /** 淡入淡出时长（毫秒），100..800。 */
    var fadeDurationMs: Int
        get() = prefs.getInt(KEY_FADE_MS, 200).coerceIn(100, 800)
        set(value) = prefs.edit().putInt(KEY_FADE_MS, value.coerceIn(100, 800)).apply()

    /** 切歌交叉淡入淡出开关（默认关闭，避免改变原有切歌听感；设置后随备份自动迁移）。 */
    var crossfadeEnabled: Boolean
        get() = prefs.getBoolean(KEY_CROSSFADE_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_CROSSFADE_ENABLED, value).apply()

    /** 切歌交叉淡化时长（毫秒），1..8 秒，默认 3 秒。 */
    var crossfadeDurationMs: Int
        get() = prefs.getInt(KEY_CROSSFADE_MS, 3_000).coerceIn(1_000, 8_000)
        set(value) = prefs.edit().putInt(KEY_CROSSFADE_MS, value.coerceIn(1_000, 8_000)).apply()

    /** 小米超级岛歌词开关（默认关闭，需 HyperOS 焦点通知支持）。 */
    /** 超级岛大岛左侧显示封面小图（默认关闭，与 Megurine 默认一致）。 */
    /** 超级岛歌词与进度使用封面主题色高亮（默认开启）。 */
    /** 状态栏歌词悬浮窗开关（需悬浮窗权限）。 */
    /** 状态栏歌词水平锚点：0 靠左 / 1 居中 / 2 靠右。 */
    /** 状态栏歌词水平额外偏移（dp）。 */
    /** 状态栏歌词顶部偏移（dp，相对屏幕顶端）。 */
    /** 状态栏歌词主行字号（sp）。 */
    /** 状态栏歌词颜色：0 白字 / 1 黑字 / 2 封面主题色。 */
    /** 状态栏副行显示翻译或下一句预览。 */
    /** 暂停时隐藏状态栏歌词（默认开启，暂停时让出状态栏）。 */
    /** 跳过静音：开启后连续静音段（>0.5s）会直接跳过，只对支持的音源生效。 */
    var skipSilence: Boolean
        get() = prefs.getBoolean(KEY_SKIP_SILENCE, false)
        set(value) = prefs.edit().putBoolean(KEY_SKIP_SILENCE, value).apply()

    /**
     * ReplayGain 响度均衡（v1.0.58）：开启后按文件里的曲目/专辑增益标签拉平音量，
     * 没有标签的曲目原样播放。扫描时读标签写进曲库缓存，默认关。
     */
    var replayGain: Boolean
        get() = prefs.getBoolean(KEY_REPLAY_GAIN, false)
        set(value) = prefs.edit().putBoolean(KEY_REPLAY_GAIN, value).apply()

    /**
     * 精调快照（`bass|clarity|width|10 段增益`）。
     *
     * 只在 [soundStyleId] 为 `custom` 时有效。存它是因为 PlaybackService 可能先于 UI
     * 被拉起，没有这份快照就只能退回原声——用户手调的东西每次冷启动都白调。
     */
    var soundTuning: String
        get() = prefs.getString(KEY_SOUND_TUNING, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_SOUND_TUNING, value).apply()

    /** 参数均衡器 JSON（含开关/前级/频段），独立于图形风格快照。 */
    @set:android.annotation.SuppressLint("UseKtx")
    var paramEqJson: String
        get() = prefs.getString(KEY_PARAM_EQ, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_PARAM_EQ, value).apply()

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

    // ---------- 字体 ----------

    /** 字体是否带阴影：壁纸当背景时靠它把白字从花纹里托出来。 */
    var fontShadow: Boolean
        get() = prefs.getBoolean(KEY_FONT_SHADOW, false)
        set(value) = prefs.edit().putBoolean(KEY_FONT_SHADOW, value).apply()

    /** 阴影强度 0..1，存 0..100；默认 45（轻量柔光）。 */
    var fontShadowStrength: Float
        get() = prefs.getInt(KEY_FONT_SHADOW_STRENGTH, 45) / 100f
        set(value) = prefs.edit().putInt(KEY_FONT_SHADOW_STRENGTH, (value.coerceIn(0f, 1f) * 100).toInt()).apply()

    /** 全局字号倍率 0.85..1.30，存 85..130；1.0 即系统默认。 */
    var fontScale: Float
        get() = prefs.getInt(KEY_FONT_SCALE, 100) / 100f
        set(value) = prefs.edit().putInt(KEY_FONT_SCALE, (value.coerceIn(0.85f, 1.30f) * 100).toInt()).apply()

    // ---------- 播放页封面 ----------

    /**
     * 播放页大封面形状，照 Melox `CoverShape`：
     * 0 = 默认（保留专辑图原比例，不裁方），1 = 圆角矩形（方形裁切 + 小圆角），2 = 圆形。
     */
    var coverShape: Int
        get() = prefs.getInt(KEY_COVER_SHAPE, 0).coerceIn(0, 2)
        set(value) = prefs.edit().putInt(KEY_COVER_SHAPE, value.coerceIn(0, 2)).apply()

    /** 播放页进度条辉光层（第 5.1 口，默认开启）。 */
    var progressGlowEnabled: Boolean
        get() = prefs.getBoolean(KEY_PROGRESS_GLOW, true)
        set(value) = putBoolPref(KEY_PROGRESS_GLOW, value)

    /** 底部播放栏副标题显示当前句歌词（无歌词时回落歌手，只显示原文单行不做翻译，默认开启）。 */
    var miniLyricEnabled: Boolean
        get() = prefs.getBoolean(KEY_MINI_LYRIC, true)
        set(value) = putBoolPref(KEY_MINI_LYRIC, value)

    /** 封面翻转动画（第 5.2 口，默认开启；关闭后切歌/换封面走淡入淡出）。 */
    var coverFlipEnabled: Boolean
        get() = prefs.getBoolean(KEY_COVER_FLIP, true)
        set(value) = putBoolPref(KEY_COVER_FLIP, value)

    /** 沉浸封面（第 5.3 口，默认关闭；开启后竖屏满屏出血上下羽化、手机横屏左侧出血右羽化）。 */
    var immersiveCoverEnabled: Boolean
        get() = prefs.getBoolean(KEY_IMMERSIVE_COVER, false)
        set(value) = putBoolPref(KEY_IMMERSIVE_COVER, value)

    /** 液态折射底栏开关（旧字段，仅用于迁移到 glassNavStyle）。 */
    var liquidLensNavEnabled: Boolean
        get() = prefs.getBoolean(KEY_LIQUID_LENS_NAV, true)
        set(value) = putBoolPref(KEY_LIQUID_LENS_NAV, value)

    /** 底栏预设：0 = 液态折射，1 = 磨砂玻璃，2 = 实色。默认液态折射。 */
    var glassNavStyle: Int
        get() = prefs.getInt(KEY_GLASS_NAV_STYLE, 0).coerceIn(0, 2)
        set(value) = putIntPref(KEY_GLASS_NAV_STYLE, value.coerceIn(0, 2))

    /** 液态折射：折射高度 8..44dp，存 0..440（除以 10）。 */
    var glassNavLensHeight: Float
        get() = prefs.getInt(KEY_GLASS_NAV_LENS_HEIGHT, 260) / 10f
        set(value) = putIntPref(KEY_GLASS_NAV_LENS_HEIGHT, (value.coerceIn(8f, 44f) * 10).toInt())

    /** 液态折射：折射强度 10..64dp，存 0..640（除以 10）。 */
    var glassNavLensAmount: Float
        get() = prefs.getInt(KEY_GLASS_NAV_LENS_AMOUNT, 320) / 10f
        set(value) = putIntPref(KEY_GLASS_NAV_LENS_AMOUNT, (value.coerceIn(10f, 64f) * 10).toInt())

    /** 液态折射：色散 0..0.6，存 0..600（除以 1000）。 */
    var glassNavLensChromatic: Float
        get() = prefs.getInt(KEY_GLASS_NAV_LENS_CHROMATIC, 260) / 1000f
        set(value) = putIntPref(KEY_GLASS_NAV_LENS_CHROMATIC, (value.coerceIn(0f, 0.6f) * 1000).toInt())

    /** 磨砂底栏：雾度（模糊半径）0..40dp，存 0..400（除以 10）。 */
    var glassNavFrostBlur: Float
        get() = prefs.getInt(KEY_GLASS_NAV_FROST_BLUR, 250) / 10f
        set(value) = putIntPref(KEY_GLASS_NAV_FROST_BLUR, (value.coerceIn(0f, 40f) * 10).toInt())

    /** 磨砂底栏：底色不透明度 0..1，存 0..100。 */
    var glassNavFrostOpacity: Float
        get() = prefs.getInt(KEY_GLASS_NAV_FROST_OPACITY, 44) / 100f
        set(value) = putIntPref(KEY_GLASS_NAV_FROST_OPACITY, (value.coerceIn(0f, 1f) * 100).toInt())

    /** 实色底栏：是否跟随主题色（默认 false，使用卡片表面色）。 */
    var glassNavSolidTint: Boolean
        get() = prefs.getBoolean(KEY_GLASS_NAV_SOLID_TINT, false)
        set(value) = putBoolPref(KEY_GLASS_NAV_SOLID_TINT, value)

    /** 卡片玻璃材质开关（旧 Melox 风格迁移：ui_style==1 时自动开启）。 */
    var glassCardsEnabled: Boolean
        get() = prefs.getBoolean(KEY_GLASS_CARDS, false)
        set(value) = putBoolPref(KEY_GLASS_CARDS, value)

    /** 旧界面风格偏好是否还停留在 Melox（0 = Miuix，1 = Melox），只用于迁移。 */
    internal fun legacyMeloxStyle(): Boolean = prefs.getInt(KEY_UI_STYLE, 0) == 1

    /** 第 6.3 口：专辑按「专辑名 + 专辑艺术家」合并（默认开启）。 */
    var libraryMergeAlbumArtist: Boolean
        get() = prefs.getBoolean(KEY_LIB_MERGE_ALBUM_ARTIST, true)
        set(value) = putBoolPref(KEY_LIB_MERGE_ALBUM_ARTIST, value)

    /** 第 6.3 口：多人艺术家按分隔符拆分浏览（默认开启）。 */
    var librarySplitArtists: Boolean
        get() = prefs.getBoolean(KEY_LIB_SPLIT_ARTISTS, true)
        set(value) = putBoolPref(KEY_LIB_SPLIT_ARTISTS, value)

    /** 第 6.3 口：艺术家拆分保护名（逗号分隔，默认保护 AC/DC）。 */
    var libraryArtistProtectedNames: String
        get() = prefs.getString(KEY_LIB_ARTIST_PROTECTED_NAMES, "AC/DC") ?: "AC/DC"
        set(value) = putStrPref(KEY_LIB_ARTIST_PROTECTED_NAMES, value)

    /** 第 6.4 口：专辑与歌手页使用封面网格（默认开启；false 为列表）。 */
    var libraryTaxonomyGrid: Boolean
        get() = prefs.getBoolean(KEY_LIB_TAXONOMY_GRID, true)
        set(value) = putBoolPref(KEY_LIB_TAXONOMY_GRID, value)

    /** 第 6.4 口：专辑与歌手页网格偏好列数（2..4，大屏自动增列）。 */
    var libraryTaxonomyColumns: Int
        get() = prefs.getInt(KEY_LIB_TAXONOMY_COLUMNS, 2).coerceIn(2, 4)
        set(value) = putIntPref(KEY_LIB_TAXONOMY_COLUMNS, value.coerceIn(2, 4))

    @android.annotation.SuppressLint("UseKtx")
    private fun putBoolPref(key: String, value: Boolean) {
        prefs.edit().putBoolean(key, value).apply()
    }

    @android.annotation.SuppressLint("UseKtx")
    private fun putStrPref(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
    }

    @android.annotation.SuppressLint("UseKtx")
    private fun putIntPref(key: String, value: Int) {
        prefs.edit().putInt(key, value).apply()
    }

    // ---------- 主页壁纸 ----------

    /** 用户选的主页壁纸本地路径（已复制进应用私有目录）；空 = 没设。 */
    /** 逐字歌词变色开关（v1.0.120，默认开启；仅对带真实逐字时间的歌词生效，普通 LRC 整行高亮）。 */
    /** 跨源严匹配补齐逐字歌词（v1.0.121，默认开启）。 */
    var lyricCrossSourceWord: Boolean
        get() = prefs.getBoolean(KEY_LYRIC_CROSS_SOURCE_WORD, true)
        @android.annotation.SuppressLint("UseKtx")
        set(value) = prefs.edit().putBoolean(KEY_LYRIC_CROSS_SOURCE_WORD, value).apply()

    /** 跨源补逐字时是否酷狗优先（false 则网易云优先）。 */
    var lyricWordPreferKugou: Boolean
        get() = prefs.getBoolean(KEY_LYRIC_WORD_PREFER_KUGOU, true)
        @android.annotation.SuppressLint("UseKtx")
        set(value) = prefs.edit().putBoolean(KEY_LYRIC_WORD_PREFER_KUGOU, value).apply()

    var lyricWordColoring: Boolean
        get() = prefs.getBoolean(KEY_LYRIC_WORD_COLORING, true)
        @android.annotation.SuppressLint("UseKtx")
        set(value) = prefs.edit().putBoolean(KEY_LYRIC_WORD_COLORING, value).apply()

    var wallpaperPath: String
        get() = prefs.getString(KEY_WALLPAPER_PATH, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_WALLPAPER_PATH, value).apply()

    /** 壁纸模糊 0..40dp，存 0..400（除以 10）。 */
    var wallpaperBlur: Float
        get() = prefs.getInt(KEY_WALLPAPER_BLUR, 180) / 10f
        set(value) = prefs.edit().putInt(KEY_WALLPAPER_BLUR, (value.coerceIn(0f, 40f) * 10).toInt()).apply()

    /** 壁纸遮罩 0..1，越大文字越清楚；存 0..100。 */
    var wallpaperScrim: Float
        get() = prefs.getInt(KEY_WALLPAPER_SCRIM, 55) / 100f
        set(value) = prefs.edit().putInt(KEY_WALLPAPER_SCRIM, (value.coerceIn(0f, 1f) * 100).toInt()).apply()

    // ---------- 玻璃材质（全局） ----------

    /** 全局玻璃模式开关：false = 所有玻璃表面退回实色。 */
    var glassEnabled: Boolean
        get() = prefs.getBoolean(KEY_GLASS_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_GLASS_ENABLED, value).apply()

    /** 全局模糊度 0..40dp（默认 25dp），存 0..400（除以 10）。 */
    var glassBlur: Float
        get() = prefs.getInt(KEY_GLASS_BLUR, 250) / 10f
        set(value) = prefs.edit().putInt(KEY_GLASS_BLUR, (value.coerceIn(0f, 40f) * 10).toInt()).apply()

    /** 全局玻璃底色不透明度 0..1（默认 0.44），存 0..100。 */
    var glassOpacity: Float
        get() = prefs.getInt(KEY_GLASS_OPACITY, 44) / 100f
        set(value) = prefs.edit().putInt(KEY_GLASS_OPACITY, (value.coerceIn(0f, 1f) * 100).toInt()).apply()

    // ---------- 旧界面风格（仅旧版迁移） ----------

    /** 已废弃的旧界面风格字段：0 = Miuix，1 = Melox；v1.0.141 后只用于迁移旧偏好，不再暴露设置入口。 */
    var uiStyle: Int
        get() = prefs.getInt(KEY_UI_STYLE, 0).coerceIn(0, 1)
        set(value) = prefs.edit().putInt(KEY_UI_STYLE, value.coerceIn(0, 1)).apply()

    // ---------- 下载目录（v1.0.67） ----------

    /** 自定义下载目录（SAF tree URI）；空串 = 默认 Music/Remusic。 */
    @Suppress("UseKtx")
    var downloadDirUri: String
        get() = prefs.getString(KEY_DOWNLOAD_DIR_URI, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_DOWNLOAD_DIR_URI, value).apply()

    /** 下载目录展示名（如「Download/REmusic」）；默认目录返回空串由 UI 兜底。 */
    @Suppress("UseKtx")
    var downloadDirLabel: String
        get() = prefs.getString(KEY_DOWNLOAD_DIR_LABEL, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_DOWNLOAD_DIR_LABEL, value).apply()

    // ---------- 扫描规则 ----------

    /**
     * 忽略短于该秒数的音频（铃声、提示音、语音条）。0 = 不忽略。
     * 存秒而不是毫秒，界面上按档位切换好读。
     */
    var minDurationSec: Int
        get() = prefs.getInt(KEY_MIN_DURATION, 0).coerceIn(0, 600)
        set(value) = prefs.edit().putInt(KEY_MIN_DURATION, value.coerceIn(0, 600)).apply()

    /**
     * 排除的目录（存完整路径，按「路径等于它或以它 + / 开头」匹配）。
     * 用 StringSet：目录数量很少，顺序无关紧要，界面自己排。
     */
    var excludedFolders: Set<String>
        get() = prefs.getStringSet(KEY_EXCLUDED_FOLDERS, emptySet()).orEmpty()
        set(value) = prefs.edit().putStringSet(KEY_EXCLUDED_FOLDERS, value).apply()

    // ---------- 首次进入的说明 ----------

    /**
     * 是否已经看过首次进入的说明弹窗。
     * 默认 false（新装/清数据后必弹一次），点过「确定」就写 true，之后不再弹。
     */
    var introAccepted: Boolean
        get() = prefs.getBoolean(KEY_INTRO_ACCEPTED, false)
        set(value) = prefs.edit().putBoolean(KEY_INTRO_ACCEPTED, value).apply()

    /**
     * 带免责声明的新版说明（v0.15.79）是否已确认。
     * 默认 false —— 老用户升级后也会再看到一次，之后不再弹。
     */
    var introV2Accepted: Boolean
        get() = prefs.getBoolean(KEY_INTRO_V2_ACCEPTED, false)
        set(value) = prefs.edit().putBoolean(KEY_INTRO_V2_ACCEPTED, value).apply()

    // ---------- 开屏海报 ----------

    /** 冷启动是否显示开屏海报（首次免责声明不受此开关影响）。 */
    var splashPosterEnabled: Boolean
        get() = prefs.getBoolean(KEY_SPLASH_POSTER_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_SPLASH_POSTER_ENABLED, value).apply()

    /** 用户自定义开屏图在私有目录里的路径；空 = 用主页壁纸 / 内置鎏光兜底。 */
    var splashPosterPath: String
        get() = prefs.getString(KEY_SPLASH_POSTER_PATH, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_SPLASH_POSTER_PATH, value).apply()

    /** 开屏展示时长（毫秒），范围 800–3000，默认 1500。 */
    var splashDurationMs: Int
        get() = prefs.getInt(KEY_SPLASH_DURATION_MS, 1500).coerceIn(800, 3000)
        set(value) = prefs.edit().putInt(KEY_SPLASH_DURATION_MS, value.coerceIn(800, 3000)).apply()

    // ---------- 加密音乐原地替换 ----------

    /**
     * 替换成功后是否保留原加密文件（.mflac/.ncm 等）。
     * true  = 保留原件，只额外多出一个明文；false（默认）= 解密后删掉原加密文件。
     */
    var unlockKeepOriginal: Boolean
        get() = prefs.getBoolean(KEY_UNLOCK_KEEP_ORIGINAL, false)
        set(value) = prefs.edit().putBoolean(KEY_UNLOCK_KEEP_ORIGINAL, value).apply()

    /**
     * 覆盖前是否先把原件复制进私有备份目录。默认 true —— 覆盖是不可逆的，
     * 留一份能回滚的副本，用户确认没问题后可以在解锁页一键清空。
     */
    var unlockKeepBackup: Boolean
        get() = prefs.getBoolean(KEY_UNLOCK_KEEP_BACKUP, true)
        set(value) = prefs.edit().putBoolean(KEY_UNLOCK_KEEP_BACKUP, value).apply()

    /** 扫到就直接替换，不用再手点一次。默认开，符合「自动扫、自动换」的用法。 */
    var unlockAutoReplace: Boolean
        get() = prefs.getBoolean(KEY_UNLOCK_AUTO_REPLACE, true)
        set(value) = prefs.edit().putBoolean(KEY_UNLOCK_AUTO_REPLACE, value).apply()

    /** 上次整机扫描的时间戳（毫秒），0 = 从没扫过。 */
    var lastUnlockSweepMs: Long
        get() = prefs.getLong(KEY_LAST_SWEEP, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_SWEEP, value).apply()

    /** 上次整机扫描找到的加密文件数，给设置页做摘要。 */
    var lastUnlockSweepFound: Int
        get() = prefs.getInt(KEY_LAST_SWEEP_FOUND, 0)
        set(value) = prefs.edit().putInt(KEY_LAST_SWEEP_FOUND, value).apply()

    /** 解锁入口的副标题：权限状态 + 上次扫描结果。 */
    fun unlockSummary(granted: Boolean): String {
        if (!granted) return "需要「所有文件访问权限」才能整机扫描并原地替换"
        val at = lastUnlockSweepMs
        if (at <= 0L) return "已授权：可整机扫描加密音频，原地替换为可播放文件"
        val found = lastUnlockSweepFound
        val whenText = android.text.format.DateFormat.format("MM-dd HH:mm", at)
        return if (found == 0) "已授权 · 上次扫描（$whenText）没找到加密文件"
        else "已授权 · 上次扫描（$whenText）找到 $found 个加密文件"
    }

    // ---------- 播放回传（v0.15.76） ----------

    /**
     * 是否把播放记录同步回各平台账号。
     *
     * 默认关。这条链路是往「用户自己的平台账号」写数据，属于外部副作用，
     * 必须由用户明确打开——不能因为装了 App 就替他往十几个服务上发请求。
     */
    var reportEnabled: Boolean
        get() = prefs.getBoolean(KEY_REPORT_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_REPORT_ENABLED, value).apply()

    /** 最近一次回传的结果文案（`网易云｜已上报 3 条` 这种），直接展示给用户。 */
    var reportLastResult: String
        get() = prefs.getString(KEY_REPORT_LAST_RESULT, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_REPORT_LAST_RESULT, value).apply()

    /** 最近一次尝试发送的时间戳（毫秒），0 = 从没发过。 */
    var reportLastAt: Long
        get() = prefs.getLong(KEY_REPORT_LAST_AT, 0L)
        set(value) = prefs.edit().putLong(KEY_REPORT_LAST_AT, value).apply()

    /** 扫描规则摘要，设置页副标题用。 */
    fun scanRuleSummary(): String {
        val min = minDurationSec
        val folders = excludedFolders.size
        return when {
            min == 0 && folders == 0 -> "不忽略短音频 · 未排除目录"
            min == 0 -> "不忽略短音频 · 排除 $folders 个目录"
            folders == 0 -> "忽略 ${minDurationLabel(min)}的音频 · 未排除目录"
            else -> "忽略 ${minDurationLabel(min)}的音频 · 排除 $folders 个目录"
        }
    }

    /**
     * 记断点。
     *
     * 只挡两种情况：id 为 0（从来没写过），以及 [NO_TRACK_ID]（"没有曲目"哨兵）。
     * **不能写成 `trackId <= 0`** —— 解锁出来的曲目 id 是负数
     * （`-(abs(path.hashCode())+1)`，见 UnlockRepository），那样等于解锁的曲子
     * 从来没有断点续播，"重开 App 回到上次那句"只对 MediaStore 曲目有效。
     */
    fun saveProgress(trackId: Long, positionMs: Long) {
        if (trackId == 0L || trackId == NO_TRACK_ID) return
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

    /**
     * 批量并入收藏（M3U8 导入用），返回新加的条数。
     *
     * 只收本地曲目 id（> 0）；已经在收藏里的不重复计数。
     */
    @Suppress("UseKtx")
    fun addFavorites(ids: Collection<Long>): Int {
        val current = favorites()
        val add = ids.filter { it > 0L && it !in current }.toSet()
        if (add.isEmpty()) return 0
        val next = current + add
        favoriteCache = next
        prefs.edit()
            .putStringSet(KEY_FAVORITES, next.map { it.toString() }.toSet())
            .apply()
        return add.size
    }

    // ---------- 睡眠定时（v1.0.64：设置页与播放页共用） ----------

    /** 睡眠定时截止时间戳（毫秒）；0 = 未开启。Service 到点暂停后清 0。 */
    @Suppress("UseKtx")
    var sleepDeadlineMs: Long
        get() = prefs.getLong(KEY_SLEEP_DEADLINE, 0L)
        set(value) = prefs.edit().putLong(KEY_SLEEP_DEADLINE, value.coerceAtLeast(0L)).apply()

    /** 用户最近设定的定时总分钟数（只用于展示/回填，实际以 [sleepDeadlineMs] 为准）。 */
    @Suppress("UseKtx")
    var sleepPresetMinutes: Int
        get() = prefs.getInt(KEY_SLEEP_PRESET, 0).coerceAtLeast(0)
        set(value) = prefs.edit().putInt(KEY_SLEEP_PRESET, value.coerceAtLeast(0)).apply()

    // ---------- QQ 音乐收藏歌单同步（v1.0.64：默认关闭，必须用户主动开启） ----------

    /**
     * 是否同步 QQ 音乐的「收藏歌单」。
     *
     * 默认 false：不在用户没同意时读取他的 QQ 收藏列表；
     * 开启后 [com.re.music.feature.online.MyPlaylistsPage] 才会拉取并缓存收藏歌单。
     */
    @Suppress("UseKtx")
    var qqFavoritePlaylistSync: Boolean
        get() = prefs.getBoolean(KEY_QQ_FAVORITE_PLAYLIST_SYNC, false)
        set(value) = prefs.edit().putBoolean(KEY_QQ_FAVORITE_PLAYLIST_SYNC, value).apply()

    // ---------- 在线收藏（v1.0.64） ----------

    /**
     * 在线收藏快照列表（最新在前）。
     *
     * JSON 存在 SharedPreferences 的字符串里；解析一次后缓存在 companion，
     * 写入时同步更新缓存，避免 UI 每次重组都解析。
     */
    fun onlineFavorites(): List<OnlineFavorite> {
        onlineFavoriteCache?.let { return it }
        val parsed = OnlineFavoriteJson.decode(prefs.getString(KEY_ONLINE_FAVORITES, ""))
        onlineFavoriteCache = parsed
        return parsed
    }

    @Suppress("UseKtx")
    private fun saveOnlineFavorites(list: List<OnlineFavorite>) {
        onlineFavoriteCache = list
        prefs.edit().putString(KEY_ONLINE_FAVORITES, OnlineFavoriteJson.encode(list)).apply()
    }

    fun isOnlineFavorite(track: Track): Boolean {
        if (track.onlineId.isBlank() || track.onlineSource.isBlank()) return false
        return onlineFavorites().any { it.source == track.onlineSource && it.id == track.onlineId }
    }

    /** 统一的收藏判定：本地曲目查正 id 集合，在线曲目查快照。 */
    /**
     * 备份恢复直接写回 SharedPreferences 后调用：清掉 companion 共享的收藏/在线收藏/最近播放缓存，
     * 让后续读取立即拿到最新持久化值，不必重启 App。
     */
    fun clearMemoryCachesAfterRestore() {
        favoriteCache = null
        onlineFavoriteCache = null
        recentCache = null
    }

    fun isTrackFavorite(track: Track): Boolean =
        if (track.id > 0L) isFavorite(track.id) else isOnlineFavorite(track)

    /** 切换在线收藏（按快照存，直链过期后可重新解析）；返回切换后是否已收藏。 */
    fun toggleOnlineFavorite(track: Track): Boolean {
        if (track.onlineId.isBlank() || track.onlineSource.isBlank()) return false
        val current = onlineFavorites()
        val existing = current.any { it.source == track.onlineSource && it.id == track.onlineId }
        val next = if (existing) {
            current.filterNot { it.source == track.onlineSource && it.id == track.onlineId }
        } else {
            val cover = track.coverUrl.ifBlank { track.matchedCoverUrl }
            listOf(
                OnlineFavorite(
                    source = track.onlineSource,
                    id = track.onlineId,
                    title = track.title,
                    artist = track.artist,
                    album = track.album,
                    durationMs = track.durationMs,
                    extra = track.onlineExtra,
                    mediaMid = track.onlineMediaMid,
                    coverUrl = cover,
                    addedAt = System.currentTimeMillis(),
                ),
            ) + current
        }
        saveOnlineFavorites(next)
        return !existing
    }

    fun removeOnlineFavorite(key: String) {
        val next = onlineFavorites().filterNot { it.key == key }
        if (next.size != onlineFavorites().size) saveOnlineFavorites(next)
    }

    /** 统一切换收藏；本地走原逻辑，在线走快照。返回切换后是否已收藏。 */
    fun toggleTrackFavorite(track: Track): Boolean =
        if (track.id > 0L) toggleFavorite(track.id) else toggleOnlineFavorite(track)

    // ---------- 最近在听 ----------

    /**
     * 最近播放的混合历史（v1.0.73）：本地 id 与在线快照共用一条时间线。
     *
     * 老版本只有 `recents` 逗号串；首次读取新键为空时自动迁移为本地条目。
     */
    fun recentEntries(): List<RecentEntry> {
        recentCache?.let { return it }
        val raw = prefs.getString(KEY_RECENT_ENTRIES, null)
        val parsed = if (raw.isNullOrBlank()) {
            RecentHistory.legacyLocal(prefs.getString(KEY_RECENTS, ""), RECENTS_LIMIT)
        } else {
            RecentHistory.decode(raw, RECENTS_LIMIT)
        }
        recentCache = parsed
        return parsed
    }

    /** 兼容旧调用：只取历史里的本地曲目 id，最新的在前，最多 [RECENTS_LIMIT] 条。 */
    fun recents(): List<Long> =
        recentEntries().filterIsInstance<RecentEntry.Local>().map { it.id }.take(RECENTS_LIMIT)

    /**
     * 记一条播放历史。
     *
     * 判据是「有没有本地文件」而不是「id 正不正」：解锁出来的曲目 id 是负数
     * （`-(abs(path.hashCode())+1)`，见 `UnlockRepository.trackOfFile`），可它们
     * 明明就在曲库里、能离线播，仍走本地 id 列表。
     * 在线曲目不存会过期的直链，改存 [OnlineFavorite] 快照，点开时重新解析；
     * 两类条目共用一条最近播放时间线。
     */
    @Suppress("UseKtx")
    fun recordRecent(track: Track) {
        val offline = track.path.isNotBlank() ||
            track.uri.startsWith("file:") ||
            track.uri.startsWith("content:")
        val current = recentEntries()
        if (offline) {
            if (track.id == 0L || track.id == NO_TRACK_ID) return
            val next = RecentHistory.recordLocal(current, track.id, RECENTS_LIMIT)
            recentCache = next
            persistRecentEntries(next)
            // 同步写旧键，防止回退旧版后最近在听整块消失
            val localIds = next.filterIsInstance<RecentEntry.Local>().map { it.id }
            prefs.edit().putString(KEY_RECENTS, localIds.joinToString(",")).apply()
            return
        }
        val favorite = OnlineFavorite.fromTrack(track) ?: return
        val next = RecentHistory.recordOnline(current, favorite, RECENTS_LIMIT)
        recentCache = next
        persistRecentEntries(next)
    }

    @Suppress("UseKtx")
    private fun persistRecentEntries(entries: List<RecentEntry>) {
        prefs.edit().putString(KEY_RECENT_ENTRIES, RecentHistory.encode(entries)).apply()
    }

    /** 春节限定图标自动切换开关：默认开启（除夕至正月十五春节图标，其余时间普通图标）。 */
    var springIconAuto: Boolean
        get() = prefs.getBoolean(KEY_SPRING_ICON_AUTO, true)
        set(value) = prefs.edit().putBoolean(KEY_SPRING_ICON_AUTO, value).apply()

    private companion object {
        const val KEY_SPRING_ICON_AUTO = "spring_icon_auto"
        /** "没有曲目"哨兵：`lastTrackId` 的初值。真实曲目 id 只会是正数（MediaStore）或 ≤ -1（在线/解锁）。 */
        const val NO_TRACK_ID = -1L
        const val KEY_LYRIC_WORD_COLORING = "lyric_word_coloring"
        const val KEY_LYRIC_CROSS_SOURCE_WORD = "lyric_cross_source_word"
        const val KEY_LYRIC_WORD_PREFER_KUGOU = "lyric_word_prefer_kugou"
        const val KEY_TRACK_ID = "last_track_id"
        const val KEY_POSITION = "last_position"
        const val KEY_EQ = "eq_enabled"
        const val KEY_LOUDNESS = "loudness_mb"
        const val KEY_VIRTUALIZER = "virtualizer_on"
        const val KEY_SPATIAL_ON = "spatial_on"
        const val KEY_SPATIAL_STRENGTH = "spatial_strength"
        const val KEY_SPATIAL_BASS = "spatial_bass"
        const val KEY_SPATIAL_REVERB = "spatial_reverb"
        const val KEY_SPATIAL_PRESET = "spatial_preset"
        const val KEY_SOUND_STYLE = "sound_style_id"
        const val KEY_SPEED = "playback_speed"
        const val KEY_SEARCH_SOURCE = "search_last_source"
        const val KEY_DAILY_SOURCE = "daily_last_source"
        const val KEY_KG_GUEST_DFID = "kg_guest_dfid"
        const val KEY_KG_GUEST_MID = "kg_guest_mid"
        const val KEY_FADE = "fade_enabled"
        const val KEY_FADE_MS = "fade_ms"
        const val KEY_CROSSFADE_ENABLED = "crossfade_enabled"
        const val KEY_CROSSFADE_MS = "crossfade_ms"
        const val KEY_SUPER_ISLAND_ENABLED = "super_island_lyric_enabled"
        const val KEY_ISLAND_SHARE_ENABLED = "island_share_enabled"
        const val KEY_WEB_REMOTE_ENABLED = "web_remote_enabled"
        const val KEY_SUPER_ISLAND_COVER = "super_island_show_cover"
        const val KEY_SUPER_ISLAND_THEME = "super_island_theme_color"
        const val KEY_STATUS_BAR_LYRIC_ENABLED = "status_bar_lyric_enabled"
        const val KEY_STATUS_BAR_LYRIC_ALIGN = "status_bar_lyric_align"
        const val KEY_STATUS_BAR_LYRIC_X_OFFSET = "status_bar_lyric_x_offset"
        const val KEY_STATUS_BAR_LYRIC_TOP_OFFSET = "status_bar_lyric_top_offset"
        const val KEY_STATUS_BAR_LYRIC_FONT_SP = "status_bar_lyric_font_sp"
        const val KEY_STATUS_BAR_LYRIC_COLOR = "status_bar_lyric_color"
        const val KEY_STATUS_BAR_LYRIC_SHOW_NEXT = "status_bar_lyric_show_next"
        const val KEY_STATUS_BAR_LYRIC_HIDE_PAUSED = "status_bar_lyric_hide_paused"
        const val KEY_SKIP_SILENCE = "skip_silence"
    const val KEY_REPLAY_GAIN = "replay_gain"
        const val KEY_SOUND_TUNING = "sound_tuning"
        const val KEY_PARAM_EQ = "param_eq_json"
        const val KEY_HIRES_PASSTHROUGH = "hires_passthrough"
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_ACCENT = "accent_id"
        const val KEY_ACCENT_MODE = "accent_mode"
        const val KEY_ACCENT_PRESET = "accent_preset"
        const val KEY_ACCENT_IMAGE_SEED = "accent_image_seed"
        const val KEY_ACCENT_CUSTOM_SEED = "accent_custom_seed"
        const val KEY_ACCENT_TINT = "accent_tint"
        const val KEY_FONT_SHADOW = "font_shadow"
        const val KEY_FONT_SHADOW_STRENGTH = "font_shadow_strength"
        const val KEY_FONT_SCALE = "font_scale"
        const val KEY_COVER_SHAPE = "player_cover_shape"
        const val KEY_PROGRESS_GLOW = "player_progress_glow"
        const val KEY_MINI_LYRIC = "mini_lyric_enabled"
        const val KEY_COVER_FLIP = "player_cover_flip"
        const val KEY_IMMERSIVE_COVER = "player_immersive_cover"
        const val KEY_LIQUID_LENS_NAV = "nav_liquid_lens_enabled"
        const val KEY_LIB_MERGE_ALBUM_ARTIST = "library_merge_album_artist"
        const val KEY_LIB_SPLIT_ARTISTS = "library_split_artists"
        const val KEY_LIB_ARTIST_PROTECTED_NAMES = "library_artist_protected_names"
        const val KEY_LIB_TAXONOMY_GRID = "library_taxonomy_grid"
        const val KEY_LIB_TAXONOMY_COLUMNS = "library_taxonomy_columns"
        const val KEY_WALLPAPER_PATH = "home_wallpaper_path"
        const val KEY_WALLPAPER_BLUR = "home_wallpaper_blur"
        const val KEY_WALLPAPER_SCRIM = "home_wallpaper_scrim"
        const val KEY_GLASS_ENABLED = "glass_enabled"
        const val KEY_GLASS_BLUR = "glass_blur"
        const val KEY_GLASS_OPACITY = "glass_opacity"
        const val KEY_GLASS_NAV_STYLE = "glass_nav_style"
        const val KEY_GLASS_NAV_LENS_HEIGHT = "glass_nav_lens_height"
        const val KEY_GLASS_NAV_LENS_AMOUNT = "glass_nav_lens_amount"
        const val KEY_GLASS_NAV_LENS_CHROMATIC = "glass_nav_lens_chromatic"
        const val KEY_GLASS_NAV_FROST_BLUR = "glass_nav_frost_blur"
        const val KEY_GLASS_NAV_FROST_OPACITY = "glass_nav_frost_opacity"
        const val KEY_GLASS_NAV_SOLID_TINT = "glass_nav_solid_tint"
        const val KEY_GLASS_CARDS = "glass_cards_enabled"
        const val KEY_UI_STYLE = "ui_style"
        const val KEY_FAVORITES = "favorites"
        const val KEY_RECENTS = "recents"
        const val KEY_RECENT_ENTRIES = "recent_entries_json"
        const val KEY_MIN_DURATION = "scan_min_duration"
        const val KEY_EXCLUDED_FOLDERS = "scan_excluded_folders"
        const val KEY_DOWNLOAD_DIR_URI = "download_dir_uri"
        const val KEY_DOWNLOAD_DIR_LABEL = "download_dir_label"

        /** 首次进入的说明是否已确认过。 */
        const val KEY_INTRO_ACCEPTED = "intro_accepted"

        /**
         * v0.15.79 起带免责声明的新版说明弹窗。
         * 单开一个键：老用户身上的 `intro_accepted` 早就是 true，沿用旧键就永远不会再弹。
         */
        const val KEY_INTRO_V2_ACCEPTED = "intro_v2_accepted"
        const val KEY_SPLASH_POSTER_ENABLED = "splash_poster_enabled"
        const val KEY_SPLASH_POSTER_PATH = "splash_poster_path"
        const val KEY_SPLASH_DURATION_MS = "splash_duration_ms"
        const val KEY_UNLOCK_KEEP_ORIGINAL = "unlock_keep_original"
        const val KEY_UNLOCK_KEEP_BACKUP = "unlock_keep_backup"
        const val KEY_UNLOCK_AUTO_REPLACE = "unlock_auto_replace"
        const val KEY_LAST_SWEEP = "unlock_last_sweep"
        const val KEY_LAST_SWEEP_FOUND = "unlock_last_sweep_found"
        const val KEY_REPORT_ENABLED = "report_enabled"
        const val KEY_REPORT_LAST_RESULT = "report_last_result"
        const val KEY_REPORT_LAST_AT = "report_last_at"
        const val KEY_SLEEP_DEADLINE = "sleep_deadline_ms"
        const val KEY_SLEEP_PRESET = "sleep_preset_minutes"
        const val KEY_QQ_FAVORITE_PLAYLIST_SYNC = "qq_favorite_playlist_sync"
        const val KEY_ONLINE_FAVORITES = "online_favorites_json"
        const val RECENTS_LIMIT = 20

        /** 收藏集合的内存缓存；companion 里跨实例共享（全 App 有两处 new SettingsStore）。 */
        @Volatile
        private var favoriteCache: Set<Long>? = null

        /** 在线收藏快照的内存缓存；写入时同步替换，避免每次判定都解析 JSON。 */
        @Volatile
        private var onlineFavoriteCache: List<OnlineFavorite>? = null

        /** 最近在听混合历史的缓存；写入时同步更新。 */
        @Volatile
        private var recentCache: List<RecentEntry>? = null
        const val KEY_DESKTOP_LYRIC_ENABLED = "desktop_lyric_enabled"
        const val KEY_DESKTOP_LYRIC_LOCKED = "desktop_lyric_locked"
        const val KEY_DESKTOP_LYRIC_FONT_SP = "desktop_lyric_font_sp"
        const val KEY_DESKTOP_LYRIC_COLOR = "desktop_lyric_color"
        const val KEY_DESKTOP_LYRIC_NEXT = "desktop_lyric_show_next"
        const val KEY_DESKTOP_LYRIC_BACKDROP = "desktop_lyric_backdrop"
        const val KEY_DESKTOP_LYRIC_HIDE_PAUSED = "desktop_lyric_hide_paused"
        const val KEY_DESKTOP_LYRIC_X = "desktop_lyric_x"
        const val KEY_DESKTOP_LYRIC_Y = "desktop_lyric_y"
        const val KEY_DOWNLOAD_NAME_TEMPLATE = "download_name_template"
        const val KEY_SUPER_LYRIC_PUSH_ENABLED = "super_lyric_push_enabled"
    }

    // ---------- HyperOS 超级岛 / 状态栏歌词（v1.0.123，置于类末尾保持原有行号稳定） ----------
    var superIslandLyricEnabled: Boolean
        get() = prefs.getBoolean(KEY_SUPER_ISLAND_ENABLED, false)
        set(value) = prefs.edit { putBoolean(KEY_SUPER_ISLAND_ENABLED, value) }

    /** 第 9 口：超级岛长按拖拽分享卡片（媒体通知 param_island.shareData），默认开启。 */
    var islandShareEnabled: Boolean
        get() = prefs.getBoolean(KEY_ISLAND_SHARE_ENABLED, true)
        set(value) = prefs.edit { putBoolean(KEY_ISLAND_SHARE_ENABLED, value) }

    /** 第 10 口：局域网网页遥控服务开关，默认关闭（手动开启才监听端口）。 */
    var webRemoteEnabled: Boolean
        get() = prefs.getBoolean(KEY_WEB_REMOTE_ENABLED, false)
        set(value) = prefs.edit { putBoolean(KEY_WEB_REMOTE_ENABLED, value) }

    var superIslandShowCover: Boolean
        get() = prefs.getBoolean(KEY_SUPER_ISLAND_COVER, false)
        set(value) = prefs.edit { putBoolean(KEY_SUPER_ISLAND_COVER, value) }

    var superIslandThemeColor: Boolean
        get() = prefs.getBoolean(KEY_SUPER_ISLAND_THEME, true)
        set(value) = prefs.edit { putBoolean(KEY_SUPER_ISLAND_THEME, value) }

    var statusBarLyricEnabled: Boolean
        get() = prefs.getBoolean(KEY_STATUS_BAR_LYRIC_ENABLED, false)
        set(value) = prefs.edit { putBoolean(KEY_STATUS_BAR_LYRIC_ENABLED, value) }

    var statusBarLyricAlign: Int
        get() = prefs.getInt(KEY_STATUS_BAR_LYRIC_ALIGN, 1).coerceIn(0, 2)
        set(value) = prefs.edit { putInt(KEY_STATUS_BAR_LYRIC_ALIGN, value.coerceIn(0, 2)) }

    var statusBarLyricXOffsetDp: Int
        get() = prefs.getInt(KEY_STATUS_BAR_LYRIC_X_OFFSET, 0).coerceIn(-240, 240)
        set(value) = prefs.edit { putInt(KEY_STATUS_BAR_LYRIC_X_OFFSET, value.coerceIn(-240, 240)) }

    var statusBarLyricTopOffsetDp: Int
        get() = prefs.getInt(KEY_STATUS_BAR_LYRIC_TOP_OFFSET, 14).coerceIn(-4, 40)
        set(value) = prefs.edit { putInt(KEY_STATUS_BAR_LYRIC_TOP_OFFSET, value.coerceIn(-4, 40)) }

    var statusBarLyricFontSp: Int
        get() = prefs.getInt(KEY_STATUS_BAR_LYRIC_FONT_SP, 13).coerceIn(10, 20)
        set(value) = prefs.edit { putInt(KEY_STATUS_BAR_LYRIC_FONT_SP, value.coerceIn(10, 20)) }

    var statusBarLyricColorMode: Int
        get() = prefs.getInt(KEY_STATUS_BAR_LYRIC_COLOR, 0).coerceIn(0, 2)
        set(value) = prefs.edit { putInt(KEY_STATUS_BAR_LYRIC_COLOR, value.coerceIn(0, 2)) }

    var statusBarLyricShowNext: Boolean
        get() = prefs.getBoolean(KEY_STATUS_BAR_LYRIC_SHOW_NEXT, false)
        set(value) = prefs.edit { putBoolean(KEY_STATUS_BAR_LYRIC_SHOW_NEXT, value) }

    var statusBarLyricHidePaused: Boolean
        get() = prefs.getBoolean(KEY_STATUS_BAR_LYRIC_HIDE_PAUSED, true)
        set(value) = prefs.edit { putBoolean(KEY_STATUS_BAR_LYRIC_HIDE_PAUSED, value) }

    // ---------- 桌面大字歌词悬浮窗（v1.0.124，置于类末尾保持上方原有行号稳定） ----------

    var desktopLyricEnabled: Boolean
        get() = prefs.getBoolean(KEY_DESKTOP_LYRIC_ENABLED, false)
        set(value) = prefs.edit { putBoolean(KEY_DESKTOP_LYRIC_ENABLED, value) }

    var desktopLyricLocked: Boolean
        get() = prefs.getBoolean(KEY_DESKTOP_LYRIC_LOCKED, false)
        set(value) = prefs.edit { putBoolean(KEY_DESKTOP_LYRIC_LOCKED, value) }

    var desktopLyricFontSp: Int
        get() = prefs.getInt(KEY_DESKTOP_LYRIC_FONT_SP, 24).coerceIn(18, 38)
        set(value) = prefs.edit { putInt(KEY_DESKTOP_LYRIC_FONT_SP, value.coerceIn(18, 38)) }

    var desktopLyricColorMode: Int
        get() = prefs.getInt(KEY_DESKTOP_LYRIC_COLOR, 0).coerceIn(0, 2)
        set(value) = prefs.edit { putInt(KEY_DESKTOP_LYRIC_COLOR, value.coerceIn(0, 2)) }

    var desktopLyricShowNext: Boolean
        get() = prefs.getBoolean(KEY_DESKTOP_LYRIC_NEXT, true)
        set(value) = prefs.edit { putBoolean(KEY_DESKTOP_LYRIC_NEXT, value) }

    var desktopLyricBackdrop: Boolean
        get() = prefs.getBoolean(KEY_DESKTOP_LYRIC_BACKDROP, false)
        set(value) = prefs.edit { putBoolean(KEY_DESKTOP_LYRIC_BACKDROP, value) }

    var desktopLyricHidePaused: Boolean
        get() = prefs.getBoolean(KEY_DESKTOP_LYRIC_HIDE_PAUSED, false)
        set(value) = prefs.edit { putBoolean(KEY_DESKTOP_LYRIC_HIDE_PAUSED, value) }

    var desktopLyricX: Int
        get() = prefs.getInt(KEY_DESKTOP_LYRIC_X, -1)
        set(value) = prefs.edit { putInt(KEY_DESKTOP_LYRIC_X, value) }

    var desktopLyricY: Int
        get() = prefs.getInt(KEY_DESKTOP_LYRIC_Y, -1)
        set(value) = prefs.edit { putInt(KEY_DESKTOP_LYRIC_Y, value) }

    /** 下载文件命名模板（空字符串代表默认 `{artist} - {title}`）；只影响之后新开始的下载。 */
    var downloadNameTemplate: String
        get() = prefs.getString(KEY_DOWNLOAD_NAME_TEMPLATE, "") ?: ""
        set(value) = prefs.edit { putString(KEY_DOWNLOAD_NAME_TEMPLATE, value.take(200)) }

    /** SuperLyric / SuperLyricX 歌词推送开关，默认关闭（开启后才把本地/在线词源推给外部歌词中枢）。 */
    var superLyricPushEnabled: Boolean
        get() = prefs.getBoolean(KEY_SUPER_LYRIC_PUSH_ENABLED, false)
        set(value) = prefs.edit { putBoolean(KEY_SUPER_LYRIC_PUSH_ENABLED, value) }
}

/**
 * 「忽略短音频」阈值的展示文案。
 *
 * 用户能自己填任意秒数（1–600），所以不能只按固定档位拼字符串：
 * 整分钟按分钟说（`< 2 分钟`），不足一分钟按秒说（`< 45 秒`），
 * 90 秒这种跨档的说成 `< 1 分 30 秒`——写成 `< 90 秒` 用户还得自己算。
 */
fun minDurationLabel(sec: Int): String = when {
    sec <= 0 -> "不忽略"
    sec < 60 -> "< $sec 秒"
    sec % 60 == 0 -> "< ${sec / 60} 分钟"
    else -> "< ${sec / 60} 分 ${sec % 60} 秒"
}