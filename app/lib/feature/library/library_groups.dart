import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../data/db/app_database.dart';
import '../../data/providers.dart';

/// 一张专辑（或一组同专辑名的曲目）。
class AlbumGroup {
  AlbumGroup({
    required this.name,
    required this.artist,
    required this.tracks,
  });

  /// 展示用专辑名，`未知专辑` 也是合法名字。
  final String name;
  final String artist;
  final List<TrackRow> tracks;

  /// 用来当封面的那首：优先挑有封面缓存的，否则第一首。
  TrackRow get coverTrack {
    for (final TrackRow t in tracks) {
      if (t.coverState == 2) return t;
    }
    return tracks.first;
  }

  int get count => tracks.length;

  int get totalDurationMs =>
      tracks.fold<int>(0, (int sum, TrackRow t) => sum + t.durationMs);

  String get key => name.toLowerCase();
}

/// 一个文件夹（扫描出来的目录分组）。
class FolderGroup {
  FolderGroup({required this.path, required this.tracks});

  final String path;
  final List<TrackRow> tracks;

  String get name {
    final List<String> parts =
        path.split('/').where((String s) => s.isNotEmpty).toList();
    return parts.isEmpty ? path : parts.last;
  }

  /// 去掉最后一层，给副标题用。
  String get parentPath {
    final List<String> parts =
        path.split('/').where((String s) => s.isNotEmpty).toList();
    if (parts.length <= 1) return '/';
    return '/${parts.sublist(0, parts.length - 1).join('/')}';
  }

  int get count => tracks.length;

  TrackRow get coverTrack => tracks.first;
}

/// 全库曲目（不经过搜索/筛选），首页分区、文件夹、设置统计都读它。
final StreamProvider<List<TrackRow>> allTracksProvider =
    StreamProvider<List<TrackRow>>((Ref ref) {
  return ref
      .watch(libraryRepositoryProvider)
      .watchTracks(sort: TrackSort.addedDesc);
});

/// 专辑分组。
final Provider<List<AlbumGroup>> albumGroupsProvider =
    Provider<List<AlbumGroup>>((Ref ref) {
  final List<TrackRow> tracks = ref.watch(allTracksProvider).valueOrNull ??
      const <TrackRow>[];
  final Map<String, List<TrackRow>> byAlbum = <String, List<TrackRow>>{};

  for (final TrackRow t in tracks) {
    final String album = t.album.trim();
    // 没有专辑标签的，用目录名兜底：用户看到的是一个能认出来的分组，
    // 而不是一大堆「未知专辑」混在一起。
    final String key = album.isEmpty ? _folderName(t.folder) : album;
    byAlbum.putIfAbsent(key.toLowerCase(), () => <TrackRow>[]).add(t);
  }

  final List<AlbumGroup> groups = <AlbumGroup>[];
  for (final List<TrackRow> group in byAlbum.values) {
    group.sort(_compareTrackOrder);
    groups.add(AlbumGroup(
      name: group.first.album.trim().isEmpty
          ? _folderName(group.first.folder)
          : group.first.album.trim(),
      artist: _dominantArtist(group),
      tracks: group,
    ));
  }

  // 曲目多的专辑排前面：歌多通常意味着是用户真正在听的。
  groups.sort((AlbumGroup a, AlbumGroup b) {
    final int byCount = b.count.compareTo(a.count);
    if (byCount != 0) return byCount;
    return a.name.toLowerCase().compareTo(b.name.toLowerCase());
  });
  return groups;
});

/// 文件夹分组（按目录聚合）。
final Provider<List<FolderGroup>> folderGroupsProvider =
    Provider<List<FolderGroup>>((Ref ref) {
  final List<TrackRow> tracks = ref.watch(allTracksProvider).valueOrNull ??
      const <TrackRow>[];
  final Map<String, List<TrackRow>> byFolder = <String, List<TrackRow>>{};
  for (final TrackRow t in tracks) {
    byFolder.putIfAbsent(t.folder, () => <TrackRow>[]).add(t);
  }
  final List<FolderGroup> groups = <FolderGroup>[
    for (final MapEntry<String, List<TrackRow>> e in byFolder.entries)
      FolderGroup(path: e.key, tracks: e.value),
  ];
  groups.sort((FolderGroup a, FolderGroup b) {
    final int byCount = b.count.compareTo(a.count);
    return byCount != 0 ? byCount : a.path.compareTo(b.path);
  });
  return groups;
});

/// 最近播放（按最后播放时间倒序）。空的时候首页改显示「最近添加」。
final Provider<List<TrackRow>> recentlyPlayedProvider =
    Provider<List<TrackRow>>((Ref ref) {
  final List<TrackRow> tracks = ref.watch(allTracksProvider).valueOrNull ??
      const <TrackRow>[];
  final List<TrackRow> played = <TrackRow>[
    for (final TrackRow t in tracks)
      if (t.lastPlayedAt != null) t,
  ]..sort((TrackRow a, TrackRow b) =>
      b.lastPlayedAt!.compareTo(a.lastPlayedAt!));
  return played;
});

/// 「最近添加」：首次入库时间倒序，给没有播放记录时用。
final Provider<List<TrackRow>> recentlyAddedProvider =
    Provider<List<TrackRow>>((Ref ref) {
  final List<TrackRow> tracks = ref.watch(allTracksProvider).valueOrNull ??
      const <TrackRow>[];
  final List<TrackRow> sorted = List<TrackRow>.of(tracks)
    ..sort((TrackRow a, TrackRow b) => b.addedAt.compareTo(a.addedAt));
  return sorted;
});

String _folderName(String folder) {
  final List<String> parts =
      folder.split('/').where((String s) => s.isNotEmpty).toList();
  if (parts.isEmpty) return '未知专辑';
  if (parts.length == 1) return parts.first;
  return parts.last;
}

/// 专辑内排序：碟号 → 音轨号 → 标题。
int _compareTrackOrder(TrackRow a, TrackRow b) {
  final int disc = (a.discNumber ?? 1).compareTo(b.discNumber ?? 1);
  if (disc != 0) return disc;
  final int track = (a.trackNumber ?? 9999).compareTo(b.trackNumber ?? 9999);
  if (track != 0) return track;
  return a.title.toLowerCase().compareTo(b.title.toLowerCase());
}

/// 专辑的艺术家：取出现次数最多的那个，避免「群星」专辑显示成第一个歌手。
String _dominantArtist(List<TrackRow> tracks) {
  final Map<String, int> counts = <String, int>{};
  for (final TrackRow t in tracks) {
    final String artist = t.artist.trim();
    if (artist.isEmpty) continue;
    counts[artist] = (counts[artist] ?? 0) + 1;
  }
  if (counts.isEmpty) return '未知艺术家';
  final List<MapEntry<String, int>> sorted = counts.entries.toList()
    ..sort((MapEntry<String, int> a, MapEntry<String, int> b) =>
        b.value.compareTo(a.value));
  return sorted.first.key;
}
