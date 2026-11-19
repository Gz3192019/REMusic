package com.re.music.data.unlock

/**
 * QMC 解密所需的固定常量。
 *
 * `V1_STATIC_KEY` / EncV2 双层 TEA 密钥由 `tools/gen_unlock_tables.py` 从 Dart 源导出。
 */
internal object QmcConstants {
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
        195, 74, 214, 202, 144, 103, 247, 82, 216, 161, 102, 98, 159, 91, 9, 0,
        195, 94, 149, 35, 159, 19, 17, 126, 216, 146, 63, 188, 144, 187, 116, 14,
        195, 71, 116, 61, 144, 170, 63, 81, 216, 244, 17, 132, 159, 222, 149, 29,
        195, 198, 9, 213, 159, 250, 102, 249, 216, 240, 247, 160, 144, 161, 214, 243,
        195, 243, 214, 161, 144, 160, 247, 240, 216, 249, 102, 250, 159, 213, 9, 198,
        195, 29, 149, 222, 159, 132, 17, 244, 216, 81, 63, 170, 144, 61, 116, 71,
        195, 14, 116, 187, 144, 188, 63, 146, 216, 126, 17, 19, 159, 35, 149, 94,
        195, 0, 9, 91, 159, 98, 102, 161, 216, 82, 247, 103, 144, 202, 214, 74,
    )

    val EKEY_V2_KEY1 = intArrayOf(
        51, 56, 54, 90, 74, 89, 33, 64, 35, 42, 36, 37, 94, 38, 41, 40,
    )

    val EKEY_V2_KEY2 = intArrayOf(
        42, 42, 35, 33, 40, 35, 36, 37, 38, 94, 97, 49, 99, 90, 44, 84,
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
}
