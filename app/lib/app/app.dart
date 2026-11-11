import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../feature/library/library_controller.dart';
import '../feature/player/accent_provider.dart';
import '../feature/player/player_controller.dart';
import '../feature/settings/settings_controller.dart';
import 'router.dart';
import 'theme.dart';

/// 应用根。
///
/// 两条正交的线：`themeModeProvider` 只管明暗，`accentSeedProvider` +
/// `accentTintProvider` 只管主题色与背景染色，互不读写对方的持久化键。
/// 用 [AnimatedTheme] 在 `MaterialApp.builder` 里把当前 ThemeData 包一层，
/// 换歌/换主题色时整屏颜色是「化」过去的，而不是瞬切。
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
    WidgetsBinding.instance.addPostFrameCallback((_) async {
      if (!mounted) return;
      // 顺序不能反：扫描收尾会 markMissing，若与 restore 并发，
      // 当前曲目可能被判 missing 而让断点续播静默失效。
      await ref.read(playerControllerProvider).restore();
      if (!mounted) return;
      try {
        await ref.read(importControllerProvider.notifier).autoSync();
      } catch (e) {
        debugPrint('启动扫描失败：$e');
      }
    });
  }

  @override
  Widget build(BuildContext context) {
    final ThemeMode mode = ref.watch(themeModeProvider);
    final Color seed = ref.watch(accentSeedProvider);
    final double tint = ref.watch(accentTintProvider);

    return MaterialApp.router(
      title: 'REmusic',
      debugShowCheckedModeBanner: false,
      themeMode: mode,
      theme: buildLightTheme(accent: seed, tint: tint),
      darkTheme: buildDarkTheme(accent: seed, tint: tint),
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
