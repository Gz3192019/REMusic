package com.re.music.data.online

import com.re.music.data.lyrics.LyricLine
import com.re.music.data.lyrics.LyricsLoader
import com.re.music.data.net.Http
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * GD 音乐台（`music.gdstudio.org`）音源（v-1.0.60 → v-1.0.61）。
 *
 * 参考 musicdl 的 gdstudio 适配层移植：站点前端 2026-11 升级后仍走「服务器时间戳前 9 位 + host +
 * 规范化版本号 + payload」的签名，只是 MD5 被改了一个轮常量（K[59]），标准 MD5 会直接 401。
 *
 * 站点没有把 10 个子源合并成一个搜索接口，每个子源都要独立发一次签名请求；而且接口有限流
 * （短时间二十来次就 429）。所以：
 * - [Source.GD] 聚合源仍只精选 3 个互补子源（JOOX / TIDAL / 网易云），一次搜索并发 3 个请求；
 * - 其余 4 个实网实测可取流的子源（酷我 / Embeat / Apple / B站）连同精选 3 个一起作为独立
 *   [Source] 暴露（[Source.GD_JOOX] … [Source.GD_BILIBILI]），每次搜索只打 1 个上游；
 * - 所有 GD 请求统一经过 [GdGate] 限速（最小间隔 300ms），避免「一键自测」连续打十几发触发 429。
 *
 * ytmusic（取流 403 / 返回空地址）、tencent（取流 url 为空）、qobuz（搜索为空）以及 migu（站点不支持）
 * 当前实网不可用，不暴露为独立音源。
 *
 * 所有对外方法都只在 [OnlineSearch] 里调用；错误用 [OnlineSearch.BusinessReject] 表达
 * 「这首歌/这次请求本身不可用」（例如 429 限流、站点改签名），避免被健康度熔断误判成源已死。
 */
internal object GdMusic {

    internal const val HOST = "music.gdstudio.org"
    internal const val BASE = "https://$HOST/"
    internal const val API = "https://$HOST/api.php"
    internal const val TIME_URL = "https://$HOST/time"

    /** 站点当前前端版本（2026-12-20 实测）；站点升级后签名会变，401 时提示用户而不是静默失败。 */
    internal const val VERSION = "2026.11.22"

    /** 站点会校验浏览器 UA（`/time` 无 UA 直接 403），统一用桌面 Chrome。 */
    private const val GD_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/149.0.0.0 Safari/537.36"

    private val HEADERS = mapOf(
        "Accept" to "application/json, text/javascript, */*; q=0.01",
        "Referer" to BASE,
        "X-Requested-With" to "XMLHttpRequest",
    )

    internal data class Root(val id: String, val label: String)

    /**
     * 聚合源 [Source.GD] 使用的精选子源。网易云 / 酷我 / QQ 这些国内平台 App 本身已有原生音源，
     * 这里优先补 JOOX / TIDAL，再用网易云兜中文曲库；同时把每次搜索的请求数压到 3 个，避开站点限流。
     */
    internal val ROOTS = listOf(
        Root("joox", "JOOX"),
        Root("tidal", "TIDAL"),
        Root("netease", "网易云"),
    )

    /** 2026-12-20 实网验证可搜索且能取到可播直链的全部 7 个 GD 子源。 */
    internal val ALL_ROOTS = listOf(
        Root("joox", "JOOX"),
        Root("tidal", "TIDAL"),
        Root("netease", "网易云"),
        Root("kuwo", "酷我"),
        Root("embeat", "Embeat"),
        Root("apple", "Apple"),
        Root("bilibili", "B站"),
    )

    /** 一首 GD 曲目后续取流 / 取词需要的元数据，序列化进 [OnlineSong.extra]。 */
    internal data class Meta(
        val root: String,
        val urlId: String,
        val picId: String = "",
        val lyricId: String = "",
    ) {
        fun encode(): String = JSONObject()
            .put("root", root)
            .put("urlId", urlId)
            .put("picId", picId)
            .put("lyricId", lyricId)
            .toString()

        companion object {
            fun decode(song: OnlineSong): Meta? {
                val raw = song.extra
                if (raw.startsWith("{")) {
                    val obj = runCatching { JSONObject(raw) }.getOrNull()
                    val root = obj?.optString("root").orEmpty()
                    val urlId = obj?.optString("urlId").orEmpty()
                    if (root.isNotBlank() && urlId.isNotBlank()) {
                        return Meta(
                            root = root,
                            urlId = urlId,
                            picId = obj?.optString("picId").orEmpty(),
                            lyricId = obj?.optString("lyricId").orEmpty(),
                        )
                    }
                }
                // 兼容只有 id 的情况（id 格式 root:urlId）
                val root = song.id.substringBefore(':', "")
                val urlId = song.id.substringAfter(':', "")
                if (root.isBlank() || urlId.isBlank()) return null
                return Meta(root, urlId)
            }
        }
    }

    /** 搜索：并行走精选子源，单个子源失败不影响其它子源；全部失败才把原因抛给上层。 */
    suspend fun search(keyword: String, limit: Int): List<OnlineSong> = withContext(Dispatchers.IO) {
        val q = keyword.trim()
        if (q.isEmpty()) return@withContext emptyList()
        val perSource = limit.coerceIn(4, 8)
        val outcomes = coroutineScope {
            ROOTS.map { root ->
                async {
                    try {
                        Result.success(searchRoot(root, q, perSource, Source.GD))
                    } catch (c: CancellationException) {
                        throw c
                    } catch (t: Throwable) {
                        Result.failure(t)
                    }
                }
            }.awaitAll()
        }
        val songs = outcomes.mapNotNull { it.getOrNull() }.flatten()
        if (songs.isEmpty()) {
            val error = outcomes.firstNotNullOfOrNull { it.exceptionOrNull() }
            if (error != null) throw error
        }
        songs.distinctBy { it.id }
    }

    /**
     * 独立子源搜索：只打该子源的一个上游请求，结果带着对应的 [Source] 标记。
     * 这样点 `GD·JOOX` / `GD·B站` 等标签时不会再被另外几个子源的延迟和 429 连累。
     */
    suspend fun searchSingle(source: Source, keyword: String, limit: Int): List<OnlineSong> =
        withContext(Dispatchers.IO) {
            val rootId = source.gdRoot ?: return@withContext emptyList()
            val root = ALL_ROOTS.firstOrNull { it.id == rootId } ?: return@withContext emptyList()
            val q = keyword.trim()
            if (q.isEmpty()) return@withContext emptyList()
            val count = limit.coerceIn(4, 20)
            searchRoot(root, q, count, source).distinctBy { it.id }
        }

    /** 取流：先 320k，失败再退 192 / 128；返回地址统一转成绝对 https。 */
    fun playUrl(song: OnlineSong): String {
        val meta = Meta.decode(song)
            ?: throw OnlineSearch.BusinessReject("GD 音乐台：这首歌缺少解析信息")
        var lastReason = "GD 音乐台：没有返回播放地址"
        for (br in listOf("320", "192", "128")) {
            val text = requestText(
                params = listOf(
                    "types" to "url",
                    "id" to meta.urlId,
                    "source" to meta.root,
                    "br" to br,
                ),
                payload = GdSign.jsEncode(meta.urlId),
            )
            val obj = runCatching { JSONObject(text) }.getOrNull()
            val url = normalizeUrl(obj?.optString("url").orEmpty())
            if (url.isNotBlank()) return url
            val msg = obj?.optString("error").orEmpty().ifBlank { obj?.optString("detail").orEmpty() }
            if (msg.isNotBlank()) lastReason = "GD 音乐台：$msg"
        }
        throw OnlineSearch.BusinessReject(lastReason)
    }

    /** 歌词：GD 的 lyric 接口返回标准 LRC，部分子源（如 JOOX）也带 `tlyric` 翻译但当前只取主歌词。 */
    fun lyrics(song: OnlineSong): List<LyricLine> {
        val meta = Meta.decode(song) ?: return emptyList()
        val lyricId = meta.lyricId.ifBlank { meta.urlId }
        if (lyricId.isBlank()) return emptyList()
        val text = requestText(
            params = listOf(
                "types" to "lyric",
                "id" to lyricId,
                "source" to meta.root,
            ),
            payload = GdSign.jsEncode(lyricId),
        )
        val obj = runCatching { JSONObject(text) }.getOrNull() ?: return emptyList()
        val lrc = obj.optString("lyric")
        if (lrc.isBlank()) return emptyList()
        return LyricsLoader.parseText(lrc)
    }

    /** 搜索结果里展示的子源名（如 `JOOX`）；解析不出就返回空串。 */
    fun subLabel(song: OnlineSong): String {
        val root = Meta.decode(song)?.root ?: return ""
        return ALL_ROOTS.firstOrNull { it.id == root }?.label ?: root
    }

    // ---------------- 内部 ----------------

    private fun searchRoot(root: Root, keyword: String, count: Int, source: Source): List<OnlineSong> {
        val text = requestText(
            params = listOf(
                "types" to "search",
                "count" to count.toString(),
                "source" to root.id,
                "pages" to "1",
                "name" to keyword,
            ),
            payload = GdSign.jsEncode(keyword),
        )
        return parseHits(root, text, source).take(count)
    }

    /** 解析搜索 JSON 数组；坏数据跳过，不让一首脏数据拖垮整次搜索。 */
    internal fun parseHits(root: Root, raw: String, source: Source = Source.GD): List<OnlineSong> {
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        val out = ArrayList<OnlineSong>(arr.length())
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            parseHit(root, item, source)?.let(out::add)
        }
        return out
    }

    private fun parseHit(root: Root, item: JSONObject, source: Source): OnlineSong? {
        val urlId = item.optString("url_id").ifBlank { item.optString("id") }.trim()
        val title = item.optString("name").trim()
        if (urlId.isBlank() || title.isBlank()) return null
        val artist = when (val raw = item.opt("artist")) {
            is JSONArray -> (0 until raw.length())
                .mapNotNull { i -> raw.optString(i).trim().takeIf { it.isNotEmpty() } }
                .joinToString(" / ")
            is String -> raw.trim()
            else -> ""
        }.ifBlank { "未知歌手" }
        val album = when (val raw = item.opt("album")) {
            is JSONObject -> raw.optString("name").trim()
            is String -> raw.trim()
            else -> ""
        }
        val durationSec = item.optJSONObject("extra_data")?.optDouble("duration", 0.0) ?: 0.0
        val durationMs = if (durationSec.isFinite() && durationSec > 0) (durationSec * 1000.0).toLong() else 0L
        val lyricId = item.optString("lyric_id").ifBlank { urlId }
        val meta = Meta(
            root = root.id,
            urlId = urlId,
            picId = item.optString("pic_id"),
            lyricId = lyricId,
        )
        return OnlineSong(
            source = source,
            // id 带子源前缀：GD 聚合多个子源，不同子源的数字 id 可能撞车，不加前缀会让 LazyColumn key 冲突
            id = "${root.id}:$urlId",
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            extra = meta.encode(),
            // B 站结果自带图床地址（协议相对 / https），直接拿来用；其余子源的 pic_id 需要再调 GD 取图接口，
            // 为省一次限流请求暂不抓取，继续回落字母封面。
            coverUrl = coverFor(root, item.optString("pic_id")),
        )
    }

    private fun coverFor(root: Root, picId: String): String {
        if (root.id != "bilibili") return ""
        val raw = picId.trim()
        return when {
            raw.startsWith("//") -> "https:$raw"
            raw.startsWith("http://", ignoreCase = true) || raw.startsWith("https://", ignoreCase = true) -> raw
            else -> ""
        }
    }

    /** 统一拼签名请求；遇到 401（10 秒时间窗过期 / 站点换版本）刷新服务器时间重试一次。 */
    private fun requestText(params: List<Pair<String, String>>, payload: String): String {
        var resp = execute(params, payload, GdTime.get(force = false))
        if (resp.code == 401) {
            resp = execute(params, payload, GdTime.get(force = true))
        }
        return when {
            resp.ok -> resp.text
            resp.code == 429 ->
                throw OnlineSearch.BusinessReject("GD 音乐台：请求过于频繁，请稍后再试")
            resp.code == 401 ->
                throw OnlineSearch.BusinessReject("GD 音乐台：签名校验失败（站点可能已更新）")
            else ->
                throw IllegalStateException("GD 音乐台：HTTP ${resp.code} ${resp.text.take(60).replace('\n', ' ')}")
        }
    }

    private fun execute(params: List<Pair<String, String>>, payload: String, serverTime: String): Http.Resp {
        val sign = GdSign.sign(
            serverTime = serverTime,
            host = HOST,
            normalizedVersion = GdSign.normalizeVersion(VERSION),
            payload = payload,
        )
        val query = buildString {
            params.forEach { (k, v) ->
                if (isNotEmpty()) append('&')
                append(GdSign.jsEncode(k)).append('=').append(GdSign.jsEncode(v))
            }
            append("&s=").append(GdSign.jsEncode(sign))
        }
        GdGate.pace()
        return Http.execute(
            url = "$API?$query",
            method = "GET",
            tier = Http.Tier.SLOW,
            ua = GD_UA,
            headers = HEADERS,
        )
    }

    /** GD 返回的地址可能是绝对地址、协议相对地址（`//`）或相对缓存路径（`cache/apple_...m4a`）。 */
    internal fun normalizeUrl(raw: String): String {
        val url = raw.trim()
        if (url.isEmpty()) return ""
        if (url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true)) return url
        if (url.startsWith("//")) return "https:$url"
        return BASE + url.trimStart('/')
    }

    /** 服务器时间：同一 10 秒桶内复用，避免每个子源都打一次 `/time`；失败退回本机时钟。 */
    internal object GdTime {
        @Volatile
        private var cached: String? = null

        @Volatile
        private var cachedAt: Long = 0L

        private const val TTL_MS = 5_000L

        @Synchronized
        fun get(force: Boolean): String {
            val now = System.currentTimeMillis()
            val hit = cached
            if (!force && hit != null && now - cachedAt in 0..TTL_MS) return hit
            val fetched = fetch()
            if (!fetched.isNullOrBlank()) {
                cached = fetched
                cachedAt = now
                return fetched
            }
            return hit ?: (now / 1000L).toString()
        }

        private fun fetch(): String? = runCatching {
            GdGate.pace()
            val resp = Http.execute(
                url = TIME_URL,
                method = "GET",
                tier = Http.Tier.PROBE,
                ua = GD_UA,
                headers = HEADERS,
            )
            if (!resp.ok) return@runCatching null
            Regex("""\d{9,12}""").find(resp.text)?.value
        }.getOrNull()
    }
}

/**
 * GD 全局请求节流（v-1.0.61）。
 *
 * 站点短时间内二十来次请求就会 429；聚合搜索、独立子源搜索、源中心一键自测可能几乎同时发起，
 * 这里统一把请求起始时间拉开 300ms（只占位、不包住网络等待，所以不会把并发彻底串行化）。
 */
private object GdGate {
    private const val MIN_INTERVAL_MS = 300L
    private val lock = Any()
    private var nextAt = 0L

    fun pace() {
        val waitMs: Long
        synchronized(lock) {
            val now = System.currentTimeMillis()
            val startAt = maxOf(now, nextAt)
            nextAt = startAt + MIN_INTERVAL_MS
            waitMs = startAt - now
        }
        if (waitMs > 0) {
            try {
                Thread.sleep(waitMs)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }
    }
}

/**
 * GD 站点前端签名算法（v1.0.60 逆向自 `crc32.min.js?v=20261214` 与站点 `md5`）。
 *
 * - MD5 使用标准 64 轮常量，唯独 0-based index 59 的常量从 `0x4E0811A1` 换成了 `0xAEAC5804`；
 *   输出仍是标准小端字节序 hex。
 * - `jsEncode` 对应 musicdl 里的 `jsencodeuricomponent`：只保留 `A-Za-z0-9-_.~`，
 *   `! ' ( ) *` 也按 UTF-8 字节 `%XX` 编码发送（与站点签名一致，不能直接用 `URLEncoder`）。
 */
internal object GdSign {

    private const val HEX = "0123456789abcdef"

    private val SHIFTS = intArrayOf(
        7, 12, 17, 22, 7, 12, 17, 22, 7, 12, 17, 22, 7, 12, 17, 22,
        5, 9, 14, 20, 5, 9, 14, 20, 5, 9, 14, 20, 5, 9, 14, 20,
        4, 11, 16, 23, 4, 11, 16, 23, 4, 11, 16, 23, 4, 11, 16, 23,
        6, 10, 15, 21, 6, 10, 15, 21, 6, 10, 15, 21, 6, 10, 15, 21,
    )

    /** 标准 MD5 的 K 表，index 59 按站点改动。 */
    private val K = intArrayOf(
        0xd76aa478.toInt(), 0xe8c7b756.toInt(), 0x242070db, 0xc1bdceee.toInt(),
        0xf57c0faf.toInt(), 0x4787c62a, 0xa8304613.toInt(), 0xfd469501.toInt(),
        0x698098d8, 0x8b44f7af.toInt(), 0xffff5bb1.toInt(), 0x895cd7be.toInt(),
        0x6b901122, 0xfd987193.toInt(), 0xa679438e.toInt(), 0x49b40821,
        0xf61e2562.toInt(), 0xc040b340.toInt(), 0x265e5a51, 0xe9b6c7aa.toInt(),
        0xd62f105d.toInt(), 0x02441453, 0xd8a1e681.toInt(), 0xe7d3fbc8.toInt(),
        0x21e1cde6, 0xc33707d6.toInt(), 0xf4d50d87.toInt(), 0x455a14ed,
        0xa9e3e905.toInt(), 0xfcefa3f8.toInt(), 0x676f02d9, 0x8d2a4c8a.toInt(),
        0xfffa3942.toInt(), 0x8771f681.toInt(), 0x6d9d6122, 0xfde5380c.toInt(),
        0xa4beea44.toInt(), 0x4bdecfa9, 0xf6bb4b60.toInt(), 0xbebfbc70.toInt(),
        0x289b7ec6, 0xeaa127fa.toInt(), 0xd4ef3085.toInt(), 0x04881d05,
        0xd9d4d039.toInt(), 0xe6db99e5.toInt(), 0x1fa27cf8, 0xc4ac5665.toInt(),
        0xf4292244.toInt(), 0x432aff97, 0xab9423a7.toInt(), 0xfc93a039.toInt(),
        0x655b59c3, 0x8f0ccc92.toInt(), 0xffeff47d.toInt(), 0x85845dd1.toInt(),
        0x6fa87e4f, 0xfe2ce6e0.toInt(), 0xa3014314.toInt(), 0xAEAC5804.toInt(),
        0xf7537e82.toInt(), 0xbd3af235.toInt(), 0x2ad7d2bb, 0xeb86d391.toInt(),
    )

    /** 版本号按点拆段、每段不足两位左补 0：`2026.11.22` → `20261122`。 */
    fun normalizeVersion(version: String): String =
        version.split('.').joinToString("") { part -> part.padStart(2, '0') }

    /** `jsencodeuricomponent`：只保留 `A-Za-z0-9-_.~`，其余按 UTF-8 `%XX` 大写编码。 */
    fun jsEncode(value: String): String {
        val bytes = value.toByteArray(Charsets.UTF_8)
        val out = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            val v = b.toInt() and 0xff
            val ch = v.toChar()
            val keep = ch in 'A'..'Z' || ch in 'a'..'z' || ch in '0'..'9' ||
                ch == '-' || ch == '_' || ch == '.' || ch == '~'
            if (keep) {
                out.append(ch)
            } else {
                out.append('%').append(HEX[v ushr 4].uppercaseChar()).append(HEX[v and 0x0f].uppercaseChar())
            }
        }
        return out.toString()
    }

    fun sign(serverTime: String, host: String, normalizedVersion: String, payload: String): String {
        val raw = serverTime.take(9) + "|" + host + "|" + normalizedVersion + "|" + payload
        return md5Hex(raw).takeLast(8).uppercase(Locale.ROOT)
    }

    /** 站点改过一个轮常量的 MD5，输出标准小端字节序 hex。 */
    fun md5Hex(text: String): String {
        val data = text.toByteArray(Charsets.UTF_8)
        val bitLen = data.size.toLong() * 8L
        val paddedLen = ((data.size + 9 + 63) / 64) * 64
        val buf = ByteArray(paddedLen)
        System.arraycopy(data, 0, buf, 0, data.size)
        buf[data.size] = 0x80.toByte()
        for (i in 0 until 8) {
            buf[paddedLen - 8 + i] = ((bitLen ushr (8 * i)) and 0xffL).toByte()
        }
        var a0 = 0x67452301
        var b0 = 0xefcdab89.toInt()
        var c0 = 0x98badcfe.toInt()
        var d0 = 0x10325476
        val m = IntArray(16)
        for (off in 0 until paddedLen step 64) {
            for (i in 0 until 16) {
                val p = off + i * 4
                m[i] = (buf[p].toInt() and 0xff) or
                    ((buf[p + 1].toInt() and 0xff) shl 8) or
                    ((buf[p + 2].toInt() and 0xff) shl 16) or
                    ((buf[p + 3].toInt() and 0xff) shl 24)
            }
            var a = a0
            var b = b0
            var c = c0
            var d = d0
            for (i in 0 until 64) {
                val f: Int
                val g: Int
                when {
                    i < 16 -> {
                        f = (b and c) or (b.inv() and d)
                        g = i
                    }
                    i < 32 -> {
                        f = (d and b) or (d.inv() and c)
                        g = (5 * i + 1) % 16
                    }
                    i < 48 -> {
                        f = b xor c xor d
                        g = (3 * i + 5) % 16
                    }
                    else -> {
                        f = c xor (b or d.inv())
                        g = (7 * i) % 16
                    }
                }
                val tmp = d
                d = c
                c = b
                val sum = a + f + K[i] + m[g]
                val rot = (sum shl SHIFTS[i]) or (sum ushr (32 - SHIFTS[i]))
                b = b + rot
                a = tmp
            }
            a0 += a
            b0 += b
            c0 += c
            d0 += d
        }
        return littleEndianHex(a0, b0, c0, d0)
    }

    private fun littleEndianHex(vararg words: Int): String {
        val sb = StringBuilder(32)
        for (w in words) {
            for (i in 0 until 4) {
                val byte = (w ushr (8 * i)) and 0xff
                sb.append(HEX[byte ushr 4]).append(HEX[byte and 0x0f])
            }
        }
        return sb.toString()
    }
}
