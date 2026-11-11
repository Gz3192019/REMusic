import 'dart:typed_data';

import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:remusic/core/design/accent.dart';
import 'package:remusic/core/design/presets.dart';
import 'package:remusic/core/design/tokens.dart';
import 'package:remusic/data/art/monet_palette.dart';
import 'package:remusic/feature/settings/accent_settings.dart';

/// 外观系统的纯逻辑守门：色板、设置状态、Monet 取色、主题 token。
void main() {
  test('预设色板：id 唯一、默认回退、B 站式颜色都在', () {
    expect(AccentPresets.all.length, greaterThanOrEqualTo(8));
    final Set<String> ids = <String>{
      for (final AccentPreset p in AccentPresets.all) p.id,
    };
    expect(ids.length, AccentPresets.all.length);
    expect(AccentPresets.byId('blue').label, '晴空蓝');
    expect(AccentPresets.byId('pink').label, '樱粉');
    expect(AccentPresets.byId('不存在的 id').id, AccentPresets.defaultId);
  });

  test('外观设置：切换模式保留图片种子，显式清除才置空', () {
    const AccentSettings initial = AccentSettings();
    expect(initial.mode, AccentMode.cover);
    expect(initial.imageSeed, isNull);

    final AccentSettings withImage = initial.copyWith(
      mode: AccentMode.image,
      imageSeed: 0xFF112233,
    );
    expect(withImage.imageSeed, 0xFF112233);
    expect(withImage.copyWith(mode: AccentMode.cover).imageSeed, 0xFF112233);
    expect(withImage.copyWith(clearImageSeed: true).imageSeed, isNull);
  });

  test('Monet 直方图：跳过透明像素并按 5bit 量化', () {
    final ByteData raw = ByteData(8);
    raw.setUint8(0, 0x13); // R，会被量化成 0x10
    raw.setUint8(1, 0x27); // G，会被量化成 0x20
    raw.setUint8(2, 0xFF); // B，保持 0xF8
    raw.setUint8(3, 0xFF); // 不透明
    raw.setUint8(4, 0xFF);
    raw.setUint8(5, 0xFF);
    raw.setUint8(6, 0xFF);
    raw.setUint8(7, 0x10); // 半透明，应被跳过

    final Map<int, int> histogram = MonetPalette.pixelsFromRgba(raw);
    expect(histogram.length, 1);
    expect(histogram.keys.single, 0xFF1020F8);
  });

  test('Monet Score 能从直方图取回不透明的种子色', () async {
    final int? argb = await MonetPalette.scoreColors(
      <int, int>{0xFF3366CC: 200, 0xFFCCCCCC: 5},
    );
    expect(argb, isNotNull);
    expect((argb! >> 24) & 0xFF, 0xFF);
  });

  test('空直方图不产生种子色', () async {
    expect(await MonetPalette.scoreColors(<int, int>{}), isNull);
  });

  test('固定色预设经 fromSeed 派生后仍是同一色相', () {
    for (final AccentPreset p in AccentPresets.all) {
      final Accent dark = Accent.fromSeed(p.seed, Brightness.dark);
      final HSLColor seed = HSLColor.fromColor(p.seed);
      final HSLColor derived = HSLColor.fromColor(dark.primary);
      expect(
        (derived.hue - seed.hue).abs() < 6,
        isTrue,
        reason: '${p.label} 派生后色相漂移过大',
      );
      expect(dark.primary.a, 1.0);
    }
  });

  test('深浅主题的 AppColors 都带着 accent 派生色', () {
    final Accent accent = Accent.fromSeed(Accent.brandSeed, Brightness.dark);
    final AppColors dark = AppColors.dark(accent);
    final AppColors light = AppColors.light(accent);
    expect(dark.isDark, isTrue);
    expect(light.isDark, isFalse);
    expect(dark.accent, accent.primary);
    expect(light.accent, accent.primary);
    expect(light.bg, isNot(dark.bg));
  });
}
