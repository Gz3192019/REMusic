import 'dart:convert';
import 'dart:io';

import 'package:crypto/crypto.dart' as crypto;
import 'package:flutter/foundation.dart';
import 'package:quickjs_engine/quickjs_engine.dart';

import 'music_item.dart';

/// QuickJS 沙箱：加载一个 MusicFree 协议插件，调用它的 search / getMediaSource / getLyric。
///
/// 插件是一个 CommonJS 模块（webpack 打包后是 UMD，检测到 `module` 走 CommonJS 分支）。
/// 这里注入 `module` / `exports`，执行插件代码，把 `module.exports` 挂到全局，
/// 之后每次调用都是 `await 插件函数(...)` 然后 `JSON.stringify` 拿结果。
///
/// 安全边界（尽力而为，不承诺绝对隔离）：
/// - 每个插件一个独立 runtime，用完 dispose；
/// - 单次调用 15s 超时，超时算失败；
/// - 网络走 Dart HttpClient（__mfHttp 闭包），不碰应用内其他数据。
///
/// 注意：插件的网络请求依赖 Dart HttpClient + quickjs_engine 桥，
/// 只有真机 Android（native 引擎就绪）才能完整跑；桌面测试环境只能 evaluate 纯计算。
class JsSandbox {
  JavascriptRuntime? _runtime;
  bool _loaded = false;

  static const Duration _timeout = Duration(seconds: 15);

  /// 加载插件 JS 源码。多次调用会先释放旧的 runtime。
  void load(String pluginJs) {
    dispose();
    final JavascriptRuntime runtime = getJavascriptRuntime(xhr: true);
    _runtime = runtime;
    try {
      _injectCapabilities();
      final StringBuffer buf = StringBuffer()
        ..writeln(_preludeJs)
        ..writeln(pluginJs)
        ..writeln('globalThis.__mf_plugin = module.exports;');
      final JsEvalResult result = runtime.evaluate(buf.toString());
      if (result.isError) {
        debugPrint('JsSandbox.load 失败：${result.stringResult}');
        _loaded = false;
        return;
      }
      _loaded = true;
    } catch (e) {
      debugPrint('JsSandbox.load 异常：$e');
      _loaded = false;
    }
  }

  bool get loaded => _loaded;

  // ---------------------------------------------------------------- Dart 能力注入

  /// 把 Dart 闭包注入到 globalThis，供 __mfHttp / __mfMd5 等使用。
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
        debugPrint('JsSandbox 注入 $name 失败：$e');
      }
    }

    // 网络：返回 JSON 字符串 {statusCode, statusText, headers, body}。
    inject('__mfHttp', (String method, String url, String optionsJson) {
      return _mfHttp(method, url, optionsJson);
    });

    // 加密/编码（crypto-js 精简桥）。
    inject('__mfMd5', (String s) => crypto.md5.convert(utf8.encode(s)).toString());
    inject('__mfSha256',
        (String s) => crypto.sha256.convert(utf8.encode(s)).toString());
    inject('__mfB64Encode', (String s) => base64Encode(utf8.encode(s)));
    inject('__mfB64Decode', (String s) {
      try {
        return utf8.decode(base64Decode(s.replaceAll(' ', '')));
      } catch (_) {
        return s;
      }
    });
  }

  // ---------------------------------------------------------------- 能力调用

  /// 搜索。返回音乐条目列表；插件报错 / 超时 / 返回空都返回空列表。
  Future<List<OnlineMusicItem>> search(String platform, String query, int page) async {
    final JsEvalResult? res = await _callAsync(
      '(async () => {'
      '  const r = await globalThis.__mf_plugin.search(${jsonEncode(query)}, $page, "music");'
      '  return JSON.stringify(r);'
      '})()',
    );
    final Object? parsed = _parseJson(res);
    if (parsed == null) return const <OnlineMusicItem>[];

    // search 可能返回数组，也可能是 {data:[...], total:n}。
    List<Object?> rawList;
    if (parsed is List) {
      rawList = parsed;
    } else if (parsed is Map && parsed['data'] is List) {
      rawList = parsed['data'] as List<Object?>;
    } else {
      return const <OnlineMusicItem>[];
    }

    return <OnlineMusicItem>[
      for (final Object? item in rawList)
        if (item is Map)
          OnlineMusicItem.fromPluginJson(platform, Map<String, dynamic>.from(item)),
    ];
  }

  /// 拿真实播放地址。返回 null 表示拿不到。
  ///
  /// [type] 是 MusicFree 规范的品质档（standard / higher / exhigh /
  /// lossless / hires），默认 standard，下载时可传更高品质。
  Future<String?> getMediaUrl(OnlineMusicItem item,
      {String type = 'standard'}) async {
    final JsEvalResult? res = await _callAsync(
      '(async () => {'
      '  const r = await globalThis.__mf_plugin.getMediaSource('
      '${jsonEncode(item.raw)}, ${jsonEncode(type)});'
      '  return JSON.stringify(r);'
      '})()',
    );
    final Object? parsed = _parseJson(res);
    if (parsed is String && parsed.isNotEmpty) return parsed;
    if (parsed is Map) {
      final Object? url = parsed['url'];
      if (url is String && url.isNotEmpty) return url;
    }
    return null;
  }

  /// 拿歌词。返回 rawLrc 文本；null 表示拿不到。
  Future<String?> getLyric(OnlineMusicItem item) async {
    final JsEvalResult? res = await _callAsync(
      '(async () => {'
      '  const r = await globalThis.__mf_plugin.getLyric(${jsonEncode(item.raw)});'
      '  return JSON.stringify(r);'
      '})()',
    );
    final Object? parsed = _parseJson(res);
    if (parsed == null) return null;
    if (parsed is String) return parsed.isEmpty ? null : parsed;
    if (parsed is Map) {
      final Object? raw = parsed['rawLrc'] ?? parsed['lrc'] ?? parsed['lyric'];
      if (raw is String && raw.isNotEmpty) return raw;
    }
    return null;
  }

  // ---------------------------------------------------------------- 内部

  Future<JsEvalResult?> _callAsync(String js) async {
    final JavascriptRuntime? runtime = _runtime;
    if (runtime == null || !_loaded) return null;
    try {
      final JsEvalResult result = runtime.evaluate(js);
      if (result.isError) {
        debugPrint('JsSandbox 执行失败：${result.stringResult}');
        return null;
      }
      // 插件函数是 async，返回 Promise；handlePromise 会 drain 微任务直到 resolve。
      final JsEvalResult resolved =
          await runtime.handlePromise(result, timeout: _timeout);
      return resolved;
    } catch (e) {
      debugPrint('JsSandbox 调用异常：$e');
      return null;
    }
  }

  Object? _parseJson(JsEvalResult? res) {
    if (res == null || res.isError) return null;
    final String text = res.stringResult.trim();
    if (text.isEmpty || text == 'null' || text == 'undefined') return null;
    try {
      return jsonDecode(text);
    } catch (_) {
      // 有些插件返回的不是严格 JSON（比如直接字符串），尝试当字符串返回。
      if (text.startsWith('"') && text.endsWith('"')) {
        try {
          return jsonDecode(text);
        } catch (_) {
          return text;
        }
      }
      return text;
    }
  }

  // ---------------------------------------------------------------- 网络

  /// 插件网络请求底层（axios 桥）：返回 JSON 字符串 {statusCode, statusText, headers, body}。
  Future<String> _mfHttp(String method, String url, String optionsJson) async {
    Map<String, dynamic> options = <String, dynamic>{};
    try {
      final Object? decoded = jsonDecode(optionsJson);
      if (decoded is Map) {
        options = Map<String, dynamic>.from(decoded);
      }
    } catch (_) {
      // 忽略，用空 options。
    }

    final String m = method.toUpperCase();
    final Map<String, dynamic> headers = options['headers'] is Map
        ? Map<String, dynamic>.from(options['headers'] as Map)
        : <String, dynamic>{};
    final Object? body = options['body'] ?? options['data'];
    final int timeout = options['timeout'] is num
        ? (options['timeout'] as num).toInt()
        : 15000;

    final HttpClient client = HttpClient()
      ..connectionTimeout = Duration(milliseconds: timeout)
      ..idleTimeout = Duration(milliseconds: timeout);
    try {
      final HttpClientRequest req = await client.openUrl(m, Uri.parse(url));
      req.headers.set(
        HttpHeaders.userAgentHeader,
        '${headers['user-agent'] ?? headers['User-Agent'] ?? 'Mozilla/5.0'}',
      );
      headers.forEach((String k, dynamic v) {
        if (v == null) return;
        final String lower = k.toLowerCase();
        if (lower == 'user-agent' || lower == 'content-type') return;
        req.headers.set(k, '$v');
      });

      List<int> bodyBytes = const <int>[];
      if (body is String && body.isNotEmpty) {
        bodyBytes = utf8.encode(body);
      } else if (body is Map && body.isNotEmpty) {
        final String encoded = body.entries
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
      debugPrint('JsSandbox HTTP 失败（$url）：$e');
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

  void dispose() {
    try {
      _runtime?.dispose();
    } catch (e) {
      debugPrint('JsSandbox.dispose：$e');
    }
    _runtime = null;
    _loaded = false;
  }

  // ---------------------------------------------------------------- 前置桥代码

  /// 在插件源码前 evaluate 的 CommonJS 前置桥。
  ///
  /// 真实的 MusicFree 插件是 TypeScript 编译产物，直接 `require("axios")`、
  /// `require("crypto-js")` 等第三方库。旧实现 `require` 返回 null，导致插件
  /// 初始化时第三方库为 null、search 调用时报错，表现为「安装后搜不到音乐」。
  ///
  /// 这里实现一个真正的 require：注入 axios（网络，所有插件都用）、crypto-js
  /// 精简（MD5/SHA256/Base64）、dayjs / he（精简）与 cheerio（空壳兜底，防顶层
  /// 解构崩溃）。未识别的库返回空对象，保证插件至少能加载成功。
  static const String _preludeJs = r'''
(function() {
  var _modules = {};

  function _safeParseJson(s) {
    if (typeof s !== 'string') return s;
    try { return JSON.parse(s); } catch (e) { return s; }
  }
  function _buildUrl(url, params) {
    if (!params) return url;
    var parts = [];
    for (var k in params) {
      if (Object.prototype.hasOwnProperty.call(params, k)) {
        parts.push(encodeURIComponent(k) + '=' + encodeURIComponent(params[k]));
      }
    }
    if (!parts.length) return url;
    return url + (url.indexOf('?') < 0 ? '?' : '&') + parts.join('&');
  }
  function _request(method, url, options) {
    options = options || {};
    var headers = options.headers || {};
    var body = options.body !== undefined ? options.body : options.data;
    var full = _buildUrl(url, options.params);
    var payload = { headers: headers, body: body, timeout: options.timeout };
    return Promise.resolve(__mfHttp(method.toUpperCase(), full, JSON.stringify(payload))).then(function(json) {
      var r = JSON.parse(json);
      return { data: _safeParseJson(r.body), status: r.statusCode, statusText: r.statusText, headers: r.headers };
    });
  }

  var axiosApi = {
    get: function(url, o) { return _request('GET', url, o); },
    post: function(url, data, o) { var x = o || {}; x.body = data; return _request('POST', url, x); },
    put: function(url, data, o) { var x = o || {}; x.body = data; return _request('PUT', url, x); },
    patch: function(url, data, o) { var x = o || {}; x.body = data; return _request('PATCH', url, x); },
    delete: function(url, o) { return _request('DELETE', url, o); },
    head: function(url, o) { return _request('HEAD', url, o); },
    request: function(o) { o = o || {}; return _request(o.method || 'GET', o.url, o); },
    create: function() { return axiosApi; },
    getUri: function(o) { return o && o.url ? o.url : ''; },
    interceptors: { request: { use: function(){} }, response: { use: function(){} } }
  };
  axiosApi.default = axiosApi;

  // crypto-js 精简：MD5 / SHA256 / Base64（bilibili 等插件常用）。
  function _wordArray(hex) { return { __hex: hex, toString: function() { return hex; } }; }
  var cryptoJs = {
    MD5: function(s) { return _wordArray(__mfMd5(String(s))); },
    SHA256: function(s) { return _wordArray(__mfSha256(String(s))); },
    SHA1: function(s) { return _wordArray(__mfSha256(String(s))); },
    enc: {
      Base64: {
        stringify: function(w) { return __mfB64Encode(String(w && w.__hex ? w.__hex : w)); },
        parse: function(s) { return _wordArray(__mfB64Decode(String(s))); }
      },
      Utf8: { stringify: function(w) { return String(w && w.__hex ? w.__hex : w); }, parse: function(s) { return _wordArray(String(s)); } },
      Hex: { stringify: function(w) { return String(w && w.__hex ? w.__hex : w); }, parse: function(s) { return _wordArray(String(s)); } },
      Latin1: { stringify: function(w) { return String(w && w.__hex ? w.__hex : w); }, parse: function(s) { return _wordArray(String(s)); } }
    },
    lib: { WordArray: function() { return _wordArray(''); }, Base: {}, Hex: {} },
    AES: { encrypt: function(s) { return { toString: function() { return String(s); } }; }, decrypt: function(s) { return { toString: function() { return String(s); } }; } },
    HmacMD5: function(s) { return _wordArray(__mfMd5(String(s))); }
  };

  function _dayjs(v) {
    var d = v ? new Date(String(v).replace(/-/g, '/')) : new Date();
    var pad = function(n) { return (n < 10 ? '0' : '') + n; };
    var api = {
      format: function(fmt) {
        var f = fmt || 'YYYY-MM-DD';
        return f
          .replace(/YYYY/g, d.getFullYear())
          .replace(/MM/g, pad(d.getMonth() + 1))
          .replace(/DD/g, pad(d.getDate()))
          .replace(/HH/g, pad(d.getHours()))
          .replace(/mm/g, pad(d.getMinutes()))
          .replace(/ss/g, pad(d.getSeconds()));
      },
      valueOf: function() { return d.getTime(); },
      unix: function() { return Math.floor(d.getTime() / 1000); },
      add: function() { return api; },
      subtract: function() { return api; },
      toDate: function() { return d; }
    };
    return api;
  }
  _dayjs.unix = function(t) { return _dayjs(t * 1000); };
  _dayjs.utc = function(v) { return _dayjs(v); };
  _dayjs.default = _dayjs;

  var heApi = {
    decode: function(s) {
      return String(s)
        .replace(/&amp;/g, '&').replace(/&lt;/g, '<').replace(/&gt;/g, '>')
        .replace(/&quot;/g, '"').replace(/&#39;/g, "'").replace(/&nbsp;/g, ' ');
    },
    encode: function(s) {
      return String(s).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
    }
  };

  // cheerio 空壳：保证 `const { load } = require("cheerio")` 不崩；解析能力有限。
  function _cheerioLoad() {
    var empty = {
      text: function() { return ''; },
      html: function() { return ''; },
      find: function() { return empty; },
      children: function() { return empty; },
      first: function() { return empty; },
      eq: function() { return empty; },
      each: function() { return empty; },
      map: function() { return []; },
      toArray: function() { return []; },
      attr: function() { return undefined; },
      data: function() { return undefined; },
      prop: function() { return undefined; },
      length: 0
    };
    return empty;
  }

  _modules['axios'] = axiosApi;
  _modules['crypto-js'] = cryptoJs;
  _modules['dayjs'] = _dayjs;
  _modules['he'] = heApi;
  _modules['cheerio'] = { load: _cheerioLoad };

  globalThis.module = { exports: {} };
  globalThis.exports = globalThis.module.exports;
  globalThis.require = function(name) {
    if (Object.prototype.hasOwnProperty.call(_modules, name)) return _modules[name];
    return {};
  };
})();
''';
}
