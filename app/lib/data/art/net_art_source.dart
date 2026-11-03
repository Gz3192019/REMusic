import 'dart:convert';
import 'dart:io';
import 'dart:typed_data';

import 'package:flutter/foundation.dart';

/// 联网补齐封面与歌词。
///
/// 思路直接借鉴 Gzmusic 的 NetApi.kt：本地查不到内嵌封面 / 同目录 .lrc 时，
/// 按「歌名 + 艺术家」调 QQ 音乐的公开搜索接口拿 songmid / albummid，
/// 再分别下载封面与歌词。失败一律返回 null，调用方按"没有"处理。
///
/// 为什么不引第三方包：
/// 1. 这两个接口是公开的（QQ 音乐网页版在用），用 `dart:io` 的 HttpClient
///    就够了，多一个依赖就多一份维护成本。
/// 2. 加密 / 解码只是 base64，标准库就有。
///
/// 为什么用 QQ 音乐而不是网易：
/// - QQ 的搜索接口免登录、返回结构稳定；
/// - 封面 URL 由 albummid 直接拼，不需要二次请求；
/// - 歌词接口返回 base64 编码的 LRC，解码即可用。
///
/// 三档 CDN 兜底：`y.gtimg.cn` 主站 → `imgcache.qq.com` 备 1 → `y.qq.com` 备 2，
/// 这是 Gzmusic 实测过的可用顺序，国内网络环境下三选一通常总能通。
class NetArtSource {
  const NetArtSource();

  static const Duration _timeout = Duration(seconds: 8);

  /// 浏览器 UA：QQ 音乐的接口对 Flutter 默认 UA 会返回 403。
  static const String _userAgent =
      'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 '
      '(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36';

  /// 搜索返回的 (songmid, albummid)。
  ///
  /// 取第一个 mid 都非空的结果：搜索接口已经按相关性排过序，
  /// 自己再排一次意义不大，反而可能把"同名翻唱"排到原版前面。
  Future<({String songMid, String albumMid})?> search(
    String title,
    String artist,
  ) async {
    final String cleanTitle = title.trim();
    final String cleanArtist = artist.trim();
    if (cleanTitle.isEmpty) return null;

    // 搜索词「歌名 歌手」：歌名放前面，和 gzmusic 的 NetApi 一致。
    // 歌名比歌手更能定位到唯一的那首歌。
    final String term = Uri.encodeQueryComponent(
      <String>[
        cleanTitle,
        if (cleanArtist.isNotEmpty) cleanArtist,
      ].join(' '),
    );
    final String url =
        'https://c.y.qq.com/soso/fcgi-bin/client_search_cp'
        '?w=$term&format=json&n=8&p=1&aggr=1&cr=1&t=0';

    final String? body = await _get(url, referer: 'https://y.qq.com/');
    if (body == null) return null;

    try {
      final Object? decoded = jsonDecode(body);
      if (decoded is! Map) return null;
      final Object? data = decoded['data'];
      if (data is! Map) return null;
      final Object? song = data['song'];
      if (song is! Map) return null;
      final Object? list = song['list'];
      if (list is! List) return null;

      for (final Object? entry in list) {
        if (entry is! Map) continue;
        final String mid = '${entry['songmid'] ?? ''}';
        final String albumMid = '${entry['albummid'] ?? ''}';
        if (mid.isEmpty || albumMid.isEmpty) continue;
        // 标题匹配：过滤掉明显搜错的（翻唱 / 同名 / live 版）。
        // 宁可拿不到封面，也不显示别的歌的封面。
        final String resultTitle =
            '${entry['songname'] ?? entry['name'] ?? ''}';
        if (resultTitle.isNotEmpty && !titleMatches(resultTitle, cleanTitle)) {
          continue;
        }
        return (songMid: mid, albumMid: albumMid);
      }
    } catch (e) {
      debugPrint('NetArtSource.search 解析失败：$e');
    }
    return null;
  }

  /// 宽松的标题匹配：归一化后看是否相等 / 包含。
  ///
  /// 归一化去掉括号内容（`(Live)`、`（伴奏）`）、标点、空白、大小写差异。
  /// 这样「晴天」能匹配「晴天 (Live)」，「Lemon」能匹配「Lemon - 米津玄師」。
  @visibleForTesting
  static bool titleMatches(String a, String b) {
    final String na = normalizeTitle(a);
    final String nb = normalizeTitle(b);
    if (na.isEmpty || nb.isEmpty) return false;
    return na == nb || na.contains(nb) || nb.contains(na);
  }

  @visibleForTesting
  static String normalizeTitle(String s) {
    return s
        .toLowerCase()
        .replaceAll(RegExp(r'[\(（\[【].*?[\)）\]】]'), '')
        .replaceAll(RegExp(r'[\s\-_·,，.。!！?？]+'), '')
        .replaceAll(RegExp('["\']'), '')
        .trim();
  }

  /// 拉封面字节。`albumMid` 来自 [search]。
  ///
  /// 三档 CDN 顺序尝试，任意一档拿到非空字节就返回；
  /// 三档都失败返回 null，调用方按"没搜到"处理。
  Future<Uint8List?> fetchCoverBytes(String albumMid) async {
    if (albumMid.isEmpty) return null;
    final List<String> candidates = <String>[
      'https://y.gtimg.cn/music/photo_new/T002R500x500M000$albumMid.jpg',
      'https://imgcache.qq.com/music/photo_new/T002R500x500M000$albumMid.jpg',
      'https://y.qq.com/music/photo_new/T002R500x500M000$albumMid.jpg',
    ];
    for (final String url in candidates) {
      final Uint8List? bytes = await _getBytes(url);
      if (bytes != null && bytes.length > 1024) {
        return bytes;
      }
    }
    return null;
  }

  /// 拉歌词文本（base64 解码后）。`songMid` 来自 [search]。
  Future<String?> fetchLyric(String songMid) async {
    if (songMid.isEmpty) return null;
    final String url =
        'https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg'
        '?songmid=$songMid&format=json';
    final String? body = await _get(url, referer: 'https://y.qq.com/');
    if (body == null) return null;

    try {
      final Object? decoded = jsonDecode(body);
      if (decoded is! Map) return null;
      final String b64 = '${decoded['lyric'] ?? ''}';
      if (b64.isEmpty) return null;
      final String transB64 = '${decoded['trans'] ?? ''}';

      // 主歌词 base64 解码。base64 解码失败说明返回的不是 LRC（接口偶尔
      // 会返回空对象），直接当"没有"。
      final String main = _safeBase64Decode(b64);
      if (main.trim().isEmpty) return null;

      // 翻译歌词：QQ 音乐的 trans 字段是 base64 编码的翻译 LRC，
      // 时间戳通常与主歌词对齐。这里只取文本行作为翻译，按行序匹配。
      final String? trans = transB64.isEmpty ? null : _safeBase64Decode(transB64);
      if (trans == null || trans.trim().isEmpty) return main;
      return _mergeTranslation(main, trans);
    } catch (e) {
      debugPrint('NetArtSource.fetchLyric 解析失败：$e');
      return null;
    }
  }

  /// 把翻译 LRC 按时间戳合并进主 LRC。
  ///
  /// QQ 音乐的 trans LRC 行结构与主 LRC 一致（`[mm:ss.xx] 文本`），
  /// 这里解析出每个时间点的翻译，再在主 LRC 同时间行后追加一行
  /// `[mm:ss.xx]翻译文本` —— parseLrc 的合并规则会把"相邻同时间戳两行"
  /// 自动识别成「主行 + translation」，不需要新增 LRC 方言语法。
  ///
  /// 没找到对应时间点的翻译行就跳过，原样保留主歌词。
  String _mergeTranslation(String mainLrc, String transLrc) {
    final Map<int, String> transByMs = <int, String>{};
    final RegExp lineRe =
        RegExp(r'\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?\](.*)');
    for (final String raw in transLrc.split(RegExp(r'\r\n|\r|\n'))) {
      final RegExpMatch? m = lineRe.firstMatch(raw);
      if (m == null) continue;
      final String text = (m.group(4) ?? '').trim();
      if (text.isNotEmpty) transByMs[_msOfMatch(m)] = text;
    }

    final StringBuffer out = StringBuffer();
    for (final String raw in mainLrc.split(RegExp(r'\r\n|\r|\n'))) {
      out.writeln(raw);
      final RegExpMatch? m = lineRe.firstMatch(raw);
      if (m == null) continue;
      final String? t = transByMs[_msOfMatch(m)];
      if (t == null || t.isEmpty) continue;
      // 截到第一个 ']'（含）作为时间戳前缀，后面跟翻译文本。
      final String full = m.group(0)!;
      final int bracketEnd = full.indexOf(']') + 1;
      final String stamp = full.substring(0, bracketEnd);
      out.writeln('$stamp$t');
    }
    return out.toString();
  }

  int _msOfMatch(RegExpMatch m) {
    final int min = int.tryParse(m.group(1) ?? '') ?? 0;
    final int sec = int.tryParse(m.group(2) ?? '') ?? 0;
    final String frac = m.group(3) ?? '0';
    final int millis = switch (frac.length) {
      1 => (int.tryParse(frac) ?? 0) * 100,
      2 => (int.tryParse(frac) ?? 0) * 10,
      _ => int.tryParse(frac.padRight(3, '0').substring(0, 3)) ?? 0,
    };
    return min * 60000 + sec * 1000 + millis;
  }

  String _safeBase64Decode(String input) {
    try {
      // QQ 音乐返回的 base64 偶尔会带换行，先去掉再解码。
      final String clean = input.replaceAll(RegExp(r'\s'), '');
      final List<int> bytes = base64Decode(clean);
      return utf8.decode(bytes, allowMalformed: true);
    } catch (_) {
      return '';
    }
  }

  Future<String?> _get(String url, {String? referer}) async {
    try {
      final HttpClient client = HttpClient()
        ..connectionTimeout = _timeout
        ..idleTimeout = _timeout;
      final HttpClientRequest req = await client.getUrl(Uri.parse(url));
      req.headers.set(HttpHeaders.userAgentHeader, _userAgent);
      if (referer != null) {
        req.headers.set(HttpHeaders.refererHeader, referer);
      }
      final HttpClientResponse resp = await req.close();
      if (resp.statusCode < 200 || resp.statusCode >= 300) {
        await resp.drain<List<int>>(const <int>[]);
        client.close();
        return null;
      }
      final List<int> bytes = <int>[];
      await for (final List<int> chunk in resp) {
        bytes.addAll(chunk);
      }
      client.close();
      // QQ 音乐接口返回 UTF-8；偶尔会有 BOM，去掉。
      if (bytes.length >= 3 &&
          bytes[0] == 0xEF &&
          bytes[1] == 0xBB &&
          bytes[2] == 0xBF) {
        return utf8.decode(bytes.sublist(3), allowMalformed: true);
      }
      return utf8.decode(bytes, allowMalformed: true);
    } catch (e) {
      debugPrint('NetArtSource._get 失败（$url）：$e');
      return null;
    }
  }

  Future<Uint8List?> _getBytes(String url) async {
    try {
      final HttpClient client = HttpClient()
        ..connectionTimeout = _timeout
        ..idleTimeout = _timeout;
      final HttpClientRequest req = await client.getUrl(Uri.parse(url));
      req.headers.set(HttpHeaders.userAgentHeader, _userAgent);
      final HttpClientResponse resp = await req.close();
      if (resp.statusCode < 200 || resp.statusCode >= 300) {
        await resp.drain<List<int>>(const <int>[]);
        client.close();
        return null;
      }
      final BytesBuilder buf = BytesBuilder();
      await for (final List<int> chunk in resp) {
        buf.add(chunk);
      }
      client.close();
      return buf.takeBytes();
    } catch (e) {
      debugPrint('NetArtSource._getBytes 失败（$url）：$e');
      return null;
    }
  }
}
