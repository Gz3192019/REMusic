package com.re.music.data.online

import android.content.Context
import android.util.Base64
import com.re.music.data.lyrics.LyricFormatParser
import com.re.music.data.lyrics.LyricLine
import com.re.music.data.lyrics.LyricsLoader
import com.re.music.data.net.Http
import com.re.music.data.plugin.ScriptEngine
import com.re.music.data.plugin.ScriptPlugin
import com.re.music.data.util.AtomicWrite
import com.re.music.quietly
import java.io.File
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Locale
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * 多平台搜索聚合（D1）。
 *
 * 全部走各源自己的公开搜索接口，不依赖任何 SDK、不需要登录：
 * - 网易云 `music.163.com/api/search/get`
 * - 酷狗 `mobilecdn.kugou.com/api/v3/search/song`
 * - 酷我 `search.kuwo.cn/r.s`
 * - QQ   `u.y.qq.com/cgi-bin/musicu.fcg`（DoSearchForQQMusicDesktop）
 * - 咪咕 `app.c.nf.migu.cn/MIGUM2.0/v1.0/content/search_all.do`
 * - GD 音乐台 `music.gdstudio.org/api.php`（签名聚合，见 [GdMusic]）
 *
 * 这些接口都不是官方开放 API，说改就改，所以每个解析都写得比较宽容：
 * 字段缺失就跳过，不让一首坏数据拖垮整次搜索。
 */
/**
 * QQ cookie 的登录态分期。
 *
 * 界面上一律显示「已登录」，但缺 `qqmusic_key` 时取流会静默失败，
 * 所以必须把「票据齐」「票据可补」「根本补不了」分开，才知道该提示用户做什么。
 */
enum class QqAuthState {
    /** 完全没存 cookie。 */
    NoCookie,

    /** 有 `qqmusic_key`，能取流。 */
    Ready,

    /** 有 cookie 但连 uin 都没有：登录根本没落下来。 */
    NoUin,

    /** 只有 uin，没有 skey/p_skey：扫码链路只落了 QQ 号，必须走网页登录。 */
    NoSkey,

    /** 有 uin + skey，只缺音乐站票据：可以去 y.qq.com 自愈。 */
    NeedRefresh,
}

object OnlineSearch {

    /**
     * 由 UI 层注入：按平台取已保存的 Cookie（见 `AccountStore`）。
     * 默认返回 null，保证没登录时行为和以前一致。
     */
    var cookieProvider: (Source) -> String? = { null }

    /** 脚本源由 UI 层注入（`ScriptStore.enabled()`），沙箱本身不认识存储。 */
    var scriptProvider: () -> List<ScriptPlugin> = { emptyList() }

    /** cookie 被刷新后写回存储（`AccountStore.save`），数据层不直接落盘。 */
    var cookieSink: (Source, String) -> Unit = { _, _ -> }

    /** 上次尝试补 QQ 票据时用的那串 cookie：同一串不重复试，换不了就一直换不了。 */
    @Volatile
    private var qqRefreshTried: String? = null

    // ---------- 在线歌词缓存（v1.0.64） ----------
    // 内存 LRU + filesDir/online_lyric_cache 磁盘缓存；命中过的词条带源信息也统一缓存，
    // 负缓存只在内存里留 10 分钟，避免反复对同一首无歌词曲目跨源搜索。

    private const val LYRIC_CACHE_DIR = "online_lyric_cache"
    private const val LYRIC_MEM_MAX = 120
    private const val LYRIC_CACHE_TTL_MS = 12L * 60L * 60L * 1000L
    private const val LYRIC_NEG_TTL_MS = 10L * 60L * 1000L

    @Volatile
    private var lyricCacheDir: File? = null

    private data class LyricCacheEntry(
        val lines: List<LyricLine>,
        val at: Long,
        val negative: Boolean = false,
    )

    private val lyricMemory = object : LinkedHashMap<String, LyricCacheEntry>(16, 0.75f, true) {}

    /** 由 AppShell 在启动时注入缓存目录；重复调用安全。 */
    fun initLyricsCache(context: Context) {
        if (lyricCacheDir == null) {
            lyricCacheDir = File(context.applicationContext.filesDir, LYRIC_CACHE_DIR)
                .apply { quietly { if (!isDirectory) mkdirs() } }
        }
    }

    private fun lyricKey(song: OnlineSong): String =
        "${song.source.name}:${song.id}:${song.title.lowercase(Locale.ROOT)}:${song.artist.lowercase(Locale.ROOT)}"

    private fun lyricDiskFile(key: String): File? {
        val dir = lyricCacheDir ?: return null
        val hash = MessageDigest.getInstance("SHA-1").digest(key.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }.take(32)
        return File(dir, "$hash.json")
    }

    private fun memoryLyric(key: String, now: Long): List<LyricLine>? = synchronized(lyricMemory) {
        val entry = lyricMemory[key] ?: return@synchronized null
        val ttl = if (entry.negative) LYRIC_NEG_TTL_MS else LYRIC_CACHE_TTL_MS
        if (now - entry.at > ttl) {
            lyricMemory.remove(key)
            null
        } else {
            entry.lines
        }
    }

    private fun putMemoryLyric(key: String, entry: LyricCacheEntry) {
        synchronized(lyricMemory) {
            lyricMemory[key] = entry
            while (lyricMemory.size > LYRIC_MEM_MAX) {
                val oldestKey = lyricMemory.keys.firstOrNull() ?: break
                lyricMemory.remove(oldestKey)
            }
        }
    }

    private fun readDiskLyric(key: String, now: Long): List<LyricLine>? {
        val file = lyricDiskFile(key) ?: return null
        if (!file.isFile) return null
        return runCatching {
            val root = JSONObject(file.readText())
            val at = root.optLong("at", 0L)
            if (at <= 0L || now - at > LYRIC_CACHE_TTL_MS) {
                quietly { file.delete() }
                return@runCatching null
            }
            val arr = root.optJSONArray("lines") ?: return@runCatching null
            val lines = buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(LocalMatcher.lyricLineFromCache(o))
                }
            }
            lines.takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    private fun writeDiskLyric(key: String, lines: List<LyricLine>, now: Long) {
        val file = lyricDiskFile(key) ?: return
        quietly {
            val arr = JSONArray()
            lines.forEach { arr.put(LocalMatcher.lyricLineToCache(it)) }
            val root = JSONObject().put("at", now).put("lines", arr)
            AtomicWrite.text(file, root.toString())
            // 简单上限：超过 400 个歌词文件时删掉最旧的一批，避免无限增长
            val dir = file.parentFile
            val files = dir?.listFiles()?.sortedBy { it.lastModified() }.orEmpty()
            if (files.size > 400) files.take(files.size - 400).forEach { it.delete() }
        }
    }

    private fun cacheOwnLyrics(key: String, lines: List<LyricLine>, now: Long) {
        putMemoryLyric(key, LyricCacheEntry(lines, now, negative = false))
        writeDiskLyric(key, lines, now)
    }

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
    const val DESKTOP_UA = Http.UA_DESKTOP

    /** 咪咕的取流与搜索都只认移动端 UA，换成桌面 UA 会回 860002。 */
    private const val MIGU_UA =
        "Mozilla/5.0 (iPhone; CPU iPhone OS 16_6 like Mac OS X) AppleWebKit/605.1.15 " +
            "(KHTML, like Gecko) Version/16.6 Mobile/15E148 Safari/604.1"

    /** 酷狗的手机端接口与歌词接口都认这个 UA。 */
    private const val KUGOU_UA = "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36"

    /** QQ cookie 里的 uin（`uin=o0123456` / `p_uin=o0123456`），每次请求都要取，编译一次即可。 */
    private val QQ_UIN = Regex("""(?:^|;\s*)(?:p_)?uin=o?0*(\d+)""")

    /** 酷狗设备侧随机 id（`kg_mid`），网页版取流带上它更贴近前端行为。 */
    private val KUGOU_MID = Regex("""(?:^|;\s*)kg_mid=([^;]+)""")

    /**
     * QQ 音乐的身份票据 `qqmusic_key`（旧名 `qm_keyst`）。
     *
     * vkey 接口把它当 `comm.authst` 传，才算「这是登录态」。
     * 只带 Cookie 头、不带 authst 时，会员曲的 purl 依旧为空——这就是「登录了还是播不了」的主因。
     */
    private val QQ_AUTHST = Regex("""(?:^|;\s*)(?:qm_keyst|qqmusic_key)=([^;]+)""")

    /**
     * 取 QQ 的 `media_mid`：新版接口在 `file.media_mid`，老接口在 `strMediaMid` / `media_mid`，
     * 都没有就退回 songmid（虽然拿不到高清，但至少请求能发出去）。
     */
    internal fun qqMediaMidOf(song: JSONObject, mid: String): String =
        song.optJSONObject("file")?.optString("media_mid").orEmpty()
            .ifBlank { song.optString("strMediaMid") }
            .ifBlank { song.optString("media_mid") }
            .ifBlank { mid }

    suspend fun searchAll(keyword: String, limitPerSource: Int = 12): List<OnlineSong> =
        withContext(Dispatchers.IO) {
            // 熔断中的源直接跳过：废接口每次都要等满超时，既不贡献结果又拖慢「全部」搜索。
            searchUsable(
                keyword = keyword,
                limitPerSource = limitPerSource,
                // v1.0.63：GD 聚合源已经覆盖 JOOX/TIDAL/网易云，7 个 GD 独立子源只用于
                // 「只搜单个子源」的场景；全部搜索里再打一遍只会重复请求并触发 GD 429。
                sources = searchAllSources(),
                fetch = { source, kw, limit -> search(source, kw, limit) },
            )
        }

    /** 「全部在线」实际要问的源：健康检查通过，且排除 GD 独立子源（保留 GD 聚合与脚本源）。 */
    internal fun searchAllSources(): List<Source> =
        SourceHealth.usable(Source.all).filter { it.gdRoot == null }

    /**
     * 并行搜索多个源，按 [sources] 的原顺序归并后再统一 [rank]。
     *
     * 串行 `flatMap` 时耗时为各源之和（单源 HTTP 超时 10s，最坏要等几十秒）；
     * 并行后降到最慢的那一路，且单源异常只丢它自己。结果顺序仍按传入源顺序拼，
     * 不随完成先后抖动，保证 `rank` 的稳定排序口径与以前一致。
     *
     * 抽成带 [fetch] 的函数是为了单测能注入假源，确定性验证并发、顺序与异常隔离。
     */
    internal suspend fun searchUsable(
        keyword: String,
        limitPerSource: Int,
        sources: List<Source>,
        fetch: suspend (Source, String, Int) -> List<OnlineSong>,
    ): List<OnlineSong> = coroutineScope {
        if (sources.isEmpty() || keyword.isBlank()) return@coroutineScope emptyList()
        val merged = sources.map { source ->
            async {
                runCatching { fetch(source, keyword, limitPerSource) }.getOrElse { t ->
                    // 协程取消不能被当成「这个源没结果」吞掉
                    if (t is CancellationException) throw t
                    emptyList()
                }
            }
        }.awaitAll().flatten()
        // 各源自己排过一次，这里再按跨源相关度归并一次：
        // 否则「全部」会把某个源整块不合规的结果顶在最前面（实测网易云 12 条全是综艺合唱）。
        rank(merged, keyword)
    }

    suspend fun search(source: Source, keyword: String, limit: Int = 15): List<OnlineSong> =
        withContext(Dispatchers.IO) {
            if (keyword.isBlank()) return@withContext emptyList()
            val q = URLEncoder.encode(keyword, "UTF-8")
            val raw = when (source) {
                Source.NETEASE -> netease(keyword, q, limit)
                Source.KUGOU -> kugou(q, limit)
                Source.KUWO -> kuwo(q, limit)
                Source.QQ -> qq(keyword, limit)
                Source.MIGU -> migu(q, limit)
                Source.GD -> GdMusic.search(keyword, limit)
                Source.GD_JOOX, Source.GD_TIDAL, Source.GD_NETEASE, Source.GD_KUWO,
                Source.GD_EMBEAT, Source.GD_APPLE, Source.GD_BILIBILI ->
                    GdMusic.searchSingle(source, keyword, limit)
                Source.PLUGIN -> fromPlugins(keyword, limit)
            }
            // 网易云会多取几倍再重排，这里必须截回 limit，否则单源结果会翻好几倍
            val ranked = rank(raw, keyword).take(limit)
            // 封面只为最终展示的这几条查：多取的 90 多条不展示，不值得再发一次批量请求
            if (source == Source.NETEASE) withNeteaseCover(ranked) else ranked
        }

    /**
     * 按「和查询词的关系」重新排一次，不删任何结果。
     *
     * 各平台默认给的是「综合相关度」：搜歌手名时会把综艺 Live、合唱、翻唱、甚至同名词条混在前排
     * （实测网易云搜「周杰伦」前 12 条全是《中国新歌声》的现场片段，歌手栏里确实有他，
     * 但用户点开听一秒就知道「这不是周杰伦的歌」）。这里做的是把它们按相关度分层：
     * 歌手栏就是这个人 → 歌手栏里有这个人 → 标题里有 → 专辑里有 → 都没有的沉到最后。
     * `sortedByDescending` 是稳定排序，同分层内保持平台原序，用户往下翻仍能看到全部结果。
     */
    internal fun rank(songs: List<OnlineSong>, keyword: String): List<OnlineSong> {
        val q = keyword.trim().lowercase()
        if (q.isEmpty() || songs.size < 2) return songs
        fun score(s: OnlineSong): Int {
            val artist = s.artist.lowercase()
            val title = s.title.lowercase()
            val base = when {
                artist == q -> 100
                artist.split('/', '&', ',', '、', ' ').any { it.trim() == q } -> 90
                artist.contains(q) -> 60
                title == q -> 50
                title.contains(q) -> 30
                s.album.lowercase().contains(q) -> 10
                else -> 0
            }
            return base - noisePenalty(title, q)
        }
        return songs.sortedByDescending { score(it) }
    }

    /**
     * 翻唱 / 伴奏 / 现场 / Remix / 营销前缀降权（v1.0.63）。
     *
     * 只在查询词本身不含该标记时扣分：用户搜「晴天 伴奏」时伴奏版不该被埋，
     * 搜「晴天 周杰伦」时 `晴天 (原唱 周杰伦)` 这种翻唱标题才会沉到原版后面。
     * 只扣分不删除，同分层内 `sortedByDescending` 保持平台原序稳定。
     */
    private fun noisePenalty(title: String, query: String): Int {
        val t = title.trim()
        if (t.isEmpty()) return 0
        var penalty = 0
        if (t.startsWith("【") || t.startsWith("[")) penalty += 10
        for (marker in TITLE_NOISE_MARKERS) {
            if (marker in t && marker !in query) {
                penalty += 35
                break
            }
        }
        return penalty
    }

    private val TITLE_NOISE_MARKERS = listOf(
        "翻唱", "原唱", "cover", "伴奏", "钢琴版", "纯音乐", "live", "现场",
        "remix", "dj", "女声版", "男声版", "改编", "片段", "铃声",
    )

    /** 跑所有启用的脚本源，单个脚本炸了只丢它自己；并行跑、按启用顺序合并。 */
    private suspend fun fromPlugins(keyword: String, limit: Int): List<OnlineSong> = coroutineScope {
        scriptProvider().map { plugin ->
            async {
                runCatching { ScriptEngine.search(plugin, keyword, limit) }.getOrElse { t ->
                    if (t is CancellationException) throw t
                    emptyList()
                }
            }
        }.awaitAll().flatten()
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
     * 各源行为逐条写清楚，因为这里最容易「静默失败」：
     * - 网易云：`api/song/enhance/player/url/v1`（带 Cookie，登录后能拿到 VIP 曲），
     *   老接口 `song/media/outer/url` 已全面 302 到 `/404`，不能再用了；
     * - 酷我：车机 `mobi.s` 匿名 320k 优先，`anti.s`（128k）兜底；
     * - 酷狗 / 咪咕：失败会抛带原因的异常（付费 / 版权）；
     * - QQ：未登录时 vkey 为空，只能回 null。
     */
    suspend fun resolvePlayUrl(song: OnlineSong): String? = resolve(song).url

    /** 一次取流尝试：成功给 url，失败给一句可以直接展示给用户的原因。 */
    data class Attempt(
        val url: String?,
        val reason: String = "",
        /**
         * 失败是否属于**业务性拒绝**：平台明确答复这首歌不可播（VIP / 付费 / 版权 / 下架 / 未登录）。
         * 为 true 时说明源本身是通的，不能据此判源故障；为 false 则是请求/解析层异常或
         * 接口回了空地址却没给解释（取流链可能断了）。
         */
        val business: Boolean = false,
        /** 失败是否由超时引起；超时不重试，直接交给下一层。 */
        val timedOut: Boolean = false,
        /** 接口正常应答但没给地址（没有可用源），与接口报错分开。 */
        val empty: Boolean = false,
    )

    /**
     * 平台明确拒绝取流时抛的异常（带可读原因）。
     *
     * 与请求/解析层异常分开：`attemptOrReason` 只把非本类型的异常计为硬失败，
     * 避免「连续放了几首 VIP 曲」被误判成源坏了。
     */
    internal class BusinessReject(message: String) : IllegalStateException(message)

    /**
     * 把取流块抛出的异常归类成 [Attempt]：业务拒绝只记原因、不熔断；
     * 其它异常（超时 / 连接失败 / 解析崩）才计入 [SourceHealth.recordHardFail]。
     */
    internal fun attemptFromFailure(source: Source, defaultReason: String, t: Throwable): Attempt {
        val msg = t.message?.ifBlank { defaultReason } ?: defaultReason
        return if (t is BusinessReject) {
            Attempt(null, msg, business = true, empty = true)
        } else {
            SourceHealth.recordHardFail(source, msg)
            Attempt(null, msg, business = false, timedOut = looksLikeTimeout(t))
        }
    }

    suspend fun resolve(song: OnlineSong): Attempt = withContext(Dispatchers.IO) {
        val attempt = when (song.source) {
            Source.NETEASE -> neteaseAttempt(song)
            Source.KUWO -> attemptOrReason(song.source, "酷我：接口没返回地址（这首可能已下架）") { kuwoPlayUrl(song) }
            Source.QQ -> qqAttempt(song)
            Source.KUGOU -> attemptOrReason(song.source, "酷狗：没有返回播放地址") { kugouPlayUrl(song) }
            Source.MIGU -> attemptOrReason(song.source, "咪咕：这首没有免费播放地址（VIP/版权限制）") { miguPlayUrl(song) }
            Source.GD, Source.GD_JOOX, Source.GD_TIDAL, Source.GD_NETEASE, Source.GD_KUWO,
            Source.GD_EMBEAT, Source.GD_APPLE, Source.GD_BILIBILI ->
                attemptOrReason(song.source, "${song.source.label}：没有返回播放地址") { GdMusic.playUrl(song) }
            Source.PLUGIN -> attemptOrReason(song.source, "脚本源：脚本没给直链（可能只做了搜索）") {
                val plugin = scriptProvider().firstOrNull { it.id == song.extra } ?: return@attemptOrReason null
                ScriptEngine.resolveUrl(plugin, song.toScriptJson())
            }
        }
        // 健康度埋点：只有「拿到直链」才算这个源真的活着。业务性失败（VIP / 下架 / 版权）
        // 只记原因，不熔断——那是这首歌的问题，不是源废了。硬失败在 attemptOrReason 里单独记。
        if (!attempt.url.isNullOrBlank()) {
            SourceHealth.recordSuccess(song.source)
        } else if (attempt.reason.isNotBlank()) {
            SourceHealth.recordBusinessReason(song.source, attempt.reason)
        }
        attempt
    }

    private inline fun attemptOrReason(
        source: Source,
        defaultReason: String,
        block: () -> String?,
    ): Attempt =
        runCatching { block() }.fold(
            onSuccess = { url -> if (url.isNullOrBlank()) Attempt(null, defaultReason, empty = true) else Attempt(url) },
            onFailure = { t ->
                // 请求层真异常（超时 / 连接失败 / JSON 解析崩）才计入熔断，业务拒绝不计。
                attemptFromFailure(source, defaultReason, t)
            },
        )

    /**
     * 网易云取流（v0.15.50 重做）。
     *
     * 之前用的是 `music.163.com/song/media/outer/url?id=xx.mp3`，实测已经全部
     * 302 到 `music.163.com/404`（三首不同年代的歌都一样），也就是说网易云的歌一首也播不了。
     * 换成官方网页播放器自己用的 `enhance/player/url/v1`：带 Cookie 时登录用户能拿 VIP 曲，
     * 不带 Cookie 时免费曲（fee=8）也有 128k 直链。
     */
    private fun neteaseAttempt(song: OnlineSong): Attempt {
        val cookie = cookieOf(Source.NETEASE)
        val signed = neteaseTry(song, cookie)
        if (signed.url != null) return signed
        // 账号 Cookie 过期/换设备后，网易云会把请求当「登录态异常」统一拒掉——
        // 连 fee=8 的免费曲都不给地址，表现就是整张歌单一首也播不了。
        // 再匿名打一次：免费曲能出 128k，VIP 曲仍然空，原因沿用带 Cookie 那次。
        if (!cookie.isNullOrBlank()) {
            val anonymous = neteaseTry(song, null)
            if (anonymous.url != null) return anonymous
        }
        return signed
    }

    /** 带/不带账号 Cookie 各试一遍 exhigh → standard。 */
    private fun neteaseTry(song: OnlineSong, cookie: String?): Attempt {
        val headers = mutableMapOf("Referer" to "https://music.163.com/")
        if (!cookie.isNullOrBlank()) headers["Cookie"] = cookie
        var lastCode = 0
        var lastFee = -1
        var answered = false
        var timedOut = false
        // exhigh 拿 320k，退回 standard 拿 128k：有些老歌只有低码率版本
        for (level in listOf("exhigh", "standard")) {
            val result = runCatching {
                httpGet(
                    "https://music.163.com/api/song/enhance/player/url/v1" +
                        "?ids=%5B${song.id}%5D&level=$level&encodeType=mp3",
                    headers,
                )
            }
            val raw = result.getOrNull()
            if (raw == null) {
                if (looksLikeTimeout(result.exceptionOrNull())) timedOut = true
                continue
            }
            val data = runCatching { JSONObject(raw).optJSONArray("data")?.optJSONObject(0) }
                .getOrNull() ?: continue
            answered = true
            lastCode = data.optInt("code")
            lastFee = data.optInt("fee", -1)
            val url = data.optString("url")
            if (url.isNotBlank()) return Attempt(url)
        }
        if (!answered) {
            // 两次请求都没拿到可解析的 data：属于请求/解析层故障，不能当作品业务拒绝
            return Attempt(
                null,
                "网易云：取流请求失败或响应无法解析",
                business = false,
                timedOut = timedOut,
            )
        }
        val reason = when {
            lastCode == -110 && lastFee == 1 ->
                "网易云：这是 VIP 曲目，登录账号后才能取到地址"
            lastCode == 404 || lastFee == 0 && lastCode != 200 ->
                "网易云：这首已下架或没有版权"
            lastCode == -110 ->
                "网易云：接口拒绝了取流（可能需要登录）"
            else -> "网易云：接口没返回播放地址"
        }
        return Attempt(null, reason, business = true, empty = true)
    }

    /**
     * 在线歌词（v1.0.64：跨源兜底 + 内存/磁盘缓存）。
     *
     * 先按当前源取词；取不到非空歌词时，按「歌名 + 歌手 + 时长」到其它源匹配候选并取词
     * （优先级：网易云 → QQ → 酷狗 → 酷我 → 咪咕 → GD 音乐台）。
     * 之前「QQ 与酷我拿不到公开歌词」的注释已过时——两者现在都有公开歌词接口。
     */
    suspend fun lyrics(song: OnlineSong, force: Boolean = false): List<LyricLine> = withContext(Dispatchers.IO) {
        val key = lyricKey(song)
        val now = System.currentTimeMillis()
        if (force) clearLyrics(song)
        if (!force) {
            memoryLyric(key, now)?.let { return@withContext it }
            readDiskLyric(key, now)?.let {
                putMemoryLyric(key, LyricCacheEntry(it, now, negative = false))
                return@withContext it
            }
        }
        val own = runCatching { lyricsFromSource(song) }.getOrDefault(emptyList())
        if (own.isNotEmpty()) {
            cacheOwnLyrics(key, own, now)
            return@withContext own
        }
        val fallback = runCatching { lyricsFromOtherSource(song) }.getOrDefault(emptyList())
        if (fallback.isNotEmpty()) {
            cacheOwnLyrics(key, fallback, now)
        } else {
            putMemoryLyric(key, LyricCacheEntry(emptyList(), now, negative = true))
        }
        fallback
    }

    /** 清掉一首歌的在线歌词缓存（内存 + 磁盘），用于「重新获取歌词」。 */
    fun clearLyrics(song: OnlineSong) {
        val key = lyricKey(song)
        synchronized(lyricMemory) { lyricMemory.remove(key) }
        quietly { lyricDiskFile(key)?.delete() }
    }

    /**
     * 按指定平台搜歌并取词（v1.0.80「歌词换源」）。
     *
     * 用标题 + 歌手去该平台搜索，按标题匹配 + 歌手/时长打分挑前 3 个候选，
     * 返回第一份非空歌词；不写在线歌词缓存，由调用方决定是否采用。
     */
    suspend fun lyricsBySource(
        title: String,
        artist: String,
        durationMs: Long,
        source: Source,
    ): List<LyricLine> = withContext(Dispatchers.IO) {
        if (title.isBlank()) return@withContext emptyList()
        val artistKnown = artist.isNotBlank() && artist !in UNKNOWN_ARTISTS
        val keyword = if (artistKnown) "$title $artist" else title
        val candidates = runCatching { search(source, keyword, limit = 6) }.getOrDefault(emptyList())
        val origin = OnlineSong(
            source = source,
            id = "",
            title = title,
            artist = artist,
            album = "",
            durationMs = durationMs,
        )
        val matched = candidates
            .filter { it.title.isNotBlank() && lyricTitleMatch(title, it.title) }
            .map { it to lyricCandidateScore(origin, it) }
            .sortedByDescending { it.second }
            .take(3)
        for ((candidate, _) in matched) {
            val lines = runCatching { lyricsFromSource(candidate) }.getOrDefault(emptyList())
            if (lines.isNotEmpty()) return@withContext lines
        }
        emptyList()
    }

    /** 只按歌曲当前所属源取词（不递归、不缓存）。 */
    private fun lyricsFromSource(song: OnlineSong): List<LyricLine> = when (song.source) {
        Source.NETEASE -> neteaseLyrics(song.id)
        Source.KUGOU -> kugouLyrics(song)
        Source.MIGU -> miguLyrics(song)
        Source.KUWO -> kuwoLyrics(song.id)
        Source.QQ -> qqLyrics(song.id)
        Source.GD, Source.GD_JOOX, Source.GD_TIDAL, Source.GD_NETEASE, Source.GD_KUWO,
        Source.GD_EMBEAT, Source.GD_APPLE, Source.GD_BILIBILI -> GdMusic.lyrics(song)
        else -> emptyList()
    }

    /**
     * 当前源没词时的跨源兜底：按顺序搜索其它平台，选出标题/歌手/时长都对得上的候选，
     * 取到第一份非空歌词就返回。每个源最多验证 2 个候选，避免失败时拖得过久。
     */
    private suspend fun lyricsFromOtherSource(song: OnlineSong): List<LyricLine> {
        val order = listOf(
            Source.NETEASE,
            Source.QQ,
            Source.KUGOU,
            Source.KUWO,
            Source.MIGU,
            Source.GD,
        )
        val artistKnown = song.artist.isNotBlank() && song.artist !in UNKNOWN_ARTISTS
        val keyword = if (artistKnown) "${song.title} ${song.artist}" else song.title
        for (source in order) {
            if (source == song.source) continue
            val candidates = runCatching { search(source, keyword, limit = 6) }.getOrDefault(emptyList())
            val matched = candidates
                .filter { candidate ->
                    candidate.title.isNotBlank() && lyricTitleMatch(song.title, candidate.title)
                }
                .map { it to lyricCandidateScore(song, it) }
                .sortedByDescending { it.second }
                .take(2)
            for ((candidate, _) in matched) {
                if (candidate.source == song.source && candidate.id == song.id) continue
                val lines = runCatching { lyricsFromSource(candidate) }.getOrDefault(emptyList())
                if (lines.isNotEmpty()) return lines
            }
        }
        return emptyList()
    }

    internal fun lyricTitleMatch(a: String, b: String): Boolean {
        val x = lyricNormalize(a)
        val y = lyricNormalize(b)
        if (x.isEmpty() || y.isEmpty()) return false
        return x == y || x.contains(y) || y.contains(x)
    }

    internal fun lyricCandidateScore(origin: OnlineSong, candidate: OnlineSong): Int {
        var score = 0
        if (lyricNormalize(origin.title) == lyricNormalize(candidate.title)) score += 60
        else score += 30
        val originArtist = lyricNormalize(origin.artist)
        val candidateArtist = lyricNormalize(candidate.artist)
        if (originArtist.isNotEmpty() && candidateArtist.isNotEmpty()) {
            if (originArtist == candidateArtist) score += 30
            else if (originArtist.contains(candidateArtist) || candidateArtist.contains(originArtist)) score += 20
        }
        if (origin.durationMs > 0 && candidate.durationMs > 0) {
            val diff = kotlin.math.abs(origin.durationMs - candidate.durationMs)
            score += if (diff <= 5_000L) 20 else if (diff <= 20_000L) 10 else if (diff > 45_000L) -30 else 0
        }
        return score
    }

    internal fun lyricNormalize(raw: String): String = raw.lowercase(Locale.ROOT)
        .replace(Regex("""[（(\[【][^）)\]】]*[）)\]】]"""), "")
        .replace(Regex("""[\s\-_·'’"",.!！，。:：;；/\\&+]"""), "")

    private val UNKNOWN_ARTISTS = setOf("未知", "未知歌手", "未知艺术家", "<unknown>")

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
     * 再用 `lyrics.kugou.com/download` 取回 base64 内容。
     * 两个接口都要求带 `hash` 与 `duration`（秒），不带就匹配不到同一首。
     *
     * v1.0.94：优先请求 `fmt=krc`（逐字歌词，本地 XOR+zlib 解密），解析为空或解密失败
     * 自动回退 `fmt=lrc` 普通行歌词，保证取词成功率不退步。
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

        val krcLines = runCatching { downloadKugouLyricContent(id, accessKey, "krc", headers) }
            .getOrNull()
            ?.let { LyricFormatParser.decodeKrcBase64(it) }
            ?.let { runCatching { LyricsLoader.parseText(it) }.getOrDefault(emptyList()) }
            .orEmpty()
        if (krcLines.isNotEmpty()) return krcLines

        val lrcPayload = runCatching { downloadKugouLyricContent(id, accessKey, "lrc", headers) }
            .getOrNull()
            .orEmpty()
        if (lrcPayload.isBlank()) return emptyList()
        val text = String(Base64.decode(lrcPayload, Base64.DEFAULT), Charsets.UTF_8)
        return LyricsLoader.parseText(text)
    }

    private fun downloadKugouLyricContent(
        id: String,
        accessKey: String,
        fmt: String,
        headers: Map<String, String>,
    ): String = JSONObject(
        httpGet(
            "https://lyrics.kugou.com/download?ver=1&client=pc" +
                "&id=$id&accesskey=$accessKey&fmt=$fmt&charset=utf8",
            headers = headers,
        ),
    ).optString("content")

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
        // 有登录态就先问网页版权益接口：它按账号的 VIP 状态判权，能出付费曲的地址。
        // 匿名访问这条接口一律回 30020（连免费曲都不给），所以没 cookie 时不必浪费一次请求。
        val cookie = cookieOf(Source.KUGOU)
        val web = if (!cookie.isNullOrBlank()) {
            runCatching { kugouWebPlayUrl(song, cookie) }
        } else {
            null
        }
        web?.getOrNull()?.let { return it }
        val webHint = web?.exceptionOrNull()?.message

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
            val error = json.optString("error")
            val reason = error.ifBlank { "没有返回播放地址" }
            // 权益接口明确回过 30020（未登录 / 无 VIP 权益），说明不是版权缺失而是会员不在有效期
            val suffix = if (webHint != null && webHint.contains("30020")) {
                "；已带上账号凭证仍被拒，会员可能已过期"
            } else {
                ""
            }
            val message = "酷狗：$reason$suffix"
            // 服务端给了业务原因（需要付费 / 版权 / 会员过期）→ 业务拒绝；
            // 连 error 字段都没有说明接口形态可能变了，按请求层故障算。
            if (error.isNotBlank()) throw BusinessReject(message) else throw IllegalStateException(message)
        }
        return url.replaceFirst("http://", "https://")
    }

    /**
     * 酷狗网页版取流（带登录态）：`wwwapi.kugou.com/yy/index.php?r=play/getdata`。
     *
     * 和上面那条免登录接口的区别就在判权方式：
     * - 免登录接口只看曲目本身是否免费，VIP 曲永远回「需要付费」；
     * - 这条接口看**请求带的 cookie 属于哪个账号**，账号在有效期内是酷狗 VIP 就给地址。
     *
     * 所以它只适合在用户已经登录（cookie 里有 `KuGoo`）时调用。`mid` 是设备侧随机 id，
     * 用来对齐前端行为，缺了也能通，但从 cookie 里取到就带上。
     */
    private fun kugouWebPlayUrl(song: OnlineSong, cookie: String): String {
        val mid = KUGOU_MID.find(cookie)?.groupValues?.get(1).orEmpty()
        val query = buildString {
            append("https://wwwapi.kugou.com/yy/index.php?r=play/getdata")
            append("&hash=").append(song.id)
            if (song.extra.isNotBlank()) append("&album_id=").append(song.extra)
            if (mid.isNotBlank()) append("&mid=").append(mid)
            append("&platid=4&_=").append(System.currentTimeMillis())
        }
        val raw = httpGet(
            query,
            headers = mapOf(
                "Cookie" to cookie,
                "Referer" to "https://www.kugou.com/",
            ),
        )
        val root = JSONObject(raw)
        val url = root.optJSONObject("data")?.optString("play_url").orEmpty()
        if (url.isBlank()) {
            // 30020 = 服务端判「这个请求没有可用权益」：要么没登录，要么会员不在有效期。
            // 带上 err_code 一起抛，上层据此决定要不要提示会员过期。
            val code = root.optInt("err_code", 0)
            throw IllegalStateException("酷狗权益接口没给地址（err_code=$code）")
        }
        return url.replaceFirst("http://", "https://")
    }

    /**
     * 酷狗凭证三态。
     *
     * `Ready` 只代表「cookie 里有酷狗账号令牌」，不代表会员一定在有效期内——
     * 会员时长是服务端状态，App 侧看不到，只能等取流时由平台回答。
     */
    enum class KugouAuthState { NoCookie, NoToken, Ready }

    fun kugouDiagnostic(cookie: String?): KugouAuthState = when {
        cookie.isNullOrBlank() -> KugouAuthState.NoCookie
        cookie.contains("KuGoo=") -> KugouAuthState.Ready
        else -> KugouAuthState.NoToken
    }

    /**
     * 酷狗账号 VIP 权益自检结果。
     *
     * 和 [KugouAuthState] 的区别：那个只看 cookie 里有没有令牌（本地可读）；
     * 这个真的向酷狗服务端查询「这个账号此刻能不能播 VIP 曲」——会员时长是服务端状态，
     * 本地只能靠一次真实取流去问，App 不伪造、不参与发券。
     */
    enum class KugouVipState {
        /** 没登录酷狗。 */
        NoCookie,
        /** 存了 cookie 但没有账号令牌（KuGoo）。 */
        NoToken,
        /** 权益生效：探针 VIP 曲能取到播放地址。 */
        Active,
        /** 账号能识别，但探针曲取不到地址——VIP 不在有效期。 */
        Inactive,
        /** 网络 / 接口异常，无法判定（和「没 VIP」要分开，别冤枉账号）。 */
        Unknown,
    }

    data class KugouVipStatus(val state: KugouVipState, val detail: String = "")

    /**
     * 探针曲：周杰伦《稻香》。
     *
     * 2026-11-23 实测：匿名访问 getSongInfo 回「需要付费」且 url 为空，是一首确定的 VIP 曲。
     * 带登录 cookie 调 getdata 若返回 play_url，就说明该账号此刻真有 VIP 权益——
     * 这是向酷狗服务端如实查询判权，全程不涉及广告回调 / 发券 / 设备指纹。
     */
    private val KUGOU_VIP_PROBE = OnlineSong(
        source = Source.KUGOU,
        id = "8909e1809908cd8e3bf6cf85d98b93f0",
        title = "稻香",
        artist = "周杰伦",
        album = "",
        durationMs = 0,
        extra = "960399",
    )

    /**
     * 主动查询当前酷狗账号的 VIP 权益是否生效。
     *
     * 复用取流用的 [kugouWebPlayUrl]：同一条 getdata 接口、同一首探针曲，
     * 能出地址即 [KugouVipState.Active]，回 30020 或「需要付费」即 [KugouVipState.Inactive]。
     * 必须在 IO 线程调用（内部走 HttpURLConnection）。
     */
    suspend fun kugouVipStatus(): KugouVipStatus = withContext(Dispatchers.IO) {
        val cookie = cookieOf(Source.KUGOU)
            ?: return@withContext KugouVipStatus(KugouVipState.NoCookie)
        if (!cookie.contains("KuGoo=")) {
            return@withContext KugouVipStatus(KugouVipState.NoToken)
        }
        val result = runCatching { kugouWebPlayUrl(KUGOU_VIP_PROBE, cookie) }
        val url = result.getOrNull()
        if (!url.isNullOrBlank()) {
            return@withContext KugouVipStatus(KugouVipState.Active, "探针曲可播，账号 VIP 权益生效")
        }
        val err = result.exceptionOrNull()?.message.orEmpty()
        // 30020 / 需要付费 = 服务端明确判「无权益」；HTTP / 超时 / 解析失败 = 查询本身没成功。
        val noRight = err.contains("30020") || err.contains("需要付费") || err.contains("err_code")
        if (noRight) {
            KugouVipStatus(KugouVipState.Inactive, "酷狗服务端未放行 VIP 曲，会员可能未领取或已过期")
        } else {
            KugouVipStatus(KugouVipState.Unknown, "查询失败：$err")
        }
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
        if (url.isBlank()) throw BusinessReject("咪咕：这首没有免费播放地址（VIP/版权限制）")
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
     * QQ 取流（v0.15.52 重做）。
     *
     * 旧实现只有一条老路（`music.vkey.GetVkey / UrlGetVkey`，只传 songmid），
     * 实测**登录之后 purl 仍然经常为空**，而且失败一律报「需要登录」——
     * 用户明明刚登完还被叫去登录，问题就被藏住了。
     *
     * 现在两条协议都试，并把「为什么拿不到」说清楚：
     * 1. `vkey.GetVkeyServer / CgiGetVkey`——y.qq.com 网页播放器自己走的那条，
     *    `comm` 里带 `authst`（cookie 的 `qqmusic_key`），`param` 里给 `filename`
     *    （`M500{media_mid}{media_mid}.mp3`）时才可能拿到 320k / 会员曲；
     * 2. `music.vkey.GetVkey / UrlGetVkey`——老路，免费曲偶尔还能过。
     *
     * `media_mid` 必须在搜索/歌单阶段一起带下来（见 [OnlineSong.mediaMid]），
     * 只拿 songmid 去拼 filename 在部分曲目上永远返回空。
     */
    private class QqVkeyFailure(
        val code: Int,
        val retcode: Int,
        val detail: String,
    ) : Exception(detail)

    private fun qqAttempt(song: OnlineSong): Attempt {
        val cookie = qqCookie()
        val uin = qqUin(cookie)
        val authst = qqAuthst(cookie)
        val loggedIn = !cookie.isNullOrBlank() && uin != "0"
        val mediaMid = song.mediaMid.ifBlank { song.id }

        // 有没有拿到一次「正常响应」（不管有没有地址）与最后一次技术异常分开记：
        // 三条协议全抛请求/解析异常 = 取流链路故障，不能笼统说成「没权限」。
        var answered = false
        var technical: String? = null
        var timedOut = false
        var lastFailure: QqVkeyFailure? = null
        var fatal = false

        // 按码率档位尝试（默认 → 128k → 320k）；首包已明确报未登录/无权限/协议错就短路，
        // 不再把同一个错误按 3 个 filename + 旧接口串行打完。
        for (filename in qqFilenameLadder(mediaMid)) {
            val result = runCatching { qqVkeyServer(song.id, filename, uin, authst) }
            val url = result.getOrNull()
            if (!url.isNullOrBlank()) return Attempt(url)
            val err = result.exceptionOrNull()
            when {
                err == null -> answered = true
                err is QqVkeyFailure -> {
                    answered = true
                    lastFailure = err
                    fatal = true
                    break
                }
                else -> {
                    if (err is kotlinx.coroutines.CancellationException) throw err
                    technical = err.message?.ifBlank { null } ?: err.javaClass.simpleName
                    if (looksLikeTimeout(err)) timedOut = true
                }
            }
        }
        if (!fatal) {
            runCatching { qqUrlGetVkey(song.id, uin, authst) }.let { result ->
                val url = result.getOrNull()
                if (!url.isNullOrBlank()) return Attempt(url)
                val err = result.exceptionOrNull()
                when {
                    err == null -> answered = true
                    err is QqVkeyFailure -> {
                        answered = true
                        lastFailure = err
                    }
                    else -> {
                        if (err is kotlinx.coroutines.CancellationException) throw err
                        technical = err.message?.ifBlank { null } ?: err.javaClass.simpleName
                        if (looksLikeTimeout(err)) timedOut = true
                    }
                }
            }
        }
        if (!answered) {
            return Attempt(
                null,
                "QQ 音乐：取流请求失败${technical?.let { "（$it）" }.orEmpty()}",
                business = false,
                timedOut = timedOut,
            )
        }

        val reason = when {
            !loggedIn -> "QQ 音乐：这首需要登录账号才拿得到播放地址"
            authst.isBlank() ->
                "QQ 音乐：Cookie 里没有 qqmusic_key，会员曲取不到流，建议重新登录（从 y.qq.com 抓整串）"
            lastFailure != null ->
                "QQ 音乐：${lastFailure.detail.ifBlank { "接口拒绝（code=${lastFailure.code}/retcode=${lastFailure.retcode}）" }}"
            else -> "QQ 音乐：当前账号没有这首的播放权限（会员 / 付费曲）"
        }
        return Attempt(null, reason, business = true, empty = true)
    }

    private fun parseQqVkeyResponse(raw: String, key: String): String? {
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val node = root.optJSONObject(key) ?: root.optJSONObject("req_0") ?: root.optJSONObject("req")
        val data = node?.optJSONObject("data")
        val url = qqPickUrl(root, key)
        if (!url.isNullOrBlank()) return url
        val code = node?.optInt("code", 0) ?: 0
        val retcode = data?.optInt("retcode", 0) ?: 0
        if (code != 0 || retcode != 0) {
            val msg = node?.optString("msg").orEmpty().ifBlank { data?.optString("msg").orEmpty() }
            val detail = when {
                msg.isNotBlank() -> msg.take(80)
                code == 104003 || retcode == 104003 -> "登录票据无效或缺失，请重新登录 QQ 音乐"
                else -> "接口返回错误（code=$code/retcode=$retcode）"
            }
            throw QqVkeyFailure(code, retcode, detail)
        }
        return null
    }

    /** 网页版协议：`vkey.GetVkeyServer / CgiGetVkey`，`filename` 为空表示让服务端按默认码率挑。 */
    private fun qqVkeyServer(mid: String, filename: String, uin: String, authst: String): String? {
        val comm = JSONObject().apply {
            put("uin", uin)
            put("format", "json")
            put("ct", 24)
            put("cv", 0)
            if (authst.isNotBlank()) put("authst", authst)
        }
        val param = JSONObject().apply {
            put("guid", "10000")
            put("songmid", org.json.JSONArray().put(mid))
            put("songtype", org.json.JSONArray().put(0))
            put("uin", uin)
            put("loginflag", 1)
            put("platform", "20")
            if (filename.isNotBlank()) put("filename", org.json.JSONArray().put(filename))
        }
        val payload = JSONObject().apply {
            put("comm", comm)
            put(
                "req_0",
                JSONObject()
                    .put("module", "vkey.GetVkeyServer")
                    .put("method", "CgiGetVkey")
                    .put("param", param),
            )
        }
        val raw = httpGet(
            "https://u.y.qq.com/cgi-bin/musicu.fcg?format=json&data=" +
                URLEncoder.encode(payload.toString(), "UTF-8"),
            headers = authHeaders(Source.QQ, mapOf("Referer" to "https://y.qq.com/")),
        )
        return parseQqVkeyResponse(raw, "req_0")
    }

    /** 老协议：`music.vkey.GetVkey / UrlGetVkey`，只剩免费曲还有人用。 */
    private fun qqUrlGetVkey(mid: String, uin: String, authst: String): String? {
        val payload = JSONObject().apply {
            put(
                "comm",
                JSONObject().apply {
                    put("ct", 19)
                    put("cv", 1859)
                    put("uin", uin)
                    if (authst.isNotBlank()) put("authst", authst)
                },
            )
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
        return parseQqVkeyResponse(raw, "req")
    }

    /** 从 musicu 响应取 `sip + purl`；两条协议的 key 分别是 `req_0` 与 `req`，都兼容。 */
    private fun qqPickUrl(root: JSONObject, key: String): String? {
        val node = root.optJSONObject(key) ?: root.optJSONObject("req") ?: root.optJSONObject("req_0")
        val data = node?.optJSONObject("data") ?: return null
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
        // 多取一批再本地排序：网易云的综合搜索对歌手名会优先给综艺 Live / 合唱，
        // 用户想听的独唱往往排在 40 条之后（实测搜「周杰伦」limit=12 时前 12 条没有一首独唱，
        // 放到 96 条才出现《晴天》《青花瓷》等 10 首）。取 limit*8（上限 100）再交给 rank() 重排。
        val fetch = (limit * 8).coerceIn(limit, 100)
        val raw = httpPost(
            "https://music.163.com/api/search/get?s=$q&type=1&limit=$fetch&offset=0",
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
        return result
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
     * 酷我取流：车机客户端匿名 320k 优先，老 `anti.s`（只有 128k）兜底。
     *
     * 2026-12-08 实测同一首歌：
     * - 车机 `mobi.s` + `br=320kmp3` → 8,419,395 B（320k）
     * - `anti.s?format=mp3`        → 3,368,088 B（128k）
     *
     * 边界：
     * - `br=2000kflac` / `format=flac` 会静默降级到 128，**拿不到无损**，320k 是天花板；
     * - 部分曲目音源本身只有 128，车机路线也只回 128；
     * - `source` 是写死的车机 APK 标识，酷我换版本就可能失效，所以必须留兜底。
     *
     * 车机路线整段包在 runCatching 里：解析失败 / 请求失败 / 非 200 都当没拿到，
     * 直接落到旧接口，不能让一次试探失败把整首歌判成不可播。
     */
    private fun kuwoPlayUrl(song: OnlineSong): String? {
        val rid = song.id.removePrefix("MUSIC_")
        val car = runCatching {
            val url = "https://mobi.kuwo.cn/mobi.s?f=web&user=${Random.nextInt(1_000_000, 10_000_000)}" +
                "&type=convert_url_with_sign&br=320kmp3&rid=$rid" +
                "&source=kwplayerhd_ar_4.3.0.8_tianbao_T1A_qirui.apk"
            val json = JSONObject(
                httpGet(
                    url,
                    headers = mapOf(
                        "User-Agent" to "Dart/2.19 (dart:io)",
                        "plat" to "ar",
                        "channel" to "aliopen",
                    ),
                ),
            )
            if (json.optInt("code") != 200) null
            else json.optJSONObject("data")
                ?.optString("url")
                ?.takeIf { it.startsWith("http") }
        }.getOrNull()
        if (!car.isNullOrBlank()) return car

        return httpGet(
            "https://antiserver.kuwo.cn/anti.s?type=convert_url&format=mp3&response=url&rid=MUSIC_$rid",
            headers = mapOf("Referer" to "http://www.kuwo.cn/"),
        ).trim().takeIf { it.startsWith("http") }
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

    /**
     * QQ 搜索请求体（提取出来给 JVM 单测锁死参数，避免再次回归）。
     *
     * `search_type` 2026-12-15 实测：传 1 时接口回 `code=0` 但 `song.list` 恒为空，
     * 传 0 才稳定返回单曲。综合搜索多出来的歌单/MV 落在 `body.songlist` / `body.mv`
     * 等独立节点，本函数只解析 `body.song.list`，所以取 0 不会把非单曲条目混进来。
     */
    /** QQ 搜索一次多取几倍再交给 rank 重排；上限 80，避免一次拉回太多解析。 */
    internal fun qqSearchFetchLimit(limit: Int): Int = (limit * 4).coerceIn(limit, 80)

    /** 整串「歌名 歌手」无结果时退回首段（通常是歌名）再搜一次。 */
    internal fun qqSearchQueries(keyword: String): List<String> {
        val trimmed = keyword.trim()
        if (trimmed.isEmpty()) return emptyList()
        val tokens = trimmed.split(Regex("[\\s\\-—]+")).filter { it.isNotBlank() }
        val queries = mutableListOf(trimmed)
        if (tokens.size > 1) queries += tokens.first()
        return queries.distinct()
    }

    /** QQ 取流文件名档位：先默认码率，再 128k / 320k 两个明确文件名。 */
    internal fun qqFilenameLadder(mediaMid: String): List<String> = buildList {
        add("")
        val mid = mediaMid.trim()
        if (mid.isNotBlank()) {
            add("M500$mid$mid.mp3")
            add("M800$mid$mid.mp3")
        }
    }.distinct()

    internal fun qqSearchPayload(keyword: String, limit: Int, uin: String): JSONObject =
        JSONObject().apply {
            // ct=24 这个组合会直接回空列表，必须用 19/1859（实测）
            put("comm", JSONObject().put("ct", 19).put("cv", 1859).put("uin", uin))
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

    private fun qq(keyword: String, limit: Int): List<OnlineSong> {
        val uin = qqUin(cookieOf(Source.QQ))
        val fetchLimit = qqSearchFetchLimit(limit)
        for (query in qqSearchQueries(keyword)) {
            val payload = qqSearchPayload(query, fetchLimit, uin)
            val raw = runCatching {
                httpGet(
                    "https://u.y.qq.com/cgi-bin/musicu.fcg?format=json&data=" +
                        URLEncoder.encode(payload.toString(), "UTF-8"),
                    headers = authHeaders(Source.QQ, mapOf("Referer" to "https://y.qq.com/")),
                )
            }.getOrNull() ?: continue
            val songs = parseQqSearch(raw)
            if (songs.isNotEmpty()) return songs
        }
        return emptyList()
    }

    private fun parseQqSearch(raw: String): List<OnlineSong> {
        val list = runCatching {
            JSONObject(raw)
                .optJSONObject("req")?.optJSONObject("data")?.optJSONObject("body")
                ?.optJSONObject("song")?.optJSONArray("list")
        }.getOrNull() ?: return emptyList()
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
                        mediaMid = qqMediaMidOf(s, mid),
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

    /** 从 cookie 里取 `qqmusic_key`；取不到返回空串（调用方据此判断「登录了但没有票据」）。 */
    private fun qqAuthst(cookie: String?): String {
        if (cookie.isNullOrBlank()) return ""
        return QQ_AUTHST.find(cookie)?.groupValues?.get(1).orEmpty().trim()
    }

    /**
     * QQ 取流用的 cookie，缺 `qqmusic_key` 时做一次自愈。
     *
     * 扫码登录链路偶尔只落下 `uin` 而没有 `qm_keyst`（`ptlogin` 跳转是 qq.com 域的，
     * 音乐站的票据要单独在 y.qq.com 下种）。凭据不全时 vkey 一律回 `result 104003`，
     * 用户看到的就是「明明登录了却播不了」。这里拿现有 cookie 去音乐站再走一次：
     * 登录态还有效就会下发新的 `qm_keyst`，补进去并写回存储，用户不用重新扫码。
     *
     * [qqRefreshTried] 记住「这串 cookie 已经试过」：换不回来时不要每首歌都发一次请求。
     * 用户重新登录后 cookie 会变，指纹不同就会重新尝试。
     */
    private fun qqCookie(): String? {
        val raw = cookieOf(Source.QQ) ?: return null
        if (qqAuthst(raw).isNotBlank()) return raw
        // 自愈的前提是「qq.com 域的登录态还在」——必须带 skey/p_skey 去，否则服务端根本不认，
        // 只会白等一次 10 秒超时。没有 skey 说明扫码链路只落了 QQ 号，只能重新走网页登录。
        if (qqDiagnostic(raw) != QqAuthState.NeedRefresh) return raw
        if (qqRefreshTried == raw) return raw
        qqRefreshTried = raw
        val refreshed = runCatching { refreshQqCookie(raw) }.getOrNull()
        if (refreshed.isNullOrBlank() || refreshed == raw) return raw
        quietly { cookieSink(Source.QQ, refreshed) }
        return refreshed
    }

    /** 访问音乐站个人页收一次 Set-Cookie，与现有 cookie 合并（已有键以新值为准）。 */
    private fun refreshQqCookie(cookie: String): String {
        // 只要响应头里的 Set-Cookie，正文是整个个人页 HTML，读它白费带宽 —— 所以走 open 不走 execute。
        val connection = Http.open(
            url = "https://y.qq.com/portal/profile.html",
            tier = Http.Tier.API,
            headers = mapOf("Referer" to "https://y.qq.com/", "Cookie" to cookie),
        )
        val code = connection.responseCode
        val fresh = Http.setCookiesOf(connection)
        quietly { (if (code in 200..299) connection.inputStream else connection.errorStream)?.close() }

        val jar = LinkedHashMap<String, String>()
        cookie.split(';').forEach { part ->
            val kv = part.trim()
            if (kv.contains('=')) jar[kv.substringBefore('=')] = kv.substringAfter('=')
        }
        fresh.forEach { raw ->
            val kv = raw.substringBefore(';').trim()
            if (kv.contains('=')) jar[kv.substringBefore('=')] = kv.substringAfter('=')
        }
        return jar.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    /** 给账号页用的诊断：这串 cookie 里到底有没有 QQ 取流要的票据。 */
    fun qqHasAuthst(cookie: String?): Boolean = qqAuthst(cookie).isNotBlank()

    /**
     * 账号页「一键补票据」：用现有 cookie 走一次 y.qq.com 刷新，拿回 qm_keyst 并写回。
     * 返回刷新后的诊断状态；没有登录态/刷新失败时返回原始状态，不抛异常。
     */
    suspend fun refreshQqTicket(): QqAuthState = withContext(Dispatchers.IO) {
        val raw = cookieOf(Source.QQ) ?: return@withContext QqAuthState.NoCookie
        if (qqAuthst(raw).isNotBlank()) return@withContext QqAuthState.Ready
        if (qqDiagnostic(raw) != QqAuthState.NeedRefresh) return@withContext qqDiagnostic(raw)
        val refreshed = runCatching { refreshQqCookie(raw) }.getOrNull()
        if (refreshed.isNullOrBlank() || refreshed == raw) return@withContext qqDiagnostic(raw)
        quietly { cookieSink(Source.QQ, refreshed) }
        qqRefreshTried = raw
        qqDiagnostic(refreshed)
    }

    /** 把 cookie 拆成键名列表（不含值），账号页展示「到底抓到了什么」用。 */
    fun cookieKeys(cookie: String?): List<String> {
        if (cookie.isNullOrBlank()) return emptyList()
        return cookie.split(';')
            .map { it.trim() }
            .filter { it.contains('=') }
            .map { it.substringBefore('=').trim() }
            .filter { it.isNotBlank() }
            .distinct()
    }

    /**
     * QQ 凭证诊断：把「有票据」「票据过期」「完全没登录」「只有 QQ 号没有 skey」区分开。
     *
     * 这三种在界面上都表现为「已登录」，但成因完全不同，不分开就只能靠猜：
     * - `qm_keyst` 在 → 能取流；
     * - 有 `uin` 但没有 `qm_keyst` 也没有 `skey` → 扫码链路只落了 QQ 号，必须走网页登录；
     * - 有 `uin` + `skey` 但没有 `qm_keyst` → 登录态在 qq.com 域有效，音乐站票据可尝试自愈。
     */
    fun qqDiagnostic(cookie: String?): QqAuthState {
        val keys = cookieKeys(cookie)
        if (keys.isEmpty()) return QqAuthState.NoCookie
        if (qqAuthst(cookie).isNotBlank()) return QqAuthState.Ready
        val hasUin = keys.any { it == "uin" || it == "p_uin" }
        val hasSkey = keys.any { it == "skey" || it == "p_skey" }
        return when {
            !hasUin -> QqAuthState.NoUin
            !hasSkey -> QqAuthState.NoSkey
            else -> QqAuthState.NeedRefresh
        }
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
        // disconnect 保持 false：读尽并 close 输入流后连接会回到系统连接池复用，
        // 主动 disconnect 会丢弃 socket，下次请求又要重新 TLS 握手 ——
        // 冷启动连续匹配几十首歌时这笔开销非常明显。
        return Http.execute(
            url = url,
            method = method,
            tier = Http.Tier.SLOW,
            headers = buildMap {
                put("Accept", "application/json, text/plain, */*")
                putAll(headers)
            },
        ).requireOk().text
    }
}
