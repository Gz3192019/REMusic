import 'package:flutter/material.dart';

/// 全局强调色方案。
///
/// 整个 App 的主色不是写死的，而是**从当前播放曲目的封面里取**出来的：
/// 换一首歌，整屏的强调色跟着变。取不到封面时（没有内嵌图 / 解析失败）
/// 用路径哈希选一个稳定的备选色 —— 同一首歌永远同一个颜色，不会每次进页面都跳。
///
/// 这里只做「色相保留 + 亮度/饱和度夹紧」这一件事：
/// 直接拿封面平均色当强调色，暗封面上会得到一团糊掉的深灰，
/// 所以统一把亮度拉到可读区间，再按主题方向（深色偏亮 / 浅色偏深）收敛。
class Accent {
  const Accent({
    required this.seed,
    required this.primary,
    required this.onPrimary,
    required this.soft,
    required this.glow,
    required this.wash,
    required this.deep,
  });

  /// 原始种子色（封面平均色 / 哈希备选色），用于调试与渐变起点。
  final Color seed;

  /// 用来画按钮、选中态、强调文字的实色。
  final Color primary;

  /// 压在 [primary] 上的前景色（黑或白，按亮度自动选）。
  final Color onPrimary;

  /// 12%~18% 透明度的淡底，用于选中行、chip、图标底。
  final Color soft;

  /// 光晕色，用于封面的同色投影、播放键外发光。
  final Color glow;

  /// 页面顶部那层化开的背景色。
  final Color wash;

  /// 更深的一档，用于深色渐变的下沿，避免整屏发灰。
  final Color deep;

  factory Accent.fromSeed(Color seed, Brightness brightness) {
    final HSLColor hsl = HSLColor.fromColor(seed);
    final bool dark = brightness == Brightness.dark;

    // 饱和度夹紧：太灰的封面（黑白专辑）也要给一点颜色倾向，
    // 太艳的封面（纯红 logo）压下去，否则整屏像警告弹窗。
    final double saturation = hsl.saturation.clamp(dark ? 0.30 : 0.40, 0.72);

    // 深色主题下强调色当文字用，亮度要够；浅色主题下当实底用，要压深。
    final double lightness = dark ? 0.63 : 0.42;

    final Color primary = hsl
        .withSaturation(saturation)
        .withLightness(lightness)
        .toColor();

    final Color onPrimary =
        primary.computeLuminance() > 0.55 ? const Color(0xFF0B0B0C) : Colors.white;

    return Accent(
      seed: seed,
      primary: primary,
      onPrimary: onPrimary,
      soft: primary.withValues(alpha: dark ? 0.16 : 0.12),
      glow: primary.withValues(alpha: dark ? 0.32 : 0.20),
      wash: hsl
          .withSaturation(saturation * 0.9)
          .withLightness(dark ? 0.22 : 0.86)
          .toColor(),
      deep: hsl
          .withSaturation(saturation * 0.7)
          .withLightness(dark ? 0.07 : 0.94)
          .toColor(),
    );
  }

  /// 没有封面时的备选色。挑的是 8 个在深色底上都不刺眼的色相。
  static const List<Color> _fallbacks = <Color>[
    Color(0xFFE0A458), // 琥珀
    Color(0xFF6E9BD1), // 雾蓝
    Color(0xFF9B7BD4), // 薰衣草
    Color(0xFF4FB3A5), // 青瓷
    Color(0xFFD9746A), // 陶土
    Color(0xFF7FAE72), // 苔绿
    Color(0xFFD08CB0), // 藕粉
    Color(0xFF8E9AA8), // 石墨蓝
  ];

  /// 由任意字符串（通常是文件路径）派生的稳定备选色。
  static Color seedForKey(String key) {
    int hash = 0x811c9dc5;
    for (int i = 0; i < key.length; i++) {
      hash ^= key.codeUnitAt(i);
      hash = (hash * 0x01000193) & 0xFFFFFFFF;
    }
    return _fallbacks[hash % _fallbacks.length];
  }

  /// App 启动、库里一首歌都没有时的默认色。
  static const Color brandSeed = Color(0xFFE0A458);

  static Accent fallback(Brightness brightness, {Color? seed}) =>
      Accent.fromSeed(seed ?? brandSeed, brightness);

  /// 主题插值用：换歌时让整屏颜色「化」过去，而不是瞬间跳。
  static Accent lerp(Accent a, Accent b, double t) {
    Color mix(Color x, Color y) => Color.lerp(x, y, t)!;
    return Accent(
      seed: mix(a.seed, b.seed),
      primary: mix(a.primary, b.primary),
      onPrimary: mix(a.onPrimary, b.onPrimary),
      soft: mix(a.soft, b.soft),
      glow: mix(a.glow, b.glow),
      wash: mix(a.wash, b.wash),
      deep: mix(a.deep, b.deep),
    );
  }
}
