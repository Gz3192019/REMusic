import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../core/design/tokens.dart';
import '../../core/formatters.dart';
import '../../core/widgets/collapsing_header.dart';
import '../../core/widgets/cover.dart';
import '../../core/widgets/empty_state.dart';
import '../../core/widgets/pressable.dart';
import '../../core/widgets/section_header.dart';
import '../../core/widgets/shimmer.dart';
import '../../core/widgets/track_tile.dart';
import '../../data/db/app_database.dart';
import '../player/player_controller.dart';
import 'library_controller.dart';
import 'library_groups.dart';
import 'scan_banner.dart';

/// 音乐库首页：卡片流（最近播放）+ 专辑网格。
///
/// 为什么不是「一屏紧凑列表」：本地音乐库的用户有两个完全不同的动作 ——
/// 「随便听点什么」和「找某一首」。前者要视觉引导，后者要检索效率。
/// 首页负责前者（大封面卡片 + 专辑），检索交给搜索和「全部歌曲」。
class LibraryHomePage extends ConsumerWidget {
  const LibraryHomePage({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final AppColors c = context.c;
    final List<TrackRow>? tracks = ref.watch(allTracksProvider).valueOrNull;
    final LibraryStats stats =
        ref.watch(libraryStatsProvider).valueOrNull ?? const LibraryStats();
    final List<AlbumGroup> albums = ref.watch(albumGroupsProvider);
    final List<TrackRow> recent = ref.watch(recentlyPlayedProvider);
    final List<TrackRow> added = ref.watch(recentlyAddedProvider);
    final bool loading = tracks == null;

    final List<TrackRow> shelf =
        (recent.isNotEmpty ? recent : added).take(12).toList();

    return Scaffold(
      body: RefreshIndicator(
        onRefresh: () =>
            ref.read(importControllerProvider.notifier).rescanAll(),
        edgeOffset: MediaQuery.paddingOf(context).top + 168,
        child: CustomScrollView(
          physics: const AlwaysScrollableScrollPhysics(
            parent: BouncingScrollPhysics(),
          ),
          slivers: <Widget>[
            SliverPersistentHeader(
              pinned: true,
              delegate: CollapsingHeader(
                title: '音乐库',
                subtitle: _greeting(),
                topPadding: MediaQuery.paddingOf(context).top,
                trailing: Row(
                  mainAxisSize: MainAxisSize.min,
                  children: <Widget>[
                    _StatChip(value: '${stats.trackCount}', label: '首'),
                    const SizedBox(width: 14),
                    _StatChip(
                      value: formatTotalDuration(stats.totalDurationMs),
                      label: '',
                    ),
                  ],
                ),
                actions: <Widget>[
                  SoftIconButton(
                    icon: Icons.search,
                    tooltip: '搜索',
                    onTap: () => context.push('/search'),
                  ),
                  const SizedBox(width: 2),
                  PopupMenuButton<String>(
                    icon: Icon(Icons.more_horiz, color: c.textSecondary),
                    color: c.isDark ? c.bgElevated : c.surface,
                    onSelected: (String value) async {
                      final ImportController controller =
                          ref.read(importControllerProvider.notifier);
                      switch (value) {
                        case 'scan':
                          await controller.rescanAll();
                        case 'add':
                          await controller.addFolderInteractive(context);
                        case 'settings':
                          context.go('/settings');
                      }
                    },
                    itemBuilder: (BuildContext ctx) =>
                        const <PopupMenuEntry<String>>[
                      PopupMenuItem<String>(
                          value: 'scan', child: Text('重新扫描全部')),
                      PopupMenuItem<String>(
                          value: 'add', child: Text('添加音乐目录')),
                      PopupMenuItem<String>(
                          value: 'settings', child: Text('设置')),
                    ],
                  ),
                ],
              ),
            ),
            const SliverToBoxAdapter(child: ScanBanner()),
            if (loading)
              const SliverToBoxAdapter(child: _HomeSkeleton())
            else if (tracks.isEmpty)
              SliverFillRemaining(
                hasScrollBody: false,
                child: EmptyState(
                  icon: Icons.graphic_eq,
                  title: '这里还没有音乐',
                  message: '把你的音乐文件夹加进来，或者直接点「重新扫描」。'
                      '加密格式（.mflac / .ncm / .kgm）会自动解开并入库。',
                  actionLabel: '添加音乐目录',
                  onAction: () => ref
                      .read(importControllerProvider.notifier)
                      .addFolderInteractive(context),
                  secondaryLabel: '手动输入路径',
                  onSecondary: () => ref
                      .read(importControllerProvider.notifier)
                      .askManualPath(context),
                ),
              )
            else ...<Widget>[
              // 「全部歌曲 / 网络歌单」是进入内容的两条主路径，放在折叠大标题
              // 下的第一屏：不必先滚过「继续听」和整片专辑才能找到全部曲目。
              SliverToBoxAdapter(
                child: Reveal(
                  child: Padding(
                    padding: const EdgeInsets.fromLTRB(
                      Insets.page,
                      18,
                      Insets.page,
                      0,
                    ),
                    child: Column(
                      children: <Widget>[
                        _AllSongsCard(count: stats.trackCount),
                        const SizedBox(height: 10),
                        const _ChartsCard(),
                      ],
                    ),
                  ),
                ),
              ),
              if (shelf.isNotEmpty)
                SliverToBoxAdapter(
                  child: Reveal(
                    delay: const Duration(milliseconds: 40),
                    child: _RecentShelf(
                        tracks: shelf, isPlayed: recent.isNotEmpty),
                  ),
                ),
              if (albums.isNotEmpty)
                SliverToBoxAdapter(
                  child: Reveal(
                    delay: const Duration(milliseconds: 80),
                    child: _AlbumGrid(albums: albums),
                  ),
                ),
              SliverToBoxAdapter(
                child: SizedBox(
                  height: 140 + MediaQuery.paddingOf(context).bottom,
                ),
              ),
            ],
          ],
        ),
      ),
      backgroundColor: c.bg,
    );
  }
}

String _greeting() {
  final int hour = DateTime.now().hour;
  if (hour < 5) return '夜深了';
  if (hour < 11) return '早上好';
  if (hour < 14) return '中午好';
  if (hour < 18) return '下午好';
  return '晚上好';
}

class _StatChip extends StatelessWidget {
  const _StatChip({required this.value, required this.label});

  final String value;
  final String label;

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    return Row(
      children: <Widget>[
        Text(
          value,
          style: context.t.titleMedium?.copyWith(
            color: c.textSecondary,
            fontFeatures: kTabularFigures,
          ),
        ),
        if (label.isNotEmpty) ...<Widget>[
          const SizedBox(width: 3),
          Text(label,
              style: context.t.bodySmall?.copyWith(color: c.textTertiary)),
        ],
      ],
    );
  }
}

/// 最近播放 / 最近添加的横向卡片流。
class _RecentShelf extends ConsumerWidget {
  const _RecentShelf({required this.tracks, required this.isPlayed});

  final List<TrackRow> tracks;
  final bool isPlayed;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final double cardWidth = 148;
    // 两行文字的高度要跟着系统字号走：写死 cardWidth + 62 在
    // 大字体（1.5x）下会把卡片底部裁掉几个像素。
    final double textScale = MediaQuery.textScalerOf(context).scale(1);
    final double shelfHeight = cardWidth + 13 + 49 * textScale;

    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: <Widget>[
        SectionHeader(
          title: isPlayed ? '继续听' : '最近添加',
          subtitle: isPlayed ? '从上次听到的地方接着来' : null,
          actionLabel: '全部',
          onAction: () => context.push('/songs'),
          // 上面现在是两张入口卡，标题要留口气；默认 top=0 会贴住卡片。
          padding: const EdgeInsets.fromLTRB(Insets.page, 22, Insets.page, 12),
        ),
        SizedBox(
          height: shelfHeight,
          child: ListView.separated(
            scrollDirection: Axis.horizontal,
            padding: const EdgeInsets.symmetric(horizontal: Insets.page),
            itemCount: tracks.length,
            separatorBuilder: (_, __) => const SizedBox(width: 14),
            itemBuilder: (BuildContext context, int index) {
              final TrackRow track = tracks[index];
              return SizedBox(
                width: cardWidth,
                child: _RecentCard(
                  track: track,
                  width: cardWidth,
                  onTap: () => ref
                      .read(playerControllerProvider)
                      .playTracks(tracks, index),
                ),
              );
            },
          ),
        ),
      ],
    );
  }
}

class _RecentCard extends StatelessWidget {
  const _RecentCard({
    required this.track,
    required this.width,
    required this.onTap,
  });

  final TrackRow track;
  final double width;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    final String title = track.title.trim().isEmpty
        ? TrackTile.stemOfPath(track.path)
        : track.title.trim();
    final String artist =
        track.artist.trim().isEmpty ? '未知艺术家' : track.artist.trim();

    return Pressable(
      onTap: onTap,
      scale: 0.965,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: <Widget>[
          TrackCover(
            path: track.path,
            title: track.title,
            size: width,
            radius: Radii.md,
            heroTag: 'cover:${track.path}',
          ),
          const SizedBox(height: 10),
          Text(
            title,
            maxLines: 1,
            overflow: TextOverflow.ellipsis,
            style: context.t.titleMedium?.copyWith(fontSize: 14.5),
          ),
          const SizedBox(height: 3),
          Text(
            artist,
            maxLines: 1,
            overflow: TextOverflow.ellipsis,
            style: context.t.bodySmall?.copyWith(color: c.textTertiary),
          ),
        ],
      ),
    );
  }
}

/// 专辑网格。
class _AlbumGrid extends StatelessWidget {
  const _AlbumGrid({required this.albums});

  final List<AlbumGroup> albums;

  @override
  Widget build(BuildContext context) {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: <Widget>[
        SectionHeader(
          title: '专辑',
          subtitle: '${albums.length} 张',
          padding: const EdgeInsets.fromLTRB(Insets.page, 26, Insets.page, 14),
        ),
        Padding(
          padding: const EdgeInsets.symmetric(horizontal: Insets.page),
          child: LayoutBuilder(
            builder: (BuildContext context, BoxConstraints constraints) {
              const double gap = 14;
              final double itemWidth = (constraints.maxWidth - gap) / 2;
              return Wrap(
                spacing: gap,
                runSpacing: 20,
                children: <Widget>[
                  for (final AlbumGroup album in albums)
                    SizedBox(
                      width: itemWidth,
                      child: _AlbumCard(album: album, width: itemWidth),
                    ),
                ],
              );
            },
          ),
        ),
      ],
    );
  }
}

class _AlbumCard extends ConsumerWidget {
  const _AlbumCard({required this.album, required this.width});

  final AlbumGroup album;
  final double width;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final AppColors c = context.c;
    return Pressable(
      scale: 0.97,
      onTap: () => context.push(
        '/album?name=${Uri.encodeComponent(album.name)}',
      ),
      onLongPress: () {
        ref.read(playerControllerProvider).playTracks(album.tracks, 0);
      },
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: <Widget>[
          TrackCover(
            path: album.coverTrack.path,
            title: album.name,
            size: width,
            radius: Radii.md,
            heroTag: 'album:${album.key}',
          ),
          const SizedBox(height: 10),
          Text(
            album.name,
            maxLines: 1,
            overflow: TextOverflow.ellipsis,
            style: context.t.titleMedium?.copyWith(fontSize: 14.5),
          ),
          const SizedBox(height: 3),
          Text(
            '${album.artist} · ${album.count} 首',
            maxLines: 1,
            overflow: TextOverflow.ellipsis,
            style: context.t.bodySmall?.copyWith(color: c.textTertiary),
          ),
        ],
      ),
    );
  }
}

/// 首页两张入口卡共用的底板。
///
/// 之前「网络歌单」用渐变底 + 实色图标块，「全部歌曲」用纯色底 + 淡色
/// 图标块，并排时看着像两类不同控件。现在卡片底色、图标底、图标色、
/// 边框、圆角、字号全部由这一处决定，不会再各写一套配色。
class _EntryCard extends StatelessWidget {
  const _EntryCard({
    required this.icon,
    required this.title,
    required this.subtitle,
    required this.onTap,
  });

  final IconData icon;
  final String title;
  final String subtitle;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    return Pressable(
      onTap: onTap,
      child: Container(
        padding: const EdgeInsets.symmetric(
          horizontal: Insets.lg,
          vertical: Insets.lg,
        ),
        decoration: BoxDecoration(
          color: c.surface,
          borderRadius: Radii.card,
          border: Border.all(color: c.hairline),
        ),
        child: Row(
          children: <Widget>[
            Container(
              width: 44,
              height: 44,
              decoration: BoxDecoration(
                color: c.accentSoft,
                borderRadius: BorderRadius.circular(Radii.sm),
              ),
              child: Icon(icon, color: c.accent, size: 22),
            ),
            const SizedBox(width: 14),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: <Widget>[
                  Text(title, style: context.t.titleMedium),
                  const SizedBox(height: 3),
                  Text(
                    subtitle,
                    style: context.t.bodySmall?.copyWith(color: c.textTertiary),
                  ),
                ],
              ),
            ),
            Icon(Icons.chevron_right, color: c.textTertiary, size: 20),
          ],
        ),
      ),
    );
  }
}

/// 网络歌单入口：本地库之外的一条发现路径。
class _ChartsCard extends StatelessWidget {
  const _ChartsCard();

  @override
  Widget build(BuildContext context) => _EntryCard(
        icon: Icons.auto_awesome_rounded,
        title: '网络歌单',
        subtitle: '猜你喜欢 · 每日热歌 · 每日三十首',
        onTap: () => context.push('/charts'),
      );
}

class _AllSongsCard extends StatelessWidget {
  const _AllSongsCard({required this.count});

  final int count;

  @override
  Widget build(BuildContext context) => _EntryCard(
        icon: Icons.queue_music,
        title: '全部歌曲',
        subtitle: '$count 首 · 可搜索、排序、按收藏筛选',
        onTap: () => context.push('/songs'),
      );
}

class _HomeSkeleton extends StatelessWidget {
  const _HomeSkeleton();

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.symmetric(horizontal: Insets.page),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: <Widget>[
          const SizedBox(height: 8),
          const GridSkeleton(items: 3),
          const SizedBox(height: 26),
          GridSkeleton(items: 2),
        ],
      ),
    );
  }
}
