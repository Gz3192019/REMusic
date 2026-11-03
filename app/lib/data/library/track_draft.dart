/// 扫描阶段在 isolate 之间传递的曲目草稿。
///
/// 刻意不依赖 drift / Flutter：这个类要被跨 isolate 复制，
/// 只带基本类型最稳，也让探测层可以脱离数据库单独测试。
class TrackDraft {
  const TrackDraft({
    required this.path,
    required this.title,
    required this.artist,
    required this.album,
    required this.albumArtist,
    required this.genre,
    required this.codec,
    required this.folder,
    required this.searchKey,
    required this.durationMs,
    required this.sizeBytes,
    this.trackNumber,
    this.discNumber,
    this.year,
    this.bitrate,
    this.sampleRate,
    this.fileModifiedAt,
    this.source = 'local',
    this.originPath,
    this.originSize,
    this.originMtimeSec,
  });

  final String path;
  final String title;
  final String artist;
  final String album;
  final String albumArtist;
  final String genre;

  /// 小写扩展名。
  final String codec;
  final String folder;
  final String searchKey;

  final int durationMs;
  final int sizeBytes;

  final int? trackNumber;
  final int? discNumber;
  final int? year;
  final int? bitrate;
  final int? sampleRate;
  final DateTime? fileModifiedAt;

  /// `local`：文件本身可播；`unlocked`：从加密文件解出来的缓存副本。
  final String source;

  /// 加密文件原始路径（`source == 'unlocked'` 时有值）。
  final String? originPath;
  final int? originSize;
  final int? originMtimeSec;

  bool get isUnlocked => source == 'unlocked';

  @override
  String toString() =>
      'TrackDraft($title · $artist · $durationMs ms · $source)';
}
