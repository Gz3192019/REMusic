package com.re.music.data.track

import android.content.Context
import com.re.music.data.Track
import org.json.JSONObject

/**
 * 曲目元数据编辑覆盖层（v1.0.80 引入；v1.0.108 扩展专辑艺术家并统一走 TrackMetaModel 纯计算）。
 *
 * 只改 App 内的展示覆盖（歌名 / 歌手 / 专辑 / 专辑艺术家），绝不写回或改动原音频文件标签；
 * 按曲目 id 存一份 JSON，扫库、冷启动读缓存后统一叠加，重启仍然生效（本地 MediaStore 正 id 曲目）。
 * 每一项都保留首次编辑前的原值，输入留空或与原值一致时不记覆盖，全部一致/全空时删除覆盖恢复原标签。
 */
object TrackOverrideStore {

    private const val PREFS = "remusic_track_overrides"

    private const val KEY_OVERRIDES = "overrides_json"

    data class Override(
        val title: String = "",
        val artist: String = "",
        val album: String = "",
        val albumArtist: String = "",
        val genre: String = "",
        val year: String = "",
        val trackNumber: String = "",
        val origTitle: String = "",
        val origArtist: String = "",
        val origAlbum: String = "",
        val origAlbumArtist: String = "",
        val origMatchedAlbum: String = "",
        val origGenre: String = "",
        val origYear: String = "",
        val origTrackNumber: String = "",
    ) {
        val isEmpty: Boolean
            get() = title.isBlank() && artist.isBlank() && album.isBlank() && albumArtist.isBlank() &&
                genre.isBlank() && year.isBlank() && trackNumber.isBlank()
    }

    fun hasOverride(context: Context, trackId: Long): Boolean = load(context).containsKey(trackId)

    /**
     * 保存一首的覆盖并返回叠加后的最新 Track；四项合并结果与原标签一致时删除覆盖、恢复原值。
     * [track] 传当前生效的 Track（可能已叠加上一次编辑）；内部保留首次编辑前的原标签用于留空回落。
     */
    @Suppress("UseKtx")
    fun save(
        context: Context,
        track: Track,
        title: String,
        artist: String,
        album: String,
        albumArtist: String = "",
        genre: String = "",
        year: String = "",
        trackNumber: String = "",
    ): Track {
        val map = load(context)
        val old = map[track.id]
        val orig = TrackMetaModel.Fields(
            title = if (old != null) old.origTitle.ifBlank { track.title } else track.title,
            artist = if (old != null) old.origArtist.ifBlank { track.artist } else track.artist,
            album = if (old != null) old.origAlbum else track.album,
            albumArtist = if (old != null) old.origAlbumArtist.ifBlank { track.albumArtist } else track.albumArtist,
            // 新扩展字段直接读首次记录的原值（原值为空串时也不误取已被覆盖的当前值）
            genre = if (old != null) old.origGenre else track.genre,
            year = if (old != null) old.origYear else track.year,
            trackNumber = if (old != null) old.origTrackNumber else track.trackNumber,
        )
        val origMatchedAlbum = old?.origMatchedAlbum ?: track.matchedAlbum
        val res = TrackMetaModel.resolve(
            TrackMetaModel.Fields(
                title = title, artist = artist, album = album, albumArtist = albumArtist,
                genre = genre, year = year, trackNumber = trackNumber,
            ),
            orig,
        )
        if (res.isNoOverride) {
            map.remove(track.id)
        } else {
            val ov = res.overrideFields
            map[track.id] = Override(
                title = ov.title,
                artist = ov.artist,
                album = ov.album,
                albumArtist = ov.albumArtist,
                genre = ov.genre,
                year = ov.year,
                trackNumber = ov.trackNumber,
                origTitle = orig.title,
                origArtist = orig.artist,
                origAlbum = orig.album,
                origAlbumArtist = orig.albumArtist,
                origMatchedAlbum = origMatchedAlbum,
                origGenre = orig.genre,
                origYear = orig.year,
                origTrackNumber = orig.trackNumber,
            )
        }
        prefs(context).edit().putString(KEY_OVERRIDES, encodeMap(map)).apply()
        return TrackMetaModel.applyResolution(track, res, origMatchedAlbum)
    }

    /** 备份导出：返回原始覆盖 JSON（未写入时为空串）。 */
    fun exportRaw(context: Context): String = prefs(context).getString(KEY_OVERRIDES, "").orEmpty()

    /** 备份恢复：按曲目 id 合并写入覆盖项（跳过空覆盖），返回合并的条目数。 */
    @android.annotation.SuppressLint("UseKtx")
    fun mergeFromJson(context: Context, raw: String): Int {
        if (raw.isBlank()) return 0
        val incoming = parseRaw(raw).filterValues { !it.isEmpty }
        if (incoming.isEmpty()) return 0
        val merged = load(context)
        incoming.forEach { (id, ov) -> merged[id] = ov }
        prefs(context).edit().putString(KEY_OVERRIDES, encodeMap(merged)).apply()
        return incoming.size
    }

    private fun encodeMap(map: Map<Long, Override>): String {
        val root = JSONObject()
        map.forEach { (id, o) ->
            root.put(
                id.toString(),
                JSONObject()
                    .put("title", o.title).put("artist", o.artist).put("album", o.album)
                    .put("albumArtist", o.albumArtist)
                    .put("genre", o.genre).put("year", o.year).put("trackNumber", o.trackNumber)
                    .put("origTitle", o.origTitle).put("origArtist", o.origArtist)
                    .put("origAlbum", o.origAlbum).put("origAlbumArtist", o.origAlbumArtist)
                    .put("origMatchedAlbum", o.origMatchedAlbum)
                    .put("origGenre", o.origGenre).put("origYear", o.origYear)
                    .put("origTrackNumber", o.origTrackNumber),
            )
        }
        return root.toString()
    }

    private fun parseRaw(raw: String?): MutableMap<Long, Override> {
        val out = HashMap<Long, Override>()
        if (raw.isNullOrBlank()) return out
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
                    albumArtist = o.optString("albumArtist", ""),
                    genre = o.optString("genre", ""),
                    year = o.optString("year", ""),
                    trackNumber = o.optString("trackNumber", ""),
                    origTitle = o.optString("origTitle", ""),
                    origArtist = o.optString("origArtist", ""),
                    origAlbum = o.optString("origAlbum", ""),
                    origAlbumArtist = o.optString("origAlbumArtist", ""),
                    origMatchedAlbum = o.optString("origMatchedAlbum", ""),
                    origGenre = o.optString("origGenre", ""),
                    origYear = o.optString("origYear", ""),
                    origTrackNumber = o.optString("origTrackNumber", ""),
                )
            }
        } catch (_: Throwable) {
        }
        return out
    }

    fun applyAll(context: Context, tracks: List<Track>): List<Track> {
        val map = load(context)
        if (map.isEmpty()) return tracks
        return tracks.map { t -> map[t.id]?.let { overlay(t, it) } ?: t }
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun load(context: Context): MutableMap<Long, Override> =
        parseRaw(prefs(context).getString(KEY_OVERRIDES, null))

    private fun overlay(track: Track, o: Override): Track = track.copy(
        title = o.title.ifBlank { o.origTitle.ifBlank { track.title } },
        artist = o.artist.ifBlank { o.origArtist.ifBlank { track.artist } },
        album = o.album.ifBlank { o.origAlbum },
        // 联网匹配到的专辑名优先级高于原始 album，编辑专辑时一并覆盖，否则显示不出来
        matchedAlbum = o.album.ifBlank { o.origMatchedAlbum.ifBlank { track.matchedAlbum } },
        albumArtist = o.albumArtist.ifBlank { o.origAlbumArtist },
        genre = o.genre.ifBlank { o.origGenre },
        year = o.year.ifBlank { o.origYear },
        trackNumber = o.trackNumber.ifBlank { o.origTrackNumber },
    )
}
