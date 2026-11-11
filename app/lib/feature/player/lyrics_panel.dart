import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/design/tokens.dart';
import '../../core/widgets/empty_state.dart';
import '../../core/widgets/pressable.dart';
import '../../data/lyrics/lrc.dart';
import '../../data/providers.dart';
import 'player_controller.dart';

/// 播放页的「歌词」那一面。
///
/// 逐行高亮 + 自动居中滚动。滚动用固定行高的累计偏移算，不用
/// `ScrollablePositionedList`（多一个依赖）也不用 `jumpTo` 估算 ——
/// 行高固定（带翻译的行算两行），偏移就是精确的。
class LyricsPanel extends ConsumerStatefulWidget {
  const LyricsPanel({super.key, required this.path, required this.active});

  final String path;

  /// 当前是否停留在歌词页。不在的时候不自动滚动，省掉看不见的动画。
  final bool active;

  @override
  ConsumerState<LyricsPanel> createState() => _LyricsPanelState();
}

class _LyricsPanelState extends ConsumerState<LyricsPanel> {
  final ScrollController _controller = ScrollController();
  int _activeIndex = -1;
  String _loadedFor = '';

  static const double _lineHeight = 46;
  static const double _translatedHeight = 70;

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  double _heightOf(LyricLine line) =>
      line.translation == null ? _lineHeight : _translatedHeight;

  void _scrollTo(Lyrics lyrics, int index) {
    if (!_controller.hasClients || index < 0) return;
    final double viewport = _controller.position.viewportDimension;
    double y = viewport / 2;
    for (int i = 0; i < index && i < lyrics.lines.length; i++) {
      y += _heightOf(lyrics.lines[i]);
    }
    y += _heightOf(lyrics.lines[index]) / 2 - viewport / 2;
    final double target =
        y.clamp(0.0, _controller.position.maxScrollExtent).toDouble();
    _controller.animateTo(
      target,
      duration: const Duration(milliseconds: 420),
      curve: Motion.emphasized,
    );
  }

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    final Lyrics? lyrics = ref.watch(lyricsProvider(widget.path)).valueOrNull;
    final Duration position =
        ref.watch(playbackPositionProvider).valueOrNull ?? Duration.zero;
    final bool playing = ref.watch(playingProvider).valueOrNull ?? false;

    if (_loadedFor != widget.path) {
      _loadedFor = widget.path;
      _activeIndex = -1;
      // 换歌时把滚动位置归位，否则会带着上一首的偏移开始。
      WidgetsBinding.instance.addPostFrameCallback((_) {
        if (_controller.hasClients) _controller.jumpTo(0);
      });
    }

    if (lyrics == null) {
      return const EmptyState(
        icon: Icons.lyrics_outlined,
        title: '暂无歌词',
        message: '把同名 .lrc 文件放在歌曲旁边，或者给音频写入内嵌歌词，这里就会显示。',
        compact: true,
      );
    }

    if (!lyrics.synced) {
      return _PlainLyrics(lines: lyrics.lines);
    }

    final int index = lyrics.indexAt(position);
    if (index != _activeIndex) {
      _activeIndex = index;
      // 只有停留在这一页、且正在播放时才跟着滚，避免用户手动翻看时被拽走。
      if (widget.active && playing && index >= 0) {
        WidgetsBinding.instance.addPostFrameCallback((_) {
          _scrollTo(lyrics, index);
        });
      }
    }

    return ListView.builder(
      controller: _controller,
      padding: EdgeInsets.zero,
      physics: const BouncingScrollPhysics(),
      itemCount: lyrics.lines.length + 2,
      itemBuilder: (BuildContext context, int rawIndex) {
        // 首尾各塞一个半屏空白，让第一行/最后一行也能滚到正中间。
        if (rawIndex == 0 || rawIndex == lyrics.lines.length + 1) {
          return LayoutBuilder(
            builder: (BuildContext ctx, BoxConstraints constraints) {
              return SizedBox(height: MediaQuery.sizeOf(ctx).height * 0.32);
            },
          );
        }
        final int i = rawIndex - 1;
        final LyricLine line = lyrics.lines[i];
        final bool active = i == index;

        return Pressable(
          onTap: () => ref.read(playerControllerProvider).seek(line.time),
          haptic: false,
          child: AnimatedContainer(
            duration: Motion.normal,
            curve: Motion.standard,
            height: _heightOf(line),
            // 高亮行不再只是「字变粗」：给它一个气泡（左下收尾角）+
            // 左侧 2px 引用竖条，和 SnackBar / 提示横幅是同一套语法。
            margin: const EdgeInsets.symmetric(horizontal: 10),
            padding: const EdgeInsets.symmetric(horizontal: Insets.page - 10),
            alignment: Alignment.centerLeft,
            decoration: BoxDecoration(
              color: c.accent.withValues(alpha: active ? 0.08 : 0),
              borderRadius: Radii.bubbleIncoming,
              border: Border(
                left: BorderSide(
                  color: active ? c.accent : Colors.transparent,
                  width: 2,
                ),
              ),
            ),
            child: AnimatedDefaultTextStyle(
              duration: Motion.normal,
              curve: Motion.standard,
              style: (active
                      ? context.t.titleLarge?.copyWith(
                          fontSize: 19,
                          height: 1.25,
                          color: c.text,
                          fontWeight: FontWeight.w700,
                        )
                      : context.t.titleMedium?.copyWith(
                          fontSize: 16,
                          height: 1.3,
                          color: c.textTertiary,
                          fontWeight: FontWeight.w500,
                        )) ??
                  const TextStyle(),
              child: Column(
                mainAxisAlignment: MainAxisAlignment.center,
                crossAxisAlignment: CrossAxisAlignment.start,
                children: <Widget>[
                  Text(line.text, maxLines: 2, overflow: TextOverflow.ellipsis),
                  if (line.translation != null) ...<Widget>[
                    const SizedBox(height: 3),
                    Text(
                      line.translation!,
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: context.t.bodySmall?.copyWith(
                        color: active ? c.textSecondary : c.textTertiary,
                        fontSize: 12.5,
                      ),
                    ),
                  ],
                ],
              ),
            ),
          ),
        );
      },
    );
  }
}

/// 纯文本歌词：没有时间轴就老老实实排成一列，不做假高亮。
class _PlainLyrics extends StatelessWidget {
  const _PlainLyrics({required this.lines});

  final List<LyricLine> lines;

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    return ListView(
      padding: const EdgeInsets.fromLTRB(Insets.page, 60, Insets.page, 60),
      physics: const BouncingScrollPhysics(),
      children: <Widget>[
        for (final LyricLine line in lines)
          Padding(
            padding: const EdgeInsets.only(bottom: 12),
            child: Text(
              line.text,
              style: context.t.bodyLarge?.copyWith(
                color: line.text.trim().isEmpty
                    ? Colors.transparent
                    : c.textSecondary,
                height: 1.6,
              ),
            ),
          ),
      ],
    );
  }
}
