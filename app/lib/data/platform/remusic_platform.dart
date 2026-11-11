import 'package:flutter/foundation.dart' show debugPrint;
import 'package:flutter/services.dart' show MethodChannel, PlatformException;
import 'package:flutter_riverpod/flutter_riverpod.dart';

final Provider<RemusicPlatform> remusicPlatformProvider =
    Provider<RemusicPlatform>((Ref ref) => const RemusicPlatform());

/// 与 Android 原生侧通信的唯一通道。
///
/// 两件事：
/// 1. 读系统壁纸主色（WallpaperColors，Android 8.1+），补上「跟随壁纸取色」；
/// 2. 空间音效：AudioEffect.Virtualizer + PresetReverb（系统公开的虚拟环绕 /
///    环境混响接口，不需要杜比/DTS 解码授权）。
///
/// 非 Android / 桌面 / 单元测试里 MethodChannel 没有实现，一律安全返回
/// null / false，UI 据此把开关置灰，绝不抛异常。
class RemusicPlatform {
  const RemusicPlatform();

  static const MethodChannel _channel = MethodChannel('com.remusic/platform');

  /// 系统壁纸主色（ARGB int）。取不到返回 null。
  Future<int?> wallpaperSeed() async {
    try {
      final Object? value = await _channel.invokeMethod<int>('wallpaperSeed');
      if (value is int) return value;
      return null;
    } on Object catch (e) {
      debugPrint('读取壁纸主色失败：$e');
      return null;
    }
  }

  /// 空间音效是否可用（Android 且 AudioEffect 创建成功）。
  Future<bool> spatialAvailable() async {
    try {
      return await _channel.invokeMethod<bool>('spatialAvailable') ?? false;
    } on Object catch (e) {
      debugPrint('探测空间音效失败：$e');
      return false;
    }
  }

  /// 一次性应用整条原生效果链：虚拟环绕 + 环境混响 + 低音增强。
  ///
  /// [strength] 是 Virtualizer 强度 0..1000，[preset] 是 PresetReverb
  /// 编号（0 = 不加混响），[bass] 是 BassBoost 强度 0..1000；
  /// [bass] 传 -1 表示「保持现有低音设置」（兼容只改空间的旧调用）。
  Future<bool> setAudioEffects({
    required bool enabled,
    required int strength,
    required int preset,
    int bass = -1,
  }) async {
    try {
      return await _channel
              .invokeMethod<bool>('setAudioEffects', <String, Object>{
            'enabled': enabled,
            'strength': strength.clamp(0, 1000),
            'preset': preset,
            'bass': bass < 0 ? -1 : bass.clamp(0, 1000),
          }) ??
          false;
    } on PlatformException catch (e) {
      debugPrint('设置音效链失败：${e.code} ${e.message}');
      return false;
    } on Object catch (e) {
      debugPrint('设置音效链失败：$e');
      return false;
    }
  }

  /// 旧接口：只改环绕/混响，低音强度保持不变。
  Future<bool> setSpatialAudio({
    required bool enabled,
    required int strength,
    required int preset,
  }) =>
      setAudioEffects(
        enabled: enabled,
        strength: strength,
        preset: preset,
      );

  /// 原生效果链是否可用（比只查 Virtualizer 更全，包含 BassBoost）。
  Future<bool> effectsAvailable() async {
    try {
      return await _channel.invokeMethod<bool>('effectsAvailable') ?? false;
    } on Object catch (e) {
      debugPrint('探测原生音效链失败：$e');
      return false;
    }
  }
}
