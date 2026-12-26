package com.re.music.data.online

/**
 * 在线歌词的内存/磁盘缓存读写与各平台歌词抓取实现。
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
import com.re.music.data.lyrics.LyricWordTiming

internal data class LyricCacheEntry(
    val lines: List<LyricLine>,
    val at: Long,
    val negative: Boolean = false,
    /** 是否已完成「跨源逐字补齐」检查（false 的普通 LRC 缓存仍可后台补逐字升级）。 */
    val checkedWord: Boolean = false,
    /** 歌词实际来源平台名（跨源补词时与播放源不同）。 */
    val originLabel: String = "",
)


internal fun lyricKey(song: OnlineSong): String =
    "${song.source.name}:${song.id}:${song.title.lowercase(Locale.ROOT)}:${song.artist.lowercase(Locale.ROOT)}"


internal fun lyricDiskFile(key: String): File? {
    val dir = OnlineSearch.lyricCacheDir ?: return null
    // v2 前缀隔离 v1.0.119 及更早缓存的普通 LRC（避免升级后 12h 内一直读旧缓存无逐字）
    val hash = MessageDigest.getInstance("SHA-1").digest("v2|$key".toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }.take(32)
    return File(dir, "$hash.json")
}


internal fun memoryLyric(key: String, now: Long): List<LyricLine>? = memoryLyricEntry(key, now)?.lines

internal fun memoryLyricEntry(key: String, now: Long): LyricCacheEntry? = synchronized(OnlineSearch.lyricMemory) {
    val entry = OnlineSearch.lyricMemory[key] ?: return@synchronized null
    val ttl = if (entry.negative) OnlineSearch.LYRIC_NEG_TTL_MS else OnlineSearch.LYRIC_CACHE_TTL_MS
    if (now - entry.at > ttl) {
        OnlineSearch.lyricMemory.remove(key)
        null
    } else {
        entry
    }
}


internal fun putMemoryLyric(key: String, entry: LyricCacheEntry) {
    synchronized(OnlineSearch.lyricMemory) {
        OnlineSearch.lyricMemory[key] = entry
        while (OnlineSearch.lyricMemory.size > OnlineSearch.LYRIC_MEM_MAX) {
            val oldestKey = OnlineSearch.lyricMemory.keys.firstOrNull() ?: break
            OnlineSearch.lyricMemory.remove(oldestKey)
        }
    }
}


internal fun readDiskLyric(key: String, now: Long): List<LyricLine>? = readDiskLyricEntry(key, now)?.lines

internal fun readDiskLyricEntry(key: String, now: Long): LyricCacheEntry? {
    val file = lyricDiskFile(key) ?: return null
    if (!file.isFile) return null
    return runCatching {
        val root = JSONObject(file.readText())
        val at = root.optLong("at", 0L)
        if (at <= 0L || now - at > OnlineSearch.LYRIC_CACHE_TTL_MS) {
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
        if (lines.isEmpty()) null else LyricCacheEntry(
            lines = lines,
            at = at,
            negative = false,
            checkedWord = root.optBoolean("cw", false),
            originLabel = root.optString("ol", ""),
        )
    }.getOrNull()
}

internal fun writeDiskLyric(
    key: String,
    lines: List<LyricLine>,
    now: Long,
    checkedWord: Boolean = false,
    originLabel: String = "",
) {
    val file = lyricDiskFile(key) ?: return
    quietly {
        val arr = JSONArray()
        lines.forEach { arr.put(LocalMatcher.lyricLineToCache(it)) }
        val root = JSONObject().put("at", now).put("lines", arr)
            .put("cw", checkedWord).put("ol", originLabel)
        AtomicWrite.text(file, root.toString())
        val dir = file.parentFile
        val files = dir?.listFiles()?.sortedBy { it.lastModified() }.orEmpty()
        if (files.size > 400) files.take(files.size - 400).forEach { it.delete() }
    }
}


internal fun cacheOwnLyrics(key: String, lines: List<LyricLine>, now: Long) {
    putMemoryLyric(key, LyricCacheEntry(lines, now, negative = false))
    writeDiskLyric(key, lines, now)
}


internal fun neteaseLyrics(id: String): List<LyricLine> {
    val raw = httpGet(
        "https://music.163.com/api/song/lyric?id=$id&lv=-1&kv=-1&tv=-1&yv=-1",
        headers = authHeaders(Source.NETEASE, mapOf("Referer" to "https://music.163.com/")),
    )
    val root = JSONObject(raw)
    val lrcLines = runCatching {
        LyricsLoader.parseText(root.optJSONObject("lrc")?.optString("lyric").orEmpty())
    }.getOrDefault(emptyList())
    val yrcText = root.optJSONObject("yrc")?.optString("lyric").orEmpty()
    val yrcLines = if (yrcText.isNotBlank()) {
        runCatching { LyricsLoader.parseText(yrcText) }.getOrDefault(emptyList())
    } else {
        emptyList()
    }
    // v1.0.120：YRC 词级时间覆盖达标才采用逐字，残缺 YRC 回退 LRC；再从 tlyric 补缺失翻译
    val base = if (LyricWordTiming.shouldUseYrc(yrcLines, lrcLines)) yrcLines else lrcLines
    val tlyricText = root.optJSONObject("tlyric")?.optString("lyric").orEmpty()
    val tlyricLines = if (tlyricText.isNotBlank()) {
        runCatching { LyricsLoader.parseText(tlyricText) }.getOrDefault(emptyList())
    } else {
        emptyList()
    }
    return LyricWordTiming.mergeTranslationLines(base, tlyricLines)
}


/**
 * 酷狗歌词分两步：`krcs.kugou.com/search` 拿候选（带 `id` + `accesskey`），
 * 再用 `lyrics.kugou.com/download` 取回 base64 内容。
 * 两个接口都要求带 `hash` 与 `duration`（秒），不带就匹配不到同一首。
 *
 * v1.0.94：优先请求 `fmt=krc`（逐字歌词，本地 XOR+zlib 解密），解析为空或解密失败
 * 自动回退 `fmt=lrc` 普通行歌词，保证取词成功率不退步。
 */
internal fun kugouLyrics(song: OnlineSong): List<LyricLine> {
    val keyword = URLEncoder.encode(song.title, "UTF-8")
    val duration = (song.durationMs / 1000L).toString()
    val headers = mapOf("User-Agent" to OnlineSearch.KUGOU_UA)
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


internal fun downloadKugouLyricContent(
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


/**
 * 酷我歌词：`m.kuwo.cn/newh5/singles/songinfoandlrc` 返回逐行 `{time, lineLyric}`（time 是秒）。
 * 这里拼成标准 LRC 文本再交给统一的解析器，避免两套时间轴格式。
 */
internal fun kuwoLyrics(id: String): List<LyricLine> {
    if (id.isBlank()) return emptyList()
    val raw = httpGet(
        "https://m.kuwo.cn/newh5/singles/songinfoandlrc?musicId=$id",
        headers = mapOf(
            "User-Agent" to OnlineSearch.KUGOU_UA,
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
 * QQ 歌词：`c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg?songmid=&format=json&nobase64=1`。
 *
 * 不需要登录、不需要 vkey —— 播放地址要 vkey，但歌词是公开的。
 * 必须带 `Referer: https://y.qq.com/portal/player.html`，不带会被拒。
 */
internal fun qqLyrics(mid: String): List<LyricLine> {
    if (mid.isBlank()) return emptyList()
    val raw = httpGet(
        "https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg" +
            "?songmid=$mid&format=json&nobase64=1&g_tk=5381",
        headers = mapOf(
            "User-Agent" to OnlineSearch.DESKTOP_UA,
            "Referer" to "https://y.qq.com/portal/player.html",
        ),
    )
    val json = JSONObject(raw.substring(raw.indexOf('{').coerceAtLeast(0)))
    val lyric = json.optString("lyric")
    if (lyric.isBlank() || json.optInt("retcode", 0) != 0) return emptyList()
    return LyricsLoader.parseText(lyric)
}

