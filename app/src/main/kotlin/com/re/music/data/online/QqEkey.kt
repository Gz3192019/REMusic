package com.re.music.data.online

import android.content.Context
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONArray
import org.json.JSONObject

/**
 * 用已登录的 QQ 音乐 cookie 向官方接口换 QMC 的 EKey。
 *
 * 背景：`.mflac0 / .mgg1` 这类新版本文件尾部是 **STag**，只写 musicId 与 media_mid，
 * 不含 ekey，密钥只存在服务端。账号对这首歌有权限时，请求 `music.vkey.GetEVkey`
 * （CgiGetEVkey）就能拿回 base64 的 ekey，之后走 QTag / PC V1 同一条解密路径。
 *
 * 接口对参数很挑：`filename` 必须是服务端认的那种命名（`M800{media_mid}.flac` 一类），
 * 所以按候选名 × 候选模块逐个试，并把每一步结果记进 [lastTrace] ——
 * 换不到时在「换钥日志」里能看出是 HTTP 失败、code 非 0，还是字段里没有 ekey。
 */
object QqEkey {

    private const val ENDPOINT = "https://u.y.qq.com/cgi-bin/musicu.fcg"

    data class Result(val ekey: String, val filename: String, val endpoint: String)

    private val traceLock = Any()
    private val trace = mutableListOf<String>()

    /** 最近一次换钥的过程记录（最多 40 行）；UI 的「换钥日志」直接读它。 */
    fun lastTrace(): List<String> = synchronized(traceLock) { trace.toList() }

    private fun clearTrace() = synchronized(traceLock) {
        trace.clear()
    }

    private fun note(line: String) = synchronized(traceLock) {
        if (trace.size < 40) trace.add(line)
    }

    /**
     * 取一首歌的 ekey。[mediaMid] 来自 STag 尾部，[songMid] 有就带上。
     * 返回 null 表示这次没换到，原因看 [lastTrace]。
     */
    suspend fun fetch(cookie: String, mediaMid: String, songMid: String? = null): Result? {
        clearTrace()
        if (cookie.isBlank()) {
            note("没有 QQ 音乐 cookie：请先在「我的 → 账号」登录")
            return null
        }
        if (mediaMid.isBlank()) {
            note("这个文件没有 media_mid（非 STag），无法按文件名定位")
            return null
        }

        val uin = uinOf(cookie)
        note(
            "cookie 长度 ${cookie.length}，uin=${uin ?: "无"}，" +
                "含 qqmusic_key=${cookie.contains("qqmusic_key")}",
        )

        for (filename in filenameCandidates(mediaMid)) {
            for (module in MODULES) {
                val body = buildRequest(module.first, module.second, filename, mediaMid, songMid, uin)
                val raw = post(cookie, body)
                if (raw == null) {
                    note("$filename / ${module.first}：HTTP 失败")
                    continue
                }
                val parsed = parseEkey(raw)
                if (parsed != null && parsed.length >= 16) {
                    note("$filename / ${module.first}：拿到 ekey ${parsed.length} 字符")
                    return Result(parsed, filename, module.first)
                }
                note("$filename / ${module.first}：${describe(raw)}")
            }
        }
        note("所有候选名与模块都没换到 ekey")
        return null
    }

    private val MODULES = listOf(
        "music.vkey.GetEVkey" to "CgiGetEVkey",
        "music.vkey.GetVkey" to "CgiGetVkey",
    )

    private fun filenameCandidates(mediaMid: String): List<String> = buildList {
        add("M800$mediaMid.flac")
        add("M500$mediaMid.flac")
        add("C400$mediaMid.m4a")
        add("C400$mediaMid.mgg")
        add("M800$mediaMid.mgg")
        add("$mediaMid.flac")
    }.distinct()

    private fun buildRequest(
        module: String,
        method: String,
        filename: String,
        mediaMid: String,
        songMid: String?,
        uin: String?,
    ): String {
        val guid = (1000000000L + (filename.hashCode().toLong() and 0x7FFFFFFFL)).toString().take(10)
        val param = JSONObject().apply {
            put("guid", guid)
            put("filename", JSONArray().put(filename))
            put("media_mid", mediaMid)
            if (!songMid.isNullOrBlank()) put("songmid", JSONArray().put(songMid))
        }
        val req = JSONObject().apply {
            put("module", module)
            put("method", method)
            put("param", param)
        }
        val comm = JSONObject().apply {
            put("ct", 24)
            put("cv", 0)
            put("format", "json")
            put("uin", uin ?: "0")
            put("platform", "yqq")
            put("chid", "0")
        }
        return JSONObject().apply {
            put("comm", comm)
            put("req", req)
        }.toString()
    }

    /** 从 cookie 里抠 QQ 号：`uin=o0123456789` 或 `uin=123456789`。 */
    private fun uinOf(cookie: String): String? {
        val match = Regex("(?:^|;\\s*)uin=o?0*(\\d{5,})").find(cookie) ?: return null
        return match.groupValues[1]
    }

    /** 从响应里挑 ekey，兼容几种返回结构。 */
    private fun parseEkey(raw: String): String? {
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val data = root.optJSONObject("req")?.optJSONObject("data") ?: return null
        data.optString("ekey").takeIf { it.length >= 16 }?.let { return it }
        data.optJSONArray("midurlinfo")?.let { list ->
            for (i in 0 until list.length()) {
                val item = list.optJSONObject(i) ?: continue
                item.optString("ekey").takeIf { it.length >= 16 }?.let { return it }
            }
        }
        data.optJSONObject("result")?.optString("ekey")?.takeIf { it.length >= 16 }?.let { return it }
        return null
    }

    /** 把一次失败响应压成一行，便于看出是 code 错还是字段缺。 */
    private fun describe(raw: String): String {
        val root = runCatching { JSONObject(raw) }.getOrNull()
            ?: return "响应不是 JSON（${raw.length} 字节）"
        val req = root.optJSONObject("req")
        val code = req?.optInt("code", -1) ?: -1
        val data = req?.optJSONObject("data")
        val retcode = data?.optInt("retcode", -1) ?: -1
        val msg = req?.optString("msg").orEmpty().ifBlank { data?.optString("msg").orEmpty() }
        val keys = data?.keys()?.asSequence()?.take(6)?.joinToString(",") ?: ""
        return "code=$code retcode=$retcode msg=${msg.take(40)} data[$keys]"
    }

    private suspend fun post(cookie: String, body: String): String? = runCatching {
        val conn = (URL(ENDPOINT).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 8000
            readTimeout = 12000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) " +
                    "Chrome/120.0 Mobile Safari/537.36",
            )
            setRequestProperty("Referer", "https://y.qq.com/")
            setRequestProperty("Origin", "https://y.qq.com")
            setRequestProperty("Cookie", cookie)
        }
        conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
            ?.bufferedReader()?.use { it.readText() }
        conn.disconnect()
        if (code !in 200..299) null else text
    }.getOrNull()

    /** 只有登录过 QQ 音乐才取得到密钥。 */
    fun cookieOf(context: Context): String? =
        AccountStore(context.applicationContext).cookie(Source.QQ)

    fun autoAvailable(context: Context): Boolean = !cookieOf(context).isNullOrBlank()
}
