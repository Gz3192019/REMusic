package com.re.music.data.online

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.net.HttpURLConnection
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

    suspend fun playlistTracks(id: String): List<OnlineSong> = withContext(Dispatchers.IO) {
        runCatching {
            val raw = get("https://music.163.com/api/v6/playlist/detail?id=$id&n=1000&s=0")
            val tracks = JSONObject(raw).optJSONObject("playlist")?.optJSONArray("tracks")
                ?: return@runCatching emptyList()
            buildList {
                for (i in 0 until tracks.length()) {
                    val t = tracks.optJSONObject(i) ?: continue
                    val songId = t.optLong("id")
                    if (songId <= 0L) continue
                    val artists = t.optJSONArray("ar")
                    val artist = buildString {
                        if (artists != null) {
                            for (j in 0 until artists.length()) {
                                if (isNotEmpty()) append(" / ")
                                append(artists.optJSONObject(j)?.optString("name").orEmpty())
                            }
                        }
                    }.ifBlank { "未知歌手" }
                    add(
                        OnlineSong(
                            source = Source.NETEASE,
                            id = songId.toString(),
                            title = t.optString("name").ifBlank { "未命名" },
                            artist = artist,
                            album = t.optJSONObject("al")?.optString("name").orEmpty()
                                .ifBlank { "未知专辑" },
                            durationMs = t.optLong("dt"),
                            coverUrl = t.optJSONObject("al")?.optString("picUrl").orEmpty()
                                .replace("http://", "https://"),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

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
