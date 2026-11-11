import 'dart:async' show unawaited;
import 'dart:ui' show lerpDouble;

import 'package:audio_service/audio_service.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/design/tokens.dart';
import '../../core/widgets/art_backdrop.dart';
import '../../core/widgets/cover.dart';
import '../../core/widgets/empty_state.dart';
import '../../core/widgets/pressable.dart';
import '../../data/art/cover_repository.dart';
import '../../data/db/app_database.dart';
import '../../data/player/playback_service.dart';
import '../../data/providers.dart';
import '../library/track_actions.dart';
import 'audio_effects.dart';
import 'cover_panel.dart';
import 'lyrics_panel.dart';
import 'player_controller.dart';

/// 播放页。
///
/// 两面：**封面** 与 **歌词**，左右滑动切换；
/// 封面这一面上下滑动换歌（跟手位移、松手回弹或翻页）。
///
/// 为什么用「手写的纵向滑动」而不是再套一层纵向 PageView：
/// 两个方向嵌套的 PageView 在真机上会互相抢手势，而且换歌时要把两个
/// PageController 的页码同步起来，任何一处漏同步都会出现「歌换了、页没换」。
/// 这里只让 PageView 管横向，纵向用一个纯函数 `_offsetFor(t)` 算位移，
/// 中间没有第二套状态，行为可预测。
class PlayerPage extends ConsumerStatefulWidget {
  const PlayerPage({super.key});

  @override
  ConsumerState<PlayerPage> createState() => _PlayerPageState();
}

class _PlayerPageState extends ConsumerState<PlayerPage>
    with TickerProviderStateMixin {
  final PageController _pages = PageController();
  int _page = 0;

  late final AnimationController _swipe = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 340),
  );

  /// 一次滑动动画的起点位移。
  double _from = 0;

  /// 0 表示回弹，-1 / 1 表示「滑上去换下一首 / 滑下来换上一首」。
  int _swapDir = 0;
  bool _swapped = false;

  double _dragY = 0;
  bool get _animating => _swipe.isAnimating;

  /// 顶栏下拉收起：跟手位移 + 松手回弹，和系统预测式返回并存。
  /// 手势只挂在顶栏区域，不与封面区的「上下滑换歌」抢手势。
  double _dismissY = 0;
  double _dismissFrom = 0;

  /// 一旦决定 pop，内部跟手 transform 立刻撤掉，把整页交给路由转场。
  /// 否则「下拉的位移」和「路由 reverse 的位移」会叠在同一个封面上，
  /// 看起来就是一帧快一帧慢的抽搐。
  bool _popping = false;
  late final AnimationController _dismiss = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 220),
  );

  @override
  void initState() {
    super.initState();
    _swipe.addListener(_onSwipeTick);
    _dismiss.addListener(() {
      final double t = Motion.decelerate.transform(_dismiss.value);
      setState(() => _dismissY = _dismissFrom * (1 - t));
    });
  }

  @override
  void dispose() {
    _swipe.removeListener(_onSwipeTick);
    _swipe.dispose();
    _dismiss.dispose();
    _pages.dispose();
    super.dispose();
  }

  void _onDismissUpdate(DragUpdateDetails details) {
    if (_dismiss.isAnimating) _dismiss.stop();
    setState(
        () => _dismissY = (_dismissY + details.delta.dy).clamp(0.0, 900.0));
  }

  void _onDismissEnd(DragEndDetails details) {
    final double h = MediaQuery.sizeOf(context).height;
    if (_dismissY > h * 0.14 || (details.primaryVelocity ?? 0) > 650) {
      unawaited(_finishDismiss());
      return;
    }
    _dismissFrom = _dismissY;
    _dismiss.forward(from: 0);
  }

  Future<void> _finishDismiss() async {
    if (_dismiss.isAnimating) _dismiss.stop();
    setState(() {
      _popping = true;
      _dismissY = 0;
      _dismissFrom = 0;
    });
    final bool popped = await Navigator.of(context).maybePop();
    // 被拦截（一般不会）时恢复跟手能力，别把页面卡在「已收起」状态。
    if (!popped && mounted) setState(() => _popping = false);
  }

  double _screenHeight() => MediaQuery.sizeOf(context).height;

  /// 位移关于进度 t 的纯函数。分两段：前 45% 把当前卡片推出，
  /// 后 55% 把新卡片从另一侧拉回来。中点是换歌的瞬间。
  double _offsetFor(double t) {
    final double h = _screenHeight();
    if (_swapDir == 0) return lerpDouble(_from, 0, t) ?? 0;
    const double split = 0.45;
    if (t <= split) {
      return lerpDouble(_from, _swapDir * h, t / split) ?? 0;
    }
    return lerpDouble(-_swapDir * h, 0, (t - split) / (1 - split)) ?? 0;
  }

  void _onSwipeTick() {
    final double t = _swipe.value;
    if (_swapDir != 0 && !_swapped && t >= 0.45) {
      _swapped = true;
      final PlayerController controller = ref.read(playerControllerProvider);
      if (_swapDir < 0) {
        controller.next();
      } else {
        controller.previous();
      }
    }
    setState(() => _dragY = _offsetFor(t));
  }

  void _settle({int dir = 0}) {
    _from = _dragY;
    _swapDir = dir;
    _swapped = false;
    _swipe.duration = Duration(milliseconds: dir == 0 ? 220 : 340);
    _swipe.forward(from: 0);
  }

  void _onDragUpdate(DragUpdateDetails details) {
    if (_animating) return;
    setState(() => _dragY += details.delta.dy);
  }

  void _onDragEnd(DragEndDetails details) {
    if (_animating) return;
    final double h = _screenHeight();
    final double velocity = details.primaryVelocity ?? 0;
    final bool hasNext = _hasAdjacent(forward: true);
    final bool hasPrev = _hasAdjacent(forward: false);

    if ((_dragY < -h * 0.14 || velocity < -720) && hasNext) {
      _settle(dir: -1);
    } else if ((_dragY > h * 0.14 || velocity > 720) && hasPrev) {
      _settle(dir: 1);
    } else {
      _settle();
    }
  }

  bool _hasAdjacent({required bool forward}) {
    final List<MediaItem> queue =
        ref.read(playbackQueueProvider).valueOrNull ?? const <MediaItem>[];
    final MediaItem? item = ref.read(currentItemProvider).valueOrNull;
    if (item == null || queue.length < 2) return false;
    final int index = queue.indexWhere((MediaItem e) => e.id == item.id);
    if (index < 0) return false;
    return forward ? index < queue.length - 1 : index > 0;
  }

  @override
  Widget build(BuildContext context) {
    final MediaItem? item = ref.watch(currentItemProvider).valueOrNull;
    final AppColors c = context.c;
    final CoverInfo? cover =
        item == null ? null : ref.watch(coverProvider(item.id)).valueOrNull;

    // 播放失败（文件被删 / 损坏）不弹整屏错误，只提示一次，队列继续。
    ref.listen<AsyncValue<PlaybackProblem>>(playbackProblemsProvider,
        (AsyncValue<PlaybackProblem>? prev, AsyncValue<PlaybackProblem> next) {
      final PlaybackProblem? problem = next.valueOrNull;
      if (problem == null) return;
      if (!context.mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text(problem.message)),
      );
    });

    if (item == null) {
      return Scaffold(
        appBar: AppBar(),
        body: const EmptyState(
          icon: Icons.play_circle_outline,
          title: '还没有在播放',
          message: '在音乐库里点一首歌，这里就会开始工作。',
        ),
      );
    }

    // 下拉收起时，背景（ArtBackdrop）与前景（封面 + 控件）挂在同一个
    // transform 节点上。之前只包了 Column，背景钉在原地，于是返回时
    // 「封面走了、背景没走」；现在两者共享位移 / 缩放 / 淡出，
    // 与系统预测式返回的整页缩放是同一种手感。
    final double screenH = MediaQuery.sizeOf(context).height;
    final double t = (_dismissY / (screenH * 0.42)).clamp(0.0, 1.0);
    final Widget stage = ArtBackdrop(
      imagePath: cover?.bytesPath,
      accent: cover?.accent,
      child: SafeArea(
        child: Column(
          children: <Widget>[
            GestureDetector(
              behavior: HitTestBehavior.translucent,
              onVerticalDragUpdate: _onDismissUpdate,
              onVerticalDragEnd: _onDismissEnd,
              onVerticalDragCancel: () {
                _dismissFrom = _dismissY;
                _dismiss.forward(from: 0);
              },
              child: _TopBar(item: item),
            ),
            _PageDots(
              page: _page,
              onChanged: (int value) => _pages.animateToPage(
                value,
                duration: Motion.normal,
                curve: Motion.emphasized,
              ),
            ),
            Expanded(
              child: PageView(
                controller: _pages,
                onPageChanged: (int value) =>
                    setState(() => _page = value),
                children: <Widget>[
                  GestureDetector(
                    behavior: HitTestBehavior.opaque,
                    onVerticalDragUpdate: _onDragUpdate,
                    onVerticalDragEnd: _onDragEnd,
                    child: LayoutBuilder(
                      builder: (BuildContext context,
                          BoxConstraints constraints) {
                        // 封面留出上下控件的位置，宽屏上也不超过 340。
                        final double side =
                            constraints.maxWidth - Insets.page * 2;
                        // 封面尽量大：它是这一屏的视觉核心。
                        // 但小屏（360×640）只按宽度算会把下面的控件挤出屏幕，
                        // 所以再按可用高度收一次；宽屏上这个上限不会生效。
                        final double widthCap = side < 360 ? side : 360;
                        final double heightCap = constraints.maxHeight * 0.55;
                        final double coverSize =
                            widthCap < heightCap ? widthCap : heightCap;
                        return CoverPanel(
                          item: item,
                          coverSize: coverSize,
                          dragOffset: _dragY,
                        );
                      },
                    ),
                  ),
                  LyricsPanel(path: item.id, active: _page == 1),
                ],
              ),
            ),
            _BottomBar(
              item: item,
              onShowLyrics: () => _pages.animateToPage(
                1,
                duration: Motion.normal,
                curve: Motion.emphasized,
              ),
            ),
          ],
        ),
      ),
    );

    // 决定 pop 之后，内部 transform 立即撤掉，整页只由路由转场驱动。
    if (_popping) {
      return Scaffold(backgroundColor: c.bg, body: stage);
    }

    return Scaffold(
      backgroundColor: c.bg,
      body: Transform.translate(
        offset: Offset(0, _dismissY),
        child: Transform.scale(
          scale: 1 - t * 0.055,
          alignment: Alignment.center,
          child: Opacity(
            opacity: 1 - t * 0.32,
            child: stage,
          ),
        ),
      ),
    );
  }
}

class _TopBar extends ConsumerWidget {
  const _TopBar({required this.item});

  final MediaItem item;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final AppColors c = context.c;
    final TrackRow? row = ref.watch(trackRowProvider(item.id)).valueOrNull;

    return SizedBox(
      height: 52,
      child: Row(
        children: <Widget>[
          const SizedBox(width: 6),
          SoftIconButton(
            icon: Icons.keyboard_arrow_down_rounded,
            iconSize: 26,
            tooltip: '收起',
            onTap: () => Navigator.of(context).maybePop(),
          ),
          Expanded(
            child: Column(
              mainAxisAlignment: MainAxisAlignment.center,
              children: <Widget>[
                Text(
                  '正在播放',
                  style: context.t.labelSmall?.copyWith(
                    color: c.textTertiary,
                    letterSpacing: 1.4,
                  ),
                ),
                const SizedBox(height: 2),
                Text(
                  item.album ?? '本地音乐',
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: context.t.bodySmall?.copyWith(color: c.textSecondary),
                ),
              ],
            ),
          ),
          if (row == null)
            const SizedBox(width: 50)
          else
            SoftIconButton(
              icon: Icons.more_horiz,
              tooltip: '歌曲操作',
              onTap: () => showTrackActions(context, ref, row),
            ),
          SoftIconButton(
            icon: Icons.tune_rounded,
            tooltip: '音效与均衡器',
            color: c.textTertiary,
            onTap: () => showAudioEffectsSheet(context),
          ),
          const SizedBox(width: 6),
        ],
      ),
    );
  }
}

/// 两面切换的指示器。左右各一条短横线，选中的那条变长并染成强调色。
class _PageDots extends StatelessWidget {
  const _PageDots({required this.page, required this.onChanged});

  final int page;
  final ValueChanged<int> onChanged;

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    return SizedBox(
      height: 22,
      child: Row(
        mainAxisAlignment: MainAxisAlignment.center,
        children: <Widget>[
          for (int i = 0; i < 2; i++)
            Pressable(
              onTap: () => onChanged(i),
              child: Padding(
                padding: const EdgeInsets.symmetric(horizontal: 4, vertical: 8),
                child: AnimatedContainer(
                  duration: Motion.normal,
                  curve: Motion.spring,
                  width: page == i ? 20 : 7,
                  height: 4,
                  decoration: BoxDecoration(
                    color: page == i ? c.accent : c.hairlineStrong,
                    borderRadius: BorderRadius.circular(2),
                  ),
                ),
              ),
            ),
        ],
      ),
    );
  }
}

class _BottomBar extends ConsumerWidget {
  const _BottomBar({required this.item, required this.onShowLyrics});

  final MediaItem item;
  final VoidCallback onShowLyrics;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final AppColors c = context.c;
    final bool favorite =
        (ref.watch(favoriteTracksProvider).valueOrNull ?? const <String>{})
            .contains(item.id);
    final double speed = ref.watch(speedProvider).valueOrNull ?? 1.0;
    final Duration? sleep = ref.watch(sleepCountdownProvider).valueOrNull;

    return Padding(
      padding: const EdgeInsets.fromLTRB(Insets.page, 4, Insets.page, 10),
      child: Row(
        mainAxisAlignment: MainAxisAlignment.spaceBetween,
        children: <Widget>[
          _HeartButton(favorite: favorite, path: item.id),
          Pressable(
            onTap: () => _showQueue(context, ref),
            child: Container(
              padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 8),
              decoration: BoxDecoration(
                color: c.surface,
                borderRadius: BorderRadius.circular(Radii.pill),
                border: Border.all(color: c.hairline),
              ),
              child: Row(
                children: <Widget>[
                  Icon(Icons.queue_music_rounded,
                      size: 16, color: c.textSecondary),
                  const SizedBox(width: 6),
                  Text(
                    '播放队列',
                    style: context.t.labelLarge?.copyWith(
                      color: c.textSecondary,
                      fontSize: 12,
                    ),
                  ),
                ],
              ),
            ),
          ),
          Row(
            mainAxisSize: MainAxisSize.min,
            children: <Widget>[
              _SpeedButton(speed: speed),
              const SizedBox(width: 4),
              _SleepButton(sleepLeft: sleep),
              const SizedBox(width: 4),
              SoftIconButton(
                icon: Icons.lyrics_outlined,
                tooltip: '看歌词',
                onTap: onShowLyrics,
                color: c.textTertiary,
              ),
            ],
          ),
        ],
      ),
    );
  }

  void _showQueue(BuildContext context, WidgetRef ref) {
    showModalBottomSheet<void>(
      context: context,
      isScrollControlled: true,
      builder: (BuildContext ctx) => const _QueueSheet(),
    );
  }
}

class _HeartButton extends ConsumerWidget {
  const _HeartButton({required this.favorite, required this.path});

  final bool favorite;
  final String path;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final AppColors c = context.c;
    return Pressable(
      onTap: () =>
          ref.read(playerControllerProvider).toggleFavorite(path, favorite),
      child: AnimatedScale(
        scale: favorite ? 1.08 : 1,
        duration: Motion.normal,
        curve: Motion.spring,
        child: Container(
          width: 44,
          height: 44,
          decoration: BoxDecoration(
            shape: BoxShape.circle,
            color: favorite ? c.danger.withValues(alpha: 0.14) : c.surface,
            border: Border.all(
              color: favorite ? Colors.transparent : c.hairline,
            ),
          ),
          alignment: Alignment.center,
          child: AnimatedSwitcher(
            duration: Motion.quick,
            transitionBuilder: (Widget child, Animation<double> animation) =>
                ScaleTransition(scale: animation, child: child),
            child: Icon(
              favorite ? Icons.favorite_rounded : Icons.favorite_border_rounded,
              key: ValueKey<bool>(favorite),
              size: 20,
              color: favorite ? c.danger : c.textSecondary,
            ),
          ),
        ),
      ),
    );
  }
}

/// 播放队列。点任意一首直接跳过去，正在播的那首高亮。
class _QueueSheet extends ConsumerWidget {
  const _QueueSheet();

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final AppColors c = context.c;
    final List<MediaItem> queue =
        ref.watch(playbackQueueProvider).valueOrNull ?? const <MediaItem>[];
    final MediaItem? current = ref.watch(currentItemProvider).valueOrNull;

    return DraggableScrollableSheet(
      expand: false,
      initialChildSize: 0.62,
      maxChildSize: 0.92,
      minChildSize: 0.35,
      builder: (BuildContext ctx, ScrollController controller) {
        return Column(
          children: <Widget>[
            Padding(
              padding:
                  const EdgeInsets.fromLTRB(Insets.page, 0, Insets.page, 8),
              child: Row(
                children: <Widget>[
                  Text('播放队列', style: context.t.titleLarge),
                  const SizedBox(width: 8),
                  Text(
                    '${queue.length} 首',
                    style: context.t.bodySmall?.copyWith(color: c.textTertiary),
                  ),
                ],
              ),
            ),
            Expanded(
              child: queue.isEmpty
                  ? const EmptyState(
                      icon: Icons.queue_music_rounded,
                      title: '队列是空的',
                      message: '从音乐库点一首歌就会建立队列。',
                      compact: true,
                    )
                  : ListView.builder(
                      controller: controller,
                      itemCount: queue.length,
                      itemBuilder: (BuildContext context, int index) {
                        final MediaItem entry = queue[index];
                        final bool active = entry.id == current?.id;
                        return Padding(
                          padding: const EdgeInsets.symmetric(
                            horizontal: 12,
                            vertical: 1,
                          ),
                          child: Pressable(
                            onTap: () async {
                              await ref
                                  .read(playerControllerProvider)
                                  .jumpTo(index);
                              if (context.mounted) Navigator.of(context).pop();
                            },
                            child: Container(
                              padding: const EdgeInsets.symmetric(
                                horizontal: 8,
                                vertical: 8,
                              ),
                              decoration: BoxDecoration(
                                color:
                                    active ? c.accentSoft : Colors.transparent,
                                borderRadius: BorderRadius.circular(Radii.sm),
                              ),
                              child: Row(
                                children: <Widget>[
                                  TrackCover(
                                    path: entry.id,
                                    title: entry.title,
                                    size: 40,
                                    radius: 8,
                                    showBorder: false,
                                  ),
                                  const SizedBox(width: 12),
                                  Expanded(
                                    child: Column(
                                      crossAxisAlignment:
                                          CrossAxisAlignment.start,
                                      children: <Widget>[
                                        Text(
                                          entry.title,
                                          maxLines: 1,
                                          overflow: TextOverflow.ellipsis,
                                          style: context.t.titleSmall?.copyWith(
                                            color: active ? c.accent : c.text,
                                          ),
                                        ),
                                        const SizedBox(height: 2),
                                        Text(
                                          entry.artist ?? '',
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
                                  if (active)
                                    Icon(
                                      Icons.graphic_eq_rounded,
                                      size: 18,
                                      color: c.accent,
                                    ),
                                  Pressable(
                                    onTap: () => ref
                                        .read(playerControllerProvider)
                                        .removeQueueAt(index),
                                    child: Padding(
                                      padding: const EdgeInsets.all(6),
                                      child: Icon(
                                        Icons.close_rounded,
                                        size: 16,
                                        color: c.textTertiary,
                                      ),
                                    ),
                                  ),
                                ],
                              ),
                            ),
                          ),
                        );
                      },
                    ),
            ),
            SizedBox(height: MediaQuery.paddingOf(context).bottom + 8),
          ],
        );
      },
    );
  }
}

/// 速度按钮。点一下弹底栏，常用 5 档 + 1.0 默认。
class _SpeedButton extends ConsumerWidget {
  const _SpeedButton({required this.speed});

  final double speed;

  static const List<double> _options = <double>[0.5, 0.75, 1.0, 1.25, 1.5, 2.0];

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final AppColors c = context.c;
    final bool altered = (speed - 1.0).abs() > 0.01;
    return Pressable(
      onTap: () => _showSheet(context, ref),
      child: Container(
        padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 8),
        decoration: BoxDecoration(
          color: altered ? c.accentSoft : c.surface,
          borderRadius: BorderRadius.circular(Radii.pill),
          border: Border.all(
            color: altered ? Colors.transparent : c.hairline,
          ),
        ),
        child: Row(
          mainAxisSize: MainAxisSize.min,
          children: <Widget>[
            Icon(
              Icons.speed_rounded,
              size: 14,
              color: altered ? c.accent : c.textSecondary,
            ),
            const SizedBox(width: 4),
            Text(
              '${speed.toStringAsFixed(2).replaceAll(RegExp(r'\.?0+$'), '')}x',
              style: context.t.labelLarge?.copyWith(
                color: altered ? c.accent : c.textSecondary,
                fontSize: 11.5,
                fontWeight: FontWeight.w600,
                fontFeatures: kTabularFigures,
              ),
            ),
          ],
        ),
      ),
    );
  }

  void _showSheet(BuildContext context, WidgetRef ref) {
    showModalBottomSheet<void>(
      context: context,
      builder: (BuildContext ctx) {
        final AppColors c = ctx.c;
        return SafeArea(
          child: Column(
            mainAxisSize: MainAxisSize.min,
            children: <Widget>[
              Padding(
                padding:
                    const EdgeInsets.fromLTRB(Insets.page, 12, Insets.page, 8),
                child: Row(
                  children: <Widget>[
                    Text('播放速度', style: ctx.t.titleMedium),
                    const Spacer(),
                    Text(
                      '${speed.toStringAsFixed(2).replaceAll(RegExp(r'\.?0+$'), '')}x',
                      style: ctx.t.bodySmall?.copyWith(color: c.textTertiary),
                    ),
                  ],
                ),
              ),
              Divider(color: c.hairline, height: 1),
              for (final double v in _options)
                ListTile(
                  leading: Icon(
                    (v - speed).abs() < 0.01
                        ? Icons.radio_button_checked
                        : Icons.radio_button_unchecked,
                    size: 18,
                    color: (v - speed).abs() < 0.01 ? c.accent : c.textTertiary,
                  ),
                  title: Text(
                      '${v.toStringAsFixed(2).replaceAll(RegExp(r'\.?0+$'), '')}x'),
                  onTap: () {
                    ref.read(playerControllerProvider).setSpeed(v);
                    Navigator.of(ctx).pop();
                  },
                  visualDensity: VisualDensity.compact,
                ),
              const SizedBox(height: 8),
            ],
          ),
        );
      },
    );
  }
}

/// 睡眠定时按钮。点一下选时长，再点取消。
class _SleepButton extends ConsumerWidget {
  const _SleepButton({required this.sleepLeft});

  final Duration? sleepLeft;

  static const List<(int, String)> _presets = <(int, String)>[
    (15, '15 分钟'),
    (30, '30 分钟'),
    (45, '45 分钟'),
    (60, '1 小时'),
    (90, '1.5 小时'),
  ];

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final AppColors c = context.c;
    final bool active = sleepLeft != null;
    final String label = active
        ? '${sleepLeft!.inMinutes.remainder(60).toString().padLeft(2, '0')}'
            ':${sleepLeft!.inSeconds.remainder(60).toString().padLeft(2, '0')}'
        : '';

    return Pressable(
      onTap: () => _showSheet(context, ref),
      child: Container(
        padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 8),
        decoration: BoxDecoration(
          color: active ? c.accentSoft : c.surface,
          borderRadius: BorderRadius.circular(Radii.pill),
          border: Border.all(
            color: active ? Colors.transparent : c.hairline,
          ),
        ),
        child: Row(
          mainAxisSize: MainAxisSize.min,
          children: <Widget>[
            Icon(
              Icons.nights_stay_rounded,
              size: 14,
              color: active ? c.accent : c.textSecondary,
            ),
            const SizedBox(width: 4),
            Text(
              active ? label : '定时',
              style: context.t.labelLarge?.copyWith(
                color: active ? c.accent : c.textSecondary,
                fontSize: 11.5,
                fontWeight: FontWeight.w600,
                fontFeatures: kTabularFigures,
              ),
            ),
          ],
        ),
      ),
    );
  }

  void _showSheet(BuildContext context, WidgetRef ref) {
    final PlayerController controller = ref.read(playerControllerProvider);
    showModalBottomSheet<void>(
      context: context,
      builder: (BuildContext ctx) {
        final AppColors c = ctx.c;
        return SafeArea(
          child: Column(
            mainAxisSize: MainAxisSize.min,
            children: <Widget>[
              Padding(
                padding:
                    const EdgeInsets.fromLTRB(Insets.page, 12, Insets.page, 8),
                child: Text('睡眠定时', style: ctx.t.titleMedium),
              ),
              Divider(color: c.hairline, height: 1),
              for (final (int minutes, String label) in _presets)
                ListTile(
                  leading: Icon(
                    Icons.timer_outlined,
                    size: 18,
                    color: c.textSecondary,
                  ),
                  title: Text(label),
                  onTap: () {
                    controller.startSleepTimer(Duration(minutes: minutes));
                    Navigator.of(ctx).pop();
                  },
                  visualDensity: VisualDensity.compact,
                ),
              Divider(color: c.hairline, height: 1),
              ListTile(
                leading: Icon(
                  Icons.cancel_outlined,
                  size: 18,
                  color: c.danger,
                ),
                title: Text('取消定时',
                    style: ctx.t.bodyLarge?.copyWith(color: c.danger)),
                onTap: () {
                  controller.cancelSleepTimer();
                  Navigator.of(ctx).pop();
                },
                visualDensity: VisualDensity.compact,
              ),
              const SizedBox(height: 8),
            ],
          ),
        );
      },
    );
  }
}
