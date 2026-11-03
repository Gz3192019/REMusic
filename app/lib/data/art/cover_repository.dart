import 'dart:io';
import 'dart:ui' as ui;
import 'dart:ui' show Color;

import 'package:audio_metadata_reader/audio_metadata_reader.dart';
import 'package:flutter/foundation.dart';

import '../db/app_database.dart';
import 'net_art_source.dart';

/// 一首歌的封面与主色。
///
/// `bytesPath` 为 null 表示确实没有封面（不是「还没查」），
/// 界面据此决定是显示派生色块还是显示图。
@immutable
class CoverInfo {
  const CoverInfo({this.bytesPath, this.accent, this.isFallback = false});

  final String? bytesPath;
  final Color? accent;

  /// true 表示这是「取不到封面」时的占位结果，不必再重试。
  final bool isFallback;

  bool get hasArt => bytesPath != null;

  static const CoverInfo empty = CoverInfo(isFallback: true);
}

/// 封面提取 + 主色量化。
///
/// 为什么不用现成的 `palette_generator`：
/// 1. 它要一个 `ImageProvider`，还得先把图完整解码；我们只需要「哪一块颜色最重」，
///    把封面缩到 32×32 再按色相桶加权就够，60 行代码、结果确定、可单测。
/// 2. 它对同一张图每次调用都要重算；我们的结果要落库，跨启动复用。
///
/// 为什么要缓存：解析内嵌封面要读几 MB（专辑图经常 1-5MB），
/// 1000 首的库全量提取会卡住滚动。所以只在「真的要显示这张封面」时才做，
/// 做完把文件写进缓存目录、把状态和主色写进数据库。
///
/// 联网补齐：本地无内嵌图时，按 title+artist 调 QQ 音乐接口拿封面
/// （思路借鉴 Gzmusic）。开关由调用方传入，关闭时这个分支直接不走。
class CoverRepository {
  CoverRepository(
    this._db, {
    required Future<Directory> Function() cacheDir,
    this.netArtSource = const NetArtSource(),
    this.netArtEnabled,
  }) : _cacheDir = cacheDir;

  final AppDatabase _db;
  final Future<Directory> Function() _cacheDir;
  final NetArtSource netArtSource;

  /// 是否启用联网补齐封面。null = 永不联网；非 null 时每次取封面都读一次最新值。
  /// 这样设置页改完开关，下一首歌立刻生效，不必重启或 invalidate provider。
  final Future<bool> Function()? netArtEnabled;

  final Map<String, CoverInfo> _memory = <String, CoverInfo>{};
  final Map<String, Future<CoverInfo>> _inflight = <String, Future<CoverInfo>>{};

  /// 同一个封面目录的并发写入要串行，否则同一首歌快速上下滑会写两次。
  Directory? _resolvedDir;

  /// 封面缓存目录。设置页统计/清理用。
  Future<Directory> cacheDir() => _dir();

  Future<Directory> _dir() async {
    if (_resolvedDir != null) return _resolvedDir!;
    final Directory root = await _cacheDir();
    if (!root.existsSync()) root.createSync(recursive: true);
    return _resolvedDir = root;
  }

  String _fileNameFor(String path) {
    // FNV-1a 32 位 + 原路径长度：同一路径永远同一文件名，改了名字就是另一张图。
    int hash = 0x811c9dc5;
    for (int i = 0; i < path.length; i++) {
      hash ^= path.codeUnitAt(i);
      hash = (hash * 0x01000193) & 0xFFFFFFFF;
    }
    return '${hash.toRadixString(16).padLeft(8, '0')}-${path.length}';
  }

  /// 取封面。命中内存 → 命中磁盘 → 现场提取，三级。
  Future<CoverInfo> load(String path) async {
    final CoverInfo? cached = _memory[path];
    if (cached != null) return cached;

    final Future<CoverInfo>? running = _inflight[path];
    if (running != null) return running;

    final Future<CoverInfo> task = _loadUncached(path).then((CoverInfo info) {
      // 只缓存取到图的封面；取不到的（isFallback / empty）不缓存，
      // 让 coverState 分支在后续访问时有机会重试 —— 联网补齐是 best-effort，
      // 某次网络波动失败不该把"没封面"钉死在一整个会话里。
      if (info.hasArt) _memory[path] = info;
      return info;
    }).whenComplete(() {
      _inflight.remove(path);
    });
    _inflight[path] = task;
    return task;
  }

  Future<CoverInfo> _loadUncached(String path) async {
    TrackRow? row;
    try {
      final Map<String, TrackRow> found =
          await _db.tracksByPaths(<String>[path]);
      row = found[path];
    } catch (e) {
      debugPrint('读取封面缓存状态失败：$e');
    }

    final Directory dir = await _dir();
    final File file = File('${dir.path}/${_fileNameFor(path)}');

    // 已经提取过：直接复用磁盘文件 + 库里存的主色。
    if (file.existsSync() && file.lengthSync() > 64) {
      return CoverInfo(
        bytesPath: file.path,
        accent: row?.accent == null ? null : Color(row!.accent!),
      );
    }

    // 上次查过「没有封面」（coverState==1）。
    //
    // 关键修正：老版本（v0.9.1 之前）只扫音频内嵌图、不扫同目录的
    // cover.jpg / folder.jpg，所以一大批歌被记成「无封面」后，sidecar 封面
    // 一直补不回来。这里在 coverState==1 时也要补扫一次同目录封面，
    // 再试联网 —— 否则旧库里的歌永远看不到封面。
    if (row?.coverState == 1) {
      if (File(path).existsSync()) {
        final Uint8List? sidecar = await _readSidecarCover(path);
        if (sidecar != null && sidecar.length > 64) {
          await file.writeAsBytes(sidecar, flush: true);
          final Color? accent = await dominantColor(sidecar) ??
              (row?.accent == null ? null : Color(row!.accent!));
          await _db.saveCoverInfo(
            path,
            hasCover: true,
            accent: accent?.toARGB32(),
          );
          return CoverInfo(bytesPath: file.path, accent: accent);
        }
      }
      final bool canNet = await _netEnabled();
      if (canNet && row != null && row.title.trim().isNotEmpty) {
        final CoverInfo? net = await _tryNetCover(path, row, file);
        if (net != null) return net;
      }
      return CoverInfo(
        accent: row?.accent == null ? null : Color(row!.accent!),
        isFallback: true,
      );
    }

    if (!File(path).existsSync()) {
      // 文件不在了，但如果库里还有 title/artist，联网补齐仍然能拿封面 ——
      // 这一支给"扫描过又被移走的歌"留一条封面恢复的路径。
      if (await _netEnabled() && row != null && row.title.trim().isNotEmpty) {
        final CoverInfo? net = await _tryNetCover(path, row, file);
        if (net != null) return net;
      }
      return CoverInfo.empty;
    }

    try {
      final AudioMetadata meta =
          readMetadata(File(path), getImage: true);
      final Picture? picture = _pickCover(meta.pictures);
      if (picture == null) {
        // 本地无内嵌图：先扫同目录的封面图片文件（cover.jpg / folder.jpg 等，
        // 相当于 gzmusic 走 MediaStore albumart 能拿到的「目录里单独的封面图」）。
        final Uint8List? sidecar = await _readSidecarCover(path);
        if (sidecar != null && sidecar.length > 64) {
          await file.writeAsBytes(sidecar, flush: true);
          final Color? accent = await dominantColor(sidecar) ??
              (row?.accent == null ? null : Color(row!.accent!));
          await _db.saveCoverInfo(path, hasCover: true, accent: accent?.toARGB32());
          return CoverInfo(bytesPath: file.path, accent: accent);
        }

        // 再记一次 coverState=1（下次直接走联网分支，省得再解析音频），
        // 再尝试联网补齐。联网拿到就升级到 coverState=2。
        await _db.saveCoverInfo(path, hasCover: false, accent: row?.accent);
        if (await _netEnabled() && row != null && row.title.trim().isNotEmpty) {
          final CoverInfo? net = await _tryNetCover(path, row, file);
          if (net != null) return net;
        }
        return CoverInfo(
          accent: row?.accent == null ? null : Color(row!.accent!),
          isFallback: true,
        );
      }

      await file.writeAsBytes(picture.bytes, flush: true);
      // 量化失败就沿用库里旧值；连旧值都没有就留 null，交给界面用哈希备选色，
      // 不要写一个黑色进去 —— 那会让整屏配色变成灰的。
      final Color? accent = await dominantColor(picture.bytes) ??
          (row?.accent == null ? null : Color(row!.accent!));
      await _db.saveCoverInfo(
        path,
        hasCover: true,
        accent: accent?.toARGB32(),
      );
      return CoverInfo(bytesPath: file.path, accent: accent);
    } catch (e) {
      debugPrint('提取封面失败（$path）：$e');
      // 解析失败不写 coverState，下次还有机会重试（文件可能是临时读不到）。
      //
      // 关键补充：加密/解锁/特殊容器的音乐，读内嵌封面（getImage）常常抛异常
      // —— 扫描时 `readMetadata(file)` 读标题能成功、歌正常入库，但这里带
      // `getImage: true` 读图会失败。旧逻辑在此直接返回占位色块、不再联网，
      // 导致这类歌永远拿不到联网封面。只要库里还有 title/artist，就照常联网补齐。
      if (await _netEnabled() && row != null && row.title.trim().isNotEmpty) {
        final CoverInfo? net = await _tryNetCover(path, row, file);
        if (net != null) return net;
      }
      return CoverInfo(
        accent: row?.accent == null ? null : Color(row!.accent!),
        isFallback: true,
      );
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

  /// 按「歌名 + 艺术家」联网搜封面，写到缓存目录，落库 coverState=2。
  /// 任何一步失败都返回 null —— 联网本身就是 best-effort。
  Future<CoverInfo?> _tryNetCover(
    String path,
    TrackRow row,
    File file,
  ) async {
    try {
      final ({String songMid, String albumMid})? hit =
          await netArtSource.search(row.title, row.artist);
      if (hit == null) return null;
      final Uint8List? bytes = await netArtSource.fetchCoverBytes(hit.albumMid);
      if (bytes == null || bytes.length < 1024) return null;

      await file.writeAsBytes(bytes, flush: true);
      // 量化失败沿用旧 accent（可能是 null，界面会用哈希备选色）。
      final Color? accent = await dominantColor(bytes) ??
          (row.accent == null ? null : Color(row.accent!));
      await _db.saveCoverInfo(
        path,
        hasCover: true,
        accent: accent?.toARGB32(),
      );
      debugPrint('联网补齐封面成功：${row.title} - ${row.artist} → ${file.path}');
      return CoverInfo(bytesPath: file.path, accent: accent);
    } catch (e) {
      debugPrint('联网补齐封面失败（${row.title}）：$e');
      return null;
    }
  }

  /// 同目录封面图片的常见文件名（不含扩展名，大小写不敏感）。
  static const List<String> _sidecarNames = <String>[
    'cover', 'folder', 'album', 'front', 'albumart', 'artwork',
    'cover_front', '封面', '专辑封面',
  ];

  /// 扫音频同目录的封面图片文件，返回图片字节。
  ///
  /// gzmusic 走 MediaStore 的 `content://media/external/audio/albumart/{albumId}`，
  /// 能拿到「目录里单独的 cover.jpg / folder.jpg」这类封面 —— 这些图不在音频
  /// 内嵌标签里，`audio_metadata_reader` 读不到。这里用纯 Dart 直接扫同目录补上：
  /// 先按已知文件名匹配，再兜底取同目录任意一张够大的图片。
  Future<Uint8List?> _readSidecarCover(String audioPath) async {
    try {
      final File audio = File(audioPath);
      if (!audio.existsSync()) return null;
      final Directory dir = audio.parent;
      if (!dir.existsSync()) return null;

      final List<FileSystemEntity> entities = dir.listSync(followLinks: false);

      // 1. 已知封面文件名（大小写不敏感）。
      for (final FileSystemEntity e in entities) {
        if (e is! File) continue;
        final String name = e.uri.pathSegments.last;
        final String lower = name.toLowerCase();
        final int dot = lower.lastIndexOf('.');
        if (dot <= 0) continue;
        final String stem = lower.substring(0, dot);
        final String ext = lower.substring(dot + 1);
        if (ext != 'jpg' && ext != 'jpeg' && ext != 'png' && ext != 'webp') {
          continue;
        }
        if (_sidecarNames.contains(stem)) {
          final Uint8List bytes = await e.readAsBytes();
          if (bytes.length > 1024) return bytes;
        }
      }

      // 2. 兜底：同目录任意一张够大的图片（整张专辑的目录通常只有封面图）。
      for (final FileSystemEntity e in entities) {
        if (e is! File) continue;
        final String lower = e.uri.pathSegments.last.toLowerCase();
        if (lower.endsWith('.jpg') ||
            lower.endsWith('.jpeg') ||
            lower.endsWith('.png')) {
          if (e.lengthSync() > 10 * 1024) {
            return await e.readAsBytes();
          }
        }
      }
    } catch (e) {
      debugPrint('扫描同目录封面失败（$audioPath）：$e');
    }
    return null;
  }

  /// 优先「正面封面」，其次任意一张，再其次选最大的那张。
  static Picture? _pickCover(List<Picture> pictures) {
    if (pictures.isEmpty) return null;
    for (final Picture p in pictures) {
      if (p.pictureType == PictureType.coverFront) return p;
    }
    Picture best = pictures.first;
    for (final Picture p in pictures) {
      if (p.bytes.length > best.bytes.length) best = p;
    }
    return best;
  }

  /// 把封面缩到 32×32 后按「色相桶 + 饱和度权重」找主色。
  ///
  /// 为什么不取平均色：平均色会把暖色和冷色混成一团灰，
  /// 而封面通常有明确主色（比如整片橙色夕阳）。按色相分桶投票，
  /// 再取票数最高的桶求均值，得到的颜色更「像那张图」。
  @visibleForTesting
  static Future<Color?> dominantColor(Uint8List bytes) async {
    if (bytes.length < 64) return null;

    ui.Codec? codec;
    ui.Image? image;
    try {
      codec = await ui.instantiateImageCodec(
        bytes,
        targetWidth: 32,
        targetHeight: 32,
        allowUpscaling: false,
      );
      final ui.FrameInfo frame = await codec.getNextFrame();
      image = frame.image;
      final ByteData? raw =
          await image.toByteData(format: ui.ImageByteFormat.rawRgba);
      if (raw == null) return null;

      const int buckets = 24;
      final List<double> weight = List<double>.filled(buckets, 0);
      final List<double> sumR = List<double>.filled(buckets, 0);
      final List<double> sumG = List<double>.filled(buckets, 0);
      final List<double> sumB = List<double>.filled(buckets, 0);

      final Uint8List px =
          raw.buffer.asUint8List(raw.offsetInBytes, raw.lengthInBytes);
      for (int i = 0; i + 3 < px.length; i += 4) {
        final int r = px[i];
        final int g = px[i + 1];
        final int b = px[i + 2];
        final int a = px[i + 3];
        if (a < 200) continue;

        final int max = r > g ? (r > b ? r : b) : (g > b ? g : b);
        final int min = r < g ? (r < b ? r : b) : (g < b ? g : b);
        final int delta = max - min;
        // 跳过近黑 / 近白 / 灰：这些像素不携带「这张图是什么颜色」的信息。
        if (max < 28 || min > 236) continue;
        if (delta < 14) continue;

        double hue;
        if (max == r) {
          hue = ((g - b) / delta) % 6;
        } else if (max == g) {
          hue = (b - r) / delta + 2;
        } else {
          hue = (r - g) / delta + 4;
        }
        hue = (hue * 60 + 360) % 360;

        final int bucket = (hue / (360 / buckets)).floor() % buckets;
        // 权重 = 饱和度 × 亮度：鲜亮且不太暗的颜色更该代表这张图。
        final double sat = delta / max;
        final double lum = max / 255;
        final double w = sat * (0.35 + 0.65 * lum);
        weight[bucket] += w;
        sumR[bucket] += r * w;
        sumG[bucket] += g * w;
        sumB[bucket] += b * w;
      }

      int best = -1;
      double bestWeight = 0;
      for (int i = 0; i < buckets; i++) {
        if (weight[i] > bestWeight) {
          bestWeight = weight[i];
          best = i;
        }
      }
      if (best < 0 || bestWeight <= 0) return null;

      return Color.fromARGB(
        255,
        (sumR[best] / bestWeight).round().clamp(0, 255),
        (sumG[best] / bestWeight).round().clamp(0, 255),
        (sumB[best] / bestWeight).round().clamp(0, 255),
      );
    } catch (e) {
      debugPrint('量化封面主色失败：$e');
      return null;
    } finally {
      image?.dispose();
      codec?.dispose();
    }
  }

  /// 清掉磁盘缓存（设置页「清理解压/封面缓存」用），不动数据库里的状态。
  Future<int> clearCache() async {
    _memory.clear();
    final Directory dir = await _dir();
    if (!dir.existsSync()) return 0;
    int removed = 0;
    for (final FileSystemEntity entity in dir.listSync()) {
      if (entity is! File) continue;
      try {
        entity.deleteSync();
        removed++;
      } catch (_) {
        // 正被 Image 持有的文件删不掉，下次再清即可。
      }
    }
    return removed;
  }
}
