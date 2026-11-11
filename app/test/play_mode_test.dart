import 'package:flutter_test/flutter_test.dart';
import 'package:remusic/data/player/playback_service.dart';

void main() {
  group('播放模式互斥', () {
    test('初始状态：顺序播放且不随机', () {
      const PlayModeState m = PlayModeState(PlayerRepeat.off, false);
      expect(m.mutuallyExclusive, isTrue);
      expect(m.cycleRepeat().repeat, PlayerRepeat.all);
    });

    test('循环三档：顺序 → 列表 → 单曲 → 顺序', () {
      PlayModeState m = const PlayModeState(PlayerRepeat.off, false);
      m = m.cycleRepeat();
      expect(m.repeat, PlayerRepeat.all);
      m = m.cycleRepeat();
      expect(m.repeat, PlayerRepeat.one);
      m = m.cycleRepeat();
      expect(m.repeat, PlayerRepeat.off);
    });

    test('开随机时把当前循环退回顺序', () {
      const PlayModeState m = PlayModeState(PlayerRepeat.one, false);
      final PlayModeState next = m.toggleShuffle();
      expect(next.shuffle, isTrue);
      expect(next.repeat, PlayerRepeat.off);
      expect(next.mutuallyExclusive, isTrue);
    });

    test('切到任意循环档都会关掉随机', () {
      const PlayModeState m = PlayModeState(PlayerRepeat.off, true);
      final PlayModeState next = m.cycleRepeat();
      expect(next.repeat, PlayerRepeat.all);
      expect(next.shuffle, isFalse);
    });

    test('系统 MediaSession 下发的 withRepeat / withShuffle 同样互斥', () {
      const PlayModeState m = PlayModeState(PlayerRepeat.off, true);
      expect(m.withRepeat(PlayerRepeat.all).shuffle, isFalse);
      expect(m.withRepeat(PlayerRepeat.one).repeat, PlayerRepeat.one);

      const PlayModeState n = PlayModeState(PlayerRepeat.all, false);
      expect(n.withShuffle(true).repeat, PlayerRepeat.off);
      expect(n.withShuffle(true).shuffle, isTrue);
      expect(n.mutuallyExclusive, isTrue);
    });

    test('任意操作序列后都不可能同时为真', () {
      PlayModeState m = const PlayModeState(PlayerRepeat.off, false);
      for (int i = 0; i < 40; i++) {
        m = i.isEven ? m.cycleRepeat() : m.toggleShuffle();
        expect(m.mutuallyExclusive, isTrue, reason: '第 $i 步出现同时开启');
      }
    });
  });
}
