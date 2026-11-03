/// 解密结果与格式枚举 —— 所有格式共用同一套输出类型。
library;

import 'dart:typed_data';

/// 已支持的加密家族。
enum UnlockFormat {
  qmc('QQ 音乐 QMC'),
  ncm('网易云 NCM'),
  kgm('酷狗 KGM'),
  vpr('酷狗 VPR'),
  xm('喜马拉雅 XM');

  const UnlockFormat(this.label);
  final String label;
}

/// 一次解密的产物。
class UnlockResult {
  const UnlockResult({
    required this.bytes,
    required this.extension,
    required this.format,
    this.log = const <String>[],
    this.footer,
    this.cover,
    this.metadata,
  });

  final Uint8List bytes;

  /// 真实音频格式（由字节嗅探得出，不是源文件扩展名）。
  final String extension;

  final UnlockFormat format;

  /// 人读的处理日志，UI 可以直接展示。
  final List<String> log;

  /// QMC 的尾部信息（`FooterInfo`），其它格式为 null。
  final Object? footer;

  /// 封面图（NCM 内嵌，其它格式为 null）。
  final Uint8List? cover;

  /// 曲目元数据（NCM 的 163key 原文等）。
  final Map<String, Object?>? metadata;

  int get byteLength => bytes.length;
}
