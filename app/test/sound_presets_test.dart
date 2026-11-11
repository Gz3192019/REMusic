import 'package:flutter_test/flutter_test.dart';
import 'package:remusic/feature/player/sound_effect_controller.dart';
import 'package:remusic/feature/player/sound_presets.dart';

/// 音效包是纯数据：参数越界会直接被原生 AudioEffect 拒绝或 clamp，
/// 所以这里把每个预设的形状和边界都钉死。
void main() {
  group('音效包预设', () {
    test('id 唯一、分组已登记、参数都在设备可接受范围内', () {
      expect(kSoundPresets.length, greaterThanOrEqualTo(24));
      expect(
        kSoundPresets.map((SoundPreset p) => p.id).toSet().length,
        kSoundPresets.length,
      );
      for (final SoundPreset p in kSoundPresets) {
        expect(kSoundGroups.contains(p.group), isTrue,
            reason: '${p.id} 的分组未登记');
        expect(p.gains.length, 10, reason: '${p.id} 不是 10 段 EQ');
        for (final double g in p.gains) {
          expect(g, inInclusiveRange(-8.0, 8.0),
              reason: '${p.id} 的增益越界');
        }
        expect(p.bass, inInclusiveRange(0, 1000));
        expect(p.virtualizer, inInclusiveRange(0, 1000));
        expect(p.reverb, inInclusiveRange(0, 6));
        expect(p.loudness, inInclusiveRange(0.0, 10.0));
      }
    });

    test('三组都有内容，且不知道的 id 回落到原声', () {
      for (final String group in kSoundGroups) {
        expect(
          kSoundPresets.where((SoundPreset p) => p.group == group),
          isNotEmpty,
        );
      }
      expect(soundPresetById('不存在').id, 'off');
    });

    test('原声关闭均衡器且不挂任何原生效果', () {
      final SoundPreset off = soundPresetById('off');
      expect(off.eqEnabled, isFalse);
      expect(off.hasChain, isFalse);
      expect(off.bass, 0);
      expect(off.loudness, 0);
      expect(off.gains.every((double g) => g == 0), isTrue);
    });

    test('一键音效包至少覆盖 EQ + 低音 + 环绕 + 混响四条通道', () {
      expect(kSoundPresets.any((SoundPreset p) => p.bass >= 800), isTrue);
      expect(
          kSoundPresets.any((SoundPreset p) => p.virtualizer >= 700), isTrue);
      expect(kSoundPresets.any((SoundPreset p) => p.reverb >= 5), isTrue);
      expect(kSoundPresets.any((SoundPreset p) => p.loudness >= 3), isTrue);
    });

    test('forBands 把 10 段插值到设备真实段数，端点不漂', () {
      final SoundPreset p = soundPresetById('rock');
      expect(p.forBands(0), isEmpty);
      expect(p.forBands(1).length, 1);
      final List<double> five = p.forBands(5);
      expect(five.length, 5);
      expect(five.first, moreOrLessEquals(p.gains.first, epsilon: 1e-9));
      expect(five.last, moreOrLessEquals(p.gains.last, epsilon: 1e-9));
      // 线性插值不会突然跳到超出原曲线的增益。
      for (final double g in five) {
        expect(g, inInclusiveRange(-8.0, 8.0));
      }
      final List<double> ten = p.forBands(10);
      for (int i = 0; i < 10; i++) {
        expect(ten[i], moreOrLessEquals(p.gains[i], epsilon: 1e-9));
      }
    });
  });

  group('音效包选中态', () {
    test('默认原声，custom 不指向任何预设', () {
      const SoundEffectState s = SoundEffectState();
      expect(s.presetId, 'off');
      expect(s.isCustom, isFalse);
      expect(s.preset?.name, '原声');

      const SoundEffectState custom =
          SoundEffectState(presetId: kCustomSoundPreset);
      expect(custom.isCustom, isTrue);
      expect(custom.preset, isNull);
    });
  });
}
