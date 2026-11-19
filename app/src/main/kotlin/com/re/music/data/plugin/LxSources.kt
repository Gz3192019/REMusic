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

    fun list(): List<LxSource> {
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

    fun enabled(): List<LxSource> = list().filter { it.enabled }

    fun install(candidate: LxCandidate, code: String): LxSource {
        require(code.isNotBlank()) { "脚本为空" }
        File(dir, "${candidate.id}.js").writeText(code)
        prefs.edit().putString(KEY_URL + candidate.id, candidate.url).apply()
        val (name, version, desc) = ScriptPlugin.parseHeader(code)
        return LxSource(candidate.id, name.ifBlank { candidate.name }, version, desc, code, true, candidate.url)
    }

    fun setEnabled(id: String, enabled: Boolean) {
        val disabled = prefs.getStringSet(KEY_DISABLED, emptySet()).orEmpty().toMutableSet()
        if (enabled) disabled.remove(id) else disabled.add(id)
        prefs.edit().putStringSet(KEY_DISABLED, disabled).apply()
    }

    fun remove(id: String) {
        File(dir, "$id.js").delete()
        prefs.edit().remove(KEY_URL + id).apply()
    }

    /** 内置源解析：按启用顺序逐个试，返回第一个 http(s) 直链。 */
    suspend fun resolve(song: OnlineSong): String? = withContext(Dispatchers.IO) {
        val (lxSource, json) = musicInfoFor(song) ?: return@withContext null
        val candidates = enabled().filter { it.code.isNotBlank() }
        for (source in candidates) {
            val url = LxRuntime.resolve(source.code, lxSource, json)
            if (!url.isNullOrBlank()) return@withContext url
        }
        null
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
                    info.put("songmid", song.id)
                    info.put("strMediaMid", song.id)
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
