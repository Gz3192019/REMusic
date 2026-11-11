/// 无 EKey 时「自救」解密 QMC v2 的 MapCipher 文件。
///
/// 背景（用真实样本 `.tmp/samples/…[mqms2].mflac0.flac` 验证过）：
/// 老版 QQ 音乐的 STag / MusicEx 文件把密钥留在客户端本地库里，文件内只有
/// `size,version,media_mid`。但 MapCipher 的密钥流只有 128 字节并且循环使用
/// （见 [qmc1Transform]），而明文 FLAC 的头部区域（STREAMINFO / SEEKTABLE /
/// PADDING / 起始静音帧）里有大量 0x00 字节。于是：
///
/// ```text
/// cipher[pos] = plain[pos] ^ key[pos % 128]
/// plain == 0  ⇒ cipher == key[pos % 128]
/// ```
///
/// 把文件前 0x7000 字节按 128 个相位分组、每组取字节众数，就能反推出完整的
/// 128 字节密钥流；再用 `qmc1Transform` 全文解密即可，**不需要 EKey**。
///
/// 这不是「猜密钥」：恢复出来的必须是能通过音频结构校验的明文，否则一律回退
/// 为「需 EKey」。Rc4Cipher（长密钥）没有 128 周期，众数噪声会直接被校验拒绝。
library;

import 'dart:typed_data';

import '../core/audio_type.dart';
import 'cipher.dart';
import 'constants.dart';

/// 相位取样窗口。必须 < 0x8000：`qmc1Transform` 在偏移 ≤ 0x7FFF 时相位才是
/// 严格的 `pos % 128`，超过之后按 `pos % 0x7FFF` 重算，不能混进样本。
const int kRecoverySampleWindow = 0x7000;

/// 结构校验用的解密窗口（只要覆盖 FLAC metadata 链就够了）。
const int kRecoveryProbeWindow = 0x8000;

/// 一组样本里众数至少要拿到的票数；低于它说明明文没有可统计的零填充。
const int kRecoveryMinVotes = 12;

class KeystreamRecoveryResult {
  const KeystreamRecoveryResult({
    required this.bytes,
    required this.extension,
    required this.log,
    required this.votes,
  });

  final Uint8List bytes;
  final String extension;
  final List<String> log;
  final int votes;
}

/// 已知容器头的明文前缀。众数偶有偏差时，用它们强制校正密钥流前几个字节
/// 再试一次；若文件本身没有零填充，这一步也救不回来，交给结构校验拒绝。
const List<List<int>> _knownPrefixes = <List<int>>[
  <int>[0x66, 0x4C, 0x61, 0x43, 0x00, 0x00, 0x00, 0x22], // fLaC + STREAMINFO(34)
  <int>[0x4F, 0x67, 0x67, 0x53, 0x00, 0x02], // OggS, version 0, header_type 2
  <int>[0x49, 0x44, 0x33, 0x03], // ID3v2.3
  <int>[0x52, 0x49, 0x46, 0x46], // RIFF
];

/// 尝试无 EKey 解开 [audio]（**已裁剪掉 QMC 尾部**）。
///
/// 成功返回解密后的完整字节流；失败返回 null，调用方应继续走 v1 静态密钥 /
/// 抛「需 EKey」，不要把可能错误的字节当音频写出。
KeystreamRecoveryResult? tryRecoverQmcKeystream(Uint8List audio) {
  if (audio.length < 0x1000) return null;

  final int window = audio.length < kRecoverySampleWindow
      ? audio.length
      : kRecoverySampleWindow;
  final int samplesPerPhase = window ~/ v1KeySize;
  final Uint8List key = Uint8List(v1KeySize);
  final List<Uint32List> hist = <Uint32List>[
    for (int i = 0; i < v1KeySize; i++) Uint32List(256),
  ];
  final Uint32List bestCount = Uint32List(v1KeySize);
  var totalVotes = 0;

  for (int off = 0; off < window; off++) {
    final int phase = off & (v1KeySize - 1);
    final int v = audio[off];
    final Uint32List counts = hist[phase];
    final int c = counts[v] + 1;
    counts[v] = c;
    if (c > bestCount[phase]) {
      bestCount[phase] = c;
      key[phase] = v;
    }
  }
  for (int phase = 0; phase < v1KeySize; phase++) {
    totalVotes += bestCount[phase];
  }
  final int avgVotes = totalVotes ~/ v1KeySize;

  final List<String> log = <String>[
    '相位取样 ${window} 字节 / 每相位 ${samplesPerPhase} 样本，众数平均 $avgVotes 票',
  ];
  if (avgVotes < kRecoveryMinVotes) {
    log.add('明文缺少可统计的零填充，密钥流恢复不适用');
    return null;
  }

  final List<Uint8List> candidates = <Uint8List>[key];
  for (final List<int> prefix in _knownPrefixes) {
    if (audio.length < prefix.length) continue;
    final Uint8List alt = Uint8List.fromList(key);
    for (int i = 0; i < prefix.length; i++) {
      alt[i & (v1KeySize - 1)] = audio[i] ^ prefix[i];
    }
    candidates.add(alt);
  }

  final int probeLen = audio.length < kRecoveryProbeWindow
      ? audio.length
      : kRecoveryProbeWindow;

  for (final Uint8List candidate in candidates) {
    final Uint8List head = qmc1Transform(
      Uint8List.sublistView(audio, 0, probeLen),
      0,
      candidate,
    );
    final String ext = detectAudioExtension(head);
    if (ext == 'bin') continue;
    if (!_verifyQuick(head, ext)) continue;

    // 头部过关再全文解密 + 全文校验，避免把「碰巧撞上 magic」的乱码交付出去。
    final Uint8List plain = qmc1Transform(audio, 0, candidate);
    if (!_verifyFull(plain, ext)) {
      log.add('候选密钥解出 $ext 但全文结构校验未通过');
      continue;
    }
    log.add('无 EKey 恢复 128 字节密钥流成功，解出 $ext');
    return KeystreamRecoveryResult(
      bytes: plain,
      extension: ext,
      log: log,
      votes: avgVotes,
    );
  }

  log.add('密钥流恢复未通过音频结构校验，回退为「需 EKey」');
  return null;
}

/// 头部快速校验：交给 [detectAudioExtension] 判定后，再确认容器内部不是巧合。
bool _verifyQuick(Uint8List head, String ext) {
  switch (ext) {
    case 'flac':
      return _flacStreamInfoOk(head);
    case 'ogg':
      return head.length > 6 && head[4] == 0 && (head[5] & 0xF8) == 0;
    case 'wav':
      return _hasAscii(head, 8, 'WAVE');
    case 'mp4':
    case 'm4a':
    case 'm4b':
      return _hasAscii(head, 4, 'ftyp');
    case 'mp3':
    case 'aac':
      return true; // detectAudioType 已做过 3 帧链式校验
    default:
      return false; // 不认识的容器一律不冒险
  }
}

/// 全文校验：容器链 + 帧/页密度，专门用来排除「头部对了、后面全是噪声」。
bool _verifyFull(Uint8List p, String ext) {
  switch (ext) {
    case 'flac':
      return _verifyFlacChain(p);
    case 'ogg':
      return _countBytes(p, <int>[0x4F, 0x67, 0x67, 0x53], 0x400000) >= 3;
    case 'wav':
      return _hasAscii(p, 8, 'WAVE') && _hasAscii(p, 12, 'fmt ');
    case 'mp4':
    case 'm4a':
    case 'm4b':
      return _hasAscii(p, 4, 'ftyp') &&
          (_hasAsciiInWindow(p, 0, 0x10000, 'moov') ||
              _hasAsciiInWindow(p, 0, 0x10000, 'mdat'));
    case 'mp3':
      // MP3 帧头 `FF FA/FB`（MPEG1 Layer III），ADTS 用 `FF F0/F1`。
      // 随机字节命中率约 1/32768，阈值取它的 4 倍，既能排除噪声也不误伤真流。
      return _countFrameSync(p, 0xFE, 0xFA) >= _frameLimit(p) ~/ 8192;
    case 'aac':
      return _countFrameSync(p, 0xFE, 0xF0) >= _frameLimit(p) ~/ 8192;
    default:
      return false;
  }
}

bool _flacStreamInfoOk(Uint8List p) {
  if (p.length < 42) return false;
  if (p[0] != 0x66 || p[1] != 0x4C || p[2] != 0x61 || p[3] != 0x43) {
    return false;
  }
  // 第一个 metadata block 必须是 STREAMINFO，长度固定 34。
  if ((p[4] & 0x7F) != 0) return false;
  if (_be24(p, 5) != 34) return false;
  final int minBlock = (p[8] << 8) | p[9];
  final int maxBlock = (p[10] << 8) | p[11];
  return minBlock >= 16 && maxBlock >= minBlock && maxBlock <= 65535;
}

/// 解析 FLAC metadata block 链，并要求链尾紧跟一个合法帧同步。
/// 随机数据几乎不可能同时满足「链长度合法」和「帧同步恰好落在链尾」。
bool _verifyFlacChain(Uint8List p) {
  if (!_flacStreamInfoOk(p)) return false;
  var off = 4;
  var blocks = 0;
  while (off + 4 <= p.length && blocks < 32) {
    final int flags = p[off];
    final int len = _be24(p, off + 1);
    final int type = flags & 0x7F;
    if (len > 0x100000) return false;
    if (type == 0 && (blocks != 0 || len != 34)) return false;
    off += 4 + len;
    blocks++;
    if ((flags & 0x80) != 0) {
      // last block：后面 64 字节内应当出现 FLAC 帧同步 0xFF 0xF8..0xFB。
      final int end = off + 64 < p.length ? off + 64 : p.length;
      for (int i = off; i + 1 < end; i++) {
        if (p[i] == 0xFF && (p[i + 1] & 0xFC) == 0xF8) return true;
      }
      return false;
    }
    if (off > p.length) return false;
  }
  return false;
}

int _be24(Uint8List b, int off) =>
    (b[off] << 16) | (b[off + 1] << 8) | b[off + 2];

bool _hasAscii(Uint8List b, int off, String s) {
  if (off < 0 || off + s.length > b.length) return false;
  for (int i = 0; i < s.length; i++) {
    if (b[off + i] != s.codeUnitAt(i)) return false;
  }
  return true;
}

bool _hasAsciiInWindow(Uint8List b, int off, int len, String s) {
  final int end = off + len < b.length ? off + len : b.length;
  for (int i = off; i + s.length <= end; i++) {
    if (_hasAscii(b, i, s)) return true;
  }
  return false;
}

int _countBytes(Uint8List b, List<int> pattern, int limit) {
  final int end = b.length < limit ? b.length : limit;
  var n = 0;
  for (int i = 0; i + pattern.length <= end; i++) {
    var ok = true;
    for (int j = 0; j < pattern.length; j++) {
      if (b[i + j] != pattern[j]) {
        ok = false;
        break;
      }
    }
    if (ok) n++;
  }
  return n;
}

int _frameLimit(Uint8List b) => b.length < 0x400000 ? b.length : 0x400000;

int _countFrameSync(Uint8List b, int mask, int value) {
  final int end = _frameLimit(b);
  var n = 0;
  for (int i = 0; i + 1 < end; i++) {
    if (b[i] == 0xFF && (b[i + 1] & mask) == value) n++;
  }
  return n;
}
