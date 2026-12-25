package com.re.music.data.online

/**
 * 在线搜索与取流共用的 HTTP 请求、JSON 字段解析、QQ 鉴权参数与排序惩罚辅助函数。
 *
 * 由 `OnlineSearch` 拆出的内部实现（仅模块内 `internal` 可见）；外部调用方仍只使用 `OnlineSearch` 的公开接口。
 */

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

internal fun httpGet(url: String, headers: Map<String, String> = emptyMap()): String =
    request(url, "GET", headers)


internal fun httpPost(url: String, headers: Map<String, String> = emptyMap()): String =
    request(url, "POST", headers)


internal fun request(url: String, method: String, headers: Map<String, String>): String {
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

/**
 * 从搜索结果里的 JS 片段取 `'key':'value'`。
 * 原来是 `Regex("'$key':'([^']*)'")`——每个候选每取一个字段就编译一次正则，
 * 且 key 里带 `$`/`.` 时还会被当成元字符。改成纯字符串切片，快且无转义问题。
 */
internal fun field(chunk: String, key: String): String? {
    val marker = "'$key':'"
    val start = chunk.indexOf(marker)
    if (start < 0) return null
    val from = start + marker.length
    val end = chunk.indexOf('\'', from)
    return if (end < 0) null else chunk.substring(from, end)
}


internal fun OnlineSong.toScriptJson(): String = JSONObject()
    .put("id", id.substringAfterLast('#'))
    .put("title", title)
    .put("artist", artist)
    .put("album", album)
    .put("duration", durationMs)
    .put("source", source.name)
    .toString()


internal fun cookieOf(source: Source): String? =
    runCatching { OnlineSearch.cookieProvider(source) }.getOrNull()?.takeIf { it.isNotBlank() }


internal fun authHeaders(source: Source, extra: Map<String, String> = emptyMap()): Map<String, String> {
    val out = extra.toMutableMap()
    cookieOf(source)?.let { out["Cookie"] = it }
    return out
}


/**
 * 从 QQ 的 cookie 里抠 uin：`uin=o0123456` 或 `p_uin=o0123456`，
 * 去掉前缀 o 和前导 0，接口要的是纯数字；没有就退化成 "0"（未登录）。
 */
internal fun qqUin(cookie: String?): String {
    if (cookie.isNullOrBlank()) return "0"
    val match = OnlineSearch.QQ_UIN.find(cookie) ?: return "0"
    return match.groupValues[1].ifBlank { "0" }
}


/** 从 cookie 里取 `qqmusic_key`；取不到返回空串（调用方据此判断「登录了但没有票据」）。 */
internal fun qqAuthst(cookie: String?): String {
    if (cookie.isNullOrBlank()) return ""
    return OnlineSearch.QQ_AUTHST.find(cookie)?.groupValues?.get(1).orEmpty().trim()
}


/** 从 musicu 响应取 `sip + purl`；两条协议的 key 分别是 `req_0` 与 `req`，都兼容。 */
internal fun qqPickUrl(root: JSONObject, key: String): String? {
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


internal fun parseQqSearch(raw: String): List<OnlineSong> {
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
                    mediaMid = OnlineSearch.qqMediaMidOf(s, mid),
                ),
            )
        }
    }
}


/**
 * 翻唱 / 伴奏 / 现场 / Remix / 营销前缀降权（v1.0.63）。
 *
 * 只在查询词本身不含该标记时扣分：用户搜「晴天 伴奏」时伴奏版不该被埋，
 * 搜「晴天 周杰伦」时 `晴天 (原唱 周杰伦)` 这种翻唱标题才会沉到原版后面。
 * 只扣分不删除，同分层内 `sortedByDescending` 保持平台原序稳定。
 */
internal fun noisePenalty(title: String, query: String): Int {
    val t = title.trim()
    if (t.isEmpty()) return 0
    var penalty = 0
    if (t.startsWith("【") || t.startsWith("[")) penalty += 10
    for (marker in OnlineSearch.TITLE_NOISE_MARKERS) {
        if (marker in t && marker !in query) {
            penalty += 35
            break
        }
    }
    return penalty
}

