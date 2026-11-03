/// EKey → 主密钥（master key）。
///
/// EKey 是 QQ 音乐写在文件尾部的加密串，分两种形态：
/// * V1：单层 TEA，密钥由固定 simple_key 与 EKey 头 8 字节交错而成；
/// * V2：外层再套一层 TEA，解完去掉 NUL，再按 V1 解一次。
library;

import 'dart:convert';
import 'dart:math' as math;
import 'dart:typed_data';

import 'constants.dart';
import 'tea.dart';

/// 用 Float32 中转，复现 Rust `f32` 的舍入行为。
final Float32List _f32buf = Float32List(1);

double _f32(double v) {
  _f32buf[0] = v;
  return _f32buf[0];
}

/// Rust 侧 `make_simple_key::<8>()` 的等价实现。
List<int> _makeSimpleKey() {
  final step = _f32(0.1);
  final out = <int>[];
  for (var i = 0; i < 8; i++) {
    var v = _f32(106.0 + _f32(i * step));
    v = _f32(math.tan(v).abs());
    v = _f32(v * 100.0);
    // Rust 的 `as u8` 是饱和转换，不是回绕
    out.add(v.toInt().clamp(0, 255));
  }
  return out;
}

/// 固定 simple_key，值为 [105, 86, 70, 56, 43, 32, 21, 11]。
final List<int> ekeySimpleKey = _makeSimpleKey();

/// base64 解码，容忍缺失的 `=` 填充与首尾空白。
Uint8List _b64decode(String s) {
  var t = s.trim();
  final pad = (4 - t.length % 4) % 4;
  if (pad > 0) t = t + ('=' * pad);
  return base64.decode(t);
}

Uint8List _ekeyV1(String ekey) {
  final raw = _b64decode(ekey);
  if (raw.length < 8) {
    throw const FormatException('EKey 解码后不足 8 字节');
  }
  final header = raw.sublist(0, 8);
  final cipher = raw.sublist(8);
  final teaKey = Uint8List(16);
  for (var i = 0; i < 8; i++) {
    teaKey[i * 2] = ekeySimpleKey[i];
    teaKey[i * 2 + 1] = header[i];
  }
  final plain = teaCbcDecrypt(cipher, teaKey);
  final out = Uint8List(header.length + plain.length);
  out.setRange(0, 8, header);
  out.setRange(8, out.length, plain);
  return out;
}

/// 解密 EKey 得到主密钥。支持 V1 与 "QQMusic EncV2,Key:" 前缀的 V2。
Uint8List ekeyDecrypt(String ekey) {
  var e = ekey.trim();
  if (e.startsWith(ekeyV2Prefix)) {
    e = e.substring(ekeyV2Prefix.length);
    var payload = _b64decode(e);
    payload = teaCbcDecrypt(payload, Uint8List.fromList(ekeyV2Key1));
    payload = teaCbcDecrypt(payload, Uint8List.fromList(ekeyV2Key2));
    final zero = payload.indexOf(0);
    if (zero >= 0) payload = payload.sublist(0, zero);
    return _ekeyV1(String.fromCharCodes(payload));
  }
  return _ekeyV1(e);
}
