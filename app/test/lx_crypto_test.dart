import 'dart:convert';
import 'dart:typed_data';

import 'package:flutter_test/flutter_test.dart';
import 'package:remusic/data/source/lx_crypto.dart';

void main() {
  const LxUtils utils = LxUtils();

  group('buffer', () {
    test('from + bufToString(utf8) 往返', () {
      final Uint8List bytes = utils.bufferFrom('hello 世界');
      expect(utils.bufToString(bytes, 'utf8'), 'hello 世界');
    });

    test('bufToString(hex)', () {
      final Uint8List bytes = utils.bufferFrom('AB');
      // 'A' = 0x41, 'B' = 0x42
      expect(utils.bufToString(bytes, 'hex'), '4142');
    });

    test('bufToString(base64)', () {
      final Uint8List bytes = Uint8List.fromList(<int>[0x00, 0x01, 0x02]);
      expect(utils.bufToString(bytes, 'base64'), base64Encode(bytes));
    });
  });

  group('crypto', () {
    test('md5 已知向量', () {
      expect(utils.md5('hello'), '5d41402abc4b2a76b9719d911017c592');
      expect(utils.md5(''), 'd41d8cd98f00b204e9800998ecf8427e');
    });

    test('aes-128-ecb 加密解密往返', () {
      final Uint8List key = Uint8List.fromList(List<int>.generate(16, (int i) => i));
      final Uint8List data = utils.bufferFrom('hello aes test 12345');
      final Uint8List enc = utils.aesEncrypt(data, 'aes-128-ecb', key, null);
      expect(enc.length, 32); // 28 字节明文 + PKCS7 填充到 32
      final Uint8List dec = utils.aesDecrypt(enc, 'aes-128-ecb', key, null);
      expect(dec, data);
    });

    test('aes-128-cbc 加密解密往返', () {
      final Uint8List key = Uint8List.fromList(List<int>.generate(16, (int i) => i));
      final Uint8List iv = Uint8List.fromList(List<int>.generate(16, (int i) => 16 - i));
      final Uint8List data = utils.bufferFrom('hello cbc test');
      final Uint8List enc = utils.aesEncrypt(data, 'aes-128-cbc', key, iv);
      final Uint8List dec = utils.aesDecrypt(enc, 'aes-128-cbc', key, iv);
      expect(dec, data);
    });

    test('aes-256-ecb 用 32 字节 key', () {
      final Uint8List key = Uint8List.fromList(List<int>.generate(32, (int i) => i));
      final Uint8List data = utils.bufferFrom('256bit key test');
      final Uint8List enc = utils.aesEncrypt(data, 'aes-256-ecb', key, null);
      final Uint8List dec = utils.aesDecrypt(enc, 'aes-256-ecb', key, null);
      expect(dec, data);
    });

    test('randomBytes 长度正确', () {
      final Uint8List r = utils.randomBytes(16);
      expect(r.length, 16);
    });
  });

  group('zlib', () {
    test('deflate + inflate 往返', () async {
      final Uint8List data = utils.bufferFrom('zlib round trip 测试数据');
      final Uint8List compressed = await utils.deflate(data);
      final Uint8List restored = await utils.inflate(compressed);
      expect(restored, data);
    });
  });
}
