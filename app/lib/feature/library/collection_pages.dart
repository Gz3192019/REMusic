import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/design/tokens.dart';
import '../../core/formatters.dart';
import '../../core/widgets/cover.dart';
import '../../core/widgets/empty_state.dart';
import '../../core/widgets/track_tile.dart';
import '../../data/db/app_database.dart';
import '../player/mini_player.dart';
import '../player/player_controller.dart';
import 'library_groups.dart';
import 'track_actions.dart';

/// 专辑详情：大封面 + 曲目表。
class AlbumPage extends ConsumerWidget {
  const AlbumPage({super.key, required this.name});

  final String name;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final List<AlbumGroup> albums = ref.watch(albumGroupsProvider);
    AlbumGroup? album;
    for (final AlbumGroup candidate in albums) {
      if (candidate.key == name.toLowerCase()) {
        album = candidate;
        break;
      }
    }

    if (album == null) {
      return Scaffold(
        appBar: AppBar(),
        body: const EmptyState(
          icon: Icons.album_outlined,
          title: '找不到这张专辑',
          message: '它可能已经被移出曲库了。',
        ),
      );
    }

    return _CollectionScaffold(
      title: album.name,
      subtitle: '${album.artist} · ${album.count} 首 · ${formatTotalDuration(album.totalDurationMs)}',
      coverPath: album.coverTrack.path,
      coverTitle: album.name,
      heroTag: 'album:${album.key}',
      tracks: album.tracks,
      showIndex: true,
    );
  }
}

/// 文件夹详情：同一个文件夹里的曲目。
class FolderTracksPage extends ConsumerWidget {
  const FolderTracksPage({super.key, required this.path});

  final String path;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    FolderGroup? group;
    for (final FolderGroup candidate in ref.watch(folderGroupsProvider)) {
      if (candidate.path == path) {
        group = candidate;
        break;
      }
    }

    if (group == null) {
      return Scaffold(
        appBar: AppBar(),
        body: const EmptyState(
          icon: Icons.folder_off_outlined,
          title: '这个文件夹是空的',
          message: '目录里的歌可能已经被移走，重新扫描一次就好。',
        ),
      );
    }

    final int total = group.tracks.fold<int>(
      0,
      (int sum, TrackRow t) => sum + t.durationMs,
    );

    return _CollectionScaffold(
      title: group.name,
      subtitle: '${group.count} 首 · ${formatTotalDuration(total)}',
      pathLine: group.path,
      coverPath: group.coverTrack.path,
      coverTitle: group.name,
      heroTag: 'folder:${group.path}',
      tracks: group.tracks,
      showIndex: true,
    );
  }
}

class _CollectionScaffold extends ConsumerWidget {
  const _CollectionScaffold({
    required this.title,
    required this.subtitle,
    required this.coverPath,
    required this.coverTitle,
    required this.heroTag,
    required this.tracks,
    this.pathLine,
    this.showIndex = false,
  });

  final String title;
  final String subtitle;
  final String? pathLine;
  final String coverPath;
  final String coverTitle;
  final Object heroTag;
  final List<TrackRow> tracks;
  final bool showIndex;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final AppColors c = context.c;
    final String? currentPath = ref.watch(currentItemProvider).valueOrNull?.id;
    final bool playing = ref.watch(playingProvider).valueOrNull ?? false;

    return Scaffold(
      body: CustomScrollView(
        slivers: <Widget>[
          SliverAppBar(
            pinned: true,
            // 高度跟着状态栏走：刘海屏和手势条机型的可视高度差挺多，
            // 写死一个值在窄屏上必然溢出。
            expandedHeight: MediaQuery.paddingOf(context).top + 296,
            backgroundColor: c.bg,
            surfaceTintColor: Colors.transparent,
            title: Text(title),
            flexibleSpace: FlexibleSpaceBar(
              collapseMode: CollapseMode.parallax,
              background: _Header(
                title: title,
                subtitle: subtitle,
                pathLine: pathLine,
                coverPath: coverPath,
                coverTitle: coverTitle,
                heroTag: heroTag,
                tracks: tracks,
              ),
            ),
          ),
          SliverList.builder(
            itemCount: tracks.length,
            itemBuilder: (BuildContext ctx, int index) {
              final TrackRow track = tracks[index];
              return TrackTile(
                track: track,
                index: index,
                showCover: false,
                current: track.path == currentPath,
                playing: playing,
                onTap: () =>
                    ref.read(playerControllerProvider).playTracks(tracks, index),
                onLongPress: () => showTrackActions(context, ref, track),
                onMore: () => showTrackActions(context, ref, track),
              );
            },
          ),
          const SliverToBoxAdapter(child: SizedBox(height: 32)),
        ],
      ),
      bottomNavigationBar: const MiniPlayer(),
    );
  }
}

class _Header extends ConsumerWidget {
  const _Header({
    required this.title,
    required this.subtitle,
    required this.pathLine,
    required this.coverPath,
    required this.coverTitle,
    required this.heroTag,
    required this.tracks,
  });

  final String title;
  final String subtitle;
  final String? pathLine;
  final String coverPath;
  final String coverTitle;
  final Object heroTag;
  final List<TrackRow> tracks;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final AppColors c = context.c;
    final double top = MediaQuery.paddingOf(context).top;

    return Container(
      decoration: BoxDecoration(
        gradient: LinearGradient(
          begin: Alignment.topCenter,
          end: Alignment.bottomCenter,
          colors: <Color>[c.accentWash.withValues(alpha: 0.55), c.bg],
        ),
      ),
      padding: EdgeInsets.fromLTRB(
        Insets.page,
        top + kToolbarHeight + 6,
        Insets.page,
        14,
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        mainAxisAlignment: MainAxisAlignment.end,
        children: <Widget>[
          Row(
            crossAxisAlignment: CrossAxisAlignment.end,
            children: <Widget>[
              TrackCover(
                path: coverPath,
                title: coverTitle,
                size: 128,
                radius: Radii.md,
                heroTag: heroTag,
                glow: true,
              ),
              const SizedBox(width: 16),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  mainAxisSize: MainAxisSize.min,
                  children: <Widget>[
                    Text(
                      title,
                      maxLines: 2,
                      overflow: TextOverflow.ellipsis,
                      style: context.t.headlineSmall,
                    ),
                    const SizedBox(height: 6),
                    Text(
                      subtitle,
                      maxLines: 2,
                      overflow: TextOverflow.ellipsis,
                      style: context.t.bodySmall?.copyWith(color: c.textTertiary),
                    ),
                  ],
                ),
              ),
            ],
          ),
          const SizedBox(height: 14),
          Row(
            children: <Widget>[
              FilledButton.icon(
                onPressed: tracks.isEmpty
                    ? null
                    : () => ref
                        .read(playerControllerProvider)
                        .playTracks(tracks, 0),
                icon: const Icon(Icons.play_arrow_rounded, size: 20),
                label: const Text('播放全部'),
              ),
              const SizedBox(width: 10),
              OutlinedButton(
                onPressed: tracks.isEmpty
                    ? null
                    : () {
                        final List<TrackRow> shuffled = List<TrackRow>.of(tracks)
                          ..shuffle();
                        ref
                            .read(playerControllerProvider)
                            .playTracks(shuffled, 0);
                      },
                style: OutlinedButton.styleFrom(
                  minimumSize: const Size(0, 46),
                  padding: const EdgeInsets.symmetric(horizontal: 14),
                ),
                child: const Icon(Icons.shuffle_rounded, size: 20),
              ),
              const Spacer(),
              if (pathLine != null)
                Flexible(
                  child: Text(
                    pathLine!,
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    textAlign: TextAlign.end,
                    style: context.t.bodySmall?.copyWith(
                      color: c.textTertiary,
                      fontSize: 11,
                    ),
                  ),
                ),
            ],
          ),
          const SizedBox(height: 10),
          Divider(color: c.hairline, height: 1),
        ],
      ),
    );
  }
}
