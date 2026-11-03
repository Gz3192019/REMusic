import 'dart:io';
import 'dart:typed_data';

import 'package:media_unlock/media_unlock.dart';

import 'audio_files.dart';
import 'track_draft.dart';
import 'track_probe.dart';

/// 加密音乐的识别与「就地解锁到缓存」。
///
/// 这里只按**扩展名**判断要不要尝试解密；真正的格式判定由 `media_unlock`
/// 按文件头做（所以改了扩展名的文件也不会误判成明文音频）。

/// 是不是本项目支持解密的加密音乐。
bool isEncryptedPath(String path) =>
    allUnlockExtensions.contains(extensionOf(path));

/// 解锁缓存的确定性 key：`原路径 | 大小 | 修改时间(秒)`。
///
/// 三者任一变化就会得到新 key —— 等于天然失效，不需要任何哈希库，
/// 也不需要额外的版本号字段。用 FNV-1a 64 位，避免路径里有中文/分隔符
/// 直接拼进文件名。
String unlockCacheKey(String originPath, int size, int mtimeSec) {
  const int fnvOffset = 0xcbf29ce484222325;
  const int fnvPrime = 0x100000001b3;
  int hash = fnvOffset;
  for (final int byte in '$originPath|$size|$mtimeSec'.codeUnits) {
    hash ^= byte;
    hash = (hash * fnvPrime) & 0x7fffffffffffffff;
  }
  return hash.toRadixString(16).padLeft(16, '0');
}

/// 缓存文件名：`<key>.<音频扩展名>`。
String unlockCachePath(String cacheDir, String key, String audioExtension) =>
    normalizePath('$cacheDir/$key.$audioExtension');

sealed class UnlockAttempt {
  const UnlockAttempt();
}

/// 解出来了，并且已经探测到标签。
final class UnlockedTrack extends UnlockAttempt {
  const UnlockedTrack(this.draft);

  final TrackDraft draft;
}

/// 算法层面解不开：QQ 新版 STag / MusicEx 的密钥不写进文件，需要外部 EKey。
final class UnlockNeedsKey extends UnlockAttempt {
  const UnlockNeedsKey(this.message);

  final String message;
}

final class UnlockFailed extends UnlockAttempt {
  const UnlockFailed(this.message);

  final String message;
}

/// 解密一个加密文件并把结果落到 [cacheDir]，随后对产物做标签探测。
///
/// 全程同步执行 —— 调用点在扫描 isolate 里，同步版本最省事，
/// 也不会因为 await 把 isolate 的事件循环切成碎片。
UnlockAttempt unlockToCache({
  required String originPath,
  required String cacheDir,
  required int size,
  required int mtimeSec,
}) {
  final File input = File(originPath);
  final String key = unlockCacheKey(originPath, size, mtimeSec);
  final String extHint = extensionOf(originPath);

  try {
    final Uint8List bytes = input.readAsBytesSync();
    final UnlockResult result = const MediaUnlocker().decrypt(
      bytes,
      ekey: null,
      extHint: extHint,
      inputName: baseNameOf(originPath),
    );

    final String outPath = unlockCachePath(cacheDir, key, result.extension);
    final File out = File(outPath);
    if (!out.existsSync() || out.lengthSync() != result.bytes.length) {
      out.parent.createSync(recursive: true);
      out.writeAsBytesSync(result.bytes, flush: true);
    }

    final TrackDraft? draft = probeTrack(
      outPath,
      source: 'unlocked',
      originPath: normalizePath(originPath),
      originSize: size,
      originMtimeSec: mtimeSec,
      displayName: baseNameOf(originPath),
    );
    if (draft == null) {
      return UnlockFailed('解出来的文件无法识别：${result.extension}');
    }
    return UnlockedTrack(draft);
  } on QmcException catch (e) {
    if (e.code == kErrNoEmbeddedKey) return UnlockNeedsKey(e.message);
    return UnlockFailed(e.message);
  } on FooterParseException catch (e) {
    return UnlockFailed('尾部容器解析失败：${e.message}');
  } on FileSystemException catch (e) {
    return UnlockFailed('读取失败：${e.message}');
  } catch (e) {
    return UnlockFailed('$e');
  }
}
