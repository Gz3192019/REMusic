import 'dart:io';
import 'dart:isolate';

import 'package:media_unlock/media_unlock.dart';

import '../library/audio_files.dart' show isSupportedAudioExt;

/// 待处理的一个文件。
class UnlockItem {
  const UnlockItem({required this.path, required this.name, required this.size});

  final String path;
  final String name;
  final int size;

  String get extension {
    final dot = name.lastIndexOf('.');
    return dot < 0 ? '' : name.substring(dot + 1).toLowerCase();
  }
}

enum UnlockStage { pending, running, done, skipped, failed }

/// 单个文件的处理进度。
class UnlockProgress {
  const UnlockProgress({
    required this.item,
    this.stage = UnlockStage.pending,
    this.outputPath,
    this.audioExtension,
    this.formatLabel,
    this.message,
    this.elapsedMs,
  });

  final UnlockItem item;
  final UnlockStage stage;
  final String? outputPath;
  final String? audioExtension;
  final String? formatLabel;
  final String? message;
  final int? elapsedMs;

  UnlockProgress copyWith({
    UnlockStage? stage,
    String? outputPath,
    String? audioExtension,
    String? formatLabel,
    String? message,
    int? elapsedMs,
  }) {
    return UnlockProgress(
      item: item,
      stage: stage ?? this.stage,
      outputPath: outputPath ?? this.outputPath,
      audioExtension: audioExtension ?? this.audioExtension,
      formatLabel: formatLabel ?? this.formatLabel,
      message: message ?? this.message,
      elapsedMs: elapsedMs ?? this.elapsedMs,
    );
  }
}

class UnlockException implements Exception {
  const UnlockException(this.message);
  final String message;
  @override
  String toString() => message;
}

/// 扫描 + 批量解密的业务层。
///
/// 解密放在独立 isolate 里跑：一首 30 MB 的 FLAC 大约 100 ms，
/// 但整目录几百首连着解会把 UI 卡住，所以一律不占主 isolate。
class UnlockService {
  const UnlockService();

  Future<List<UnlockItem>> scan(String path, {bool recursive = true}) async {
    final type = FileSystemEntity.typeSync(path);
    if (type == FileSystemEntityType.notFound) {
      throw UnlockException('路径不存在：$path');
    }

    final files = <File>[];
    if (type == FileSystemEntityType.directory) {
      await for (final entity
          in Directory(path).list(recursive: recursive, followLinks: false)) {
        if (entity is! File) continue;
        if (_isSupported(entity.path)) files.add(entity);
      }
    } else {
      files.add(File(path));
    }

    files.sort((a, b) => a.path.compareTo(b.path));
    final items = <UnlockItem>[];
    for (final f in files) {
      final name = _baseName(f.path);
      items.add(UnlockItem(path: f.path, name: name, size: await f.length()));
    }
    return items;
  }

  /// 逐个处理并实时回报进度。
  Stream<UnlockProgress> run({
    required List<UnlockItem> items,
    required String outputDir,
    String? ekey,
  }) async* {
    await Directory(outputDir).create(recursive: true);
    for (final item in items) {
      yield UnlockProgress(item: item, stage: UnlockStage.running);
      final sw = Stopwatch()..start();
      final outcome = await Isolate.run(
        () => _decryptJob((path: item.path, outDir: outputDir, ekey: ekey)),
      );
      sw.stop();

      yield UnlockProgress(
        item: item,
        stage: outcome.stage,
        outputPath: outcome.outputPath,
        audioExtension: outcome.extension,
        formatLabel: outcome.format,
        message: outcome.message,
        elapsedMs: sw.elapsedMilliseconds,
      );
    }
  }

  // 与库扫描一致：支持 `xxx.mflac0.flac` 这类复合扩展名。
  static bool _isSupported(String path) => _encryptedToken(path) != null;

  static String _baseName(String path) {
    final idx = path.lastIndexOf(RegExp(r'[\\/]'));
    return idx < 0 ? path : path.substring(idx + 1);
  }
}

/// isolate 的返回值。record 天然可跨 isolate 传递。
typedef _Outcome = ({
  UnlockStage stage,
  String? outputPath,
  String? extension,
  String? format,
  String? message,
});

_Outcome _decryptJob(({String path, String outDir, String? ekey}) job) {
  try {
    final input = File(job.path);
    final bytes = input.readAsBytesSync();
    final hint = _extensionOf(job.path);
    final result = const MediaUnlocker().decrypt(
      bytes,
      ekey: job.ekey,
      extHint: hint,
      inputName: _baseName(job.path),
    );

    final base = _stemOf(job.path);
    final target = File('${job.outDir}${Platform.pathSeparator}$base.${result.extension}');
    target.writeAsBytesSync(result.bytes, flush: true);

    return (
      stage: UnlockStage.done,
      outputPath: target.path,
      extension: result.extension,
      format: result.format.label,
      message: result.log.isEmpty ? null : result.log.join(' · '),
    );
  } on QmcException catch (e) {
    return (
      stage: e.code == kErrNoEmbeddedKey ? UnlockStage.skipped : UnlockStage.failed,
      outputPath: null,
      extension: null,
      format: 'QQ 音乐 QMC',
      message: e.message,
    );
  } on FormatException catch (e) {
    return (
      stage: UnlockStage.failed,
      outputPath: null,
      extension: null,
      format: null,
      message: e.message,
    );
  } catch (e) {
    return (
      stage: UnlockStage.failed,
      outputPath: null,
      extension: null,
      format: null,
      message: '$e',
    );
  }
}

String? _encryptedToken(String path) {
  final List<String> parts = _baseName(path).toLowerCase().split('.');
  if (parts.length < 2) return null;
  // 与库扫描一致：只有末尾是普通音频容器时才认复合扩展名，
  // 否则 `sample.mflac.expected` 这类派生文件会被误收。
  final bool tailIsAudio = isSupportedAudioExt(parts.last);
  for (int i = parts.length - 1; i >= 1; i--) {
    if (!allUnlockExtensions.contains(parts[i])) continue;
    if (i == parts.length - 1 || tailIsAudio) return parts[i];
  }
  return null;
}

String _extensionOf(String path) {
  final String? token = _encryptedToken(path);
  if (token != null) return token;
  final name = _baseName(path);
  final dot = name.lastIndexOf('.');
  return dot < 0 ? '' : name.substring(dot + 1).toLowerCase();
}

String _stemOf(String path) {
  final String name = _baseName(path);
  final String? token = _encryptedToken(path);
  if (token != null) {
    final int i = name.toLowerCase().lastIndexOf('.$token');
    if (i > 0) return name.substring(0, i);
  }
  final dot = name.lastIndexOf('.');
  return dot <= 0 ? name : name.substring(0, dot);
}

String _baseName(String path) {
  final idx = path.lastIndexOf(RegExp(r'[\\/]'));
  return idx < 0 ? path : path.substring(idx + 1);
}
