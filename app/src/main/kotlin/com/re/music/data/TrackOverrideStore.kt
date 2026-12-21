package com.re.music.data

import android.content.Context
import org.json.JSONObject

/**
 * 曲目元数据编辑（v1.0.80）。
 *
 * 只改 App 内的展示覆盖（标题 / 歌手 / 专辑），不写回音频文件标签，避免破坏原文件；
 * 按曲目 id 存一份 JSON，扫库、冷启动读缓存后统一叠加，重启仍然生效。
 * 每一项都保留首次编辑前的原值，输入框留空时用它恢复。
 */
object TrackOverrideStore {

    private const val PREFS = "remusic_track_overrides"
    private const val KEY_OVERRIDES = "overrides_json"

    data class Override(
        val title: String = "",
        val artist: String = "",
        val album: String = "",
        val origTitle: String = "",
        val origArtist: String = "",
        val origAlbum: String = "",
        val origMatchedAlbum: String = "",
    ) {
        val isEmpty: Boolean get() = title.isBlank() && artist.isBlank() && album.isBlank()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun load(context: Context): MutableMap<Long, Override> {
        val out = HashMap<Long, Override>()
        val raw = prefs(context).getString(KEY_OVERRIDES, "") ?: return out
        if (raw.isBlank()) return out
        try {
            val root = JSONObject(raw)
            val keys = root.keys()
            while (keys.hasNext()) {
                val id = keys.next().toLongOrNull() ?: continue
                val o = root.optJSONObject(id.toString()) ?: continue
                out[id] = Override(
                    title = o.optString("title", ""),
                    artist = o.optString("artist", ""),
                    album = o.optString("album", ""),
                    origTitle = o.optString("origTitle", ""),
                    origArtist = o.optString("origArtist", ""),
                    origAlbum = o.optString("origAlbum", ""),
                    origMatchedAlbum = o.optString("origMatchedAlbum", ""),
                )
            }
        } catch (_: Throwable) {
        }
        return out
    }

    /**
     * 保存一首的覆盖并返回叠加后的最新 Track；三项都为空时删除覆盖、恢复原值。
     * [track] 传当前生效的 Track（可能已叠加上一次编辑）；首次编辑时它就是原始值。
     */
    @Suppress("UseKtx")
    fun save(context: Context, track: Track, title: String, artist: String, album: String): Track {
        val map = load(context)
        val old = map[track.id]
        val origTitle = old?.origTitle?.ifBlank { track.title } ?: track.title
        val origArtist = old?.origArtist?.ifBlank { track.artist } ?: track.artist
        val origAlbum = old?.origAlbum?.ifBlank { track.album } ?: track.album
        val origMatchedAlbum = if (old != null) old.origMatchedAlbum else track.matchedAlbum
        val value = Override(
            title = title.trim(),
            artist = artist.trim(),
            album = album.trim(),
            origTitle = origTitle,
            origArtist = origArtist,
            origAlbum = origAlbum,
            origMatchedAlbum = origMatchedAlbum,
        )
        if (value.isEmpty) map.remove(track.id) else map[track.id] = value
        val root = JSONObject()
        map.forEach { (id, o) ->
            root.put(
                id.toString(),
                JSONObject()
                    .put("title", o.title).put("artist", o.artist).put("album", o.album)
                    .put("origTitle", o.origTitle).put("origArtist", o.origArtist)
                    .put("origAlbum", o.origAlbum).put("origMatchedAlbum", o.origMatchedAlbum),
            )
        }
        prefs(context).edit().putString(KEY_OVERRIDES, root.toString()).apply()
        return track.copy(
            title = if (value.isEmpty) origTitle else value.title.ifBlank { origTitle },
            artist = if (value.isEmpty) origArtist else value.artist.ifBlank { origArtist },
            album = if (value.isEmpty) origAlbum else value.album.ifBlank { origAlbum },
            matchedAlbum = if (value.isEmpty) origMatchedAlbum else value.album.ifBlank { origMatchedAlbum },
        )
    }

    fun applyAll(context: Context, tracks: List<Track>): List<Track> {
        val map = load(context)
        if (map.isEmpty()) return tracks
        return tracks.map { t -> map[t.id]?.let { overlay(t, it) } ?: t }
    }

    private fun overlay(track: Track, o: Override): Track = track.copy(
        title = o.title.ifBlank { o.origTitle.ifBlank { track.title } },
        artist = o.artist.ifBlank { o.origArtist.ifBlank { track.artist } },
        album = o.album.ifBlank { o.origAlbum.ifBlank { track.album } },
        // 联网匹配到的专辑名优先级高于原始 album，编辑专辑时一并覆盖，否则显示不出来
        matchedAlbum = o.album.ifBlank { o.origMatchedAlbum.ifBlank { track.matchedAlbum } },
    )
}