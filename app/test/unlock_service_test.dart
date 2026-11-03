import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:remusic/data/unlock/unlock_service.dart';

/// 用 media_unlock 生成的合成样本跑一遍「扫描 → 批量解密 → 落盘」，
/// 验证业务层的文件命名、扩展名推断和状态回报都是对的。
void main() {
  const service = UnlockService();

  test('扫描目录只挑出受支持的加密文件', () async {
    final items = await service.scan('test/fixtures');
    expect(items, isNotEmpty);
    expect(items.every((i) => i.name.contains('.')), isTrue);
    expect(items.map((i) => i.extension).toSet(),
        containsAll(<String>['ncm', 'kgm', 'xm']));
  });

  test('批量解密全部成功，输出扩展名按内容判定', () async {
    final tmp = await Directory.systemTemp.createTemp('remusic_unlock_');
    addTearDown(() => tmp.delete(recursive: true));

    final items = await service.scan('test/fixtures');
    final results = <String, UnlockProgress>{};
    await for (final p in service.run(items: items, outputDir: tmp.path)) {
      results[p.item.path] = p;
    }

    expect(results.length, items.length);
    for (final entry in results.entries) {
      final p = entry.value;
      expect(p.stage, UnlockStage.done, reason: '${p.item.name}: ${p.message}');
      expect(p.outputPath, isNotNull);
      expect(File(p.outputPath!).existsSync(), isTrue);
      expect(p.audioExtension, isIn(<String>['flac', 'ogg']));
    }
  });

  test('不存在的路径给出可读错误', () async {
    expect(
      () => service.scan('Z:/definitely/not/here'),
      throwsA(isA<UnlockException>()),
    );
  });
}
