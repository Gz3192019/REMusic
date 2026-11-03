import 'dart:convert';
import 'dart:io';

import 'package:drift/native.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:remusic/data/db/app_database.dart';
import 'package:remusic/data/library/library_repository.dart';
import 'package:remusic/data/player/media_item_mapper.dart';
import 'package:remusic/data/player/playback_service.dart';

import 'support/audio_fixtures.dart';

/// 播放相关的「不依赖插件」的部分：媒体条目映射、收藏/播放统计落库、
/// 队列断点序列化。真正的出声交给实机验证——just_audio 在测试环境里没有平台通道。
void main() {
  late Directory tmp;
  late AppDatabase db;
  late LibraryRepository repo;

  setUp(() {
    tmp = Directory.systemTemp.createTempSync('remusic_player_');
    db = AppDatabase(NativeDatabase.memory());
    repo = LibraryRepository(
      db,
      unlockDir: () async => Directory('${tmp.path}/unlock_cache')
        ..createSync(recursive: true),
    );
  });

  tearDown(() async {
    await db.close();
    if (tmp.existsSync()) tmp.deleteSync(recursive: true);
  });

  test('媒体条目：文件名兜底标题、缺失时长不报错', () {
    final TrackRow row = _row(
      path: '/music/周杰伦 - 晴天.flac',
      title: '',
      artist: '',
      album: '',
      durationMs: 0,
    );
    final item = mediaItemOf(row);

    // 没有标签时标题取文件名（去扩展名），不是整条路径。
    expect(item.title, '周杰伦 - 晴天');
    expect(item.artist, '未知艺术家');
    expect(item.album, isNull);
    expect(item.duration, isNull);
    expect(item.id, row.path);
  });

  test('媒体条目：加密解出来的曲目带上原始文件信息', () {
    final TrackRow row = _row(
      path: '/cache/unlocked/0123456789abcdef.flac',
      title: '晴天',
      artist: '周杰伦',
      album: '叶惠美',
      durationMs: 268000,
      source: 'unlocked',
      originPath: '/storage/emulated/0/qqmusic/晴天.mflac',
    );
    final item = mediaItemOf(row);

    expect(item.duration, const Duration(milliseconds: 268000));
    expect(item.extras?[kExtraSource], 'unlocked');
    expect(item.extras?[kExtraOriginPath], contains('.mflac'));
  });

  test('收藏不会被重新扫描冲掉', () async {
    writeSampleSet(tmp.path, count: 2);
    await repo.importFolder(tmp.path).drain<void>();

    final List<TrackRow> before = await repo.watchTracks().first;
    final String path = before.first.path;
    await repo.setFavorite(path, true);

    // 再扫一遍（扫描器用 insertOrReplace 整行覆盖），收藏必须还在。
    await repo.importFolder(tmp.path).drain<void>();

    final List<TrackRow> after = await repo.watchTracks().first;
    final TrackRow row = after.firstWhere((TrackRow r) => r.path == path);
    expect(row.favorite, isTrue);
    expect(row.favoriteAt, isNotNull);

    final Set<String> favorites = await repo.watchFavoritePaths().first;
    expect(favorites, <String>{path});

    await repo.setFavorite(path, false);
    expect(await repo.watchFavoritePaths().first, isEmpty);
  });

  test('播放次数累加、最近播放按时间倒序', () async {
    writeSampleSet(tmp.path, count: 3);
    await repo.importFolder(tmp.path).drain<void>();
    final List<TrackRow> rows = await repo.watchTracks().first;

    await repo.recordPlay(rows[1].path);
    await Future<void>.delayed(const Duration(milliseconds: 1200));
    await repo.recordPlay(rows[2].path);
    await repo.recordPlay(rows[2].path);

    final List<TrackRow> recent =
        await repo.watchTracks(filter: LibraryFilter.recent).first;
    expect(recent.map((TrackRow r) => r.path).take(2),
        <String>[rows[2].path, rows[1].path]);

    final TrackRow most = recent.first;
    expect(most.playCount, 2);
    expect(most.lastPlayedAt, isNotNull);

    // 没播过的歌不该出现在「最近播放」里。
    expect(recent.length, 2);
  });

  test('收藏筛选只返回收藏的曲目', () async {
    writeSampleSet(tmp.path, count: 3);
    await repo.importFolder(tmp.path).drain<void>();
    final List<TrackRow> rows = await repo.watchTracks().first;
    await repo.setFavorite(rows[0].path, true);

    final List<TrackRow> favorites =
        await repo.watchTracks(filter: LibraryFilter.favorites).first;
    expect(favorites.length, 1);
    expect(favorites.single.path, rows[0].path);
  });

  test('断点队列可以序列化再还原', () async {
    writeSampleSet(tmp.path, count: 3);
    await repo.importFolder(tmp.path).drain<void>();
    final List<TrackRow> rows = await repo.watchTracks().first;

    final String payload = jsonEncode(<String, Object?>{
      'q': <Map<String, Object?>>[
        for (final TrackRow r in rows) QueueEntry.fromMediaItem(mediaItemOf(r)).toJson(),
      ],
      'i': 1,
      'p': 42000,
    });
    await repo.saveSession(payload);

    final PlayerSessionRow? saved = await repo.loadSession();
    expect(saved, isNotNull);

    final Map<String, dynamic> decoded =
        jsonDecode(saved!.payload) as Map<String, dynamic>;
    final List<QueueEntry> entries = <QueueEntry>[
      for (final Object? raw in decoded['q'] as List<Object?>)
        QueueEntry.fromJson(raw)!,
    ];
    expect(entries.length, 3);
    expect(entries[1].path, rows[1].path);
    expect(decoded['i'], 1);
    expect(decoded['p'], 42000);

    // 还原时按路径回库取整行，顺序要跟存的一致。
    final Map<String, TrackRow> found = await repo.tracksByPaths(
      <String>[for (final QueueEntry e in entries) e.path],
    );
    expect(found.length, 3);
    expect(found[entries[1].path]!.title, rows[1].title);
  });

  test('循环模式与界面枚举一一对应', () {
    expect(PlayerRepeat.off.loopMode.name, 'off');
    expect(PlayerRepeat.of(PlayerRepeat.all.loopMode), PlayerRepeat.all);
    expect(PlayerRepeat.one.label, '单曲循环');
  });
}

/// 造一条内存里的曲目记录，省得为了测映射去建库。
TrackRow _row({
  required String path,
  required String title,
  required String artist,
  required String album,
  required int durationMs,
  String source = 'local',
  String? originPath,
}) {
  final DateTime now = DateTime(2026, 11, 2);
  return TrackRow(
    path: path,
    title: title,
    artist: artist,
    album: album,
    albumArtist: '',
    genre: '',
    trackNumber: null,
    discNumber: null,
    year: null,
    durationMs: durationMs,
    bitrate: 320000,
    sampleRate: 44100,
    sizeBytes: 1024,
    codec: 'flac',
    folder: '/music',
    searchKey: '$title $artist $album'.toLowerCase(),
    missing: false,
    fileModifiedAt: now,
    addedAt: now,
    source: source,
    originPath: originPath,
    originSize: null,
    originMtimeSec: null,
    favorite: false,
    favoriteAt: null,
    playCount: 0,
    lastPlayedAt: null,
    coverState: 0,
  );
}
