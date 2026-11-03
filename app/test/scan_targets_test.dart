import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:remusic/data/library/scan_targets.dart';

void main() {
  test('被父目录覆盖的子目录会被去掉', () {
    final List<String> plan = pruneNested(<String>[
      '/storage/emulated/0/qqmusic',
      '/storage/emulated/0/qqmusic/song',
      '/storage/emulated/0/Music',
    ]);
    expect(plan, <String>[
      '/storage/emulated/0/Music',
      '/storage/emulated/0/qqmusic',
    ]);
  });

  test('前缀相近但不同层的目录不会被误合并', () {
    // /Music 不能被 /Music2 吃掉，/Music2 也不能被 /Music 吃掉
    final List<String> plan = pruneNested(<String>['/Music', '/Music2']);
    expect(plan.length, 2);
  });

  test('重复目录与反斜杠写法会先归一化', () {
    final List<String> plan = pruneNested(<String>[
      r'C:\Music',
      'C:/Music',
      'C:/Music/',
    ]);
    expect(plan, <String>['C:/Music']);
  });

  test('已保存目录 + 默认目录合并去重', () {
    final List<String> plan = buildScanPlan(
      savedRoots: <String>['/storage/emulated/0/Music/a'],
      defaultRoots: <String>[
        '/storage/emulated/0/Music',
        '/storage/emulated/0/kgmusic',
      ],
    );
    expect(plan, <String>[
      '/storage/emulated/0/Music',
      '/storage/emulated/0/kgmusic',
    ]);
  });

  test('非 Android 平台不猜默认目录', () async {
    if (Platform.isAndroid) return;
    expect(await discoverDefaultRoots(), isEmpty);
  });
}
