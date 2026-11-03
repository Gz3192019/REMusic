import 'package:audio_service/audio_service.dart';

import '../db/app_database.dart';
import '../library/audio_files.dart';
import '../source/music_item.dart';

/// `MediaItem.id` 就是**能被播放器直接打开的文件路径**（或在线 URL）。
///
/// 加密音乐在入库时已经解到缓存目录，所以这里不需要再区分来源 ——
/// 拿到的 `path` 一定是明文音频文件。原加密文件路径放在 extras 里给 UI 看。
const String kExtraArtist = 'artistName';
const String kExtraCodec = 'codec';
const String kExtraSource = 'source';
const String kExtraOriginPath = 'originPath';
const String kExtraTrackId = 'trackPath';
const String kExtraArtwork = 'artwork';
const String kExtraPlatform = 'platform';

MediaItem mediaItemOf(TrackRow track) {
  final String title =
      track.title.trim().isEmpty ? stemOf(track.path) : track.title.trim();
  final String artist = track.artist.trim().isEmpty ? '未知艺术家' : track.artist;

  return MediaItem(
    id: track.path,
    title: title,
    artist: artist,
    album: track.album.trim().isEmpty ? null : track.album.trim(),
    duration: track.durationMs > 0
        ? Duration(milliseconds: track.durationMs)
        : null,
    // 播放器只认 id；extras 留给 UI 显示「这首歌来自哪个加密文件」之类。
    extras: <String, dynamic>{
      kExtraTrackId: track.path,
      kExtraArtist: artist,
      kExtraCodec: track.codec,
      kExtraSource: track.source,
      if (track.originPath != null) kExtraOriginPath: track.originPath,
    },
  );
}

/// 在线音乐条目的 MediaItem：`id` 用播放 URL。
///
/// 封面 / 平台信息放 extras，给播放页的背景和来源标注用。
MediaItem mediaItemOfOnline(OnlineMusicItem item, String url) {
  return MediaItem(
    id: url,
    title: item.title,
    artist: item.artist.isEmpty ? null : item.artist,
    album: item.album.isEmpty ? null : item.album,
    duration: item.durationMs > 0
        ? Duration(milliseconds: item.durationMs)
        : null,
    artUri: item.artwork.isEmpty ? null : Uri.tryParse(item.artwork),
    extras: <String, dynamic>{
      kExtraArtwork: item.artwork,
      kExtraPlatform: item.platform,
      kExtraArtist: item.artist.isEmpty ? '未知艺术家' : item.artist,
    },
  );
}

/// 还原出来的队列条目：只保留播放必需的信息。
class QueueEntry {
  const QueueEntry({
    required this.path,
    required this.title,
    required this.artist,
    this.durationMs = 0,
  });

  factory QueueEntry.fromMediaItem(MediaItem item) => QueueEntry(
        path: item.id,
        title: item.title,
        artist: item.artist ?? '',
        durationMs: item.duration?.inMilliseconds ?? 0,
      );

  final String path;
  final String title;
  final String artist;
  final int durationMs;

  Map<String, dynamic> toJson() => <String, dynamic>{
        'p': path,
        't': title,
        'a': artist,
        'd': durationMs,
      };

  static QueueEntry? fromJson(Object? raw) {
    if (raw is! Map) return null;
    final Object? path = raw['p'];
    if (path is! String || path.isEmpty) return null;
    return QueueEntry(
      path: path,
      title: raw['t'] is String ? raw['t'] as String : '',
      artist: raw['a'] is String ? raw['a'] as String : '',
      durationMs: raw['d'] is int ? raw['d'] as int : 0,
    );
  }

  MediaItem toMediaItem() => MediaItem(
        id: path,
        title: title.isEmpty ? stemOf(path) : title,
        artist: artist.isEmpty ? null : artist,
        duration: durationMs > 0 ? Duration(milliseconds: durationMs) : null,
      );
}
