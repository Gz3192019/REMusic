import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:remusic/app/theme.dart';
import 'package:remusic/core/design/presets.dart';
import 'package:remusic/feature/settings/accent_settings.dart';

AppColors colorsOf(ThemeData theme) => theme.extension<AppColors>()!;

void main() {
  const Color blue = Color(0xFF34B7F1);
  const Color pink = Color(0xFFFB7299);

  group('主题色与明暗正交', () {
    test('同一主题色在深色/浅色下色相一致（互不覆盖）', () {
      final ThemeData dark = buildDarkTheme(accent: blue);
      final ThemeData light = buildLightTheme(accent: blue);
      expect(dark.brightness, Brightness.dark);
      expect(light.brightness, Brightness.light);

      final double darkHue =
          HSLColor.fromColor(colorsOf(dark).accent).hue;
      final double lightHue =
          HSLColor.fromColor(colorsOf(light).accent).hue;
      // 8bit 颜色量化会让反算的 HSL 色相有不到 1° 的偏差。
      expect((darkHue - lightHue).abs(), lessThan(1.0));
      expect(colorsOf(dark).isDark, isTrue);
      expect(colorsOf(light).isDark, isFalse);
    });

    test('切换明暗不会改变主题色的色相', () {
      final AppColors dark = colorsOf(buildDarkTheme(accent: pink));
      final AppColors light = colorsOf(buildLightTheme(accent: pink));
      expect(
        (HSLColor.fromColor(dark.accent).hue -
                HSLColor.fromColor(light.accent).hue)
            .abs(),
        lessThan(1.0),
      );
    });

    test('tint=0 时背景是原来的中性色', () {
      expect(
        colorsOf(buildDarkTheme(accent: blue, tint: 0)).bg.toARGB32(),
        0xFF07080A,
      );
      expect(
        colorsOf(buildLightTheme(accent: blue, tint: 0)).bg.toARGB32(),
        0xFFF7F5F1,
      );
    });

    test('tint 越大，背景被主题色染得越明显', () {
      final AppColors none = colorsOf(buildDarkTheme(accent: blue, tint: 0));
      final AppColors half = colorsOf(buildDarkTheme(accent: blue, tint: 0.55));
      final AppColors full = colorsOf(buildDarkTheme(accent: blue, tint: 1));
      expect(half.bg, isNot(none.bg));
      expect(full.bg, isNot(half.bg));
      // 染色后的色相跟主题色一致，而不是随机偏色。
      final double target = HSLColor.fromColor(colorsOf(
        buildDarkTheme(accent: blue, tint: 1),
      ).accent).hue;
      // 深色底亮度接近 0，量化后色相偏差可到几度；同时验证它确实有色相
      //（中性色的 saturation 为 0），才算是被主题色染过。
      expect(HSLColor.fromColor(full.bg).saturation, greaterThan(0));
      expect(
        (HSLColor.fromColor(full.bg).hue - target).abs(),
        lessThan(10.0),
      );
    });

    test('换主题色：背景/卡片/文字都跟着变，明暗不变', () {
      final AppColors a = colorsOf(buildDarkTheme(accent: blue, tint: 0.8));
      final AppColors b = colorsOf(buildDarkTheme(accent: pink, tint: 0.8));
      expect(a.isDark, b.isDark);
      expect(a.bg, isNot(b.bg));
      expect(a.surface, isNot(b.surface));
      expect(a.text, isNot(b.text));
    });

    test('亮度仍由明暗决定，染色不会把深色底洗白', () {
      final AppColors dark = colorsOf(buildDarkTheme(accent: blue, tint: 1));
      final AppColors light = colorsOf(buildLightTheme(accent: blue, tint: 1));
      expect(dark.bg.computeLuminance(), lessThan(0.1));
      expect(light.bg.computeLuminance(), greaterThan(0.5));
    });
  });

  group('外观设置的持久化键互相独立', () {
    test('主题色设置不写 theme_mode 键', () {
      expect(AccentSettingsController.kMode, 'accent_mode');
      expect(AccentSettingsController.kTint, 'accent_tint');
      expect(AccentSettingsController.kPreset, isNot('theme_mode'));
      expect(AccentSettings.defaultTint, inInclusiveRange(0, 1));
    });

    test('色板里每个预设都能生成两套主题', () {
      for (final AccentPreset p in AccentPresets.all) {
        expect(colorsOf(buildDarkTheme(accent: p.seed)).accent,
            isNot(Colors.transparent));
        expect(colorsOf(buildLightTheme(accent: p.seed)).accent,
            isNot(Colors.transparent));
      }
    });
  });
}
