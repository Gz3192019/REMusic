package com.re.music.data.plugin

import android.util.Log
import app.cash.quickjs.QuickJs
import com.re.music.data.net.Http
import com.re.music.quietly
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.math.BigInteger
import java.net.HttpURLConnection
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

    /**
     * 脚本里的 `http.get/post` 桥。
     *
     * [lxHttpTag] 看着没意义，但必须留着：R8 会合并「方法集完全相同」的两个接口
     * （本文件和 ScriptEngine 的 HttpBridge 方法签名一模一样），合并后实现类被挂到
     * 另一个文件的接口上，`QuickJs.set(name, 接口, 实例)` 就绑到了没实现该接口的对象上。
     * 加一个名字不同的小方法把两者的形状区分开，R8 才没法把它们当成同一个。
     */
    private interface HttpBridge {
        fun get(url: String, headersJson: String): String
        fun post(url: String, headersJson: String, body: String): String
        fun lxHttpTag(): String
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
            if (aborted) quietly { c.disconnect() }
        }

        fun unregister(c: HttpURLConnection) {
            open.remove(c)
        }

        fun abort() {
            aborted = true
            open.forEach { quietly { it.disconnect() } }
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
          // ---------- 宿主标准对象（QuickJS 里没有，社区脚本却当它们存在） ----------
          // 社区源大量直接用 console.log / setTimeout / Buffer，这些在浏览器和 LX 客户端里都有，
          // 但裸 QuickJS 只给 ECMAScript 内建对象。缺一个就是 ReferenceError，
          // 表现是所有脚本「能加载、一解析就失败」——这正是「洛雪源全部失败」的主因。
          function argText(args) {
            var out = [];
            for (var i = 0; i < args.length; i++) {
              var v = args[i];
              if (typeof v === 'string') out.push(v);
              else {
                try { out.push(JSON.stringify(v)); } catch (e) { out.push(String(v)); }
              }
            }
            return out.join(' ');
          }
          globalThis.console = {
            log: function () { host.log(argText(arguments)); },
            info: function () { host.log(argText(arguments)); },
            debug: function () { host.log(argText(arguments)); },
            warn: function () { host.log('[warn] ' + argText(arguments)); },
            error: function () { host.log('[error] ' + argText(arguments)); },
            trace: function () { host.log('[trace] ' + argText(arguments)); },
            dir: function (v) { host.log(argText([v])); },
            table: function (v) { host.log(argText([v])); },
            group: function () { host.log(argText(arguments)); },
            groupCollapsed: function () { host.log(argText(arguments)); },
            groupEnd: function () {},
            assert: function (cond) {
              if (!cond) host.log('[assert] ' + argText(Array.prototype.slice.call(arguments, 1)));
            },
            count: function () {},
            time: function () {},
            timeEnd: function () {}
          };
          var timerSeq = 1;
          var timers = [];
          globalThis.setTimeout = function (fn, ms) {
            var id = timerSeq++;
            timers.push({
              id: id,
              due: Date.now() + (ms > 0 ? ms : 0),
              fn: fn,
              args: Array.prototype.slice.call(arguments, 2)
            });
            return id;
          };
          // 脚本里的 setInterval 基本都是「延迟一次」的误用；按 setTimeout 处理，
          // 不实现真循环，避免 pump 里出现永不退出的任务
          globalThis.setInterval = globalThis.setTimeout;
          globalThis.clearTimeout = function (id) {
            for (var i = 0; i < timers.length; i++) {
              if (timers[i].id === id) { timers.splice(i, 1); return; }
            }
          };
          globalThis.clearInterval = globalThis.clearTimeout;
          // 宿主侧每轮 evaluate 调一次：把到期的定时器跑掉，顺便把微任务推进
          globalThis.__lxPump = function () {
            var now = Date.now();
            var pending = 0;
            for (var i = 0; i < timers.length; i++) {
              var t = timers[i];
              if (t.due > now) { pending++; continue; }
              timers.splice(i, 1);
              i--;
              try {
                if (typeof t.fn === 'function') t.fn.apply(null, t.args);
              } catch (e) {
                globalThis.__lxError = String(e && e.message ? e.message : e);
              }
            }
            return pending;
          };
          function wrapBuffer(bytes) {
            var b = new Uint8Array(toBytes(bytes));
            b.toString = function (enc) {
              return buffer.bufToString(b, enc ? String(enc).toLowerCase() : 'utf-8');
            };
            b.slice = function (start, end) { return wrapBuffer(b.subarray(start, end)); };
            return b;
          }
          globalThis.Buffer = {
            from: function (input, encoding) {
              var enc = encoding ? String(encoding).toLowerCase() : 'utf-8';
              if (typeof input === 'string') {
                if (enc === 'base64') return wrapBuffer(b64ToBytes(input));
                if (enc === 'hex') return wrapBuffer(buffer.from(input, 'hex'));
                if (enc === 'latin1' || enc === 'binary') {
                  var arr = new Uint8Array(input.length);
                  for (var i = 0; i < input.length; i++) arr[i] = input.charCodeAt(i) & 0xff;
                  return wrapBuffer(arr);
                }
                return wrapBuffer(utf8ToBytes(input));
              }
              return wrapBuffer(toBytes(input));
            },
            isBuffer: function (o) { return o instanceof Uint8Array; },
            alloc: function (n) { return wrapBuffer(new Uint8Array(n | 0)); },
            concat: function (list) {
              var total = 0, i;
              for (i = 0; i < list.length; i++) total += toBytes(list[i]).length;
              var out = new Uint8Array(total);
              var at = 0;
              for (i = 0; i < list.length; i++) {
                var part = toBytes(list[i]);
                out.set(part, at);
                at += part.length;
              }
              return wrapBuffer(out);
            },
            byteLength: function (v) { return toBytes(v).length; }
          };
          globalThis.btoa = function (s) { return bytesToB64(utf8ToBytes(String(s))); };
          globalThis.atob = function (s) { return bytesToUtf8(b64ToBytes(String(s))); };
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
            // 真实 LX 会把当前脚本的元信息挂在这里；不少源靠 `rawScript` 读文件头里的
            // @cookie/@key 注解，缺失时会直接读 undefined 崩掉（野花、星澜、杰翔都是）
            currentScriptInfo: null,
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

    /**
     * 加载脚本，拿到它声明的平台。
     *
     * 不能「evaluate 一次就读结果」：一部分源（星海、野花…）在 init 里先跑一轮网络探测，
     * `lx.send(inited)` 落在 Promise / setTimeout 之后。Evaluate 返回时它还没执行完，
     * 直接读就是 null，等于把「脚本正常」误判成「协议不匹配」。
     * 所以这里按窗口泵定时器 + 微任务，直到拿到 inited 或到上限。
     */
    suspend fun init(code: String): Init = withContext(Dispatchers.IO) {
        val guard = CallGuard()
        val hook = coroutineContext.job.invokeOnCompletion { cause ->
            if (cause != null) guard.abort()
        }
        try {
            runCatching {
                newContext(code, guard).use { js ->
                    val deadline = System.currentTimeMillis() + INIT_TIMEOUT_MS
                    var raw: String? = null
                    var error = ""
                    while (true) {
                        raw = js.evaluate("JSON.stringify(globalThis.__lxInited)") as? String
                        if (!raw.isNullOrBlank() && raw != "null") break
                        error = (js.evaluate("String(globalThis.__lxError || '')") as? String).orEmpty()
                        if (error.isNotBlank()) break
                        if (System.currentTimeMillis() >= deadline) break
                        js.evaluate("__lxPump()")
                        Thread.sleep(PUMP_INTERVAL_MS)
                    }
                    readInit(raw, error)
                }
            }.getOrElse {
                com.re.music.data.DiagLog.event("lx", "脚本加载失败：${(it.message ?: "未知异常").take(160)}")
                Init(emptyList(), "", "", it.message ?: "脚本初始化异常")
            }
        } finally {
            hook.dispose()
            guard.abort()
        }
    }

    /** 一次直链解析的结果：成功时 [url] 非空，失败时 [error] 是脚本自己抛的原因。 */
    data class Resolved(val url: String?, val error: String)

    /** 单平台直链解析；返回 http(s) 地址，失败时带原因。 */
    suspend fun resolve(
        code: String,
        source: String,
        musicInfoJson: String,
        quality: String = "320k",
    ): Resolved = withContext(Dispatchers.IO) {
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
                    // 脚本经常要连着发 2~3 个 HTTP（查专辑 → 换音质 → 取直链），
                    // 每次都要靠 pump 把 Promise / setTimeout 推进，120 轮（约 240ms）远远不够，
                    // 原来很多源就是在「还没等到回调」时被判成失败。改成按时间窗口泵。
                    val deadline = System.currentTimeMillis() + RESOLVE_TIMEOUT_MS
                    while (true) {
                        val url = (js.evaluate("String(globalThis.__lxResult || '')") as? String).orEmpty()
                        if (url.startsWith("http")) return@use Resolved(url, "")
                        val error = (js.evaluate("String(globalThis.__lxError || '')") as? String).orEmpty()
                        if (error.isNotBlank()) {
                            // 落到诊断日志里：用户抓日志就能看到是哪个脚本、因为什么失败，
                            // 不用再靠「全部检测」逐条猜
                            com.re.music.data.DiagLog.event("lx", "解析失败（$source）：${error.take(160)}")
                            return@use Resolved(null, error)
                        }
                        if (System.currentTimeMillis() >= deadline) break
                        js.evaluate("__lxPump()")
                        Thread.sleep(PUMP_INTERVAL_MS)
                    }
                    val error = (js.evaluate("String(globalThis.__lxError || '')") as? String).orEmpty()
                    val reason = error.ifBlank { "脚本在 ${RESOLVE_TIMEOUT_MS / 1000}s 内没有返回直链" }
                    com.re.music.data.DiagLog.event("lx", "解析超时（$source）：$reason")
                    Resolved(null, reason)
                }
            }.getOrElse { Resolved(null, it.message ?: "脚本执行异常") }
        } finally {
            hook.dispose()
            guard.abort()
        }
    }

    private fun readInit(raw: String?, error: String = ""): Init {
        if (raw.isNullOrBlank() || raw == "null") {
            return Init(emptyList(), "", "", error.ifBlank { "脚本没发 inited（协议不匹配或脚本报错）" })
        }
        return runCatching {
            val json = JSONObject(raw)
            val sources = json.optJSONObject("sources")?.keys()?.asSequence()?.toList().orEmpty()
            Init(sources, "", "", null)
        }.getOrElse { Init(emptyList(), "", "", "inited 内容解析失败") }
    }

    private fun newContext(code: String, guard: CallGuard): QuickJs {
        ensureBridges()
        val js = QuickJs.create()
        js.set("http", HttpBridge::class.java, object : HttpBridge {
            override fun lxHttpTag(): String = "lx"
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
        // currentScriptInfo.rawScript 必须是脚本原文：野花/星澜/杰翔会用它解析文件头的
        // @cookie / @key 注解，给空串等于让它们拿不到凭据，直链必然失败
        val (name, version, desc) = ScriptPlugin.parseHeader(code)
        val meta = JSONObject()
            .put("name", name)
            .put("description", desc)
            .put("version", version)
            .put("author", HEADER_AUTHOR.find(code.lineSequence().take(24).joinToString("\n"))
                ?.groupValues?.get(1)?.trim().orEmpty())
            .put("homepage", "")
            .put("rawScript", code)
            // 脚本原文里可能出现 U+2028/U+2029：JSON 合法但塞进 JS 源码会被当成换行，
            // evaluate 直接语法错误。转成转义序列再拼。
            .toString().replace("\u2028", "\\u2028").replace("\u2029", "\\u2029")
        js.evaluate("globalThis.lx.currentScriptInfo = $meta", "lx-meta.js")
        js.evaluate(code, "lx-source.js")
        return js
    }

    private val HEADER_AUTHOR = Regex("""@author\s+(.+)""")

    /** init 的等待上限：有的源要在 init 里跑一轮连通性探测才 send(inited)。 */
    private const val INIT_TIMEOUT_MS = 4_000L

    /** 单次直链解析的等待上限（多段 HTTP 串起来时，240ms 那套轮数完全不够）。 */
    private const val RESOLVE_TIMEOUT_MS = 8_000L

    /** 每次泵之间歇一下，让脚本里的 setTimeout(…, 100) 这类延时也能被跑到。 */
    private const val PUMP_INTERVAL_MS = 4L

    // ---------- RSA 公钥解析（X.509 优先，退回 PKCS#1） ----------

    private fun parseRsaPublicKey(body: String): PublicKey {
        val clean = body.replace(Regex("[^A-Za-z0-9+/=]"), "")
        val bytes = Base64.getDecoder().decode(clean)
        quietly {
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
        // 走 open 而不是 execute：连接要在读写之间挂进 guard，取消时才能从别的线程 disconnect。
        val connection = Http.open(
            url = url,
            method = method,
            tier = Http.Tier.API,
            ua = Http.UA_ANDROID,
            headers = runCatching { JSONObject(headersJson.ifBlank { "{}" }) }.getOrNull()?.let { json ->
                buildMap { json.keys().forEach { key -> put(key, json.optString(key)) } }
            }.orEmpty(),
        )
        guard.register(connection)
        try {
            if (body != null) {
                // doOutput 必须在写之前置位；Http.open 只在自带 body 时才置，这里是脚本侧传来的。
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                connection.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use(BufferedReader::readText).orEmpty()
            return text.take(512 * 1024)
        } finally {
            guard.unregister(connection)
        }
    }

    /**
     * 桥接口必须是**接口**。
     *
     * release 包里 R8 会把「只被一个类实现」的接口合并进实现类并删掉接口，
     * `set(name, 接口, 实例)` 拿到的就成了 class，native 只回一句
     * `Only interfaces can be bound. Received: class ck1` ——
     * v1.0.35 那句「洛雪源全部失败」的真身（debug 正常，release 全灭）。
     * keep 规则见 proguard-rules.pro；这里自检一次，把 native 的英文换成能对得上的原因。
     */
    private fun ensureBridges() {
        val broken = listOf(HttpBridge::class.java, HostBridge::class.java)
            .firstOrNull { !it.isInterface }
        if (broken != null) {
            throw IllegalStateException(
                "脚本运行环境被裁剪：${broken.name} 不是接口（release 缺 keep 规则）",
            )
        }
    }

    private inline fun <T> QuickJs.use(block: (QuickJs) -> T): T = try {
        block(this)
    } finally {
        quietly { close() }
    }
}
