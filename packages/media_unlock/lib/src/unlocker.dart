/// 统一入口：按文件头自动判断是 QMC / NCM / KGM / VPR / XM，再走对应解密器。
library;

import 'dart:io';
import 'dart:typed_data';

import 'core/audio_type.dart';
import 'core/result.dart';
import 'qmc/constants.dart';
import 'qmc/qmc_decryptor.dart';
import 'kgm/kgm_decryptor.dart';
import 'ncm/ncm_decryptor.dart';
import 'xm/xm_decryptor.dart';

class MediaUnlocker {
  const MediaUnlocker();

  /// 解密内存中的整个文件。
  ///
  /// [ekey] 只对 QMC 的 STag / MusicEx 有用；[extHint] 是嗅探失败时的兜底扩展名。
  UnlockResult decrypt(
    Uint8List data, {
    String? ekey,
    String? extHint,
    String? inputName,
  }) {
    if (data.isEmpty) {
      throw const QmcException('文件为空');
    }

    if (looksLikeNcm(data)) {
      final r = decryptNcm(data);
      return UnlockResult(
        bytes: r.audio,
        extension: _extOr(r.audio, extHint, 'mp3'),
        format: UnlockFormat.ncm,
        log: [
          'NCM 主密钥 ${r.masterKey.length} 字节',
          if (r.cover != null) '封面 ${r.cover!.length} 字节',
        ],
        cover: r.cover,
        metadata: {if (r.metaJson != null) 'ncm163key': r.metaJson},
      );
    }

    if (looksLikeKgm(data)) {
      final isVpr = _isVpr(data);
      final audio = decryptKgm(data);
      return UnlockResult(
        bytes: audio,
        extension: _extOr(audio, extHint, 'mp3'),
        format: isVpr ? UnlockFormat.vpr : UnlockFormat.kgm,
        log: [isVpr ? 'VPR 掩码（含 vprKey）' : 'KGM 掩码'],
      );
    }

    if (looksLikeXm(data)) {
      final audio = decryptXm(data);
      return UnlockResult(
        bytes: audio,
        extension: _extOr(audio, extHint, 'm4a'),
        format: UnlockFormat.xm,
        log: ['XM 三段解密完成'],
      );
    }

    // 兜底：QMC（含无尾部、按 v1 静态密钥处理的旧文件）
    final qmc = const QmcDecryptor().decrypt(
      data,
      ekey: ekey,
      inputName: inputName,
      extHint: extHint,
    );
    return UnlockResult(
      bytes: qmc.bytes,
      extension: qmc.extension,
      format: UnlockFormat.qmc,
      log: qmc.log,
      footer: qmc.footer,
    );
  }

  String _extOr(Uint8List audio, String? hint, String fallback) {
    final ext = detectAudioExtension(audio);
    if (ext != 'bin') return ext;
    if (hint != null) {
      final mapped = defaultExtMap[hint.toLowerCase()];
      if (mapped != null) return mapped;
    }
    return fallback;
  }

  bool _isVpr(Uint8List data) {
    if (data.length < 16) return false;
    const vpr = <int>[
      0x05, 0x28, 0xbc, 0x96, 0xe9, 0xe4, 0x5a, 0x43,
      0x91, 0xaa, 0xbd, 0xd0, 0x7a, 0xf5, 0x36, 0x31,
    ];
    for (var i = 0; i < vpr.length; i++) {
      if (data[i] != vpr[i]) return false;
    }
    return true;
  }

  /// 解密磁盘上的文件，写到 [outputDir]，返回输出文件。
  Future<File> decryptFile(
    File input, {
    required Directory outputDir,
    String? ekey,
    String? outputExt,
  }) async {
    final data = await input.readAsBytes();
    final hint = outputExt ?? _extOf(input.path);
    final result = decrypt(
      data,
      ekey: ekey,
      extHint: hint,
      inputName: _nameOf(input.path),
    );
    if (!await outputDir.exists()) {
      await outputDir.create(recursive: true);
    }
    final base = _baseNameOf(input.path);
    final target = File(
      '${outputDir.path}${Platform.pathSeparator}$base.${result.extension}',
    );
    await target.writeAsBytes(result.bytes, flush: true);
    return target;
  }

  static String _extOf(String path) {
    final name = _nameOf(path);
    final dot = name.lastIndexOf('.');
    return dot < 0 ? '' : name.substring(dot + 1).toLowerCase();
  }

  static String _nameOf(String path) {
    final sep = Platform.pathSeparator;
    final normalized = path.replaceAll('/', sep).replaceAll('\\', sep);
    final idx = normalized.lastIndexOf(sep);
    return idx < 0 ? normalized : normalized.substring(idx + 1);
  }

  static String _baseNameOf(String path) {
    final name = _nameOf(path);
    final dot = name.lastIndexOf('.');
    return dot <= 0 ? name : name.substring(0, dot);
  }
}

/// 所有可解密的扩展名（含新格式），供目录扫描用。
const Set<String> allUnlockExtensions = <String>{
  ...supportedExtensions,
  'ncm', 'kgm', 'kgma', 'vpr', 'xm', 'kgg',
};
