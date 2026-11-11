import 'dart:async' show Future;
import 'dart:ui' show Color;

import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/design/accent.dart';
import '../../core/design/presets.dart';
import '../../data/art/cover_repository.dart';
import '../../data/platform/remusic_platform.dart' show remusicPlatformProvider;
import '../../data/providers.dart';
import '../settings/accent_settings.dart';
import 'player_controller.dart';

/// 全 App 的主题色种子。
///
/// 来源由「设置 → 主题色 → 取色来源」决定：
///   cover     跟随当前曲目封面（没在播时回退品牌色/哈希色）
///   preset    固定色板里的一个颜色
///   image     用户选的壁纸/图片经 Monet 量化取出的主色
///   wallpaper 系统壁纸主色（原生侧取一次写到 imageSeed）
/// 四种来源都保证有颜色，界面不会出现「没有主题色」的灰屏。
///
/// 这里**完全不读 themeModeProvider**：明暗与主题色是两条独立的链路，
/// 用户切深色/浅色不会改变种子，改种子也不会重置明暗。
final Provider<Color> accentSeedProvider = Provider<Color>((Ref ref) {
  final AccentSettings settings = ref.watch(accentSettingsProvider);
  switch (settings.mode) {
    case AccentMode.preset:
      return AccentPresets.byId(settings.presetId).seed;
    case AccentMode.image:
    case AccentMode.wallpaper:
      final int? seed = settings.imageSeed;
      if (seed != null) return Color(seed);
      return _coverSeed(ref);
    case AccentMode.cover:
      return _coverSeed(ref);
  }
});

/// 主题色给背景/卡片/文字染色的强度。与明暗模式同样互不干扰。
final Provider<double> accentTintProvider = Provider<double>((Ref ref) {
  return ref.watch(accentSettingsProvider).tint;
});

Color _coverSeed(Ref ref) {
  final String? path = ref.watch(currentItemProvider).valueOrNull?.id;
  if (path == null) return Accent.brandSeed;
  final CoverInfo? info = ref.watch(coverProvider(path)).valueOrNull;
  return info?.accent ?? Accent.seedForKey(path);
}

/// 点「跟随系统壁纸」时调一次：原生侧读 WallpaperColors 主色。
/// 读不到就保持当前来源并回报失败，由 UI 给提示。
/// 参数是 WidgetRef：设置页是 ConsumerWidget，拿不到 riverpod 的 Ref。
Future<bool> applyWallpaperAccent(WidgetRef ref) async {
  final int? seed = await ref.read(remusicPlatformProvider).wallpaperSeed();
  if (seed == null) return false;
  await ref.read(accentSettingsProvider.notifier).setWallpaperSeed(seed);
  return true;
}

/// 当前曲目是否有真实封面（播放页背景要不要铺图）。
final Provider<String?> currentCoverPathProvider = Provider<String?>((Ref ref) {
  final String? path = ref.watch(currentItemProvider).valueOrNull?.id;
  if (path == null) return null;
  return ref.watch(coverProvider(path)).valueOrNull?.bytesPath;
});
