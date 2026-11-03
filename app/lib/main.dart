import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'app/app.dart';
import 'core/log_service.dart';
import 'data/player/audio_bootstrap.dart';
import 'data/player/playback_service.dart';
import 'feature/player/player_controller.dart';

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();

  // 启动运行日志（接管 debugPrint），release 下也把业务日志落盘，
  // 供「设置 → 导出日志」排查真机问题。
  await LogService.instance.init();

  // 后台播放引擎必须在 runApp 之前注册：audio_service 要靠它响应
  // 通知栏 / 锁屏在冷启动时发来的指令。桌面或测试环境会返回 null。
  final PlaybackService? playback = await initPlaybackService();

  runApp(
    ProviderScope(
      overrides: <Override>[
        playbackServiceProvider.overrideWithValue(playback),
      ],
      child: const ReMusicApp(),
    ),
  );
}
