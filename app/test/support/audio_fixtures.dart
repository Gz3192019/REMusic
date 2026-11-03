import 'dart:convert';
import 'dart:io';
import 'dart:typed_data';

// 合成音频样本，只为了验证「标签 / 时长解析」这一层。
///
/// 说明清楚边界：这些文件是**按容器规范拼出来的最小合法文件**，
/// 标签块与时长字段都是真实存在的字段，所以解析结果可断言；
/// 但它们不含真实音频帧，不能拿来验证解码 —— 解码是播放器（M2）和
/// 解密库（已单独对拍）的职责。

/// MPEG1 Layer3 · 128 kbps · 44.1 kHz · 立体声的帧头。
const List<int> _mp3FrameHeader = <int>[0xFF, 0xFB, 0x90, 0x00];

/// 128 kbps @ 44.1 kHz 的帧长 = floor(144 * 128000 / 44100) = 417。
const int mp3FrameLength = 417;

Uint8List _syncsafe(int value) {
  return Uint8List.fromList(<int>[
    (value >> 21) & 0x7F,
    (value >> 14) & 0x7F,
    (value >> 7) & 0x7F,
    value & 0x7F,
  ]);
}

Uint8List _id3TextFrame(String id, String text) {
  // ID3v2.3 的文本帧这里只用 ISO-8859-1（编码字节 0x00），所以样本里只写 ASCII；
  // 中文标签的验证交给 FLAC 的 UTF-8 路径（真实中文资源本来就以 UTF-8 标签为主）。
  final List<int> payload = <int>[0x00, ...latin1.encode(text)];
  final BytesBuilder b = BytesBuilder();
  b.add(id.codeUnits);
  final int n = payload.length;
  b.add(<int>[(n >> 24) & 0xFF, (n >> 16) & 0xFF, (n >> 8) & 0xFF, n & 0xFF]);
  b.add(<int>[0, 0]); // flags
  b.add(payload);
  return b.toBytes();
}

/// 写一个带 ID3v2.3 标签的 CBR MP3。
///
/// `frames` 决定音频数据长度；解析器在没有 Xing 头时按
/// `8 * 音频字节 / 码率` 估时长，所以断言时允许 1% 误差。
File writeMp3Fixture(
  String path, {
  String? title,
  String? artist,
  String? album,
  int frames = 40,
}) {
  final BytesBuilder framesBytes = BytesBuilder();
  for (int i = 0; i < frames; i++) {
    framesBytes.add(_mp3FrameHeader);
    framesBytes.add(Uint8List(mp3FrameLength - _mp3FrameHeader.length));
  }
  final Uint8List audio = framesBytes.toBytes();

  final BytesBuilder tag = BytesBuilder();
  if (title != null) tag.add(_id3TextFrame('TIT2', title));
  if (artist != null) tag.add(_id3TextFrame('TPE1', artist));
  if (album != null) tag.add(_id3TextFrame('TALB', album));
  final Uint8List tagBody = tag.toBytes();

  final BytesBuilder file = BytesBuilder();
  file.add('ID3'.codeUnits);
  file.add(<int>[0x03, 0x00, 0x00]); // v2.3.0, 无扩展头
  file.add(_syncsafe(tagBody.length));
  file.add(tagBody);
  file.add(audio);

  final File out = File(path);
  out.parent.createSync(recursive: true);
  out.writeAsBytesSync(file.toBytes());
  return out;
}

void _writeUint32LE(BytesBuilder b, int value) {
  b.add(<int>[
    value & 0xFF,
    (value >> 8) & 0xFF,
    (value >> 16) & 0xFF,
    (value >> 24) & 0xFF,
  ]);
}

Uint8List _vorbisCommentBlock({
  required String vendor,
  required Map<String, String> tags,
}) {
  final BytesBuilder body = BytesBuilder();
  final List<int> vendorBytes = utf8.encode(vendor);
  _writeUint32LE(body, vendorBytes.length);
  body.add(vendorBytes);
  final List<MapEntry<String, String>> entries = tags.entries.toList();
  _writeUint32LE(body, entries.length);
  for (final MapEntry<String, String> e in entries) {
    final List<int> text = utf8.encode('${e.key}=${e.value}');
    _writeUint32LE(body, text.length);
    body.add(text);
  }
  return body.toBytes();
}

Uint8List _metadataBlockHeader({required bool last, required int type, required int length}) {
  return Uint8List.fromList(<int>[
    (last ? 0x80 : 0x00) | type,
    (length >> 16) & 0xFF,
    (length >> 8) & 0xFF,
    length & 0xFF,
  ]);
}

/// 写一个带 STREAMINFO + VORBIS_COMMENT 的 FLAC。
///
/// 时长由 `总采样数 / 采样率` 精确决定，所以断言可以做到毫秒级。
File writeFlacFixture(
  String path, {
  required String title,
  required String artist,
  required String album,
  int sampleRate = 44100,
  int channels = 2,
  int bitsPerSample = 16,
  int seconds = 180,
}) {
  final int totalSamples = sampleRate * seconds;

  // STREAMINFO：2+2+3+3 字节的块大小与帧大小，再 8 字节打包位域，最后 16 字节 MD5。
  final BytesBuilder streamInfo = BytesBuilder();
  streamInfo.add(<int>[0x10, 0x00]); // min block size 4096
  streamInfo.add(<int>[0x10, 0x00]); // max block size 4096
  streamInfo.add(<int>[0x00, 0x00, 0x00]); // min frame size
  streamInfo.add(<int>[0x00, 0x00, 0x00]); // max frame size
  final int packed = (sampleRate << 44) |
      ((channels - 1) << 41) |
      ((bitsPerSample - 1) << 36) |
      totalSamples;
  for (int shift = 56; shift >= 0; shift -= 8) {
    streamInfo.add(<int>[(packed >> shift) & 0xFF]);
  }
  streamInfo.add(Uint8List(16)); // MD5 全 0，表示未计算

  final Uint8List vorbis = _vorbisCommentBlock(
    vendor: 'remusic-fixture',
    tags: <String, String>{
      'TITLE': title,
      'ARTIST': artist,
      'ALBUM': album,
    },
  );

  final BytesBuilder file = BytesBuilder();
  file.add('fLaC'.codeUnits);
  file.add(_metadataBlockHeader(last: false, type: 0, length: 34));
  file.add(streamInfo.toBytes());
  file.add(_metadataBlockHeader(last: true, type: 4, length: vorbis.length));
  file.add(vorbis);

  final File out = File(path);
  out.parent.createSync(recursive: true);
  out.writeAsBytesSync(file.toBytes());
  return out;
}

/// 一次写若干个样本，返回目录。
Directory writeSampleSet(String dir, {int count = 3}) {
  final Directory root = Directory(dir)..createSync(recursive: true);
  for (int i = 0; i < count; i++) {
    writeFlacFixture(
      '${root.path}/专辑$i/曲目$i.flac',
      title: '标题$i',
      artist: '艺术家$i',
      album: '专辑$i',
      seconds: 60 + i,
    );
  }
  return root;
}
