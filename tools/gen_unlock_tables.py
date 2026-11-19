#!/usr/bin/env python3
"""把 Flutter 版 media_unlock 里的常量表原样转成 Kotlin 源码。

为什么用脚本而不是手抄：KGM 三张表合计 833 个数、QMC v1 静态表 128 个，
手抄一次错一个字节就是"解出来全是噪声"，而且极难排查。
这里直接读 Dart 源，正则抽数字，输出 Kotlin，保证逐值一致。

用法：python tools/gen_unlock_tables.py
"""

import re
import pathlib

DART_ROOT = pathlib.Path(r"D:\Github\workhome\REmusic\packages\media_unlock\lib\src")
OUT_ROOT = pathlib.Path(r"D:\Github\workhome\REmusic-Compose\app\src\main\kotlin\com\re\music\data\unlock")

NUM = re.compile(r"0x[0-9A-Fa-f]+|\d+")


def extract(path: pathlib.Path, names: list[str]) -> dict[str, list[int]]:
    text = path.read_text(encoding="utf-8")
    result = {}
    for name in names:
        m = re.search(rf"\b{name}\s*=\s*<int>\[(.*?)\];", text, re.S)
        if not m:
            raise SystemExit(f"找不到 {name} in {path}")
        body = m.group(1)
        # 去掉行尾注释，避免把注释里的数字也吃进去
        body = re.sub(r"//[^\n]*", "", body)
        result[name] = [int(v, 0) for v in NUM.findall(body)]
    return result


def kotlin_array(values: list[int], indent: str = "        ", per_line: int = 16) -> str:
    lines = []
    for i in range(0, len(values), per_line):
        chunk = ", ".join(str(v) for v in values[i:i + per_line])
        lines.append(f"{indent}{chunk},")
    return "\n".join(lines)


def write(path: pathlib.Path, text: str) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text, encoding="utf-8")
    print(f"写入 {path.relative_to(path.parent.parent.parent.parent.parent.parent)}  {len(text)} 字节")


def gen_kgm():
    data = extract(DART_ROOT / "kgm" / "kgm_tables.dart",
                   ["kgmTable1", "kgmTable2", "kgmTableV2", "kgmVprKey", "kgmMagic"])
    tables = extract(DART_ROOT / "kgm" / "kgm_tables.dart", ["vprMagic"])
    out = f"""package com.re.music.data.unlock

/**
 * KGM / VPR 固定掩码表。
 *
 * 由 `tools/gen_unlock_tables.py` 从 Flutter 版 `media_unlock` 的 Dart 源码逐值导出，
 * 不要手改：一个字节错位就会让整首歌变成噪声，且极难定位。
 */
internal object KgmTables {{
    const val SIZE = 272

    val TABLE1 = intArrayOf(
{kotlin_array(data['kgmTable1'])}
    )

    val TABLE2 = intArrayOf(
{kotlin_array(data['kgmTable2'])}
    )

    val TABLE_V2 = intArrayOf(
{kotlin_array(data['kgmTableV2'])}
    )

    val VPR_KEY = intArrayOf(
{kotlin_array(data['kgmVprKey'])}
    )

    val MAGIC = intArrayOf(
{kotlin_array(data['kgmMagic'])}
    )

    val VPR_MAGIC = intArrayOf(
{kotlin_array(tables['vprMagic'])}
    )
}}
"""
    write(OUT_ROOT / "KgmTables.kt", out)


def gen_qmc_constants():
    data = extract(DART_ROOT / "qmc" / "constants.dart", ["v1StaticKey", "ekeyV2Key1", "ekeyV2Key2"])
    out = f"""package com.re.music.data.unlock

/**
 * QMC 解密所需的固定常量。
 *
 * `V1_STATIC_KEY` / EncV2 双层 TEA 密钥由 `tools/gen_unlock_tables.py` 从 Dart 源导出。
 */
internal object QmcConstants {{
    const val V1_KEY_SIZE = 128
    const val V1_OFFSET_BOUNDARY = 0x7FFF

    /** base64("QQMusic EncV2,Key:") */
    const val EKEY_V2_PREFIX = "UVFNdXNpYyBFbmNWMixLZXk6"

    const val TEA_DELTA = 0x9E3779B9.toInt()
    const val TEA_ROUNDS = 16
    const val TEA_SALT_LEN = 2
    const val TEA_ZERO_LEN = 7

    /** 主密钥 ≤ 长度用 Map 密码，否则用 RC4。 */
    const val MAP_KEY_MAX_LEN = 300

    const val RC4_FIRST_SEGMENT = 0x0080
    const val RC4_OTHER_SEGMENT = 0x1400
    const val RC4_STREAM_CACHE = RC4_OTHER_SEGMENT + 512

    val V1_STATIC_KEY = intArrayOf(
{kotlin_array(data['v1StaticKey'])}
    )

    val EKEY_V2_KEY1 = intArrayOf(
{kotlin_array(data['ekeyV2Key1'])}
    )

    val EKEY_V2_KEY2 = intArrayOf(
{kotlin_array(data['ekeyV2Key2'])}
    )

    /** 扩展名 → 嗅探失败时的兜底输出格式。 */
    val DEFAULT_EXT_MAP: Map<String, String> = mapOf(
        "mgg" to "ogg", "mgg0" to "ogg", "mggl" to "ogg", "mgg1" to "ogg",
        "mflac" to "flac", "mflac0" to "flac", "mmp4" to "mp4",
        "qmcflac" to "flac", "qmcogg" to "ogg", "qmc0" to "mp3", "qmc2" to "ogg",
        "qmc3" to "mp3", "qmc4" to "ogg", "qmc6" to "ogg", "qmc8" to "ogg",
        "bkcmp3" to "mp3", "bkcm4a" to "m4a", "bkcflac" to "flac", "bkcwav" to "wav",
        "bkcape" to "ape", "bkcogg" to "ogg", "bkcwma" to "wma", "tkm" to "m4a",
        "666c6163" to "flac", "6d7033" to "mp3", "6f6767" to "ogg",
        "6d3461" to "m4a", "776176" to "wav",
    )

    /** 扫描目录时筛选用：能解的加密格式全在这里。 */
    val UNLOCK_EXTENSIONS: Set<String> = setOf(
        "mgg", "mgg0", "mggl", "mgg1", "mflac", "mflac0", "mmp4",
        "qmcflac", "qmcogg", "qmc0", "qmc2", "qmc3", "qmc4", "qmc6", "qmc8",
        "bkcmp3", "bkcm4a", "bkcflac", "bkcwav", "bkcape", "bkcogg", "bkcwma",
        "tkm", "666c6163", "6d7033", "6f6767", "6d3461", "776176",
        "ncm", "kgm", "kgma", "vpr", "xm", "kgg",
    )
}}
"""
    write(OUT_ROOT / "QmcConstants.kt", out)


if __name__ == "__main__":
    gen_kgm()
    gen_qmc_constants()
