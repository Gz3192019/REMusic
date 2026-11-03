/// 喜马拉雅 .xm 解密。
///
/// 注意：`.xm` 是**喜马拉雅**的加密音频格式，不是虾米音乐（虾米 2021 年已停服，
/// 没有这套加密下载格式）。文件本身是一个带 ID3v2 头的容器：
///
///   [ID3v2 帧：TIT2/TRCK/TSRC/TSSE/TSIZ/...] + [密文(TSIZ 长度)] + [尾部明文]
///
/// 三段解密：
///   1. AES-256-CBC，固定 key，IV 取 TSRC(ISRC) 的 hex；解完只取开头的可打印 ASCII
///   2. 该 ASCII 是 base64 → 解码 → AES-192-CBC（key 由 TRCK 补 padding 得出）→ 去 PKCS7
///   3. base64(TSSE + 上一步结果) → 音频，再拼回文件尾部剩余字节
library;

import 'dart:convert';
import 'dart:typed_data';

import '../core/aes.dart';

const String _xmStage1KeyStr = 'ximalayaximalayaximalayaximalaya';
const String xmKeyPadding = '123456781234567812345678';

class XmResult {
  const XmResult({required this.audio, required this.frames});
  final Uint8List audio;
  final Map<String, String> frames;
}

bool looksLikeXm(Uint8List data) {
  if (data.length < 20) return false;
  if (data[0] != 0x49 || data[1] != 0x44 || data[2] != 0x33) return false; // ID3
  try {
    final frames = _readId3Frames(data).frames;
    // 必须同时有长度与加密技术字段，否则就是普通 MP3 而不是 .xm
    return frames.containsKey('TSIZ') &&
        frames.containsKey('TSSE') &&
        (frames.containsKey('TRCK') || frames.containsKey('TRSN'));
  } catch (_) {
    return false;
  }
}

class _Id3 {
  const _Id3(this.frames, this.totalSize);
  final Map<String, String> frames;
  final int totalSize;
}

int _syncSafe(Uint8List b, int off) {
  for (var i = 0; i < 4; i++) {
    if (b[off + i] & 0x80 != 0) {
      throw const FormatException('ID3 长度字段非法');
    }
  }
  return (b[off] << 21) | (b[off + 1] << 14) | (b[off + 2] << 7) | b[off + 3];
}

String _decodeText(Uint8List content) {
  if (content.isEmpty) return '';
  final enc = content[0];
  final body = Uint8List.sublistView(content, 1);
  switch (enc) {
    case 1: // UTF-16 带 BOM
      if (body.length >= 2 && body[0] == 0xFF && body[1] == 0xFE) {
        return _utf16(body.sublist(2), little: true);
      }
      if (body.length >= 2 && body[0] == 0xFE && body[1] == 0xFF) {
        return _utf16(body.sublist(2), little: false);
      }
      return _utf16(body, little: true);
    case 2:
      return _utf16(body, little: false);
    case 3:
      return utf8.decode(body, allowMalformed: true);
    default:
      return latin1.decode(body, allowInvalid: true);
  }
}

String _utf16(Uint8List b, {required bool little}) {
  final codes = <int>[];
  for (var i = 0; i + 1 < b.length; i += 2) {
    final c = little ? (b[i] | (b[i + 1] << 8)) : ((b[i] << 8) | b[i + 1]);
    if (c == 0) break;
    codes.add(c);
  }
  return String.fromCharCodes(codes);
}

_Id3 _readId3Frames(Uint8List data) {
  if (data.length < 10 || data[0] != 0x49 || data[1] != 0x44 || data[2] != 0x33) {
    throw const FormatException('没有 ID3v2 头');
  }
  final version = data[3];
  final flags = data[5];
  final tagSize = _syncSafe(data, 6);
  var headerSize = 10 + tagSize;
  if (version >= 4 && (flags & 0x10) != 0) headerSize += 10; // footer
  if (headerSize > data.length) {
    throw const FormatException('ID3 长度超过文件');
  }

  final frames = <String, String>{};
  var pos = 10;
  while (pos + 10 <= 10 + tagSize) {
    if (data[pos] == 0) break;
    final id = String.fromCharCodes(data.sublist(pos, pos + 4));
    final size = version >= 4
        ? _syncSafe(data, pos + 4)
        : (data[pos + 4] << 24) |
            (data[pos + 5] << 16) |
            (data[pos + 6] << 8) |
            data[pos + 7];
    if (size <= 0 || pos + 10 + size > data.length) break;
    frames[id] = _decodeText(
      Uint8List.sublistView(data, pos + 10, pos + 10 + size),
    );
    pos += 10 + size;
  }
  return _Id3(frames, headerSize);
}

Uint8List _printablePrefix(Uint8List data) {
  for (var i = 0; i < data.length; i++) {
    final b = data[i];
    if (b < 0x20 || b > 0x7E) return Uint8List.sublistView(data, 0, i);
  }
  return data;
}

Uint8List _ivFromHex(String text) {
  final t = text.trim();
  if (t.isEmpty) return Uint8List(16);
  if (t.length >= 32 && RegExp(r'^[0-9a-fA-F]+$').hasMatch(t)) {
    final out = Uint8List(16);
    for (var i = 0; i < 16; i++) {
      out[i] = int.parse(t.substring(i * 2, i * 2 + 2), radix: 16);
    }
    return out;
  }
  // 退化为取前 16 字节 UTF-8 并补零
  final raw = utf8.encode(t);
  final out = Uint8List(16);
  out.setRange(0, raw.length > 16 ? 16 : raw.length, raw);
  return out;
}

Uint8List decryptXm(Uint8List data) {
  final id3 = _readId3Frames(data);
  final frames = id3.frames;
  final tsiz = int.tryParse(frames['TSIZ'] ?? '');
  if (tsiz == null || tsiz <= 0) {
    throw const FormatException('XM 缺少 TSIZ（密文长度）');
  }
  if (id3.totalSize + tsiz > data.length) {
    throw const FormatException('XM 密文长度越界');
  }

  final enc = Uint8List.sublistView(data, id3.totalSize, id3.totalSize + tsiz);
  final rest = Uint8List.sublistView(data, id3.totalSize + tsiz);

  final iv1 = _ivFromHex(frames['TSRC'] ?? frames['TENC'] ?? '');
  final stage1 = aesCbcDecrypt(
    ascii.encode(_xmStage1KeyStr),
    iv1,
    enc,
  );
  final printable = _printablePrefix(stage1);
  if (printable.isEmpty) {
    throw const FormatException('XM 第一阶段解密结果不是 base64 文本（IV 可能不对）');
  }

  final stage2In = base64.decode(ascii.decode(printable, allowInvalid: false));
  final trackId = (frames['TRCK'] ?? '').trim();
  if (trackId.isEmpty) throw const FormatException('XM 缺少 TRCK（音轨号）');
  final trackKey = _trackKey(trackId);
  final stage2 = pkcs7Unpad(aesCbcDecrypt(
    trackKey,
    Uint8List.sublistView(trackKey, 0, 16),
    stage2In,
  ));

  final combined = (frames['TSSE'] ?? '') + ascii.decode(stage2, allowInvalid: false);
  final audio = base64.decode(combined);

  final out = Uint8List(audio.length + rest.length);
  out.setRange(0, audio.length, audio);
  out.setRange(audio.length, out.length, rest);
  return out;
}

/// trackKey = 用 "123456781234567812345678" 补到 24 字节（AES-192）。
Uint8List _trackKey(String trackId) {
  if (trackId.length >= 24) {
    return Uint8List.fromList(ascii.encode(trackId.substring(0, 24)));
  }
  final prefix = xmKeyPadding.substring(0, 24 - trackId.length);
  return Uint8List.fromList(ascii.encode(prefix + trackId));
}
