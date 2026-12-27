package com.re.music.data.lastfm

import androidx.core.content.edit
import android.content.Context
import com.re.music.data.Track
import com.re.music.data.net.Http
import java.io.File
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Last.fm 凭证存储、签名请求与失败暂存队列（本地歌与在线歌通用）。 */
class LastFmClient(private val context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("lastfm_prefs", Context.MODE_PRIVATE)
    private val queueFile: File get() = File(context.applicationContext.filesDir, "lastfm_queue.json")

    var apiKey: String
        get() = prefs.getString("api_key", "") ?: ""
        set(v) { prefs.edit { putString("api_key", v.trim()) } }

    var apiSecret: String
        get() = prefs.getString("api_secret", "") ?: ""
        set(v) { prefs.edit { putString("api_secret", v.trim()) } }

    var sessionKey: String
        get() = prefs.getString("session_key", "") ?: ""
        set(v) { prefs.edit { putString("session_key", v.trim()) } }

    var username: String
        get() = prefs.getString("username", "") ?: ""
        set(v) { prefs.edit { putString("username", v.trim()) } }

    var enabled: Boolean
        get() = prefs.getBoolean("enabled", false)
        set(v) { prefs.edit { putBoolean("enabled", v) } }

    val isReady: Boolean get() = apiKey.isNotBlank() && apiSecret.isNotBlank() && sessionKey.isNotBlank()

    fun clearSession() {
        prefs.edit { remove("session_key"); remove("username") }
    }

    private fun urlEncode(s: String) = URLEncoder.encode(s, "UTF-8")

    suspend fun requestToken(): String = withContext(Dispatchers.IO) {
        val signed = LastFmModel.signedParams(apiKey, apiSecret, "", "auth.getToken")
        val qs = LastFmModel.queryString(signed)
        val resp = Http.execute("$API_URL?$qs", method = "GET", tier = Http.Tier.AUTH)
        val json = JSONObject(resp.text)
        if (json.has("error")) error("Last.fm 错误 ${json.optInt("error")}：${json.optString("message")}")
        val token = json.optString("token").trim()
        if (token.isBlank()) error("Last.fm 未返回 token（HTTP ${resp.code}）")
        token
    }

    fun authUrl(token: String): String =
        "https://www.last.fm/api/auth/?api_key=${urlEncode(apiKey)}&token=${urlEncode(token)}"

    suspend fun fetchSession(token: String): Pair<String, String> = withContext(Dispatchers.IO) {
        val signed = LastFmModel.signedParams(apiKey, apiSecret, "", "auth.getSession", mapOf("token" to token))
        val qs = LastFmModel.queryString(signed)
        val resp = Http.execute("$API_URL?$qs", method = "GET", tier = Http.Tier.AUTH)
        val json = JSONObject(resp.text)
        if (json.has("error")) error("Last.fm 授权未完成或已取消：${json.optString("message")}")
        val session = json.optJSONObject("session") ?: error("返回缺少 session 字段")
        val sk = session.optString("key").trim()
        val name = session.optString("name").trim()
        require(sk.isNotBlank()) { "Last.fm 返回 session key 为空" }
        sessionKey = sk
        username = name
        enabled = true
        Pair(sk, name)
    }

    suspend fun reportNowPlaying(title: String, artist: String, album: String) = withContext(Dispatchers.IO) {
        val params = mutableMapOf("artist" to artist, "track" to title)
        if (album.isNotBlank()) params["album"] = album
        runCatching { postSigned("track.updateNowPlaying", params) }
    }

    suspend fun reportScrobble(title: String, artist: String, album: String, timestampSec: Long, persistOnFail: Boolean = true) =
        withContext(Dispatchers.IO) {
            val params = mutableMapOf(
                "artist" to artist,
                "track" to title,
                "timestamp" to timestampSec.toString(),
            )
            if (album.isNotBlank()) params["album"] = album
            val ok = runCatching { postSigned("track.scrobble", params); true }.getOrDefault(false)
            if (!ok && persistOnFail) enqueue("track.scrobble", params)
            flushQueueAsyncOnlyLocal()
        }

    fun enqueue(method: String, params: Map<String, String>) {
        synchronized(queueLock) {
            val arr = readQueue()
            arr.put(JSONObject().put("method", method).put("params", JSONObject(params)).put("ts", System.currentTimeMillis()))
            val trimmed = JSONArray()
            val start = (arr.length() - MAX_QUEUE).coerceAtLeast(0)
            for (i in start until arr.length()) trimmed.put(arr.getJSONObject(i))
            writeQueue(trimmed)
        }
    }

    /** 从队列重试最多 8 条未超 7 天的暂存 scrobble（每次 tick 顺带触发一次，成功一条清一条）。 */
    fun retryPending(maxCount: Int = 8): Int {
        if (!isReady) return 0
        var sent = 0
        synchronized(queueLock) {
            val arr = readQueue()
            if (arr.length() == 0) return 0
            val remaining = JSONArray()
            val now = System.currentTimeMillis()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                if (now - o.optLong("ts", 0L) > 7L * 24 * 3600 * 1000L) continue // 超 7 天丢弃防时间戳过旧
                val method = o.optString("method")
                val pObj = o.optJSONObject("params") ?: continue
                val params = mutableMapOf<String, String>()
                val keys = pObj.keys()
                while (keys.hasNext()) { val k = keys.next(); params[k] = pObj.optString(k) }
                val success = if (sent < maxCount) {
                    runCatching { postSigned(method, params); sent++; true }.getOrDefault(false)
                } else true
                if (!success) remaining.put(o)
            }
            writeQueue(remaining)
        }
        return sent
    }

    private fun flushQueueAsyncOnlyLocal() {
        // 队列补发由 PlaybackService 的定时 tick 调 retryPending 触发，避免单次上报失败引发重试风暴
    }

    private fun postSigned(method: String, params: Map<String, String>) {
        require(apiKey.isNotBlank() && apiSecret.isNotBlank() && sessionKey.isNotBlank()) { "Last.fm 尚未授权" }
        val signed = LastFmModel.signedParams(apiKey, apiSecret, sessionKey, method, params)
        val body = LastFmModel.formBody(signed).toByteArray(Charsets.UTF_8)
        val resp = Http.execute(
            API_URL,
            method = "POST",
            tier = Http.Tier.REPORT,
            headers = mapOf("Content-Type" to "application/x-www-form-urlencoded"),
            contentType = "application/x-www-form-urlencoded",
            body = body,
        )
        val text = resp.text
        if (resp.code !in 200..299) throw IllegalStateException("Last.fm HTTP ${resp.code}")
        val json = runCatching { JSONObject(text) }.getOrNull()
        if (json != null && json.has("error")) {
            throw IllegalStateException("Last.fm error ${json.optInt("error")}: ${json.optString("message")}")
        }
    }

    private fun readQueue(): JSONArray = runCatching {
        if (!queueFile.exists()) JSONArray() else JSONArray(queueFile.readText(Charsets.UTF_8))
    }.getOrDefault(JSONArray())

    private fun writeQueue(arr: JSONArray) {
        runCatching { queueFile.writeText(arr.toString(), Charsets.UTF_8) }
    }

    companion object {
        private const val API_URL = "https://ws.audioscrobbler.com/2.0/"
        private const val MAX_QUEUE = 200
        private val queueLock = Any()
    }
}
