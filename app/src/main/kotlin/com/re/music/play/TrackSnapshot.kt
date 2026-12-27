package com.re.music.play

import com.re.music.data.Track
import org.json.JSONObject

/**
 * 把一条 [Track] 编码进 MediaItem extras 的最小快照。
 *
 * 为什么需要：PlaybackService 是前台服务，Activity 被重建/被系统回收后控制器里还在播，
 * 但新进程里 `tracksById` 是空的——界面就会显示「没在播放」，队列也丢光。
 * 把完整字段塞进 MediaMetadata extras，连上 MediaController 时就能把队列与当前曲目重建回来，
 * 在线曲目重解析直链需要的 onlineId/onlineSource/onlineExtra/onlineMediaMid 也一起保住。
 */
internal object TrackSnapshot {

    fun encode(track: Track): String = JSONObject().apply {
        put("id", track.id)
        put("title", track.title)
        put("artist", track.artist)
        put("album", track.album)
        put("durationMs", track.durationMs)
        put("format", track.format)
        put("albumId", track.albumId)
        put("uri", track.uri)
        put("path", track.path)
        put("coverUrl", track.coverUrl)
        put("onlineId", track.onlineId)
        put("onlineSource", track.onlineSource)
        put("onlineExtra", track.onlineExtra)
        put("onlineMediaMid", track.onlineMediaMid)
        put("matchedCoverUrl", track.matchedCoverUrl)
        put("matchedAlbum", track.matchedAlbum)
        put("metaMatched", track.metaMatched)
        put("addedAt", track.addedAt)
        put("dateModified", track.dateModified)
        put("replayGainDb", track.replayGainDb.toDouble())
        put("replayGainScanned", track.replayGainScanned)
        put("composer", track.composer)
        put("lyricist", track.lyricist)
        put("rating", track.rating)
    }.toString()

    fun decode(raw: String?): Track? {
        if (raw.isNullOrBlank()) return null
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val id = json.optLong("id", -1L)
        val title = json.optString("title")
        if (id < 0 || title.isBlank()) return null
        return Track(
            id = id,
            title = title,
            artist = json.optString("artist").ifBlank { "未知歌手" },
            album = json.optString("album").ifBlank { "未知专辑" },
            durationMs = json.optLong("durationMs", 0L),
            format = json.optString("format"),
            albumId = json.optLong("albumId", 0L),
            uri = json.optString("uri"),
            path = json.optString("path"),
            coverUrl = json.optString("coverUrl"),
            onlineId = json.optString("onlineId"),
            onlineSource = json.optString("onlineSource"),
            onlineExtra = json.optString("onlineExtra"),
            onlineMediaMid = json.optString("onlineMediaMid"),
            matchedCoverUrl = json.optString("matchedCoverUrl"),
            matchedAlbum = json.optString("matchedAlbum"),
            metaMatched = json.optBoolean("metaMatched", false),
            addedAt = json.optLong("addedAt", 0L),
            dateModified = json.optLong("dateModified", 0L),
            replayGainDb = json.optDouble("replayGainDb", 0.0).toFloat(),
            replayGainScanned = json.optBoolean("replayGainScanned", false),
            composer = json.optString("composer", ""),
            lyricist = json.optString("lyricist", ""),
            rating = json.optInt("rating", 0),
        )
    }
}
