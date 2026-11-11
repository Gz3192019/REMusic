import 'package:flutter/foundation.dart' show debugPrint;
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/design/presets.dart';
import '../../data/db/app_database.dart';
import '../../data/providers.dart';

/// 强调色的来源。
///
/// cover     跟随当前曲目封面（原本的唯一行为）
/// preset    固定色板，用户选一个颜色
/// image     用户选一张壁纸/图片，跑 Monet 量化取主色后固定下来
/// wallpaper 读系统壁纸主色（Android 8.1+ WallpaperColors，一次性取样）
///
/// 这四个值只决定「色相从哪来」，与 themeModeProvider 管的明暗模式完全
/// 正交：切换深浅不会改这里的任何一个值，改这里也不会动深浅。
enum AccentMode { cover, preset, image, wallpaper }

/// 主题色与明暗的关系：
/// - 明暗（brightness）只决定中性色的深浅，由 themeModeProvider 单独持久化；
/// - 主题色（accent）是整体强调色，决定色相，并给中性色做全局染色；
/// - [tint] 控制染色强度，0 = 只有按钮/选中态有颜色，1 = 整屏底色都带色相。
class AccentSettings {
  const AccentSettings({
    this.mode = AccentMode.cover,
    this.presetId = AccentPresets.defaultId,
    this.imageSeed,
    this.tint = defaultTint,
  });

  static const double defaultTint = 0.55;

  final AccentMode mode;
  final String presetId;

  /// 图片 / 系统壁纸取色得到的 ARGB int；null 表示还没取到。
  final int? imageSeed;

  /// 背景染色强度 0..1。
  final double tint;

  AccentSettings copyWith({
    AccentMode? mode,
    String? presetId,
    int? imageSeed,
    double? tint,
    bool clearImageSeed = false,
  }) {
    return AccentSettings(
      mode: mode ?? this.mode,
      presetId: presetId ?? this.presetId,
      imageSeed: clearImageSeed ? null : (imageSeed ?? this.imageSeed),
      tint: tint ?? this.tint,
    );
  }
}

final StateNotifierProvider<AccentSettingsController, AccentSettings>
    accentSettingsProvider =
    StateNotifierProvider<AccentSettingsController, AccentSettings>(
  (Ref ref) => AccentSettingsController(ref.watch(databaseProvider)),
);

/// 外观设置存在 `prefs` KV 表里，不需要 schema 迁移。
/// 与 theme_mode 分属不同 key，读写互不干扰。
class AccentSettingsController extends StateNotifier<AccentSettings> {
  AccentSettingsController(this._db) : super(const AccentSettings()) {
    _restore();
  }

  final AppDatabase _db;

  static const String kMode = 'accent_mode';
  static const String kPreset = 'accent_preset';
  static const String kImageSeed = 'accent_image_seed';
  static const String kTint = 'accent_tint';

  Future<void> _restore() async {
    try {
      final String? mode = await _db.readPref(kMode);
      final String? preset = await _db.readPref(kPreset);
      final String? seed = await _db.readPref(kImageSeed);
      final String? tint = await _db.readPref(kTint);
      if (!mounted) return;
      state = AccentSettings(
        mode: AccentMode.values.firstWhere(
          (AccentMode m) => m.name == mode,
          orElse: () => AccentMode.cover,
        ),
        presetId: preset ?? AccentPresets.defaultId,
        imageSeed: seed == null ? null : int.tryParse(seed),
        tint: (double.tryParse(tint ?? '') ?? AccentSettings.defaultTint)
            .clamp(0.0, 1.0),
      );
    } catch (e) {
      debugPrint('读取外观设置失败：$e');
    }
  }

  Future<void> _save() async {
    try {
      await _db.writePref(kMode, state.mode.name);
      await _db.writePref(kPreset, state.presetId);
      await _db.writePref(kTint, state.tint.toStringAsFixed(3));
      final int? seed = state.imageSeed;
      if (seed != null) {
        await _db.writePref(kImageSeed, seed.toString());
      }
    } catch (e) {
      debugPrint('保存外观设置失败：$e');
    }
  }

  Future<void> setMode(AccentMode mode) async {
    if (state.mode == mode) return;
    state = state.copyWith(mode: mode);
    await _save();
  }

  Future<void> setPreset(String id) async {
    state = state.copyWith(mode: AccentMode.preset, presetId: id);
    await _save();
  }

  Future<void> setImageSeed(int argb) async {
    state = state.copyWith(mode: AccentMode.image, imageSeed: argb);
    await _save();
  }

  /// 系统壁纸取色成功后写入。取不到色时仍可切到 wallpaper 模式，
  /// 会回落到封面色，不会灰屏。
  Future<void> setWallpaperSeed(int argb) async {
    state = state.copyWith(mode: AccentMode.wallpaper, imageSeed: argb);
    await _save();
  }

  Future<void> setTint(double value) async {
    final double next = value.clamp(0.0, 1.0);
    if ((state.tint - next).abs() < 0.005) return;
    state = state.copyWith(tint: next);
    await _save();
  }
}
