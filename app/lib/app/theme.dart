import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import '../core/design/accent.dart';
import '../core/design/tokens.dart';

export '../core/design/accent.dart';
export '../core/design/tokens.dart';

/// 页面转场：从下方轻微推入 + 淡入。
///
/// 不用 Material 默认的 zoom（整页缩放）：这个 App 的页面之间是「层」的关系
/// （列表 → 专辑 → 播放），缩放会让人误以为跳到了另一个 App；
/// 位移 24px + 淡入更像「推开一层」。
class _SoftPageTransitions extends PageTransitionsBuilder {
  const _SoftPageTransitions();

  @override
  Widget buildTransitions<T>(
    PageRoute<T> route,
    BuildContext context,
    Animation<double> animation,
    Animation<double> secondaryAnimation,
    Widget child,
  ) {
    if (route.isFirst) return child;
    final CurvedAnimation enter = CurvedAnimation(
      parent: animation,
      curve: Motion.emphasized,
      reverseCurve: Motion.standard,
    );
    return FadeTransition(
      opacity: enter,
      child: SlideTransition(
        position: Tween<Offset>(
          begin: const Offset(0, 0.035),
          end: Offset.zero,
        ).animate(enter),
        child: child,
      ),
    );
  }
}

/// 由强调色种子生成整套主题。
///
/// 明暗由 [brightness] 决定，主题色由 [accentSeed] 决定，两条链路正交：
/// 换深浅不会重置主题色，换主题色也不会改深浅。[tint] 是主题色给
/// 背景/卡片/文字染色的强度，由用户单独设置。
ThemeData buildTheme({
  required Brightness brightness,
  Color? accentSeed,
  double tint = 0,
}) {
  final bool dark = brightness == Brightness.dark;
  final Accent accent = Accent.fromSeed(
    accentSeed ?? Accent.brandSeed,
    brightness,
  );
  final AppColors c = dark
      ? AppColors.dark(accent, tint: tint)
      : AppColors.light(accent, tint: tint);
  final TextTheme text = buildTextTheme(brightness);

  final ColorScheme scheme = ColorScheme(
    brightness: brightness,
    primary: c.accent,
    onPrimary: c.onAccent,
    primaryContainer: c.accentSoft,
    onPrimaryContainer: c.accent,
    secondary: c.textSecondary,
    onSecondary: c.text,
    secondaryContainer: c.accentSoft,
    onSecondaryContainer: c.text,
    tertiary: c.accent,
    onTertiary: c.onAccent,
    error: c.danger,
    onError: Colors.white,
    surface: c.bg,
    onSurface: c.text,
    surfaceContainerLowest: c.bg,
    surfaceContainerLow: c.bgElevated,
    surfaceContainer: c.surface,
    surfaceContainerHigh: c.surface,
    surfaceContainerHighest: c.surfaceHigh,
    onSurfaceVariant: c.textSecondary,
    outline: c.hairlineStrong,
    outlineVariant: c.hairline,
    shadow: Colors.black,
    scrim: c.scrim,
    inverseSurface: c.text,
    onInverseSurface: c.bg,
    inversePrimary: c.accent,
  );

  return ThemeData(
    useMaterial3: true,
    brightness: brightness,
    colorScheme: scheme,
    scaffoldBackgroundColor: c.bg,
    canvasColor: c.bg,
    textTheme: text,
    extensions: <ThemeExtension<dynamic>>[c],
    splashFactory: InkSparkle.splashFactory,
    pageTransitionsTheme: const PageTransitionsTheme(
      builders: <TargetPlatform, PageTransitionsBuilder>{
        // Android 用系统预测式返回：侧边手势时上一页会跟手露出来，
        // 松手可回退；非 Android 仍用本 App 的软推入转场。
        TargetPlatform.android: PredictiveBackPageTransitionsBuilder(),
        TargetPlatform.iOS: _SoftPageTransitions(),
        TargetPlatform.windows: _SoftPageTransitions(),
        TargetPlatform.macOS: _SoftPageTransitions(),
        TargetPlatform.linux: _SoftPageTransitions(),
      },
    ),
    appBarTheme: AppBarTheme(
      backgroundColor: Colors.transparent,
      surfaceTintColor: Colors.transparent,
      elevation: 0,
      scrolledUnderElevation: 0,
      centerTitle: false,
      titleTextStyle: text.titleLarge,
      iconTheme: IconThemeData(color: c.text, size: 22),
      systemOverlayStyle: dark
          ? SystemUiOverlayStyle.light.copyWith(
              statusBarColor: Colors.transparent,
              systemNavigationBarColor: Colors.transparent,
            )
          : SystemUiOverlayStyle.dark.copyWith(
              statusBarColor: Colors.transparent,
              systemNavigationBarColor: Colors.transparent,
            ),
    ),
    bottomSheetTheme: BottomSheetThemeData(
      backgroundColor: c.isDark ? c.bgElevated : c.surface,
      surfaceTintColor: Colors.transparent,
      modalBackgroundColor: c.isDark ? c.bgElevated : c.surface,
      shape: const RoundedRectangleBorder(borderRadius: Radii.sheet),
      showDragHandle: true,
      dragHandleColor: c.hairlineStrong,
      dragHandleSize: const Size(36, 4),
      elevation: 0,
    ),
    dialogTheme: DialogThemeData(
      backgroundColor: c.isDark ? c.bgElevated : c.surface,
      surfaceTintColor: Colors.transparent,
      shape: const RoundedRectangleBorder(borderRadius: Radii.card),
      titleTextStyle: text.titleLarge,
      contentTextStyle: text.bodyMedium,
    ),
    snackBarTheme: SnackBarThemeData(
      behavior: SnackBarBehavior.floating,
      backgroundColor: c.isDark ? c.surfaceHigh : const Color(0xFF23262B),
      contentTextStyle: text.bodyMedium?.copyWith(color: Colors.white),
      actionTextColor: c.accent,
      elevation: 0,
      insetPadding: const EdgeInsets.fromLTRB(16, 0, 16, 16),
      // 反馈类表面统一用「左下收尾角」的气泡语法，和扫描/错误横幅一致。
      shape: const RoundedRectangleBorder(borderRadius: Radii.bubbleIncoming),
    ),
    dividerTheme: DividerThemeData(color: c.hairline, thickness: 1, space: 1),
    iconTheme: IconThemeData(color: c.text, size: 22),
    listTileTheme: ListTileThemeData(
      iconColor: c.textSecondary,
      textColor: c.text,
      contentPadding: const EdgeInsets.symmetric(horizontal: Insets.page),
    ),
    textButtonTheme: TextButtonThemeData(
      style: TextButton.styleFrom(
        foregroundColor: c.accent,
        textStyle: text.labelLarge,
        padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
        shape: const RoundedRectangleBorder(
          borderRadius: BorderRadius.all(Radius.circular(Radii.xs)),
        ),
      ),
    ),
    filledButtonTheme: FilledButtonThemeData(
      style: FilledButton.styleFrom(
        backgroundColor: c.accent,
        foregroundColor: c.onAccent,
        textStyle: text.labelLarge,
        minimumSize: const Size(0, 46),
        padding: const EdgeInsets.symmetric(horizontal: 20),
        shape: const RoundedRectangleBorder(
          borderRadius: BorderRadius.all(Radius.circular(Radii.sm)),
        ),
      ),
    ),
    outlinedButtonTheme: OutlinedButtonThemeData(
      style: OutlinedButton.styleFrom(
        foregroundColor: c.text,
        side: BorderSide(color: c.hairlineStrong),
        textStyle: text.labelLarge,
        minimumSize: const Size(0, 46),
        shape: const RoundedRectangleBorder(
          borderRadius: BorderRadius.all(Radius.circular(Radii.sm)),
        ),
      ),
    ),
    inputDecorationTheme: InputDecorationTheme(
      filled: true,
      fillColor: c.isDark ? c.surface : c.surfaceHigh,
      hintStyle: text.bodyMedium?.copyWith(color: c.textTertiary),
      contentPadding:
          const EdgeInsets.symmetric(horizontal: Insets.lg, vertical: 14),
      border: const OutlineInputBorder(
        borderRadius: BorderRadius.all(Radius.circular(Radii.sm)),
        borderSide: BorderSide.none,
      ),
      enabledBorder: const OutlineInputBorder(
        borderRadius: BorderRadius.all(Radius.circular(Radii.sm)),
        borderSide: BorderSide.none,
      ),
      focusedBorder: OutlineInputBorder(
        borderRadius: const BorderRadius.all(Radius.circular(Radii.sm)),
        borderSide: BorderSide(color: c.accent, width: 1.2),
      ),
    ),
    switchTheme: SwitchThemeData(
      thumbColor: WidgetStateProperty.resolveWith((Set<WidgetState> s) {
        return s.contains(WidgetState.selected) ? c.onAccent : c.textTertiary;
      }),
      trackColor: WidgetStateProperty.resolveWith((Set<WidgetState> s) {
        return s.contains(WidgetState.selected) ? c.accent : c.surfaceHigh;
      }),
      trackOutlineColor: WidgetStateProperty.all(Colors.transparent),
    ),
    progressIndicatorTheme: ProgressIndicatorThemeData(
      color: c.accent,
      linearTrackColor: c.hairline,
      circularTrackColor: c.hairline,
      linearMinHeight: 3,
    ),
    sliderTheme: SliderThemeData(
      activeTrackColor: c.accent,
      inactiveTrackColor: c.hairlineStrong,
      thumbColor: c.text,
      overlayColor: c.accentGlow,
      trackHeight: 3,
      thumbShape: const RoundSliderThumbShape(enabledThumbRadius: 6),
      overlayShape: const RoundSliderOverlayShape(overlayRadius: 18),
    ),
    chipTheme: ChipThemeData(
      backgroundColor: c.surface,
      selectedColor: c.accentSoft,
      side: BorderSide(color: c.hairline),
      labelStyle: text.labelLarge?.copyWith(color: c.textSecondary),
      secondaryLabelStyle: text.labelLarge?.copyWith(color: c.accent),
      shape: const StadiumBorder(),
      padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 6),
    ),
    tooltipTheme: TooltipThemeData(
      decoration: BoxDecoration(
        color: c.isDark ? c.surfaceHigh : const Color(0xFF23262B),
        borderRadius: const BorderRadius.all(Radius.circular(Radii.xs)),
      ),
      textStyle: text.bodySmall?.copyWith(color: Colors.white),
    ),
    popupMenuTheme: PopupMenuThemeData(
      color: c.isDark ? c.bgElevated : c.surface,
      surfaceTintColor: Colors.transparent,
      textStyle: text.bodyLarge,
      shape: const RoundedRectangleBorder(borderRadius: Radii.card),
      elevation: 8,
    ),
  );
}

ThemeData buildDarkTheme({Color? accent, double tint = 0}) =>
    buildTheme(brightness: Brightness.dark, accentSeed: accent, tint: tint);

ThemeData buildLightTheme({Color? accent, double tint = 0}) =>
    buildTheme(brightness: Brightness.light, accentSeed: accent, tint: tint);
