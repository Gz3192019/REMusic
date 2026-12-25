package com.re.music.data.online

import android.content.Context
import com.re.music.data.net.Http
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

    /** 换钥接口只认移动端 UA，桌面 UA 会被判成平台错（req.code=70000）。 */
    private const val QQ_MOBILE_UA =
        "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/120.0 Mobile Safari/537.36"

    private const val ENDPOINT = "https://u.y.qq.com/cgi-bin/musicu.fcg"

    data class Result(val ekey: String, val filename: String, val endpoint: String)

    private val traceLock = Any()

    private val trace = mutableListOf<String>()

    /** 最近一次换钥的过程记录（最多 40 行）；UI 的「换钥日志」直接读它。 */
    fun lastTrace(): List<String> = synchronized(traceLock) { trace.toList() }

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
        val authst = authstOf(cookie)
        note(
            "cookie 长度 ${cookie.length}，uin=${uin ?: "无"}，" +
                "含 qqmusic_key=${cookie.contains("qqmusic_key")}，authst=${authst.isNotBlank()}",
        )

        // 文件名候选合并成一次请求（每个 module 只发 1 次），来源排序按候选顺序；
        // 响应里的 midurlinfo 若带 filename 就按它回填，没带就按索引兜底。
        val candidates = filenameCandidates(mediaMid)
        for (module in MODULES) {
            val body = buildRequest(module.first, module.second, candidates, mediaMid, songMid, uin, authst)
            val raw = post(cookie, body)
            if (raw == null) {
                note("${module.first}：HTTP 失败")
                continue
            }
            val parsed = parseEkey(raw, candidates)
            if (parsed != null && parsed.ekey.length >= 16) {
                note("${module.first}：拿到 ekey ${parsed.ekey.length} 字符（${parsed.filename}）")
                return Result(parsed.ekey, parsed.filename, module.first)
            }
            note("${module.first}：${describe(raw)}")
            if (isAuthFailure(raw)) {
                note("鉴权失败，短路剩余模块")
                break
            }
        }
        note("所有候选名与模块都没换到 ekey")
        return null
    }

    private val MODULES = listOf(
        "music.vkey.GetEVkey" to "CgiGetEVkey",
        "music.vkey.GetVkey" to "CgiGetVkey",
    )

    internal fun buildRequest(
        module: String,
        method: String,
        filenames: List<String>,
        mediaMid: String,
        songMid: String?,
        uin: String?,
        authst: String,
    ): String {
        val guid = (1000000000L + (filenames.first().hashCode().toLong() and 0x7FFFFFFFL))
            .toString().take(10)
        val param = JSONObject().apply {
            put("guid", guid)
            put("filename", JSONArray(filenames))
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
            if (authst.isNotBlank()) put("authst", authst)
        }
        return JSONObject().apply {
            put("comm", comm)
            put("req", req)
        }.toString()
    }

    /** 从 cookie 里取 QQ 音乐票据（`qqmusic_key` / `qm_keyst`），补进 comm.authst。 */
    internal fun authstOf(cookie: String): String {
        val match = Regex("(?:^|;\\s*)(?:qqmusic_key|qm_keyst)=([^;]+)").find(cookie) ?: return ""
        return match.groupValues[1].trim()
    }

    private data class ParsedEkey(val ekey: String, val filename: String)

    /** 只有登录过 QQ 音乐才取得到密钥。 */
    fun cookieOf(context: Context): String? =
        AccountStore(context.applicationContext).cookie(Source.QQ)

    fun autoAvailable(context: Context): Boolean = !cookieOf(context).isNullOrBlank()

    private fun clearTrace() = synchronized(traceLock) {
        trace.clear()
    }

    private fun note(line: String) = synchronized(traceLock) {
        if (trace.size < 40) trace.add(line)
    }

    private fun filenameCandidates(mediaMid: String): List<String> = buildList {
        add("M800$mediaMid.flac")
        add("M500$mediaMid.flac")
        add("C400$mediaMid.m4a")
        add("C400$mediaMid.mgg")
        add("M800$mediaMid.mgg")
        add("$mediaMid.flac")
    }.distinct()

    /** 从 cookie 里抠 QQ 号：`uin=o0123456789` 或 `uin=123456789`。 */
    private fun uinOf(cookie: String): String? {
        val match = Regex("(?:^|;\\s*)uin=o?0*(\\d{5,})").find(cookie) ?: return null
        return match.groupValues[1]
    }

    /** 从响应里挑 ekey，兼容顶层 data、midurlinfo 数组与 result 三种结构。 */
    private fun parseEkey(raw: String, candidates: List<String>): ParsedEkey? {
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val data = root.optJSONObject("req")?.optJSONObject("data") ?: return null
        data.optString("ekey").takeIf { it.length >= 16 }?.let {
            return ParsedEkey(it, candidates.first())
        }
        data.optJSONArray("midurlinfo")?.let { list ->
            for (i in 0 until list.length()) {
                val item = list.optJSONObject(i) ?: continue
                val ekey = item.optString("ekey")
                if (ekey.length >= 16) {
                    val name = item.optString("filename").ifBlank {
                        candidates.getOrNull(i) ?: candidates.first()
                    }
                    return ParsedEkey(ekey, name)
                }
            }
        }
        data.optJSONObject("result")?.optString("ekey")?.takeIf { it.length >= 16 }?.let {
            return ParsedEkey(it, candidates.first())
        }
        return null
    }

    /** 响应里有没有「票据/权限」类错误：有就说明继续换 module 也是白打。 */
    private fun isAuthFailure(raw: String): Boolean {
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return false
        val req = root.optJSONObject("req") ?: return false
        val data = req.optJSONObject("data")
        val code = req.optInt("code", 0)
        val retcode = data?.optInt("retcode", 0) ?: 0
        val msg = (req.optString("msg").orEmpty() + " " + data?.optString("msg").orEmpty()).lowercase()
        if (code in setOf(104003, 1000, 1001, 110001, -131) || retcode in setOf(104003, 1000, 1001, 110001, -131)) {
            return true
        }
        return listOf("login", "auth", "key", "permission", "vip", "登录", "票据", "权限", "未登录")
            .any { it in msg }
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
        val resp = Http.execute(
            url = ENDPOINT,
            method = "POST",
            tier = Http.Tier.AUTH,
            ua = QQ_MOBILE_UA,
            headers = mapOf(
                "Referer" to "https://y.qq.com/",
                "Origin" to "https://y.qq.com",
                "Cookie" to cookie,
            ),
            body = body.toByteArray(Charsets.UTF_8),
            contentType = "application/json",
            // 读尽即回连接池，不再为一次性换钥强制断开丢复用
            disconnect = false,
        )
        if (!resp.ok) null else resp.text
    }.getOrNull()
}
