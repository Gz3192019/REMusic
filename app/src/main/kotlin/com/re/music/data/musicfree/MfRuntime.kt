package com.re.music.data.musicfree

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import com.re.music.data.lyrics.LyricLine
import com.re.music.data.lyrics.LyricsLoader
import com.re.music.data.online.OnlineSong
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

/**
 * MusicFree 插件运行时：基于隔离 Android WebView（无文件/content 访问、拦截外部跳转）执行插件 JS。
 *
 * 为什么不用 QuickJS：MusicFree 插件大量依赖 async/Promise 微任务与 axios/cheerio，工程内 QuickJS 0.9.2
 * 未提供 executePendingJobs，无法驱动 Promise 链；WebView 原生具备完整 Promise 微任务队列与 DOMParser，
 * 也支持 setTimeout，配合自研 axios/cheerio shim 兼容主流 MusicFree 插件。
 *
 * 无状态对外 API（供 OnlineSearch 的 Source.PLUGIN 分支分流调用）：
 * - [searchAll] / [resolveUrl] / [getLyric]；以及设置页安装验证用 [validateAndInstall]。
 */
@SuppressLint("SetJavaScriptEnabled")
object MfRuntime {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioExecutor = Executors.newCachedThreadPool { r -> Thread(r, "MfHttpWorker").apply { isDaemon = true } }

    private class Session(
        val pluginId: String,
        val webView: WebView,
        val meta: MfModel.MfMeta,
        val sourceHash: Int,
        val mutex: Mutex = Mutex(),
    )

    private val sessionLock = Any()
    private val sessions = object : LinkedHashMap<String, Session>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Session>?): Boolean {
            val evict = size > 6
            if (evict && eldest != null) destroySessionAsync(eldest.value)
            return evict
        }
    }

    /** 原始 musicItem JSON 缓存（LRU 500 条）：取流时把完整对象（含音质/字段）回传给插件。 */
    private val rawCacheLock = Any()
    private val rawItemCache = object : LinkedHashMap<String, String>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean = size > 500
    }

    private val pendingMethods = java.util.concurrent.ConcurrentHashMap<String, CompletableDeferred<String>>()

    fun init(context: Context) {
        MfPluginStore.init(context)
    }

    fun invalidate(pluginId: String) {
        val old = synchronized(sessionLock) { sessions.remove(pluginId) }
        if (old != null) destroySessionAsync(old)
    }

    fun destroyAll() {
        val all = synchronized(sessionLock) { sessions.values.toList().also { sessions.clear() } }
        all.forEach { destroySessionAsync(it) }
    }

    private fun destroySessionAsync(s: Session) {
        mainHandler.post { runCatching { s.webView.destroy() } }
    }

    private fun quote(s: String): String = JSONObject.quote(s)

    // ---------------- 公共业务能力 ----------------

    suspend fun searchAll(keyword: String, limit: Int): List<OnlineSong> = coroutineScope {
        val enabled = runCatching { MfPluginStore.enabled() }.getOrDefault(emptyList())
        if (enabled.isEmpty()) return@coroutineScope emptyList()
        enabled.map { p ->
            async {
                runCatching { search(p, keyword, limit) }.getOrDefault(emptyList())
            }
        }.map { it.await() }.flatten()
    }

    suspend fun search(plugin: MfPlugin, keyword: String, limit: Int): List<OnlineSong> {
        if (!plugin.enabled) return emptyList()
        val session = sessionFor(plugin.id, plugin.codeHash())
        val args = JSONArray().put(keyword).put(1).put("music").toString()
        val raw = callMethod(session, "search", args)
        synchronized(rawCacheLock) {
            rawItemCache.putAll(MfModel.extractRawItems(plugin.id, raw))
        }
        return MfModel.parseSearchResult(plugin.id, raw, limit).songs.take(limit)
    }

    suspend fun resolveUrl(song: OnlineSong): String? {
        if (!MfModel.isMfExtra(song.extra)) return null
        val pluginId = MfModel.pluginIdOfExtra(song.extra)
        val plugin = MfPluginStore.find(pluginId) ?: return null
        if (!plugin.enabled) return null
        val session = sessionFor(plugin.id, plugin.codeHash())
        val itemStr = synchronized(rawCacheLock) { rawItemCache[song.id] } ?: MfModel.rebuildMusicItem(song)
        val itemObj = runCatching { JSONTokener(itemStr).nextValue() }.getOrNull() ?: return null
        val args = JSONArray().put(itemObj).put("standard").toString()
        val raw = callMethod(session, "getMediaSource", args)
        return MfModel.parseMediaUrl(raw)?.takeIf { MfModel.isPublicHttpUrl(it) }
    }

    suspend fun getLyric(song: OnlineSong): List<LyricLine> {
        if (!MfModel.isMfExtra(song.extra)) return emptyList()
        val pluginId = MfModel.pluginIdOfExtra(song.extra)
        val plugin = MfPluginStore.find(pluginId) ?: return emptyList()
        if (!plugin.enabled) return emptyList()
        val session = sessionFor(plugin.id, plugin.codeHash())
        if (session.meta.methods.isNotEmpty() && "getLyric" !in session.meta.methods) return emptyList()
        val itemStr = synchronized(rawCacheLock) { rawItemCache[song.id] } ?: MfModel.rebuildMusicItem(song)
        val itemObj = runCatching { JSONTokener(itemStr).nextValue() }.getOrNull() ?: return emptyList()
        val args = JSONArray().put(itemObj).toString()
        val raw = runCatching { callMethod(session, "getLyric", args) }.getOrDefault("")
        val lrcText = runCatching { MfModel.parseLyricText(raw) }.getOrDefault("")
        if (lrcText.isBlank()) return emptyList()
        return runCatching { LyricsLoader.parseText(lrcText) }.getOrDefault(emptyList())
    }

    /** 安装前在一次性沙箱里验证插件可执行、元信息合法且实现核心方法，通过后持久化。 */
    suspend fun validateAndInstall(code: String, originUrl: String): MfPlugin {
        val normalized = MfModel.normalizeSource(code)
        val tempId = "__verify_${UUID.randomUUID().toString().take(8)}"
        val session = createSessionOnMain(tempId, normalized)
        try {
            val meta = session.meta
            require("search" in meta.methods || meta.methods.isEmpty()) {
                "插件未实现 search 方法，不符合 MusicFree 插件规范"
            }
            if (meta.methods.isNotEmpty()) {
                require("getMediaSource" in meta.methods || "getLyric" in meta.methods) {
                    "插件缺少 getMediaSource / getLyric 方法"
                }
            }
            return MfPluginStore.upsert(meta, normalized, originUrl)
        } finally {
            destroySessionAsync(session)
        }
    }

    // ---------------- 内部会话与 JS 执行 ----------------

    private fun MfPlugin.codeHash(): Int {
        return MfPluginStore.codeOf(id).hashCode()
    }

    private suspend fun sessionFor(pluginId: String, sourceHash: Int): Session {
        synchronized(sessionLock) {
            val cached = sessions[pluginId]
            if (cached != null && cached.sourceHash == sourceHash) return cached
            if (cached != null) {
                sessions.remove(pluginId)
                destroySessionAsync(cached)
            }
        }
        val code = MfPluginStore.codeOf(pluginId) ?: error("插件源码不存在")
        val session = createSessionOnMain(pluginId, code, sourceHash)
        synchronized(sessionLock) { sessions[pluginId] = session }
        return session
    }

    private suspend fun createSessionOnMain(pluginId: String, rawSource: String, hash: Int = rawSource.hashCode()): Session =
        withContext(Dispatchers.Main) {
            val normalized = MfModel.normalizeSource(rawSource)
            val bridge = MfBridge()
            val webView = WebView(MfAppContextHolder.appContext ?: error("MfRuntime 未初始化")).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                settings.mediaPlaybackRequiresUserGesture = false
            }
            bridge.bind(webView, pluginId)
            webView.addJavascriptInterface(bridge, "MfBridge")
            val pageLoaded = CompletableDeferred<Unit>()
            webView.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true
                override fun onPageFinished(view: WebView?, url: String?) {
                    if (!pageLoaded.isCompleted) pageLoaded.complete(Unit)
                }
            }

            val html = "<!DOCTYPE html><html><head><meta charset='utf-8'></head><body><script>" +
                MfShim.SHIM_JS + "</script></body></html>"
            webView.loadDataWithBaseURL("https://sandbox.remusic.local/", html, "text/html", "utf-8", null)
            withTimeout(10_000) { pageLoaded.await() }

            val metaRaw = evalJsSync(webView, "window.__loadMfPlugin(${quote(normalized)})")
            val decoded = runCatching { JSONTokener(metaRaw).nextValue() as? String }.getOrNull().orEmpty()
            val obj = runCatching { JSONObject(decoded) }.getOrNull() ?: error("插件沙箱无有效响应")
            if (!obj.optBoolean("ok")) {
                webView.destroy()
                error("插件初始化失败：${obj.optString("error")}")
            }
            val meta = MfModel.parseMetaJson(decoded)
            Session(pluginId, webView, meta, hash)
        }

    private suspend fun callMethod(session: Session, method: String, argsJson: String): String =
        session.mutex.withLock {
            withTimeout(25_000) {
                val callId = UUID.randomUUID().toString()
                val deferred = CompletableDeferred<String>()
                pendingMethods[callId] = deferred
                try {
                    val js = "window.__callMfMethod(${quote(callId)}, ${quote(method)}, ${quote(argsJson)})"
                    withContext(Dispatchers.Main) { session.webView.evaluateJavascript(js, null) }
                    deferred.await()
                } finally {
                    pendingMethods.remove(callId)
                }
            }
        }

    private suspend fun evalJsSync(webView: WebView, js: String): String = suspendCancellableCoroutine { cont ->
        mainHandler.post {
            runCatching {
                webView.evaluateJavascript(js) { value -> cont.resumeWith(Result.success(value ?: "null")) }
            }.onFailure { cont.resumeWith(Result.failure(it)) }
        }
    }

    // ---------------- JS 桥（跑在 WebView JavaBridge 线程） ----------------

    class MfBridge {
        private var webViewRef: WebView? = null
        private var pluginIdRef: String = ""

        fun bind(wv: WebView, pluginId: String) {
            webViewRef = wv
            pluginIdRef = pluginId
        }

        @JavascriptInterface
        fun onMethodResult(callId: String, ok: Boolean, payload: String) {
            val d = pendingMethods.remove(callId) ?: return
            if (ok) d.complete(payload) else d.completeExceptionally(IllegalStateException(payload))
        }

        @JavascriptInterface
        fun httpFetch(callId: String, reqJson: String) {
            val wv = webViewRef ?: return
            ioExecutor.execute {
                var ok = false
                var payload = ""
                try {
                    val res = doHttp(reqJson)
                    ok = true
                    payload = res.toString()
                } catch (t: Throwable) {
                    payload = (t.message ?: t.toString()).take(300)
                }
                val finalOk = ok
                val finalPayload = payload
                wv.post {
                    runCatching {
                        wv.evaluateJavascript(
                            "window.__onHttpResult(${quote(callId)}, $finalOk, ${quote(finalPayload)})", null,
                        )
                    }
                }
            }
        }

        private fun doHttp(reqJson: String): JSONObject {
            val cfg = JSONObject(reqJson)
            val rawUrl = cfg.optString("url").trim()
            val params = cfg.opt("params")
            val paramsJson = if (params is JSONObject) params.toString() else params?.toString()
            val url = MfModel.appendQuery(rawUrl, paramsJson)
            require(MfModel.isPublicHttpUrl(url)) { "禁止访问非公开网络地址" }

            val method = cfg.optString("method", "GET").uppercase()
            val conn = URL(url).openConnection() as HttpURLConnection
            try {
                conn.requestMethod = when (method) {
                    "POST", "PUT", "DELETE", "PATCH", "HEAD", "GET" -> method
                    else -> "GET"
                }
                conn.connectTimeout = 12_000
                conn.readTimeout = 15_000
                conn.instanceFollowRedirects = true

                val headers = cfg.optJSONObject("headers")
                var contentTypeSet = false
                if (headers != null) {
                    val keys = headers.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        if (headers.isNull(k)) continue
                        val v = headers.optString(k)
                        if (k.equals("Accept-Encoding", ignoreCase = true)) continue // 统一由本层处理 gzip
                        conn.setRequestProperty(k, v)
                        if (k.equals("Content-Type", ignoreCase = true)) contentTypeSet = true
                    }
                }

                if (conn.requestMethod in setOf("POST", "PUT", "PATCH", "DELETE")) {
                    val data = cfg.opt("data")
                    if (data != null && data != JSONObject.NULL) {
                        val bytes = when (data) {
                            is String -> data.toByteArray(Charsets.UTF_8)
                            is JSONObject, is JSONArray -> {
                                if (!contentTypeSet) conn.setRequestProperty("Content-Type", "application/json")
                                data.toString().toByteArray(Charsets.UTF_8)
                            }
                            else -> data.toString().toByteArray(Charsets.UTF_8)
                        }
                        conn.doOutput = true
                        conn.setFixedLengthStreamingMode(bytes.size)
                        conn.outputStream.use { it.write(bytes) }
                    }
                }

                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                var bytes = stream?.use { it.readBytes() } ?: ByteArray(0)
                val encoding = conn.contentEncoding.orEmpty()
                if (bytes.isNotEmpty() && encoding.contains("gzip", ignoreCase = true)) {
                    bytes = runCatching { GZIPInputStream(ByteArrayInputStream(bytes)).use { it.readBytes() } }.getOrDefault(bytes)
                }

                val respHeaders = JSONObject()
                conn.headerFields?.forEach { (k, values) ->
                    if (k != null && values != null) respHeaders.put(k.lowercase(), values.firstOrNull().orEmpty())
                }

                val out = JSONObject()
                    .put("status", code)
                    .put("headers", respHeaders)
                if (cfg.optString("responseType") == "arraybuffer") {
                    out.put("arraybufferBase64", Base64.encodeToString(bytes, Base64.NO_WRAP))
                } else {
                    val text = bytes.toString(Charsets.UTF_8)
                    if (cfg.optString("responseType") == "text") {
                        out.put("data", text)
                    } else {
                        val parsed = runCatching { JSONTokener(text.trim()).nextValue() }.getOrNull()
                        out.put("data", when (parsed) {
                            is JSONObject, is JSONArray, is String, is Number, is Boolean -> parsed
                            else -> text
                        })
                    }
                }
                return out
            } finally {
                conn.disconnect()
            }
        }
    }

    private object MfAppContextHolder {
        @Volatile var appContext: Context? = null
    }

    fun attachAppContext(context: Context) {
        MfAppContextHolder.appContext = context.applicationContext
        MfPluginStore.init(context)
    }
}
