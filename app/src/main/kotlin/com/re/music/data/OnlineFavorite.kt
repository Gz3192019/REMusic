package com.re.music.data

import com.re.music.data.online.OnlineSong
import com.re.music.data.online.Source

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
}