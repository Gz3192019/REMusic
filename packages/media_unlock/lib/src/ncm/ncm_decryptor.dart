/// 网易云音乐 .ncm 解密。
///
/// 容器结构：
///   "CTENFDAM" + 2 字节版本
///   LE32 keyLen       + keyBlob XOR 0x64   ← AES-128-ECB 密文
///   LE32 metaLen      + metaBlob XOR 0x63  ← 歌曲信息 JSON 的 base64
///   4 字节 CRC32 + 1 字节空隙
///   LE32 coverSpace   + LE32 coverLen      + 封面数据（补齐到 coverSpace）
///   音频（RC4 密钥流异或）
///
/// 主密钥 = AES-128-ECB(coreKey, keyBlob) 去掉 PKCS7 填充后取 [17:]，
/// 那 17 字节是 `neteasecloudmusic`；剩下的才是 RC4 密钥。
library;

import 'dart:convert';
import 'dart:typed_data';

import '../core/aes.dart';

/// 网易云客户端的固定 core key，ASCII = "hzHRAmso5kInbaxW"。
const List<int> ncmCoreKey = <int>[
  0x68, 0x7A, 0x48, 0x52, 0x41, 0x6D, 0x73, 0x6F,
  0x35, 0x6B, 0x49, 0x6E, 0x62, 0x61, 0x78, 0x57,
];

const List<int> _ncmMagic = <int>[0x43, 0x54, 0x45, 0x4E, 0x46, 0x44, 0x41, 0x4D]; // CTENFDAM

class NcmResult {
  const NcmResult({
    required this.audio,
    required this.masterKey,
    this.cover,
    this.metaJson,
  });

  final Uint8List audio;
  final Uint8List masterKey;
  final Uint8List? cover;
  final String? metaJson;
}

bool looksLikeNcm(Uint8List data) {
  if (data.length < 10) return false;
  for (var i = 0; i < _ncmMagic.length; i++) {
    if (data[i] != _ncmMagic[i]) return false;
  }
  return true;
}

int _le32(Uint8List b, int off) =>
    b[off] | (b[off + 1] << 8) | (b[off + 2] << 16) | (b[off + 3] << 24);

/// 生成 256 字节 RC4 密钥流（网易云变体：状态仍是 256，但 PRGA 起点偏移 1）。
Uint8List ncmKeyStream(List<int> key) {
  if (key.isEmpty) throw ArgumentError('NCM 主密钥不能为空');
  final s = Uint8List(256);
  for (var i = 0; i < 256; i++) {
    s[i] = i;
  }
  var j = 0;
  for (var i = 0; i < 256; i++) {
    j = (j + s[i] + key[i % key.length]) & 0xFF;
    final t = s[i];
    s[i] = s[j];
    s[j] = t;
  }
  final ks = Uint8List(256);
  for (var i = 1; i <= 256; i++) {
    final ii = i & 0xFF;
    final si = s[ii];
    final sj = s[(ii + si) & 0xFF];
    ks[i - 1] = s[(si + sj) & 0xFF];
  }
  return ks;
}

NcmResult decryptNcm(Uint8List data) {
  if (!looksLikeNcm(data)) {
    throw const FormatException('不是 NCM 文件');
  }
  var pos = 10;
  int readLen() {
    if (pos + 4 > data.length) throw const FormatException('NCM 头部被截断');
    final v = _le32(data, pos);
    pos += 4;
    if (v < 0 || pos + v > data.length) {
      throw const FormatException('NCM 长度字段越界');
    }
    return v;
  }

  final keyLen = readLen();
  final keyBlob = Uint8List(keyLen);
  for (var i = 0; i < keyLen; i++) {
    keyBlob[i] = data[pos + i] ^ 0x64;
  }
  pos += keyLen;

  final metaLen = readLen();
  final metaBlob = Uint8List(metaLen);
  for (var i = 0; i < metaLen; i++) {
    metaBlob[i] = data[pos + i] ^ 0x63;
  }
  pos += metaLen;

  String? metaJson;
  if (metaLen > 22) {
    try {
      // 结构是 "163 key(Don't modify):" + base64(AES-CBC(json))；这里只留原始串
      metaJson = utf8.decode(metaBlob, allowMalformed: true);
    } catch (_) {
      metaJson = null;
    }
  }

  // 4 字节 CRC32 + 1 字节空隙
  pos += 5;
  final coverSpace = readLen();
  final coverLen = readLen();
  final coverOff = pos;
  pos += coverSpace;
  if (pos > data.length) throw const FormatException('NCM 封面区越界');

  final masterRaw = pkcs7Unpad(aesEcbDecrypt(ncmCoreKey, keyBlob));
  if (masterRaw.length <= 17) {
    throw const FormatException('NCM 主密钥长度异常');
  }
  final master = Uint8List.sublistView(masterRaw, 17);

  final ks = ncmKeyStream(master);
  final audioIn = Uint8List.sublistView(data, pos);
  final audio = Uint8List(audioIn.length);
  for (var i = 0; i < audioIn.length; i++) {
    audio[i] = audioIn[i] ^ ks[i & 0xFF];
  }

  return NcmResult(
    audio: audio,
    masterKey: master,
    cover: coverLen > 0
        ? Uint8List.sublistView(data, coverOff, coverOff + coverLen)
        : null,
    metaJson: metaJson,
  );
}
