#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""生成 NCM / KGM / XM 的合成样本，并用独立实现交叉验证。

* NCM：用 libtakiyasha（第三方 Python 库）反解，验证容器与密钥派生
* KGM：用 libtakiyasha 的 KGMCryptoLegacy 反解，验证容器与掩码公式
* XM ：按公开算法正向构造，用同算法反解（无独立实现可对拍，标注为 round-trip）
"""
from __future__ import annotations

import base64
import hashlib
import io
import json
import os
import struct
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
PKG = HERE.parent
DATA = PKG / 'test' / 'data'
sys.path.insert(0, str(HERE))

from gen_vectors import WORKTOOL, fake_flac, fake_ogg  # noqa: E402

KGM_REF = WORKTOOL / '逆向工具' / '音乐解密参考' / 'kugou-audio-unlock'

NCM_CORE_KEY = b'hzHRAmso5kInbaxW'
XM_KEY_STAGE1 = b'ximalayaximalayaximalayaximalaya'
XM_PADDING = '123456781234567812345678'


# --------------------------------------------------------------------------
# NCM
# --------------------------------------------------------------------------
def ncm_keystream(master_key: bytes) -> bytes:
    """libtakiyasha ARC4 的 256 字节密钥流。"""
    key_len = len(master_key)
    S = bytearray(range(256))
    j = 0
    for i in range(256):
        j = (j + S[i] + master_key[i % key_len]) % 256
        S[i], S[j] = S[j], S[i]
    ks = bytearray(256)
    # 注意下标顺序：i 是 RC4 的迭代序号（1..256），idx 才是输出下标（0..255）
    for i, idx in enumerate(range(256), start=1):
        i %= 256
        si = S[i]
        sj = S[(i + si) % 256]
        ks[idx] = S[(si + sj) % 256]
    return bytes(ks)


def build_ncm(audio: bytes, master_key: bytes, cover: bytes = b'') -> bytes:
    from Crypto.Cipher import AES
    from Crypto.Util.Padding import pad

    key_blob = AES.new(NCM_CORE_KEY, AES.MODE_ECB).encrypt(
        pad(b'neteasecloudmusic' + master_key, 16))
    key_blob_x = bytes(b ^ 0x64 for b in key_blob)

    meta = b''  # 不写 163key，读端只会告警不会失败
    meta_x = bytes(b ^ 0x63 for b in meta)

    ks = ncm_keystream(master_key)
    enc_audio = bytes(b ^ ks[i % 256] for i, b in enumerate(audio))

    out = io.BytesIO()
    out.write(b'CTENFDAM\x01\x70')
    out.write(struct.pack('<I', len(key_blob_x)))
    out.write(key_blob_x)
    out.write(struct.pack('<I', len(meta_x)))
    out.write(meta_x)
    out.write(b'\x00' * 4)                      # crc32 占位
    out.write(b'\x00')                          # 1 字节空隙
    cover_space = max(len(cover), 0x400)
    out.write(struct.pack('<I', cover_space))
    out.write(struct.pack('<I', len(cover)))
    out.write(cover.ljust(cover_space, b'\x00'))
    out.write(enc_audio)
    return out.getvalue()


def verify_ncm(path: Path, expected: bytes) -> bool:
    from libtakiyasha.ncm import NCM
    with NCM.open(path, core_key=NCM_CORE_KEY) as f:
        got = f.read()
    return got == expected


# --------------------------------------------------------------------------
# KGM
# --------------------------------------------------------------------------
KGM_MAGIC = bytes([0x7c, 0xd5, 0x32, 0xeb, 0x86, 0x02, 0x7f, 0x4b,
                   0xa8, 0xaf, 0xa6, 0x8e, 0x0f, 0xff, 0x99, 0x14])


def build_kgm(audio: bytes, key16: bytes) -> bytes:
    header_len = 0x3C
    filekey = key16 + b'\x00'
    # 解密是 D(x) = T(mask ^ x ^ key)，T 自反但整体不是 —— 不能直接拿 D 当加密用。
    # 正确逆运算：enc = T(plain) ^ mask ^ key
    sys.path.insert(0, str(KGM_REF))
    import decrypt_kgm as K

    def _enc_byte(plain, key17, offset):
        t = plain ^ ((plain & 0x0F) << 4)
        return t ^ K._mask_v2(offset) ^ key17[offset % 17]

    enc = bytes(_enc_byte(b, filekey, i) for i, b in enumerate(audio))

    out = io.BytesIO()
    out.write(KGM_MAGIC)
    out.write(struct.pack('<I', header_len))
    out.write(struct.pack('<I', 3))            # encryption_version
    out.write(struct.pack('<I', 1))            # core_key_slot
    out.write(key16)                            # core_key_test_data
    out.write(os.urandom(16))                   # master_key（本算法未用到）
    out.write(b'\x00' * (header_len - 0x3C))
    out.write(enc)
    return out.getvalue()


def verify_kgm(path: Path, expected: bytes) -> bool:
    from libtakiyasha.kgmvpr import KGMorVPR
    sys.path.insert(0, str(KGM_REF))
    import decrypt_kgm as K
    with KGMorVPR.open(path, table1=K.table1, table2=K.table2, tablev2=K.tableV2) as f:
        got = f.read()
    return got == expected


# --------------------------------------------------------------------------
# XM（喜马拉雅）
# --------------------------------------------------------------------------
def _syncsafe(n: int) -> bytes:
    return bytes([(n >> 21) & 0x7F, (n >> 14) & 0x7F, (n >> 7) & 0x7F, n & 0x7F])


def _frame(fid: str, text: str, version: int = 3) -> bytes:
    body = b'\x03' + text.encode('utf-8')       # 编码字节 3 = UTF-8
    size = _syncsafe(len(body)) if version >= 4 else struct.pack('>I', len(body))
    pad = b'\x00' * (2 if version >= 4 else 0)
    return fid.encode() + size + b'\x00\x00' + body + pad


def build_xm(audio: bytes, track_id: str, isrc_hex: str) -> bytes:
    from Crypto.Cipher import AES
    from Crypto.Util.Padding import pad, unpad

    track_key = (XM_PADDING[:24 - len(track_id)] + track_id).encode()
    iv2 = track_key[:16]

    # Stage 3 逆运算：音频 → base64 串 → TSSE 承担前缀
    b64 = base64.b64encode(audio).decode()
    tsse = b64[:8]          # 前 8 个字符放进 TSSE
    rest_b64 = b64[8:]

    # Stage 2 逆运算：base64 串 → AES-192-CBC 加密
    stage2 = AES.new(track_key, AES.MODE_CBC, iv2).encrypt(pad(rest_b64.encode(), 16))
    stage2_b64 = base64.b64encode(stage2)

    # Stage 1 逆运算：AES-256-CBC 加密，IV 来自 ISRC
    iv1 = bytes.fromhex(isrc_hex)
    encrypted = AES.new(XM_KEY_STAGE1, AES.MODE_CBC, iv1).encrypt(
        pad(stage2_b64, 16))

    frames = (_frame('TIT2', 'Test Song') + _frame('TPE1', 'Test Artist') +
              _frame('TRCK', track_id) + _frame('TSRC', isrc_hex) +
              _frame('TSSE', tsse) + _frame('TSIZ', str(len(encrypted))) + b'\x00' * 32)
    header = b'ID3\x03\x00\x00' + _syncsafe(len(frames)) + frames
    return header + encrypted


def verify_xm(path: Path, expected: bytes, track_id: str, isrc_hex: str) -> bool:
    """用同一套公开算法正向反解，验证 Dart/Python 两侧实现一致。"""
    from Crypto.Cipher import AES
    from Crypto.Util.Padding import pad, unpad

    raw = path.read_bytes()
    frames, header_size = _read_id3(raw)
    size = int(_decode(frames['TSIZ']))
    enc = raw[header_size:header_size + size]
    rest = raw[header_size + size:]

    stage1 = AES.new(XM_KEY_STAGE1, AES.MODE_CBC, bytes.fromhex(_decode(frames['TSRC']))).decrypt(
        pad(enc, 16))
    printable = _printable(stage1)
    stage2 = base64.b64decode(printable)
    tk = (XM_PADDING[:24 - len(track_id)] + track_id).encode()
    stage2_plain = unpad(AES.new(tk, AES.MODE_CBC, tk[:16]).decrypt(stage2), 16).decode()
    audio = base64.b64decode(_decode(frames['TSSE']) + stage2_plain)
    return audio + rest == expected


def _decode(content: bytes) -> str:
    if not content:
        return ''
    enc = content[0]
    if enc == 1:
        return content[3:].decode('utf-16-le', 'ignore')
    if enc == 3:
        return content[1:].decode('utf-8', 'ignore')
    return content[1:].decode('latin1', 'ignore')


def _read_id3(raw: bytes):
    assert raw[:3] == b'ID3'
    version = raw[3]
    tag_size = (raw[6] << 21) | (raw[7] << 14) | (raw[8] << 7) | raw[9]
    body = raw[10:10 + tag_size]
    frames = {}
    pos = 0
    while pos + 10 <= len(body) and body[pos] != 0:
        fid = body[pos:pos + 4].decode('latin1')
        if version >= 4:
            fsize = (body[pos + 4] << 21) | (body[pos + 5] << 14) | (body[pos + 6] << 7) | body[pos + 7]
        else:
            fsize = struct.unpack('>I', body[pos + 4:pos + 8])[0]
        frames[fid] = body[pos + 10:pos + 10 + fsize]
        pos += 10 + fsize
    return frames, tag_size + 10


def _printable(data: bytes) -> bytes:
    for i, b in enumerate(data):
        if b < 0x20 or b > 0x7E:
            return data[:i]
    return data


def main():
    DATA.mkdir(parents=True, exist_ok=True)
    manifest = {}

    audio_flac = fake_flac(0x6000)
    audio_ogg = fake_ogg(0x5000)

    ncm = build_ncm(audio_flac, bytes(range(16)))
    p = DATA / 'g_ncm.ncm'
    p.write_bytes(ncm)
    ok = verify_ncm(p, audio_flac)
    manifest['g_ncm.ncm'] = ok
    print('ncm  libtakiyasha 反解:', 'OK' if ok else 'FAIL')

    kgm = build_kgm(audio_ogg, bytes((i * 11 + 5) & 0xFF for i in range(16)))
    p = DATA / 'h_kgm.kgm'
    p.write_bytes(kgm)
    ok = verify_kgm(p, audio_ogg)
    manifest['h_kgm.kgm'] = ok
    print('kgm  libtakiyasha 反解:', 'OK' if ok else 'FAIL')

    xm_audio = fake_flac(0x1200)
    xm = build_xm(xm_audio, '1234567', 'ABCDEF0123456789ABCDEF0123456789')
    p = DATA / 'i_xm.xm'
    p.write_bytes(xm)
    ok = verify_xm(p, xm_audio, '1234567', 'ABCDEF0123456789ABCDEF0123456789')
    manifest['i_xm.xm'] = ok
    print('xm   同算法反解:', 'OK' if ok else 'FAIL')

    for name, audio in (('g_ncm.ncm', audio_flac), ('h_kgm.kgm', audio_ogg), ('i_xm.xm', xm_audio)):
        (DATA / (name + '.expected')).write_bytes(audio)

    print(json.dumps({k: {'ok': v, 'sha256': hashlib.sha256((DATA / k).read_bytes()).hexdigest()}
                      for k, v in manifest.items()}, indent=2))


if __name__ == '__main__':
    main()
