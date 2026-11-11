import 'package:audio_service/audio_service.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/design/tokens.dart';
import '../../core/formatters.dart';
import '../../core/widgets/cover.dart';
import '../../core/widgets/pressable.dart';
import '../../core/widgets/scrub_bar.dart';
import '../../data/db/app_database.dart';
import '../../data/player/playback_service.dart';
import '../library/track_actions.dart';
import 'player_controller.dart';

/// 播放页的「封面」那一面。
class CoverPanel extends ConsumerWidget {
  const CoverPanel({
    super.key,
    required this.item,
    required this.coverSize,
    required this.dragOffset,
  });

  final MediaItem item;
  final double coverSize;

  /// 上下拖动时的位移（像素）。跟手位移是「可以换歌」这件事最重要的暗示。
  final double dragOffset;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final AppColors c = context.c;
    final Duration position =
        ref.watch(playbackPositionProvider).valueOrNull ?? Duration.zero;
    final Duration total = ref.watch(playbackDurationProvider).valueOrNull ??
        item.duration ??
        Duration.zero;
    final bool playing = ref.watch(playingProvider).valueOrNull ?? false;

    final String artist =
        (item.artist ?? '').trim().isEmpty ? '未知艺术家' : item.artist!.trim();

    return Transform.translate(
      offset: Offset(0, dragOffset),
      child: Opacity(
        // 拖得越远越淡，松手回弹时又亮回来 —— 比单纯位移更能表达「正在离开」。
        opacity: (1 - (dragOffset.abs() / (coverSize * 2.2))).clamp(0.25, 1.0),
        child: Padding(
          padding: const EdgeInsets.symmetric(horizontal: Insets.page),
          child: Column(
            mainAxisAlignment: MainAxisAlignment.center,
            children: <Widget>[
              const Spacer(flex: 1),
              TrackCover(
                path: item.id,
                title: item.title,
                size: coverSize,
                radius: 26,
                // 不挂 Hero：返回时封面必须和背景走同一条时间轴，
                // 单独飞行的 Hero 会与页面转场叠加成「抽搐」。
                glow: true,
              ),
              const SizedBox(height: 30),
              Row(
                children: <Widget>[
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: <Widget>[
                        Text(
                          item.title,
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                          style: context.t.headlineSmall,
                        ),
                        const SizedBox(height: 5),
                        Text(
                          artist,
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                          style: context.t.bodyMedium?.copyWith(
                            color: c.textSecondary,
                          ),
                        ),
                      ],
                    ),
                  ),
                  _MoreButton(item: item),
                ],
              ),
              const SizedBox(height: 16),
              ScrubBar(
                position: position,
                duration: total,
                onSeek: (Duration value) =>
                    ref.read(playerControllerProvider).seek(value),
              ),
              Padding(
                padding: const EdgeInsets.symmetric(horizontal: 2),
                child: Row(
                  mainAxisAlignment: MainAxisAlignment.spaceBetween,
                  children: <Widget>[
                    Text(
                      formatDuration(position.inMilliseconds),
                      style: context.t.bodySmall?.copyWith(
                        color: c.textTertiary,
                        fontFeatures: kTabularFigures,
                      ),
                    ),
                    Text(
                      formatDuration(total.inMilliseconds),
                      style: context.t.bodySmall?.copyWith(
                        color: c.textTertiary,
                        fontFeatures: kTabularFigures,
                      ),
                    ),
                  ],
                ),
              ),
              const SizedBox(height: 10),
              _Controls(playing: playing),
              const Spacer(flex: 1),
            ],
          ),
        ),
      ),
    );
  }
}

/// 播放页手上只有 [MediaItem]，而操作菜单要完整的 [TrackRow]
/// （要显示码率、来源、原始加密路径）。按需回库查一次，查不到就不显示入口。
class _MoreButton extends ConsumerWidget {
  const _MoreButton({required this.item});

  final MediaItem item;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final TrackRow? row = ref.watch(trackRowProvider(item.id)).valueOrNull;
    if (row == null) return const SizedBox(width: 38);
    return Pressable(
      onTap: () => showTrackActions(context, ref, row),
      child: Padding(
        padding: const EdgeInsets.all(8),
        child: Icon(
          Icons.more_horiz,
          color: context.c.textTertiary,
          size: 22,
        ),
      ),
    );
  }
}

class _Controls extends ConsumerWidget {
  const _Controls({required this.playing});

  final bool playing;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final PlayerController controller = ref.read(playerControllerProvider);
    final bool shuffle = ref.watch(shuffleProvider).valueOrNull ?? false;
    final PlayerRepeat repeat =
        ref.watch(repeatProvider).valueOrNull ?? PlayerRepeat.off;
    // 引擎层已保证互斥；这里再兜一次底，避免两条异步流错位时
    // 「随机」和「循环」两个按钮同时亮着（用户看到的就是能同时开）。
    final bool shuffleActive = shuffle && repeat == PlayerRepeat.off;

    return Row(
      mainAxisAlignment: MainAxisAlignment.spaceEvenly,
      children: <Widget>[
        SoftIconButton(
          icon: Icons.shuffle_rounded,
          active: shuffleActive,
          onTap: controller.toggleShuffle,
          tooltip: shuffleActive ? '随机播放（已开，循环已关）' : '随机播放（与循环互斥）',
        ),
        _SkipButton(forward: false, onTap: controller.previous),
        _PlayButton(playing: playing, onTap: controller.toggle),
        _SkipButton(forward: true, onTap: controller.next),
        SoftIconButton(
          icon: repeat == PlayerRepeat.one
              ? Icons.repeat_one_rounded
              : Icons.repeat_rounded,
          active: repeat != PlayerRepeat.off,
          onTap: controller.cycleRepeat,
          tooltip: '${repeat.label}（与随机互斥）',
        ),
      ],
    );
  }
}

class _SkipButton extends StatelessWidget {
  const _SkipButton({required this.forward, required this.onTap});

  final bool forward;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return Pressable(
      onTap: onTap,
      child: Padding(
        padding: const EdgeInsets.all(10),
        child: Icon(
          forward ? Icons.skip_next_rounded : Icons.skip_previous_rounded,
          size: 34,
          color: context.c.text,
        ),
      ),
    );
  }
}

class _PlayButton extends StatelessWidget {
  const _PlayButton({required this.playing, required this.onTap});

  final bool playing;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    return Pressable(
      onTap: onTap,
      scale: 0.92,
      child: Container(
        width: 72,
        height: 72,
        decoration: BoxDecoration(
          shape: BoxShape.circle,
          color: c.accent,
          boxShadow: <BoxShadow>[
            BoxShadow(
              color: c.accentGlow,
              blurRadius: 30,
              spreadRadius: -2,
            ),
          ],
        ),
        alignment: Alignment.center,
        child: AnimatedSwitcher(
          duration: Motion.quick,
          switchInCurve: Motion.spring,
          switchOutCurve: Motion.standard,
          transitionBuilder: (Widget child, Animation<double> animation) {
            return ScaleTransition(scale: animation, child: child);
          },
          child: Icon(
            playing ? Icons.pause_rounded : Icons.play_arrow_rounded,
            key: ValueKey<bool>(playing),
            size: 40,
            color: c.onAccent,
          ),
        ),
      ),
    );
  }
}
