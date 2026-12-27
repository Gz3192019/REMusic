package com.re.music.data.track

import android.content.Context
import com.re.music.data.Track
import org.json.JSONObject

/**
 * 曲目元数据编辑覆盖层（v1.0.80 引入；v1.0.108 扩展专辑艺术家；v1.0.124 流派/年份/音轨号；
 * v1.0.130 第 8 口扩展作曲 / 作词 / 星级评分与自定义歌词文本覆盖 lyric）。
 *
 * 只改 App 内的展示与歌词加载覆盖，绝不写回或改动原音频文件标签；
 * 按曲目 id 存一份 JSON，扫库、冷启动读缓存后统一叠加，重启仍然生效（本地 MediaStore 正 id 曲目）。
 * 每一项都保留首次编辑前的原值，输入留空或与原值一致时不记覆盖；字段与歌词全空时删除覆盖恢复原标签。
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
        val composer: String = "",
        val lyricist: String = "",
        val rating: Int = 0,
        /** 自定义歌词覆盖文本（LRC/纯文本均可，走 LyricsLoader.parseText）；空串 = 不覆盖歌词。 */
        val lyric: String = "",
        val origTitle: String = "",
        val origArtist: String = "",
        val origAlbum: String = "",
        val origAlbumArtist: String = "",
        val origMatchedAlbum: String = "",
        val origGenre: String = "",
        val origYear: String = "",
        val origTrackNumber: String = "",
        val origComposer: String = "",
        val origLyricist: String = "",
    ) {
        val isEmpty: Boolean
            get() = title.isBlank() && artist.isBlank() && album.isBlank() && albumArtist.isBlank() &&
                genre.isBlank() && year.isBlank() && trackNumber.isBlank() &&
                composer.isBlank() && lyricist.isBlank() && rating !in 1..5 && lyric.isBlank()
    }

    fun hasOverride(context: Context, trackId: Long): Boolean = load(context).containsKey(trackId)

    /** 读取某曲目的自定义歌词覆盖文本（无覆盖返回空串）。 */
    fun lyricFor(context: Context, trackId: Long): String = load(context)[trackId]?.lyric.orEmpty()

    /**
     * 单独保存某曲目的自定义歌词覆盖（留空即清除歌词覆盖，其它字段覆盖不动）。
     * 清除后若整条覆盖已无任何字段与歌词，自动删除覆盖项。
     */
    @Suppress("UseKtx")
    fun saveLyric(context: Context, trackId: Long, text: String): Boolean {
        val trimmed = text.trim()
        val map = load(context)
        val old = map[trackId]
        if (trimmed.isEmpty() && old == null) return false
        if (trimmed.isEmpty() && old != null) {
            val next = old.copy(lyric = "")
            if (next.isEmpty) map.remove(trackId) else map[trackId] = next
        } else {
            map[trackId] = (old ?: Override()).copy(lyric = trimmed)
        }
        prefs(context).edit().putString(KEY_OVERRIDES, encodeMap(map)).apply()
        return true
    }

    /**
     * 保存一首的覆盖并返回叠加后的最新 Track；全部字段与原标签一致且无歌词覆盖时删除覆盖、恢复原值。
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
        composer: String = "",
        lyricist: String = "",
        rating: Int = 0,
    ): Track {
        val map = load(context)
        val old = map[track.id]
        val orig = TrackMetaModel.Fields(
            title = if (old != null) old.origTitle.ifBlank { track.title } else track.title,
            artist = if (old != null) old.origArtist.ifBlank { track.artist } else track.artist,
            album = if (old != null) old.origAlbum else track.album,
            albumArtist = if (old != null) old.origAlbumArtist.ifBlank { track.albumArtist } else track.albumArtist,
            genre = if (old != null) old.origGenre else track.genre,
            year = if (old != null) old.origYear else track.year,
            trackNumber = if (old != null) old.origTrackNumber else track.trackNumber,
            composer = if (old != null) old.origComposer else track.composer,
            lyricist = if (old != null) old.origLyricist else track.lyricist,
            rating = 0,
        )
        val origMatchedAlbum = old?.origMatchedAlbum ?: track.matchedAlbum
        val lyric = old?.lyric.orEmpty()
        val res = TrackMetaModel.resolve(
            TrackMetaModel.Fields(
                title = title, artist = artist, album = album, albumArtist = albumArtist,
                genre = genre, year = year, trackNumber = trackNumber,
                composer = composer, lyricist = lyricist, rating = rating,
            ),
            orig,
        )
        val effectiveRes = if (res.isNoOverride && lyric.isNotEmpty()) {
            // 字段全清但仍有歌词覆盖：保留覆盖项，展示字段回落原标签
            res.copy(
                effective = orig.copy(title = orig.title.ifBlank { track.title }.ifBlank { "未知歌曲" }),
            )
        } else {
            res
        }
        if (effectiveRes.isNoOverride && lyric.isEmpty()) {
            map.remove(track.id)
        } else {
            val ov = effectiveRes.overrideFields
            map[track.id] = Override(
                title = ov.title,
                artist = ov.artist,
                album = ov.album,
                albumArtist = ov.albumArtist,
                genre = ov.genre,
                year = ov.year,
                trackNumber = ov.trackNumber,
                composer = ov.composer,
                lyricist = ov.lyricist,
                rating = ov.rating,
                lyric = lyric,
                origTitle = orig.title,
                origArtist = orig.artist,
                origAlbum = orig.album,
                origAlbumArtist = orig.albumArtist,
                origMatchedAlbum = origMatchedAlbum,
                origGenre = orig.genre,
                origYear = orig.year,
                origTrackNumber = orig.trackNumber,
                origComposer = orig.composer,
                origLyricist = orig.lyricist,
            )
        }
        prefs(context).edit().putString(KEY_OVERRIDES, encodeMap(map)).apply()
        return TrackMetaModel.applyResolution(track, effectiveRes, origMatchedAlbum)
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
                    .put("composer", o.composer).put("lyricist", o.lyricist).put("rating", o.rating)
                    .put("lyric", o.lyric)
                    .put("origTitle", o.origTitle).put("origArtist", o.origArtist)
                    .put("origAlbum", o.origAlbum).put("origAlbumArtist", o.origAlbumArtist)
                    .put("origMatchedAlbum", o.origMatchedAlbum)
                    .put("origGenre", o.origGenre).put("origYear", o.origYear)
                    .put("origTrackNumber", o.origTrackNumber)
                    .put("origComposer", o.origComposer).put("origLyricist", o.origLyricist),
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
                    composer = o.optString("composer", ""),
                    lyricist = o.optString("lyricist", ""),
                    rating = TrackMetaModel.sanitizeRating(o.optInt("rating", 0)),
                    lyric = o.optString("lyric", ""),
                    origTitle = o.optString("origTitle", ""),
                    origArtist = o.optString("origArtist", ""),
                    origAlbum = o.optString("origAlbum", ""),
                    origAlbumArtist = o.optString("origAlbumArtist", ""),
                    origMatchedAlbum = o.optString("origMatchedAlbum", ""),
                    origGenre = o.optString("origGenre", ""),
                    origYear = o.optString("origYear", ""),
                    origTrackNumber = o.optString("origTrackNumber", ""),
                    origComposer = o.optString("origComposer", ""),
                    origLyricist = o.optString("origLyricist", ""),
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
        composer = o.composer.ifBlank { o.origComposer },
        lyricist = o.lyricist.ifBlank { o.origLyricist },
        rating = TrackMetaModel.sanitizeRating(o.rating),
    )
}
