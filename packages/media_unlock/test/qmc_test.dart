import 'dart:convert';
import 'dart:io';
import 'dart:typed_data';

import 'package:media_unlock/media_unlock.dart';
import 'package:test/test.dart';

Uint8List _hex(String s) {
  final out = Uint8List(s.length ~/ 2);
  for (var i = 0; i < out.length; i++) {
    out[i] = int.parse(s.substring(i * 2, i * 2 + 2), radix: 16);
  }
  return out;
}

String _sha(Uint8List b) {
  // 轻量校验：直接比字节即可，这里用长度 + 首尾片段做快速失败提示
  return 'len=${b.length} head=${b.take(4).toList()} tail=${b.reversed.take(4).toList().reversed.toList()}';
}

bool _sameBytes(List<int> a, List<int> b) {
  if (a.length != b.length) return false;
  for (var i = 0; i < a.length; i++) {
    if (a[i] != b[i]) return false;
  }
  return true;
}

void main() {
  final vectors = jsonDecode(
    File('test/vectors.json').readAsStringSync(),
  ) as Map<String, dynamic>;

  group('常量', () {
    test('simple key 与 Rust 实现一致', () {
      expect(ekeySimpleKey, <int>[105, 86, 70, 56, 43, 32, 21, 11]);
    });

    test('v1 静态表长度 128 且对全零数据解出表本身', () {
      expect(v1StaticKey.length, 128);
      final zeros = Uint8List(128);
      final out = qmc1Transform(zeros, 0, v1StaticKey);
      expect(out, orderedEquals(v1StaticKey));
    });

    test('keyCompress 向量', () {
      final key = Uint8List.fromList(List<int>.generate(32, (i) => i));
      final compressed = keyCompress(key);
      expect(compressed.length, 128);
      expect(compressed.take(16).toList(),
          <int>[59, 121, 128, 186, 127, 56, 128, 251, 59, 251, 128, 56, 127, 186, 128, 121]);
    });

    test('getSegmentKey 向量', () {
      expect(getSegmentKey(3, 7, 1234567.0), 4409167);
      expect(getSegmentKey(3, 0, 1234567.0), 0);
    });
  });

  group('EKey 解密', () {
    for (final v in (vectors['ekey'] as List).cast<Map<String, dynamic>>()) {
      test(v['name'] as String, () {
        final master = ekeyDecrypt(v['ekey'] as String);
        expect(master, orderedEquals(_hex(v['masterHex'] as String)),
            reason: '主密钥不一致');
      });
    }
  });

  group('流密码与 WASM 对拍', () {
    for (final v in (vectors['cipher'] as List).cast<Map<String, dynamic>>()) {
      test(v['name'] as String, () {
        final cipherText = _hex(v['cipherHex'] as String);
        final expected = _hex(v['plainHex'] as String);
        final mode = v['mode'] as String;
        final Uint8List out;
        if (mode == 'qmc1') {
          out = qmc1Transform(cipherText, 0, v1StaticKey);
        } else {
          final key = ekeyDecrypt(v['ekey'] as String);
          out = makeCipher(key).decrypt(cipherText, 0);
        }
        expect(_sameBytes(out, expected), isTrue,
            reason: '解出的明文不同: ${_sha(out)} vs ${_sha(expected)}');
      });
    }
  });

  group('分块解密与整体解密等价', () {
    final v = (vectors['cipher'] as List).cast<Map<String, dynamic>>()
        .firstWhere((e) => e['name'] == 'rc4-512');
    test('RC4 按 0x100 分块续解结果一致', () {
      final key = ekeyDecrypt(v['ekey'] as String);
      final cipher = makeCipher(key);
      final data = _hex(v['cipherHex'] as String);
      final whole = cipher.decrypt(data, 0);
      final pieces = BytesBuilder();
      for (var off = 0; off < data.length; off += 0x100) {
        final end = (off + 0x100 > data.length) ? data.length : off + 0x100;
        pieces.add(cipher.decrypt(Uint8List.sublistView(data, off, end), off));
      }
      expect(_sameBytes(pieces.toBytes(), whole), isTrue);
    });

    test('v1 在 0x7FFF 边界处续解结果一致', () {
      final data = Uint8List.fromList(
          List<int>.generate(0x9000, (i) => (i * 13 + 5) & 0xFF));
      final whole = qmc1Transform(data, 0, v1StaticKey);
      final pieces = BytesBuilder();
      for (var off = 0; off < data.length; off += 0x1000) {
        final end = (off + 0x1000 > data.length) ? data.length : off + 0x1000;
        pieces.add(qmc1Transform(
            Uint8List.sublistView(data, off, end), off, v1StaticKey));
      }
      expect(_sameBytes(pieces.toBytes(), whole), isTrue,
          reason: '0x7FFF 之后的密钥相位算错了');
    });
  });

  group('文件端到端', () {
    for (final f in (vectors['files'] as List).cast<Map<String, dynamic>>()) {
      final name = f['name'] as String;
      final kind = f['kind'] as String;

      test('$name ($kind)', () {
        final blob = File('test/data/$name').readAsBytesSync();
        final expected =
            File('test/data/$name.expected').readAsBytesSync();

        if (kind == 'stag' || kind == 'musicex') {
          expect(
            () => const QmcDecryptor().decrypt(blob),
            throwsA(isA<QmcException>()
                .having((e) => e.code, 'code', kErrNoEmbeddedKey)),
            reason: '无内嵌密钥的文件必须报 NO_EMBEDDED_KEY',
          );
          return;
        }

        final result = const QmcDecryptor().decrypt(blob);
        expect(_sameBytes(result.bytes, expected), isTrue,
            reason: '$name 明文不一致: ${_sha(result.bytes)} vs ${_sha(expected)}');
        expect(result.extension, name.contains('.mgg') ? 'ogg' : 'flac');
      });
    }

    test('STag 文件在补上 EKey 后可以解开', () {
      final vectors2 = (vectors['files'] as List)
          .cast<Map<String, dynamic>>()
          .firstWhere((e) => e['kind'] == 'stag');
      final blob = File('test/data/${vectors2['name']}').readAsBytesSync();
      final expected =
          File('test/data/${vectors2['name']}.expected').readAsBytesSync();
      final ek = ((vectors['ekey'] as List).cast<Map<String, dynamic>>())
          .firstWhere((e) => e['name'] == 'v1-map')['ekey'] as String;
      final result = const QmcDecryptor().decrypt(blob, ekey: ek);
      expect(_sameBytes(result.bytes, expected), isTrue);
    });
  });

  group('尾部解析', () {
    test('四种尾部都能被正确识别', () {
      final cases = <String, FooterType>{
        'b_map.mflac': FooterType.pcV1Legacy,
        'd_qtag.mgg': FooterType.qtag,
        'e_stag.mflac': FooterType.stag,
        'f_musicex.mflac': FooterType.musicEx,
      };
      cases.forEach((name, expected) {
        final blob = File('test/data/$name').readAsBytesSync();
        final tail = Uint8List.sublistView(
            blob, blob.length > 1024 ? blob.length - 1024 : 0);
        final footer = parseFooter(tail);
        expect(footer, isNotNull, reason: name);
        expect(footer!.type, expected, reason: name);
      });
    });

    test('普通音频不会被误判为 QMC', () {
      final plain = File('test/data/a_static.tkm.expected').readAsBytesSync();
      final tail = Uint8List.sublistView(
          plain, plain.length > 1024 ? plain.length - 1024 : 0);
      expect(parseFooter(tail), isNull);
    });
  });

  group('音频格式嗅探', () {
    test('magic 识别', () {
      Uint8List buf(String magic) {
        final b = Uint8List(64);
        b.setRange(0, 4, magic.codeUnits);
        return b;
      }

      expect(detectAudioExtension(buf('fLaC')), 'flac');
      expect(detectAudioExtension(buf('OggS')), 'ogg');
      expect(detectAudioExtension(buf('RIFF')), 'wav');
    });

    test('ID3 头能被跳过', () {
      final id3 = <int>[0x49, 0x44, 0x33, 0x03, 0x00, 0x00, 0x00, 0x00, 0x00, 0x0A];
      final body = List<int>.filled(10, 0) + 'fLaC'.codeUnits + List<int>.filled(20, 0);
      expect(detectAudioExtension(Uint8List.fromList([...id3, ...body])), 'flac');
    });
  });
}
