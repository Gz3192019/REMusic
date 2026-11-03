/// Tencent 变种 TEA（tc_tea）的 CBC 解密。
///
/// 与标准 TEA 的差异在两处，都会影响正确性：
/// 1. 分组链接不是标准 CBC —— 每块先与 iv2 异或，解密后再与 iv1 异或，
///    然后 iv1 取密文块、iv2 取本轮 ECB 输出；
/// 2. 明文头里藏了 padding 长度（首字节低 3 位），尾部固定 7 个 0 字节。
library;

import 'dart:typed_data';

import 'constants.dart';

const int _m32 = 0xFFFFFFFF;

/// 一个 TEA 轮函数。
int _round(int value, int s, int k1, int k2) {
  final left = (((value << 4) & _m32) + k1) & _m32;
  final right = ((value >> 5) + k2) & _m32;
  final mid = (s + value) & _m32;
  return (left ^ mid ^ right) & _m32;
}

/// 对单个 8 字节块做 ECB 解密，返回新的 8 字节块。
Uint8List teaDecryptBlock(Uint8List block, List<int> k) {
  final bd = ByteData.sublistView(block);
  var y = bd.getUint32(0, Endian.big);
  var z = bd.getUint32(4, Endian.big);
  var s = (teaDelta * teaRounds) & _m32;
  for (var i = 0; i < teaRounds; i++) {
    z = (z - _round(y, s, k[2], k[3])) & _m32;
    y = (y - _round(z, s, k[0], k[1])) & _m32;
    s = (s - teaDelta) & _m32;
  }
  final out = Uint8List(8);
  final ob = ByteData.sublistView(out);
  ob.setUint32(0, y, Endian.big);
  ob.setUint32(4, z, Endian.big);
  return out;
}

Uint8List _xor8(Uint8List a, Uint8List b) {
  final out = Uint8List(8);
  for (var i = 0; i < 8; i++) {
    out[i] = a[i] ^ b[i];
  }
  return out;
}

/// tc_tea CBC 解密，返回去掉头尾 padding 的明文。
///
/// [key16] 必须是 16 字节；[cipher] 长度需为 8 的倍数且不少于 10。
Uint8List teaCbcDecrypt(Uint8List cipher, Uint8List key16) {
  if (key16.length != 16) {
    throw ArgumentError('TEA key 必须是 16 字节，实际 ${key16.length}');
  }
  if (cipher.length % 8 != 0 || cipher.length < 10) {
    throw ArgumentError('TEA 密文长度非法: ${cipher.length}');
  }
  final kb = ByteData.sublistView(key16);
  final k = <int>[
    kb.getUint32(0, Endian.big),
    kb.getUint32(4, Endian.big),
    kb.getUint32(8, Endian.big),
    kb.getUint32(12, Endian.big),
  ];

  var iv1 = Uint8List(8);
  var iv2 = Uint8List(8);
  final out = Uint8List(cipher.length);

  for (var off = 0; off < cipher.length; off += 8) {
    final block = Uint8List.sublistView(cipher, off, off + 8);
    final result = _xor8(block, iv2);
    final nextIv2 = teaDecryptBlock(result, k);
    final plain = _xor8(nextIv2, iv1);
    out.setRange(off, off + 8, plain);
    iv1 = Uint8List.fromList(block);
    iv2 = nextIv2;
  }

  final padSize = out[0] & 0x07;
  final start = 1 + padSize + teaSaltLen;
  final end = cipher.length - teaZeroLen;
  if (start > end) {
    throw ArgumentError('TEA padding 非法');
  }
  for (var i = end; i < out.length; i++) {
    if (out[i] != 0) {
      throw ArgumentError('TEA 尾部校验失败（不是 0 填充）');
    }
  }
  return Uint8List.sublistView(out, start, end).sublist(0);
}
