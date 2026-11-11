/// 在线音乐源返回的一条音乐。
///
/// 跟本地 `TrackRow` 区分开：本地曲目身份是文件路径，在线曲目身份是
/// 「插件名 + 主键」。这里保留插件给的原始 JSON（[raw]），因为
/// `getMediaSource` / `getLyric` 要吃回完整对象，不能只留几个展示字段。
class OnlineMusicItem {
  const OnlineMusicItem({
    required this.platform,
    required this.id,
    required this.title,
    required this.artist,
    required this.album,
    required this.artwork,
    required this.durationMs,
    required this.raw,
  });

  /// 来自哪个插件（插件名，也是插件的 `platform` 字段）。
  final String platform;

  /// 主键（MusicFree 协议的 `primaryKey` 拼接，通常就是 `id` 或 `id-aid-bid`）。
  final String id;

  final String title;
  final String artist;
  final String album;

  /// 封面 URL。空串表示没有封面，界面回落派生色块。
  final String artwork;

  final int durationMs;

  /// 插件返回的完整原始对象，原样保存。
  final Map<String, dynamic> raw;

  /// 榜单缓存 / 自定义榜单 JSON 用的序列化。
  /// [raw] 原样保留：取流脚本要吃回完整 musicInfo，不能只存展示字段。
  Map<String, dynamic> toJson() => <String, dynamic>{
        'platform': platform,
        'id': id,
        'title': title,
        'artist': artist,
        'album': album,
        'artwork': artwork,
        'durationMs': durationMs,
        'raw': raw,
      };

  factory OnlineMusicItem.fromJson(Map<String, dynamic> json) {
    return OnlineMusicItem(
      platform: (json['platform'] as String?) ?? '',
      id: (json['id'] as String?) ?? '',
      title: (json['title'] as String?) ?? '未知歌曲',
      artist: (json['artist'] as String?) ?? '',
      album: (json['album'] as String?) ?? '',
      artwork: (json['artwork'] as String?) ?? '',
      durationMs: (json['durationMs'] as num?)?.round() ?? 0,
      raw: json['raw'] is Map
          ? Map<String, dynamic>.from(json['raw'] as Map)
          : <String, dynamic>{},
    );
  }

  /// 从 MusicFree 插件返回的条目 JSON 构造。
  ///
  /// MusicFree 的 search 返回 `IUserAuth`，字段松散（有的叫 title、有的叫 name，
  /// 有的把歌手放 artist、有的放 singer）。这里做一次宽容的字段归一：
  /// 每种展示字段给两个候选名，取第一个非空的。
  factory OnlineMusicItem.fromPluginJson(
    String platform,
    Map<String, dynamic> json,
  ) {
    String pick(List<String> keys) {
      for (final String k in keys) {
        final Object? v = json[k];
        if (v != null && '$v'.trim().isNotEmpty) return '$v'.trim();
      }
      return '';
    }

    final String title = pick(<String>['title', 'name', 'songname']);
    final String artist = pick(<String>['artist', 'singer', 'author', 'ar']);
    final String album = pick(<String>['album', 'albumname', 'al']);

    // 封面：MusicFree 有时给 artwork、有时给 artworkUrl、有时在 art 对象里。
    String artwork =
        pick(<String>['artwork', 'artworkUrl', 'cover', 'coverUrl']);
    if (artwork.isEmpty) {
      final Object? art = json['art'];
      if (art is Map) {
        artwork = art['url']?.toString() ?? art['img']?.toString() ?? '';
      }
    }

    // 时长：毫秒（duration / durationMs）或秒（有些插件给秒）。
    int durationMs = 0;
    final Object? dur = json['duration'] ?? json['durationMs'];
    if (dur is num) {
      durationMs = dur.round();
      // 小于 1000 的按秒处理（一首歌不可能只有几百毫秒）。
      if (durationMs > 0 && durationMs < 1000) durationMs *= 1000;
    }

    // 主键：MusicFree 的 primaryKey 决定身份，默认 ['id']。
    String id = pick(<String>['id', 'songid', 'mid']);
    if (id.isEmpty) id = '$title-$artist';
    // 若插件声明了多字段主键，拼起来；这里只支持常见单字段 id，多字段插件在
    // raw 里保留全量，后续 getMediaSource 仍能还原。
    final Object? aid = json['aid'];
    final Object? bid = json['bid'];
    if (aid != null && bid != null) id = '$id-$aid-$bid';

    return OnlineMusicItem(
      platform: platform,
      id: id,
      title: title.isEmpty ? '未知歌曲' : title,
      artist: artist,
      album: album,
      artwork: artwork,
      durationMs: durationMs,
      raw: json,
    );
  }
}
