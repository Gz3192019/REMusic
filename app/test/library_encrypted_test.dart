import 'dart:io';

import 'package:drift/native.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:remusic/data/db/app_database.dart';
import 'package:remusic/data/library/library_repository.dart';

/// 加密音乐自动入库：扫描时不区分「明文音频」和「加密音频」，
/// 加密的先解到缓存，再当普通曲目入库。
///
/// 用的是 `packages/media_unlock/test/data` 里的**官方对拍样本**：
/// `sample.mflac.expected` / `sample.ncm.expected` 是第三方实现解出来的字节，
/// 所以这里能断言到字节级，不是自己跟自己 round-trip。
void main() {
  late Directory tmp;
  late Directory cache;
  late AppDatabase db;
  late LibraryRepository repo;

  setUp(() {
    tmp = Directory.systemTemp.createTempSync('remusic_enc_');
    cache = Directory('${tmp.path}/unlock_cache')..createSync(recursive: true);
    db = AppDatabase(NativeDatabase.memory());
    repo = LibraryRepository(db, unlockDir: () async => cache);
  });

  tearDown(() async {
    await db.close();
    if (tmp.existsSync()) tmp.deleteSync(recursive: true);
  });

  Directory music() {
    final Directory dir = Directory('${tmp.path}/music');
    if (!dir.existsSync()) dir.createSync(recursive: true);
    return dir;
  }

  test('QQ 音乐 .mflac 自动解密入库，字节与官方期望一致', () async {
    File('test/fixtures/encrypted/sample.mflac')
        .copySync('${music().path}/晴天.mflac');

    final List<ImportProgress> events =
        await repo.importFolder(music().path).toList();
    expect(events.last.phase, ImportPhase.done);
    expect(events.last.added, 1);
    expect(events.last.failed, 0);

    final List<TrackRow> rows = await repo.watchTracks().first;
    expect(rows.length, 1);
    final TrackRow row = rows.single;

    expect(row.source, 'unlocked');
    expect(row.codec, 'flac');
    expect(row.title, '晴天', reason: '没有标签时用原文件名兜底，而不是缓存哈希名');
    expect(row.originPath, endsWith('/晴天.mflac'));
    final String cachePrefix = cache.path.replaceAll('\\', '/');
    expect(row.path.startsWith('$cachePrefix/'), isTrue,
        reason: '解密产物应该落在缓存目录');

    expect(
      File(row.path).readAsBytesSync(),
      File('test/fixtures/encrypted/sample.mflac.expected').readAsBytesSync(),
      reason: '解出来的字节必须与第三方实现一致',
    );
  });

  test('网易云 .ncm 同样自动入库', () async {
    File('test/fixtures/encrypted/sample.ncm')
        .copySync('${music().path}/稻香.ncm');

    await repo.importFolder(music().path).drain<void>();

    final List<TrackRow> rows = await repo.watchTracks().first;
    expect(rows.length, 1);
    expect(rows.single.source, 'unlocked');
    expect(rows.single.title, '稻香');
    expect(
      File(rows.single.path).readAsBytesSync(),
      File('test/fixtures/encrypted/sample.ncm.expected').readAsBytesSync(),
    );
  });

  test('第二次扫描走增量：不重复解密', () async {
    final File source = File('test/fixtures/encrypted/sample.mflac');
    source.copySync('${music().path}/a.mflac');
    await repo.importFolder(music().path).drain<void>();
    final TrackRow first = (await repo.watchTracks().first).single;
    final DateTime cacheMtime = File(first.path).lastModifiedSync();

    final List<ImportProgress> second =
        await repo.importFolder(music().path).toList();
    expect(second.last.added, 0, reason: '原文件没变就不该重新解');
    expect(second.last.unchanged, 1);

    final TrackRow again = (await repo.watchTracks().first).single;
    expect(again.path, first.path);
    expect(File(first.path).lastModifiedSync(), cacheMtime);
    expect(again.addedAt, first.addedAt);
    expect(source.existsSync(), isTrue);
  });

  test('原加密文件改了：重新解密，旧缓存被清理', () async {
    File('test/fixtures/encrypted/sample.mflac')
        .copySync('${music().path}/a.mflac');
    await repo.importFolder(music().path).drain<void>();
    final String oldCachePath = (await repo.watchTracks().first).single.path;

    // 换成另一首有效的加密文件 + 改时间，模拟「同一路径又下载了一遍」
    // （直接往 mflac 尾部塞字节会破坏尾部容器，那是「文件损坏」不是「文件更新」）
    final File working = File('${music().path}/a.mflac');
    File('test/fixtures/encrypted/sample.ncm').copySync(working.path);
    working.setLastModifiedSync(DateTime.now().add(const Duration(minutes: 3)));

    final List<ImportProgress> events =
        await repo.importFolder(music().path).toList();
    expect(events.last.added, 1);
    expect(events.last.missing, 1, reason: '旧记录应被标 missing');

    final List<TrackRow> visible = await repo.watchTracks().first;
    expect(visible.length, 1);
    expect(visible.single.path, isNot(oldCachePath));
    expect(File(oldCachePath).existsSync(), isFalse, reason: '旧缓存应被清掉');
  });

  test('加密文件被删掉：记录标 missing，缓存回收', () async {
    File('test/fixtures/encrypted/sample.mflac')
        .copySync('${music().path}/a.mflac');
    await repo.importFolder(music().path).drain<void>();
    final String cachePath = (await repo.watchTracks().first).single.path;

    File('${music().path}/a.mflac').deleteSync();
    final List<ImportProgress> events =
        await repo.importFolder(music().path).toList();
    expect(events.last.missing, 1);

    expect((await repo.watchTracks().first).isEmpty, isTrue);
    expect(File(cachePath).existsSync(), isFalse);
  });

  test('没有可用缓存目录时报 issue，不崩溃', () async {
    final LibraryRepository broken =
        LibraryRepository(db, unlockDir: () async => Directory(''));
    File('test/fixtures/encrypted/sample.mflac')
        .copySync('${music().path}/a.mflac');

    final List<ImportProgress> events =
        await broken.importFolder(music().path).toList();
    expect(events.last.phase, ImportPhase.done);
    expect(events.last.added, 0);
    expect(events.last.issues, isNotEmpty);
  });
}
