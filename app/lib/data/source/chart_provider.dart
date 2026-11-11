import 'dart:convert';
import 'dart:io';

import 'package:flutter/foundation.dart' show debugPrint;
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:path_provider/path_provider.dart';

import '../db/app_database.dart';
import '../library/library_repository.dart';
import '../providers.dart';
import 'lx_searchers.dart';
import 'lx_source.dart';
import 'music_item.dart';

/// 三张网络歌单。名字沿用需求里的说法，数据由可插拔的 [ChartSource] 提供。
enum ChartId { guess, hot, daily30 }

class ChartDefinition {
  const ChartDefinition(this.id, this.title, this.subtitle, this.icon);

  final ChartId id;
  final String title;
  final String subtitle;
  // 图标由页面按 id 取，这里不引 material，保持数据层纯 Dart。
  final int icon;

  static const List<ChartDefinition> all = <ChartDefinition>[
    ChartDefinition(ChartId.guess, '猜你喜欢', '按你常听的歌手找相似曲目', 0),
    ChartDefinition(ChartId.hot, '每日热歌', '各平台热搜歌手的热门歌曲', 1),
    ChartDefinition(ChartId.daily30, '每日三十首', '每天换一组，30 首起步', 2),
  ];

  static ChartDefinition of(ChartId id) => all.firstWhere(
        (ChartDefinition d) => d.id == id,
        orElse: () => all.first,
      );
}

class ChartResult {
  const ChartResult({
    required this.id,
    required this.items,
    required this.fetchedAt,
    required this.fromCache,
    required this.sourceLabel,
  });

  final ChartId id;
  final List<OnlineMusicItem> items;
  final DateTime fetchedAt;
  final bool fromCache;
  final String sourceLabel;
}

/// 榜单数据源接口。内置洛雪实现 + 自定义 JSON 实现都走这里，
/// 换数据源不需要改榜单页。
abstract class ChartSource {
  String get label;

  Future<List<OnlineMusicItem>> load(ChartId id, DateTime day);
}

/// 内置实现：用洛雪的 5 平台公开搜索接口聚合出「热歌 / 每日三十首 /
/// 猜你喜欢」。没有爬各大平台的榜单页 —— 那些接口反爬、cookie、字段变动
/// 都很快，不适合当自用 App 的主数据源；搜索接口稳定且结果自带取流所需的
/// raw musicInfo，能直接播放和下载。
class LxChartSource implements ChartSource {
  const LxChartSource(this._lx, this._localArtistTop);

  final LxSource _lx;
  final Future<List<String>> Function() _localArtistTop;

  @override
  String get label => '内置洛雪搜索';

  /// 这些歌手在各平台搜索接口里都有稳定结果，比「热歌榜」这类词更可靠。
  static const List<String> _artistPool = <String>[
    '周杰伦',
    '林俊杰',
    '陈奕迅',
    '邓紫棋',
    '薛之谦',
    '五月天',
    '周深',
    '孙燕姿',
    '毛不易',
    '张学友',
    '王菲',
    'Beyond',
    '许嵩',
    '汪苏泷',
    '李荣浩',
    '告五人',
    'Taylor Swift',
    'Ed Sheeran',
    'Adele',
    '周华健',
    '张惠妹',
    '梁静茹',
    '林宥嘉',
    '苏打绿',
    '陈粒',
    '赵雷',
    '凤凰传奇',
    '蔡依林',
    '张韶涵',
  ];

  static const List<String> _hotArtists = <String>[
    '周杰伦',
    '林俊杰',
    '陈奕迅',
    '邓紫棋',
    '薛之谦',
    '周深',
  ];

  List<String> _keywordsFor(ChartId id, DateTime day, List<String> favorites) {
    switch (id) {
      case ChartId.hot:
        return _hotArtists;
      case ChartId.daily30:
        // 按日期确定性取 6 个：同一天永远同一组，隔天自动换。
        final int seed = day.year * 10000 + day.month * 100 + day.day;
        const int stride = 7; // 与池长 30 互质，保证不重复
        return <String>[
          for (int i = 0; i < 6; i++)
            _artistPool[(seed + i * stride) % _artistPool.length],
        ];
      case ChartId.guess:
        final List<String> out = <String>[
          ...favorites.where((String s) => s.trim().isNotEmpty).take(5),
        ];
        for (final String a in _hotArtists) {
          if (out.length >= 6) break;
          if (!out.contains(a)) out.add(a);
        }
        return out.take(6).toList();
    }
  }

  @override
  Future<List<OnlineMusicItem>> load(ChartId id, DateTime day) async {
    List<String> favorites = const <String>[];
    if (id == ChartId.guess) {
      try {
        favorites = await _localArtistTop();
      } catch (e) {
        debugPrint('读取本地常听歌手失败：$e');
      }
    }
    final List<String> keywords = _keywordsFor(id, day, favorites);
    final List<List<OnlineMusicItem>> batches = await Future.wait(
      <Future<List<OnlineMusicItem>>>[
        for (int i = 0; i < keywords.length; i++)
          _lx.search(
            LxSearchers.platforms[i % LxSearchers.platforms.length],
            keywords[i],
            1,
          ),
      ],
    );

    // 交错合并：每个关键词轮流贡献一首，避免整张榜单被一个歌手占满。
    final Set<String> seen = <String>{};
    final List<OnlineMusicItem> out = <OnlineMusicItem>[];
    const int perKeyword = 6;
    for (int round = 0; round < perKeyword; round++) {
      for (final List<OnlineMusicItem> batch in batches) {
        if (round >= batch.length) continue;
        final OnlineMusicItem item = batch[round];
        final String key =
            '${item.title.toLowerCase()}|${item.artist.toLowerCase()}'
                .replaceAll(RegExp(r'\s+'), '');
        if (seen.add(key)) out.add(item);
        if (out.length >= 30) return out;
      }
    }
    return out;
  }
}

/// 可选数据源：用户自己给一个返回榜单 JSON 的 URL。
///
/// 支持 `{id}` 占位符（guess / hot / daily30）；JSON 形如
/// `{"items":[{"title":"...","artist":"...","platform":"...", ...}]}`
/// 或直接是数组。字段做宽容归一，第三方接口改字段名也不至于整页空白。
class RemoteJsonChartSource implements ChartSource {
  const RemoteJsonChartSource(this.url);

  final String url;

  @override
  String get label => '自定义榜单';

  @override
  Future<List<OnlineMusicItem>> load(ChartId id, DateTime day) async {
    final String target = url.replaceAll('{id}', id.name);
    final HttpClient client = HttpClient()
      ..connectionTimeout = const Duration(seconds: 15)
      ..idleTimeout = const Duration(seconds: 15);
    try {
      final HttpClientRequest req = await client.getUrl(Uri.parse(target));
      req.headers.set(HttpHeaders.userAgentHeader, 'REmusic/1.0');
      final HttpClientResponse resp = await req.close();
      if (resp.statusCode < 200 || resp.statusCode >= 300) {
        await resp.drain<List<int>>(const <int>[]);
        return const <OnlineMusicItem>[];
      }
      final Object? decoded = jsonDecode(await utf8.decoder.bind(resp).join());
      final List<Object?> raw = decoded is List
          ? decoded
          : (decoded is Map && decoded['items'] is List
              ? decoded['items'] as List<Object?>
              : const <Object?>[]);
      return <OnlineMusicItem>[
        for (int i = 0; i < raw.length && i < 30; i++)
          if (raw[i] is Map)
            _fromRemote(Map<String, dynamic>.from(raw[i]! as Map), i),
      ];
    } catch (e) {
      debugPrint('自定义榜单拉取失败（$target）：$e');
      return const <OnlineMusicItem>[];
    } finally {
      client.close(force: true);
    }
  }

  static OnlineMusicItem _fromRemote(Map<String, dynamic> json, int index) {
    String pick(List<String> keys) {
      for (final String k in keys) {
        final Object? v = json[k];
        if (v != null && '$v'.trim().isNotEmpty) return '$v'.trim();
      }
      return '';
    }

    final String title = pick(<String>['title', 'name', 'songname']);
    final String artist = pick(<String>['artist', 'singer', 'author']);
    int durationMs = 0;
    final Object? dur = json['durationMs'] ?? json['duration'];
    if (dur is num) {
      durationMs = dur.round();
      if (durationMs > 0 && durationMs < 1000) durationMs *= 1000;
    }
    return OnlineMusicItem(
      platform: pick(<String>['platform', 'source']).isEmpty
          ? 'remote'
          : pick(<String>['platform', 'source']),
      id: pick(<String>['id', 'mid', 'songid']).isEmpty
          ? '$title-$artist-$index'
          : pick(<String>['id', 'mid', 'songid']),
      title: title.isEmpty ? '未知歌曲' : title,
      artist: artist,
      album: pick(<String>['album', 'albumname']),
      artwork: pick(<String>['artwork', 'cover', 'pic']),
      durationMs: durationMs,
      raw: json,
    );
  }
}

/// 按天缓存榜单到应用私有目录：同一天再进页面不再联网，
/// 断网时回退到最近一次成功缓存。刷新按钮会强制重拉并覆盖。
class ChartRepository {
  ChartRepository(this.source, {Future<Directory> Function()? cacheDir})
      : _cacheDir = cacheDir ?? _defaultCacheDir;

  final ChartSource source;
  final Future<Directory> Function() _cacheDir;

  static Future<Directory> _defaultCacheDir() async {
    final Directory support = await getApplicationSupportDirectory();
    return Directory('${support.path}/charts');
  }

  Future<Directory> _dir() async {
    final Directory dir = await _cacheDir();
    if (!dir.existsSync()) dir.createSync(recursive: true);
    return dir;
  }

  static String _dayKey(DateTime day) =>
      '${day.year.toString().padLeft(4, '0')}'
      '${day.month.toString().padLeft(2, '0')}'
      '${day.day.toString().padLeft(2, '0')}';

  Future<File> _file(ChartId id, DateTime day) async {
    final Directory dir = await _dir();
    return File('${dir.path}/${id.name}-${_dayKey(day)}.json');
  }

  Future<ChartResult> load(ChartId id, {bool refresh = false}) async {
    final DateTime now = DateTime.now();
    if (!refresh) {
      final ChartResult? cached = await _read(await _file(id, now));
      if (cached != null) return cached;
    }

    final List<OnlineMusicItem> items = await source.load(id, now);
    if (items.isNotEmpty) {
      try {
        final File f = await _file(id, now);
        await f.writeAsString(
          jsonEncode(<String, Object?>{
            'id': id.name,
            'fetchedAt': now.toIso8601String(),
            'items': <Map<String, dynamic>>[
              for (final OnlineMusicItem i in items) i.toJson(),
            ],
          }),
          flush: true,
        );
      } catch (e) {
        debugPrint('写入榜单缓存失败：$e');
      }
      return ChartResult(
        id: id,
        items: items,
        fetchedAt: now,
        fromCache: false,
        sourceLabel: source.label,
      );
    }

    // 联网没拿到：回退最近一次缓存（哪怕不是今天的）。
    final ChartResult? stale = await _readLatest(id);
    if (stale != null) {
      return ChartResult(
        id: id,
        items: stale.items,
        fetchedAt: stale.fetchedAt,
        fromCache: true,
        sourceLabel: '${source.label}（离线缓存）',
      );
    }
    return ChartResult(
      id: id,
      items: const <OnlineMusicItem>[],
      fetchedAt: now,
      fromCache: false,
      sourceLabel: source.label,
    );
  }

  Future<ChartResult?> _read(File file) async {
    try {
      if (!file.existsSync()) return null;
      final Object? decoded = jsonDecode(await file.readAsString());
      if (decoded is! Map) return null;
      final Object? items = decoded['items'];
      if (items is! List) return null;
      return ChartResult(
        id: ChartDefinition.all
            .firstWhere(
              (ChartDefinition d) => d.id.name == decoded['id'],
              orElse: () => ChartDefinition.all.first,
            )
            .id,
        items: <OnlineMusicItem>[
          for (final Object? i in items)
            if (i is Map)
              OnlineMusicItem.fromJson(Map<String, dynamic>.from(i)),
        ],
        fetchedAt: DateTime.tryParse(decoded['fetchedAt']?.toString() ?? '') ??
            DateTime.now(),
        fromCache: true,
        sourceLabel: '本地缓存',
      );
    } catch (e) {
      debugPrint('读取榜单缓存失败：$e');
      return null;
    }
  }

  Future<ChartResult?> _readLatest(ChartId id) async {
    try {
      final Directory dir = await _dir();
      final List<File> files = dir
          .listSync()
          .whereType<File>()
          .where((File f) => f.path
              .split(Platform.pathSeparator)
              .last
              .startsWith('${id.name}-'))
          .toList()
        ..sort((File a, File b) => b.path.compareTo(a.path));
      for (final File f in files) {
        final ChartResult? r = await _read(f);
        if (r != null && r.items.isNotEmpty) return r;
      }
    } catch (e) {
      debugPrint('回退榜单缓存失败：$e');
    }
    return null;
  }

  Future<void> clear() async {
    try {
      final Directory dir = await _dir();
      for (final FileSystemEntity e in dir.listSync()) {
        if (e is File) e.deleteSync();
      }
    } catch (e) {
      debugPrint('清理榜单缓存失败：$e');
    }
  }
}

// ------------------------------------------------------------------ 设置

enum ChartSourceMode { builtin, custom }

class ChartSourceSettings {
  const ChartSourceSettings({
    this.mode = ChartSourceMode.builtin,
    this.url = '',
  });

  final ChartSourceMode mode;
  final String url;
}

final StateNotifierProvider<ChartSourceController, ChartSourceSettings>
    chartSourceSettingsProvider =
    StateNotifierProvider<ChartSourceController, ChartSourceSettings>(
  (Ref ref) => ChartSourceController(ref.watch(databaseProvider)),
);

class ChartSourceController extends StateNotifier<ChartSourceSettings> {
  ChartSourceController(this._db) : super(const ChartSourceSettings()) {
    _restore();
  }

  final AppDatabase _db;
  static const String kMode = 'chart_source_mode';
  static const String kUrl = 'chart_source_url';

  Future<void> _restore() async {
    try {
      final String? mode = await _db.readPref(kMode);
      final String? url = await _db.readPref(kUrl);
      if (!mounted) return;
      state = ChartSourceSettings(
        mode: ChartSourceMode.values.firstWhere(
          (ChartSourceMode m) => m.name == mode,
          orElse: () => ChartSourceMode.builtin,
        ),
        url: url ?? '',
      );
    } catch (e) {
      debugPrint('读取榜单数据源设置失败：$e');
    }
  }

  Future<void> setBuiltin() async {
    state = const ChartSourceSettings();
    await _save();
  }

  Future<void> setCustom(String url) async {
    state = ChartSourceSettings(mode: ChartSourceMode.custom, url: url.trim());
    await _save();
  }

  Future<void> _save() async {
    try {
      await _db.writePref(kMode, state.mode.name);
      await _db.writePref(kUrl, state.url);
    } catch (e) {
      debugPrint('保存榜单数据源设置失败：$e');
    }
  }
}

// ------------------------------------------------------------------ Provider

final Provider<ChartSource> chartSourceProvider =
    Provider<ChartSource>((Ref ref) {
  final ChartSourceSettings s = ref.watch(chartSourceSettingsProvider);
  if (s.mode == ChartSourceMode.custom && s.url.isNotEmpty) {
    return RemoteJsonChartSource(s.url);
  }
  final LxSource lx = ref.watch(lxSourceProvider);
  final LibraryRepository repo = ref.watch(libraryRepositoryProvider);
  return LxChartSource(lx, () async {
    try {
      final List<TrackRow> rows =
          await repo.watchTracks().first.timeout(const Duration(seconds: 3));
      final Map<String, int> score = <String, int>{};
      for (final TrackRow t in rows) {
        final String a = t.artist.trim();
        if (a.isEmpty || a == '未知艺术家') continue;
        score[a] = (score[a] ?? 0) + t.playCount + (t.favorite ? 8 : 0);
      }
      final List<String> sorted = score.keys.toList()
        ..sort(
            (String a, String b) => (score[b] ?? 0).compareTo(score[a] ?? 0));
      return sorted.take(6).toList();
    } catch (e) {
      debugPrint('本地常听歌手统计失败：$e');
      return const <String>[];
    }
  });
});

final Provider<ChartRepository> chartRepositoryProvider =
    Provider<ChartRepository>((Ref ref) {
  return ChartRepository(ref.watch(chartSourceProvider));
});
