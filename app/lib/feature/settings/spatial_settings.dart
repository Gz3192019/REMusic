import 'package:flutter/foundation.dart' show debugPrint;
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../data/db/app_database.dart';
import '../../data/platform/remusic_platform.dart';
import '../../data/providers.dart';

/// 空间音效预设。
///
/// Android 的 `PresetReverb` 是插入式环境混响（必须挂在全局输出 session 0），
/// `Virtualizer` 是双耳虚拟环绕，`BassBoost` 是低频补偿。三者叠起来就是
/// 「不依赖杜比/DTS 解码授权」的完整效果链：preset 决定混响形状，
/// strength 决定环绕强度，bass 决定低频冲击。
class SpatialPreset {
  const SpatialPreset(this.id, this.label, this.reverb, this.strength);

  final String id;
  final String label;

  /// PresetReverb.setPreset 的编号；0 = PRESET_NONE。
  final int reverb;

  /// Virtualizer.setStrength 的默认值 0..1000。
  final int strength;

  static const List<SpatialPreset> all = <SpatialPreset>[
    SpatialPreset('headphone', '耳机宽声场', 0, 620),
    SpatialPreset('cinema', '影院', 3, 520), // PRESET_LARGEROOM
    SpatialPreset('hall', '音乐厅', 5, 430), // PRESET_LARGEHALL
    SpatialPreset('room', '小房间', 1, 300), // PRESET_SMALLROOM
    SpatialPreset('plate', '板式混响', 6, 380), // PRESET_PLATE
  ];

  static SpatialPreset byId(String? id) => all.firstWhere(
        (SpatialPreset p) => p.id == id,
        orElse: () => all.first,
      );
}

class SpatialSettings {
  const SpatialSettings({
    this.enabled = false,
    this.presetId = 'headphone',
    this.strength = 620,
    this.bass = 0,
    this.reverb = -1,
  });

  final bool enabled;
  final String presetId;
  final int strength;

  /// BassBoost 强度 0..1000。
  final int bass;

  /// 手动指定 PresetReverb 编号；-1 表示跟随 [preset]。
  /// 一键音效包会带自己的混响编号，所以单独存一份。
  final int reverb;

  SpatialPreset get preset => SpatialPreset.byId(presetId);

  int get effectiveReverb => reverb >= 0 ? reverb : preset.reverb;

  SpatialSettings copyWith({
    bool? enabled,
    String? presetId,
    int? strength,
    int? bass,
    int? reverb,
  }) {
    return SpatialSettings(
      enabled: enabled ?? this.enabled,
      presetId: presetId ?? this.presetId,
      strength: strength ?? this.strength,
      bass: bass ?? this.bass,
      reverb: reverb ?? this.reverb,
    );
  }
}

final FutureProvider<bool> spatialAvailableProvider =
    FutureProvider<bool>((Ref ref) {
  return ref.watch(remusicPlatformProvider).effectsAvailable();
});

final StateNotifierProvider<SpatialSettingsController, SpatialSettings>
    spatialSettingsProvider =
    StateNotifierProvider<SpatialSettingsController, SpatialSettings>(
  (Ref ref) => SpatialSettingsController(
    ref.watch(databaseProvider),
    ref.watch(remusicPlatformProvider),
  ),
);

class SpatialSettingsController extends StateNotifier<SpatialSettings> {
  SpatialSettingsController(this._db,
      [this._platform = const RemusicPlatform()])
      : super(const SpatialSettings()) {
    _restore();
  }

  final AppDatabase _db;
  final RemusicPlatform _platform;

  static const String kEnabled = 'spatial_enabled';
  static const String kPreset = 'spatial_preset';
  static const String kStrength = 'spatial_strength';
  static const String kBass = 'spatial_bass';
  static const String kReverb = 'spatial_reverb';

  Future<void> _restore() async {
    try {
      final String? enabled = await _db.readPref(kEnabled);
      final String? preset = await _db.readPref(kPreset);
      final String? strength = await _db.readPref(kStrength);
      final String? bass = await _db.readPref(kBass);
      final String? reverb = await _db.readPref(kReverb);
      if (!mounted) return;
      state = SpatialSettings(
        enabled: enabled == '1' || enabled == 'true',
        presetId: preset ?? 'headphone',
        strength: (int.tryParse(strength ?? '') ?? 620).clamp(0, 1000),
        bass: (int.tryParse(bass ?? '') ?? 0).clamp(0, 1000),
        reverb: int.tryParse(reverb ?? '') ?? -1,
      );
      // 上次退出时开着空间音效：这一轮进 App 要重新挂上原生效果。
      if (state.enabled) await _apply(state);
    } catch (e) {
      debugPrint('读取空间音效设置失败：$e');
    }
  }

  Future<void> _save(SpatialSettings s) async {
    try {
      await _db.writePref(kEnabled, s.enabled ? '1' : '0');
      await _db.writePref(kPreset, s.presetId);
      await _db.writePref(kStrength, s.strength.toString());
      await _db.writePref(kBass, s.bass.toString());
      await _db.writePref(kReverb, s.reverb.toString());
    } catch (e) {
      debugPrint('保存空间音效设置失败：$e');
    }
  }

  Future<void> _apply(SpatialSettings s) async {
    await _platform.setAudioEffects(
      enabled: s.enabled,
      strength: s.strength,
      preset: s.enabled ? s.effectiveReverb : 0,
      bass: s.bass,
    );
  }

  /// 一键音效包走这里：四个参数一次写齐，不给中间态留出「半套音效」。
  Future<void> applyChain({
    required bool enabled,
    required int strength,
    required int preset,
    required int bass,
  }) async {
    final SpatialSettings next = state.copyWith(
      enabled: enabled,
      strength: strength.clamp(0, 1000),
      reverb: preset.clamp(0, 6),
      bass: bass.clamp(0, 1000),
    );
    state = next;
    await _save(next);
    await _apply(next);
  }

  Future<void> setEnabled(bool value) async {
    if (state.enabled == value) return;
    final SpatialSettings next = state.copyWith(enabled: value);
    state = next;
    await _save(next);
    await _apply(next);
  }

  Future<void> setPreset(String id) async {
    final SpatialPreset p = SpatialPreset.byId(id);
    final SpatialSettings next = state.copyWith(
      presetId: p.id,
      strength: p.strength,
      reverb: -1,
      enabled: true,
    );
    state = next;
    await _save(next);
    await _apply(next);
  }

  Future<void> setStrength(int value) async {
    final int v = value.clamp(0, 1000);
    if (state.strength == v) return;
    final SpatialSettings next = state.copyWith(strength: v, enabled: true);
    state = next;
    await _save(next);
    await _apply(next);
  }

  Future<void> setBass(int value) async {
    final int v = value.clamp(0, 1000);
    if (state.bass == v) return;
    final SpatialSettings next = state.copyWith(bass: v, enabled: true);
    state = next;
    await _save(next);
    await _apply(next);
  }
}
