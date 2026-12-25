package com.re.music.data.track
import com.re.music.data.Track

/**
 * 分享歌曲的纯逻辑：MIME 推断、官方链接与分享文案，不依赖 Android 类以便纯 JVM 单测。
 */
object TrackShareModel {

    /**
     * 本地曲目（正 id）且 uri 为 content:// 时，可直接通过系统分享面板分享音频流
     * （配合 FLAG_GRANT_READ_URI_PERMISSION 临时授权接收方读取，支持 SD 卡与内置存储，不落副本）。
     */
    fun canShareAudioFile(track: Track): Boolean =
        track.id > 0L && track.uri.startsWith("content://")

    fun audioMimeType(track: Track): String {
        val fmt = track.format.trim().lowercase().removePrefix(".")
        return when {
            fmt.contains("flac") -> "audio/flac"
            fmt.contains("mp3") || fmt.contains("mpeg") -> "audio/mpeg"
            fmt.contains("m4a") || fmt.contains("aac") || fmt.contains("mp4") || fmt.contains("alac") -> "audio/mp4"
            fmt.contains("opus") || fmt.contains("ogg") || fmt.contains("oga") -> "audio/ogg"
            fmt.contains("wav") || fmt.contains("pcm") -> "audio/wav"
            fmt.contains("wma") -> "audio/x-ms-wma"
            fmt.contains("ape") -> "audio/x-ape"
            fmt.contains("dsf") || fmt.contains("dff") -> "audio/x-dsf"
            else -> "audio/*"
        }
    }

    /** 仅对链接格式确定的平台拼官方链接；酷狗等依赖内部 hash 的平台不拼不可靠链接。 */
    fun officialSongUrl(track: Track): String? {
        val id = track.onlineId.trim()
        if (id.isEmpty()) return null
        return when (track.onlineSource.trim().uppercase()) {
            "NETEASE", "网易云" -> if (id.all { it.isDigit() }) "https://music.163.com/song?id=$id" else null
            "QQ", "QQ音乐" -> "https://y.qq.com/n/ryqq/songDetail/$id"
            "KUWO", "酷我", "酷我音乐" -> if (id.all { it.isDigit() }) "https://www.kuwo.cn/play_detail/$id" else null
            "MIGU", "咪咕", "咪咕音乐" -> if (id.all { it.isDigit() }) "https://music.migu.cn/v3/music/song/$id" else null
            else -> null
        }
    }

    fun buildShareText(track: Track): String {
        val title = track.title.trim().ifBlank { "未知歌曲" }
        val artist = track.artist.trim()
        val head = if (artist.isEmpty()) "《$title》" else "《$title》 - $artist"
        val alb = track.album.trim()
        val albumPart = if (alb.isNotEmpty() && alb != "未知专辑" && alb != artist) " · 专辑《$alb》" else ""
        val link = officialSongUrl(track)
        return if (link != null) "$head$albumPart\n$link" else "$head$albumPart"
    }
}
