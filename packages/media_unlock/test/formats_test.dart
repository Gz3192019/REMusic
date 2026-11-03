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

String _hexOut(List<int> b) =>
    b.map((e) => e.toRadixString(16).padLeft(2, '0')).join();

bool _same(List<int> a, List<int> b) {
  if (a.length != b.length) return false;
  for (var i = 0; i < a.length; i++) {
    if (a[i] != b[i]) return false;
  }
  return true;
}

void main() {
  group('AES（FIPS-197 官方向量）', () {
    const plain = '00112233445566778899aabbccddeeff';
    const cases = <String, String>{
      '000102030405060708090a0b0c0d0e0f': '69c4e0d86a7b0430d8cdb78070b4c55a',
      '000102030405060708090a0b0c0d0e0f1011121314151617': 'dda97ca4864cdfe06eaf70a0ec0d7191',
      '000102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f': '8ea2b7ca516745bfeafc49904b496089',
    };
    cases.forEach((key, expected) {
      test('AES-${key.length * 4}', () {
        final aes = Aes(_hex(key));
        final ct = aes.encryptBlock(_hex(plain));
        expect(_hexOut(ct), expected);
        expect(_hexOut(aes.decryptBlock(ct)), plain);
      });
    });

    test('PKCS7 往返', () {
      final data = Uint8List.fromList(List<int>.generate(37, (i) => i));
      expect(_same(pkcs7Unpad(pkcs7Pad(data)), data), isTrue);
    });

    test('CBC 往返', () {
      final key = Uint8List(32)..fillRange(0, 32, 7);
      final iv = Uint8List(16)..fillRange(0, 16, 3);
      final data = Uint8List.fromList(List<int>.generate(64, (i) => (i * 5) & 0xFF));
      expect(_same(aesCbcDecrypt(key, iv, aesCbcEncrypt(key, iv, data)), data), isTrue);
    });
  });

  group('格式识别与解密', () {
    final cases = <String, UnlockFormat>{
      'g_ncm.ncm': UnlockFormat.ncm,
      'h_kgm.kgm': UnlockFormat.kgm,
      'i_xm.xm': UnlockFormat.xm,
    };

    cases.forEach((name, format) {
      test(name, () {
        final blob = File('test/data/$name').readAsBytesSync();
        final expected = File('test/data/$name.expected').readAsBytesSync();

        expect(looksLikeNcm(blob), format == UnlockFormat.ncm);
        expect(looksLikeKgm(blob), format == UnlockFormat.kgm);
        expect(looksLikeXm(blob), format == UnlockFormat.xm);

        final result = const MediaUnlocker().decrypt(blob);
        expect(result.format, format);
        expect(_same(result.bytes, expected), isTrue,
            reason: '$name 解密结果与原文件不一致 (${result.bytes.length} vs ${expected.length})');
        expect(result.extension, name == 'h_kgm.kgm' ? 'ogg' : 'flac');
      });
    });

    test('QMC 文件仍然走原路径', () {
      final blob = File('test/data/b_map.mflac').readAsBytesSync();
      final result = const MediaUnlocker().decrypt(blob);
      expect(result.format, UnlockFormat.qmc);
      expect(result.extension, 'flac');
    });

    test('扩展名不全时用兜底并给出真实格式', () {
      final blob = File('test/data/h_kgm.kgm').readAsBytesSync();
      final result = const MediaUnlocker().decrypt(blob, extHint: 'kgm');
      expect(result.extension, 'ogg');
    });
  });

  group('NCM 结构约束', () {
    test('截断的文件会抛格式错误而不是返回垃圾', () {
      final blob = File('test/data/g_ncm.ncm').readAsBytesSync();
      final broken = Uint8List.sublistView(blob, 0, 20);
      expect(() => decryptNcm(broken), throwsA(isA<FormatException>()));
    });

    test('非 NCM 不会被误判', () {
      final blob = File('test/data/h_kgm.kgm').readAsBytesSync();
      expect(looksLikeNcm(blob), isFalse);
    });
  });
}
