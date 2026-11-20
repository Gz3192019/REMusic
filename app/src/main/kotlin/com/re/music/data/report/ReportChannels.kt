package com.re.music.data.report

import com.re.music.data.online.Source
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * 一次上报的结果。[detail] 直接展示给用户，所以写人话：
 * 「已记账 3 条」/「服务端拒绝：request is illegal」这种，不要塞 JSON。
 */
data class ChannelResult(
    val ok: Boolean,
    val detail: String,
    val httpCode: Int = 0,
)

/**
 * 各平台的「播放回传」通道。
 *
 * 这张表是实测出来的，不是照抄文档（v0.15.76 逐个 curl 验证过）：
 *
 * | 平台 | 端点 | 匿名探测结果 |
 * |---|---|---|
 * | 网易云 | `music.163.com/api/feedback/weblog` | `{"code":200,"data":"success"}` |
 * | 酷我 | `www.kuwo.cn/api/www/play/record` | `The request is illegal!`（端点存在，缺 csrf） |
 * | 酷狗 | `t.kugou.com/v2/report/play` | `err_code 35001`（端点存在，缺参数/鉴权） |
 * | QQ | `u.y.qq.com/cgi-bin/musicu.fcg` | `subcode 860100001`（未登录无法辨别模块） |
 * | 咪咕 | 多个候选 | 全 `299996 路由请求不支持`，没有可用路由 |
 *
 * 所以 [note] 这个字段是给界面看的可信度标签：哪些是真通了、哪些只是把请求发到了
 * 平台认识的路由上、哪些根本发不出去。不糊弄成「全部支持」。
 */
interface ReportChannel {
    val source: Source

    /** 界面上显示的可信度说明。 */
    val note: String

    suspend fun submit(cookie: String, batch: List<Scrobble>): ChannelResult
}

object ReportChannels {

    val all: List<ReportChannel> = listOf(
        NeteaseChannel,
        KuwoChannel,
        KugouChannel,
        QqChannel,
        MiguChannel,
    )

    fun of(source: Source): ReportChannel? = all.firstOrNull { it.source == source }

    /** 网易云：实测唯一一条匿名就能回 200 的。 */
    private object NeteaseChannel : ReportChannel {
        override val source = Source.NETEASE
        override val note = "已实测：接口回 code 200，登录后记账到你的账号"

        override suspend fun submit(cookie: String, batch: List<Scrobble>): ChannelResult =
            withContext(Dispatchers.IO) {
                val logs = JSONArray()
                batch.forEach { s ->
                    logs.put(
                        JSONObject().apply {
                            put("action", if (s.completed) "songend" else "play")
                            put(
                                "json",
                                JSONObject().apply {
                                    put("id", s.songId)
                                    put("songid", s.songId)
                                    put("song", s.title)
                                    put("artist", s.artist)
                                    put("album", s.album)
                                    put("duration", s.durationSec)
                                    put("playTime", s.playedSec)
                                    put("download", 0)
                                    // 官方网页播放器传的是来源标记，空串表示站内
                                    put("source", "")
                                    put("type", "song")
                                },
                            )
                        },
                    )
                }
                val form = mutableMapOf("logs" to logs.toString())
                cookieValue(cookie, "__csrf")?.let { form["csrf_token"] = it }
                val resp = Http.postForm(
                    url = "$BASE/weblog",
                    form = form,
                    headers = mapOf("Referer" to "https://music.163.com/"),
                    cookie = cookie,
                )
                val code = runCatching { JSONObject(resp.body).optInt("code", -1) }.getOrDefault(-1)
                if (resp.code == 200 && code == 200) {
                    ChannelResult(true, "已上报 ${batch.size} 条", resp.code)
                } else {
                    ChannelResult(false, "服务端返回 code=$code", resp.code)
                }
            }

        const val BASE = "https://music.163.com/api/feedback"
    }

    /**
     * 酷我：端点确实存在，但 `www.kuwo.cn/api/www/...` 这一族要求 `csrf` 头与
     * `kw_token` Cookie 配对，配对不上就统一回 "The request is illegal!"。
     * 我们抓的登录 Cookie 里带 `kw_token`，所以真机上大概率能过。
     */
    private object KuwoChannel : ReportChannel {
        override val source = Source.KUWO
        override val note = "端点已确认存在，需账号 Cookie 里的 kw_token 配对，未在真机验证"

        override suspend fun submit(cookie: String, batch: List<Scrobble>): ChannelResult =
            withContext(Dispatchers.IO) {
                val token = cookieValue(cookie, "kw_token")
                if (token.isNullOrBlank()) {
                    return@withContext ChannelResult(false, "Cookie 里没有 kw_token，酷我网页 API 一律拒绝")
                }
                var ok = 0
                var lastDetail = ""
                batch.forEach { s ->
                    val resp = Http.postForm(
                        url = "https://www.kuwo.cn/api/www/play/record",
                        form = mapOf(
                            "rid" to s.songId,
                            "time" to s.playedSec.toString(),
                            "duration" to s.durationSec.toString(),
                            "type" to "1",
                        ),
                        headers = mapOf(
                            "Referer" to "https://www.kuwo.cn/",
                            "csrf" to token,
                        ),
                        cookie = cookie,
                    )
                    val success = runCatching {
                        JSONObject(resp.body).optBoolean("success")
                    }.getOrDefault(false)
                    if (success) {
                        ok++
                    } else {
                        lastDetail = runCatching {
                            JSONObject(resp.body).optString("message")
                        }.getOrDefault("HTTP ${resp.code}")
                    }
                }
                if (ok == batch.size) {
                    ChannelResult(true, "已上报 $ok 条", 200)
                } else {
                    ChannelResult(false, lastDetail.ifBlank { "全部被拒" })
                }
            }
    }

    /** 酷狗：`t.kugou.com/v2/report/play` 存在，缺的是 hash/album_id/mid 与登录态。 */
    private object KugouChannel : ReportChannel {
        override val source = Source.KUGOU
        override val note = "端点已确认存在（err_code 35001），需登录态与 album_id，未在真机验证"

        override suspend fun submit(cookie: String, batch: List<Scrobble>): ChannelResult =
            withContext(Dispatchers.IO) {
                val mid = cookieValue(cookie, "kg_mid")
                if (mid.isNullOrBlank()) {
                    return@withContext ChannelResult(false, "Cookie 里没有 kg_mid，酷狗上报缺设备标识")
                }
                var ok = 0
                var lastDetail = ""
                batch.forEach { s ->
                    val resp = Http.postForm(
                        url = "https://t.kugou.com/v2/report/play",
                        form = mapOf(
                            "hash" to s.songId,
                            "album_id" to s.extra.ifBlank { "0" },
                            "duration" to s.durationSec.toString(),
                            "playtime" to s.playedSec.toString(),
                            "mid" to mid,
                            "userid" to "0",
                        ),
                        headers = mapOf("Referer" to "https://www.kugou.com/"),
                        cookie = cookie,
                    )
                    val err = runCatching { JSONObject(resp.body).optInt("err_code", -1) }.getOrDefault(-1)
                    if (resp.code == 200 && err == 0) {
                        ok++
                    } else {
                        lastDetail = "err_code=$err"
                    }
                }
                if (ok == batch.size) {
                    ChannelResult(true, "已上报 $ok 条", 200)
                } else {
                    ChannelResult(false, lastDetail.ifBlank { "全部被拒" })
                }
            }
    }

    /**
     * QQ 音乐：`musicu.fcg` 网关通，但 `subcode 860100001` 是它给「无有效登录态」的
     * 统一应答，所以模块名对不对在匿名下根本分辨不出来。等真机带 `qm_keyst` 跑一次
     * 诊断就能确定。
     */
    private object QqChannel : ReportChannel {
        override val source = Source.QQ
        override val note = "网关通，模块名待真机确认（subcode 860100001 是未登录统一应答）"

        override suspend fun submit(cookie: String, batch: List<Scrobble>): ChannelResult =
            withContext(Dispatchers.IO) {
                val uin = cookieValue(cookie, "uin")
                    ?: cookieValue(cookie, "wxuin")
                    ?: return@withContext ChannelResult(false, "Cookie 里没有 uin，QQ 音乐上报必须带账号")
                var ok = 0
                var lastDetail = ""
                batch.forEach { s ->
                    val body = JSONObject().apply {
                        put(
                            "comm",
                            JSONObject().apply {
                                put("ct", 11)
                                put("cv", 1003006)
                                put("v", 1003006)
                                put("uin", uin)
                                put("format", "json")
                            },
                        )
                        put(
                            "req",
                            JSONObject().apply {
                                put("module", "music.musicasset.PlayReportWrite")
                                put("method", "ReportPlayFreq")
                                put("param", JSONObject().apply {
                                    put("uin", uin)
                                    put("songmid", s.songId)
                                    put("playtime", s.playedSec)
                                    put("songtype", 0)
                                    put("albumid", s.extra.ifBlank { "0" })
                                })
                            },
                        )
                    }
                    val resp = Http.postJson(
                        url = "https://u.y.qq.com/cgi-bin/musicu.fcg",
                        json = body.toString(),
                        headers = mapOf("Referer" to "https://y.qq.com/"),
                        cookie = cookie,
                    )
                    val reqCode = runCatching {
                        JSONObject(resp.body).optJSONObject("req")?.optInt("code", -1) ?: -1
                    }.getOrDefault(-1)
                    if (reqCode == 0) {
                        ok++
                    } else {
                        val sub = runCatching {
                            JSONObject(resp.body).optJSONObject("req")?.optInt("subcode", -1) ?: -1
                        }.getOrDefault(-1)
                        lastDetail = "code=$reqCode subcode=$sub"
                    }
                }
                if (ok == batch.size) {
                    ChannelResult(true, "已上报 $ok 条", 200)
                } else {
                    ChannelResult(false, lastDetail.ifBlank { "全部被拒" })
                }
            }
    }

    /**
     * 咪咕：不装样子。
     *
     * `app.c.nf.migu.cn/MIGUM2.0`、`MIGUM3.0`、`music.migu.cn/v3/api/...` 三条路
     * 全都回 `{"code":"299996","info":"路由请求不支持"}`，说明公开网关没有暴露播放上报。
     * 与其瞎猜一个地址发出去装作成功，不如明确告诉用户这里同步不了。
     */
    private object MiguChannel : ReportChannel {
        override val source = Source.MIGU
        override val note = "暂无可用路由：公开网关全部 299996，咪咕侧的播放记录同步不了"

        override suspend fun submit(cookie: String, batch: List<Scrobble>): ChannelResult =
            ChannelResult(false, "咪咕没有公开的播放上报接口，这条只能留在本机")
    }

    /** 从 Cookie 串里取单个键。 */
    internal fun cookieValue(cookie: String?, key: String): String? {
        if (cookie.isNullOrBlank()) return null
        return cookie.split(';')
            .map { it.trim() }
            .firstOrNull { it.substringBefore('=').trim() == key }
            ?.substringAfter('=', "")
            ?.takeIf { it.isNotBlank() }
    }

    /** 极简 HTTP：上报是 fire-and-forget，不需要连接池与重定向跟随。 */
    internal object Http {

        data class Resp(val code: Int, val body: String)

        fun postForm(
            url: String,
            form: Map<String, String>,
            headers: Map<String, String> = emptyMap(),
            cookie: String? = null,
        ): Resp = send(url, encodeForm(form), "application/x-www-form-urlencoded", headers, cookie)

        fun postJson(
            url: String,
            json: String,
            headers: Map<String, String> = emptyMap(),
            cookie: String? = null,
        ): Resp = send(url, json, "application/json", headers, cookie)

        private fun encodeForm(form: Map<String, String>): String =
            form.entries.joinToString("&") { (k, v) ->
                URLEncoder.encode(k, "UTF-8") + "=" + URLEncoder.encode(v, "UTF-8")
            }

        private fun send(
            url: String,
            body: String,
            contentType: String,
            headers: Map<String, String>,
            cookie: String?,
        ): Resp = runCatching {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                readTimeout = 12_000
                doOutput = true
                instanceFollowRedirects = false
                setRequestProperty("Content-Type", contentType)
                setRequestProperty("User-Agent", UA)
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
                if (!cookie.isNullOrBlank()) setRequestProperty("Cookie", cookie)
            }
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val text = runCatching {
                (if (code in 200..299) conn.inputStream else conn.errorStream)
                    ?.bufferedReader()?.use { it.readText() }
            }.getOrNull().orEmpty()
            conn.disconnect()
            Resp(code, text.take(600))
        }.getOrElse { Resp(0, it.message ?: "网络异常") }

        private const val UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
    }
}
