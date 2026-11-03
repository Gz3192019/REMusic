import 'dart:convert';
import 'dart:io';

import 'package:audio_metadata_reader/audio_metadata_reader.dart';
import 'package:flutter/foundation.dart';
import 'package:path_provider/path_provider.dart';

import '../art/net_art_source.dart';
import '../db/app_database.dart';
import 'lrc.dart';

/// 歌词来源，按优先级：同目录 `.lrc` 文件 → 音频内嵌歌词 → 联网补齐。
///
/// 为什么不扫整个库预先把歌词入库：
/// 1. 大多数歌没有歌词，全量扫描等于对每个文件多读一次头；
/// 2. 歌词文本几千行，塞进 `tracks` 表会把库撑大好几倍，而它只在播放页用；
/// 3. 按需读一次是几十毫秒，且只对「正在播的那首」发生。
///
/// 联网补齐：本地都没有时，按 title+artist 调 QQ 音乐接口拿 LRC，
/// 解码后缓存到 `lyrics/net_<hash>.lrc`，下次直接读磁盘缓存。
/// 思路借鉴 Gzmusic 的 NetApi.kt。
class LyricsRepository {
  const LyricsRepository({
    this.netArtSource = const NetArtSource(),
    this.netArtEnabled,
    this.lookupTrack,
  });

  final NetArtSource netArtSource;

  /// 是否启用联网补齐歌词。null = 永不联网。
  final Future<bool> Function()? netArtEnabled;

  /// 联网搜歌词需要 title/artist，但 [load] 接口只有 path。
  /// 用这个回调拿数据库里的 TrackRow。null 时不走联网分支。
  final Future<TrackRow?> Function(String path)? lookupTrack;

  Future<Lyrics?> load(String audioPath) async {
    final String? fromFile = await _readSiblingLrc(audioPath);
    if (fromFile != null) {
      final Lyrics lyrics = parseLrc(fromFile);
      if (!lyrics.isEmpty) return lyrics;
    }

    final String? embedded = await _readEmbedded(audioPath);
    if (embedded != null) {
      final Lyrics lyrics = parseLrc(embedded);
      if (!lyrics.isEmpty) return lyrics;
    }

    // 磁盘上的联网缓存（之前联网拿过一次）。
    final String? cachedNet = await _readNetCache(audioPath);
    if (cachedNet != null) {
      final Lyrics lyrics = parseLrc(cachedNet);
      if (!lyrics.isEmpty) return lyrics;
    }

    if (!await _netEnabled()) return null;
    final TrackRow? row = await lookupTrack?.call(audioPath);
    if (row == null || row.title.trim().isEmpty) return null;

    final String? netLrc = await _fetchNetLyric(row);
    if (netLrc == null || netLrc.trim().isEmpty) return null;
    await _writeNetCache(audioPath, netLrc);
    final Lyrics parsed = parseLrc(netLrc);
    return parsed.isEmpty ? null : parsed;
  }

  /// 同目录下与音频同名的 `.lrc`（不区分大小写，`Song.LRC` 也认）。
  Future<String?> _readSiblingLrc(String audioPath) async {
    final File audio = File(audioPath);
    if (!audio.existsSync()) return null;

    final String fileName = audio.uri.pathSegments.last;
    final int dot = fileName.lastIndexOf('.');
    final String stem = dot <= 0 ? fileName : fileName.substring(0, dot);
    final Directory dir = audio.parent;

    final File direct = File('${dir.path}/$stem.lrc');
    final File? target = direct.existsSync() ? direct : _findCaseInsensitive(dir, '$stem.lrc');
    if (target == null) return null;

    try {
      final Uint8List bytes = await target.readAsBytes();
      return _decode(bytes);
    } catch (e) {
      debugPrint('读取歌词文件失败（${target.path}）：$e');
      return null;
    }
  }

  /// Windows / Android 上文件名大小写不规范很常见，直接列出目录比猜路径稳。
  /// 只会在「同名小写文件不存在」时才走到这里，且只对一个目录 list 一次。
  File? _findCaseInsensitive(Directory dir, String wanted) {
    if (!dir.existsSync()) return null;
    final String lower = wanted.toLowerCase();
    try {
      for (final FileSystemEntity entity in dir.listSync(followLinks: false)) {
        if (entity is File &&
            entity.uri.pathSegments.last.toLowerCase() == lower) {
          return entity;
        }
      }
    } catch (e) {
      debugPrint('列出歌词目录失败：$e');
    }
    return null;
  }

  Future<String?> _readEmbedded(String audioPath) async {
    if (!File(audioPath).existsSync()) return null;
    try {
      // 不要 getImage：只要文本，读图会让这一步白白多花几十毫秒到几秒。
      final AudioMetadata meta = readMetadata(File(audioPath));
      final String? raw = meta.lyrics;
      if (raw == null || raw.trim().isEmpty) return null;
      return raw;
    } catch (e) {
      debugPrint('读取内嵌歌词失败（$audioPath）：$e');
      return null;
    }
  }

  Future<bool> _netEnabled() async {
    final Future<bool> Function()? fn = netArtEnabled;
    if (fn == null) return false;
    try {
      return await fn();
    } catch (_) {
      return false;
    }
  }

  Future<String?> _fetchNetLyric(TrackRow row) async {
    try {
      final ({String songMid, String albumMid})? hit =
          await netArtSource.search(row.title, row.artist);
      if (hit == null) return null;
      return await netArtSource.fetchLyric(hit.songMid);
    } catch (e) {
      debugPrint('联网补齐歌词失败（${row.title}）：$e');
      return null;
    }
  }

  /// 联网歌词缓存的目录与文件名。
  /// 跟封面缓存分开存放：设置页「清理歌词缓存」可以单独清。
  Future<File> _netCacheFile(String audioPath) async {
    final Directory support = await getApplicationSupportDirectory();
    final Directory dir = Directory('${support.path}/lyrics');
    if (!dir.existsSync()) dir.createSync(recursive: true);
    int hash = 0x811c9dc5;
    for (int i = 0; i < audioPath.length; i++) {
      hash ^= audioPath.codeUnitAt(i);
      hash = (hash * 0x01000193) & 0xFFFFFFFF;
    }
    return File('${dir.path}/net_${hash.toRadixString(16).padLeft(8, '0')}.lrc');
  }

  Future<String?> _readNetCache(String audioPath) async {
    try {
      final File f = await _netCacheFile(audioPath);
      if (!f.existsSync() || f.lengthSync() == 0) return null;
      final Uint8List bytes = await f.readAsBytes();
      return _decode(bytes);
    } catch (_) {
      return null;
    }
  }

  Future<void> _writeNetCache(String audioPath, String text) async {
    try {
      final File f = await _netCacheFile(audioPath);
      await f.writeAsString(text, flush: true);
    } catch (e) {
      debugPrint('写联网歌词缓存失败：$e');
    }
  }

  /// 处理 BOM：不少歌词文件是 Windows 记事本存的 UTF-8/UTF-16 带 BOM。
  /// GBK 歌词目前没有内置解码器，会按 latin1 读成乱码 —— 这是已知限制。
  static String _decode(Uint8List bytes) {
    if (bytes.length >= 2 && bytes[0] == 0xFF && bytes[1] == 0xFE) {
      return _decodeUtf16(bytes.sublist(2), bigEndian: false);
    }
    if (bytes.length >= 2 && bytes[0] == 0xFE && bytes[1] == 0xFF) {
      return _decodeUtf16(bytes.sublist(2), bigEndian: true);
    }
    final int offset =
        (bytes.length >= 3 && bytes[0] == 0xEF && bytes[1] == 0xBB && bytes[2] == 0xBF)
            ? 3
            : 0;
    try {
      return utf8.decode(bytes.sublist(offset));
    } on FormatException {
      return latin1.decode(bytes.sublist(offset));
    }
  }

  static String _decodeUtf16(Uint8List bytes, {required bool bigEndian}) {
    final ByteData data = ByteData.sublistView(bytes);
    final StringBuffer buffer = StringBuffer();
    for (int i = 0; i + 1 < bytes.length; i += 2) {
      buffer.writeCharCode(
        data.getUint16(i, bigEndian ? Endian.big : Endian.little),
      );
    }
    return buffer.toString();
  }
}
