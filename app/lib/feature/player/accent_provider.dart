import 'dart:ui' show Color;

import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/design/accent.dart';
import '../../data/art/cover_repository.dart';
import '../../data/providers.dart';
import 'player_controller.dart';

/// 全 App 的强调色种子 = 当前播放曲目的封面主色。
///
/// 没有在播的歌 → 品牌色；有歌但没封面 → 由路径派生的稳定备选色。
/// 两种情况都有颜色，界面不会出现「没有强调色」的灰屏状态。
final Provider<Color> accentSeedProvider = Provider<Color>((Ref ref) {
  final String? path = ref.watch(currentItemProvider).valueOrNull?.id;
  if (path == null) return Accent.brandSeed;

  final CoverInfo? info = ref.watch(coverProvider(path)).valueOrNull;
  return info?.accent ?? Accent.seedForKey(path);
});

/// 当前曲目是否有真实封面（播放页背景要不要铺图）。
final Provider<String?> currentCoverPathProvider = Provider<String?>((Ref ref) {
  final String? path = ref.watch(currentItemProvider).valueOrNull?.id;
  if (path == null) return null;
  return ref.watch(coverProvider(path)).valueOrNull?.bytesPath;
});
