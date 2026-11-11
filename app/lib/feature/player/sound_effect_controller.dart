import 'package:flutter/foundation.dart' show debugPrint;
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../data/providers.dart';
import '../../data/player/playback_service.dart';
import '../settings/spatial_settings.dart';
import 'player_controller.dart';
import 'sound_presets.dart';

/// 当前选中的一键音效包。手调过任意一项后就变成「自定义」。
class SoundEffectState {
  const SoundEffectState({this.presetId = 'off'});

  final String presetId;

  bool get isCustom => presetId == kCustomSoundPreset;

  SoundPreset? get preset =>
      isCustom ? null : soundPresetById(presetId);

  SoundEffectState copyWith({String? presetId}) =>
      SoundEffectState(presetId: presetId ?? this.presetId);
}

final StateNotifierProvider<SoundEffectController, SoundEffectState>
    soundEffectProvider =
    StateNotifierProvider<SoundEffectController, SoundEffectState>(
  (Ref ref) => SoundEffectController(ref),
);

/// 一键把「EQ + 响度 + 原生效果链」切到同一个预设。
///
/// 分成三条通道是因为它们本来就不在一个层里：
/// - 均衡器 / 响度：just_audio 的 AudioPipeline（跟随播放器的 audioSession）；
/// - 虚拟环绕 / 混响 / 低音增强：系统全局输出的 AudioEffect（session 0）。
/// 预设把三条通道一次写齐，避免出现「EQ 换了但低音还是上一首的」。
class SoundEffectController extends StateNotifier<SoundEffectState> {
  SoundEffectController(this._ref) : super(const SoundEffectState()) {
    _restore();
  }

  final Ref _ref;

  static const String kPresetKey = 'sound_preset';

  Future<void> _restore() async {
    try {
      final String? id = await _ref.read(databaseProvider).readPref(kPresetKey);
      if (!mounted) return;
      // 只恢复「选中态」：均衡器要等 playbackService 初始化后才能写，
      // 原生效果链由 spatialSettingsProvider 自己恢复，两边不重复下发。
      state = SoundEffectState(presetId: id ?? 'off');
    } catch (e) {
      debugPrint('读取音效包失败：$e');
    }
  }

  Future<void> _save(String id) async {
    try {
      await _ref.read(databaseProvider).writePref(kPresetKey, id);
    } catch (e) {
      debugPrint('保存音效包失败：$e');
    }
  }

  Future<void> apply(SoundPreset p) async {
    state = SoundEffectState(presetId: p.id);
    await _save(p.id);

    final PlayerController controller = _ref.read(playerControllerProvider);
    final PlaybackService? service = _ref.read(playbackServiceProvider);

    // 1) 均衡器：按设备真实频段数插值，设备不支持时自动跳过。
    await controller.setEqualizerEnabled(p.eqEnabled);
    final params = await service?.equalizerParameters();
    if (params != null) {
      final List<double> gains = p.forBands(params.bands.length);
      for (int i = 0; i < params.bands.length; i++) {
        await controller.setEqualizerBandGain(i, gains[i]);
      }
    }

    // 2) 响度补偿。
    await controller.setLoudnessGain(p.loudness);
    await controller.setLoudnessEnabled(p.loudness > 0);

    // 3) 原生效果链（环绕 / 混响 / 低音）。全 0 的「原声」直接释放。
    await _ref.read(spatialSettingsProvider.notifier).applyChain(
          enabled: p.hasChain || p.bass > 0,
          strength: p.virtualizer,
          preset: p.reverb,
          bass: p.bass,
        );
  }

  /// 用户手动调了 EQ / 低音 / 环绕 / 响度之后，取消预设高亮。
  Future<void> markCustom() async {
    if (state.isCustom) return;
    state = const SoundEffectState(presetId: kCustomSoundPreset);
    await _save(kCustomSoundPreset);
  }
}
