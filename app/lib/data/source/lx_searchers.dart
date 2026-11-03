import 'dart:convert';
import 'dart:io';

import 'package:flutter/foundation.dart';

import 'music_item.dart';

/// 洛雪内置源搜索：5 个平台的公开搜索接口，全部明文 GET、无加密。
///
/// 洛雪（LX Music）的自定义源脚本只做「musicInfo → 直链/歌词/封面」，
/// 不含搜索；搜索是内置源在 App 侧实现的。这里把它移植成纯 Dart：
///
///   wy  网易云   music.163.com/api/search/get/web
///   tx  QQ音乐   u.y.qq.com/cgi-bin/musicu.fcg (DoSearchForQQMusicDesktop)
///   kw  酷我     search.kuwo.cn/r.s（返回单引号字面量，不是严格 JSON）
///   kg  酷狗     mobilecdn.kugou.com/api/v3/search/song
///   mg  咪咕     app.c.nf.migu.cn/MIGUM2.0/v1.0/content/search_all.do
///
/// 参考洛雪音源的开源实现（lx-apk 的 searchers.py）移植。
///
/// 统一返回 [OnlineMusicItem]，[OnlineMusicItem.raw] 保存「取流所需」的
/// 完整 musicInfo（含各平台专属字段，如 tx 的 songmid/strMediaMid、
/// mg 的 copyrightId），取流时原样传给洛雪脚本的 request 事件。
class LxSearchers {
  const LxSearchers();

  static const int _pageSize = 30;

  /// 支持的平台代号（跟洛雪一致）。
  static const List<String> platforms = <String>['wy', 'tx', 'kw', 'kg', 'mg'];

  static String platformName(String platform) => switch (platform) {
        'wy' => '网易云',
        'tx' => 'QQ音乐',
        'kw' => '酷我',
        'kg' => '酷狗',
        'mg' => '咪咕',
        _ => platform,
      };

  /// 按平台搜索一页。返回空列表表示无结果 / 失败（失败静默，不抛给 UI）。
  Future<List<OnlineMusicItem>> search(
    String platform,
    String keyword,
    int page,
  ) async {
    if (keyword.trim().isEmpty) return const <OnlineMusicItem>[];
    try {
      switch (platform) {
        case 'wy':
          return await _searchNetease(keyword, page);
        case 'tx':
          return await _searchQq(keyword, page);
        case 'kw':
          return await _searchKuwo(keyword, page);
        case 'kg':
          return await _searchKugou(keyword, page);
        case 'mg':
          return await _searchMigu(keyword, page);
        default:
          return const <OnlineMusicItem>[];
      }
    } catch (e) {
      debugPrint('洛雪搜索失败（$platform/$keyword）：$e');
      return const <OnlineMusicItem>[];
    }
  }

  // ---------------------------------------------------------------- 网易云

  Future<List<OnlineMusicItem>> _searchNetease(String keyword, int page) async {
    final int offset = (page - 1) * _pageSize;
    final String url =
        'https://music.163.com/api/search/get/web?s=${Uri.encodeComponent(keyword)}'
        '&type=1&offset=$offset&limit=$_pageSize';
    final Object? data = await _getJson(url, referer: 'https://music.163.com/');
    if (data is! Map) return const <OnlineMusicItem>[];

    // 限流：HTTP 仍 200，body 是 {"code":406}。
    if (data['code'] == 406) return const <OnlineMusicItem>[];

    final Object? result = data['result'];
    if (result is! Map) return const <OnlineMusicItem>[];
    final Object? songs = result['songs'];
    if (songs is! List) return const <OnlineMusicItem>[];

    return <OnlineMusicItem>[
      for (final Object? s in songs)
        if (s is Map)
          _fromNetease(Map<String, dynamic>.from(s)),
    ];
  }

  OnlineMusicItem _fromNetease(Map<String, dynamic> s) {
    final String id = '${s['id'] ?? ''}';
    final String name = _clean('${s['name'] ?? ''}');
    final List<Object?> artists =
        (s['artists'] as List<Object?>?) ?? const <Object?>[];
    final String singer = artists
        .whereType<Map>()
        .map((Map a) => '${a['name'] ?? ''}')
        .where((String n) => n.isNotEmpty)
        .join('、');
    final Object? album = s['album'];
    final String albumName = album is Map ? '${album['name'] ?? ''}' : '';
    final String picUrl = album is Map ? '${album['picUrl'] ?? ''}' : '';

    // 网易云 duration 是毫秒。
    final int durationMs = _toInt(s['duration']);

    return OnlineMusicItem(
      platform: 'lx_wy',
      id: id,
      title: name.isEmpty ? '未知歌曲' : name,
      artist: singer,
      album: albumName,
      artwork: picUrl,
      durationMs: durationMs,
      raw: <String, dynamic>{
        'source': 'wy',
        'id': id,
        'name': name,
        'singer': singer,
        'albumName': albumName,
        'interval': durationMs ~/ 1000,
      },
    );
  }

  // ---------------------------------------------------------------- QQ 音乐

  Future<List<OnlineMusicItem>> _searchQq(String keyword, int page) async {
    final Map<String, dynamic> req = <String, dynamic>{
      'req_1': <String, dynamic>{
        'module': 'music.search.SearchCgiService',
        'method': 'DoSearchForQQMusicDesktop',
        'param': <String, dynamic>{
          'query': keyword,
          'num_per_page': _pageSize,
          'page_num': page,
        },
      },
    };
    final String url =
        'https://u.y.qq.com/cgi-bin/musicu.fcg?format=json&data='
        '${Uri.encodeComponent(jsonEncode(req))}';
    final Object? data = await _getJson(url, referer: 'https://y.qq.com/');
    if (data is! Map) return const <OnlineMusicItem>[];

    List<Object?> list = const <Object?>[];
    try {
      final Object? body = data['req_1']?['data']?['body']?['song']?['list'];
      if (body is List) list = body;
    } catch (_) {
      return const <OnlineMusicItem>[];
    }
    if (list.isEmpty) return const <OnlineMusicItem>[];

    return <OnlineMusicItem>[
      for (final Object? s in list)
        if (s is Map) _fromQq(Map<String, dynamic>.from(s)),
    ];
  }

  OnlineMusicItem _fromQq(Map<String, dynamic> s) {
    final String mid = '${s['mid'] ?? s['songmid'] ?? ''}';
    final String name = _clean('${s['name'] ?? s['title'] ?? ''}');
    final Object? file = s['file'];
    final String mediaMid =
        file is Map ? '${file['media_mid'] ?? ''}' : '';
    final Object? album = s['album'];
    final String albumName = album is Map ? '${album['name'] ?? ''}' : '';
    final String albumMid = album is Map ? '${album['mid'] ?? ''}' : '';
    final List<Object?> singers =
        (s['singer'] as List<Object?>?) ?? const <Object?>[];
    final String singer = singers
        .whereType<Map>()
        .map((Map a) => '${a['name'] ?? ''}')
        .where((String n) => n.isNotEmpty)
        .join('、');

    // QQ interval 是秒。
    final int durationMs = _toInt(s['interval']) * 1000;
    final String strMediaMid = mediaMid.isNotEmpty ? mediaMid : mid;

    // 封面：有 albumMid 就拼 y.gtimg.cn 的专辑图。
    final String artwork = albumMid.isNotEmpty
        ? 'https://y.gtimg.cn/music/photo_new/T002R300x300M000$albumMid.jpg'
        : '';

    return OnlineMusicItem(
      platform: 'lx_tx',
      id: mid,
      title: name.isEmpty ? '未知歌曲' : name,
      artist: singer,
      album: albumName,
      artwork: artwork,
      durationMs: durationMs,
      raw: <String, dynamic>{
        'source': 'tx',
        'id': mid,
        'songmid': mid,
        'strMediaMid': strMediaMid,
        'mediaMid': strMediaMid,
        'albumMid': albumMid,
        'name': name,
        'singer': singer,
        'albumName': albumName,
        'interval': durationMs ~/ 1000,
      },
    );
  }

  // ---------------------------------------------------------------- 酷我

  Future<List<OnlineMusicItem>> _searchKuwo(String keyword, int page) async {
    // 酷我的 r.s 返回「单引号」类 Python 字面量，不是严格 JSON。
    final String url =
        'https://search.kuwo.cn/r.s?all=${Uri.encodeComponent(keyword)}'
        '&ft=music&itemset=web_2013&client=kt&pn=${page - 1}&rn=$_pageSize'
        '&rformat=json&encoding=utf8';
    final String? text = await _get(url, referer: 'https://www.kuwo.cn/');
    if (text == null) return const <OnlineMusicItem>[];

    final Object? data = _decodeLenient(text);
    if (data is! Map) return const <OnlineMusicItem>[];
    final Object? items = data['abslist'];
    if (items is! List) return const <OnlineMusicItem>[];

    return <OnlineMusicItem>[
      for (final Object? s in items)
        if (s is Map) _fromKuwo(Map<String, dynamic>.from(s)),
    ];
  }

  OnlineMusicItem _fromKuwo(Map<String, dynamic> s) {
    // MUSICRID 形如 MUSIC_321946135，去掉前缀得纯 id。
    String id = '${s['MUSICRID'] ?? ''}';
    id = id.replaceFirst('MUSIC_', '');
    if (id.isEmpty) id = '${s['DC_TARGETID'] ?? ''}';

    final String name = _clean('${s['SONGNAME'] ?? ''}');
    final String singer = _clean('${s['ARTIST'] ?? ''}');
    final String albumName = _clean('${s['ALBUM'] ?? ''}');
    final int durationMs = _toInt(s['DURATION']) * 1000;

    return OnlineMusicItem(
      platform: 'lx_kw',
      id: id,
      title: name.isEmpty ? '未知歌曲' : name,
      artist: singer,
      album: albumName,
      artwork: '',
      durationMs: durationMs,
      raw: <String, dynamic>{
        'source': 'kw',
        'id': id,
        'name': name,
        'singer': singer,
        'albumName': albumName,
        'interval': durationMs ~/ 1000,
      },
    );
  }

  // ---------------------------------------------------------------- 酷狗

  Future<List<OnlineMusicItem>> _searchKugou(String keyword, int page) async {
    final String url =
        'https://mobilecdn.kugou.com/api/v3/search/song'
        '?keyword=${Uri.encodeComponent(keyword)}&page=$page'
        '&pagesize=$_pageSize&format=json';
    final Object? data = await _getJson(url, referer: 'https://m.kugou.com/');
    if (data is! Map) return const <OnlineMusicItem>[];
    final Object? info = data['data']?['info'];
    if (info is! List) return const <OnlineMusicItem>[];

    return <OnlineMusicItem>[
      for (final Object? s in info)
        if (s is Map) _fromKugou(Map<String, dynamic>.from(s)),
    ];
  }

  OnlineMusicItem _fromKugou(Map<String, dynamic> s) {
    final String hash = '${s['hash'] ?? ''}';
    final String name = _clean('${s['songname'] ?? ''}');
    final String singer = _clean('${s['singername'] ?? ''}');
    final String albumName = _clean('${s['album_name'] ?? ''}');
    final String albumId = '${s['album_id'] ?? ''}';
    final String audioId = '${s['audio_id'] ?? ''}';
    final int durationMs = _toInt(s['duration']) * 1000;

    return OnlineMusicItem(
      platform: 'lx_kg',
      id: hash,
      title: name.isEmpty ? '未知歌曲' : name,
      artist: singer,
      album: albumName,
      artwork: '',
      durationMs: durationMs,
      raw: <String, dynamic>{
        'source': 'kg',
        'id': hash,
        'hash': hash,
        'album_id': albumId,
        'audio_id': audioId,
        'name': name,
        'singer': singer,
        'albumName': albumName,
        'interval': durationMs ~/ 1000,
      },
    );
  }

  // ---------------------------------------------------------------- 咪咕

  Future<List<OnlineMusicItem>> _searchMigu(String keyword, int page) async {
    final String searchSwitch =
        Uri.encodeComponent('{"song":1}');
    final String url =
        'https://app.c.nf.migu.cn/MIGUM2.0/v1.0/content/search_all.do'
        '?text=${Uri.encodeComponent(keyword)}&pageNo=$page&pageSize=$_pageSize'
        '&isCopyright=1&sort=1&searchSwitch=$searchSwitch';
    final Object? data = await _getJson(url, referer: 'https://music.migu.cn/');
    if (data is! Map) return const <OnlineMusicItem>[];
    final Object? result = data['songResultData']?['result'];
    if (result is! List) return const <OnlineMusicItem>[];

    return <OnlineMusicItem>[
      for (final Object? s in result)
        if (s is Map) _fromMigu(Map<String, dynamic>.from(s)),
    ];
  }

  OnlineMusicItem _fromMigu(Map<String, dynamic> s) {
    final String copyrightId = '${s['copyrightId'] ?? ''}';
    final String id = '${s['id'] ?? ''}';
    final String name = _clean('${s['name'] ?? ''}');

    final Object? singers = s['singers'] ?? s['singerList'];
    String singer = '';
    if (singers is List) {
      singer = singers
          .whereType<Map>()
          .map((Map a) => '${a['name'] ?? ''}')
          .where((String n) => n.isNotEmpty)
          .join('、');
    } else if (singers != null) {
      singer = '$singers';
    }

    final Object? albums = s['albums'];
    String albumName = '';
    String cover = '';
    if (albums is List && albums.isNotEmpty && albums.first is Map) {
      final Map a = albums.first as Map;
      albumName = '${a['name'] ?? ''}';
      cover = '${a['cover'] ?? ''}';
    }

    final int durationMs = _toInt(s['duration']) * 1000;

    return OnlineMusicItem(
      platform: 'lx_mg',
      id: id,
      title: name.isEmpty ? '未知歌曲' : name,
      artist: singer,
      album: albumName,
      artwork: cover,
      durationMs: durationMs,
      raw: <String, dynamic>{
        'source': 'mg',
        'id': id,
        'copyrightId': copyrightId,
        'name': name,
        'singer': singer,
        'albumName': albumName,
        'interval': durationMs ~/ 1000,
      },
    );
  }

  // ---------------------------------------------------------------- HTTP 与工具

  Future<Object?> _getJson(String url, {String? referer}) async {
    final String? text = await _get(url, referer: referer);
    if (text == null || text.trim().isEmpty) return null;
    try {
      return jsonDecode(text);
    } catch (_) {
      return _decodeLenient(text);
    }
  }

  /// 先按标准 JSON 解，失败再按「单引号字面量」兜底（酷我等）。
  Object? _decodeLenient(String text) {
    try {
      return jsonDecode(text);
    } catch (_) {
      try {
        return jsonDecode(_kuwoToJson(text));
      } catch (_) {
        return null;
      }
    }
  }

  Future<String?> _get(String url, {String? referer}) async {
    try {
      final HttpClient client = HttpClient()
        ..connectionTimeout = const Duration(seconds: 15)
        ..idleTimeout = const Duration(seconds: 15);
      final HttpClientRequest req = await client.getUrl(Uri.parse(url));
      req.headers.set(
        HttpHeaders.userAgentHeader,
        'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 '
        '(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36',
      );
      if (referer != null && referer.isNotEmpty) {
        req.headers.set(HttpHeaders.refererHeader, referer);
      }
      final HttpClientResponse resp = await req.close();
      if (resp.statusCode < 200 || resp.statusCode >= 300) {
        await resp.drain<List<int>>(const <int>[]);
        client.close();
        return null;
      }
      final String text = await utf8.decoder.bind(resp).join();
      client.close();
      return text;
    } catch (e) {
      debugPrint('洛雪 HTTP 失败（$url）：$e');
      return null;
    }
  }

  /// 把酷我的「单引号字面量」转成标准 JSON。
  ///
  /// 例如 `{'abslist':[{'SONGNAME':'xx'}]}` → `{"abslist":[{"SONGNAME":"xx"}]}`。
  /// 用状态机处理：单引号内内容原样保留（字符串内的双引号转义），
  /// 字符串外的单引号作为定界符换成双引号。
  static String _kuwoToJson(String text) {
    final StringBuffer out = StringBuffer();
    bool inStr = false;
    for (int i = 0; i < text.length; i++) {
      final String ch = text[i];
      if (inStr) {
        if (ch == r'\') {
          out.write(ch);
          if (i + 1 < text.length) {
            out.write(text[i + 1]);
            i++;
          }
          continue;
        }
        if (ch == "'") {
          inStr = false;
          out.write('"');
          continue;
        }
        if (ch == '"') {
          out.write(r'\"');
          continue;
        }
        out.write(ch);
      } else {
        if (ch == "'") {
          inStr = true;
          out.write('"');
          continue;
        }
        out.write(ch);
      }
    }
    return out.toString();
  }

  static String _clean(String s) {
    if (s.isEmpty) return '';
    final String out = s
        .replaceAll('&nbsp;', ' ')
        .replaceAll('&amp;', '&')
        .replaceAll('&quot;', '"')
        .replaceAll('&#39;', "'")
        .replaceAll('&lt;', '<')
        .replaceAll('&gt;', '>');
    return out.replaceAll(RegExp(r'\s+'), ' ').trim();
  }

  static int _toInt(Object? v) {
    if (v is num) return v.round();
    if (v is String) return int.tryParse(v) ?? 0;
    return 0;
  }
}
