#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""生成 Dart 侧测试用的向量与合成样本。

思路：官方 WASM 的 decrypt 与 encrypt 是同一个异或运算（自反），
所以拿它把明文"加密"一遍就得到合法的 QMC 文件，再用它作为 oracle 校验 Dart 实现。

用法（需先 clone 参考仓库到 .tools/ref-qqdec）：
    python tool/gen_vectors.py
"""
import base64
import hashlib
import json
import os
import struct
import subprocess
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
PKG = HERE.parent
DATA = PKG / 'test' / 'data'
# 外部工具统一归档在 worktool，见 工具索引.md；换位置时设 WORKTOOL 环境变量
WORKTOOL = Path(os.environ.get('WORKTOOL', 'D:/Github/worktool'))
REF = WORKTOOL / '逆向工具' / '音乐解密参考' / 'qqmusic-decrypt'

sys.path.insert(0, str(REF))
import qmc_decrypt as Q  # noqa: E402

SALT = bytes([0xA5, 0x6E, 0x35, 0xBC, 0x7C, 0x31, 0x04, 0x55, 0xA0, 0xBF])


def craft_v1_ekey(master_key: bytes) -> str:
    header, plain = master_key[:8], master_key[8:]
    tea_key = bytearray()
    for sk, hk in zip(Q.EKEY_SIMPLE_KEY, header):
        tea_key.append(sk)
        tea_key.append(hk)
    cipher = Q.tea_cbc_encrypt(plain, bytes(tea_key), SALT)
    return base64.b64encode(header + cipher).decode()


def craft_v2_ekey(s_v1: str) -> str:
    inner = s_v1.encode('ascii') + b'\x00' * 8
    x = Q.tea_cbc_encrypt(inner, Q.EKEY_V2_KEY2, SALT)
    payload = Q.tea_cbc_encrypt(x, Q.EKEY_V2_KEY1, SALT)
    return Q.EKEY_V2_PREFIX.decode('ascii') + base64.b64encode(payload).decode()


def wasm_xor(ekey, data: bytes, mode: str, offset: int = 0) -> bytes:
    """用官方 WASM 对 data 做一次 QMC 变换（加解密同一操作）。

    数据走 stdin 而不是命令行参数：Windows 命令行上限约 32K 字符，
    几十 KB 的音频转成 hex 就超了（实测 WinError 206）。
    """
    r = subprocess.run(
        ['node', str(HERE / 'wasm_xor.js'), str(REF / 'reference' / 'loader.js'),
         ekey or '-', mode, str(offset)],
        input=data.hex(), capture_output=True, text=True)
    if r.returncode != 0:
        raise RuntimeError('node wasm failed: ' + r.stderr)
    return bytes.fromhex(r.stdout.strip())


def pc_v1_footer(ekey: str) -> bytes:
    payload = ekey.encode('ascii')
    return payload + struct.pack('<I', len(payload))


def qtag_footer(ekey: str, rid: int) -> bytes:
    payload = ('%s,%d,2' % (ekey, rid)).encode('utf-8')
    return payload + struct.pack('>I', len(payload)) + b'QTag'


def stag_footer(rid: int, mid: str) -> bytes:
    payload = ('%d,2,%s' % (rid, mid)).encode('utf-8')
    return payload + struct.pack('>I', len(payload)) + b'STag'


def musicex_footer(mid: str, filename: str) -> bytes:
    def u16(s, n):
        b = s.encode('utf-16-le')[:n]
        return b + b'\x00' * (n - len(b))

    inner = b'\x00' * 12 + u16(mid, 60) + u16(filename, 100) + b'\x00' * 4
    assert len(inner) == 0xB0, len(inner)
    payload2 = inner
    return (payload2 + struct.pack('<I', 0xC0) + struct.pack('<I', 1)
            + b'musicex\x00')


def fake_flac(n: int) -> bytes:
    """造一段以 fLaC 开头的伪音频数据（内容随机但头部可识别）。"""
    body = bytes((i * 37 + 11) & 0xFF for i in range(n - 4))
    return b'fLaC' + body


def fake_ogg(n: int) -> bytes:
    return b'OggS' + bytes((i * 53 + 7) & 0xFF for i in range(n - 4))


def main():
    DATA.mkdir(parents=True, exist_ok=True)
    vectors = {'ekey': [], 'cipher': [], 'files': []}

    # ---------- 1. EKey 向量 ----------
    short_master = bytes(range(16))                       # -> Map
    long_master = bytes((i * 7 + 3) & 0xFF for i in range(512))  # -> RC4
    ek_map = craft_v1_ekey(short_master)
    ek_rc4 = craft_v1_ekey(long_master)
    ek_map_v2 = craft_v2_ekey(ek_map)
    ek_rc4_v2 = craft_v2_ekey(ek_rc4)

    for name, ek, mk in (
        ('v1-map', ek_map, short_master),
        ('v1-rc4', ek_rc4, long_master),
        ('encv2-map', ek_map_v2, short_master),
        ('encv2-rc4', ek_rc4_v2, long_master),
    ):
        vectors['ekey'].append({
            'name': name, 'ekey': ek, 'masterHex': mk.hex(),
        })

    # ---------- 2. 密码向量（短样本，覆盖 Map / RC4）----------
    plain = bytes((i * 13 + 5) & 0xFF for i in range(512))
    for name, ek, mode in (
        ('map-512', ek_map, 'qmc2'),
        ('rc4-512', ek_rc4, 'qmc2'),
        ('qmc1-512', '', 'qmc1'),
    ):
        ct = wasm_xor(ek, plain, mode)
        vectors['cipher'].append({
            'name': name, 'ekey': ek, 'mode': mode,
            'plainHex': plain.hex(), 'cipherHex': ct.hex(), 'offset': 0,
        })

    # ---------- 3. 完整合成文件 ----------
    big = 0x9000  # 36864，跨过 v1 的 0x7FFF 边界与 RC4 的多个分段

    cases = [
        ('a_static.tkm', fake_flac(big), lambda d: d, 'v1'),
        ('b_map.mflac', fake_flac(big), lambda d: wasm_xor(ek_map, d, 'qmc2') + pc_v1_footer(ek_map), 'pcv1'),
        ('c_rc4.mgg', fake_ogg(big), lambda d: wasm_xor(ek_rc4, d, 'qmc2') + pc_v1_footer(ek_rc4), 'pcv1'),
        ('d_qtag.mgg', fake_ogg(big), lambda d: wasm_xor(ek_map_v2, d, 'qmc2') + qtag_footer(ek_map_v2, 123456), 'qtag'),
        ('e_stag.mflac', fake_flac(big), lambda d: wasm_xor(ek_map, d, 'qmc2') + stag_footer(654321, 'AIM0000abcdef'), 'stag'),
        ('f_musicex.mflac', fake_flac(big), lambda d: wasm_xor(ek_map, d, 'qmc2') + musicex_footer('AIM0000abcdef', 'F000test.mflac'), 'musicex'),
    ]

    for name, audio, pack, kind in cases:
        if kind == 'v1':
            blob = wasm_xor('', audio, 'qmc1')
        else:
            blob = pack(audio)
        (DATA / name).write_bytes(blob)
        expected = audio if kind != 'v1' else audio
        (DATA / (name + '.expected')).write_bytes(expected)
        vectors['files'].append({
            'name': name,
            'kind': kind,
            'size': len(blob),
            'sha256': hashlib.sha256(blob).hexdigest(),
            'plainSha256': hashlib.sha256(expected).hexdigest(),
            'plainSize': len(expected),
        })

    (PKG / 'test' / 'vectors.json').write_text(
        json.dumps(vectors, indent=2, ensure_ascii=False), encoding='utf-8')

    print('wrote %d ekey / %d cipher / %d files'
          % (len(vectors['ekey']), len(vectors['cipher']), len(vectors['files'])))
    for f in vectors['files']:
        print('  %-20s %6d bytes  %s' % (f['name'], f['size'], f['kind']))


if __name__ == '__main__':
    main()
