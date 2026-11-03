import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../core/design/tokens.dart';
import '../../core/widgets/empty_state.dart';
import '../../core/widgets/pressable.dart';
import '../../core/widgets/shimmer.dart';
import '../../core/widgets/track_tile.dart';
import '../../data/db/app_database.dart';
import '../player/mini_player.dart';
import '../player/player_controller.dart';
import 'library_controller.dart';
import 'track_actions.dart';

/// 全部歌曲：检索效率优先的紧凑列表。
///
/// 首页负责「随便听点什么」，这一页负责「找到那一首」。
/// 所以排序、筛选、搜索都放在最上层，不做任何装饰性留白。
class SongsPage extends ConsumerWidget {
  const SongsPage({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final AsyncValue<List<TrackRow>> async = ref.watch(libraryTracksProvider);
    final List<TrackRow> tracks = async.valueOrNull ?? const <TrackRow>[];
    final LibraryFilter filter = ref.watch(libraryFilterProvider);
    final TrackSort sort = ref.watch(librarySortProvider);
    final String? currentPath = ref.watch(currentItemProvider).valueOrNull?.id;
    final bool playing = ref.watch(playingProvider).valueOrNull ?? false;

    return Scaffold(
      appBar: AppBar(
        title: const Text('全部歌曲'),
        actions: <Widget>[
          SoftIconButton(
            icon: Icons.search,
            tooltip: '搜索',
            onTap: () => context.push('/search'),
          ),
          const SizedBox(width: 4),
          PopupMenuButton<TrackSort>(
            icon: Icon(Icons.sort, color: context.c.textSecondary),
            tooltip: '排序',
            initialValue: sort,
            onSelected: (TrackSort value) =>
                ref.read(librarySortProvider.notifier).state = value,
            itemBuilder: (BuildContext ctx) => <PopupMenuEntry<TrackSort>>[
              for (final TrackSort value in TrackSort.values)
                PopupMenuItem<TrackSort>(
                  value: value,
                  child: Row(
                    children: <Widget>[
                      Icon(
                        value == sort
                            ? Icons.radio_button_checked
                            : Icons.radio_button_unchecked,
                        size: 16,
                        color: value == sort
                            ? context.c.accent
                            : context.c.textTertiary,
                      ),
                      const SizedBox(width: 10),
                      Text(value.label),
                    ],
                  ),
                ),
            ],
          ),
          const SizedBox(width: 8),
        ],
      ),
      body: Column(
        children: <Widget>[
          const _FilterRow(),
          Expanded(
            child: async.isLoading && async.valueOrNull == null
                ? const Padding(
                    padding: EdgeInsets.only(top: 8),
                    child: ListSkeleton(),
                  )
                : tracks.isEmpty
                    ? _emptyState(context, ref, filter)
                    : ListView.builder(
                        padding: const EdgeInsets.only(top: 4, bottom: 24),
                        itemCount: tracks.length,
                        itemBuilder: (BuildContext ctx, int index) {
                          final TrackRow track = tracks[index];
                          return TrackTile(
                            track: track,
                            current: track.path == currentPath,
                            playing: playing,
                            onTap: () => ref
                                .read(playerControllerProvider)
                                .playTracks(tracks, index),
                            onLongPress: () =>
                                showTrackActions(context, ref, track),
                            onMore: () => showTrackActions(context, ref, track),
                          );
                        },
                      ),
          ),
        ],
      ),
      bottomNavigationBar: const MiniPlayer(),
    );
  }

  Widget _emptyState(BuildContext context, WidgetRef ref, LibraryFilter filter) {
    if (filter == LibraryFilter.favorites) {
      return const EmptyState(
        icon: Icons.favorite_border,
        title: '还没有收藏',
        message: '长按任意一首歌，点「收藏」就会出现在这里。',
      );
    }
    if (filter == LibraryFilter.recent) {
      return const EmptyState(
        icon: Icons.history,
        title: '还没有播放记录',
        message: '播放一首歌之后，这里会按最后播放时间倒序排列。',
      );
    }
    return EmptyState(
      icon: Icons.library_music_outlined,
      title: '曲库是空的',
      message: '回到音乐库添加一个目录，或者下拉重新扫描。',
      actionLabel: '重新扫描',
      onAction: () => ref.read(importControllerProvider.notifier).rescanAll(),
    );
  }
}

class _FilterRow extends ConsumerWidget {
  const _FilterRow();

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final LibraryFilter current = ref.watch(libraryFilterProvider);
    return SizedBox(
      height: 44,
      child: ListView(
        scrollDirection: Axis.horizontal,
        padding: const EdgeInsets.symmetric(horizontal: Insets.page),
        children: <Widget>[
          for (final LibraryFilter value in LibraryFilter.values)
            Padding(
              padding: const EdgeInsets.only(right: 8),
              child: _FilterPill(
                label: value.label,
                selected: value == current,
                onTap: () =>
                    ref.read(libraryFilterProvider.notifier).state = value,
              ),
            ),
        ],
      ),
    );
  }
}

class _FilterPill extends StatelessWidget {
  const _FilterPill({
    required this.label,
    required this.selected,
    required this.onTap,
  });

  final String label;
  final bool selected;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    return Pressable(
      onTap: onTap,
      child: AnimatedContainer(
        duration: Motion.quick,
        curve: Motion.standard,
        padding: const EdgeInsets.symmetric(horizontal: 14),
        alignment: Alignment.center,
        decoration: BoxDecoration(
          color: selected ? c.accent : c.surface,
          borderRadius: BorderRadius.circular(Radii.pill),
          border: Border.all(
            color: selected ? Colors.transparent : c.hairline,
          ),
        ),
        child: Text(
          label,
          style: context.t.labelLarge?.copyWith(
            color: selected ? c.onAccent : c.textSecondary,
            fontWeight: selected ? FontWeight.w700 : FontWeight.w600,
          ),
        ),
      ),
    );
  }
}
