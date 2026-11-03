/// 酷狗 .kgm / .kgma / .vpr 解密。
///
/// 容器：16 字节 magic + LE32 音频起点 + LE32 版本 + LE32 key slot
///       + 16 字节 fileKey + 16 字节 masterKey，音频从音频起点开始。
///
/// 每个字节：plain = T(maskV2(i) ^ enc ^ fileKey[i % 17])，VPR 再多异或一个 vprKey。
/// 其中 T(x) = x ^ ((x & 0x0F) << 4)，是三张固定掩码表算出来的。
library;

import 'dart:typed_data';

import 'kgm_tables.dart';

class KgmResult {
  const KgmResult({required this.audio, required this.isVpr});
  final Uint8List audio;
  final bool isVpr;
}

bool _startsWith(Uint8List data, List<int> prefix) {
  if (data.length < prefix.length) return false;
  for (var i = 0; i < prefix.length; i++) {
    if (data[i] != prefix[i]) return false;
  }
  return true;
}

bool looksLikeKgm(Uint8List data) =>
    _startsWith(data, kgmMagic) || _startsWith(data, vprMagic);

int _le32(Uint8List b, int off) =>
    b[off] | (b[off + 1] << 8) | (b[off + 2] << 16) | (b[off + 3] << 24);

/// maskV1：按每 8 位一段逐层异或两张表。
int _maskV1(int offset) {
  var o = offset;
  var v = 0;
  while (o >= 0x11) {
    v ^= kgmTable1[o % kgmTableSize];
    o >>= 4;
    v ^= kgmTable2[o % kgmTableSize];
    o >>= 4;
  }
  return v;
}

int _lowerHalfXor(int x) => x ^ ((x & 0x0F) << 4);

/// KGM 版本解密。0 偏移是「音频数据的第一个字节」，不是文件绝对偏移。
Uint8List decryptKgm(Uint8List data) {
  if (!looksLikeKgm(data)) {
    throw const FormatException('不是 KGM/VPR 文件');
  }
  if (data.length < 0x3C) {
    throw const FormatException('文件过短，不是完整 KGM 容器');
  }
  final isVpr = _startsWith(data, vprMagic);
  final headerLen = _le32(data, 0x10);
  if (headerLen < 0x3C || headerLen > data.length) {
    throw FormatException('KGM 音频起点非法: $headerLen');
  }

  final key17 = Uint8List(17);
  key17.setRange(0, 16, Uint8List.sublistView(data, 0x1C, 0x2C));
  key17[16] = 0;

  final src = Uint8List.sublistView(data, headerLen);
  final out = Uint8List(src.length);

  // 每 16 字节共享同一个 maskV1(i >> 4)，这样就不必逐字节回溯，
  // 30MB 文件从「几十秒」降到毫秒级。
  var i = 0;
  while (i < src.length) {
    final m1 = _maskV1(i >> 4);
    final end = i + 16 > src.length ? src.length : i + 16;
    for (var k = i; k < end; k++) {
      var x = kgmTableV2[k % kgmTableSize] ^ m1;
      x ^= src[k];
      x ^= key17[k % 17];
      var plain = _lowerHalfXor(x);
      if (isVpr) plain ^= kgmVprKey[k % 17];
      out[k] = plain;
    }
    i = end;
  }
  return out;
}
