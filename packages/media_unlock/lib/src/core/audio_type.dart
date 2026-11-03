/// 从解密后的字节流嗅探真实音频格式。
///
/// 为什么不能靠扩展名：`.mflac` 里可能装的是 MP3，`.qmc0` 也可能是 OGG。
/// 只有文件头说了算，这也决定了输出文件该叫什么后缀。
library;

import 'dart:typed_data';

/// 需要更多头部字节才能判断（例如 ID3 标签后面才是帧头）。
class NeedMoreHeader implements Exception {
  const NeedMoreHeader(this.needed);
  final int needed;
}

const Map<String, String> _magic = <String, String>{
  'fLaC': 'flac',
  'OggS': 'ogg',
  'FRM8': 'dff',
  'RIFF': 'wav',
  'MAC ': 'ape',
};

bool _startsWith(Uint8List b, int off, List<int> prefix) {
  if (b.length < off + prefix.length) return false;
  for (var i = 0; i < prefix.length; i++) {
    if (b[off + i] != prefix[i]) return false;
  }
  return true;
}

int _syncSafeInt(Uint8List b, int off) {
  for (var i = 0; i < 4; i++) {
    if (b[off + i] & 0x80 != 0) return 0;
  }
  return (b[off] << 21) | (b[off + 1] << 14) | (b[off + 2] << 7) | b[off + 3];
}

int _id3OrApeSize(Uint8List buf, int offset) {
  if (buf.length < offset + 10) throw NeedMoreHeader(offset + 10);
  if (_startsWith(buf, offset, const <int>[0x54, 0x41, 0x47])) return 128; // TAG
  if (_startsWith(buf, offset, const <int>[0x49, 0x44, 0x33])) {
    // ID3 + syncsafe 长度（不含 10 字节头）
    return 10 + _syncSafeInt(buf, offset + 6);
  }
  if (_startsWith(buf, offset, const <int>[
    0x41, 0x50, 0x45, 0x54, 0x41, 0x47, 0x45, 0x58, // APETAGEX
  ])) {
    if (buf.length < offset + 32) throw NeedMoreHeader(offset + 32);
    final extra = buf[offset + 0x0C] |
        (buf[offset + 0x0D] << 8) |
        (buf[offset + 0x0E] << 16) |
        (buf[offset + 0x0F] << 24);
    return 32 + extra;
  }
  return 0;
}

int headerMetadataSize(Uint8List buf, [int offset = 0]) {
  for (var i = 0; i < 5; i++) {
    final len = _id3OrApeSize(buf, offset);
    if (len == 0) break;
    offset += len;
  }
  return offset;
}

const List<List<int>> _kBitratesMpeg1 = <List<int>>[
  <int>[0, 32, 64, 96, 128, 160, 192, 224, 256, 288, 320, 352, 384, 416, 448],
  <int>[0, 32, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 384],
  <int>[0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320],
];

const List<List<int>> _kBitratesMpeg2 = <List<int>>[
  <int>[0, 32, 48, 56, 64, 80, 96, 112, 128, 144, 160, 176, 192, 224, 256],
  <int>[0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160],
  <int>[0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160],
];

const Map<int, List<int>> _kSampleRates = <int, List<int>>{
  0x3: <int>[44100, 48000, 32000],
  0x2: <int>[22050, 24000, 16000],
  0x0: <int>[11025, 12000, 8000],
};

/// 解析 MP3 帧头，返回整帧长度；不是合法帧返回 null。
int? _mp3FrameSize(int h) {
  if ((h >> 21) & 0x7FF != 0x7FF) return null;
  final version = (h >> 19) & 0x3;
  if (version == 0x1) return null;
  final layer = (h >> 17) & 0x3;
  if (layer == 0x0) return null;
  final bitrateIdx = (h >> 12) & 0xF;
  if (bitrateIdx == 0 || bitrateIdx == 15) return null;
  final srIdx = (h >> 10) & 0x3;
  if (srIdx == 0x3) return null;
  final padding = (h >> 9) & 0x1;

  final List<int>? table;
  int layerIndex;
  if (layer == 0x3) {
    layerIndex = 0;
  } else if (layer == 0x2) {
    layerIndex = 1;
  } else {
    layerIndex = 2;
  }
  if (version == 0x3) {
    table = _kBitratesMpeg1[layerIndex];
  } else if (layer == 0x3) {
    table = _kBitratesMpeg2[0];
  } else {
    table = _kBitratesMpeg2[2];
  }
  final kbps = table[bitrateIdx];
  if (kbps == 0) return null;
  final sampleRate = _kSampleRates[version]?[srIdx];
  if (sampleRate == null) return null;
  final bitrate = kbps * 1000;

  if (layer == 0x3) return ((12 * bitrate ~/ sampleRate) + padding) * 4;
  if (version == 0x3) return (144 * bitrate ~/ sampleRate) + padding;
  return (72 * bitrate ~/ sampleRate) + padding;
}

/// 统计能连续串起来的 MP3 帧数，≥3 认为确实是 MP3（避免随机命中的 0xFF 同步字）。
int _mp3ChainLength(Uint8List buf, int limit) {
  final n = buf.length < limit ? buf.length : limit;
  if (n < 4) return 0;
  final next = List<int>.filled(n, 0);
  for (var i = 0; i < n - 4; i++) {
    final h = (buf[i] << 24) | (buf[i + 1] << 16) | (buf[i + 2] << 8) | buf[i + 3];
    final fs = _mp3FrameSize(h);
    if (fs != null && fs > 0) next[i] = i + fs;
  }
  var best = 0;
  for (var i = 0; i < n - 4; i++) {
    var cnt = 0;
    var j = i;
    while (j < n && j < next.length && next[j] != 0) {
      cnt++;
      j = next[j];
    }
    if (cnt > best) best = cnt;
  }
  return best;
}

/// 在已给足数据的缓冲上判断格式；数据不够时抛 [NeedMoreHeader]。
String detectAudioType(Uint8List data) {
  final offset = headerMetadataSize(data, 0);
  if (data.length < offset + 0x10) throw NeedMoreHeader(offset + 0x10);
  final buf = Uint8List.sublistView(data, offset);

  final magic4 = String.fromCharCodes(buf.sublist(0, 4));
  final mapped = _magic[magic4];
  if (mapped != null) return mapped;

  final h = (buf[0] << 24) | (buf[1] << 16) | (buf[2] << 8) | buf[3];
  if (h & 0xFFF60000 == 0xFFF00000) return 'aac';
  if (h == 0x1A45DFA3) return 'mka';

  if (_mp3ChainLength(buf, 0x4000) >= 3) return 'mp3';

  if (buf.length >= 12 && String.fromCharCodes(buf.sublist(4, 8)) == 'ftyp') {
    final major = String.fromCharCodes(buf.sublist(8, 12));
    if (major == 'isom' || major == 'iso2' || major == 'MSNV') return 'mp4';
    if (major == 'NDAS') return 'm4a';
    final major3 = String.fromCharCodes(buf.sublist(8, 11));
    if (major3 == 'M4A') return 'm4a';
    if (major3 == 'M4B') return 'm4b';
    if (major3 == 'mp4') return 'mp4';
  }

  if (data.length < 4096) throw const NeedMoreHeader(4096);
  return 'bin';
}

/// 带自增长重试的格式嗅探，最终返回扩展名；认不出时返回 'bin'。
String detectAudioExtension(Uint8List data) {
  var needed = 0x100;
  var ext = 'bin';
  while (needed != 0) {
    try {
      ext = detectAudioType(
        data.length >= needed ? Uint8List.sublistView(data, 0, needed) : data,
      );
      needed = 0;
    } on NeedMoreHeader catch (e) {
      if (data.length >= e.needed && e.needed > 0) {
        needed = e.needed;
      } else {
        needed = 0;
        ext = 'bin';
      }
    } on RangeError {
      needed = 0;
      ext = 'bin';
    }
  }
  return ext;
}

/// 快速判断一段字节看起来像不像音频（用于验证密钥是否正确）。
bool looksLikeAudio(Uint8List data) {
  if (data.length < 0x20) return false;
  try {
    return detectAudioType(Uint8List.sublistView(data, 0, 0x20)) != 'bin';
  } on NeedMoreHeader {
    return true; // 有 ID3/APE 头说明确实是音频
  } on RangeError {
    return false;
  }
}
