/// 解析 QMC 文件尾部的元数据块，判定加密版本、裁剪长度与 EKey。
///
/// 四代尾部格式，识别顺序不能乱（PcV1Legacy 是兜底，必须放最后）：
///   Android STag   → 只有元数据，密钥在服务端
///   Android QTag   → 内嵌 EKey，可离线解
///   PC MusicEx    → 只有元数据（客户端 ≥19.57），密钥不进磁盘
///   PC V1 Legacy  → 内嵌 EKey，经典 .mflac/.mgg
library;

import 'dart:convert';
import 'dart:typed_data';

enum FooterType {
  stag('STag'),
  qtag('QTag'),
  musicEx('PcV2MusicEx'),
  pcV1Legacy('PcV1Legacy');

  const FooterType(this.label);
  final String label;
}

class FooterInfo {
  const FooterInfo({
    required this.size,
    required this.type,
    this.ekey,
    this.resourceId,
    this.mediaMid,
    this.mediaFilename,
  });

  /// 需要从文件尾部裁掉的字节数（含尾部标识本身）。
  final int size;
  final FooterType type;

  /// 内嵌的 EKey 字符串；为 null 表示该文件没有内嵌密钥。
  final String? ekey;

  final int? resourceId;
  final String? mediaMid;
  final String? mediaFilename;

  bool get hasEmbeddedKey => ekey != null;

  @override
  String toString() =>
      'FooterInfo(type: ${type.label}, size: $size, hasKey: $hasEmbeddedKey)';
}

class FooterParseException implements Exception {
  const FooterParseException(this.message);
  final String message;
  @override
  String toString() => 'FooterParseException: $message';
}

bool _endsWith(Uint8List data, List<int> suffix) {
  if (data.length < suffix.length) return false;
  final start = data.length - suffix.length;
  for (var i = 0; i < suffix.length; i++) {
    if (data[start + i] != suffix[i]) return false;
  }
  return true;
}

const List<int> _stagTag = <int>[0x53, 0x54, 0x61, 0x67]; // 'STag'
const List<int> _qtagTag = <int>[0x51, 0x54, 0x61, 0x67]; // 'QTag'
const List<int> _musicExTag = <int>[
  0x6D, 0x75, 0x73, 0x69, 0x63, 0x65, 0x78, 0x00, // 'musicex\0'
];

bool _isBase64Text(List<int> s) {
  for (final c in s) {
    final ok = (c >= 0x41 && c <= 0x5A) || // A-Z
        (c >= 0x61 && c <= 0x7A) || // a-z
        (c >= 0x30 && c <= 0x39) || // 0-9
        c == 0x2B || // +
        c == 0x2F || // /
        c == 0x2D || // -（URL-safe，老版 Android 客户端会用）
        c == 0x5F || // _（URL-safe）
        c == 0x3D || // =
        c == 0x20 || // 空格
        c == 0x0A || c == 0x0D; // 导出工具带的换行
    if (!ok) return false;
  }
  return true;
}

int _be32(Uint8List b, int off) =>
    (b[off] << 24) | (b[off + 1] << 16) | (b[off + 2] << 8) | b[off + 3];

int _le32(Uint8List b, int off) =>
    b[off] | (b[off + 1] << 8) | (b[off + 2] << 16) | (b[off + 3] << 24);

String _readUtf16le(Uint8List data) {
  final sb = StringBuffer();
  for (var i = 0; i + 1 < data.length; i += 2) {
    if (data[i] == 0 && data[i + 1] == 0) break;
    if (data[i + 1] == 0 && data[i] > 0 && data[i] < 128) {
      sb.writeCharCode(data[i]);
    } else {
      break;
    }
  }
  return sb.toString();
}

/// 解析文件尾片段（建议传入最后 1024 字节）。
///
/// 无法识别为 QMC 尾部时返回 null —— 调用方应回退到 v1 静态密钥路径。
FooterInfo? parseFooter(Uint8List tail) {
  if (tail.length < 8) return null;

  if (_endsWith(tail, _stagTag)) {
    final footer = Uint8List.sublistView(tail, 0, tail.length - 4);
    if (footer.length < 4) throw const FooterParseException('STag 过短');
    final payload = Uint8List.sublistView(footer, 0, footer.length - 4);
    final payloadLen = _be32(footer, footer.length - 4);
    if (payloadLen > payload.length) {
      throw const FooterParseException('STag 长度不一致');
    }
    final csv = utf8.decode(
      payload.sublist(payload.length - payloadLen),
      allowMalformed: true,
    );
    final parts = csv.split(',').map((String s) => s.trim()).toList();
    // 老版 QQ 音乐的 STag 会多带一两个字段（音质 / 时间截），只取前三个。
    if (parts.length < 3) throw const FooterParseException('STag CSV 格式错误');
    final rid = int.tryParse(parts[0]);
    if (rid == null) throw FooterParseException('STag ID 非法: ${parts[0]}');
    return FooterInfo(
      size: payloadLen + 8,
      type: FooterType.stag,
      resourceId: rid,
      mediaMid: parts[2],
    );
  }

  if (_endsWith(tail, _qtagTag)) {
    final footer = Uint8List.sublistView(tail, 0, tail.length - 4);
    if (footer.length < 4) throw const FooterParseException('QTag 过短');
    final payload = Uint8List.sublistView(footer, 0, footer.length - 4);
    final payloadLen = _be32(footer, footer.length - 4);
    if (payloadLen > payload.length) {
      throw const FooterParseException('QTag 长度不一致');
    }
    final csvBytes = payload.sublist(payload.length - payloadLen);
    final csv = utf8.decode(csvBytes, allowMalformed: true);
    final parts = csv.split(',').map((String s) => s.trim()).toList();
    // 老版 Android/PC 客户端的 QTag 有 3 段与 4 段两种 CSV，
    // 版本字段也不总是 '2'；这里只要求「密钥 + id + 版本」三段在。
    if (parts.length < 3) throw const FooterParseException('QTag CSV 格式错误');
    final ekey = parts[0];
    final rid = int.tryParse(parts[1]);
    if (!_isBase64Text(ekey.codeUnits)) {
      throw const FooterParseException('QTag EKey 非法');
    }
    if (ekey.length < 16) {
      throw const FooterParseException('QTag EKey 过短');
    }
    return FooterInfo(
      size: payloadLen + 8,
      type: FooterType.qtag,
      ekey: ekey,
      resourceId: rid,
    );
  }

  if (_endsWith(tail, _musicExTag)) {
    final payload = Uint8List.sublistView(tail, 0, tail.length - 8);
    if (payload.length < 8) throw const FooterParseException('MusicEx 过短');
    final data = Uint8List.sublistView(payload, 0, payload.length - 4);
    final version = _le32(payload, payload.length - 4);
    if (version != 1) {
      throw FooterParseException('MusicEx 版本不支持: $version');
    }
    final payload2 = Uint8List.sublistView(data, 0, data.length - 4);
    final payloadLen = _le32(data, data.length - 4);
    if (payloadLen != 0xC0) {
      throw FooterParseException('MusicEx 长度非法: 0x${payloadLen.toRadixString(16)}');
    }
    final innerLen = payloadLen - 0x10;
    if (innerLen > payload2.length || innerLen < 172) {
      throw const FooterParseException('MusicEx 内部结构过短');
    }
    final inner = Uint8List.sublistView(payload2, payload2.length - innerLen);
    final mid = _readUtf16le(Uint8List.sublistView(inner, 12, 72));
    final filename = _readUtf16le(Uint8List.sublistView(inner, 72, 172));
    return FooterInfo(
      size: payloadLen,
      type: FooterType.musicEx,
      mediaMid: mid,
      mediaFilename: filename,
    );
  }

  // 兜底：PC V1 Legacy
  if (tail.length < 8) return null;
  final payload = Uint8List.sublistView(tail, 0, tail.length - 4);
  final payloadLen = _le32(tail, tail.length - 4);
  if (payloadLen > 0x500) return null; // 明显不是 EKey，可能是普通音频
  if (payloadLen == 0 || payloadLen > payload.length) return null;
  var ekeyBytes = payload.sublist(payload.length - payloadLen);
  final zero = ekeyBytes.indexOf(0);
  if (zero >= 0) ekeyBytes = ekeyBytes.sublist(0, zero);
  if (ekeyBytes.length < 16 || !_isBase64Text(ekeyBytes)) return null;
  return FooterInfo(
    size: payloadLen + 4,
    type: FooterType.pcV1Legacy,
    ekey: String.fromCharCodes(ekeyBytes),
  );
}
