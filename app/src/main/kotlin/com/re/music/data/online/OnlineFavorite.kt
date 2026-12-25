package com.re.music.data.online

import com.re.music.data.Track
import com.re.music.data.online.OnlineSong
import com.re.music.data.online.Source
import org.json.JSONArray
import org.json.JSONObject

/**
 * 在线收藏快照（v1.0.64）。
 *
 * 在线曲目的直链十几分钟就过期，不能只存 URL/id；这里保存曲目身份与展示信息，
 * 点开时按 [toSong] 重建 [OnlineSong] 再走 [com.re.music.data.online.Resolve] 重新解析。
 */
data class OnlineFavorite(
    val source: String,
    val id: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val durationMs: Long = 0L,
    val extra: String = "",
    val mediaMid: String = "",
    val coverUrl: String = "",
    val addedAt: Long = 0L,
) {
    val key: String get() = "$source:$id"

    fun toSong(): OnlineSong? {
        val src = runCatching { Source.valueOf(source) }.getOrNull() ?: return null
        if (id.isBlank()) return null
        return OnlineSong(
            source = src,
            id = id,
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            extra = extra,
            coverUrl = coverUrl,
            mediaMid = mediaMid,
        )
    }

    fun toTrack(): Track {
        val stableId = -((key.hashCode().toLong() and 0x7FFFFFFFL) + 1L)
        return Track(
            id = stableId,
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            format = "在线",
            uri = "",
            path = "",
            albumId = 0L,
            onlineId = id,
            onlineSource = source,
            onlineExtra = extra,
            onlineMediaMid = mediaMid,
            coverUrl = coverUrl,
            metaMatched = true,
            matchedCoverUrl = coverUrl,
            matchedAlbum = album,
        )
    }

    companion object {
        /** 从已解析/在播的在线 [Track] 抽取可持久化的身份快照；本地曲目返回 null。 */
        fun fromTrack(track: Track): OnlineFavorite? {
            if (track.onlineId.isBlank() || track.onlineSource.isBlank()) return null
            return OnlineFavorite(
                source = track.onlineSource,
                id = track.onlineId,
                title = track.title,
                artist = track.artist,
                album = track.album,
                durationMs = track.durationMs,
                extra = track.onlineExtra,
                mediaMid = track.onlineMediaMid,
                coverUrl = track.coverUrl.ifBlank { track.matchedCoverUrl },
                addedAt = System.currentTimeMillis(),
            )
        }
    }
}

/** 在线收藏快照的 JSON 编解码（收藏夹与「最近在听」共用）。 */
object OnlineFavoriteJson {
    fun encode(list: List<OnlineFavorite>): String {
        val arr = JSONArray()
        list.forEach { arr.put(encodeOne(it)) }
        return arr.toString()
    }

    fun decode(raw: String?): List<OnlineFavorite> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let(::decodeOne)?.let(::add)
                }
            }
        }.getOrDefault(emptyList())
    }

    fun encodeOne(f: OnlineFavorite): JSONObject = JSONObject()
        .put("source", f.source)
        .put("id", f.id)
        .put("title", f.title)
        .put("artist", f.artist)
        .put("album", f.album)
        .put("durationMs", f.durationMs)
        .put("extra", f.extra)
        .put("mediaMid", f.mediaMid)
        .put("coverUrl", f.coverUrl)
        .put("addedAt", f.addedAt)

    fun decodeOne(o: JSONObject): OnlineFavorite? {
        val source = o.optString("source")
        val id = o.optString("id")
        if (source.isBlank() || id.isBlank()) return null
        return OnlineFavorite(
            source = source,
            id = id,
            title = o.optString("title"),
            artist = o.optString("artist"),
            album = o.optString("album"),
            durationMs = o.optLong("durationMs"),
            extra = o.optString("extra"),
            mediaMid = o.optString("mediaMid"),
            coverUrl = o.optString("coverUrl"),
            addedAt = o.optLong("addedAt"),
        )
    }
}
