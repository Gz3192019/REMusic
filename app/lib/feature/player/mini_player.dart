import 'dart:ui' show ImageFilter;

import 'package:audio_service/audio_service.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../core/design/tokens.dart';
import '../../core/widgets/cover.dart';
import '../../core/widgets/pressable.dart';
import 'player_controller.dart';

/// 迷你播放条 —— 一枚真正悬浮的半透明玻璃胶囊。
///
/// [floating] 为 true 时由外层（AppShell 的 Stack）负责定位与宽度，
/// 这里只保留显隐动画；为 false 时是自己作为 bottomNavigationBar 使用，
/// 需要自己留出左右边距和手势条高度。
class MiniPlayer extends ConsumerWidget {
  const MiniPlayer({
    super.key,
    this.padBottom = true,
    this.floating = false,
  });

  /// 作为页面底部栏使用时需要自己避让手势条。
  final bool padBottom;

  /// 是否已经由外层悬浮层定位（不再重复加左右边距）。
  final bool floating;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final MediaItem? item = ref.watch(currentItemProvider).valueOrNull;
    final bool playing = ref.watch(playingProvider).valueOrNull ?? false;
    final Duration position =
        ref.watch(playbackPositionProvider).valueOrNull ?? Duration.zero;
    final Duration total = ref.watch(playbackDurationProvider).valueOrNull ??
        item?.duration ??
        Duration.zero;

    final bool visible = item != null;

    final EdgeInsets padding = floating
        ? EdgeInsets.zero
        : EdgeInsets.fromLTRB(
            Insets.page,
            0,
            Insets.page,
            padBottom ? 8 : 6,
          );

    final Widget content = Padding(
      padding: padding,
      child: AnimatedSlide(
        offset: visible ? Offset.zero : const Offset(0, 0.4),
        duration: Motion.normal,
        curve: Motion.emphasized,
        child: AnimatedOpacity(
          opacity: visible ? 1 : 0,
          duration: Motion.quick,
          child: visible
              ? _Card(
                  item: item,
                  playing: playing,
                  position: position,
                  total: total,
                )
              : const SizedBox(height: 0),
        ),
      ),
    );

    if (floating || !padBottom) return content;
    return SafeArea(top: false, child: content);
  }
}

class _Card extends ConsumerWidget {
  const _Card({
    required this.item,
    required this.playing,
    required this.position,
    required this.total,
  });

  final MediaItem item;
  final bool playing;
  final Duration position;
  final Duration total;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final AppColors c = context.c;
    final double fraction = total.inMilliseconds <= 0
        ? 0
        : (position.inMilliseconds / total.inMilliseconds).clamp(0.0, 1.0);

    // 玻璃不是「一层灰」：底色掺一点主题色，高光走左上到右下。
    // 这一版按 Telegram 式克制深度收敛：去掉白色实色描边与两层投影，
    // 只留 0.5px 中性细线 + 一层极淡抬升；模糊半径也从 28 降到 20 ——
    // 胶囊是全局唯一常驻的 BackdropFilter，半径越小合成越便宜。
    final Color glass = c.isDark ? c.bgElevated : c.surface;
    final Color top = Color.alphaBlend(
      c.accent.withValues(alpha: 0.07),
      glass.withValues(alpha: c.isDark ? 0.42 : 0.46),
    );
    final Color bottom = glass.withValues(alpha: c.isDark ? 0.30 : 0.34);

    return Pressable(
      onTap: () => context.push('/player'),
      scale: 0.985,
      child: ClipRRect(
        borderRadius: BorderRadius.circular(Radii.pill),
        child: BackdropFilter(
          filter: ImageFilter.blur(sigmaX: 20, sigmaY: 20),
          child: Container(
            height: 68,
            decoration: BoxDecoration(
              gradient: LinearGradient(
                begin: Alignment.topLeft,
                end: Alignment.bottomRight,
                colors: <Color>[top, bottom],
              ),
              borderRadius: BorderRadius.circular(Radii.pill),
              border: Border.all(
                color: c.hairline.withValues(alpha: c.isDark ? 0.30 : 0.45),
                width: 0.5,
              ),
              boxShadow: <BoxShadow>[
                BoxShadow(
                  color: Colors.black.withValues(alpha: c.isDark ? 0.16 : 0.05),
                  blurRadius: 10,
                  offset: const Offset(0, 3),
                ),
              ],
            ),
            child: Stack(
              children: <Widget>[
                // 顶部只留一条渐隐的中性细线，不是白色高光描边。
                Positioned(
                  left: 24,
                  right: 24,
                  top: 0,
                  child: Container(
                    height: 1,
                    decoration: BoxDecoration(
                      gradient: LinearGradient(
                        colors: <Color>[
                          Colors.white.withValues(alpha: 0),
                          c.hairline.withValues(alpha: c.isDark ? 0.35 : 0.55),
                          Colors.white.withValues(alpha: 0),
                        ],
                      ),
                    ),
                  ),
                ),
                Padding(
                  padding: const EdgeInsets.fromLTRB(9, 9, 7, 9),
                  child: Row(
                    children: <Widget>[
                      _SpinningCover(item: item, playing: playing),
                      const SizedBox(width: 10),
                      Expanded(
                        child: Column(
                          mainAxisAlignment: MainAxisAlignment.center,
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: <Widget>[
                            Text(
                              item.title,
                              maxLines: 1,
                              overflow: TextOverflow.ellipsis,
                              style: context.t.titleMedium?.copyWith(
                                fontSize: 13.5,
                                fontWeight: FontWeight.w600,
                              ),
                            ),
                            const SizedBox(height: 2),
                            Text(
                              item.artist ?? '未知艺术家',
                              maxLines: 1,
                              overflow: TextOverflow.ellipsis,
                              style: context.t.bodySmall?.copyWith(
                                color: c.textSecondary,
                                fontSize: 11.5,
                              ),
                            ),
                          ],
                        ),
                      ),
                      _SkipButton(
                        icon: Icons.skip_previous_rounded,
                        tooltip: '上一首',
                        onTap: () =>
                            ref.read(playerControllerProvider).previous(),
                      ),
                      _PlayButton(playing: playing),
                      _SkipButton(
                        icon: Icons.skip_next_rounded,
                        tooltip: '下一首',
                        onTap: () => ref.read(playerControllerProvider).next(),
                      ),
                    ],
                  ),
                ),
                // 底部进度线：缩进到圆角以内，不打断胶囊形状。
                Positioned(
                  left: 24,
                  right: 24,
                  bottom: 0,
                  child: LayoutBuilder(
                    builder:
                        (BuildContext context, BoxConstraints constraints) {
                      return Stack(
                        children: <Widget>[
                          Container(
                              height: 2,
                              color: c.hairline.withValues(alpha: 0.65)),
                          Container(
                            height: 2,
                            width: constraints.maxWidth * fraction,
                            decoration: BoxDecoration(
                              gradient: LinearGradient(
                                colors: <Color>[c.accentSoft, c.accent],
                              ),
                              borderRadius: BorderRadius.circular(2),
                            ),
                          ),
                        ],
                      );
                    },
                  ),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

/// 播放时匀速旋转的圆形封面，暂停即停在当前角度（像唱片的自然收放）。
class _SpinningCover extends StatefulWidget {
  const _SpinningCover({required this.item, required this.playing});

  final MediaItem item;
  final bool playing;

  @override
  State<_SpinningCover> createState() => _SpinningCoverState();
}

class _SpinningCoverState extends State<_SpinningCover>
    with SingleTickerProviderStateMixin {
  late final AnimationController _spin = AnimationController(
    vsync: this,
    duration: const Duration(seconds: 18),
  );

  @override
  void initState() {
    super.initState();
    if (widget.playing) _spin.repeat();
  }

  @override
  void didUpdateWidget(covariant _SpinningCover oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (widget.playing && !_spin.isAnimating) {
      _spin.repeat();
    } else if (!widget.playing && _spin.isAnimating) {
      _spin.stop();
    }
  }

  @override
  void dispose() {
    _spin.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    return Container(
      width: 50,
      height: 50,
      decoration: BoxDecoration(
        shape: BoxShape.circle,
        border: Border.all(
          color: c.hairline.withValues(alpha: c.isDark ? 0.30 : 0.45),
          width: 0.5,
        ),
      ),
      child: RotationTransition(
        turns: _spin,
        child: ClipOval(
          child: TrackCover(
            path: widget.item.id,
            title: widget.item.title,
            size: 48,
            radius: 24,
            showBorder: false,
            // 不再与播放页共享 Hero：跨路由 Hero 会让封面单独飞，
            // 而背景跟着页面转场，返回时看起来就是两者不同步。
          ),
        ),
      ),
    );
  }
}

class _SkipButton extends StatelessWidget {
  const _SkipButton({
    required this.icon,
    required this.tooltip,
    required this.onTap,
  });

  final IconData icon;
  final String tooltip;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    return Pressable(
      onTap: onTap,
      child: Tooltip(
        message: tooltip,
        child: Container(
          width: 32,
          height: 32,
          alignment: Alignment.center,
          decoration: BoxDecoration(
            shape: BoxShape.circle,
            color: c.text.withValues(alpha: 0.05),
          ),
          child: Icon(icon, size: 19, color: c.textSecondary),
        ),
      ),
    );
  }
}

class _PlayButton extends ConsumerWidget {
  const _PlayButton({required this.playing});

  final bool playing;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final AppColors c = context.c;
    return Pressable(
      onTap: () => ref.read(playerControllerProvider).toggle(),
      child: Container(
        width: 40,
        height: 40,
        decoration: BoxDecoration(
          shape: BoxShape.circle,
          color: c.accent,
          boxShadow: <BoxShadow>[
            BoxShadow(color: c.accentGlow, blurRadius: 12),
          ],
        ),
        alignment: Alignment.center,
        child: AnimatedSwitcher(
          duration: Motion.instant,
          transitionBuilder: (Widget child, Animation<double> animation) {
            return ScaleTransition(scale: animation, child: child);
          },
          child: Icon(
            playing ? Icons.pause_rounded : Icons.play_arrow_rounded,
            key: ValueKey<bool>(playing),
            size: 23,
            color: c.onAccent,
          ),
        ),
      ),
    );
  }
}
