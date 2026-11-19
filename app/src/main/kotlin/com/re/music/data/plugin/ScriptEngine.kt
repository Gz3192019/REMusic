package com.re.music.data.plugin

import android.util.Log
import app.cash.quickjs.QuickJs
import com.re.music.data.online.OnlineSong
import com.re.music.data.online.Source
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Base64

/**
 * LX 式脚本沙箱。
 *
 * 每个脚本在自己的 QuickJS 上下文里跑，上下文里只注入两个对象：
 * - `http.get/post(url, headersJson[, body])` —— 唯一的网络出口，Kotlin 侧实现
 * - `host.log/md5/base64/now` —— 少量工具函数
 *
 * 除此之外脚本碰不到文件系统、Activity、播放器，也没有 `eval` 之外的路子开新连接。
 * 脚本约定两个函数：`search(keyword)` 和 `getUrl(song)`（见 [ScriptStore.EXAMPLE]）。
 */
object ScriptEngine {

    const val MAX_BODY_BYTES = 512 * 1024

    /** 脚本里能用的网络桥（接口不能继承别的接口，方法也不能重名 —— QuickJS 的绑定限制）。 */
    private interface HttpBridge {
        fun get(url: String, headersJson: String): String
        fun post(url: String, headersJson: String, body: String): String
    }

    private interface HostBridge {
        fun log(message: String): String
        fun md5(text: String): String
        fun base64(text: String): String
        fun now(): Double
    }

    suspend fun search(plugin: ScriptPlugin, keyword: String, limit: Int): List<OnlineSong> =
        withContext(Dispatchers.IO) {
            runScript(plugin) { js ->
                val result = js.evaluate("JSON.stringify(search(${JSONObject.quote(keyword)}) || [])")
                val arr = JSONArray(result as? String ?: "[]")
                buildList {
                    for (i in 0 until minOf(arr.length(), limit)) {
                        val item = arr.optJSONObject(i) ?: continue
                        val id = item.optString("id").ifBlank { continue }
                        add(
                            OnlineSong(
                                source = Source.PLUGIN,
                                // 结果 id 带上插件 id，解析直链时才能找回到哪个脚本
                                id = "${plugin.id}#$id",
                                title = item.optString("title").ifBlank { "未命名" },
                                artist = item.optString("artist").ifBlank { "未知歌手" },
                                album = item.optString("album").ifBlank { "未知专辑" },
                                durationMs = item.optLong("duration"),
                                extra = plugin.id,
                                coverUrl = item.optString("cover").orEmpty(),
                            ),
                        )
                    }
                }
            }.getOrDefault(emptyList())
        }

    suspend fun resolveUrl(plugin: ScriptPlugin, songJson: String): String? =
        withContext(Dispatchers.IO) {
            runScript(plugin) { js ->
                val raw = js.evaluate("getUrl(JSON.parse(${JSONObject.quote(songJson)}))")
                (raw as? String)?.trim()?.takeIf { it.startsWith("http") }
            }.getOrNull()
        }

    /** 建上下文 → 注入桥 → 跑脚本 → 执行 [block] → 关上下文；任何异常都吞成 null 交给调用方兜底。 */
    private fun <T> runScript(plugin: ScriptPlugin, block: (QuickJs) -> T): Result<T> = runCatching {
        val js = QuickJs.create()
        try {
            js.set("http", HttpBridge::class.java, object : HttpBridge {
                override fun get(url: String, headersJson: String): String =
                    request("GET", url, headersJson, null)

                override fun post(url: String, headersJson: String, body: String): String =
                    request("POST", url, headersJson, body)
            })
            js.set("host", HostBridge::class.java, object : HostBridge {
                override fun log(message: String): String {
                    Log.d("RemusicScript", "${plugin.name}: $message")
                    return ""
                }

                override fun md5(text: String): String =
                    MessageDigest.getInstance("MD5").digest(text.toByteArray())
                        .joinToString("") { "%02x".format(it) }

                override fun base64(text: String): String =
                    Base64.getEncoder().encodeToString(text.toByteArray())

                override fun now(): Double = System.currentTimeMillis().toDouble()
            })
            js.evaluate(plugin.code, "${plugin.id}.js")
            block(js)
        } finally {
            runCatching { js.close() }
        }
    }

    private fun request(method: String, url: String, headersJson: String, body: String?): String {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 10_000
            readTimeout = 10_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
            runCatching { JSONObject(headersJson.ifBlank { "{}" }) }.getOrNull()?.let { headers ->
                headers.keys().forEach { key -> setRequestProperty(key, headers.optString(key)) }
            }
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            }
        }
        if (body != null) connection.outputStream.use { it.write(body.toByteArray()) }

        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val text = stream?.bufferedReader()?.use(BufferedReader::readText).orEmpty()
        if (code !in 200..299) {
            Log.d("RemusicScript", "http $code $url")
        }
        return text.take(MAX_BODY_BYTES)
    }
}
