import 'dart:convert';
import 'dart:io';
import 'dart:math';
import 'dart:typed_data';

import 'package:crypto/crypto.dart' as crypto;
import 'package:pointycastle/export.dart';

/// 洛雪 `lx.utils` 的 Dart 侧实现：buffer / crypto / zlib。
///
/// 这些能力以「Dart 闭包」形式注入 QuickJS 沙箱，被 `globalThis.lx.utils`
/// 调用。全部是纯计算，不依赖沙箱，可单独单元测试。
///
/// 二进制参数统一用 [Uint8List]（沙箱里对应 ArrayBuffer，双向自动转换）。
/// 只做洛雪脚本实际会用到的那部分，不追求完整 crypto 库。
class LxUtils {
  const LxUtils();

  // ---------------------------------------------------------------- buffer

  /// 字符串 → 字节（默认 UTF-8）。
  Uint8List bufferFrom(String input) => Uint8List.fromList(utf8.encode(input));

  /// 字节 → 字符串，format 支持 utf8 / hex / base64 / latin1。
  String bufToString(Uint8List bytes, String format) {
    switch (format.toLowerCase()) {
      case 'hex':
        return _toHex(bytes);
      case 'base64':
        return base64Encode(bytes);
      case 'latin1':
        return latin1.decode(bytes, allowInvalid: true);
      case 'utf8':
      default:
        return utf8.decode(bytes, allowMalformed: true);
    }
  }

  // ---------------------------------------------------------------- crypto

  /// MD5，返回 hex 字符串。
  String md5(String input) => crypto.md5.convert(utf8.encode(input)).toString();

  /// AES 加密。mode 形如 `aes-128-ecb` / `aes-128-cbc` 等；ECB 无需 iv。
  /// 采用 PKCS7 填充（Node crypto 的默认行为）。
  Uint8List aesEncrypt(Uint8List data, String mode, Uint8List key, Uint8List? iv) {
    final List<String> parts = mode.toLowerCase().split('-');
    final bool cbc = parts.isNotEmpty && parts.last == 'cbc';

    final BlockCipher engine = AESEngine();
    final PaddedBlockCipherImpl cipher = PaddedBlockCipherImpl(
      PKCS7Padding(),
      cbc ? CBCBlockCipher(engine) : ECBBlockCipher(engine),
    );

    if (cbc) {
      cipher.init(
        true,
        PaddedBlockCipherParameters<ParametersWithIV<KeyParameter>, Null>(
          ParametersWithIV(KeyParameter(key), iv ?? Uint8List(16)),
          null,
        ),
      );
    } else {
      cipher.init(
        true,
        PaddedBlockCipherParameters<KeyParameter, Null>(KeyParameter(key), null),
      );
    }
    return cipher.process(data);
  }

  /// AES 解密（部分脚本会反过来解平台返回的密文）。与 [aesEncrypt] 对称。
  Uint8List aesDecrypt(Uint8List data, String mode, Uint8List key, Uint8List? iv) {
    final List<String> parts = mode.toLowerCase().split('-');
    final bool cbc = parts.isNotEmpty && parts.last == 'cbc';

    final BlockCipher engine = AESEngine();
    final PaddedBlockCipherImpl cipher = PaddedBlockCipherImpl(
      PKCS7Padding(),
      cbc ? CBCBlockCipher(engine) : ECBBlockCipher(engine),
    );

    if (cbc) {
      cipher.init(
        false,
        PaddedBlockCipherParameters<ParametersWithIV<KeyParameter>, Null>(
          ParametersWithIV(KeyParameter(key), iv ?? Uint8List(16)),
          null,
        ),
      );
    } else {
      cipher.init(
        false,
        PaddedBlockCipherParameters<KeyParameter, Null>(KeyParameter(key), null),
      );
    }
    return cipher.process(data);
  }

  /// RSA 公钥加密（PKCS#1 v1.5）。key 为 PEM 或裸 base64(DER)。
  /// 长明文需要分块，这里按 2048/1024 位公钥的常见块大小处理。
  Uint8List rsaEncrypt(Uint8List data, String key) {
    final RSAPublicKey rsaKey = _parseRsaPublicKey(key);
    final AsymmetricBlockCipher cipher = PKCS1Encoding(RSAEngine());
    cipher.init(true, PublicKeyParameter<RSAPublicKey>(rsaKey));

    // 每块最大长度 = 模长字节数 - 11（PKCS1 开销）。
    final int keyBytes = (rsaKey.modulus!.bitLength + 7) ~/ 8;
    final int blockSize = keyBytes - 11;
    final BytesBuilder out = BytesBuilder();
    for (int i = 0; i < data.length; i += blockSize) {
      final int end = (i + blockSize > data.length) ? data.length : i + blockSize;
      out.add(cipher.process(data.sublist(i, end)));
    }
    return out.toBytes();
  }

  /// 生成随机字节。
  Uint8List randomBytes(int size) {
    final SecureRandom rng = _secureRandom();
    final Uint8List out = Uint8List(size);
    for (int i = 0; i < size; i++) {
      out[i] = rng.nextUint8();
    }
    return out;
  }

  RSAPublicKey _parseRsaPublicKey(String key) {
    final Uint8List der = _pemToDer(key);
    final _DerReader r = _DerReader(der);

    // 顶层 SEQUENCE（SubjectPublicKeyInfo）
    _expectTag(r, 0x30);
    r.readLength();

    // AlgorithmIdentifier ::= SEQUENCE { OID, NULL } —— 整段跳过。
    _expectTag(r, 0x30);
    r.readBytes(r.readLength());

    // subjectPublicKey ::= BIT STRING，内容（跳过 unused-bits 字节）是 RSAPublicKey 的 DER。
    _expectTag(r, 0x03);
    final Uint8List bitBytes = r.readBytes(r.readLength());
    final Uint8List rsaDer =
        Uint8List.fromList(bitBytes.length > 1 ? bitBytes.sublist(1) : bitBytes);

    // RSAPublicKey ::= SEQUENCE { INTEGER modulus, INTEGER publicExponent }
    final _DerReader r2 = _DerReader(rsaDer);
    _expectTag(r2, 0x30);
    r2.readLength();
    final BigInt modulus = r2.readInteger();
    final BigInt exponent = r2.readInteger();
    return RSAPublicKey(modulus, exponent);
  }

  Uint8List _pemToDer(String key) {
    final String base64Text = key
        .replaceAll('-----BEGIN PUBLIC KEY-----', '')
        .replaceAll('-----END PUBLIC KEY-----', '')
        .replaceAll('-----BEGIN RSA PUBLIC KEY-----', '')
        .replaceAll('-----END RSA PUBLIC KEY-----', '')
        .replaceAll(RegExp(r'\s+'), '');
    return Uint8List.fromList(base64.decode(base64Text));
  }

  // ---------------------------------------------------------------- zlib

  /// zlib 解压（Node `zlib.inflate`，zlib 头）。
  Future<Uint8List> inflate(Uint8List data) async {
    try {
      return Uint8List.fromList(ZLibDecoder().convert(data));
    } catch (_) {
      // 部分数据其实是 raw deflate（无 zlib 头），兜底再试。
      return Uint8List.fromList(ZLibDecoder(raw: true).convert(data));
    }
  }

  /// zlib 压缩（Node `zlib.deflate`）。
  Future<Uint8List> deflate(Uint8List data) async {
    return Uint8List.fromList(ZLibEncoder().convert(data));
  }

  // ---------------------------------------------------------------- 工具

  static String _toHex(Uint8List bytes) {
    final StringBuffer sb = StringBuffer();
    for (final int b in bytes) {
      sb.write(b.toRadixString(16).padLeft(2, '0'));
    }
    return sb.toString();
  }

  /// 每次独立生成，避免 SecureRandom 状态共享问题。
  SecureRandom _secureRandom() {
    final FortunaRandom rng = FortunaRandom();
    final Random source = Random.secure();
    final Uint8List seed = Uint8List(32);
    for (int i = 0; i < seed.length; i++) {
      seed[i] = source.nextInt(256);
    }
    rng.seed(KeyParameter(seed));
    return rng;
  }
}

/// 极简 ASN.1 DER 读取器，只够解析 RSA 公钥（SEQUENCE / INTEGER / BIT STRING）。
class _DerReader {
  _DerReader(this.data);

  final Uint8List data;
  int pos = 0;

  int readTag() {
    if (pos >= data.length) throw const FormatException('DER 越界（tag）');
    return data[pos++];
  }

  int readLength() {
    if (pos >= data.length) throw const FormatException('DER 越界（length）');
    int len = data[pos++];
    if (len < 0x80) return len;
    final int n = len & 0x7f;
    int result = 0;
    for (int i = 0; i < n; i++) {
      if (pos >= data.length) throw const FormatException('DER 越界（长 length）');
      result = (result << 8) | data[pos++];
    }
    return result;
  }

  Uint8List readBytes(int len) {
    if (pos + len > data.length) throw const FormatException('DER 越界（value）');
    final Uint8List out = data.sublist(pos, pos + len);
    pos += len;
    return out;
  }

  BigInt readInteger() {
    _expectTag(this, 0x02);
    final Uint8List bytes = readBytes(readLength());
    return _bytesToBigInt(bytes);
  }
}

void _expectTag(_DerReader r, int tag) {
  final int actual = r.readTag();
  if (actual != tag) {
    throw FormatException('DER tag 不匹配：期望 0x${tag.toRadixString(16)}，'
        '实际 0x${actual.toRadixString(16)}');
  }
}

BigInt _bytesToBigInt(Uint8List bytes) {
  BigInt result = BigInt.zero;
  for (final int b in bytes) {
    result = (result << 8) | BigInt.from(b);
  }
  return result;
}

