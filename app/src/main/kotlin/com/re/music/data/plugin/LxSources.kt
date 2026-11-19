package com.re.music.data.plugin

import android.content.Context
import com.re.music.data.online.OnlineSong
import com.re.music.data.online.Source
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** 一个 LX 社区源：文件落在 `filesDir/lx-sources`，和搜索脚本（plugins）分开放。 */
data class LxSource(
    val id: String,
    val name: String,
    val version: String,
    val desc: String,
    val code: String,
    val enabled: Boolean,
    val url: String = "",
)

/** 内置源目录：pdone/lx-music-source 那批社区源（2026-11 实测 raw 可下）。 */
data class LxCandidate(
    val id: String,
    val name: String,
    val url: String,
    val repo: String,
)

object LxCatalog {
    private const val RAW = "https://raw.githubusercontent.com/pdone/lx-music-source/main"

    val entries: List<LxCandidate> = listOf(
        LxCandidate("sixyin", "六音音源", "$RAW/sixyin/latest.js", "pdone/lx-music-source"),
        LxCandidate("huibq", "Huibq 源", "$RAW/huibq/latest.js", "pdone/lx-music-source"),
        LxCandidate("flower", "野花", "$RAW/flower/latest.js", "pdone/lx-music-source"),
        LxCandidate("lx", "独家音源", "$RAW/lx/latest.js", "pdone/lx-music-source"),
        LxCandidate("ikun", "ikun 音源", "$RAW/ikun/latest.js", "pdone/lx-music-source"),
        LxCandidate("grass", "野草", "$RAW/grass/latest.js", "pdone/lx-music-source"),
        LxCandidate("juhe", "聚合 API", "$RAW/juhe/latest.js", "pdone/lx-music-source"),
    )

    /** 下载脚本：raw 失败就走 gh-proxy 镜像（本机直连 GitHub 时好时坏）。 */
    fun download(url: String): String {
        val text = fetch(url)
        return text.ifBlank { fetch("https://gh-proxy.com/$url") }
    }

    private fun fetch(url: String): String = runCatching {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 12_000
            readTimeout = 12_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Mozilla/5.0")
        }
        if (connection.responseCode !in 200..299) return ""
        connection.inputStream.bufferedReader().use(BufferedReader::readText).take(2 * 1024 * 1024)
    }.getOrDefault("")
}

/**
 * 源巡检：先判断「能不能加载 / 声明了哪些平台」，再尝试「用一首网易云样本解直链」。
 *
 * 不把「脚本下载成功」当成可用：社区源经常在服务端要 key，脚本本身活着但解析回 401，
 * 那种必须显示成「可初始化但直链失败」。
 */
object LxProbe {

    enum class Level { OK, INIT, BAD }

    data class Result(
        val candidate: LxCandidate,
        val level: Level,
        val sources: List<String>,
        val detail: String,
        val sampleUrl: String = "",
        val code: String = "",
    )

    suspend fun probe(candidate: LxCandidate, sample: OnlineSong?): Result = withContext(Dispatchers.IO) {
        val code = LxCatalog.download(candidate.url)
        if (code.isBlank()) {
            return@withContext Result(candidate, Level.BAD, emptyList(), "下载失败（raw 与镜像都没拿到）")
        }
        val init = LxRuntime.init(code)
        if (init.sources.isEmpty()) {
            return@withContext Result(
                candidate, Level.BAD, emptyList(),
                init.error ?: "脚本没有声明任何平台", code = code,
            )
        }
        val sampleUrl = sample?.let { song ->
            val (lxSource, infoJson) = LxSourceStore.musicInfoFor(song) ?: ("" to "")
            if (lxSource.isBlank()) "" else {
                LxRuntime.resolve(code, lxSource, infoJson).orEmpty()
            }
        }.orEmpty()
        val level = if (sampleUrl.isNotBlank()) Level.OK else Level.INIT
        val detail = if (sampleUrl.isNotBlank()) {
            "直链解析通过：" + sampleUrl.substringBefore('?').take(72)
        } else {
            "可加载，声明 ${init.sources.joinToString("/")}；样本直链没拿到（可能要 key 或服务端不可用）"
        }
        Result(candidate, level, init.sources, detail, sampleUrl, code)
    }
}

/** 动态发现：拿 GitHub 搜索接口找社区里分享的洛雪源仓库，再从仓库根目录挑脚本文件。 */
object LxDiscovery {

    private const val API = "https://api.github.com"

    /**
     * 搜「lx-music-source / 洛雪音源」相关仓库 → 读根目录 → 挑 .js。
     * 匿名接口限 60 次/小时，所以只查前 [repoLimit] 个仓库、每个只读一次根目录。
     */
    suspend fun find(repoLimit: Int = 8): List<LxCandidate> = withContext(Dispatchers.IO) {
        val repos = runCatching { searchRepos(repoLimit) }.getOrDefault(emptyList())
        val found = mutableListOf<LxCandidate>()
        for (fullName in repos) {
            val files = runCatching { rootScripts(fullName) }.getOrDefault(emptyList())
            val pick = files.firstOrNull { it.first.equals("latest.js", true) } ?: files.firstOrNull()
            if (pick != null) {
                found += LxCandidate(
                    id = ("gh-" + fullName.replace('/', '-') + "-" + pick.first.removeSuffix(".js")).take(48),
                    name = fullName.substringAfter('/') + " / " + pick.first,
                    url = pick.second,
                    repo = fullName,
                )
            }
        }
        found
    }

    private fun searchRepos(limit: Int): List<String> {
        val queries = listOf(
            "lx-music-source in:name,description",
            "洛雪音源 in:name,description",
            "lx-music source in:readme",
        )
        val out = LinkedHashSet<String>()
        for (query in queries) {
            val json = get("$API/search/repositories?q=${java.net.URLEncoder.encode(query, "UTF-8")}&sort=stars&per_page=10")
            val items = runCatching { JSONObject(json).optJSONArray("items") }.getOrNull() ?: continue
            for (i in 0 until items.length()) {
                val item = items.optJSONObject(i) ?: continue
                val fullName = item.optString("full_name")
                if (fullName.isNotBlank()) out += fullName
                if (out.size >= limit) return out.toList()
            }
        }
        return out.take(limit)
    }

    private fun rootScripts(fullName: String): List<Pair<String, String>> {
        val json = get("$API/repos/$fullName/contents/")
        val array = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val entry = array.optJSONObject(i) ?: continue
                if (entry.optString("type") != "file") continue
                val name = entry.optString("name")
                if (!name.endsWith(".js", true)) continue
                if (entry.optLong("size") > 2L * 1024 * 1024) continue
                val url = entry.optString("download_url")
                if (url.isNotBlank()) add(name to url)
            }
        }
    }

    private fun get(url: String): String = runCatching {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 12_000
            readTimeout = 12_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Remusic/0.15.8")
            setRequestProperty("Accept", "application/vnd.github+json")
        }
        if (connection.responseCode !in 200..299) return ""
        connection.inputStream.bufferedReader().use(BufferedReader::readText)
    }.getOrDefault("")
}

/** 已安装的 LX 源仓库 + 取流兜底。 */
class LxSourceStore(context: Context) {

    private val dir = File(context.applicationContext.filesDir, "lx-sources").apply { mkdirs() }
    private val prefs = context.applicationContext.getSharedPreferences("remusic_lx", Context.MODE_PRIVATE)

    /**
     * 进程内缓存（v0.15.52）。
     *
     * 原来 `resolve()` 每首歌都走一遍 `listFiles + 每个 .js 全文读 + 读 prefs`，
     * 一首歌没解出来就要遍历全部源，一整个歌单几十首就是几十轮全量读盘。
     * 现在脚本正文与启用状态缓存在内存里，只有安装 / 删除 / 启停才失效重读。
     */
    private val lock = Any()
    @Volatile
    private var cached: List<LxSource>? = null

    /** 每个脚本声明支持的平台（init 一次就够，脚本不会中途变性）。 */
    private var platforms: Map<String, List<String>> = emptyMap()

    /** 上次成功解出直链的源 id：多源并存时先试它，别每次都从头遍历。 */
    @Volatile
    private var lastGood: String? = null

    fun list(): List<LxSource> = synchronized(lock) {
        cached ?: load().also { cached = it }
    }

    fun enabled(): List<LxSource> = list().filter { it.enabled }

    private fun load(): List<LxSource> {
        val disabled = prefs.getStringSet(KEY_DISABLED, emptySet()).orEmpty()
        return dir.listFiles { f -> f.isFile && f.name.endsWith(".js") }
            .orEmpty()
            .sortedBy { it.name }
            .map { file ->
                val id = file.nameWithoutExtension
                val code = runCatching { file.readText() }.getOrDefault("")
                val (name, version, desc) = ScriptPlugin.parseHeader(code)
                LxSource(id, name.ifBlank { id }, version, desc, code, id !in disabled, prefs.getString(KEY_URL + id, "").orEmpty())
            }
    }

    private fun invalidate() = synchronized(lock) {
        cached = null
        platforms = emptyMap()
    }

    fun install(candidate: LxCandidate, code: String): LxSource {
        require(code.isNotBlank()) { "脚本为空" }
        File(dir, "${candidate.id}.js").writeText(code)
        prefs.edit().putString(KEY_URL + candidate.id, candidate.url).apply()
        invalidate()
        val (name, version, desc) = ScriptPlugin.parseHeader(code)
        return LxSource(candidate.id, name.ifBlank { candidate.name }, version, desc, code, true, candidate.url)
    }

    fun setEnabled(id: String, enabled: Boolean) {
        val disabled = prefs.getStringSet(KEY_DISABLED, emptySet()).orEmpty().toMutableSet()
        if (enabled) disabled.remove(id) else disabled.add(id)
        prefs.edit().putStringSet(KEY_DISABLED, disabled).apply()
        invalidate()
    }

    fun remove(id: String) {
        File(dir, "$id.js").delete()
        prefs.edit().remove(KEY_URL + id).apply()
        invalidate()
    }

    /**
     * 已装源解析：按「上次成功过 → 其余启用源」的顺序逐个试，返回第一个 http(s) 直链。
     *
     * 明确不支持该平台的脚本会被跳过——社区源大多只做某一个平台（比如只做网易云），
     * 拿 QQ 的 musicInfo 去问它必然失败，白跑一次 QuickJS。
     */
    suspend fun resolve(song: OnlineSong): String? = withContext(Dispatchers.IO) {
        val (lxSource, json) = musicInfoFor(song) ?: return@withContext null
        val candidates = enabled()
            .filter { it.code.isNotBlank() }
            .sortedByDescending { it.id == lastGood }
        for (source in candidates) {
            if (!supports(source, lxSource)) continue
            val url = LxRuntime.resolve(source.code, lxSource, json)
            if (!url.isNullOrBlank()) {
                lastGood = source.id
                return@withContext url
            }
        }
        null
    }

    /** 脚本声明的平台里有没有它；init 拿不到声明时按「支持」放行，别让过滤反而挡住兜底。 */
    private suspend fun supports(source: LxSource, platform: String): Boolean {
        val known = synchronized(lock) { platforms[source.id] }
            ?: LxRuntime.init(source.code).sources.also { list ->
                synchronized(lock) { platforms = platforms + (source.id to list) }
            }
        return known.isEmpty() || platform in known
    }

    companion object {
        private const val KEY_DISABLED = "lx_disabled"
        private const val KEY_URL = "lx_url_"

        /**
         * `OnlineSong` → LX 的 `{source, musicInfo}`。
         * 字段按 LX 的 musicInfo 结构给全（各源挑自己需要的字段取）。
         */
        fun musicInfoFor(song: OnlineSong): Pair<String, String>? {
            val info = JSONObject().apply {
                put("name", song.title)
                put("singer", song.artist)
                put("source", when (song.source) {
                    Source.NETEASE -> "wy"
                    Source.QQ -> "tx"
                    Source.KUGOU -> "kg"
                    Source.KUWO -> "kw"
                    Source.MIGU -> "mg"
                    else -> return null
                })
                put("interval", song.durationMs / 1000)
                put("musicId", song.id)
                put("songmid", song.id)
                put("hash", song.id)
            }
            when (song.source) {
                Source.QQ -> {
                    // songmid 标识曲目、media_mid 标识音频文件：QQ 的很多源两个字段都要，
                    // 以前把 media_mid 也填成 songmid，部分解析会直接失败
                    val mediaMid = song.mediaMid.ifBlank { song.id }
                    info.put("songmid", song.id)
                    info.put("strMediaMid", mediaMid)
                    info.put("media_mid", mediaMid)
                }
                Source.KUGOU -> {
                    info.put("hash", song.id)
                    info.put("albumId", song.extra)
                }
                Source.MIGU -> {
                    val parts = song.extra.split('|')
                    info.put("copyrightId", parts.getOrNull(0).orEmpty().ifBlank { song.id })
                    info.put("contentId", parts.getOrNull(1).orEmpty().ifBlank { song.id })
                }
                else -> Unit
            }
            val lxSource = info.getString("source")
            return lxSource to info.toString()
        }
    }
}
