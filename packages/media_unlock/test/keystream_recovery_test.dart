/// 无 EKey 密钥流恢复的向量测试。
///
/// 用合成 FLAC 模拟老版 QQ 音乐 STag 文件：128 字节循环密钥流 + 明文零填充
/// （STREAMINFO / PADDING / 静音帧）。真实 33MB 样本由 `bin/diagnose.dart`
/// 单独验证，不塞进单元测试里拖慢 CI。
library;

import 'dart:convert';
import 'dart:math' as math;
import 'dart:typed_data';

import 'package:media_unlock/media_unlock.dart';
import 'package:test/test.dart';

/// 造一个结构合法的 FLAC：fLaC + STREAMINFO(34) + last PADDING + 一帧音频。
Uint8List _plainFlac({int padding = 0x4000}) {
  final out = <int>[
    // fLaC
    0x66, 0x4C, 0x61, 0x43,
    // metadata block 0：STREAMINFO，非 last，长度 34
    0x00, 0x00, 0x00, 0x22,
    // min/max blocksize = 4096
    0x10, 0x00, 0x10, 0x00,
    // min/max framesize
    0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
    // sample rate(20) / channels(3) / bps(5) / total samples(36)
    0x0A, 0xC4, 0x42, 0xF0, 0x00, 0xD4, 0x3F, 0x19,
    // MD5
    0x5D, 0x3A, 0x02, 0x59, 0x0B, 0xE9, 0xF8, 0x66,
    0xCA, 0x12, 0x19, 0x66, 0x4E, 0x4E, 0x2C, 0x2F,
    // metadata block 1：PADDING，last
    0x81, (padding >> 16) & 0xFF, (padding >> 8) & 0xFF, padding & 0xFF,
    ...List<int>.filled(padding, 0),
    // 第一帧 + 一段伪音频（避免尾部全零影响众数统计）
    0xFF, 0xF8, 0xC9, 0xA8, 0x00, 0x8D, 0x4C, 0x00,
  ];
  final rnd = math.Random(7);
  for (int i = 0; i < 0x5000; i++) {
    out.add(rnd.nextInt(256));
  }
  return Uint8List.fromList(out);
}

/// Android STag：`csv + uint32be(len) + "STag"`。
Uint8List _stag(String csv) {
  final payload = utf8.encode(csv);
  return Uint8List.fromList(<int>[
    ...payload,
    (payload.length >> 24) & 0xFF,
    (payload.length >> 16) & 0xFF,
    (payload.length >> 8) & 0xFF,
    payload.length & 0xFF,
    ...utf8.encode('STag'),
  ]);
}

Uint8List _concat(Uint8List a, Uint8List b) =>
    Uint8List.fromList(<int>[...a, ...b]);

void main() {
  final Uint8List plain = _plainFlac();
  final Uint8List key = keyCompress(
    List<int>.generate(64, (int i) => (i * 13 + 7) & 0xFF),
  );

  group('MapCipher 128 字节密钥流恢复', () {
    test('STag / 无 EKey 自动解出完整 FLAC', () {
      final Uint8List cipher = qmc1Transform(plain, 0, key);
      final Uint8List file = _concat(
        cipher,
        _stag('97775,2,002DidUP2OXR90'),
      );

      final UnlockResult r = const MediaUnlocker().decrypt(file);
      expect(r.format, UnlockFormat.qmc);
      expect(r.extension, 'flac');
      expect(r.bytes.length, plain.length);
      expect(r.bytes.sublist(0, 16), plain.sublist(0, 16));
      expect(r.bytes, plain, reason: '全文必须逐字节还原，不能只解对头部');
      expect(r.log.join(' '), contains('恢复 128 字节密钥流'));
    });

    test('无尾部也能恢复', () {
      final Uint8List cipher = qmc1Transform(plain, 0, key);
      final UnlockResult r = const MediaUnlocker().decrypt(cipher);
      expect(r.extension, 'flac');
      expect(r.bytes, plain);
    });

    test('EKey 提供了错误密钥时也走恢复', () {
      final Uint8List cipher = qmc1Transform(plain, 0, key);
      final Uint8List file = _concat(cipher, _stag('97775,2,002DidUP2OXR90'));
      final UnlockResult r = const MediaUnlocker().decrypt(
        file,
        ekey: 'QUJDREVGR0hJSktMTU5PUFFSU1RVVldYWVo=',
      );
      expect(r.extension, 'flac');
      expect(r.bytes, plain);
    });

    test('恢复出的密钥流与原 key 一致', () {
      final Uint8List cipher = qmc1Transform(plain, 0, key);
      final KeystreamRecoveryResult? r = tryRecoverQmcKeystream(cipher);
      expect(r, isNotNull);
      expect(r!.extension, 'flac');
      expect(r.bytes, plain);
      expect(r.votes, greaterThan(12));
    });
  });

  group('不能恢复时必须安全回退', () {
    test('RC4（长密钥）文件不产生假明文', () {
      final Uint8List cipher = makeCipher(
        List<int>.filled(400, 7),
      ).decrypt(plain, 0);
      final Uint8List file = _concat(cipher, _stag('1,2,mid'));
      expect(
        () => const MediaUnlocker().decrypt(file),
        throwsA(isA<QmcException>().having(
          (QmcException e) => e.code,
          'code',
          kErrNoEmbeddedKey,
        )),
      );
    });

    test('纯随机数据 + STag 不产生假明文', () {
      final rnd = math.Random(42);
      final Uint8List noise = Uint8List.fromList(
        List<int>.generate(plain.length, (int _) => rnd.nextInt(256)),
      );
      final Uint8List file = _concat(noise, _stag('1,2,mid'));
      expect(
        () => const MediaUnlocker().decrypt(file),
        throwsA(isA<QmcException>()),
      );
    });

    test('文件过短直接放弃', () {
      expect(tryRecoverQmcKeystream(Uint8List(512)), isNull);
    });
  });
}
