import 'dart:io';

import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:remusic/app/shell.dart';
import 'package:remusic/app/theme.dart';

/// 本轮「Telegram 式克制」的守门用例。
///
/// 三条规则都是容易被后续美化悄悄改回去的：
///   1. 反馈类表面用非对称尾角，不是四角等圆；
///   2. 底栏/胶囊不再有白色实色描边，只留 0.5px 中性细线；
///   3. 全局真毛玻璃最多两处，且底栏完全不做 BackdropFilter
///      （展开态连顶栏都不建层），避免多层 saveLayer 合成。
/// 直接读源码是因为这些是「结构纪律」，widget 树里看不出来。
String _source(String relative) => File('lib/$relative').readAsStringSync();

List<String> _allDartSources() => Directory('lib')
    .listSync(recursive: true)
    .whereType<File>()
    .where((File f) => f.path.endsWith('.dart'))
    .map((File f) => f.readAsStringSync())
    .toList();

void main() {
  test('气泡尾角：三角 13、来源侧一角 4', () {
    expect(Radii.bubble, 13);
    expect(Radii.tail, 4);
    expect(Radii.bubbleIncoming.topLeft.x, Radii.bubble);
    expect(Radii.bubbleIncoming.topRight.x, Radii.bubble);
    expect(Radii.bubbleIncoming.bottomRight.x, Radii.bubble);
    expect(Radii.bubbleIncoming.bottomLeft.x, Radii.tail);

    expect(Radii.bubbleOutgoing.bottomLeft.x, Radii.bubble);
    expect(Radii.bubbleOutgoing.bottomRight.x, Radii.tail);
    expect(Radii.bubbleIncoming.bottomLeft.x,
        isNot(Radii.bubbleIncoming.topLeft.x));
  });

  test('SnackBar 与反馈横幅共用气泡尾角', () {
    for (final ThemeData t in <ThemeData>[
      buildLightTheme(),
      buildDarkTheme(),
    ]) {
      final ShapeBorder? shape = t.snackBarTheme.shape;
      expect(shape, isA<RoundedRectangleBorder>());
      expect((shape! as RoundedRectangleBorder).borderRadius,
          Radii.bubbleIncoming);
    }
    expect(_source('feature/library/scan_banner.dart'),
        contains('Radii.bubbleIncoming'));
    expect(_source('core/widgets/empty_state.dart'),
        contains('Radii.bubbleIncoming'));
    expect(_source('feature/player/lyrics_panel.dart'),
        contains('Radii.bubbleIncoming'));
  });

  test('胶囊与底栏只留极细中性线，无白色实色描边', () {
    final String shell = _source('app/shell.dart');
    final String capsule = _source('feature/player/mini_player.dart');
    final RegExp whiteBorder =
        RegExp(r'Border\.all\(\s*color:\s*Colors\.white');

    expect(whiteBorder.hasMatch(shell), isFalse);
    expect(whiteBorder.hasMatch(capsule), isFalse);
    expect(shell, contains('height: 0.5'));
    expect(capsule, contains('width: 0.5'));
    // 胶囊主体的投影收敛成一层（播放按钮自己的光晕不算）。
    expect(capsule, contains('blurRadius: 10'));
    expect(capsule, isNot(contains('blurRadius: 18')));
  });

  test('底栏不做 BackdropFilter，全局毛玻璃不超过两处', () {
    final String shell = _source('app/shell.dart');
    // 只看真实调用，注释里提到这个名字不算。
    expect(shell, isNot(contains('BackdropFilter(')));
    expect(shell, isNot(contains('ImageFilter.blur')));

    final int layers = _allDartSources().fold<int>(
        0, (int n, String s) => n + 'BackdropFilter('.allMatches(s).length);
    expect(layers, lessThanOrEqualTo(2), reason: '只允许胶囊与折叠顶栏各一层，且不同时可见');

    // 展开态 blur=0 时顶栏整层不建，避免空白 saveLayer。
    expect(_source('core/widgets/collapsing_header.dart'),
        contains('if (blur >= 0.5)'));
  });

  test('底栏仍是贴边 + 上两角圆角 + 胶囊在底栏之上', () {
    expect(AppBottomBar.contentHeight, 56);
    expect(_source('app/shell.dart'), contains('extendBody: true'));
    expect(_source('app/shell.dart'),
        contains('AppBottomBar.heightOf(context) + 12'));
  });
}
