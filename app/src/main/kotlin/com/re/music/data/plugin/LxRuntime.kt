package com.re.music.data.plugin

import android.util.Log
import app.cash.quickjs.QuickJs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.math.BigInteger
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.PublicKey
import java.security.spec.RSAPublicKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * 洛雪（LX）用户 API 运行时（v0.15.9）。
 *
 * 社区里分享的「洛雪音源」不是搜索源，只实现一个能力：给定某平台的歌曲信息，返回可直接播放的直链。
 * 所以这里做的不是我们原有的 `search/getUrl` 契约，而是把 LX 的 `lx` 全局对象在 QuickJS 里搭出来：
 * - `lx.on(EVENT_NAMES.request, handler)` 注册解析器
 * - `lx.request(url, options, cb)` 走宿主的同步 HTTP 桥
 * - `lx.send(EVENT_NAMES.inited, {...})` 在脚本加载时同步调用，用它判断脚本是否活着、声明了哪些平台
 *
 * 判定说明：
 * - **初始化**能拿到 `inited` → 脚本能加载、协议对得上；
 * - **直链**把 request 分发下去，等 Promise 落地。宿主 HTTP 是同步的，所以多数脚本会在同一次
 *   evaluate 里跑完；剩下要等微任务的，用多次 `evaluate("0")` 泵一下（泵不动就如实返回 null，
 *   不假装成功）。
 *
 * v0.15.9 补齐 `utils.crypto`：
 * - `aesEncrypt(buffer, mode, key, iv)` —— LX 原版就两种，`aes-128-cbc`（PKCS7）与 `aes-128-ecb`
 * - `rsaEncrypt(buffer, key)` —— LX 原版走 `RSA/ECB/NoPadding`，key 是去掉 PEM 头的公钥
 * - `md5(str)` —— 注意原版是 `md5(encodeURIComponent(str))`，不是裸 md5
 * - `buffer.from/bufToString`、`randomBytes` 都按真实字节处理（Uint8Array），不再返回字符串
 */
object LxRuntime {

    data class Init(val sources: List<String>, val name: String, val version: String, val error: String?)

    private interface HttpBridge {
        fun get(url: String, headersJson: String): String
        fun post(url: String, headersJson: String, body: String): String
    }

    private interface HostBridge {
        fun log(message: String): String
        fun md5(text: String): String
        fun b64encode(text: String): String
        fun b64decode(text: String): String
        fun random(size: Int): String
        fun aesEncrypt(dataB64: String, keyB64: String, ivB64: String, mode: String): String
        fun rsaEncrypt(dataB64: String, keyBody: String): String
    }

    /**
     * 一次脚本调用的「急停开关」。
     *
     * QuickJS 的 `evaluate` 是**阻塞**调用的：脚本里 `lx.request` 走到宿主 `get/post`，
     * 就是一个最多 20 秒的 `HttpURLConnection` 读。这种阻塞没有挂起点，
     * 协程的 `cancel()` 打不断它 —— 而 `Resolve` 的短窗口超时正是靠 cancel 收尾的，
     * 于是「超时了」的那次调用会一直挂在那里，`withContext` 又要等子协程跑完才返回，
     * 用户看到的还是两三层解析串成一次十几秒的等待。
     *
     * 这里的做法是把还开着的连接记下来，取消时**从别的线程直接 disconnect()**：
     * 读立刻抛 IOException → 脚本那层抛错 → `runCatching` 收住 → 调用在毫秒级返回。
     */
    private class CallGuard {
        @Volatile
        private var aborted = false

        private val open = java.util.Collections.newSetFromMap(
            java.util.concurrent.ConcurrentHashMap<HttpURLConnection, Boolean>(),
        )

        fun register(c: HttpURLConnection) {
            open.add(c)
            // 登记与 abort 之间有竞态：abort 先跑的话这里补一刀，
            // 否则这条连接会一直挂到 readTimeout
            if (aborted) runCatching { c.disconnect() }
        }

        fun unregister(c: HttpURLConnection) {
            open.remove(c)
        }

        fun abort() {
            aborted = true
            open.forEach { runCatching { it.disconnect() } }
        }
    }

    /** 在 QuickJS 里搭 lx 对象；按 LX 原版 preload 的语义实现。 */
    private val SHIM = """
        globalThis.__lxInited = null;
        globalThis.__lxResult = null;
        globalThis.__lxError = null;
        (function () {
          var B64 = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/';
          function bytesToB64(bytes) {
            var out = '';
            for (var i = 0; i < bytes.length; i += 3) {
              var b0 = bytes[i];
              var b1 = (i + 1 < bytes.length) ? bytes[i + 1] : 0;
              var b2 = (i + 2 < bytes.length) ? bytes[i + 2] : 0;
              out += B64[b0 >> 2];
              out += B64[((b0 & 3) << 4) | (b1 >> 4)];
              out += (i + 1 < bytes.length) ? B64[((b1 & 15) << 2) | (b2 >> 6)] : '=';
              out += (i + 2 < bytes.length) ? B64[b2 & 63] : '=';
            }
            return out;
          }
          function b64ToBytes(text) {
            text = String(text || '').replace(/[^A-Za-z0-9+/=]/g, '');
            var out = [];
            for (var i = 0; i < text.length; i += 4) {
              var c0 = B64.indexOf(text[i]);
              var c1 = B64.indexOf(text[i + 1]);
              var c2 = text[i + 2] === '=' || text[i + 2] === undefined ? -1 : B64.indexOf(text[i + 2]);
              var c3 = text[i + 3] === '=' || text[i + 3] === undefined ? -1 : B64.indexOf(text[i + 3]);
              if (c0 < 0 || c1 < 0) break;
              out.push((c0 << 2) | (c1 >> 4));
              if (c2 >= 0) out.push(((c1 & 15) << 4) | (c2 >> 2));
              if (c3 >= 0) out.push(((c2 & 3) << 6) | c3);
            }
            return new Uint8Array(out);
          }
          function utf8ToBytes(str) {
            var out = [];
            for (var i = 0; i < str.length; i++) {
              var code = str.charCodeAt(i);
              if (code < 0x80) out.push(code);
              else if (code < 0x800) {
                out.push(0xc0 | (code >> 6));
                out.push(0x80 | (code & 0x3f));
              } else if (code >= 0xd800 && code <= 0xdbff && i + 1 < str.length) {
                var next = str.charCodeAt(i + 1);
                var cp = 0x10000 + ((code - 0xd800) << 10) + (next - 0xdc00);
                i++;
                out.push(0xf0 | (cp >> 18));
                out.push(0x80 | ((cp >> 12) & 0x3f));
                out.push(0x80 | ((cp >> 6) & 0x3f));
                out.push(0x80 | (cp & 0x3f));
              } else {
                out.push(0xe0 | (code >> 12));
                out.push(0x80 | ((code >> 6) & 0x3f));
                out.push(0x80 | (code & 0x3f));
              }
            }
            return new Uint8Array(out);
          }
          function bytesToUtf8(bytes) {
            var out = '';
            for (var i = 0; i < bytes.length; ) {
              var b = bytes[i];
              if (b < 0x80) { out += String.fromCharCode(b); i += 1; }
              else if (b < 0xe0) { out += String.fromCharCode(((b & 0x1f) << 6) | (bytes[i + 1] & 0x3f)); i += 2; }
              else if (b < 0xf0) { out += String.fromCharCode(((b & 0x0f) << 12) | ((bytes[i + 1] & 0x3f) << 6) | (bytes[i + 2] & 0x3f)); i += 3; }
              else {
                var cp = ((b & 0x07) << 18) | ((bytes[i + 1] & 0x3f) << 12) | ((bytes[i + 2] & 0x3f) << 6) | (bytes[i + 3] & 0x3f);
                cp -= 0x10000;
                out += String.fromCharCode(0xd800 + (cp >> 10), 0xdc00 + (cp & 0x3ff));
                i += 4;
              }
            }
            return out;
          }
          function toBytes(value) {
            if (!value) return new Uint8Array(0);
            if (typeof value === 'string') return utf8ToBytes(value);
            if (value instanceof Uint8Array) return value;
            if (typeof value.length === 'number') {
              var arr = new Uint8Array(value.length);
              for (var i = 0; i < value.length; i++) arr[i] = value[i] & 0xff;
              return arr;
            }
            return new Uint8Array(0);
          }
          var handlers = {};
          function doRequest(url, options, cb) {
            try {
              var o = options || {};
              var method = String(o.method || 'GET').toUpperCase();
              var body = o.body;
              if (body && typeof body !== 'string') body = JSON.stringify(body);
              var headersJson = JSON.stringify(o.headers || {});
              var text = method === 'GET'
                ? http.get(url, headersJson)
                : http.post(url, headersJson, body || '');
              var parsed = text;
              try { parsed = JSON.parse(text); } catch (e) {}
              cb(null, { statusCode: 200, headers: {}, body: parsed });
            } catch (e) {
              cb(e && e.message ? e : new Error(String(e)), null);
            }
            return { aborted: false, abort: function () {} };
          }
          var buffer = {
            from: function (input, encoding) {
              if (typeof input === 'string') {
                if (encoding === 'base64') return b64ToBytes(input);
                if (encoding === 'hex') {
                  var pairs = String(input).match(/[0-9a-fA-F]{2}/g) || [];
                  return new Uint8Array(pairs.map(function (h) { return parseInt(h, 16); }));
                }
                return utf8ToBytes(input);
              }
              return toBytes(input);
            },
            bufToString: function (buf, encoding) {
              var bytes = toBytes(buf);
              if (encoding === 'base64') return bytesToB64(bytes);
              if (encoding === 'hex') {
                var out = '';
                for (var i = 0; i < bytes.length; i++) out += (bytes[i] < 16 ? '0' : '') + bytes[i].toString(16);
                return out;
              }
              return bytesToUtf8(bytes);
            }
          };
          var utils = {
            crypto: {
              aesEncrypt: function (data, mode, key, iv) {
                var dataB64 = buffer.bufToString(toBytes(data), 'base64');
                var keyB64 = buffer.bufToString(toBytes(key), 'base64');
                var ivB64 = iv ? buffer.bufToString(toBytes(iv), 'base64') : '';
                return b64ToBytes(host.aesEncrypt(dataB64, keyB64, ivB64, String(mode)));
              },
              rsaEncrypt: function (data, key) {
                if (typeof key !== 'string') throw new Error('Invalid RSA key');
                var body = key
                  .replace(/-----BEGIN [A-Z ]*KEY-----/g, '')
                  .replace(/-----END [A-Z ]*KEY-----/g, '')
                  .replace(/[^A-Za-z0-9+/=]/g, '');
                return b64ToBytes(host.rsaEncrypt(buffer.bufToString(toBytes(data), 'base64'), body));
              },
              randomBytes: function (size) {
                return b64ToBytes(host.random(size | 0));
              },
              md5: function (str) {
                if (typeof str !== 'string') throw new Error('param required a string');
                return host.md5(encodeURIComponent(str));
              }
            },
            buffer: buffer,
            zlib: { inflate: function (x) { return x; }, deflate: function (x) { return x; } }
          };
          globalThis.lx = {
            version: 2,
            env: 'mobile',
            EVENT_NAMES: { request: 'request', inited: 'inited', updateAlert: 'updateAlert' },
            on: function (event, handler) { handlers[event] = handler; },
            send: function (event, data) {
              if (event === 'inited') globalThis.__lxInited = data;
            },
            request: doRequest,
            utils: utils
          };
          globalThis.__lxDispatch = function (source, action, infoJson) {
            var handler = handlers['request'];
            if (!handler) { globalThis.__lxError = '脚本没有注册 request 处理器'; return; }
            var info = {};
            try { info = JSON.parse(infoJson); } catch (e) {}
            try {
              var result = handler({ source: source, action: action, info: info });
              Promise.resolve(result).then(
                function (v) {
                  globalThis.__lxResult = (typeof v === 'string' ? v : JSON.stringify(v));
                },
                function (e) {
                  globalThis.__lxError = String(e && e.message ? e.message : e);
                }
              );
            } catch (e) {
              globalThis.__lxError = String(e && e.message ? e.message : e);
            }
          };
        })();
    """.trimIndent()

    // ---------- 初始化 ----------

    suspend fun init(code: String): Init = withContext(Dispatchers.IO) {
        runCatching {
            newContext(code, CallGuard()).use { js ->
                val raw = js.evaluate("JSON.stringify(globalThis.__lxInited)") as? String
                readInit(raw)
            }
        }.getOrElse { Init(emptyList(), "", "", it.message ?: "脚本初始化异常") }
    }

    /** 单平台直链解析；返回 http(s) 地址或 null。 */
    suspend fun resolve(
        code: String,
        source: String,
        musicInfoJson: String,
        quality: String = "320k",
    ): String? = withContext(Dispatchers.IO) {
        val guard = CallGuard()
        // 协程被取消（Resolve 的短窗口用完、或用户换了一首）时走这里：
        // invokeOnCompletion 在取消的瞬间同步执行，disconnect 掉在等的那条连接，
        // 把「阻塞的脚本」变成「立刻抛错」。正常完成时 cause 为 null，不动它。
        val hook = coroutineContext.job.invokeOnCompletion { cause ->
            if (cause != null) guard.abort()
        }
        try {
            runCatching {
                newContext(code, guard).use { js ->
                    val info = JSONObject()
                        .put("musicInfo", JSONObject(musicInfoJson))
                        .put("type", quality)
                    js.evaluate("__lxDispatch(${JSONObject.quote(source)}, 'musicUrl', ${JSONObject.quote(info.toString())})")
                    repeat(120) {
                        val url = (js.evaluate("String(globalThis.__lxResult || '')") as? String).orEmpty()
                        if (url.startsWith("http")) return@use url
                        if ((js.evaluate("String(globalThis.__lxError || '')") as? String).orEmpty().isNotBlank()) {
                            return@use null
                        }
                        js.evaluate("0")
                        Thread.sleep(2)
                    }
                    val url = (js.evaluate("String(globalThis.__lxResult || '')") as? String).orEmpty()
                    url.takeIf { it.startsWith("http") }
                }
            }.getOrNull()
        } finally {
            hook.dispose()
            guard.abort()
        }
    }

    private fun readInit(raw: String?): Init {
        if (raw.isNullOrBlank() || raw == "null") {
            return Init(emptyList(), "", "", "脚本没发 inited（协议不匹配或脚本报错）")
        }
        return runCatching {
            val json = JSONObject(raw)
            val sources = json.optJSONObject("sources")?.keys()?.asSequence()?.toList().orEmpty()
            Init(sources, "", "", null)
        }.getOrElse { Init(emptyList(), "", "", "inited 内容解析失败") }
    }

    private fun newContext(code: String, guard: CallGuard): QuickJs {
        val js = QuickJs.create()
        js.set("http", HttpBridge::class.java, object : HttpBridge {
            override fun get(url: String, headersJson: String): String =
                request("GET", url, headersJson, null, guard)
            override fun post(url: String, headersJson: String, body: String): String =
                request("POST", url, headersJson, body, guard)
        })
        js.set("host", HostBridge::class.java, object : HostBridge {
            override fun log(message: String): String {
                Log.d("RemusicLx", message)
                return ""
            }

            override fun md5(text: String): String =
                MessageDigest.getInstance("MD5").digest(text.toByteArray())
                    .joinToString("") { "%02x".format(it) }

            override fun b64encode(text: String): String =
                Base64.getEncoder().encodeToString(text.toByteArray())

            override fun b64decode(text: String): String =
                runCatching { String(Base64.getDecoder().decode(text)) }.getOrDefault("")

            override fun random(size: Int): String {
                val bytes = ByteArray(size.coerceIn(1, 64))
                java.security.SecureRandom().nextBytes(bytes)
                return Base64.getEncoder().encodeToString(bytes)
            }

            /** LX 原版只两种：`aes-128-cbc`（PKCS7）与 `aes-128-ecb`（provider 默认即 PKCS5/ECB）。 */
            override fun aesEncrypt(dataB64: String, keyB64: String, ivB64: String, mode: String): String {
                val data = Base64.getDecoder().decode(dataB64)
                val key = SecretKeySpec(Base64.getDecoder().decode(keyB64), "AES")
                val cipher = when (mode) {
                    "aes-128-cbc" -> Cipher.getInstance("AES/CBC/PKCS5Padding").apply {
                        init(Cipher.ENCRYPT_MODE, key, IvParameterSpec(Base64.getDecoder().decode(ivB64)))
                    }
                    "aes-128-ecb" -> Cipher.getInstance("AES/ECB/PKCS5Padding").apply {
                        init(Cipher.ENCRYPT_MODE, key)
                    }
                    else -> throw IllegalArgumentException("不支持的 AES 模式：$mode")
                }
                return Base64.getEncoder().encodeToString(cipher.doFinal(data))
            }

            override fun rsaEncrypt(dataB64: String, keyBody: String): String {
                val data = Base64.getDecoder().decode(dataB64)
                val publicKey = parseRsaPublicKey(keyBody)
                val blockSize = ((publicKey as java.security.interfaces.RSAPublicKey).modulus.bitLength() + 7) / 8
                // LX 原版是 NoPadding：只有调用方已经把明文补满整块时才是 raw RSA，否则用 PKCS1 才解得出
                if (data.size == blockSize) {
                    runCatching {
                        Cipher.getInstance("RSA/ECB/NoPadding").apply { init(Cipher.ENCRYPT_MODE, publicKey) }
                            .doFinal(data)
                    }.onSuccess { return Base64.getEncoder().encodeToString(it) }
                }
                val fallback = Cipher.getInstance("RSA/ECB/PKCS1Padding").apply {
                    init(Cipher.ENCRYPT_MODE, publicKey)
                }
                return Base64.getEncoder().encodeToString(fallback.doFinal(data))
            }
        })
        js.evaluate(SHIM, "lx-shim.js")
        js.evaluate(code, "lx-source.js")
        return js
    }

    // ---------- RSA 公钥解析（X.509 优先，退回 PKCS#1） ----------

    private fun parseRsaPublicKey(body: String): PublicKey {
        val clean = body.replace(Regex("[^A-Za-z0-9+/=]"), "")
        val bytes = Base64.getDecoder().decode(clean)
        runCatching {
            return KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(bytes))
        }
        // PKCS#1：SEQUENCE { INTEGER modulus, INTEGER exponent }
        val contentStart = derContentStart(bytes)
        val (modulus, next) = derInteger(bytes, contentStart)
        val (exponent, _) = derInteger(bytes, next)
        return KeyFactory.getInstance("RSA").generatePublic(RSAPublicKeySpec(modulus, exponent))
    }

    private fun derContentStart(bytes: ByteArray): Int {
        var pos = 0
        check(bytes[pos] == 0x30.toByte()) { "不是 DER SEQUENCE" }
        pos++
        var len = bytes[pos].toInt() and 0xff
        pos++
        if (len and 0x80 != 0) {
            val count = len and 0x7f
            len = 0
            repeat(count) {
                len = (len shl 8) or (bytes[pos].toInt() and 0xff)
                pos++
            }
        }
        return pos
    }

    private fun derInteger(bytes: ByteArray, start: Int): Pair<BigInteger, Int> {
        var pos = start
        check(bytes[pos] == 0x02.toByte()) { "不是 DER INTEGER" }
        pos++
        var len = bytes[pos].toInt() and 0xff
        pos++
        if (len and 0x80 != 0) {
            val count = len and 0x7f
            len = 0
            repeat(count) {
                len = (len shl 8) or (bytes[pos].toInt() and 0xff)
                pos++
            }
        }
        var value = bytes.copyOfRange(pos, pos + len)
        if (value.isNotEmpty() && value[0] == 0.toByte()) value = value.copyOfRange(1, value.size)
        // 必须走正数构造：去掉符号字节后首字节常带 0x80，直接 BigInteger(bytes) 会变负数
        return BigInteger(1, value) to (pos + len)
    }

    private fun request(
        method: String,
        url: String,
        headersJson: String,
        body: String?,
        guard: CallGuard,
    ): String {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 10_000
            readTimeout = 10_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13)")
            runCatching { JSONObject(headersJson.ifBlank { "{}" }) }.getOrNull()?.let { headers ->
                headers.keys().forEach { key -> setRequestProperty(key, headers.optString(key)) }
            }
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            }
        }
        guard.register(connection)
        try {
            if (body != null) connection.outputStream.use { it.write(body.toByteArray()) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use(BufferedReader::readText).orEmpty()
            return text.take(512 * 1024)
        } finally {
            guard.unregister(connection)
        }
    }

    private inline fun <T> QuickJs.use(block: (QuickJs) -> T): T = try {
        block(this)
    } finally {
        runCatching { close() }
    }
}
