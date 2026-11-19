package com.re.music.data.online

import android.util.Base64
import com.re.music.data.LyricLine
import com.re.music.data.LyricsLoader
import com.re.music.data.plugin.ScriptEngine
import com.re.music.data.plugin.ScriptPlugin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/**
 * 五平台搜索聚合（D1）。
 *
 * 全部走各源自己的公开搜索接口，不依赖任何 SDK、不需要登录：
 * - 网易云 `music.163.com/api/search/get`
 * - 酷狗 `mobilecdn.kugou.com/api/v3/search/song`
 * - 酷我 `search.kuwo.cn/r.s`
 * - QQ   `u.y.qq.com/cgi-bin/musicu.fcg`（DoSearchForQQMusicDesktop）
 * - 咪咕 `app.c.nf.migu.cn/MIGUM2.0/v1.0/content/search_all.do`
 *
 * 这些接口都不是官方开放 API，说改就改，所以每个解析都写得比较宽容：
 * 字段缺失就跳过，不让一首坏数据拖垮整次搜索。
 */
object OnlineSearch {

    /**
     * 由 UI 层注入：按平台取已保存的 Cookie（见 `AccountStore`）。
     * 默认返回 null，保证没登录时行为和以前一致。
     */
    var cookieProvider: (Source) -> String? = { null }

    /** 脚本源由 UI 层注入（`ScriptStore.enabled()`），沙箱本身不认识存储。 */
    var scriptProvider: () -> List<ScriptPlugin> = { emptyList() }

    private fun cookieOf(source: Source): String? =
        runCatching { cookieProvider(source) }.getOrNull()?.takeIf { it.isNotBlank() }

    private fun authHeaders(source: Source, extra: Map<String, String> = emptyMap()): Map<String, String> {
        val out = extra.toMutableMap()
        cookieOf(source)?.let { out["Cookie"] = it }
        return out
    }

    /**
     * 统一用桌面版 Chrome 的 UA。
     *
     * 各平台对「电脑网页」和「移动网页」返回的接口/登录态不一样：
     * 搜索接口与 vkey 都是按 PC 网页那套给的，所以登录页也必须用同一个 UA 打开，
     * 抓到的 cookie 才和后续请求同源同形态（尤其是 QQ 的 `uin` / `qqmusic_key`）。
     */
    const val DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36"

    /** 咪咕的取流与搜索都只认移动端 UA，换成桌面 UA 会回 860002。 */
    private const val MIGU_UA =
        "Mozilla/5.0 (iPhone; CPU iPhone OS 16_6 like Mac OS X) AppleWebKit/605.1.15 " +
            "(KHTML, like Gecko) Version/16.6 Mobile/15E148 Safari/604.1"

    /** 酷狗的手机端接口与歌词接口都认这个 UA。 */
    private const val KUGOU_UA = "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36"

    /** QQ cookie 里的 uin（`uin=o0123456` / `p_uin=o0123456`），每次请求都要取，编译一次即可。 */
    private val QQ_UIN = Regex("""(?:^|;\s*)(?:p_)?uin=o?0*(\d+)""")

    suspend fun searchAll(keyword: String, limitPerSource: Int = 12): List<OnlineSong> =
        withContext(Dispatchers.IO) {
            Source.all.flatMap { source ->
                runCatching { search(source, keyword, limitPerSource) }.getOrDefault(emptyList())
            }
        }

    suspend fun search(source: Source, keyword: String, limit: Int = 15): List<OnlineSong> =
        withContext(Dispatchers.IO) {
            if (keyword.isBlank()) return@withContext emptyList()
            val q = URLEncoder.encode(keyword, "UTF-8")
            when (source) {
                Source.NETEASE -> netease(keyword, q, limit)
                Source.KUGOU -> kugou(q, limit)
                Source.KUWO -> kuwo(q, limit)
                Source.QQ -> qq(keyword, limit)
                Source.MIGU -> migu(q, limit)
                Source.PLUGIN -> fromPlugins(keyword, limit)
            }
        }

    /** 跑所有启用的脚本源，单个脚本炸了只丢它自己。 */
    private suspend fun fromPlugins(keyword: String, limit: Int): List<OnlineSong> =
        scriptProvider().flatMap { plugin ->
            runCatching { ScriptEngine.search(plugin, keyword, limit) }.getOrDefault(emptyList())
        }

    private fun OnlineSong.toScriptJson(): String = JSONObject()
        .put("id", id.substringAfterLast('#'))
        .put("title", title)
        .put("artist", artist)
        .put("album", album)
        .put("duration", durationMs)
        .put("source", source.name)
        .toString()

    /**
     * 取可播放直链。
     *
     * 网易云返回的是 302 跳转地址，ExoPlayer 会自己跟着跳；
     * 酷我 anti.s 直接返回 mp3 地址。
     */
    suspend fun resolvePlayUrl(song: OnlineSong): String? = withContext(Dispatchers.IO) {
        when (song.source) {
            Source.NETEASE -> "https://music.163.com/song/media/outer/url?id=${song.id}.mp3"
            Source.KUWO -> runCatching {
                httpGet(
                    "https://antiserver.kuwo.cn/anti.s?type=convert_url&format=mp3&response=url&rid=MUSIC_${song.id}",
                    headers = mapOf("Referer" to "http://www.kuwo.cn/"),
                ).trim().takeIf { it.startsWith("http") }
            }.getOrNull()
            Source.QQ -> runCatching { qqPlayUrl(song.id) }.getOrNull()
            Source.KUGOU -> runCatching { kugouPlayUrl(song) }.getOrNull()
            Source.MIGU -> runCatching { miguPlayUrl(song) }.getOrNull()
            Source.PLUGIN -> runCatching {
                val plugin = scriptProvider().firstOrNull { it.id == song.extra } ?: return@runCatching null
                ScriptEngine.resolveUrl(plugin, song.toScriptJson())
            }.getOrNull()
            else -> null
        }
    }

    /**
     * 在线歌词：网易云公开接口、酷狗 krcs+lyrics、咪咕取流接口里自带的 lrcUrl。
     *
     * QQ 与酷我目前拿不到公开歌词，返回空列表，播放页按"没有歌词"处理，不编造。
     */
    suspend fun lyrics(song: OnlineSong): List<LyricLine> = withContext(Dispatchers.IO) {
        runCatching {
            when (song.source) {
                Source.NETEASE -> neteaseLyrics(song.id)
                Source.KUGOU -> kugouLyrics(song)
                Source.MIGU -> miguLyrics(song)
                Source.KUWO -> kuwoLyrics(song.id)
                Source.QQ -> qqLyrics(song.id)
                else -> emptyList()
            }
        }.getOrDefault(emptyList())
    }

    private fun neteaseLyrics(id: String): List<LyricLine> {
        val raw = httpGet(
            "https://music.163.com/api/song/lyric?id=$id&lv=-1&kv=-1&tv=-1",
            headers = authHeaders(Source.NETEASE, mapOf("Referer" to "https://music.163.com/")),
        )
        val lrc = JSONObject(raw).optJSONObject("lrc")?.optString("lyric").orEmpty()
        return LyricsLoader.parseText(lrc)
    }

    /**
     * 酷狗歌词分两步：`krcs.kugou.com/search` 拿候选（带 `id` + `accesskey`），
     * 再用 `lyrics.kugou.com/download` 取回 **base64 编码的 LRC 文本**（`fmt=lrc&charset=utf8`）。
     * 两个接口都要求带 `hash` 与 `duration`（秒），不带就匹配不到同一首。
     */
    private fun kugouLyrics(song: OnlineSong): List<LyricLine> {
        val keyword = URLEncoder.encode(song.title, "UTF-8")
        val duration = (song.durationMs / 1000L).toString()
        val headers = mapOf("User-Agent" to KUGOU_UA)
        val candidates = JSONObject(
            httpGet(
                "https://krcs.kugou.com/search?ver=1&man=yes&client=mobi" +
                    "&keyword=$keyword&duration=$duration&hash=${song.id}",
                headers = headers,
            ),
        ).optJSONArray("candidates") ?: return emptyList()
        val first = candidates.optJSONObject(0) ?: return emptyList()
        val id = first.optString("id")
        val accessKey = first.optString("accesskey")
        if (id.isBlank() || accessKey.isBlank()) return emptyList()
        val payload = JSONObject(
            httpGet(
                "https://lyrics.kugou.com/download?ver=1&client=pc" +
                    "&id=$id&accesskey=$accessKey&fmt=lrc&charset=utf8",
                headers = headers,
            ),
        ).optString("content")
        if (payload.isBlank()) return emptyList()
        val text = String(Base64.decode(payload, Base64.DEFAULT), Charsets.UTF_8)
        return LyricsLoader.parseText(text)
    }

    /** 咪咕歌词就在取流响应的 `data.lrcUrl` 里，地址本身是 UTF-8 的 LRC 文本。 */    private fun miguLyrics(song: OnlineSong): List<LyricLine> {
        val parts = song.extra.split('|')
        val copyrightId = parts.getOrNull(0).orEmpty().ifBlank { song.id }
        val contentId = parts.getOrNull(1).orEmpty().ifBlank { song.id }
        val raw = httpGet(
            "https://app.c.nf.migu.cn/MIGUM3.0/strategy/pc/listen/v1.0" +
                "?scene=&netType=01&resourceType=2" +
                "&copyrightId=$copyrightId&contentId=$contentId&toneFlag=PQ",
            headers = mapOf(
                "User-Agent" to MIGU_UA,
                "channel" to "0146951",
                "uid" to "1234",
            ),
        )
        val lrcUrl = JSONObject(raw).optJSONObject("data")?.optString("lrcUrl").orEmpty()
        if (lrcUrl.isBlank()) return emptyList()
        val text = httpGet(lrcUrl, headers = mapOf("User-Agent" to MIGU_UA))
        return LyricsLoader.parseText(text)
    }

    /**
     * 酷狗取流（路子来自参考项目 listen1 的 `kugou.js`，实测可用）：
     * `m.kugou.com/app/i/getSongInfo.php?cmd=playInfo&hash=<hash>&album_id=<albumId>`
     *
     * 免费曲目直接给 `url`（sharefs.kugou.com 的 v3 地址，带时间戳有效期，只能现取现播）；
     * 付费曲目 `error` 是"需要付费"、`url` 为空 —— 这不是 bug，是版权限制，如实回报。
     */
    private fun kugouPlayUrl(song: OnlineSong): String? {
        val raw = httpGet(
            "https://m.kugou.com/app/i/getSongInfo.php?cmd=playInfo" +
                "&hash=${song.id}&album_id=${song.extra}",
            headers = mapOf(
                "User-Agent" to "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36",
                "Referer" to "https://m.kugou.com/",
            ),
        )
        val json = JSONObject(raw)
        val url = json.optString("url")
        if (url.isBlank()) {
            val reason = json.optString("error").ifBlank { "没有返回播放地址" }
            throw IllegalStateException("酷狗：$reason")
        }
        return url.replaceFirst("http://", "https://")
    }

    /**
     * 咪咕取流（路子来自参考项目 listen1 的 `migu.js`，实测可用）：
     * `MIGUM3.0/strategy/pc/listen/v1.0`，必须带 `channel=0146951` 与 `uid`，否则回 860002。
     *
     * 免费曲目 `data.url` 是 freetyst.nf.migu.cn 的地址；VIP/版权曲目回 code 000000 但 url 为空。
     */
    private fun miguPlayUrl(song: OnlineSong): String? {
        val parts = song.extra.split('|')
        val copyrightId = parts.getOrNull(0).orEmpty().ifBlank { song.id }
        val contentId = parts.getOrNull(1).orEmpty().ifBlank { song.id }
        val raw = httpGet(
            "https://app.c.nf.migu.cn/MIGUM3.0/strategy/pc/listen/v1.0" +
                "?scene=&netType=01&resourceType=2" +
                "&copyrightId=$copyrightId&contentId=$contentId&toneFlag=PQ",
            headers = mapOf(
                "User-Agent" to MIGU_UA,
                "channel" to "0146951",
                "uid" to "1234",
            ),
        )
        val data = JSONObject(raw).optJSONObject("data")
        val url = data?.optString("url").orEmpty()
        if (url.isBlank()) throw IllegalStateException("咪咕：这首没有免费播放地址（VIP/版权限制）")
        return url.replaceFirst("http://", "https://")
    }

    /**
     * QQ 歌词：`c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg?songmid=&format=json&nobase64=1`。
     *
     * 不需要登录、不需要 vkey —— 播放地址要 vkey，但歌词是公开的。
     * 必须带 `Referer: https://y.qq.com/portal/player.html`，不带会被拒。
     */
    private fun qqLyrics(mid: String): List<LyricLine> {
        if (mid.isBlank()) return emptyList()
        val raw = httpGet(
            "https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg" +
                "?songmid=$mid&format=json&nobase64=1&g_tk=5381",
            headers = mapOf(
                "User-Agent" to DESKTOP_UA,
                "Referer" to "https://y.qq.com/portal/player.html",
            ),
        )
        val json = JSONObject(raw.substring(raw.indexOf('{').coerceAtLeast(0)))
        val lyric = json.optString("lyric")
        if (lyric.isBlank() || json.optInt("retcode", 0) != 0) return emptyList()
        return LyricsLoader.parseText(lyric)
    }

    /**
     * 酷我歌词：`m.kuwo.cn/newh5/singles/songinfoandlrc` 返回逐行 `{time, lineLyric}`（time 是秒）。
     * 这里拼成标准 LRC 文本再交给统一的解析器，避免两套时间轴格式。
     */
    private fun kuwoLyrics(id: String): List<LyricLine> {
        if (id.isBlank()) return emptyList()
        val raw = httpGet(
            "https://m.kuwo.cn/newh5/singles/songinfoandlrc?musicId=$id",
            headers = mapOf(
                "User-Agent" to KUGOU_UA,
                "Referer" to "http://m.kuwo.cn/",
            ),
        )
        val list = JSONObject(raw).optJSONObject("data")?.optJSONArray("lrclist")
            ?: return emptyList()
        val builder = StringBuilder()
        for (i in 0 until list.length()) {
            val line = list.optJSONObject(i) ?: continue
            val seconds = line.optString("time").toDoubleOrNull() ?: continue
            val minute = (seconds / 60).toInt()
            val rest = seconds - minute * 60
            builder.append(String.format(Locale.US, "[%02d:%05.2f]", minute, rest))
                .append(line.optString("lineLyric"))
                .append('\n')
        }
        return LyricsLoader.parseText(builder.toString())
    }

    /**
     * QQ 的 vkey 解析：未登录时 `purl` 一律为空串（付费/版权曲目），这也是"要不要做账号登录"的由来。
     * 拿到 purl 时它只是路径，要拼上 `sip` 里的域名；sip 给的是 http，统一改 https 以免被明文策略拦。
     */
    private fun qqPlayUrl(mid: String): String? {
        val cookie = cookieOf(Source.QQ)
        val uin = qqUin(cookie)
        val payload = JSONObject().apply {
            put("comm", JSONObject().put("ct", 19).put("cv", 1859).put("uin", uin))
            put(
                "req",
                JSONObject()
                    .put("module", "music.vkey.GetVkey")
                    .put("method", "UrlGetVkey")
                    .put(
                        "param",
                        JSONObject()
                            .put("guid", "10000")
                            .put("songmid", org.json.JSONArray().put(mid))
                            .put("songtype", org.json.JSONArray().put(0))
                            .put("uin", uin)
                            .put("loginflag", 1)
                            .put("platform", "20"),
                    ),
            )
        }
        val raw = httpGet(
            "https://u.y.qq.com/cgi-bin/musicu.fcg?format=json&data=" +
                URLEncoder.encode(payload.toString(), "UTF-8"),
            headers = authHeaders(Source.QQ, mapOf("Referer" to "https://y.qq.com/")),
        )
        val data = JSONObject(raw).optJSONObject("req")?.optJSONObject("data") ?: return null
        val info = data.optJSONArray("midurlinfo")?.optJSONObject(0) ?: return null
        val purl = info.optString("purl")
        if (purl.isBlank()) return null
        val sip = data.optJSONArray("sip")?.optString(0).orEmpty()
            .replace("http://", "https://")
            .trimEnd('/')
        return sip + purl
    }

    // ---------- 各源实现 ----------

    private fun netease(keyword: String, q: String, limit: Int): List<OnlineSong> {
        val raw = httpPost(
            "https://music.163.com/api/search/get?s=$q&type=1&limit=$limit&offset=0",
            headers = authHeaders(Source.NETEASE, mapOf("Referer" to "https://music.163.com/")),
        )
        val root = JSONObject(raw)
        val songs = root.optJSONObject("result")?.optJSONArray("songs") ?: return emptyList()
        val result = buildList {
            for (i in 0 until songs.length()) {
                val s = songs.optJSONObject(i) ?: continue
                val name = s.optString("name").ifBlank { continue }
                val artists = s.optJSONArray("artists")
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
                        id = s.optLong("id").toString(),
                        title = name,
                        artist = artist,
                        album = s.optJSONObject("album")?.optString("name").orEmpty().ifBlank { "未知专辑" },
                        durationMs = s.optLong("duration"),
                    ),
                )
            }
        }
        return withNeteaseCover(result)
    }

    /**
     * 搜索接口不给专辑图，得再查一次详情（`ids=[..]` 支持批量，一次请求搞定整页）。
     * 失败就原样返回，不因为封面拖垮搜索结果。
     */
    private fun withNeteaseCover(songs: List<OnlineSong>): List<OnlineSong> {
        if (songs.isEmpty()) return songs
        return runCatching {
            val ids = songs.joinToString(",") { it.id }
            val raw = httpGet(
                "https://music.163.com/api/song/detail?ids=" + URLEncoder.encode("[$ids]", "UTF-8"),
                headers = authHeaders(Source.NETEASE, mapOf("Referer" to "https://music.163.com/")),
            )
            val arr = JSONObject(raw).optJSONArray("songs") ?: return songs
            val covers = HashMap<String, String>(arr.length())
            for (i in 0 until arr.length()) {
                val s = arr.optJSONObject(i) ?: continue
                val pic = s.optJSONObject("album")?.optString("picUrl").orEmpty()
                if (pic.isNotBlank()) {
                    covers[s.optLong("id").toString()] = pic.replace("http://", "https://")
                }
            }
            songs.map { song ->
                covers[song.id]?.let { song.copy(coverUrl = it) } ?: song
            }
        }.getOrDefault(songs)
    }

    private fun kugou(q: String, limit: Int): List<OnlineSong> {
        // https 会握手失败，这个老接口仍然只在 http 上可用
        val raw = httpGet(
            "http://mobilecdn.kugou.com/api/v3/search/song?format=json&keyword=$q&page=1&pagesize=$limit&showtype=1",
        )
        val root = JSONObject(raw)
        val info = root.optJSONObject("data")?.optJSONArray("info") ?: return emptyList()
        return buildList {
            for (i in 0 until info.length()) {
                val s = info.optJSONObject(i) ?: continue
                val hash = s.optString("hash")
                if (hash.isBlank()) continue
                add(
                    OnlineSong(
                        source = Source.KUGOU,
                        id = hash,
                        title = s.optString("songname").ifBlank { s.optString("filename") },
                        artist = s.optString("singername").ifBlank { "未知歌手" },
                        album = s.optString("album_name").ifBlank { "未知专辑" },
                        durationMs = s.optLong("duration") * 1000L,
                        extra = s.optString("album_id"),
                    ),
                )
            }
        }
    }

    /**
     * 酷我返回的是「单引号 JSON」，不是规范 JSON，`JSONObject` 直接解析会炸。
     * 好在这批接口的字段值里不会有未转义的单引号，所以按字段正则抽就够了。
     */
    private fun kuwo(q: String, limit: Int): List<OnlineSong> {
        val raw = httpGet(
            "http://search.kuwo.cn/r.s?all=$q&ft=music&itemset=web_2013&client=kt" +
                "&pn=0&rn=$limit&rformat=json&encoding=utf8",
            headers = authHeaders(Source.KUWO, mapOf("Referer" to "http://www.kuwo.cn/")),
        )
        val start = raw.indexOf("abslist")
        if (start < 0) return emptyList()
        val body = raw.substring(start).substringAfter('[', "")
        return body.split("},{").mapNotNull { chunk ->
            val title = field(chunk, "NAME")?.replace("&nbsp;", " ")?.trim().orEmpty()
            if (title.isBlank()) return@mapNotNull null
            val id = field(chunk, "DC_TARGETID") ?: field(chunk, "MUSICRID")?.removePrefix("MUSIC_")
            OnlineSong(
                source = Source.KUWO,
                id = id.orEmpty(),
                title = title,
                artist = field(chunk, "ARTIST")?.ifBlank { null } ?: "未知歌手",
                album = field(chunk, "ALBUM")?.ifBlank { null } ?: "未知专辑",
                durationMs = field(chunk, "DURATION")?.toLongOrNull()?.times(1000L) ?: 0L,
            )
        }.filter { it.id.isNotBlank() }
    }

    private fun qq(keyword: String, limit: Int): List<OnlineSong> {
        val payload = JSONObject().apply {
            // ct=24 这个组合会直接回空列表，必须用 19/1859（实测）
            put("comm", JSONObject().put("ct", 19).put("cv", 1859).put("uin", qqUin(cookieOf(Source.QQ))))
            put(
                "req",
                JSONObject()
                    .put("method", "DoSearchForQQMusicDesktop")
                    .put("module", "music.search.SearchCgiService")
                    .put(
                        "param",
                        JSONObject()
                            .put("num_per_page", limit)
                            .put("page_num", 1)
                            .put("query", keyword)
                            .put("search_type", 0),
                    ),
            )
        }
        val raw = httpGet(
            "https://u.y.qq.com/cgi-bin/musicu.fcg?format=json&data=" +
                URLEncoder.encode(payload.toString(), "UTF-8"),
            headers = authHeaders(Source.QQ, mapOf("Referer" to "https://y.qq.com/")),
        )
        val list = JSONObject(raw)
            .optJSONObject("req")?.optJSONObject("data")?.optJSONObject("body")
            ?.optJSONObject("song")?.optJSONArray("list") ?: return emptyList()
        return buildList {
            for (i in 0 until list.length()) {
                val s = list.optJSONObject(i) ?: continue
                val mid = s.optString("mid").ifBlank { s.optString("songmid") }
                if (mid.isBlank()) continue
                val singers = s.optJSONArray("singer")
                val artist = buildString {
                    if (singers != null) {
                        for (j in 0 until singers.length()) {
                            if (isNotEmpty()) append(" / ")
                            append(singers.optJSONObject(j)?.optString("name").orEmpty())
                        }
                    }
                }.ifBlank { "未知歌手" }
                val albumObj = s.optJSONObject("album")
                val albumMid = albumObj?.optString("mid").orEmpty()
                add(
                    OnlineSong(
                        source = Source.QQ,
                        id = mid,
                        title = s.optString("name").ifBlank { continue },
                        artist = artist,
                        album = albumObj?.optString("name").orEmpty().ifBlank { "未知专辑" },
                        durationMs = s.optLong("interval") * 1000L,
                        // QQ 的专辑图是公开规律地址，有 albumMid 就能直接拼出来，不用再请求
                        coverUrl = if (albumMid.isBlank()) "" else
                            "https://y.gtimg.cn/music/photo_new/T002R300x300M000$albumMid.jpg",
                    ),
                )
            }
        }
    }

    private fun migu(q: String, limit: Int): List<OnlineSong> {
        val switch = """{"song":1,"album":0,"singer":0,"tag":0,"mv":0,"playlist":0,"lyric":0,""" +
            """"user":0,"dj":0,"program":0,"radio":0,"video":0,"column":0,"friend":0,"recsong":0}"""
        val raw = httpGet(
            "https://app.c.nf.migu.cn/MIGUM2.0/v1.0/content/search_all.do?text=$q" +
                "&pageNo=1&pageSize=$limit&isCorrect=1&isCopyright=1&searchSwitch=" +
                URLEncoder.encode(switch, "UTF-8"),
            headers = mapOf(
                "User-Agent" to
                    "Mozilla/5.0 (iPhone; CPU iPhone OS 16_0 like Mac OS X) AppleWebKit/605.1.15 Mobile/15E148",
            ),
        )
        val result = JSONObject(raw).optJSONObject("songResultData")?.optJSONArray("result")
            ?: return emptyList()
        return buildList {
            for (i in 0 until result.length()) {
                val s = result.optJSONObject(i) ?: continue
                val id = s.optString("id").ifBlank { s.optString("contentId") }
                if (id.isBlank()) continue
                val singers = s.optJSONArray("singers")
                val artist = buildString {
                    if (singers != null) {
                        for (j in 0 until singers.length()) {
                            if (isNotEmpty()) append(" / ")
                            append(singers.optJSONObject(j)?.optString("name").orEmpty())
                        }
                    }
                }.ifBlank { "未知歌手" }
                add(
                    OnlineSong(
                        source = Source.MIGU,
                        id = id,
                        title = s.optString("name").ifBlank { continue },
                        artist = artist,
                        album = s.optString("albumName").ifBlank { s.optString("album") }
                            .ifBlank { "未知专辑" },
                        durationMs = s.optString("duration").toLongOrNull()?.times(1000L) ?: 0L,
                        // 咪咕取流要 copyrightId 与 contentId 两个，拼起来塞进 extra
                        extra = s.optString("copyrightId") + "|" + s.optString("contentId"),
                    ),
                )
            }
        }
    }

    // ---------- 基础设施 ----------

    /**
     * 从 QQ 的 cookie 里抠 uin：`uin=o0123456` 或 `p_uin=o0123456`，
     * 去掉前缀 o 和前导 0，接口要的是纯数字；没有就退化成 "0"（未登录）。
     */
    private fun qqUin(cookie: String?): String {
        if (cookie.isNullOrBlank()) return "0"
        val match = QQ_UIN.find(cookie) ?: return "0"
        return match.groupValues[1].ifBlank { "0" }
    }

    /**
     * 从搜索结果里的 JS 片段取 `'key':'value'`。
     * 原来是 `Regex("'$key':'([^']*)'")`——每个候选每取一个字段就编译一次正则，
     * 且 key 里带 `$`/`.` 时还会被当成元字符。改成纯字符串切片，快且无转义问题。
     */
    private fun field(chunk: String, key: String): String? {
        val marker = "'$key':'"
        val start = chunk.indexOf(marker)
        if (start < 0) return null
        val from = start + marker.length
        val end = chunk.indexOf('\'', from)
        return if (end < 0) null else chunk.substring(from, end)
    }

    private fun httpGet(url: String, headers: Map<String, String> = emptyMap()): String =
        request(url, "GET", headers)

    private fun httpPost(url: String, headers: Map<String, String> = emptyMap()): String =
        request(url, "POST", headers)

    private fun request(url: String, method: String, headers: Map<String, String>): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 12_000
            readTimeout = 15_000
            setRequestProperty("User-Agent", DESKTOP_UA)
            setRequestProperty("Accept", "application/json, text/plain, */*")
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
            instanceFollowRedirects = true
        }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            ?: throw IllegalStateException("HTTP $code")
        // 读尽并 close 输入流，连接就会回到系统连接池复用；
        // 这里千万不要 disconnect()——它会主动丢弃 socket，下次请求又要重新 TLS 握手，
        // 冷启动连续匹配几十首歌时这笔开销非常明显。
        val text = stream.use { it.readBytes().toString(Charsets.UTF_8) }
        if (code !in 200..299) throw IllegalStateException("HTTP $code: ${text.take(80)}")
        return text
    }
}
