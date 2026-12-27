package com.re.music.data.online

import com.re.music.data.Track
import java.net.URLEncoder
import org.json.JSONObject

/** LISTEN.moe 动漫电台纯 JVM 协议解析（协议参考公开 GraphQL 接口，独立实现）。 */
object ListenMoeModel {

    enum class Channel(
        val channelId: String,
        val label: String,
        val title: String,
        val streamUrl: String,
        val kpopFlag: Boolean,
        val trackId: Long,
    ) {
        JPOP("jpop", "JPOP", "LISTEN.moe · JPOP 动漫电台", "https://listen.moe/fallback", false, -92000001L),
        KPOP("kpop", "KPOP", "LISTEN.moe · KPOP 韩流电台", "https://listen.moe/kpop/fallback", true, -92000002L),
    }

    const val GRAPHQL_URL = "https://listen.moe/graphql"

    data class SongInfo(
        val id: String,
        val title: String,
        val artist: String,
        val album: String,
        val coverUrl: String,
        val durationSec: Long,
    )

    fun queryBody(kpop: Boolean): String {
        val q = """query { playStatistics(offset: 0, count: 10, kpop: $kpop) { songs { song { id title titleRomaji duration artists { name } albums { name image } } } } }"""
        return JSONObject().put("query", q).toString()
    }

    fun parseRecent(raw: String): List<SongInfo> {
        val data = runCatching { JSONObject(raw).optJSONObject("data") }.getOrNull() ?: return emptyList()
        val songs = data.optJSONObject("playStatistics")?.optJSONArray("songs") ?: return emptyList()
        val out = ArrayList<SongInfo>()
        for (i in 0 until songs.length()) {
            val song = songs.optJSONObject(i)?.optJSONObject("song") ?: continue
            val info = parseSong(song) ?: continue
            if (out.none { it.id == info.id }) out.add(info)
        }
        return out
    }

    private fun parseSong(json: JSONObject): SongInfo? {
        val id = json.opt("id")?.toString()?.trim().orEmpty()
        val title = json.optString("title").trim().ifBlank { json.optString("titleRomaji").trim() }
        if (id.isEmpty() || title.isEmpty()) return null
        val artists = json.optJSONArray("artists")
        val artistNames = ArrayList<String>()
        if (artists != null) {
            for (i in 0 until artists.length()) {
                val name = artists.optJSONObject(i)?.optString("name").orEmpty().trim()
                if (name.isNotBlank() && name !in artistNames) artistNames.add(name)
            }
        }
        val albumObj = json.optJSONArray("albums")?.optJSONObject(0)
        val album = albumObj?.optString("name").orEmpty()
        val image = albumObj?.optString("image").orEmpty()
        val cover = if (image.isBlank()) "" else {
            val enc = URLEncoder.encode(image, "UTF-8").replace("+", "%20")
            "https://cdn.listen.moe/covers/$enc?param=400y400"
        }
        return SongInfo(id, title, artistNames.joinToString(" / ").ifBlank { "未知歌手" }, album, cover, json.optLong("duration", 0L))
    }

    /** 电台直播流对应单个常驻 Track（format=RADIO，id 固定负值不污染本地正 id 收藏逻辑）。 */
    fun streamTrack(channel: Channel, coverUrl: String = ""): Track = Track(
        id = channel.trackId,
        title = channel.title,
        artist = "LISTEN.moe 在线直播",
        album = "Anime Radio",
        durationMs = 0L,
        format = "RADIO",
        uri = channel.streamUrl,
        coverUrl = coverUrl,
    )
}
