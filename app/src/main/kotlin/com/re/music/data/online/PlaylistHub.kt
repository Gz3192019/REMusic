package com.re.music.data.online

import com.re.music.data.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * 发现页的数据层（v0.15.6）：推荐歌单 + 每日推荐 + 歌单导入。
 *
 * 只写实测通的接口，不编数据：
 * - 网易云：`api/personalized/playlist`（公开推荐）、`api/discovery/recommend/songs`（每日推荐，需登录）
 * - QQ：`fcg_get_diss_by_tag`（公开推荐，必须带 `utf8=1` 否则中文是 GBK）、
 *   `fcg_v8_playlist_cp`（歌单曲目，含 songmid/singer/album/interval）
 * - 酷狗：`m.kugou.com/plist/index`（公开推荐）、`m.kugou.com/plist/list/<id>`（曲目，
 *   移动端接口只回前 10 首，页面会标注这个限制）
 * - 酷我：`www.kuwo.cn/api/www/playlist/playListInfo`，需要登录后的 `kw_token`
 *   同时当 Cookie 与 `csrf` 头，没登录直接明确报错
 */
object PlaylistHub {

    data class ListRef(
        val source: Source,
        val id: String,
        val name: String,
        val cover: String,
        val count: Int,
        val subtitle: String = "",
    )

    data class PlaylistPage(
        val source: Source,
        val id: String,
        val name: String,
        val cover: String,
        val total: Int,
        val tracks: List<OnlineSong>,
        /** 接口侧的限制说明（比如酷狗只回 10 首），界面必须如实展示。 */
        val note: String = "",
    )

    data class Daily(
        val tracks: List<OnlineSong>,
        val message: String = "",
    )

    data class Target(val source: Source, val id: String)

    // ---------------- 推荐 ----------------

    suspend fun recommend(source: Source, limit: Int = 12): List<ListRef> = withContext(Dispatchers.IO) {
        val cacheKey = "${source.name}:$limit"
        val now = System.currentTimeMillis()
        recommendCache[cacheKey]?.takeIf { now - it.first < RECOMMEND_TTL_MS }?.let { return@withContext it.second }
        val result = runCatching {
            when (source) {
                Source.NETEASE -> recommendNetease(limit)
                Source.QQ -> recommendQq(limit)
                Source.KUGOU -> recommendKugou(limit)
                else -> emptyList()
            }
        }.getOrDefault(emptyList())
        // 空结果不写缓存：一次网络抖动会让「整块不显示」持续整整一个 TTL。
        if (result.isNotEmpty()) recommendCache[cacheKey] = now to result
        result
    }

    /** 推荐歌单缓存：切 tab、页面重建都不必重拉三平台接口。 */
    private const val RECOMMEND_TTL_MS = 10 * 60 * 1000L
    private val recommendCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, List<ListRef>>>()

    private fun recommendNetease(limit: Int): List<ListRef> {
        val raw = get(
            "https://music.163.com/api/personalized/playlist?limit=$limit",
            Source.NETEASE,
            mapOf("Referer" to "https://music.163.com/"),
        )
        val arr = JSONObject(raw).optJSONArray("result") ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val id = item.optString("id")
                if (id.isBlank()) continue
                add(
                    ListRef(
                        source = Source.NETEASE,
                        id = id,
                        name = item.optString("name").ifBlank { "未命名歌单" },
                        cover = item.optString("picUrl").replace("http://", "https://"),
                        count = item.optInt("trackCount"),
                        subtitle = playCount(item.optLong("playCount")),
                    ),
                )
            }
        }
    }

    private fun recommendQq(limit: Int): List<ListRef> {
        // 少了 utf8=1 / outCharset=utf-8，歌单名会变成 GBK 乱码
        val url = "https://c.y.qq.com/splcloud/fcgi-bin/fcg_get_diss_by_tag.fcg" +
            "?categoryId=10000000&sortId=5&sin=0&ein=$limit&format=json" +
            "&utf8=1&outCharset=utf-8&inCharset=utf8&notice=0&platform=yqq.json&needNewCode=0"
        val raw = get(url, Source.QQ, mapOf("Referer" to "https://y.qq.com/"))
        val arr = JSONObject(raw).optJSONObject("data")?.optJSONArray("list") ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val id = item.optString("dissid")
                if (id.isBlank()) continue
                add(
                    ListRef(
                        source = Source.QQ,
                        id = id,
                        name = item.optString("dissname").ifBlank { "未命名歌单" },
                        cover = item.optString("imgurl").replace("http://", "https://"),
                        count = item.optInt("songnum"),
                        subtitle = playCount(item.optLong("listennum")),
                    ),
                )
            }
        }
    }

    private fun recommendKugou(limit: Int): List<ListRef> {
        // 注意：这个老接口没有 https
        val raw = get("http://m.kugou.com/plist/index&json=true", Source.KUGOU, kugouHeaders())
        val arr = JSONObject(raw).optJSONObject("plist")?.optJSONObject("list")
            ?.optJSONArray("info") ?: return emptyList()
        return buildList {
            for (i in 0 until minOf(arr.length(), limit)) {
                val item = arr.optJSONObject(i) ?: continue
                val id = item.optString("specialid")
                if (id.isBlank()) continue
                add(
                    ListRef(
                        source = Source.KUGOU,
                        id = id,
                        name = item.optString("specialname").ifBlank { "未命名歌单" },
                        cover = item.optString("imgurl")
                            .replace("{size}", "400")
                            .replace("http://", "https://"),
                        count = item.optInt("songcount"),
                        subtitle = playCount(item.optLong("playcount")),
                    ),
                )
            }
        }
    }

    // ---------------- 每日推荐 ----------------

    /**
     * 只有网易云有「每日推荐」这个接口，且必须登录（未登录回 code 301）。
     * 其它平台不编假数据：返回空 + 一句说明，界面引导去看推荐歌单。
     */
    suspend fun daily(): Daily = withContext(Dispatchers.IO) {
        if (cookieOf(Source.NETEASE).isNullOrBlank()) {
            return@withContext Daily(emptyList(), "登录网易云后才有「每日推荐」，现在可以先看下面的推荐歌单")
        }
        runCatching {
            val raw = get(
                "https://music.163.com/api/discovery/recommend/songs?csrf_token=",
                Source.NETEASE,
                mapOf("Referer" to "https://music.163.com/"),
            )
            val songs = JSONObject(raw).optJSONObject("data")?.optJSONArray("dailySongs")
                ?: return@runCatching Daily(emptyList(), "网易云没返回每日推荐（Cookie 可能已过期）")
            Daily(neteaseSongs(songs), "")
        }.getOrElse { Daily(emptyList(), "每日推荐拉取失败：${it.message ?: "网络异常"}") }
    }

    // ---------------- 歌单导入 ----------------

    private val neteasePattern = Regex("""music\.163\.com/(?:#/)?(?:playlist|discover/toplist)(?:/|\?id=)(\d{3,})""", RegexOption.IGNORE_CASE)
    private val neteaseParam = Regex("""(?:playlist|toplist)[^\d]{0,12}(\d{5,})""", RegexOption.IGNORE_CASE)
    private val qqPattern = Regex("""y\.qq\.com/(?:n/(?:ryqq|yqq)/)?playlist(?:/|\?id=)(\d+)""", RegexOption.IGNORE_CASE)
    private val qqParam = Regex("""dissid=(\d+)""", RegexOption.IGNORE_CASE)
    private val kugouPattern = Regex("""kugou\.com/(?:yy/special/single|plist/list)/(\d+)""", RegexOption.IGNORE_CASE)
    private val kugouParam = Regex("""specialid=(\d+)""", RegexOption.IGNORE_CASE)
    private val kuwoPattern = Regex("""kuwo\.cn/(?:playlist_detail/|\S*?pid=)(\d+)""", RegexOption.IGNORE_CASE)

    /**
     * 从粘贴文本里认出平台与歌单 ID：先按域名匹配，再按 `?id=` / `dissid=` 这类参数兜底，
     * 最后纯数字按网易云解析（网易云是最常用的那家）。
     */
    fun parse(input: String): Target? {
        val text = input.trim()
        if (text.isEmpty()) return null
        neteasePattern.find(text)?.let { return Target(Source.NETEASE, it.groupValues[1]) }
        qqPattern.find(text)?.let { return Target(Source.QQ, it.groupValues[1]) }
        kugouPattern.find(text)?.let { return Target(Source.KUGOU, it.groupValues[1]) }
        kuwoPattern.find(text)?.let { return Target(Source.KUWO, it.groupValues[1]) }
        qqParam.find(text)?.let { return Target(Source.QQ, it.groupValues[1]) }
        kugouParam.find(text)?.let { return Target(Source.KUGOU, it.groupValues[1]) }
        neteaseParam.find(text)?.let { return Target(Source.NETEASE, it.groupValues[1]) }
        if (text.all { it.isDigit() } && text.length >= 5) return Target(Source.NETEASE, text)
        return null
    }

    suspend fun open(target: Target): PlaylistPage = withContext(Dispatchers.IO) {
        when (target.source) {
            Source.NETEASE -> openNetease(target.id)
            Source.QQ -> openQq(target.id)
            Source.KUGOU -> openKugou(target.id)
            Source.KUWO -> openKuwo(target.id)
            else -> throw IllegalStateException("暂不支持这个平台的歌单")
        }
    }

    private suspend fun openNetease(id: String): PlaylistPage {
        // 复用 NeteaseApi.playlistInfo：它会按 trackIds 把被接口截断的曲目补齐
        // （匿名请求 playlist.tracks 只回 10 首，见那边的注释）。
        val info = NeteaseApi.playlistInfo(id)
        return PlaylistPage(
            source = Source.NETEASE,
            id = id,
            name = info.name,
            cover = info.coverUrl,
            total = info.trackCount,
            tracks = info.tracks,
        )
    }

    private fun openQq(id: String): PlaylistPage {
        var page = 0
        var name = "QQ 歌单"
        var cover = ""
        var total = 0
        val all = mutableListOf<OnlineSong>()
        while (page < QQ_PLAYLIST_MAX_PAGES) {
            val raw = get(
                "https://c.y.qq.com/v8/fcg-bin/fcg_v8_playlist_cp.fcg?id=$id&format=json&newsong=1" +
                    "&song_begin=${page * QQ_PLAYLIST_PAGE_SIZE}&song_num=$QQ_PLAYLIST_PAGE_SIZE&platform=yqq",
                Source.QQ,
                mapOf("Referer" to "https://y.qq.com/"),
            )
            val cd = JSONObject(raw).optJSONObject("data")?.optJSONArray("cdlist")
                ?.optJSONObject(0) ?: throw IllegalStateException("QQ 歌单不存在、或需要登录才能看（隐私歌单）")
            if (page == 0) {
                name = cd.optString("dissname").ifBlank { "QQ 歌单" }
                cover = cd.optString("logo").replace("http://", "https://")
                total = cd.optInt("cur_song_num")
            }
            val songs = cd.optJSONArray("songlist") ?: break
            val before = all.size
            for (i in 0 until songs.length()) {
                val s = songs.optJSONObject(i) ?: continue
                val mid = s.optString("mid")
                if (mid.isBlank()) continue
                all += qqSong(s, mid)
            }
            if (all.size == before || songs.length() < QQ_PLAYLIST_PAGE_SIZE) break
            page++
        }
        val note = qqTruncationNote(all.size, total)
        return PlaylistPage(Source.QQ, id, name, cover, if (total > 0) total else all.size, all, note)
    }

    /** QQ 歌单最多翻 [QQ_PLAYLIST_MAX_PAGES] 页（每页 200 首）；超出时给明确提示，不静默截断。 */
    internal fun qqTruncationNote(loaded: Int, total: Int): String = when {
        total > loaded -> "QQ 歌单当前只拉取前 $loaded 首（共 $total 首），其余暂未显示"
        loaded >= QQ_PLAYLIST_MAX_PAGES * QQ_PLAYLIST_PAGE_SIZE ->
            "QQ 歌单当前只拉取前 $loaded 首（接口分页上限），其余暂未显示"
        else -> ""
    }

    private const val QQ_PLAYLIST_PAGE_SIZE = 200
    private const val QQ_PLAYLIST_MAX_PAGES = 6

    private fun openKugou(id: String): PlaylistPage {
        val raw = get("http://m.kugou.com/plist/list/$id&json=true", Source.KUGOU, kugouHeaders())
        val info = JSONObject(raw).optJSONObject("list")?.optJSONObject("list")
            ?.optJSONArray("info") ?: throw IllegalStateException("酷狗歌单不存在")
        val total = JSONObject(raw).optJSONObject("list")?.optJSONObject("list")
            ?.optInt("total", info.length()) ?: info.length()
        val tracks = buildList {
            for (i in 0 until info.length()) {
                val s = info.optJSONObject(i) ?: continue
                val hash = s.optString("hash")
                if (hash.isBlank()) continue
                val filename = s.optString("filename")
                val artist = s.optString("singername").ifBlank {
                    filename.substringBefore(" - ", "").ifBlank { "未知歌手" }
                }
                val title = s.optString("songname").ifBlank {
                    filename.substringAfter(" - ", filename).ifBlank { "未命名" }
                }
                add(
                    OnlineSong(
                        source = Source.KUGOU,
                        id = hash,
                        title = title,
                        artist = artist,
                        album = s.optString("album_name").ifBlank { "未知专辑" },
                        durationMs = s.optLong("duration") * 1000L,
                        extra = s.optString("album_id"),
                    ),
                )
            }
        }
        return PlaylistPage(
            source = Source.KUGOU,
            id = id,
            name = "酷狗歌单 $id",
            cover = "",
            total = total,
            tracks = tracks,
            note = if (total > tracks.size) {
                "酷狗移动端接口只回前 ${tracks.size} 首（共 $total 首），剩下的还没打通"
            } else {
                ""
            },
        )
    }

    private fun openKuwo(id: String): PlaylistPage {
        val cookie = cookieOf(Source.KUWO)
        if (cookie.isNullOrBlank()) {
            throw IllegalStateException("酷我歌单要带登录 Cookie：先去账号登录里登酷我")
        }
        val token = Regex("""kw_token=([^;]+)""").find(cookie)?.groupValues?.get(1).orEmpty()
        val raw = get(
            "https://www.kuwo.cn/api/www/playlist/playListInfo?pid=$id&pn=1&rn=200&httpsStatus=1",
            Source.KUWO,
            mapOf("Referer" to "https://www.kuwo.cn/", "csrf" to token),
        )
        val json = JSONObject(raw)
        if (!json.optBoolean("success", false) && json.optInt("code") != 200) {
            throw IllegalStateException(json.optString("message").ifBlank { "酷我接口拒绝了请求" })
        }
        val data = json.optJSONObject("data") ?: throw IllegalStateException("酷我没返回歌单")
        val arr = data.optJSONArray("musicList") ?: JSONArray()
        val tracks = buildList {
            for (i in 0 until arr.length()) {
                val s = arr.optJSONObject(i) ?: continue
                val rid = s.optString("rid")
                if (rid.isBlank()) continue
                add(
                    OnlineSong(
                        source = Source.KUWO,
                        id = rid,
                        title = s.optString("name").ifBlank { "未命名" },
                        artist = s.optString("artist").ifBlank { "未知歌手" },
                        album = s.optString("album").ifBlank { "未知专辑" },
                        durationMs = s.optLong("duration") * 1000L,
                        coverUrl = s.optString("pic").replace("http://", "https://"),
                    ),
                )
            }
        }
        return PlaylistPage(
            source = Source.KUWO,
            id = id,
            name = data.optString("name").ifBlank { "酷我歌单" },
            cover = data.optString("pic").replace("http://", "https://"),
            total = data.optInt("total", tracks.size),
            tracks = tracks,
        )
    }

    // ---------------- 账号自己的歌单 ----------------

    /**
     * QQ 音乐登录后，拉「自己建的歌单」（v0.15.72）。
     *
     * 走 `rsc/fcgi-bin/fcg_user_created_diss`：hostuin 直接给 QQ 号，
     * 返回 `data.disslist[]`，每项有 `dissid / dissname / songnum / logo`，
     * 打开时再走已经打通的 `fcg_v8_playlist_cp`（私密歌单靠 cookie 也能读）。
     *
     * 收藏的歌单（v1.0.64）走 `fcg_get_profile_order_asset.fcg` 的 reqtype=3，
     * 只在用户于「我的歌单」页主动打开同步开关后才会调用（默认不读取）。
     */
    suspend fun mineQq(): List<ListRef> = withContext(Dispatchers.IO) {
        val cookie = cookieOf(Source.QQ)
            ?: throw IllegalStateException("还没登录 QQ 音乐，先去账号登录里扫码")
        val uin = Regex("""(?:^|;\s*)(?:p_)?uin=o?0*(\d{5,})""")
            .find(cookie)?.groupValues?.get(1)
            ?: throw IllegalStateException("Cookie 里没有 uin，登录可能不完整，重新扫码一次")
        val url = "https://c.y.qq.com/rsc/fcgi-bin/fcg_user_created_diss" +
            "?hostuin=$uin&format=json&inCharset=utf8&outCharset=utf-8" +
            "&notice=0&platform=yqq.json&needNewCode=0&sin=0&size=200"
        val raw = get(url, Source.QQ, mapOf("Referer" to "https://y.qq.com/"))
        val json = JSONObject(raw)
        val data = json.optJSONObject("data")
            ?: throw IllegalStateException(
                "QQ 没返回歌单（code=${json.optInt("code")}），Cookie 可能已过期",
            )
        val arr = data.optJSONArray("disslist") ?: JSONArray()
        buildList {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                // 实测字段名是下划线风格：diss_name / diss_cover / song_cnt / tid；
                // 老的 camelCase（dissname / logo / songnum / dissid）只作兜底，
                // 上一版就是只认后者，结果全被 skip 掉，页面显示「没有自建歌单」。
                val id = item.optString("tid")
                    .ifBlank { item.optString("disstid") }
                    .ifBlank { item.optString("dissid") }
                if (id.isBlank()) continue
                val count = item.optInt("song_cnt", item.optInt("songnum"))
                // dir_show = 0 且没有歌的，多半是「QZone 背景音乐」这类挂件歌单，不展示
                if (item.optInt("dir_show", 1) == 0 && count == 0) continue
                val dirId = item.optInt("dirid", 0)
                add(
                    ListRef(
                        source = Source.QQ,
                        id = id,
                        name = item.optString("diss_name")
                            .ifBlank { item.optString("dissname") }
                            .ifBlank { "未命名歌单" },
                        cover = item.optString("diss_cover")
                            .ifBlank { item.optString("logo") }
                            .replace("http://", "https://"),
                        count = count,
                        // dirid=1 是「默认列表」= 我喜欢；其余是自己建的
                        subtitle = if (dirId == 1) "默认列表" else "自建歌单",
                    ),
                )
            }
        }
    }

    // ---------------- 映射 ----------------

    /**
     * QQ 音乐登录后，拉「收藏的歌单」（v1.0.64）。
     *
     * 走 `c.y.qq.com/fav/fcgi-bin/fcg_get_profile_order_asset.fcg` 的 reqtype=3；
     * 返回 `data.cdlist / disslist / v_disslist`，每项可能是 camelCase 或下划线字段，
     * 这里兼容解析。只同步引用（收藏歌单里的曲目打开时再走歌单接口拉）。
     */
    suspend fun favoriteQq(): List<ListRef> = withContext(Dispatchers.IO) {
        val cookie = cookieOf(Source.QQ)
            ?: throw IllegalStateException("还没登录 QQ 音乐，先去账号登录里扫码")
        val uin = Regex("""(?:^|;\s*)(?:p_)?uin=o?0*(\d{5,})""")
            .find(cookie)?.groupValues?.get(1)
            ?: throw IllegalStateException("Cookie 里没有 uin，登录可能不完整，重新扫码一次")
        val url = "https://c.y.qq.com/fav/fcgi-bin/fcg_get_profile_order_asset.fcg" +
            "?ct=20&cid=205360956&userid=$uin&reqtype=3&sin=0&ein=200" +
            "&format=json&inCharset=utf8&outCharset=utf-8&notice=0" +
            "&platform=yqq.json&needNewCode=0"
        val raw = get(url, Source.QQ, mapOf("Referer" to "https://y.qq.com/"))
        val json = JSONObject(raw)
        val data = json.optJSONObject("data")
            ?: throw IllegalStateException(
                "QQ 没返回收藏歌单（code=${json.optInt("code")}），Cookie 可能已过期",
            )
        val arr = data.optJSONArray("cdlist")
            ?: data.optJSONArray("disslist")
            ?: data.optJSONArray("v_disslist")
            ?: JSONArray()
        buildList {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val id = item.optString("dissid")
                    .ifBlank { item.optString("disstid") }
                    .ifBlank { item.optString("tid") }
                    .ifBlank { item.optString("content_id") }
                if (id.isBlank()) continue
                val count = item.optInt("songnum", item.optInt("song_cnt", item.optInt("song_num")))
                val name = item.optString("dissname")
                    .ifBlank { item.optString("diss_name") }
                    .ifBlank { item.optString("title") }
                    .ifBlank { "未命名歌单" }
                val cover = item.optString("logo")
                    .ifBlank { item.optString("diss_cover") }
                    .ifBlank { item.optString("cover") }
                    .replace("http://", "https://")
                add(
                    ListRef(
                        source = Source.QQ,
                        id = id,
                        name = name,
                        cover = cover,
                        count = count,
                        subtitle = "收藏歌单",
                    ),
                )
            }
        }
    }

    // ---------------- 映射 ----------------

    private fun neteaseSongs(arr: JSONArray): List<OnlineSong> = buildList {
        for (i in 0 until arr.length()) {
            val s = arr.optJSONObject(i) ?: continue
            val id = s.optLong("id")
            if (id <= 0L) continue
            val artist = s.optJSONArray("ar")?.let { ar ->
                buildString {
                    for (j in 0 until ar.length()) {
                        if (isNotEmpty()) append(" / ")
                        append(ar.optJSONObject(j)?.optString("name").orEmpty())
                    }
                }
            }.orEmpty().ifBlank { s.optJSONObject("artists")?.optString("name") ?: "未知歌手" }
            val album = s.optJSONObject("al")
            add(
                OnlineSong(
                    source = Source.NETEASE,
                    id = id.toString(),
                    title = s.optString("name").ifBlank { "未命名" },
                    artist = artist,
                    album = album?.optString("name").orEmpty().ifBlank { "未知专辑" },
                    durationMs = s.optLong("dt"),
                    coverUrl = album?.optString("picUrl").orEmpty().replace("http://", "https://"),
                ),
            )
        }
    }

    private fun qqSong(s: JSONObject, mid: String): OnlineSong {
        val album = s.optJSONObject("album")
        val singer = s.optJSONArray("singer")?.let { arr ->
            buildString {
                for (j in 0 until arr.length()) {
                    if (isNotEmpty()) append(" / ")
                    append(arr.optJSONObject(j)?.optString("name").orEmpty())
                }
            }
        }.orEmpty().ifBlank { "未知歌手" }
        val albumMid = album?.optString("mid").orEmpty()
        return OnlineSong(
            source = Source.QQ,
            id = mid,
            title = s.optString("name").ifBlank { s.optString("title") }.ifBlank { "未命名" },
            artist = singer,
            album = album?.optString("name").orEmpty().ifBlank { "未知专辑" },
            durationMs = s.optLong("interval") * 1000L,
            coverUrl = if (albumMid.isBlank()) {
                ""
            } else {
                "https://y.gtimg.cn/music/photo_new/T002R300x300M000$albumMid.jpg"
            },
            // 歌单里的曲目也要带 media_mid：QQ 的 vkey 要它拼 filename，缺了就是「登录了也播不了」
            mediaMid = OnlineSearch.qqMediaMidOf(s, mid),
        )
    }

    // ---------------- HTTP ----------------

    private fun kugouHeaders(): Map<String, String> = mapOf(
        "User-Agent" to "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36",
        "Referer" to "http://m.kugou.com/",
    )

    private fun cookieOf(source: Source): String? =
        runCatching { OnlineSearch.cookieProvider(source) }.getOrNull()?.takeIf { it.isNotBlank() }

    private fun get(url: String, source: Source, headers: Map<String, String>): String {
        val all = buildMap {
            putAll(headers)
            cookieOf(source)?.let { put("Cookie", it) }
        }
        return Http.execute(url, tier = Http.Tier.HUB, headers = all)
            .requireOk("$source 接口返回")
            .text
    }

    private fun playCount(count: Long): String = when {
        count >= 100_000_000L -> "%.1f 亿播放".format(count / 100_000_000.0)
        count >= 10_000L -> "%.1f 万播放".format(count / 10_000.0)
        count > 0L -> "$count 播放"
        else -> ""
    }
}
