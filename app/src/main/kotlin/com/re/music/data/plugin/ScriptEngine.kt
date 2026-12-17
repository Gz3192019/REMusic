package com.re.music.data.plugin

import android.util.Log
import app.cash.quickjs.QuickJs
import com.re.music.data.net.Http
import com.re.music.data.online.OnlineSong
import com.re.music.data.online.Source
import com.re.music.quietly
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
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

    /**
     * 脚本里能用的网络桥（接口不能继承别的接口，方法也不能重名 —— QuickJS 的绑定限制）。
     *
     * [scriptHttpTag] 是给 R8 看的：它会把方法集完全相同的接口合并掉（和 LxRuntime 的
     * HttpBridge 签名一致），合并后实现类会挂到另一个文件的接口上，绑定就错位了。
     * 名字必须和 LxRuntime 那个**不一样**，否则形状仍然相同。
     */
    private interface HttpBridge {
        fun get(url: String, headersJson: String): String
        fun post(url: String, headersJson: String, body: String): String
        fun scriptHttpTag(): String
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
        // 桥接口必须是接口（release 里 R8 会把只被一个类实现的接口合并掉，见 proguard-rules.pro）
        listOf(HttpBridge::class.java, HostBridge::class.java).firstOrNull { !it.isInterface }?.let {
            throw IllegalStateException("脚本运行环境被裁剪：${it.name} 不是接口（release 缺 keep 规则）")
        }
        val js = QuickJs.create()
        try {
            js.set("http", HttpBridge::class.java, object : HttpBridge {
                override fun scriptHttpTag(): String = "script"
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
            quietly { js.close() }
        }
    }

    private fun request(method: String, url: String, headersJson: String, body: String?): String {
        val headers = runCatching { JSONObject(headersJson.ifBlank { "{}" }) }.getOrNull()?.let { json ->
            buildMap { json.keys().forEach { key -> put(key, json.optString(key)) } }
        }.orEmpty()
        val resp = Http.execute(
            url = url,
            method = method,
            tier = Http.Tier.API,
            ua = Http.UA_WINDOWS,
            headers = headers,
            body = body?.toByteArray(),
            contentType = "application/x-www-form-urlencoded",
        )
        if (!resp.ok) {
            Log.d("RemusicScript", "http ${resp.code} $url")
        }
        return resp.text.take(MAX_BODY_BYTES)
    }
}
