import 'package:flutter/material.dart';

import 'accent.dart';

/// 全站节奏常量。
///
/// 时长只有四档，曲线只有三条 —— 动画一多，最先崩掉的就是「每个地方都稍微不一样」。
/// 统一到这里之后，任何新组件都只能从这四档里挑，界面的呼吸感才是同一个人的。
class Motion {
  const Motion._();

  /// 按压、hover 这类即时反馈。
  static const Duration instant = Duration(milliseconds: 120);

  /// 常规状态切换：选中态、颜色、显隐。
  static const Duration quick = Duration(milliseconds: 200);

  /// 页面内的层级变化：展开、收起、滑入。
  static const Duration normal = Duration(milliseconds: 320);

  /// 页面转场、换歌这种「整块换掉」的动作。
  static const Duration slow = Duration(milliseconds: 480);

  /// 标准缓动：起步快、收尾稳，Material 3 的默认手感。
  static const Curve standard = Cubic(0.2, 0.0, 0.0, 1.0);

  /// 强调缓动：长距离位移用它，尾巴拖得久一点，显得「有质量」。
  static const Curve emphasized = Cubic(0.16, 1.0, 0.3, 1.0);

  /// 弹性缓动：只给播放键、收藏这种「需要一点撒娇」的地方用。
  static const Curve spring = Cubic(0.34, 1.4, 0.64, 1.0);

  /// 减速缓动：元素进入屏幕时用。
  static const Curve decelerate = Cubic(0.05, 0.7, 0.1, 1.0);
}

/// 间距与圆角。8pt 网格，只有这几档，别再加。
class Insets {
  const Insets._();

  static const double xs = 4;
  static const double sm = 8;
  static const double md = 12;
  static const double lg = 16;
  static const double xl = 20;
  static const double xxl = 28;

  /// 页面左右边距。
  static const double page = 20;

  /// 底部迷你条 + 导航条占掉的高度，列表要据此留白。
  static const double bottomDock = 96;
}

class Radii {
  const Radii._();

  static const double xs = 8;
  static const double sm = 12;
  static const double md = 16;
  static const double lg = 22;
  static const double xl = 28;
  static const double pill = 999;

  static const BorderRadius card = BorderRadius.all(Radius.circular(md));
  static const BorderRadius sheet =
      BorderRadius.vertical(top: Radius.circular(xl));

  /// 反馈类表面的「气泡」圆角语法：三角圆、靠来源那一侧的角收小成尾角。
  /// 借自 Telegram 的聊天气泡 —— 方向不靠箭头、不靠描边，只靠形状暗示。
  /// 用于 SnackBar、扫描提示、错误横幅、歌词高亮行等「系统在对用户说话」的表面。
  static const double bubble = 13;
  static const double tail = 4;

  static const BorderRadius bubbleIncoming = BorderRadius.only(
    topLeft: Radius.circular(bubble),
    topRight: Radius.circular(bubble),
    bottomRight: Radius.circular(bubble),
    bottomLeft: Radius.circular(tail),
  );

  static const BorderRadius bubbleOutgoing = BorderRadius.only(
    topLeft: Radius.circular(bubble),
    topRight: Radius.circular(bubble),
    bottomRight: Radius.circular(tail),
    bottomLeft: Radius.circular(bubble),
  );
}

/// 把强调色的色相「染」进一个中性色。
///
/// 主题色不是只给按钮用：背景、卡片、分割线、文字都借同一个色相，
/// 只是各自权重不同。饱和度压得很低、亮度只微调，保证文字对比度不被破坏；
/// [strength] 由用户在「主题色 → 背景染色」里调，0 就是原来的纯中性色。
Color _tintNeutral(Color base, Color accent, double strength, bool dark) {
  if (strength <= 0) return base;
  final HSLColor a = HSLColor.fromColor(accent);
  final HSLColor b = HSLColor.fromColor(base);
  // 深色底亮度只有 0.03，只借色相不改亮度的话肉眼几乎看不出染色；
  // 所以深色把亮度抬一档、浅色压一档，饱和度也按方向分别取。
  final double lightness =
      (b.lightness + (dark ? 0.028 : -0.020)).clamp(0.0, 1.0);
  final Color tinted = b
      .withHue(a.hue)
      .withSaturation(dark ? 0.32 : 0.20)
      .withLightness(lightness)
      .toColor();
  return Color.lerp(base, tinted, strength.clamp(0.0, 1.0)) ?? base;
}

/// 语义化颜色。组件里一律用 `context.c.xxx`，不写死色值。
///
/// 底色不谈「深浅主题各一套」，而是同一套语义：`bg` 是页面底、
/// `surface` 是浮起来的一层、`hairline` 是分界线。
/// 明暗只决定这些中性色的深浅，色相由 [tint] 从强调色统一注入。
@immutable
class AppColors extends ThemeExtension<AppColors> {
  const AppColors({
    required this.isDark,
    required this.bg,
    required this.bgElevated,
    required this.surface,
    required this.surfaceHigh,
    required this.hairline,
    required this.hairlineStrong,
    required this.text,
    required this.textSecondary,
    required this.textTertiary,
    required this.accent,
    required this.onAccent,
    required this.accentSoft,
    required this.accentGlow,
    required this.accentWash,
    required this.accentDeep,
    required this.danger,
    required this.scrim,
  });

  final bool isDark;

  /// 页面底色。
  final Color bg;

  /// 比底色略亮一档，用于底部导航、悬浮层。
  final Color bgElevated;

  /// 卡片底。
  final Color surface;
  final Color surfaceHigh;

  final Color hairline;
  final Color hairlineStrong;

  final Color text;
  final Color textSecondary;
  final Color textTertiary;

  final Color accent;
  final Color onAccent;
  final Color accentSoft;
  final Color accentGlow;
  final Color accentWash;
  final Color accentDeep;

  final Color danger;

  /// 弹层后面的压暗层。
  final Color scrim;

  static AppColors dark(Accent accent, {double tint = 0}) {
    Color t(Color base, double weight) =>
        _tintNeutral(base, accent.primary, tint * weight, true);
    return AppColors(
      isDark: true,
      bg: t(const Color(0xFF07080A), 0.92),
      bgElevated: t(const Color(0xFF0D0F12), 0.90),
      surface: t(const Color(0xFF12141A), 0.88),
      surfaceHigh: t(const Color(0xFF1A1D24), 0.88),
      hairline: t(const Color(0x14FFFFFF), 0.45),
      hairlineStrong: t(const Color(0x26FFFFFF), 0.45),
      text: t(const Color(0xFFF3F4F6), 0.16),
      textSecondary: t(const Color(0xFF9CA1AA), 0.24),
      textTertiary: t(const Color(0xFF676C75), 0.28),
      accent: accent.primary,
      onAccent: accent.onPrimary,
      accentSoft: accent.soft,
      accentGlow: accent.glow,
      accentWash: accent.wash,
      accentDeep: accent.deep,
      danger: const Color(0xFFE4695A),
      scrim: const Color(0xB3000000),
    );
  }

  static AppColors light(Accent accent, {double tint = 0}) {
    Color t(Color base, double weight) =>
        _tintNeutral(base, accent.primary, tint * weight, false);
    return AppColors(
      isDark: false,
      bg: t(const Color(0xFFF7F5F1), 0.92),
      bgElevated: t(const Color(0xFFFDFCFA), 0.90),
      surface: t(const Color(0xFFFFFFFF), 0.88),
      surfaceHigh: t(const Color(0xFFFFFFFF), 0.88),
      hairline: t(const Color(0xFFE6E1D8), 0.45),
      hairlineStrong: t(const Color(0xFFD3CCC0), 0.45),
      text: t(const Color(0xFF14161A), 0.16),
      textSecondary: t(const Color(0xFF5A6069), 0.24),
      textTertiary: t(const Color(0xFF8B9099), 0.28),
      accent: accent.primary,
      onAccent: accent.onPrimary,
      accentSoft: accent.soft,
      accentGlow: accent.glow,
      accentWash: accent.wash,
      accentDeep: accent.deep,
      danger: const Color(0xFFC0453A),
      scrim: const Color(0x66000000),
    );
  }

  @override
  AppColors copyWith({
    Color? bg,
    Color? bgElevated,
    Color? surface,
    Color? surfaceHigh,
    Color? hairline,
    Color? hairlineStrong,
    Color? text,
    Color? textSecondary,
    Color? textTertiary,
    Color? accent,
    Color? onAccent,
    Color? accentSoft,
    Color? accentGlow,
    Color? accentWash,
    Color? accentDeep,
    Color? danger,
    Color? scrim,
  }) {
    return AppColors(
      isDark: isDark,
      bg: bg ?? this.bg,
      bgElevated: bgElevated ?? this.bgElevated,
      surface: surface ?? this.surface,
      surfaceHigh: surfaceHigh ?? this.surfaceHigh,
      hairline: hairline ?? this.hairline,
      hairlineStrong: hairlineStrong ?? this.hairlineStrong,
      text: text ?? this.text,
      textSecondary: textSecondary ?? this.textSecondary,
      textTertiary: textTertiary ?? this.textTertiary,
      accent: accent ?? this.accent,
      onAccent: onAccent ?? this.onAccent,
      accentSoft: accentSoft ?? this.accentSoft,
      accentGlow: accentGlow ?? this.accentGlow,
      accentWash: accentWash ?? this.accentWash,
      accentDeep: accentDeep ?? this.accentDeep,
      danger: danger ?? this.danger,
      scrim: scrim ?? this.scrim,
    );
  }

  @override
  AppColors lerp(ThemeExtension<AppColors>? other, double t) {
    if (other is! AppColors) return this;
    Color m(Color a, Color b) => Color.lerp(a, b, t) ?? b;
    return AppColors(
      isDark: t < 0.5 ? isDark : other.isDark,
      bg: m(bg, other.bg),
      bgElevated: m(bgElevated, other.bgElevated),
      surface: m(surface, other.surface),
      surfaceHigh: m(surfaceHigh, other.surfaceHigh),
      hairline: m(hairline, other.hairline),
      hairlineStrong: m(hairlineStrong, other.hairlineStrong),
      text: m(text, other.text),
      textSecondary: m(textSecondary, other.textSecondary),
      textTertiary: m(textTertiary, other.textTertiary),
      accent: m(accent, other.accent),
      onAccent: m(onAccent, other.onAccent),
      accentSoft: m(accentSoft, other.accentSoft),
      accentGlow: m(accentGlow, other.accentGlow),
      accentWash: m(accentWash, other.accentWash),
      accentDeep: m(accentDeep, other.accentDeep),
      danger: m(danger, other.danger),
      scrim: m(scrim, other.scrim),
    );
  }
}

/// 字号阶梯。
///
/// 中文没有西文那种小写字母的 x-height 差别，正文压在 13px 以下会糊成一片，
/// 所以正文下限给到 15；行高统一 1.45 左右，中文比英文更需要这点余地。
TextTheme buildTextTheme(Brightness brightness) {
  final Color primary = brightness == Brightness.dark
      ? const Color(0xFFF3F4F6)
      : const Color(0xFF14161A);
  final Color secondary = brightness == Brightness.dark
      ? const Color(0xFF9CA1AA)
      : const Color(0xFF5A6069);

  return TextTheme(
    // 首页大标题
    displaySmall: TextStyle(
      fontSize: 34,
      height: 1.12,
      fontWeight: FontWeight.w700,
      letterSpacing: -0.9,
      color: primary,
    ),
    // 页面标题（专辑名、播放页歌名）
    headlineMedium: TextStyle(
      fontSize: 24,
      height: 1.2,
      fontWeight: FontWeight.w700,
      letterSpacing: -0.4,
      color: primary,
    ),
    headlineSmall: TextStyle(
      fontSize: 20,
      height: 1.25,
      fontWeight: FontWeight.w700,
      letterSpacing: -0.2,
      color: primary,
    ),
    titleLarge: TextStyle(
      fontSize: 17,
      height: 1.3,
      fontWeight: FontWeight.w600,
      color: primary,
    ),
    titleMedium: TextStyle(
      fontSize: 15.5,
      height: 1.32,
      fontWeight: FontWeight.w600,
      color: primary,
    ),
    titleSmall: TextStyle(
      fontSize: 13.5,
      height: 1.35,
      fontWeight: FontWeight.w600,
      color: primary,
    ),
    bodyLarge: TextStyle(
      fontSize: 15.5,
      height: 1.5,
      fontWeight: FontWeight.w400,
      color: primary,
    ),
    bodyMedium: TextStyle(
      fontSize: 14,
      height: 1.45,
      fontWeight: FontWeight.w400,
      color: secondary,
    ),
    bodySmall: TextStyle(
      fontSize: 12.5,
      height: 1.4,
      fontWeight: FontWeight.w400,
      color: secondary,
    ),
    labelLarge: TextStyle(
      fontSize: 13,
      height: 1.3,
      fontWeight: FontWeight.w600,
      letterSpacing: 0.1,
      color: primary,
    ),
    // 全大写小标签（SECTION / 编码）
    labelSmall: TextStyle(
      fontSize: 11,
      height: 1.3,
      fontWeight: FontWeight.w600,
      letterSpacing: 1.0,
      color: secondary,
    ),
  );
}

/// 取色与字阶的快捷入口。
extension AppThemeX on BuildContext {
  /// 拿不到扩展时按亮度回退：页面被别的 MaterialApp 包住（测试、预览）
  /// 不该因为少一个 ThemeExtension 就崩。
  AppColors get c {
    final ThemeData theme = Theme.of(this);
    return theme.extension<AppColors>() ??
        (theme.brightness == Brightness.dark
            ? AppColors.dark(Accent.fallback(Brightness.dark))
            : AppColors.light(Accent.fallback(Brightness.light)));
  }

  TextTheme get t => Theme.of(this).textTheme;

  /// 等宽数字：时长、进度、码率这类数字每帧都在变，
  /// 不等宽的话整行会左右抖。
  TextStyle? get tnum => t.bodyMedium?.copyWith(fontFeatures: kTabularFigures);
}

/// 等宽数字字形。时长、码率、进度都走这个。
const List<FontFeature> kTabularFigures = <FontFeature>[
  FontFeature.tabularFigures(),
];
