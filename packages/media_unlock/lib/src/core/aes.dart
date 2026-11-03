/// AES 分组密码 + CBC/ECB 模式（纯 Dart）。
///
/// 为什么不引第三方包：这里只需要 AES 分组运算，而 FIPS-197 有官方测试向量，
/// 自己写能逐条验证；引一个加密库反而多一层不确定。网易云 NCM 要用 AES-128-ECB，
/// 喜马拉雅 XM 要用 AES-256-CBC 与 AES-192-CBC。
library;

import 'dart:typed_data';

const List<int> _sbox = <int>[
  0x63, 0x7c, 0x77, 0x7b, 0xf2, 0x6b, 0x6f, 0xc5, 0x30, 0x01, 0x67, 0x2b, 0xfe, 0xd7, 0xab, 0x76,
  0xca, 0x82, 0xc9, 0x7d, 0xfa, 0x59, 0x47, 0xf0, 0xad, 0xd4, 0xa2, 0xaf, 0x9c, 0xa4, 0x72, 0xc0,
  0xb7, 0xfd, 0x93, 0x26, 0x36, 0x3f, 0xf7, 0xcc, 0x34, 0xa5, 0xe5, 0xf1, 0x71, 0xd8, 0x31, 0x15,
  0x04, 0xc7, 0x23, 0xc3, 0x18, 0x96, 0x05, 0x9a, 0x07, 0x12, 0x80, 0xe2, 0xeb, 0x27, 0xb2, 0x75,
  0x09, 0x83, 0x2c, 0x1a, 0x1b, 0x6e, 0x5a, 0xa0, 0x52, 0x3b, 0xd6, 0xb3, 0x29, 0xe3, 0x2f, 0x84,
  0x53, 0xd1, 0x00, 0xed, 0x20, 0xfc, 0xb1, 0x5b, 0x6a, 0xcb, 0xbe, 0x39, 0x4a, 0x4c, 0x58, 0xcf,
  0xd0, 0xef, 0xaa, 0xfb, 0x43, 0x4d, 0x33, 0x85, 0x45, 0xf9, 0x02, 0x7f, 0x50, 0x3c, 0x9f, 0xa8,
  0x51, 0xa3, 0x40, 0x8f, 0x92, 0x9d, 0x38, 0xf5, 0xbc, 0xb6, 0xda, 0x21, 0x10, 0xff, 0xf3, 0xd2,
  0xcd, 0x0c, 0x13, 0xec, 0x5f, 0x97, 0x44, 0x17, 0xc4, 0xa7, 0x7e, 0x3d, 0x64, 0x5d, 0x19, 0x73,
  0x60, 0x81, 0x4f, 0xdc, 0x22, 0x2a, 0x90, 0x88, 0x46, 0xee, 0xb8, 0x14, 0xde, 0x5e, 0x0b, 0xdb,
  0xe0, 0x32, 0x3a, 0x0a, 0x49, 0x06, 0x24, 0x5c, 0xc2, 0xd3, 0xac, 0x62, 0x91, 0x95, 0xe4, 0x79,
  0xe7, 0xc8, 0x37, 0x6d, 0x8d, 0xd5, 0x4e, 0xa9, 0x6c, 0x56, 0xf4, 0xea, 0x65, 0x7a, 0xae, 0x08,
  0xba, 0x78, 0x25, 0x2e, 0x1c, 0xa6, 0xb4, 0xc6, 0xe8, 0xdd, 0x74, 0x1f, 0x4b, 0xbd, 0x8b, 0x8a,
  0x70, 0x3e, 0xb5, 0x66, 0x48, 0x03, 0xf6, 0x0e, 0x61, 0x35, 0x57, 0xb9, 0x86, 0xc1, 0x1d, 0x9e,
  0xe1, 0xf8, 0x98, 0x11, 0x69, 0xd9, 0x8e, 0x94, 0x9b, 0x1e, 0x87, 0xe9, 0xce, 0x55, 0x28, 0xdf,
  0x8c, 0xa1, 0x89, 0x0d, 0xbf, 0xe6, 0x42, 0x68, 0x41, 0x99, 0x2d, 0x0f, 0xb0, 0x54, 0xbb, 0x16,
];

final Uint8List _invSbox = () {
  final b = Uint8List(256);
  for (var i = 0; i < 256; i++) {
    b[_sbox[i]] = i;
  }
  return b;
}();

const List<int> _rcon = <int>[
  0x00, 0x01, 0x02, 0x04, 0x08, 0x10, 0x20, 0x40, 0x80, 0x1b, 0x36, 0x6c, 0xd8, 0xab, 0x4d,
];

int _xtime(int x) => ((x << 1) ^ ((x & 0x80) != 0 ? 0x1b : 0)) & 0xFF;

int _mul(int a, int b) {
  var result = 0;
  var x = a;
  var y = b;
  for (var i = 0; i < 8; i++) {
    if (y & 1 != 0) result ^= x;
    x = _xtime(x);
    y >>= 1;
  }
  return result & 0xFF;
}

/// 一个 AES 实例（密钥已扩展）。
class Aes {
  Aes(List<int> key) : _rounds = _validateAndRounds(key) {
    _roundKeys = _expandKey(Uint8List.fromList(key), _rounds);
    _words = _toWords(_roundKeys);
    _decWords = _buildDecryptWords(_words, _rounds);
    _initTables();
  }

  static int _validateAndRounds(List<int> key) {
    switch (key.length) {
      case 16:
        return 10;
      case 24:
        return 12;
      case 32:
        return 14;
      default:
        throw ArgumentError('AES 密钥长度必须是 16/24/32 字节，实际 ${key.length}');
    }
  }

  final int _rounds;
  late final Uint8List _roundKeys; // (Nr+1) * 16 字节
  late final Uint32List _words; // (Nr+1) * 4 个 32 位字
  late final Uint32List _decWords; // 等效逆密码用的轮密钥

  int get blockSize => 16;

  static Uint8List _expandKey(Uint8List key, int rounds) {
    final nk = key.length ~/ 4;
    final total = 4 * (rounds + 1);
    final w = Uint8List(total * 4);
    w.setRange(0, key.length, key);
    final temp = Uint8List(4);
    for (var i = nk; i < total; i++) {
      temp.setRange(0, 4, w.sublist((i - 1) * 4, i * 4));
      if (i % nk == 0) {
        // RotWord + SubWord + Rcon
        final t0 = temp[0];
        temp[0] = _sbox[temp[1]] ^ _rcon[i ~/ nk];
        temp[1] = _sbox[temp[2]];
        temp[2] = _sbox[temp[3]];
        temp[3] = _sbox[t0];
      } else if (nk > 6 && i % nk == 4) {
        for (var j = 0; j < 4; j++) {
          temp[j] = _sbox[temp[j]];
        }
      }
      for (var j = 0; j < 4; j++) {
        w[i * 4 + j] = w[(i - nk) * 4 + j] ^ temp[j];
      }
    }
    return w;
  }

  void _addRoundKey(Uint8List s, int round) {
    final base = round * 16;
    for (var i = 0; i < 16; i++) {
      s[i] ^= _roundKeys[base + i];
    }
  }

  /// state 是列主序：s[row + 4*col]
  void _subBytes(Uint8List s) {
    for (var i = 0; i < 16; i++) {
      s[i] = _sbox[s[i]];
    }
  }


  void _shiftRows(Uint8List s) {
    for (var r = 1; r < 4; r++) {
      final row = <int>[s[r], s[r + 4], s[r + 8], s[r + 12]];
      for (var c = 0; c < 4; c++) {
        s[r + 4 * c] = row[(c + r) % 4];
      }
    }
  }


  void _mixColumns(Uint8List s) {
    for (var c = 0; c < 4; c++) {
      final i = 4 * c;
      final a0 = s[i], a1 = s[i + 1], a2 = s[i + 2], a3 = s[i + 3];
      s[i] = _mul(a0, 2) ^ _mul(a1, 3) ^ a2 ^ a3;
      s[i + 1] = a0 ^ _mul(a1, 2) ^ _mul(a2, 3) ^ a3;
      s[i + 2] = a0 ^ a1 ^ _mul(a2, 2) ^ _mul(a3, 3);
      s[i + 3] = _mul(a0, 3) ^ a1 ^ a2 ^ _mul(a3, 2);
    }
  }


  /// 加密一个 16 字节分组。
  Uint8List encryptBlock(Uint8List input) {
    if (input.length != 16) throw ArgumentError('分组长度必须是 16 字节');
    final s = Uint8List.fromList(input);
    _addRoundKey(s, 0);
    for (var round = 1; round <= _rounds; round++) {
      _subBytes(s);
      _shiftRows(s);
      if (round != _rounds) _mixColumns(s);
      _addRoundKey(s, round);
    }
    return s;
  }

  /// 解密一个 16 字节分组。
  ///
  /// 用「等效逆密码」+ Td 查表实现：逐字节查表版本只有 0.7 MB/s，
  /// 解一首 20 MB 的有声书要半分钟，换成查表后是两位数的 MB/s。
  Uint8List decryptBlock(Uint8List input) {
    if (input.length != 16) throw ArgumentError('分组长度必须是 16 字节');
    final bd = ByteData.sublistView(input);
    final dk = _decWords;
    var s0 = bd.getUint32(0, Endian.big) ^ dk[_rounds * 4];
    var s1 = bd.getUint32(4, Endian.big) ^ dk[_rounds * 4 + 1];
    var s2 = bd.getUint32(8, Endian.big) ^ dk[_rounds * 4 + 2];
    var s3 = bd.getUint32(12, Endian.big) ^ dk[_rounds * 4 + 3];

    final td0 = _tTd0!, td1 = _tTd1!, td2 = _tTd2!, td3 = _tTd3!;
    for (var r = _rounds - 1; r >= 1; r--) {
      final base = r * 4;
      final t0 = td0[(s0 >> 24) & 0xFF] ^
          td1[(s3 >> 16) & 0xFF] ^
          td2[(s2 >> 8) & 0xFF] ^
          td3[s1 & 0xFF] ^
          dk[base];
      final t1 = td0[(s1 >> 24) & 0xFF] ^
          td1[(s0 >> 16) & 0xFF] ^
          td2[(s3 >> 8) & 0xFF] ^
          td3[s2 & 0xFF] ^
          dk[base + 1];
      final t2 = td0[(s2 >> 24) & 0xFF] ^
          td1[(s1 >> 16) & 0xFF] ^
          td2[(s0 >> 8) & 0xFF] ^
          td3[s3 & 0xFF] ^
          dk[base + 2];
      final t3 = td0[(s3 >> 24) & 0xFF] ^
          td1[(s2 >> 16) & 0xFF] ^
          td2[(s1 >> 8) & 0xFF] ^
          td3[s0 & 0xFF] ^
          dk[base + 3];
      s0 = t0;
      s1 = t1;
      s2 = t2;
      s3 = t3;
    }

    final si = _invSbox;
    final o0 = ((si[(s0 >> 24) & 0xFF] << 24) |
            (si[(s3 >> 16) & 0xFF] << 16) |
            (si[(s2 >> 8) & 0xFF] << 8) |
            si[s1 & 0xFF]) ^
        dk[0];
    final o1 = ((si[(s1 >> 24) & 0xFF] << 24) |
            (si[(s0 >> 16) & 0xFF] << 16) |
            (si[(s3 >> 8) & 0xFF] << 8) |
            si[s2 & 0xFF]) ^
        dk[1];
    final o2 = ((si[(s2 >> 24) & 0xFF] << 24) |
            (si[(s1 >> 16) & 0xFF] << 16) |
            (si[(s0 >> 8) & 0xFF] << 8) |
            si[s3 & 0xFF]) ^
        dk[2];
    final o3 = ((si[(s3 >> 24) & 0xFF] << 24) |
            (si[(s2 >> 16) & 0xFF] << 16) |
            (si[(s1 >> 8) & 0xFF] << 8) |
            si[s0 & 0xFF]) ^
        dk[3];

    final out = Uint8List(16);
    final ob = ByteData.sublistView(out);
    ob.setUint32(0, o0, Endian.big);
    ob.setUint32(4, o1, Endian.big);
    ob.setUint32(8, o2, Endian.big);
    ob.setUint32(12, o3, Endian.big);
    return out;
  }

  static Uint32List _toWords(Uint8List keys) {
    final out = Uint32List(keys.length ~/ 4);
    final bd = ByteData.sublistView(keys);
    for (var i = 0; i < out.length; i++) {
      out[i] = bd.getUint32(i * 4, Endian.big);
    }
    return out;
  }

  /// 等效逆密码：中间轮的轮密钥要先过一遍 InvMixColumns。
  static Uint32List _buildDecryptWords(Uint32List words, int rounds) {
    final dk = Uint32List(words.length);
    dk.setRange(0, 4, words.sublist(0, 4));
    dk.setRange(rounds * 4, rounds * 4 + 4, words.sublist(rounds * 4, rounds * 4 + 4));
    for (var r = 1; r < rounds; r++) {
      for (var i = 0; i < 4; i++) {
        dk[r * 4 + i] = _invMixWord(words[r * 4 + i]);
      }
    }
    return dk;
  }

  static int _invMixWord(int w) {
    final a0 = (w >> 24) & 0xFF;
    final a1 = (w >> 16) & 0xFF;
    final a2 = (w >> 8) & 0xFF;
    final a3 = w & 0xFF;
    final b0 = _mul14[a0] ^ _mul11[a1] ^ _mul13[a2] ^ _mul9[a3];
    final b1 = _mul9[a0] ^ _mul14[a1] ^ _mul11[a2] ^ _mul13[a3];
    final b2 = _mul13[a0] ^ _mul9[a1] ^ _mul14[a2] ^ _mul11[a3];
    final b3 = _mul11[a0] ^ _mul13[a1] ^ _mul9[a2] ^ _mul14[a3];
    return (b0 << 24) | (b1 << 16) | (b2 << 8) | b3;
  }

  static void _initTables() {
    if (_tTd0 != null) return;
    final td0 = Uint32List(256);
    final td1 = Uint32List(256);
    final td2 = Uint32List(256);
    final td3 = Uint32List(256);
    for (var i = 0; i < 256; i++) {
      final s = _invSbox[i];
      final w = (_mul14[s] << 24) | (_mul9[s] << 16) | (_mul13[s] << 8) | _mul11[s];
      td0[i] = w;
      td1[i] = _rotr(w, 8);
      td2[i] = _rotr(w, 16);
      td3[i] = _rotr(w, 24);
    }
    _tTd0 = td0;
    _tTd1 = td1;
    _tTd2 = td2;
    _tTd3 = td3;
  }
}

int _rotr(int w, int n) => ((w >> n) | (w << (32 - n))) & 0xFFFFFFFF;

Uint32List? _tTd0;
Uint32List? _tTd1;
Uint32List? _tTd2;
Uint32List? _tTd3;

final Uint8List _mul9 = _mulTable(9);
final Uint8List _mul11 = _mulTable(11);
final Uint8List _mul13 = _mulTable(13);
final Uint8List _mul14 = _mulTable(14);

Uint8List _mulTable(int factor) {
  final t = Uint8List(256);
  for (var i = 0; i < 256; i++) {
    t[i] = _mul(i, factor);
  }
  return t;
}

/// ECB 解密（长度必须是 16 的倍数）。
Uint8List aesEcbDecrypt(List<int> key, Uint8List data) {
  final aes = Aes(key);
  final out = Uint8List(data.length);
  for (var off = 0; off + 16 <= data.length; off += 16) {
    final block = aes.decryptBlock(Uint8List.sublistView(data, off, off + 16));
    out.setRange(off, off + 16, block);
  }
  return out;
}

Uint8List aesEcbEncrypt(List<int> key, Uint8List data) {
  final aes = Aes(key);
  final out = Uint8List(data.length);
  for (var off = 0; off + 16 <= data.length; off += 16) {
    final block = aes.encryptBlock(Uint8List.sublistView(data, off, off + 16));
    out.setRange(off, off + 16, block);
  }
  return out;
}

/// CBC 解密，不处理 padding（由调用方按各格式的规则裁）。
Uint8List aesCbcDecrypt(List<int> key, Uint8List iv, Uint8List data) {
  if (iv.length != 16) throw ArgumentError('IV 必须是 16 字节');
  final aes = Aes(key);
  final out = Uint8List(data.length);
  var prev = Uint8List.fromList(iv);
  for (var off = 0; off + 16 <= data.length; off += 16) {
    final block = Uint8List.sublistView(data, off, off + 16);
    final plain = aes.decryptBlock(block);
    for (var i = 0; i < 16; i++) {
      out[off + i] = plain[i] ^ prev[i];
    }
    prev = Uint8List.fromList(block);
  }
  return out;
}

Uint8List aesCbcEncrypt(List<int> key, Uint8List iv, Uint8List data) {
  if (iv.length != 16) throw ArgumentError('IV 必须是 16 字节');
  final aes = Aes(key);
  final out = Uint8List(data.length);
  var prev = Uint8List.fromList(iv);
  for (var off = 0; off + 16 <= data.length; off += 16) {
    final block = Uint8List(16);
    for (var i = 0; i < 16; i++) {
      block[i] = data[off + i] ^ prev[i];
    }
    final cipher = aes.encryptBlock(block);
    out.setRange(off, off + 16, cipher);
    prev = cipher;
  }
  return out;
}

/// PKCS#7 填充。
Uint8List pkcs7Pad(Uint8List data, [int blockSize = 16]) {
  final pad = blockSize - data.length % blockSize;
  final out = Uint8List(data.length + pad)..setRange(0, data.length, data);
  for (var i = data.length; i < out.length; i++) {
    out[i] = pad;
  }
  return out;
}

/// 去 PKCS#7 填充；填充非法时抛 [FormatException]。
Uint8List pkcs7Unpad(Uint8List data, [int blockSize = 16]) {
  if (data.isEmpty || data.length % blockSize != 0) {
    throw const FormatException('PKCS7 数据长度非法');
  }
  final pad = data[data.length - 1];
  if (pad == 0 || pad > blockSize) {
    throw const FormatException('PKCS7 填充值非法');
  }
  for (var i = data.length - pad; i < data.length; i++) {
    if (data[i] != pad) throw const FormatException('PKCS7 填充不一致');
  }
  return Uint8List.sublistView(data, 0, data.length - pad);
}
