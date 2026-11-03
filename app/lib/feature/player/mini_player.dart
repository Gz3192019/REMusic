import 'package:audio_service/audio_service.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../core/design/tokens.dart';
import '../../core/widgets/cover.dart';
import '../../core/widgets/pressable.dart';
import 'player_controller.dart';

/// 迷你播放条。
///
/// 做成浮起来的圆角卡片而不是通栏：通栏会把列表最后一行压住，
/// 而浮起一条、和内容之间留出缝隙，视觉上是「悬在内容之上」而不是「内容之下」。
class MiniPlayer extends ConsumerWidget {
  const MiniPlayer({super.key, this.padBottom = true});

  /// 作为页面底部栏使用时需要自己避让手势条；放在 shell 里时由导航条负责。
  final bool padBottom;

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

    final Widget content = Padding(
      padding: EdgeInsets.fromLTRB(
        Insets.page,
        0,
        Insets.page,
        padBottom ? 8 : 6,
      ),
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

    if (!padBottom) return content;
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

    return Pressable(
      onTap: () => context.push('/player'),
      scale: 0.985,
      child: Container(
        height: 62,
        decoration: BoxDecoration(
          color: c.isDark ? c.bgElevated : c.surface,
          borderRadius: BorderRadius.circular(Radii.md),
          border: Border.all(color: c.hairline),
          boxShadow: <BoxShadow>[
            BoxShadow(
              color: Colors.black.withValues(alpha: c.isDark ? 0.45 : 0.10),
              blurRadius: 24,
              offset: const Offset(0, 8),
            ),
          ],
        ),
        clipBehavior: Clip.antiAlias,
        child: Stack(
          children: <Widget>[
            Padding(
              padding: const EdgeInsets.fromLTRB(8, 8, 6, 8),
              child: Row(
                children: <Widget>[
                  TrackCover(
                    path: item.id,
                    title: item.title,
                    size: 46,
                    radius: 10,
                    showBorder: false,
                    heroTag: 'mini:${item.id}',
                  ),
                  const SizedBox(width: 12),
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
                            color: c.textTertiary,
                            fontSize: 11.5,
                          ),
                        ),
                      ],
                    ),
                  ),
                  _PlayButton(playing: playing),
                  Pressable(
                    onTap: () => ref.read(playerControllerProvider).next(),
                    child: Padding(
                      padding: const EdgeInsets.all(10),
                      child: Icon(
                        Icons.skip_next_rounded,
                        size: 22,
                        color: c.textSecondary,
                      ),
                    ),
                  ),
                ],
              ),
            ),
            // 底部 2px 进度线：不占额外高度，也不打断卡片形状。
            Positioned(
              left: 0,
              right: 0,
              bottom: 0,
              child: LayoutBuilder(
                builder: (BuildContext context, BoxConstraints constraints) {
                  return Stack(
                    children: <Widget>[
                      Container(height: 2, color: c.hairline),
                      Container(
                        height: 2,
                        width: constraints.maxWidth * fraction,
                        decoration: BoxDecoration(
                          color: c.accent,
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
        decoration: BoxDecoration(shape: BoxShape.circle, color: c.accentSoft),
        alignment: Alignment.center,
        child: AnimatedSwitcher(
          duration: Motion.instant,
          transitionBuilder: (Widget child, Animation<double> animation) {
            return ScaleTransition(scale: animation, child: child);
          },
          child: Icon(
            playing ? Icons.pause_rounded : Icons.play_arrow_rounded,
            key: ValueKey<bool>(playing),
            size: 24,
            color: c.accent,
          ),
        ),
      ),
    );
  }
}
