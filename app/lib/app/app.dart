import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../feature/player/accent_provider.dart';
import '../feature/player/player_controller.dart';
import '../feature/settings/settings_controller.dart';
import 'router.dart';
import 'theme.dart';

/// 应用根。
///
/// 主题不写死：强调色跟着当前播放曲目的封面走，主题模式跟着设置走。
/// 用 [AnimatedTheme] 在 `MaterialApp.builder` 里把当前 ThemeData 包一层，
/// 换歌时整屏颜色是「化」过去的，而不是瞬切。
class ReMusicApp extends ConsumerStatefulWidget {
  const ReMusicApp({super.key});

  @override
  ConsumerState<ReMusicApp> createState() => _ReMusicAppState();
}

class _ReMusicAppState extends ConsumerState<ReMusicApp> {
  @override
  void initState() {
    super.initState();
    // 进 App 就把上次的队列和位置接上（只有当前环境有播放能力时才会做）。
    // 放到首帧后：initState 阶段还不能读 provider 里的异步资源。
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (!mounted) return;
      ref.read(playerControllerProvider).restore();
    });
  }

  @override
  Widget build(BuildContext context) {
    final ThemeMode mode = ref.watch(themeModeProvider);
    final Color seed = ref.watch(accentSeedProvider);

    return MaterialApp.router(
      title: 'REmusic',
      debugShowCheckedModeBanner: false,
      themeMode: mode,
      theme: buildLightTheme(accent: seed),
      darkTheme: buildDarkTheme(accent: seed),
      routerConfig: ref.watch(routerProvider),
      builder: (BuildContext context, Widget? child) {
        return AnimatedTheme(
          data: Theme.of(context),
          duration: Motion.slow,
          curve: Motion.standard,
          child: child ?? const SizedBox.shrink(),
        );
      },
    );
  }
}
