/// 老版 QQ 音乐产物 `[mqms2].mflac0.flac` 的入库回归。
///
/// 两个真实断点：
/// 1. 下载工具会存成复合扩展名，扫描器只看最后一段会把它当普通 FLAC；
/// 2. STag footer 不带 EKey，以前一律判「需密钥」——现在由
///    `media_unlock` 的无 EKey 密钥流恢复兜住。
library;

import 'dart:convert';
import 'dart:io';
import 'dart:math' as math;
import 'dart:typed_data';

import 'package:drift/native.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:media_unlock/media_unlock.dart';
import 'package:remusic/data/db/app_database.dart';
import 'package:remusic/data/library/encrypted_files.dart';
import 'package:remusic/data/library/library_repository.dart';

/// 造一个带大量零填充（PADDING）的合法 FLAC，模拟 QQ 音乐下载的产物。
Uint8List _plainFlac() {
  const int padding = 0x4000;
  final List<int> out = <int>[
    0x66, 0x4C, 0x61, 0x43, // fLaC
    0x00, 0x00, 0x00, 0x22, // STREAMINFO, len 34
    0x10, 0x00, 0x10, 0x00, // min/max blocksize
    0x00, 0x00, 0x00, 0x00, 0x00, 0x00, // min/max framesize
    0x0A, 0xC4, 0x42, 0xF0, 0x00, 0xD4, 0x3F, 0x19,
    0x5D, 0x3A, 0x02, 0x59, 0x0B, 0xE9, 0xF8, 0x66,
    0xCA, 0x12, 0x19, 0x66, 0x4E, 0x4E, 0x2C, 0x2F, // MD5
    0x81, (padding >> 16) & 0xFF, (padding >> 8) & 0xFF, padding & 0xFF,
    ...List<int>.filled(padding, 0),
    0xFF, 0xF8, 0xC9, 0xA8, 0x00, 0x8D, 0x4C, 0x00,
  ];
  final math.Random rnd = math.Random(7);
  for (int i = 0; i < 0x5000; i++) {
    out.add(rnd.nextInt(256));
  }
  return Uint8List.fromList(out);
}

Uint8List _stag(String csv) {
  final List<int> payload = utf8.encode(csv);
  return Uint8List.fromList(<int>[
    ...payload,
    (payload.length >> 24) & 0xFF,
    (payload.length >> 16) & 0xFF,
    (payload.length >> 8) & 0xFF,
    payload.length & 0xFF,
    ...utf8.encode('STag'),
  ]);
}

Uint8List _encryptedSample(Uint8List plain) {
  final Uint8List key = keyCompress(
    List<int>.generate(64, (int i) => (i * 13 + 7) & 0xFF),
  );
  return Uint8List.fromList(<int>[
    ...qmc1Transform(plain, 0, key),
    ..._stag('97775,2,002DidUP2OXR90'),
  ]);
}

void main() {
  group('复合扩展名识别', () {
    test('mflac0.flac 命中加密 token', () {
      const String p = '周杰伦 - 东风破 [mqms2].mflac0.flac';
      expect(encryptedExtOf(p), 'mflac0');
      expect(isEncryptedPath(p), isTrue);
      expect(displayNameOf(p), '周杰伦 - 东风破');
    });

    test('普通文件名不被误判', () {
      expect(isEncryptedPath('晴天.flac'), isFalse);
      expect(isEncryptedPath('晴天.mp3'), isFalse);
      expect(encryptedExtOf('晴天.mflac'), 'mflac');
      expect(isEncryptedPath('晴天.ncm'), isTrue);
      expect(displayNameOf('晴天.mflac'), '晴天');
    });
  });

  group('扫描入库', () {
    late Directory tmp;
    late Directory cache;
    late AppDatabase db;
    late LibraryRepository repo;

    setUp(() {
      tmp = Directory.systemTemp.createTempSync('remusic_mflac0_');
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

    test('尾部嗅探：STag 文件 true，普通 FLAC false', () {
      final File enc = File('${tmp.path}/enc.bin')
        ..writeAsBytesSync(_encryptedSample(_plainFlac()), flush: true);
      final String fixture = 'test/fixtures/encrypted/sample.mflac.expected';
      expect(looksLikeEncryptedTail(enc.path), isTrue);
      expect(looksLikeEncryptedTail(fixture), isFalse);
    });

    test('[mqms2].mflac0.flac 无 EKey 自动解密入库', () async {
      final Uint8List plain = _plainFlac();
      File('${music().path}/周杰伦 - 东风破 [mqms2].mflac0.flac')
          .writeAsBytesSync(_encryptedSample(plain), flush: true);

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
      expect(row.title, '东风破');
      expect(row.originPath, endsWith('.mflac0.flac'));
      expect(File(row.path).readAsBytesSync(), plain);
    });

    test('彻底改名成 .flac 也能靠尾部嗅探入库', () async {
      final Uint8List plain = _plainFlac();
      File('${music().path}/东风破.flac')
          .writeAsBytesSync(_encryptedSample(plain), flush: true);

      final List<ImportProgress> events =
          await repo.importFolder(music().path).toList();
      expect(events.last.added, 1);
      final TrackRow row = (await repo.watchTracks().first).single;
      expect(row.source, 'unlocked');
      expect(row.codec, 'flac');
      expect(File(row.path).readAsBytesSync(), plain);
    });

    test('普通 FLAC 仍按本地文件入库，不被改成解密产物', () async {
      File('test/fixtures/encrypted/sample.mflac.expected')
          .copySync('${music().path}/晴天.flac');

      final List<ImportProgress> events =
          await repo.importFolder(music().path).toList();
      expect(events.last.added, 1);
      final TrackRow row = (await repo.watchTracks().first).single;
      expect(row.source, 'local');
      expect(row.path, endsWith('/晴天.flac'));
    });
  });
}
