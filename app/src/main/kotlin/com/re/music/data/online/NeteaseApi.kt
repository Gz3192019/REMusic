package com.re.music.data.online

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.net.HttpURLConnection
import java.net.URLEncoder
import java.net.URL

/**
 * 网易云账号相关的「网络歌单」（D4）。
 *
 * 三个接口都靠 Cookie 认人，所以必须先走 D5 的账号登录：
 * - `api/nuser/account/get` 拿 uid 与昵称
 * - `api/user/playlist` 拿「我的歌单」
 * - `api/v6/playlist/detail` 拿歌单曲目（`ar`/`al`/`dt` 这套新字段）
 *
 * 没登录就返回空，不编数据、不静默降级成别人的歌单。
 */
object NeteaseApi {

    data class Account(val uid: Long, val nickname: String, val avatar: String)

    data class Playlist(
        val id: String,
        val name: String,
        val coverUrl: String,
        val trackCount: Int,
    )

    /** 榜单条目：`updateFrequency` 是官方给的更新说明，比如"每周四更新"。 */
    data class Chart(
        val id: String,
        val name: String,
        val coverUrl: String,
        val updateFrequency: String,
    )

    /** 网易云排行榜列表（`api/toplist` 公开，65 个榜，不需要登录）。 */
    suspend fun toplists(): List<Chart> = withContext(Dispatchers.IO) {
        runCatching {
            val raw = get("https://music.163.com/api/toplist")
            val arr = JSONObject(raw).optJSONArray("list") ?: return@runCatching emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val id = item.optString("id")
                    if (id.isBlank()) continue
                    add(
                        Chart(
                            id = id,
                            name = item.optString("name").ifBlank { "未命名榜单" },
                            coverUrl = item.optString("coverImgUrl").replace("http://", "https://"),
                            updateFrequency = item.optString("updateFrequency"),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    suspend fun account(): Account? = withContext(Dispatchers.IO) {
        runCatching {
            val raw = get("https://music.163.com/api/nuser/account/get")
            val json = JSONObject(raw)
            if (json.optInt("code") != 200) return@runCatching null
            val id = json.optJSONObject("account")?.optLong("id") ?: return@runCatching null
            val profile = json.optJSONObject("profile")
            Account(
                uid = id,
                nickname = profile?.optString("nickname").orEmpty().ifBlank { "网易云用户" },
                avatar = profile?.optString("avatarUrl").orEmpty(),
            )
        }.getOrNull()
    }

    suspend fun myPlaylists(uid: Long): List<Playlist> = withContext(Dispatchers.IO) {
        runCatching {
            val raw = get("https://music.163.com/api/user/playlist?uid=$uid&limit=200&offset=0")
            val arr = JSONObject(raw).optJSONArray("playlist") ?: return@runCatching emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    add(
                        Playlist(
                            id = item.optString("id"),
                            name = item.optString("name").ifBlank { "未命名歌单" },
                            coverUrl = item.optString("coverImgUrl").replace("http://", "https://"),
                            trackCount = item.optInt("trackCount"),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    /** 歌单详情：元信息 + 全量曲目（v0.15.50 补）。 */
    data class PlaylistInfo(
        val id: String,
        val name: String,
        val coverUrl: String,
        val trackCount: Int,
        val tracks: List<OnlineSong>,
    )

    /**
     * 歌单曲目（**一次拿全**）。
     *
     * `api/v6/playlist/detail` 匿名请求的 `playlist.tracks` 只回 **10 首**：
     * 实测 646 首的歌单也只给 10 条，其余只在 `trackIds` 里。以前直接吃 `tracks`，
     * 首页网络歌单/我的歌单打开后永远只有 10 首，还常因为前 10 首是 VIP 曲
     * 表现成「整张歌单一首也播不了」。这里按 `trackIds` 分批走 `api/song/detail`
     * （实测一批 50 条稳定回 50 条，匿名也可用）补齐。
     */
    suspend fun playlistInfo(id: String): PlaylistInfo = withContext(Dispatchers.IO) {
        val raw = get("https://music.163.com/api/v6/playlist/detail?id=$id&n=1000&s=0")
        val json = JSONObject(raw)
        if (json.optInt("code") != 200) throw IllegalStateException("网易云歌单不存在或已下架")
        val playlist = json.optJSONObject("playlist") ?: throw IllegalStateException("网易云没返回歌单")
        val total = playlist.optInt("trackCount", 0)
        val inline = playlist.optJSONArray("tracks")?.let(::songsOf).orEmpty()
        val tracks = if (inline.size >= total && total > 0) {
            inline
        } else {
            val ids = playlist.optJSONArray("trackIds")?.let { arr ->
                buildList {
                    for (i in 0 until arr.length()) {
                        val songId = arr.optJSONObject(i)?.optLong("id") ?: 0L
                        if (songId > 0L) add(songId)
                    }
                }
            }.orEmpty()
            if (ids.size > inline.size) tracksByIds(ids) else inline
        }
        PlaylistInfo(
            id = id,
            name = playlist.optString("name").ifBlank { "网易云歌单" },
            coverUrl = playlist.optString("coverImgUrl").replace("http://", "https://"),
            trackCount = if (total > 0) total else tracks.size,
            tracks = tracks,
        )
    }

    /** 只要曲目；失败回空列表（页面按「没拉到」处理，不抛到 Compose 协程里炸掉）。 */
    suspend fun playlistTracks(id: String): List<OnlineSong> =
        runCatching { playlistInfo(id).tracks }.getOrDefault(emptyList())

    /** 按 id 批量取详情；`api/song/detail` 与 `playlist.tracks` 的字段名不一样，交给 [songOf] 兼容。 */
    private fun tracksByIds(ids: List<Long>): List<OnlineSong> = ids.chunked(BATCH).flatMap { chunk ->
        val got = runCatching {
            val expr = chunk.joinToString(",", "[", "]")
            val raw = get(
                "https://music.163.com/api/song/detail?ids=" +
                    URLEncoder.encode(expr, "UTF-8"),
            )
            songsOf(JSONObject(raw).optJSONArray("songs"))
        }.getOrDefault(emptyList()).associateBy { it.id }
        // 详情接口不保证按请求顺序回，按 trackIds 原序取，免得歌单顺序被打乱
        chunk.mapNotNull { got[it.toString()] }
    }

    private fun songsOf(arr: org.json.JSONArray?): List<OnlineSong> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val t = arr.optJSONObject(i) ?: continue
                songOf(t)?.let(::add)
            }
        }
    }

    /**
     * 两种字段风格都吃：
     * - `v6/playlist/detail.tracks`：`ar[] / al{}.dt`；
     * - `api/song/detail.songs`：`artists[] / album{}.duration`。
     */
    private fun songOf(t: JSONObject): OnlineSong? {
        val songId = t.optLong("id")
        if (songId <= 0L) return null
        val artists = t.optJSONArray("ar") ?: t.optJSONArray("artists")
        val artist = buildString {
            if (artists != null) {
                for (j in 0 until artists.length()) {
                    if (isNotEmpty()) append(" / ")
                    append(artists.optJSONObject(j)?.optString("name").orEmpty())
                }
            }
        }.ifBlank { "未知歌手" }
        val album = t.optJSONObject("al") ?: t.optJSONObject("album")
        val duration = t.optLong("dt").takeIf { it > 0L } ?: t.optLong("duration")
        return OnlineSong(
            source = Source.NETEASE,
            id = songId.toString(),
            title = t.optString("name").ifBlank { "未命名" },
            artist = artist,
            album = album?.optString("name").orEmpty().ifBlank { "未知专辑" },
            durationMs = duration,
            coverUrl = album?.optString("picUrl").orEmpty().replace("http://", "https://"),
        )
    }

    /** 一批 50：再大 URL 会长到被 WAF 掐，实测 50 稳定回 50。 */
    private const val BATCH = 50

    private fun get(url: String): String {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 10_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", OnlineSearch.DESKTOP_UA)
            setRequestProperty("Referer", "https://music.163.com/")
            OnlineSearch.cookieProvider(Source.NETEASE)?.let {
                setRequestProperty("Cookie", it)
            }
        }
        val code = connection.responseCode
        require(code in 200..299) { "网易云接口返回 HTTP $code" }
        return connection.inputStream.bufferedReader().use(BufferedReader::readText)
    }
}
