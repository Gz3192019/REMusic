import 'dart:io';

import 'package:drift/drift.dart';
import 'package:flutter/foundation.dart';
import 'package:path_provider/path_provider.dart';
import 'package:permission_handler/permission_handler.dart';

import '../db/app_database.dart';
import '../source/music_item.dart';
import 'audio_files.dart';
import 'library_scanner.dart';
import 'track_draft.dart';

enum ImportPhase { discovering, probing, writing, done, failed }

/// 一次导入的可观察状态。
class ImportProgress {
  const ImportProgress({
    required this.phase,
    this.root = '',
    this.discovered = 0,
    this.processed = 0,
    this.added = 0,
    this.updated = 0,
    this.unchanged = 0,
    this.missing = 0,
    this.failed = 0,
    this.needsKey = 0,
    this.elapsedMs = 0,
    this.message,
    this.issues = const <String>[],
  });

  final ImportPhase phase;
  final String root;
  final int discovered;
  final int processed;
  final int added;
  final int updated;

  /// 库里已有、本次跳过解析的数量（增量扫描的主要收益）。
  final int unchanged;
  final int missing;
  final int failed;

  /// 加密文件里「算法层面拿不到密钥」的数量，例如 QQ 新版 STag / MusicEx。
  final int needsKey;
  final int elapsedMs;
  final String? message;

  /// 最近几条问题描述，给 UI 展示（最多 5 条，避免无上限增长）。
  final List<String> issues;

  double get fraction {
    if (discovered <= 0) return 0;
    final double f = processed / discovered;
    return f > 1 ? 1 : f;
  }

  bool get isRunning =>
      phase == ImportPhase.discovering ||
      phase == ImportPhase.probing ||
      phase == ImportPhase.writing;
}

/// 音乐库的数据入口：扫描 → 写库 → 标记缺失 → 清理解密缓存。
class LibraryRepository {
  LibraryRepository(
    this._db, {
    LibraryScanner scanner = const LibraryScanner(),
    Future<Directory> Function()? unlockDir,
  })  : _scanner = scanner,
        _unlockDirProvider = unlockDir ?? _defaultUnlockDir;

  final AppDatabase _db;
  final LibraryScanner _scanner;
  final Future<Directory> Function() _unlockDirProvider;

  /// 每批写库条数。太小会让 SQLite 事务开销占大头，太大则中断丢得多。
  static const int _flushBatch = 128;

  static Future<Directory> _defaultUnlockDir() async {
    Directory base;
    try {
      base = await getApplicationSupportDirectory();
    } catch (_) {
      // 没有平台通道时（纯 Dart 环境）退回临时目录，保证功能可用。
      base = Directory.systemTemp;
    }
    final Directory dir = Directory('${base.path}/unlocked');
    if (!dir.existsSync()) dir.createSync(recursive: true);
    return dir;
  }

  Future<Directory> unlockDir() => _unlockDirProvider();

  /// 下载目录：公共 Music/remusic，方便用户用其他播放器直接打开。
  ///
  /// 写公共目录需要「所有文件访问」权限（MANAGE_EXTERNAL_STORAGE，
  /// Android 11+），[downloadOnline] 会在下载前检查并给出引导。
  Future<Directory> _downloadDir() async {
    final List<Directory>? dirs =
        await getExternalStorageDirectories(type: StorageDirectory.music);
    final Directory? music = (dirs == null || dirs.isEmpty) ? null : dirs.first;
    if (music == null) {
      // 拿不到公共目录（桌面/测试环境）就退回应用私有目录，保证功能可用。
      final Directory support = await getApplicationSupportDirectory();
      final Directory fallback = Directory('${support.path}/downloads');
      if (!fallback.existsSync()) fallback.createSync(recursive: true);
      return fallback;
    }
    final Directory dir = Directory('${music.path}/remusic');
    if (!dir.existsSync()) dir.createSync(recursive: true);
    return dir;
  }

  static const String _downloadUa =
      'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 '
      '(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36';

  /// 把一首在线音乐下载到本地公共「Music/remusic」目录并入库（source='download'）。
  ///
  /// [url] 由调用方先取流得到（在线取流不在本类职责内）。已存在同名文件时
  /// 直接提示已下载，不做覆盖。返回错误信息；null 表示成功。
  Future<String?> downloadOnline(OnlineMusicItem item, String url) async {
    if (url.isEmpty) return '没有可下载的地址';

    // 写公共 Music/remusic 需要「所有文件访问」权限（Android 11+）。
    try {
      final PermissionStatus ps =
          await Permission.manageExternalStorage.status;
      if (!ps.isGranted) {
        return '需要「所有文件访问」权限才能写入公共 Music/remusic 目录：'
            '请到系统设置 → 应用 → REMusic → 权限里打开「所有文件访问」后重试';
      }
    } catch (_) {
      // 桌面/测试环境无权限插件：放行，让逻辑照常跑。
    }

    try {
      final Directory dir = await _downloadDir();
      final String ext = _extFromUrl(url);
      final String base = _safeFileName(item.title, item.artist);
      final File file = File('${dir.path}/$base$ext');
      if (file.existsSync() && file.lengthSync() > 0) {
        return '已在下载目录，无需重复下载：${item.title}';
      }

      final HttpClient client = HttpClient()
        ..connectionTimeout = const Duration(seconds: 20)
        ..idleTimeout = const Duration(seconds: 20);
      try {
        final HttpClientRequest req = await client.getUrl(Uri.parse(url));
        req.headers.set(HttpHeaders.userAgentHeader, _downloadUa);
        final HttpClientResponse resp = await req.close();
        if (resp.statusCode < 200 || resp.statusCode >= 300) {
          await resp.drain<List<int>>(const <int>[]);
          client.close();
          return '下载失败（HTTP ${resp.statusCode}）';
        }
        final IOSink sink = file.openWrite();
        await resp.pipe(sink);
        await sink.flush();
        await sink.close();
        client.close();
      } catch (e) {
        client.close(force: true);
        if (file.existsSync()) {
          try {
            file.deleteSync();
          } catch (_) {
            // 删不掉不影响结果，可能是被占用。
          }
        }
        return '下载失败：$e';
      }

      final int size = await file.length();
      await _db.upsertTracks(<TracksCompanion>[
        TracksCompanion.insert(
          path: file.path,
          addedAt: DateTime.now(),
          title: Value<String>(item.title),
          artist: Value<String>(item.artist),
          album: Value<String>(item.album),
          albumArtist: const Value<String>(''),
          genre: const Value<String>(''),
          trackNumber: const Value<int?>(null),
          discNumber: const Value<int?>(null),
          year: const Value<int?>(null),
          durationMs: Value<int>(item.durationMs),
          bitrate: const Value<int?>(null),
          sampleRate: const Value<int?>(null),
          sizeBytes: Value<int>(size),
          codec: Value<String>(ext.replaceAll('.', '')),
          folder: Value<String>(dir.path),
          searchKey: Value<String>(<String>[
            item.title,
            item.artist,
            item.album,
            base,
          ]
              .where((String s) => s.isNotEmpty)
              .join(' ')
              .toLowerCase()),
          missing: const Value<bool>(false),
          fileModifiedAt: Value<DateTime?>(DateTime.now()),
          source: const Value<String>('download'),
          originPath: const Value<String?>(null),
          originSize: const Value<int?>(null),
          originMtimeSec: const Value<int?>(null),
        ),
      ]);
      debugPrint('下载成功并入库：${item.title} - ${item.artist}');
      return null;
    } catch (e) {
      debugPrint('下载音乐失败：$e');
      return '下载失败：$e';
    }
  }

  /// 从 URL 推断音频扩展名；识别不出就用 .mp3。
  String _extFromUrl(String url) {
    final String path = Uri.tryParse(url)?.path ?? url;
    final int dot = path.lastIndexOf('.');
    if (dot >= 0 && path.length - dot <= 6) {
      final String ext = path.substring(dot).toLowerCase();
      if (RegExp(r'^\.[a-z0-9]{2,5}$').hasMatch(ext)) return ext;
    }
    return '.mp3';
  }

  /// 安全的下载文件名：「艺术家 - 歌名」，剔除路径非法字符。
  String _safeFileName(String title, String artist) {
    String clean(String s) =>
        s.trim().replaceAll(RegExp(r'[\\/:*?"<>|\r\n]+'), '_');
    final String t = clean(title);
    final String a = clean(artist);
    final String base = a.isEmpty ? t : '$a - $t';
    return base.isEmpty ? 'download' : base;
  }

  /// 导入（或重新扫描）一个目录。
  ///
  /// 行为约定：
  /// - 已存在的路径只更新标签，**保留首次入库时间**（「最近添加」排序才有意义）；
  /// - 大小与修改时间都没变的文件直接跳过解析（增量）；
  /// - 加密文件（QQ 音乐 / 网易云 / 酷狗 / 喜马拉雅）自动解到缓存目录，再当普通曲目入库；
  /// - 扫描完成后，本目录下这次没见到的记录标 missing，不删；
  /// - 任何阶段出错都要把已解析的部分先落库，不能白扫一遍。
  Stream<ImportProgress> importFolder(String rawRoot) async* {
    final String root = normalizePath(rawRoot);
    final DateTime startedAt = DateTime.now();
    final Stopwatch sw = Stopwatch()..start();

    final List<TrackRow> all = await _db.allTracks();
    // 旧记录整行留着：收藏 / 播放次数 / 最后播放时间也要跟着带回去，
    // 否则 insertOrReplace 会把它们重置成默认值（重新扫描一次收藏就没了）。
    final Map<String, TrackRow> existingByPath = <String, TrackRow>{
      for (final TrackRow r in all) r.path: r,
    };
    final String prefix = pathPrefix(root);
    final List<KnownFile> known = <KnownFile>[
      for (final TrackRow r in all)
        if (_knownKey(r).startsWith(prefix))
          KnownFile(
            key: _knownKey(r),
            path: r.path,
            size: r.source == 'unlocked' ? (r.originSize ?? -1) : r.sizeBytes,
            mtimeSec: r.source == 'unlocked'
                ? (r.originMtimeSec ?? -1)
                : (r.fileModifiedAt?.millisecondsSinceEpoch ?? 0) ~/ 1000,
          ),
    ];
    final List<String> knownPaths = <String>[
      for (final KnownFile k in known) k.path,
    ];

    final Directory cache = await unlockDir();
    await _db.addFolder(root, baseNameOf(root));

    final List<TracksCompanion> buffer = <TracksCompanion>[];
    final Set<String> seen = <String>{};
    final List<String> issues = <String>[];

    int discovered = 0;
    int processed = 0;
    int added = 0;
    int updated = 0;
    int unchanged = 0;
    int failed = 0;
    int needsKey = 0;
    int lastYieldSeq = 0;
    int lastYieldMs = 0;

    yield ImportProgress(
      phase: ImportPhase.discovering,
      root: root,
      message: '正在遍历目录…',
    );

    Future<void> flush() async {
      if (buffer.isEmpty) return;
      final List<TracksCompanion> rows = List<TracksCompanion>.of(buffer);
      buffer.clear();
      await _db.upsertTracks(rows);
    }

    try {
      await for (final ScanEvent event in _scanner.scan(
        root,
        cacheDir: normalizePath(cache.path),
        known: known,
      )) {
        if (event is ScanDiscovered) {
          discovered = event.total;
          processed = 0;
          yield ImportProgress(
            phase: ImportPhase.probing,
            root: root,
            discovered: discovered,
            elapsedMs: sw.elapsedMilliseconds,
          );
        } else if (event is ScanFound) {
          processed = event.processed;
          final TrackDraft track = event.track;
          seen.add(track.path);
          final TrackRow? existing = existingByPath[track.path];
          if (existing == null) {
            added++;
            buffer.add(_draftToCompanion(track, startedAt));
          } else {
            updated++;
            buffer.add(_draftToCompanion(
              track,
              existing.addedAt,
              existing: existing,
            ));
          }
          if (buffer.length >= _flushBatch) {
            await flush();
          }
        } else if (event is ScanUnchanged) {
          processed = event.processed;
          unchanged++;
          seen.add(event.path);
        } else if (event is ScanIssue) {
          processed = event.processed;
          if (event.needsKey) needsKey++;
          if (issues.length < 5) {
            issues.add('${baseNameOf(event.path)}：${event.message}');
          }
        } else if (event is ScanFinished) {
          failed = event.failed;
          processed = event.total;
        }

        // 每 40 个或 150 ms 回报一次，避免每个文件一次 setState 把 UI 拖死。
        if (processed - lastYieldSeq >= 40 ||
            sw.elapsedMilliseconds - lastYieldMs >= 150) {
          lastYieldSeq = processed;
          lastYieldMs = sw.elapsedMilliseconds;
          yield ImportProgress(
            phase: ImportPhase.probing,
            root: root,
            discovered: discovered,
            processed: processed,
            added: added,
            updated: updated,
            unchanged: unchanged,
            failed: failed,
            needsKey: needsKey,
            elapsedMs: sw.elapsedMilliseconds,
            issues: issues,
          );
        }
      }

      yield ImportProgress(
        phase: ImportPhase.writing,
        root: root,
        discovered: discovered,
        processed: processed,
        added: added,
        updated: updated,
        unchanged: unchanged,
        failed: failed,
        needsKey: needsKey,
        elapsedMs: sw.elapsedMilliseconds,
        issues: issues,
        message: '正在写入数据库…',
      );

      await flush();

      // 这次见到的恢复为「未丢失」，没见到的标 missing。
      await _db.clearMissing(seen.toList());
      final List<String> gone =
          knownPaths.where((String p) => !seen.contains(p)).toList();
      final int missing = await _db.markMissing(gone);

      final int pruned = await pruneUnlockCache(cache);
      await _db.touchFolder(root);
      sw.stop();

      yield ImportProgress(
        phase: ImportPhase.done,
        root: root,
        discovered: discovered,
        processed: processed,
        added: added,
        updated: updated,
        unchanged: unchanged,
        missing: missing,
        failed: failed,
        needsKey: needsKey,
        elapsedMs: sw.elapsedMilliseconds,
        issues: issues,
        message: pruned > 0 ? '清理了 $pruned 个失效的解密缓存' : null,
      );
    } catch (e) {
      await flush();
      sw.stop();
      yield ImportProgress(
        phase: ImportPhase.failed,
        root: root,
        discovered: discovered,
        processed: processed,
        added: added,
        updated: updated,
        unchanged: unchanged,
        failed: failed,
        needsKey: needsKey,
        elapsedMs: sw.elapsedMilliseconds,
        issues: issues,
        message: '$e',
      );
    }
  }

  /// 删掉缓存里不再被任何曲目引用的解密产物。
  ///
  /// 只认我们自己的命名（16 位十六进制 + 音频扩展名），不碰目录里别的东西。
  Future<int> pruneUnlockCache(Directory cache) async {
    if (!cache.existsSync()) return 0;
    final String cachePrefix = pathPrefix(cache.path);
    final List<TrackRow> rows = await _db.allTracks();

    // 原文件已经消失的解锁记录属于纯派生数据：连记录带缓存一起清掉，
    // 普通曲目（文件被删）则保留 missing 记录，只清不删。
    final List<String> orphanRows = <String>[
      for (final TrackRow r in rows)
        if (r.missing && r.path.startsWith(cachePrefix)) r.path,
    ];
    if (orphanRows.isNotEmpty) {
      await _db.deleteTracks(orphanRows);
    }
    final Set<String> keep = <String>{
      for (final TrackRow r in rows)
        if (!r.missing) r.path,
    };
    final RegExp namePattern = RegExp(r'^[0-9a-f]{16}\.[a-z0-9]{1,5}$');

    int removed = 0;
    try {
      await for (final FileSystemEntity entity in cache.list()) {
        if (entity is! File) continue;
        final String name = baseNameOf(entity.path);
        if (!namePattern.hasMatch(name)) continue;
        if (keep.contains(normalizePath(entity.path))) continue;
        try {
          entity.deleteSync();
          removed++;
        } on FileSystemException {
          // 正在使用/被占用就下次再清，不影响本次结果。
        }
      }
    } on FileSystemException {
      return removed;
    }
    return removed;
  }

  Stream<List<TrackRow>> watchTracks({
    String query = '',
    TrackSort sort = TrackSort.titleAsc,
    LibraryFilter filter = LibraryFilter.all,
  }) =>
      _db.watchTracks(query: query, sort: sort, filter: filter);

  Stream<Set<String>> watchFavoritePaths() => _db.watchFavoritePaths();

  Future<void> setFavorite(String path, bool value) =>
      _db.setFavorite(path, value);

  Future<void> recordPlay(String path) => _db.recordPlay(path);

  Future<PlayerSessionRow?> loadSession() => _db.loadSession();

  Future<void> saveSession(String payload) => _db.saveSession(payload);

  Future<Map<String, TrackRow>> tracksByPaths(List<String> paths) =>
      _db.tracksByPaths(paths);

  Stream<LibraryStats> watchStats() => _db.watchStats();

  Stream<List<FolderRow>> watchFolders() => _db.watchFolders();

  Future<int> removeFolder(String path) => _db.removeFolder(path);

  /// 从库里删除一首歌的记录（不动文件系统上的文件）。
  ///
  /// 给"这首歌我不想再看到"用：扫描器还在的话下次还会扫回来，
  /// 但用户当下能立刻把它从列表里去掉。加密文件解锁出来的副本除外 ——
  /// 那是派生数据，连文件一起删，免得占着缓存空间。
  Future<void> deleteTrack(String path) async {
    final Map<String, TrackRow> found =
        await _db.tracksByPaths(<String>[path]);
    final TrackRow? row = found[path];
    if (row == null) return;

    await _db.deleteTracks(<String>[path]);

    // 加密产物：连文件一起删，避免出现"库没了、缓存里还躺着几十 MB"。
    if (row.source == 'unlocked') {
      try {
        final File f = File(path);
        if (f.existsSync()) f.deleteSync();
      } catch (_) {
        // 删不掉就算了，文件可能是只读或者在 SD 卡上没权限。
      }
    }
  }
}

/// 已有记录的「身份 key」：加密产物用原加密文件路径，其余用自身路径。
String _knownKey(TrackRow r) {
  if (r.source == 'unlocked' && r.originPath != null) return r.originPath!;
  return r.path;
}

TracksCompanion _draftToCompanion(
  TrackDraft t,
  DateTime addedAt, {
  TrackRow? existing,
}) {
  return TracksCompanion.insert(
    path: t.path,
    addedAt: addedAt,
    title: Value<String>(t.title),
    artist: Value<String>(t.artist),
    album: Value<String>(t.album),
    albumArtist: Value<String>(t.albumArtist),
    genre: Value<String>(t.genre),
    trackNumber: Value<int?>(t.trackNumber),
    discNumber: Value<int?>(t.discNumber),
    year: Value<int?>(t.year),
    durationMs: Value<int>(t.durationMs),
    bitrate: Value<int?>(t.bitrate),
    sampleRate: Value<int?>(t.sampleRate),
    sizeBytes: Value<int>(t.sizeBytes),
    codec: Value<String>(t.codec),
    folder: Value<String>(t.folder),
    searchKey: Value<String>(t.searchKey),
    missing: const Value<bool>(false),
    fileModifiedAt: Value<DateTime?>(t.fileModifiedAt),
    source: Value<String>(t.source),
    originPath: Value<String?>(t.originPath),
    originSize: Value<int?>(t.originSize),
    originMtimeSec: Value<int?>(t.originMtimeSec),
    // 用户数据：有旧记录就原样搬回来，没有就走默认值（未收藏 / 0 次 / 没听过）。
    favorite: Value<bool>(existing?.favorite ?? false),
    favoriteAt: Value<DateTime?>(existing?.favoriteAt),
    playCount: Value<int>(existing?.playCount ?? 0),
    lastPlayedAt: Value<DateTime?>(existing?.lastPlayedAt),
    // 封面缓存同理：重扫不该把已经算过的封面状态和主色清零，
    // 否则每扫一次，首页所有卡片都要重新解析一遍内嵌图。
    coverState: Value<int>(existing?.coverState ?? 0),
    accent: Value<int?>(existing?.accent),
  );
}
