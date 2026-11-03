import 'package:flutter/material.dart';

import '../../data/db/app_database.dart';
import '../design/tokens.dart';
import '../formatters.dart';
import 'cover.dart';
import 'pressable.dart';
import 'section_header.dart';

/// 标准曲目行。列表页、专辑页、文件夹页、搜索结果全都用它 ——
/// 同一个东西在不同页面长得不一样，是最容易让人迷路的设计债。
class TrackTile extends StatelessWidget {
  const TrackTile({
    super.key,
    required this.track,
    this.onTap,
    this.onLongPress,
    this.onMore,
    this.current = false,
    this.playing = false,
    this.index,
    this.showCover = true,
    this.dense = false,
  });

  final TrackRow track;
  final VoidCallback? onTap;
  final VoidCallback? onLongPress;
  final VoidCallback? onMore;

  /// 是否是「当前播放的这首」。
  final bool current;
  final bool playing;

  /// 行号。为 null 时显示封面。
  final int? index;
  final bool showCover;
  final bool dense;

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    final TextTheme t = context.t;
    final bool highlight = current;

    final String title =
        track.title.trim().isEmpty
        ? TrackTile.stemOfPath(track.path)
        : track.title.trim();
    final String subtitle = <String>[
      if (track.artist.trim().isNotEmpty) track.artist.trim(),
      if (track.album.trim().isNotEmpty && !dense) track.album.trim(),
    ].join(' · ');

    return Pressable(
      onTap: onTap,
      onLongPress: onLongPress,
      child: AnimatedContainer(
        duration: Motion.quick,
        curve: Motion.standard,
        margin: const EdgeInsets.symmetric(horizontal: 12, vertical: 1),
        padding: EdgeInsets.symmetric(
          horizontal: 8,
          vertical: dense ? 6 : 8,
        ),
        decoration: BoxDecoration(
          color: highlight ? c.accentSoft : Colors.transparent,
          borderRadius: BorderRadius.circular(Radii.sm),
        ),
        child: Row(
          children: <Widget>[
            _Leading(
              track: track,
              index: index,
              showCover: showCover,
              current: highlight,
              playing: playing,
              size: dense ? 40 : 48,
            ),
            const SizedBox(width: 12),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                mainAxisSize: MainAxisSize.min,
                children: <Widget>[
                  Text(
                    title,
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: t.titleMedium?.copyWith(
                      color: highlight ? c.accent : c.text,
                      fontWeight: highlight ? FontWeight.w700 : FontWeight.w600,
                    ),
                  ),
                  if (subtitle.isNotEmpty) ...<Widget>[
                    const SizedBox(height: 2),
                    Text(
                      subtitle,
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: t.bodySmall?.copyWith(color: c.textTertiary),
                    ),
                  ],
                ],
              ),
            ),
            const SizedBox(width: 8),
            Text(
              formatDuration(track.durationMs),
              style: t.bodySmall?.copyWith(
                color: c.textTertiary,
                fontFeatures: kTabularFigures,
              ),
            ),
            if (onMore != null)
              Pressable(
                onTap: onMore,
                child: Padding(
                  padding: const EdgeInsets.only(left: 4, top: 8, bottom: 8),
                  child: Icon(
                    Icons.more_vert,
                    size: 18,
                    color: c.textTertiary,
                  ),
                ),
              )
            else
              const SizedBox(width: 4),
          ],
        ),
      ),
    );
  }

  static String stemOfPath(String path) {
    final String name = path.split('/').last;
    final int dot = name.lastIndexOf('.');
    return dot <= 0 ? name : name.substring(0, dot);
  }
}

class _Leading extends StatelessWidget {
  const _Leading({
    required this.track,
    required this.index,
    required this.showCover,
    required this.current,
    required this.playing,
    required this.size,
  });

  final TrackRow track;
  final int? index;
  final bool showCover;
  final bool current;
  final bool playing;
  final double size;

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;

    if (!showCover && index != null && !current) {
      return SizedBox(
        width: size * 0.62,
        child: Text(
          '${index! + 1}',
          textAlign: TextAlign.center,
          style: context.t.bodySmall?.copyWith(
            color: c.textTertiary,
            fontFeatures: kTabularFigures,
          ),
        ),
      );
    }

    return SizedBox(
      width: size,
      height: size,
      child: Stack(
        fit: StackFit.expand,
        children: <Widget>[
          TrackCover(
            path: track.path,
            title: track.title,
            size: size,
            radius: size * 0.22,
            showBorder: false,
          ),
          if (current)
            DecoratedBox(
              decoration: BoxDecoration(
                color: Colors.black.withValues(alpha: 0.42),
                borderRadius: BorderRadius.circular(size * 0.22),
              ),
              child: Center(
                child: NowPlayingBars(
                  playing: playing,
                  color: Colors.white,
                  size: size * 0.42,
                ),
              ),
            ),
        ],
      ),
    );
  }
}

/// 首帧淡入 + 轻微上移。给区块用，不给列表的每一行用 ——
/// 一千行的逐行入场会让滚动看起来像在抽搐。
class Reveal extends StatelessWidget {
  const Reveal({
    super.key,
    required this.child,
    this.delay = Duration.zero,
    this.duration = Motion.slow,
    this.offset = 14,
  });

  final Widget child;
  final Duration delay;
  final Duration duration;
  final double offset;

  @override
  Widget build(BuildContext context) {
    return TweenAnimationBuilder<double>(
      tween: Tween<double>(begin: 0, end: 1),
      // TweenAnimationBuilder 不能延迟开始，用更长的时长 + 前段 Interval 模拟延迟。
      duration: duration + delay,
      curve: Interval(
        delay.inMilliseconds / (duration + delay).inMilliseconds,
        1,
        curve: Motion.decelerate,
      ),
      builder: (BuildContext context, double t, Widget? child) {
        return Opacity(
          opacity: t,
          child: Transform.translate(
            offset: Offset(0, offset * (1 - t)),
            child: child,
          ),
        );
      },
      child: child,
    );
  }
}
