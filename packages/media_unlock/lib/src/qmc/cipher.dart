/// QMC 的两种流密码：Map（短密钥）与 RC4（长密钥）。
///
/// 二者本质都是逐字节异或，因此加解密同一个函数。
library;

import 'dart:math' as math;
import 'dart:typed_data';

import 'constants.dart';

/// QMC 流密码统一接口。
abstract class QmcCipher {
  /// 解密 [data]，[offset] 是该段数据在文件中的绝对偏移（分段算法依赖它）。
  Uint8List decrypt(Uint8List data, [int offset = 0]);
}

/// 按 QMC1 规则用 128 字节密钥流异或。
///
/// 注意 Rust 的边界语义：偏移 ≤ 0x7FFF 时索引是 `offset % 128`；
/// 一旦超过 0x7FFF，先对 0x7FFF 取模再取索引 —— 也就是偏移 0x8000 用的是
/// key[1] 而不是 key[0]，写错这里前 32KB 之后的音频会全部变成噪声。
Uint8List qmc1Transform(Uint8List data, int offset, List<int> key) {
  final out = Uint8List.fromList(data);
  final total = out.length;
  var pos = offset;
  var i = 0;
  while (i < total) {
    int take;
    int phase;
    if (pos <= v1OffsetBoundary) {
      take = math.min(0x8000 - pos, total - i);
      phase = pos % v1KeySize;
    } else {
      final r = pos % v1OffsetBoundary;
      take = math.min(v1OffsetBoundary - r, total - i);
      phase = r % v1KeySize;
    }
    var kk = phase;
    for (var j = 0; j < take; j++) {
      out[i + j] ^= key[kk];
      kk = (kk + 1) & (v1KeySize - 1);
    }
    i += take;
    pos += take;
  }
  return out;
}

/// 把任意长度的长密钥压成 128 字节。
Uint8List keyCompress(List<int> longKey) {
  final n = longKey.length;
  if (n == 0) {
    throw ArgumentError('Map 密钥为空');
  }
  final out = Uint8List(v1KeySize);
  for (var i = 0; i < v1KeySize; i++) {
    final idx = (i * i + 71214) % n;
    final k = longKey[idx];
    final shift = (idx + 4) % 8;
    out[i] = ((k << shift) | (k >> shift)) & 0xFF;
  }
  return out;
}

/// RC4 的哈希，用于推导每段的跳过长度。故意用 double 复现 Rust 的 f64 运算。
double qmc2Hash(List<int> key) {
  var h = 1;
  for (final v in key) {
    if (v == 0) continue;
    final nxt = (h * v) & 0xFFFFFFFF;
    if (nxt == 0 || nxt <= h) break;
    h = nxt;
  }
  return h.toDouble();
}

int getSegmentKey(int id, int seed, double hash) {
  if (seed == 0) return 0;
  final denom = (id + 1) * seed;
  return (hash / denom * 100.0).truncate();
}

/// 短密钥（1..300 字节）密码。
class MapCipher implements QmcCipher {
  MapCipher(List<int> masterKey) : _key = keyCompress(masterKey);

  final Uint8List _key;

  @override
  Uint8List decrypt(Uint8List data, [int offset = 0]) =>
      qmc1Transform(data, offset, _key);
}

/// 改造版 RC4：状态长度等于密钥长度（不是 256），状态项是 u8 会溢出回绕。
class _Rc4State {
  _Rc4State(List<int> key)
      : n = key.length,
        state = Uint8List(key.length) {
    for (var i = 0; i < n; i++) {
      state[i] = i & 0xFF;
    }
    var j = 0;
    for (var i = 0; i < n; i++) {
      j = (j + state[i] + key[i % n]) % n;
      final t = state[i];
      state[i] = state[j];
      state[j] = t;
    }
  }

  final int n;
  final Uint8List state;
  int i = 0;
  int j = 0;

  int generate() {
    i = (i + 1) % n;
    j = (j + state[i]) % n;
    final t = state[i];
    state[i] = state[j];
    state[j] = t;
    return state[(state[i] + state[j]) % n];
  }
}

/// 长密钥（>300 字节）密码，按 0x80 / 0x1400 分段。
class Rc4Cipher implements QmcCipher {
  Rc4Cipher(List<int> masterKey)
      : key = Uint8List.fromList(masterKey),
        hash = qmc2Hash(masterKey) {
    final rc4 = _Rc4State(key);
    keyStream = Uint8List(rc4StreamCacheSize);
    for (var i = 0; i < keyStream.length; i++) {
      keyStream[i] = rc4.generate();
    }
  }

  final Uint8List key;
  final double hash;
  late final Uint8List keyStream;

  @override
  Uint8List decrypt(Uint8List data, [int offset = 0]) {
    final out = Uint8List.fromList(data);
    final n = out.length;
    if (n == 0) return out;
    var pos = offset;
    var start = 0;

    if (pos < rc4FirstSegmentSize) {
      final take = math.min(rc4FirstSegmentSize - pos, n - start);
      _firstSegment(out, start, take, pos);
      start += take;
      pos += take;
    }
    if (start < n && pos % rc4OtherSegmentSize != 0) {
      final take = math.min(rc4OtherSegmentSize - (pos % rc4OtherSegmentSize), n - start);
      if (take > 0) {
        _otherSegment(out, start, take, pos);
        start += take;
        pos += take;
      }
    }
    while (start < n) {
      final take = math.min(rc4OtherSegmentSize, n - start);
      _otherSegment(out, start, take, pos);
      start += take;
      pos += take;
    }
    return out;
  }

  void _firstSegment(Uint8List buf, int start, int length, int offset) {
    final n = key.length;
    for (var j = 0; j < length; j++) {
      final o = offset + j;
      final idx = getSegmentKey(o, key[o % n], hash) % n;
      buf[start + j] ^= key[idx];
    }
  }

  void _otherSegment(Uint8List buf, int start, int length, int offset) {
    final n = key.length;
    final segId = offset ~/ rc4OtherSegmentSize;
    final blockOff = offset % rc4OtherSegmentSize;
    final seed = key[segId % n];
    final skip = getSegmentKey(segId, seed, hash) & 0x1FF;
    final ks = keyStream;
    final base = skip + blockOff;
    for (var j = 0; j < length; j++) {
      buf[start + j] ^= ks[base + j];
    }
  }
}

/// 按主密钥长度选择密码实现。
QmcCipher makeCipher(List<int> masterKey) {
  if (masterKey.isEmpty) {
    throw ArgumentError('主密钥为空');
  }
  if (masterKey.length <= mapKeyMaxLen) {
    return MapCipher(masterKey);
  }
  return Rc4Cipher(masterKey);
}
