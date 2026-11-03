import 'dart:io';

import 'package:audio_service/audio_service.dart';
import 'package:audio_session/audio_session.dart';
import 'package:flutter/foundation.dart';

import 'playback_service.dart';

/// 启动播放引擎。
///
/// 返回 null 表示当前环境没有后台播放能力（桌面 / 测试 / 插件初始化失败），
/// 界面会自动隐藏播放器入口，而不是崩掉 —— 音乐库和解锁这些功能照常能用。
Future<PlaybackService?> initPlaybackService() async {
  if (kIsWeb) return null;
  if (!Platform.isAndroid && !Platform.isIOS) return null;

  try {
    // 先声明「我是音乐播放器」：这样来电、导航播报会自动压低/暂停我们的声音，
    // 别的 App 播放音乐时我们也会被礼貌地打断，而不是两边一起响。
    final AudioSession session = await AudioSession.instance;
    await session.configure(AudioSessionConfiguration.music());

    return await AudioService.init(
      builder: PlaybackService.new,
      config: const AudioServiceConfig(
        androidNotificationChannelId: 'com.remusic.remusic.playback',
        androidNotificationChannelName: '播放控制',
        androidNotificationChannelDescription: '本地音乐播放控制',
        // 暂停时不降级前台服务：Android 12+ 从通知栏恢复播放会因为
        // 「后台不能启动前台服务」直接抛异常，保持前台最稳。
        androidStopForegroundOnPause: false,
        // 通知栏按钮：上一首 / 播放暂停 / 下一首。
        androidNotificationOngoing: false,
        androidNotificationClickStartsActivity: true,
      ),
    );
  } catch (e, s) {
    debugPrint('播放服务初始化失败：$e\n$s');
    return null;
  }
}
