import 'package:flutter_test/flutter_test.dart';
import 'package:remusic/feature/settings/spatial_settings.dart';

void main() {
  group('空间音效设置', () {
    test('默认关闭，预设是耳机宽声场', () {
      const SpatialSettings s = SpatialSettings();
      expect(s.enabled, isFalse);
      expect(s.preset.id, 'headphone');
      expect(s.strength, inInclusiveRange(0, 1000));
    });

    test('未知预设回落到第一个', () {
      expect(SpatialPreset.byId(null).id, 'headphone');
      expect(SpatialPreset.byId('不存在').id, 'headphone');
    });

    test('每个预设的编号是合法 PresetReverb 值，强度在 0..1000', () {
      for (final SpatialPreset p in SpatialPreset.all) {
        expect(p.reverb, inInclusiveRange(0, 6));
        expect(p.strength, inInclusiveRange(0, 1000));
      }
      expect(SpatialPreset.all.map((SpatialPreset p) => p.id).toSet().length,
          SpatialPreset.all.length);
    });

    test('copyWith 只改传入的字段', () {
      const SpatialSettings s = SpatialSettings();
      final SpatialSettings next = s.copyWith(enabled: true, strength: 300);
      expect(next.enabled, isTrue);
      expect(next.strength, 300);
      expect(next.presetId, s.presetId);
      expect(next.bass, s.bass);
      expect(next.reverb, s.reverb);
    });

    test('默认无低音增强，混响跟随预设；手动编号优先', () {
      const SpatialSettings s = SpatialSettings();
      expect(s.bass, 0);
      expect(s.reverb, -1);
      expect(s.effectiveReverb, s.preset.reverb);

      final SpatialSettings manual = s.copyWith(bass: 640, reverb: 6);
      expect(manual.bass, 640);
      expect(manual.reverb, 6);
      expect(manual.effectiveReverb, 6);
    });
  });
}
