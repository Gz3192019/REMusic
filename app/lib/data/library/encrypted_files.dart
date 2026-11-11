import 'dart:io';
import 'dart:typed_data';

import 'package:media_unlock/media_unlock.dart';

import 'audio_files.dart';
import 'ekey_store.dart' show lookupEkey, probeFooter;
import 'track_draft.dart';
import 'track_probe.dart';

/// 加密音乐的识别与「就地解锁到缓存」。
///
/// 识别分两层：文件名里的加密 token（快）+ 尾部 QMC 标记（兜底）。
/// 真正的格式判定由 `media_unlock` 按文件头做。

/// 从**复合扩展名**里取出加密格式 token。
///
/// 下载工具常把 `xxx.mflac0` 另存成 `xxx.mflac0.flac`，或者带品质标记
/// `周杰伦 - 东风破 [mqms2].mflac0.flac`。只看最后一段扩展名会把它们
/// 当成普通 FLAC 直接入库，密文当然放不出声。
String? encryptedExtOf(String path) {
  final List<String> parts = baseNameOf(path).toLowerCase().split('.');
  if (parts.length < 2) return null;
  // 只有「加密 token 是最后一段」或「后面还跟着一个普通音频容器」
  // 才算复合扩展名。否则 `sample.mflac.expected` 这种派生文件会被误收。
  final bool tailIsAudio = isSupportedAudioExt(parts.last);
  for (int i = parts.length - 1; i >= 1; i--) {
    if (!allUnlockExtensions.contains(parts[i])) continue;
    if (i == parts.length - 1 || tailIsAudio) return parts[i];
  }
  return null;
}

/// 是不是本项目支持解密的加密音乐（按文件名判定）。
bool isEncryptedPath(String path) => encryptedExtOf(path) != null;

/// 读尾部 1KB 判断是否带明确 QMC 尾部标记。
///
/// 用于被彻底改名成 `song.flac` / `song.mp3` 的老版 QQ 音乐产物。
/// 只认 `STag` / `QTag` / `MusicEx` 这三种带自描述标记的容器，
/// 不用 `pcV1Legacy` 兜底 —— 那个是「尾部 4 字节长度 + base64 文本」，
/// 普通音频尾部有极小概率撞上。
bool looksLikeEncryptedTail(String path) {
  RandomAccessFile? handle;
  try {
    handle = File(path).openSync();
    final int length = handle.lengthSync();
    if (length < 32) return false;
    final int start = length > 1024 ? length - 1024 : 0;
    handle.setPositionSync(start);
    final Uint8List tail =
        Uint8List.fromList(handle.readSync(length - start));
    final FooterInfo? footer = probeFooter(tail);
    return footer != null && footer.type != FooterType.pcV1Legacy;
  } on Object {
    return false;
  } finally {
    try {
      handle?.closeSync();
    } on Object {
      // 关闭失败不影响判断结果。
    }
  }
}

/// 展示名：去掉复合扩展名与 `[mqms2]` / `(HQ)` 之类的品质标记。
String displayNameOf(String path) {
  String name = baseNameOf(path);
  final String? enc = encryptedExtOf(path);
  if (enc != null) {
    final int dot = name.toLowerCase().lastIndexOf('.$enc');
    if (dot > 0) name = name.substring(0, dot);
  } else {
    name = stemOf(path);
  }
  return name
      .replaceAll(RegExp(r'\s*\[[^\]]*\]\s*$'), '')
      .replaceAll(RegExp(r'\s*\([^)]*\)\s*$'), '')
      .trim();
}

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
  Map<String, String> ekeys = const <String, String>{},
}) {
  final File input = File(originPath);
  final String key = unlockCacheKey(originPath, size, mtimeSec);
  // 复合扩展名要传加密格式那一层（mflac0），而不是外层的 flac，
  // 否则嗅探失败时 defaultExtMap 拿不到正确的兜底格式。
  final String extHint = encryptedExtOf(originPath) ?? extensionOf(originPath);

  try {
    final Uint8List bytes = input.readAsBytesSync();
    // QQ 新版 STag / MusicEx 不带内嵌密钥，只留 media_mid / 文件名。
    // 密钥库按这些标识匹配后注入，否则这类文件会永远卡在「需密钥」。
    final String? ekey = lookupEkey(
      ekeys,
      footer: probeFooter(bytes),
      inputName: baseNameOf(originPath),
    );
    final UnlockResult result = const MediaUnlocker().decrypt(
      bytes,
      ekey: ekey,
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
      displayName: displayNameOf(originPath),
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
