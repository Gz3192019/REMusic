package com.re.music.data.library

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.mutableIntStateOf
import com.re.music.feature.library.ArtistFavoriteRecord
import com.re.music.feature.library.decodeArtistFavorites
import com.re.music.feature.library.encodeArtistFavorites
import com.re.music.feature.library.toggledArtistFavorites
import java.util.Locale

/**
 * 第 6.4 口「歌手收藏」本地存储（独立 prefs 文件，与单曲收藏解耦；只存歌手名字符串，不写音频标签）。
 * 通过 [revision] Compose 状态驱动页面即时刷新。
 */
object ArtistFavoritesStore {
    private const val PREFS_NAME = "remusic_artist_favorites"
    private const val KEY_ENTRIES = "entries"
    private const val MAX_ENTRIES = 500

    private var prefs: SharedPreferences? = null
    private var records: List<ArtistFavoriteRecord> = emptyList()

    val revision = mutableIntStateOf(0)

    @Volatile
    private var initialized = false

    @Synchronized
    fun init(context: Context) {
        if (initialized) return
        val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = sp
        records = decodeArtistFavorites(sp.getString(KEY_ENTRIES, ""))
        initialized = true
    }

    @Synchronized
    fun isFavorite(name: String): Boolean {
        val k = name.trim().lowercase(Locale.ROOT)
        return records.any { it.key == k }
    }

    fun allRecords(): List<ArtistFavoriteRecord> = records

    fun favoriteKeys(): Set<String> = records.map { it.key }.toSet()

    /** 切换收藏状态并持久化，返回切换后是否为收藏。 */
    @SuppressLint("UseKtx")
    @Synchronized
    fun toggle(context: Context, name: String): Boolean {
        init(context)
        val (next, isFav) = toggledArtistFavorites(records, name, System.currentTimeMillis(), MAX_ENTRIES)
        records = next
        prefs?.edit()?.putString(KEY_ENTRIES, encodeArtistFavorites(next))?.apply()
        revision.intValue += 1
        return isFav
    }
}
