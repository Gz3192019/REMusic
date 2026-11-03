/// 解密主流程：判定容器 → 取密钥 → 选密码 → 解密 → 嗅探真实格式。
library;

import 'dart:io';
import 'dart:typed_data';

import '../core/audio_type.dart';
import 'cipher.dart';
import 'constants.dart';
import 'ekey.dart';
import 'footer.dart';

class QmcException implements Exception {
  const QmcException(this.message, {this.code});
  final String message;
  final String? code;
  @override
  String toString() => message;
}

class DecryptResult {
  const DecryptResult({
    required this.bytes,
    required this.extension,
    this.footer,
    this.log = const <String>[],
  });

  final Uint8List bytes;

  /// 真实音频格式（不是源文件扩展名）。
  final String extension;
  final FooterInfo? footer;
  final List<String> log;

  bool get sniffed => extension != 'bin';
}

/// 无内嵌密钥、又没手动提供 EKey 时的错误码，便于 UI 分支处理。
const String kErrNoEmbeddedKey = 'NO_EMBEDDED_KEY';
const String kErrNotQmc = 'NOT_QMC';

class QmcDecryptor {
  const QmcDecryptor();

  /// 解密内存中的整个文件内容。
  ///
  /// [ekey] 用于补上文件里没有的密钥（STag / MusicEx 格式）；
  /// [extHint] 是嗅探失败时的扩展名兜底（一般传源文件扩展名）。
  DecryptResult decrypt(
    Uint8List data, {
    String? ekey,
    String? inputName,
    String? extHint,
  }) {
    final log = <String>[];
    if (data.isEmpty) {
      throw const QmcException('文件为空', code: kErrNotQmc);
    }

    final tailStart = data.length > 1024 ? data.length - 1024 : 0;
    final tail = Uint8List.sublistView(data, tailStart);

    FooterInfo? footer;
    try {
      footer = parseFooter(tail);
    } on FooterParseException catch (e) {
      log.add('尾部解析失败: ${e.message}');
    }

    if (footer != null) {
      log.add('检测到尾部: ${footer.type.label}，裁剪 ${footer.size} 字节');

      final keyStr = footer.ekey ?? ekey;
      if (keyStr != null) {
        if (footer.size > data.length) {
          throw const QmcException('尾部长度超过文件长度，文件可能已损坏');
        }
        final master = ekeyDecrypt(keyStr);
        log.add('主密钥长度: ${master.length} 字节（${master.length <= mapKeyMaxLen ? 'Map' : 'RC4'}）');
        final cipher = makeCipher(master);
        final audio = Uint8List.sublistView(data, 0, data.length - footer.size);
        final out = cipher.decrypt(audio, 0);
        var ext = detectAudioExtension(out);
        if (ext == 'bin') {
          ext = _fallbackExt(extHint, footer);
          log.add('警告: 解密结果未识别为音频，可能是旧密钥或文件损坏，按 $ext 输出');
        }
        return DecryptResult(
          bytes: out,
          extension: ext,
          footer: footer,
          log: log,
        );
      }

      // 有尾部但无密钥：先按 v1 试着解（少数文件确实能用静态密钥）
      final v1 = qmc1Transform(data, 0, v1StaticKey);
      final v1ext = detectAudioExtension(v1);
      if (v1ext != 'bin') {
        log.add('按 v1 静态密钥解密成功');
        return DecryptResult(
          bytes: v1,
          extension: v1ext,
          footer: footer,
          log: log,
        );
      }

      throw QmcException(
        '这个文件没有内嵌解密密钥（${footer.type.label} 格式），'
        '密钥只存在 QQ 音乐服务端或客户端本地库里。\n'
        '${footer.mediaMid != null ? 'media_mid: ${footer.mediaMid}\n' : ''}'
        '${footer.mediaFilename != null ? '文件名: ${footer.mediaFilename}\n' : ''}'
        '如果手机端下载过同一首歌，可以用它导出的密钥库补上；'
        '也可以在设置里手动填入 EKey。',
        code: kErrNoEmbeddedKey,
      );
    }

    // 没有尾部 → 旧版静态密钥
    final out = qmc1Transform(data, 0, v1StaticKey);
    final ext = detectAudioExtension(out);
    if (ext == 'bin') {
      throw const QmcException(
        '不是可识别的 QMC 文件（静态密钥解完不是音频）。\n'
        '可能原因：文件未下载完整、已被其它工具处理过，或格式暂不支持。',
        code: kErrNotQmc,
      );
    }
    log.add('按 v1 静态密钥解密成功');
    return DecryptResult(bytes: out, extension: ext, log: log);
  }

  /// 解密磁盘上的一个文件，把结果写到 [outputDir]，返回输出文件路径。
  Future<File> decryptFile(
    File input, {
    required Directory outputDir,
    String? ekey,
    String? outputExt,
  }) async {
    final data = await input.readAsBytes();
    final extHint = outputExt ?? _extOf(input.path);
    final result = decrypt(
      data,
      ekey: ekey,
      inputName: input.uri.pathSegments.last,
      extHint: extHint,
    );
    if (!await outputDir.exists()) {
      await outputDir.create(recursive: true);
    }
    final base = _baseNameOf(input.path);
    final target = File('${outputDir.path}${Platform.pathSeparator}$base.${result.extension}');
    await target.writeAsBytes(result.bytes, flush: true);
    return target;
  }

  String _fallbackExt(String? hint, FooterInfo? footer) {
    if (hint != null && hint.isNotEmpty) {
      final mapped = defaultExtMap[hint.toLowerCase()];
      if (mapped != null) return mapped;
      if (hint.toLowerCase() != 'bin') return hint.toLowerCase();
    }
    return 'bin';
  }

  static String _extOf(String path) {
    final name = _baseNameOf(path);
    final dot = name.lastIndexOf('.');
    return dot < 0 ? '' : name.substring(dot + 1).toLowerCase();
  }

  static String _baseNameOf(String path) {
    final sep = Platform.pathSeparator;
    final normalized = path.replaceAll('/', sep).replaceAll('\\', sep);
    final idx = normalized.lastIndexOf(sep);
    final name = idx < 0 ? normalized : normalized.substring(idx + 1);
    final dot = name.lastIndexOf('.');
    return dot <= 0 ? name : name.substring(0, dot);
  }
}
