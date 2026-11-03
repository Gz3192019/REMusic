import 'dart:io';

import 'package:audio_metadata_reader/audio_metadata_reader.dart';

import 'audio_files.dart';
import 'track_draft.dart';

/// 读一个本地音频文件的标签与时长，生成 [TrackDraft]。
///
/// 为什么不用「猜」：`audio_metadata_reader` 是按文件头嗅探容器的
/// （ID3 / fLaC / ftyp / OggS / RIFF），并且只 seek 读头部块，
/// 不会把整个文件读进内存 —— 1000 首的扫描耗时主要花在系统调用上，
/// 而不是解码上。
///
/// 标签缺失不算失败：标题回退到文件名，其余留空，UI 层再显示「未知」。
/// 返回 `null` 只代表「不是受支持的音频文件」。
TrackDraft? probeTrack(
  String path, {
  String source = 'local',
  String? originPath,
  int? originSize,
  int? originMtimeSec,

  /// 用于「没有标签时拿什么当标题」。解密出来的缓存文件名字是一串哈希，
  /// 拿它当标题毫无意义，所以解锁时把原文件名传进来。
  String? displayName,
}) {
  final String ext = extensionOf(path);
  if (!isSupportedAudioExt(ext)) return null;

  final File file = File(path);
  FileStat stat;
  try {
    stat = file.statSync();
  } on FileSystemException {
    return null;
  }
  if (stat.type != FileSystemEntityType.file) return null;

  AudioMetadata? meta;
  try {
    meta = readMetadata(file);
  } catch (_) {
    // 损坏/截断/未知容器：标签留空，但文件本身仍是可播的（扩展名说了算）。
    meta = null;
  }

  final String fileName = displayName == null || displayName.isEmpty
      ? stemOf(path)
      : (displayName.contains('.')
          ? displayName.substring(0, displayName.lastIndexOf('.'))
          : displayName);
  final String tagTitle = _clean(meta?.title);
  final String tagArtist = _firstNonEmpty(<String?>[
    meta?.artist,
    meta?.albumArtist,
  ]);
  final String tagAlbum = _clean(meta?.album);
  final String albumArtist = _clean(meta?.albumArtist);

  // 「艺术家 - 标题」这种文件名在中文资源里极常见，没标签时用它兜底比只留文件名好读。
  String title = tagTitle;
  String artist = tagArtist;
  if (title.isEmpty) {
    final (String fromNameArtist, String fromNameTitle) =
        _splitArtistTitle(fileName);
    title = fromNameTitle;
    if (artist.isEmpty) artist = fromNameArtist;
  }

  final DateTime mtime = stat.modified;
  final String normalized = normalizePath(path);
  return TrackDraft(
    path: normalized,
    title: title.isEmpty ? fileName : title,
    artist: artist,
    album: tagAlbum,
    albumArtist: albumArtist,
    genre: meta != null && meta.genres.isNotEmpty ? meta.genres.first : '',
    codec: ext,
    folder: dirNameOf(normalized),
    searchKey: _searchKey(
      title: title.isEmpty ? fileName : title,
      artist: artist,
      album: tagAlbum,
      // 解锁出来的曲目要能用原文件名（含 .mflac 之类）搜到
      fileName: <String>[
        baseNameOf(path),
        if (originPath != null) baseNameOf(originPath),
      ].join(' '),
    ),
    durationMs: meta?.duration?.inMilliseconds ?? 0,
    sizeBytes: stat.size,
    trackNumber: _positive(meta?.trackNumber),
    discNumber: _positive(meta?.discNumber),
    year: _year(meta?.year),
    bitrate: _positive(meta?.bitrate),
    sampleRate: _positive(meta?.sampleRate),
    fileModifiedAt: mtime,
    source: source,
    originPath: originPath,
    originSize: originSize,
    originMtimeSec: originMtimeSec,
  );
}

String _searchKey({
  required String title,
  required String artist,
  required String album,
  required String fileName,
}) {
  return <String>[title, artist, album, fileName]
      .where((String s) => s.isNotEmpty)
      .join(' ')
      .toLowerCase();
}

/// 标签里常见全角空格与首尾空白，统一抹掉，避免列表里出现「看不见的差别」。
String _clean(String? value) {
  if (value == null) return '';
  return value.replaceAll('\u0000', '').replaceAll('\u3000', ' ').trim();
}

String _firstNonEmpty(List<String?> values) {
  for (final String? v in values) {
    final String cleaned = _clean(v);
    if (cleaned.isNotEmpty) return cleaned;
  }
  return '';
}

/// `周杰伦 - 晴天` -> ('周杰伦', '晴天')；没有分隔符则艺术家为空。
(String artist, String title) _splitArtistTitle(String fileName) {
  final int idx = fileName.indexOf(' - ');
  if (idx <= 0 || idx >= fileName.length - 3) return ('', fileName);
  final String left = fileName.substring(0, idx).trim();
  final String right = fileName.substring(idx + 3).trim();
  if (left.isEmpty || right.isEmpty) return ('', fileName);
  return (left, right);
}

int? _positive(int? value) => (value == null || value <= 0) ? null : value;

/// 某些解析器在缺失年份时会给出 `DateTime(0)`，当成年份会显示成 1900 年前的怪值。
int? _year(DateTime? value) {
  if (value == null) return null;
  if (value.year < 1900 || value.year > 2200) return null;
  return value.year;
}
