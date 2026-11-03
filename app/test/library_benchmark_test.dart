import 'dart:io';

import 'package:drift/native.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:remusic/data/db/app_database.dart';
import 'package:remusic/data/library/library_repository.dart';
import 'package:remusic/data/library/library_scanner.dart';

import 'support/audio_fixtures.dart';

/// M1 的验收指标：1000 首导入 < 30 s。
///
/// 机器不同耗时差别很大，所以这里分两段量：
/// 1. 纯扫描（遍历 + 读标签，独立 isolate）；
/// 2. 端到端（扫描 + 写 SQLite）。
/// 这样以后慢下来时，能直接看出是 IO 还是写库的锅。
void main() {
  late Directory tmp;

  setUp(() {
    tmp = Directory.systemTemp.createTempSync('remusic_bench_');
  });

  tearDown(() {
    if (tmp.existsSync()) tmp.deleteSync(recursive: true);
  });

  test('1000 首导入在 30 s 内完成', () async {
    const int count = 1000;
    final Directory root = Directory('${tmp.path}/big')..createSync(recursive: true);
    for (int i = 0; i < count; i++) {
      writeFlacFixture(
        '${root.path}/专辑${i % 40}/曲目$i.flac',
        title: '标题$i',
        artist: '艺术家${i % 50}',
        album: '专辑${i % 40}',
        seconds: 120 + i % 60,
      );
    }

    // 1) 纯扫描
    final Stopwatch scanWatch = Stopwatch()..start();
    int found = 0;
    await const LibraryScanner().scan(root.path).forEach((ScanEvent e) {
      if (e is ScanFound) found++;
    });
    scanWatch.stop();
    expect(found, count);

    // 2) 端到端（内存库，不含手机闪存的写入延迟）
    final AppDatabase db = AppDatabase(NativeDatabase.memory());
    addTearDown(db.close);
    final Directory cache = Directory('${tmp.path}/unlock_cache')
      ..createSync(recursive: true);
    final LibraryRepository repo =
        LibraryRepository(db, unlockDir: () async => cache);

    final Stopwatch importWatch = Stopwatch()..start();
    final List<ImportProgress> events =
        await repo.importFolder(root.path).toList();
    importWatch.stop();

    final ImportProgress last = events.last;
    expect(last.phase, ImportPhase.done);
    expect(last.added, count);
    expect(last.failed, 0);

    final List<TrackRow> rows = await repo.watchTracks().first;
    expect(rows.length, count);

    // ignore: avoid_print
    print('[bench] 扫描 $count 首 ${scanWatch.elapsedMilliseconds} ms · '
        '端到端 ${importWatch.elapsedMilliseconds} ms');

    expect(importWatch.elapsed, lessThan(const Duration(seconds: 30)));
  }, timeout: const Timeout(Duration(minutes: 5)));
}
