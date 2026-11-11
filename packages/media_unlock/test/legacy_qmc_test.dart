/// 老版 QQ 音乐（.mflac0 / .mgg0）兼容回归。
///
/// 早期客户端的 QTag CSV 字段数、版本位与 EKey 封装都不统一，
/// 这里锁定三种变体：多字段 CSV、URL-safe EKey、裸主密钥 base64。
library;

import 'dart:convert';
import 'dart:typed_data';

import 'package:media_unlock/media_unlock.dart';
import 'package:test/test.dart';

Uint8List _be32(int v) {
  final Uint8List out = Uint8List(4);
  final ByteData d = ByteData.sublistView(out);
  d.setUint32(0, v, Endian.big);
  return out;
}

/// 拼一段 QTag 尾部：payload + 4 字节大端长度 + 'QTag'。
Uint8List _qtag(String ekey, {int extraFields = 0, String version = '2'}) {
  String csv = '$ekey,123,$version';
  if (extraFields > 0) csv += ',extra,more';
  final Uint8List payload = Uint8List.fromList(utf8.encode(csv));
  final BytesBuilder b = BytesBuilder();
  b.add(payload);
  b.add(_be32(payload.length));
  b.add(Uint8List.fromList(utf8.encode('QTag')));
  return b.takeBytes();
}

Uint8List _stag(String mid) {
  final Uint8List payload = Uint8List.fromList(utf8.encode('123,2,$mid'));
  final BytesBuilder b = BytesBuilder();
  b.add(payload);
  b.add(_be32(payload.length));
  b.add(Uint8List.fromList(utf8.encode('STag')));
  return b.takeBytes();
}

Uint8List _fakeFlac(int length) {
  final Uint8List plain = Uint8List.fromList(
    List<int>.generate(length, (int i) => (i * 31 + 7) & 0xFF),
  );
  final Uint8List magic = Uint8List.fromList(utf8.encode('fLaC'));
  plain.setRange(0, 4, magic);
  return plain;
}

void main() {
  group('老版 QTag 尾部', () {
    test('四段 CSV（多带音质字段）仍能解析出 EKey', () {
      const String ekey = 'QUJDREVGR0hJSktMTU5PUFFSU1RVVldYWVo=';
      final FooterInfo? info = parseFooter(_qtag(ekey, extraFields: 1));
      expect(info, isNotNull);
      expect(info!.type, FooterType.qtag);
      expect(info.ekey, ekey);
      expect(info.size, utf8.encode('$ekey,123,2,extra,more').length + 8);
    });

    test('版本位不是 2 也不再直接报错', () {
      const String ekey = 'QUJDREVGR0hJSktMTU5PUFFSU1RVVldYWVo=';
      final FooterInfo? info = parseFooter(_qtag(ekey, version: '1'));
      expect(info?.type, FooterType.qtag);
    });

    test('URL-safe EKey（-_ 字符集）被接受', () {
      const String ekey = 'QUJD_REVGR0hJSktMTU5PUFFSU1R-VVldYWVo';
      expect(parseFooter(_qtag(ekey))?.ekey, ekey);
    });

    test('过短的 EKey 不会被当成合法尾部', () {
      expect(() => parseFooter(_qtag('QUJD')), throwsA(isA<FooterParseException>()));
    });
  });

  group('EKey 封装变体', () {
    test('裸主密钥 base64 也能解出 fLaC（多策略回退）', () {
      final List<int> master = List<int>.generate(64, (int i) => (i * 7 + 3) & 0xFF);
      final Uint8List plain = _fakeFlac(1024);
      // Map 密码是逐字节异或，加密 == 解密。
      final Uint8List ciphered = MapCipher(master).decrypt(plain);
      final String ekey = base64.encode(master);

      final BytesBuilder file = BytesBuilder()
        ..add(ciphered)
        ..add(_qtag(ekey, extraFields: 1, version: '3'));

      final DecryptResult result = const QmcDecryptor().decrypt(
        file.takeBytes(),
        extHint: 'mflac0',
        inputName: '老歌 [mqms2].mflac0',
      );
      expect(result.extension, 'flac');
      expect(String.fromCharCodes(result.bytes.sublist(0, 4)), 'fLaC');
      expect(result.log.any((String l) => l.contains('解出 flac')), isTrue);
    });

    test('STag 无密钥且 v1 解不出时仍报 NO_EMBEDDED_KEY', () {
      final BytesBuilder file = BytesBuilder()
        ..add(Uint8List.fromList(List<int>.filled(1024, 0xAA)))
        ..add(_stag('002eKEHf1aJcDe'));
      expect(
        () => const QmcDecryptor().decrypt(file.takeBytes(), extHint: 'mflac0'),
        throwsA(
          isA<QmcException>().having(
            (QmcException e) => e.code,
            'code',
            kErrNoEmbeddedKey,
          ),
        ),
      );
    });
  });
}
