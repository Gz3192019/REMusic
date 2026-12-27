package com.re.music.data.musicfree

import com.re.music.data.online.OnlineSong
import com.re.music.data.online.Source
import java.net.URLEncoder
import org.json.JSONArray
import org.json.JSONObject

/**
 * MusicFree 插件兼容层纯 JVM 模型（映射/JSON 解析/query 拼接，可 JVM 单测）。
 *
 * 与洛雪脚本隔离：MF 曲目同样挂在 Source.PLUGIN 下，但 `OnlineSong.extra` 统一写 `"mf:<pluginId>"`，
 * 搜索/取流/取词三个分支识别该前缀分流到 WebView 沙箱运行时 [MfRuntime]，与洛雪脚本互不干扰。
 */
object MfModel {

    const val EXTRA_PREFIX = "mf:"

    fun mfExtra(pluginId: String) = "$EXTRA_PREFIX$pluginId"

    fun isMfExtra(extra: String) = extra.startsWith(EXTRA_PREFIX)

    fun pluginIdOfExtra(extra: String): String = extra.removePrefix(EXTRA_PREFIX).trim()

    data class MfMeta(
        val platform: String,
        val version: String,
        val author: String,
        val description: String,
        val methods: List<String>,
    )

    /** 兼容少数 ESM 写法（export default）转换为 CommonJS module.exports。 */
    fun normalizeSource(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.startsWith("<")) error("返回内容不是 JS 脚本（可能是 HTML 网页，请检查插件 URL）")
        val noBom = trimmed.removePrefix("\uFEFF")
        return if ("module.exports" in noBom || "exports." in noBom) {
            noBom
        } else if ("export default" in noBom) {
            noBom.replace("export default", "module.exports =")
        } else {
            noBom
        }
    }

    fun parseMetaJson(raw: String): MfMeta {
        val o = JSONObject(raw)
        return MfMeta(
            platform = o.optString("platform").trim(),
            version = o.optString("version").ifBlank { "1.0.0" },
            author = o.optString("author").ifBlank { "未知作者" },
            description = o.optString("description"),
            methods = buildList {
                val arr = o.optJSONArray("methods") ?: JSONArray()
                for (i in 0 until arr.length()) add(arr.optString(i))
            },
        )
    }

    data class SearchOutcome(val songs: List<OnlineSong>, val isEnd: Boolean)

    /** 解析插件 search() 返回值（支持官方 `{ data, isEnd }` 与少数直接返回数组的写法）。 */
    fun parseSearchResult(pluginId: String, rawResultJson: String, fallbackLimit: Int): SearchOutcome {
        val trimmed = rawResultJson.trim()
        if (trimmed.isEmpty() || trimmed == "null") return SearchOutcome(emptyList(), true)
        val dataArr: JSONArray
        var isEnd = false
        if (trimmed.startsWith("[")) {
            dataArr = JSONArray(trimmed)
            isEnd = dataArr.length() < fallbackLimit
        } else {
            val root = JSONObject(trimmed)
            dataArr = root.optJSONArray("data") ?: JSONArray()
            isEnd = root.optBoolean("isEnd", false)
        }
        val songs = ArrayList<OnlineSong>()
        for (i in 0 until dataArr.length()) {
            val item = dataArr.optJSONObject(i) ?: continue
            val rawId = item.opt("id")?.toString()?.trim().orEmpty()
            val title = item.optString("title").trim().ifBlank { item.optString("name").trim() }
            if (title.isEmpty()) continue
            val durRaw = item.optDouble("duration", 0.0)
            val durationMs = (if (durRaw.isNaN() || durRaw < 0) 0.0 else durRaw * 1_000.0).toLong()
            val artwork = item.optString("artwork").ifBlank { item.optString("cover").ifBlank { item.optString("img") } }
            val artist = item.optString("artist").ifBlank { item.optString("singer") }.ifBlank { "未知歌手" }
            val album = item.optString("album")
            songs.add(
                OnlineSong(
                    source = Source.PLUGIN,
                    id = "${pluginId}_$rawId",
                    title = title,
                    artist = artist,
                    album = album,
                    durationMs = durationMs,
                    extra = mfExtra(pluginId),
                    coverUrl = artwork,
                ),
            )
        }
        return SearchOutcome(songs.distinctBy { it.id }, isEnd)
    }

    /** 提取搜索结果中每个原始 musicItem JSON，key 与 [parseSearchResult] 生成的 OnlineSong.id 一致。 */
    fun extractRawItems(pluginId: String, rawResultJson: String): Map<String, String> {
        val trimmed = rawResultJson.trim()
        val arr: JSONArray = if (trimmed.startsWith("[")) {
            runCatching { JSONArray(trimmed) }.getOrNull() ?: return emptyMap()
        } else {
            runCatching { JSONObject(trimmed).optJSONArray("data") }.getOrNull() ?: return emptyMap()
        }
        val out = LinkedHashMap<String, String>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val rawId = o.opt("id")?.toString()?.trim().orEmpty()
            if (rawId.isNotEmpty()) out["${pluginId}_$rawId"] = o.toString()
        }
        return out
    }

    /** 从 OnlineSong 重建插件 getMediaSource / getLyric 所需的 musicItem（缓存未命中时的兜底）。 */
    fun rebuildMusicItem(song: OnlineSong): String {
        val rawId = song.id.removePrefix(pluginIdOfExtra(song.extra) + "_")
        return JSONObject()
            .put("id", rawId)
            .put("title", song.title)
            .put("artist", song.artist)
            .put("album", song.album)
            .put("duration", song.durationMs / 1_000L)
            .put("artwork", song.coverUrl)
            .put("platform", "plugin")
            .toString()
    }

    /** 把 MusicFree 的 axios params 对象拼接到 url 的 query 上（纯 JVM 可测，跳过 null/undefined）。 */
    fun appendQuery(url: String, paramsJson: String?): String {
        if (paramsJson.isNullOrBlank() || paramsJson == "null") return url
        val obj = runCatching { JSONObject(paramsJson) }.getOrNull() ?: return url
        val pairs = ArrayList<String>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            if (obj.isNull(k)) continue
            val v = obj.optString(k)
            pairs.add(URLEncoder.encode(k, "UTF-8") + "=" + URLEncoder.encode(v, "UTF-8"))
        }
        if (pairs.isEmpty()) return url
        val sep = if ('?' in url) (if (url.endsWith("&") || url.endsWith("?")) "" else "&") else "?"
        return url + sep + pairs.joinToString("&")
    }

    /** 校验请求目标是否为公网 http(s)，拒绝本机回环与私网地址防 SSRF。 */
    fun isPublicHttpUrl(url: String): Boolean {
        val lower = url.trim().lowercase()
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false
        val hostPart = lower.substringAfter("://").substringBefore('/').substringBefore('?')
        val host = hostPart.substringBefore(':').removePrefix("[").removeSuffix("]")
        if (host.isBlank() || host == "localhost" || host == "::1" || host.endsWith(".local")) return false
        if (host == "0.0.0.0" || host.startsWith("127.")) return false
        if (host.startsWith("10.") || host.startsWith("192.168.") || host.startsWith("169.254.")) return false
        if (host.startsWith("172.")) {
            val second = host.split('.').getOrNull(1)?.toIntOrNull() ?: -1
            if (second in 16..31) return false
        }
        return true
    }

    /** getMediaSource 返回值解析：支持 `{ url }` 或直接字符串。 */
    fun parseMediaUrl(rawResult: String): String? {
        val t = rawResult.trim()
        if (t.isEmpty() || t == "null") return null
        return if (t.startsWith("{")) {
            val o = JSONObject(t)
            o.optString("url").ifBlank { o.optString("src") }.trim().ifBlank { null }
        } else if (t.startsWith("\"")) {
            org.json.JSONTokener(t).nextValue() as? String
        } else {
            t.trim('"')
        }
    }

    /** getLyric 返回值解析：支持 `{ lrc, rawLrc }` 或字符串。 */
    fun parseLyricText(rawResult: String): String {
        val t = rawResult.trim()
        if (t.isEmpty() || t == "null") return ""
        return if (t.startsWith("{")) {
            val o = JSONObject(t)
            o.optString("lrc").ifBlank { o.optString("lyric") }
        } else if (t.startsWith("\"")) {
            (org.json.JSONTokener(t).nextValue() as? String).orEmpty()
        } else t
    }
}
