import 'dart:io';

import 'package:drift/native.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:remusic/data/db/app_database.dart';
import 'package:remusic/data/library/library_repository.dart';

import 'support/audio_fixtures.dart';

void main() {
  late Directory tmp;
  late AppDatabase db;
  late LibraryRepository repo;

  setUp(() {
    tmp = Directory.systemTemp.createTempSync('remusic_lib_');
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

  Future<List<TrackRow>> tracks({String query = '', TrackSort sort = TrackSort.titleAsc}) {
    return repo.watchTracks(query: query, sort: sort).first;
  }

  test('导入目录：文件入库、标签落库、统计正确', () async {
    writeSampleSet(tmp.path, count: 3);

    final List<ImportProgress> events = await repo.importFolder(tmp.path).toList();
    final ImportProgress last = events.last;
    expect(last.phase, ImportPhase.done);
    expect(last.added, 3);

    final List<TrackRow> rows = await tracks();
    expect(rows.length, 3);
    expect(rows.map((TrackRow r) => r.title), containsAll(<String>['标题0', '标题1', '标题2']));
    expect(rows.first.durationMs, greaterThan(0));
    expect(rows.every((TrackRow r) => r.missing == false), isTrue);

    final LibraryStats stats = await repo.watchStats().first;
    expect(stats.trackCount, 3);
    expect(stats.totalDurationMs, greaterThan(0));
  });

  test('重复导入不产生副本，且保留首次入库时间', () async {
    writeSampleSet(tmp.path, count: 2);
    await repo.importFolder(tmp.path).drain<void>();
    final List<TrackRow> first = await tracks();
    final Map<String, DateTime> addedAt = <String, DateTime>{
      for (final TrackRow r in first) r.path: r.addedAt,
    };

    final List<ImportProgress> events = await repo.importFolder(tmp.path).toList();
    expect(events.last.added, 0);
    // 大小与修改时间都没变 —— 走增量，直接算「未变」，不再重新解析标签
    expect(events.last.unchanged, 2);
    expect(events.last.updated, 0);

    final List<TrackRow> second = await tracks();
    expect(second.length, 2);
    for (final TrackRow r in second) {
      expect(r.addedAt, addedAt[r.path], reason: '重复扫描不该刷掉首次入库时间');
    }
  });

  test('文件被删掉后重新扫描只标 missing，不删记录', () async {
    final Directory root = writeSampleSet(tmp.path, count: 3);
    await repo.importFolder(root.path).drain<void>();

    File('${root.path}/专辑1/曲目1.flac').deleteSync();
    final List<ImportProgress> events = await repo.importFolder(root.path).toList();
    expect(events.last.missing, 1);

    // 列表默认只显示未丢失的曲目
    final List<TrackRow> visible = await tracks();
    expect(visible.length, 2);

    final List<TrackRow> all = await db.tracksUnder(root.path);
    expect(all.length, 3);
    expect(all.where((TrackRow r) => r.missing).length, 1);
  });

  test('搜索命中标题 / 艺术家 / 专辑 / 文件名', () async {
    writeFlacFixture('${tmp.path}/晴天.flac', title: '晴天', artist: '周杰伦', album: '叶惠美');
    writeFlacFixture('${tmp.path}/稻香.flac', title: '稻香', artist: '周杰伦', album: '魔杰座');
    writeMp3Fixture('${tmp.path}/other.mp3', title: 'Sunny Day', artist: 'Jay Chou', album: 'Ye Hui Mei');
    await repo.importFolder(tmp.path).drain<void>();

    expect((await tracks(query: '晴天')).length, 1);
    expect((await tracks(query: '周杰伦')).length, 2);
    expect((await tracks(query: '魔杰座')).length, 1);
    expect((await tracks(query: 'mp3')).length, 1, reason: '文件名也参与搜索');
    expect((await tracks(query: 'jay chou')).length, 1, reason: '大小写不敏感');
    expect((await tracks(query: '不存在的词')).length, 0);
  });

  test('排序：按艺术家 / 按最近添加', () async {
    writeFlacFixture('${tmp.path}/b/a.flac', title: 'B曲', artist: '张三', album: 'X');
    await repo.importFolder(tmp.path).drain<void>();
    writeFlacFixture('${tmp.path}/b/c.flac', title: 'A曲', artist: '李四', album: 'X');
    await repo.importFolder(tmp.path).drain<void>();

    final List<TrackRow> byTitle = await tracks(sort: TrackSort.titleAsc);
    expect(byTitle.first.title, 'A曲');

    final List<TrackRow> byArtist = await tracks(sort: TrackSort.artistAsc);
    expect(byArtist.first.artist, '张三');

    final List<TrackRow> byAdded = await tracks(sort: TrackSort.addedDesc);
    expect(byAdded.length, 2);
  });

  test('移除目录连带清理记录，但不动文件', () async {
    final Directory root = writeSampleSet(tmp.path, count: 2);
    await repo.importFolder(root.path).drain<void>();
    final int removed = await repo.removeFolder(root.path);
    expect(removed, 2);
    expect((await tracks()).length, 0);
    expect(Directory('${root.path}/专辑0').existsSync(), isTrue);
  });

  test('目录不存在时给出失败事件而不是抛异常', () async {
    final List<ImportProgress> events =
        await repo.importFolder('${tmp.path}/not-here').toList();
    expect(events.last.phase, ImportPhase.failed);
    expect(events.last.message, isNotNull);
  });
}
