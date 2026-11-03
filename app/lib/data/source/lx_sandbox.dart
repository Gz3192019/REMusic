import 'dart:convert';
import 'dart:io';

import 'package:flutter/foundation.dart';
import 'package:quickjs_engine/quickjs_engine.dart';

import 'lx_crypto.dart';
import 'music_item.dart';

/// 洛雪（LX Music）自定义源脚本沙箱。
///
/// 洛雪脚本用「事件收发」跟宿主交互：脚本解构 `globalThis.lx`，
/// 通过 `on(EVENT_NAMES.request, handler)` 注册取流/歌词/封面处理器，
/// 再 `send(EVENT_NAMES.inited, {sources})` 声明支持的平台。
///
/// 这里用 QuickJS 跑脚本，并注入完整的 `globalThis.lx` 桥：
/// - `request`：回调式 HTTP（Dart 侧发请求，支持 method/headers/body/form）
/// - `utils.crypto`：MD5 / AES / RSA / randomBytes（Dart 侧 pointycastle + crypto）
/// - `utils.zlib`：inflate / deflate（dart:io）
/// - `utils.buffer`：from / bufToString（UTF-8 / hex / base64 / latin1）
///
/// 网络请求、加密、解压都是纯 Dart 实现，通过 `setToGlobalObject` 把
/// Dart 闭包注入 JS。脚本跑在独立 QuickJS 运行时里，用完 dispose。
class LxSandbox {
  LxSandbox();

  JavascriptRuntime? _runtime;
  final LxUtils _utils = const LxUtils();
  bool _loaded = false;
  Map<String, dynamic> _sources = <String, dynamic>{};

  static const Duration _timeout = Duration(seconds: 20);

  /// 洛雪脚本头部注释里的元信息。
  Map<String, String> scriptInfo = const <String, String>{};

  // ---------------------------------------------------------------- 加载

  /// 加载脚本。会先释放旧运行时。返回是否成功。
  bool load(String script) {
    dispose();

    final JavascriptRuntime runtime = getJavascriptRuntime(xhr: true);
    _runtime = runtime;
    try {
      // 1. 注入 Dart 能力到 globalThis。
      _injectCapabilities();

      // 2. 注入脚本元信息（从头部 @name 等注释解析）。
      _injectScriptInfo(script);

      // 2.5. evaluate 浏览器全局兼容 polyfill（URLSearchParams 等）。
      //      部分社区脚本依赖这些浏览器全局能力，QuickJS 默认没有。
      final JsEvalResult compat = runtime.evaluate(_compatJs);
      if (compat.isError) {
        debugPrint('LxSandbox 兼容 polyfill 注入失败：${compat.stringResult}');
        _loaded = false;
        return false;
      }

      // 3. evaluate 桥代码：定义 globalThis.lx。
      final JsEvalResult bridge = runtime.evaluate(_bridgeJs);
      if (bridge.isError) {
        debugPrint('LxSandbox 桥注入失败：${bridge.stringResult}');
        _loaded = false;
        return false;
      }

      // 4. evaluate 脚本本身（脚本会注册 handler + 发送 inited）。
      final JsEvalResult result = runtime.evaluate(script);
      if (result.isError) {
        debugPrint('LxSandbox 脚本加载失败：${result.stringResult}');
        _loaded = false;
        return false;
      }

      _loaded = true;
      _readSources();
      return true;
    } catch (e) {
      debugPrint('LxSandbox.load 异常：$e');
      _loaded = false;
      return false;
    }
  }

  bool get loaded => _loaded;

  /// 脚本声明的平台（sources 的 key，如 kw/kg/tx/wy/mg/local）。
  Map<String, dynamic> get sources => _sources;

  // ---------------------------------------------------------------- 能力调用

  /// 拿播放直链。quality 取值 '128k' / '320k' / 'flac' / 'flac24bit'。
  Future<String?> getMusicUrl(OnlineMusicItem item, {String quality = '320k'}) async {
    final Object? r = await _dispatch('musicUrl', _sourceOf(item), <String, dynamic>{
      'type': quality,
      'musicInfo': item.raw,
    });
    return r is String && r.isNotEmpty ? r : null;
  }

  /// 拿歌词。返回 LRC 文本；null 表示拿不到。
  Future<String?> getLyric(OnlineMusicItem item) async {
    final Object? r = await _dispatch('lyric', _sourceOf(item), <String, dynamic>{
      'musicInfo': item.raw,
    });
    if (r == null) return null;
    if (r is String) return r.isEmpty ? null : r;
    if (r is Map) {
      // 洛雪 lyric 返回 {lyric, tlyric, rlyric, lxlyric}。取主歌词。
      final Object? raw = r['lyric'] ?? r['lrc'];
      if (raw is String && raw.isNotEmpty) return raw;
    }
    return null;
  }

  /// 拿封面 URL。
  Future<String?> getPic(OnlineMusicItem item) async {
    final Object? r = await _dispatch('pic', _sourceOf(item), <String, dynamic>{
      'musicInfo': item.raw,
    });
    return r is String && r.isNotEmpty ? r : null;
  }

  String _sourceOf(OnlineMusicItem item) {
    final Object? s = item.raw['source'];
    return s is String && s.isNotEmpty ? s : item.platform;
  }

  /// 触发脚本的 request 事件。返回脚本 handler resolve 的 JSON 值。
  Future<Object?> _dispatch(
    String action,
    String source,
    Map<String, dynamic> info,
  ) async {
    final JavascriptRuntime? runtime = _runtime;
    if (runtime == null || !_loaded) return null;
    try {
      final String infoJson = jsonEncode(info);
      final String js = 'globalThis.__lxDispatch('
          '${jsonEncode(action)}, ${jsonEncode(source)}, ${jsonEncode(infoJson)})';
      final JsEvalResult result = runtime.evaluate(js);
      if (result.isError) {
        debugPrint('LxSandbox dispatch 失败：${result.stringResult}');
        return null;
      }
      final JsEvalResult resolved =
          await runtime.handlePromise(result, timeout: _timeout);
      final String text = resolved.stringResult.trim();
      if (text.isEmpty || text == 'null' || text == 'undefined') return null;
      try {
        return jsonDecode(text);
      } catch (_) {
        return text;
      }
    } catch (e) {
      debugPrint('LxSandbox dispatch 异常（$action/$source）：$e');
      return null;
    }
  }

  void _readSources() {
    final JavascriptRuntime? runtime = _runtime;
    if (runtime == null) return;
    try {
      final JsEvalResult r = runtime.evaluate('globalThis.__lxSources()');
      final Object? parsed = _safeDecode(r.stringResult);
      if (parsed is Map) {
        _sources = Map<String, dynamic>.from(parsed);
      }
    } catch (_) {
      _sources = <String, dynamic>{};
    }
  }

  // ---------------------------------------------------------------- Dart 能力注入

  /// 把 Dart 闭包注入到 globalThis。
  ///
  /// 依赖 quickjs_engine 的机制：evaluate `(key, val) => { this[key] = val; }`
  /// 得到 setter，再用 `invoke([name, dartValue])` 把 Dart 值（含闭包）挂到全局。
  void _injectCapabilities() {
    final JavascriptRuntime? runtime = _runtime;
    if (runtime == null) return;

    final JsEvalResult setter =
        runtime.evaluate('(key, val) => { this[key] = val; }');
    if (setter.isError) return;
    final JSInvokable setGlobal = setter.rawResult as JSInvokable;

    void inject(String name, dynamic value) {
      try {
        setGlobal.invoke(<dynamic>[name, value]);
      } catch (e) {
        debugPrint('LxSandbox 注入 $name 失败：$e');
      }
    }

    // 回调式 HTTP 的底层：返回 JSON 字符串 {statusCode, headers, body}。
    inject('__lxHttp', (String url, String optionsJson) {
      return _lxHttp(url, optionsJson);
    });

    // buffer
    inject('__lxBufferFrom', (String input) => _utils.bufferFrom(input));
    inject('__lxBufToString',
        (Uint8List bytes, String format) => _utils.bufToString(bytes, format));

    // crypto
    inject('__lxMd5', (String input) => _utils.md5(input));
    inject('__lxAesEncrypt', (Uint8List data, String mode, Uint8List key, Uint8List? iv) {
      return _utils.aesEncrypt(data, mode, key, iv);
    });
    inject('__lxAesDecrypt', (Uint8List data, String mode, Uint8List key, Uint8List? iv) {
      return _utils.aesDecrypt(data, mode, key, iv);
    });
    inject('__lxRsaEncrypt',
        (Uint8List data, String key) => _utils.rsaEncrypt(data, key));
    inject('__lxRandomBytes', (int size) => _utils.randomBytes(size));

    // zlib（异步）
    inject('__lxInflate', (Uint8List data) => _utils.inflate(data));
    inject('__lxDeflate', (Uint8List data) => _utils.deflate(data));

    // 浏览器全局兼容（部分社区脚本用到）：base64 / 宽松解码。
    inject('__lxBtoa', (String s) => base64Encode(latin1.encode(s)));
    inject('__lxAtob',
        (String s) => latin1.decode(base64Decode(s.replaceAll(' ', ''))));
    inject('__lxUnescape', (String s) => _unescape(s));
  }

  /// JS `unescape`：解码 %XX 与 \uXXXX（宽松，不抛错，保留无法识别部分）。
  static String _unescape(String s) {
    final StringBuffer out = StringBuffer();
    int i = 0;
    while (i < s.length) {
      final String c = s[i];
      if (c == '%' && i + 2 < s.length + 1) {
        final String h = s.substring(i + 1, i + 3);
        if (RegExp(r'^[0-9a-fA-F]{2}$').hasMatch(h)) {
          out.writeCharCode(int.parse(h, radix: 16));
          i += 3;
          continue;
        }
      }
      if (c == r'\' && i + 1 < s.length && s[i + 1] == 'u' &&
          i + 5 < s.length + 1) {
        final String h = s.substring(i + 2, i + 6);
        if (RegExp(r'^[0-9a-fA-F]{4}$').hasMatch(h)) {
          out.writeCharCode(int.parse(h, radix: 16));
          i += 6;
          continue;
        }
      }
      out.write(c);
      i++;
    }
    return out.toString();
  }

  void _injectScriptInfo(String script) {
    final JavascriptRuntime? runtime = _runtime;
    if (runtime == null) return;

    final Map<String, String> info = _parseScriptInfo(script);
    scriptInfo = info;
    info['rawScript'] = script;

    final JsEvalResult setter =
        runtime.evaluate('(key, val) => { this[key] = val; }');
    if (setter.isError) return;
    final JSInvokable setGlobal = setter.rawResult as JSInvokable;
    try {
      setGlobal.invoke(<dynamic>['__lx_scriptInfo', info]);
    } catch (e) {
      debugPrint('LxSandbox 注入 scriptInfo 失败：$e');
    }
  }

  static Map<String, String> _parseScriptInfo(String script) {
    final Map<String, String> out = <String, String>{};
    final RegExp meta =
        RegExp(r'@(name|description|version|author|homepage)\s+(.+)');
    for (final RegExpMatch m in meta.allMatches(script)) {
      final String key = m.group(1)!;
      final String value = m.group(2)!.trim();
      out.putIfAbsent(key, () => value);
    }
    return out;
  }

  // ---------------------------------------------------------------- HTTP

  /// 洛雪 request 的底层 HTTP。返回 JSON 字符串。
  Future<String> _lxHttp(String url, String optionsJson) async {
    Map<String, dynamic> options = <String, dynamic>{};
    try {
      final Object? decoded = jsonDecode(optionsJson);
      if (decoded is Map) {
        options = Map<String, dynamic>.from(decoded);
      }
    } catch (_) {
      // 忽略，用空 options。
    }

    final String method = '${options['method'] ?? 'GET'}'.toUpperCase();
    final Map<String, dynamic> headers = options['headers'] is Map
        ? Map<String, dynamic>.from(options['headers'] as Map)
        : <String, dynamic>{};
    final Object? body = options['body'];
    final Object? form = options['form'];
    final int timeout = options['timeout'] is num
        ? (options['timeout'] as num).toInt()
        : 15000;

    final HttpClient client = HttpClient()
      ..connectionTimeout = Duration(milliseconds: timeout)
      ..idleTimeout = Duration(milliseconds: timeout);
    try {
      final HttpClientRequest req = await client.openUrl(method, Uri.parse(url));
      headers.forEach((String k, dynamic v) {
        req.headers.set(k, '$v');
      });

      List<int> bodyBytes = const <int>[];
      if (body is String && body.isNotEmpty) {
        bodyBytes = utf8.encode(body);
      } else if (form is Map && form.isNotEmpty) {
        final String encoded = form.entries
            .map((MapEntry<dynamic, dynamic> e) =>
                '${Uri.encodeQueryComponent('${e.key}')}='
                '${Uri.encodeQueryComponent('${e.value}')}')
            .join('&');
        bodyBytes = utf8.encode(encoded);
        req.headers.contentType =
            ContentType('application', 'x-www-form-urlencoded');
      }

      if (bodyBytes.isNotEmpty) {
        req.contentLength = bodyBytes.length;
        req.add(bodyBytes);
      }

      final HttpClientResponse resp = await req.close();
      final String text = await utf8.decoder.bind(resp).join();

      return jsonEncode(<String, dynamic>{
        'statusCode': resp.statusCode,
        'statusText': resp.reasonPhrase,
        'headers': <String, String>{},
        'body': text,
      });
    } catch (e) {
      debugPrint('LxSandbox HTTP 失败（$url）：$e');
      // 抛给 JS 侧，让脚本的 callback 拿到 err。
      return jsonEncode(<String, dynamic>{
        'statusCode': -1,
        'statusText': '$e',
        'headers': <String, String>{},
        'body': '',
      });
    } finally {
      client.close(force: true);
    }
  }

  Object? _safeDecode(String text) {
    try {
      return jsonDecode(text);
    } catch (_) {
      return null;
    }
  }

  void dispose() {
    try {
      _runtime?.dispose();
    } catch (e) {
      debugPrint('LxSandbox.dispose：$e');
    }
    _runtime = null;
    _loaded = false;
    _sources = <String, dynamic>{};
  }

  // ---------------------------------------------------------------- 桥代码

  /// 浏览器全局兼容 polyfill：QuickJS 默认没有，但部分社区音源脚本依赖。
  ///
  /// - `btoa / atob / unescape`：交给 Dart 闭包（base64 用标准库，更可靠）。
  /// - `URLSearchParams`：JS 内实现（构造支持 空 / 字符串 / 键值对象），
  ///   覆盖 get/getAll/set/append/delete/has/toString/forEach/keys/values/entries。
  static const String _compatJs = r'''
(function() {
  globalThis.btoa = function(s) { return __lxBtoa(String(s)); };
  globalThis.atob = function(s) { return __lxAtob(String(s)); };
  globalThis.unescape = function(s) { return __lxUnescape(String(s)); };

  function URLSearchParams(init) {
    this._m = new Map();
    if (init === undefined || init === null) return;
    if (typeof init === 'string') {
      var parts = init.replace(/^[?#]/, '').split('&');
      for (var i = 0; i < parts.length; i++) {
        var p = parts[i];
        if (!p) continue;
        var eq = p.indexOf('=');
        var k = eq < 0 ? p : p.slice(0, eq);
        var v = eq < 0 ? '' : p.slice(eq + 1);
        this.append(_dec(k), _dec(v));
      }
    } else if (typeof init === 'object') {
      if (init && init.forEach) {
        var self = this;
        init.forEach(function(v, k) { self.append(String(k), String(v)); });
      } else {
        var keys = Object.keys(init);
        for (var j = 0; j < keys.length; j++) {
          this.append(keys[j], String(init[keys[j]]));
        }
      }
    }
  }
  function _dec(s) { return decodeURIComponent(s.replace(/\+/g, ' ')); }
  function _enc(s) { return encodeURIComponent(s); }
  function _mkIter(flat) {
    var i = 0;
    var it = {
      next: function() {
        return i < flat.length
            ? { done: false, value: flat[i++] }
            : { done: true, value: undefined };
      }
    };
    it[Symbol.iterator] = function() { return it; };
    return it;
  }
  URLSearchParams.prototype.append = function(k, v) {
    k = String(k); v = String(v);
    if (!this._m.has(k)) this._m.set(k, []);
    this._m.get(k).push(v);
  };
  URLSearchParams.prototype.set = function(k, v) {
    this._m.set(String(k), [String(v)]);
  };
  URLSearchParams.prototype.get = function(k) {
    var a = this._m.get(String(k));
    return a && a.length ? a[0] : null;
  };
  URLSearchParams.prototype.getAll = function(k) {
    var a = this._m.get(String(k));
    return a ? a.slice() : [];
  };
  URLSearchParams.prototype.has = function(k) { return this._m.has(String(k)); };
  URLSearchParams.prototype.delete = function(k) { this._m.delete(String(k)); };
  URLSearchParams.prototype.toString = function() {
    var out = [];
    var self = this;
    this._m.forEach(function(a, k) {
      for (var i = 0; i < a.length; i++) {
        out.push(_enc(k) + '=' + _enc(a[i]));
      }
    });
    return out.join('&');
  };
  URLSearchParams.prototype.forEach = function(cb, thisArg) {
    var self = this;
    this._m.forEach(function(a, k) {
      for (var i = 0; i < a.length; i++) cb.call(thisArg, a[i], k);
    });
  };
  URLSearchParams.prototype.keys = function() {
    var out = [];
    this._m.forEach(function(a, k) { out.push(k); });
    return _mkIter(out);
  };
  URLSearchParams.prototype.values = function() {
    var out = [];
    this._m.forEach(function(a) { for (var i = 0; i < a.length; i++) out.push(a[i]); });
    return _mkIter(out);
  };
  URLSearchParams.prototype.entries = function() {
    var out = [];
    this._m.forEach(function(a, k) { for (var i = 0; i < a.length; i++) out.push([k, a[i]]); });
    return _mkIter(out);
  };
  Object.defineProperty(URLSearchParams.prototype, 'size', {
    get: function() { var n = 0; this._m.forEach(function(a) { n += a.length; }); return n; }
  });
  globalThis.URLSearchParams = URLSearchParams;
})();
''';

  /// 注入的 JS 桥：定义 globalThis.lx + 供 Dart 侧触发的辅助函数。
  static const String _bridgeJs = r'''
(function() {
  var handlers = {};
  var EVENT_NAMES = { inited: 'inited', request: 'request', updateAlert: 'updateAlert' };

  var scriptInfo = (typeof __lx_scriptInfo !== 'undefined') ? __lx_scriptInfo : {};

  var lx = {
    version: '2.0.0',
    env: 'mobile',
    EVENT_NAMES: EVENT_NAMES,
    currentScriptInfo: {
      name: scriptInfo.name || '',
      description: scriptInfo.description || '',
      version: scriptInfo.version || '',
      author: scriptInfo.author || '',
      homepage: scriptInfo.homepage || '',
      rawScript: scriptInfo.rawScript || ''
    },
    on: function(name, handler) {
      handlers[name] = handler;
    },
    send: function(name, data) {
      if (name === EVENT_NAMES.inited) {
        globalThis.__lx_inited = data;
      }
    },
    request: function(url, options, callback) {
      var o = options || {};
      __lxHttp(url, JSON.stringify(o)).then(function(respJson) {
        var resp = JSON.parse(respJson);
        callback(null, resp, resp.body);
      }).catch(function(err) {
        callback(err, null, null);
      });
    },
    utils: {
      buffer: {
        from: function(input) { return __lxBufferFrom(String(input)); },
        bufToString: function(buffer, format) { return __lxBufToString(buffer, format || 'utf8'); }
      },
      crypto: {
        md5: function(str) { return __lxMd5(String(str)); },
        aesEncrypt: function(buffer, mode, key, iv) { return __lxAesEncrypt(buffer, String(mode), key, iv || null); },
        aesDecrypt: function(buffer, mode, key, iv) { return __lxAesDecrypt(buffer, String(mode), key, iv || null); },
        rsaEncrypt: function(buffer, key) { return __lxRsaEncrypt(buffer, String(key)); },
        randomBytes: function(size) { return __lxRandomBytes(Number(size)); }
      },
      zlib: {
        inflate: function(buffer) { return __lxInflate(buffer); },
        deflate: function(buffer) { return __lxDeflate(buffer); }
      }
    }
  };

  globalThis.lx = lx;

  // Dart 侧触发取流/歌词/封面：调用脚本注册的 request handler。
  globalThis.__lxDispatch = function(action, source, infoJson) {
    var h = handlers[EVENT_NAMES.request];
    if (!h) return Promise.reject(new Error('no request handler for ' + action));
    return Promise.resolve(h({ source: source, action: action, info: JSON.parse(infoJson) }))
      .then(function(r) { return r === undefined ? 'null' : JSON.stringify(r); });
  };

  globalThis.__lxSources = function() {
    return JSON.stringify(globalThis.__lx_inited || {});
  };
})();
''';
}
