package com.re.music.data.unlock

import kotlin.math.min

/**
 * 无 EKey 时「自救」解密 QMC v2 的 MapCipher 文件。
 *
 * 原理：MapCipher 的密钥流只有 128 字节并且循环使用，
 * 而明文 FLAC 的头部区域（STREAMINFO / SEEKTABLE / PADDING / 起始静音帧）里
 * 有大量 0x00 字节，于是
 * ```
 * cipher[pos] = plain[pos] ^ key[pos % 128]
 * plain == 0  ⇒ cipher == key[pos % 128]
 * ```
 * 把文件前 0x7000 字节按 128 个相位分组、每组取字节众数，就能反推出完整的
 * 128 字节密钥流，再用 qmc1Transform 全文解密。
 *
 * 这不是「猜密钥」：恢复出来的必须通过音频结构校验，否则一律回退为「需 EKey」。
 * 移植自 Flutter 版 `media_unlock/lib/src/qmc/keystream_recovery.dart`。
 */
internal object QmcRecovery {

    /** 相位取样窗口。必须 < 0x8000，超了相位就不是严格的 pos % 128。 */
    private const val SAMPLE_WINDOW = 0x7000

    /** 结构校验用的解密窗口（只要覆盖 FLAC metadata 链就够了）。 */
    private const val PROBE_WINDOW = 0x8000

    /** 一组样本里众数至少要拿到的票数；低于它说明明文没有可统计的零填充。 */
    private const val MIN_VOTES = 12

    data class Result(
        val bytes: ByteArray,
        val extension: String,
        val log: List<String>,
        val votes: Int,
    )

    private val KNOWN_PREFIXES = listOf(
        intArrayOf(0x66, 0x4C, 0x61, 0x43, 0x00, 0x00, 0x00, 0x22), // fLaC + STREAMINFO(34)
        intArrayOf(0x4F, 0x67, 0x67, 0x53, 0x00, 0x02), // OggS
        intArrayOf(0x49, 0x44, 0x33, 0x03), // ID3v2.3
        intArrayOf(0x52, 0x49, 0x46, 0x46), // RIFF
    )

    /** 尝试无 EKey 解开 [audio]（已裁剪掉 QMC 尾部）。失败返回 null。 */
    fun tryRecover(audio: ByteArray): Result? {
        if (audio.size < 0x1000) return null

        val window = min(audio.size, SAMPLE_WINDOW)
        val samplesPerPhase = window / QmcConstants.V1_KEY_SIZE
        val key = IntArray(QmcConstants.V1_KEY_SIZE)
        val hist = Array(QmcConstants.V1_KEY_SIZE) { IntArray(256) }
        val bestCount = IntArray(QmcConstants.V1_KEY_SIZE)
        var totalVotes = 0

        for (off in 0 until window) {
            val phase = off and (QmcConstants.V1_KEY_SIZE - 1)
            val v = audio[off].toInt() and 0xFF
            val counts = hist[phase]
            val c = counts[v] + 1
            counts[v] = c
            if (c > bestCount[phase]) {
                bestCount[phase] = c
                key[phase] = v
            }
        }
        for (phase in 0 until QmcConstants.V1_KEY_SIZE) {
            totalVotes += bestCount[phase]
        }
        val avgVotes = totalVotes / QmcConstants.V1_KEY_SIZE

        val log = mutableListOf(
            "相位取样 $window 字节 / 每相位 $samplesPerPhase 样本，众数平均 $avgVotes 票",
        )
        if (avgVotes < MIN_VOTES) {
            log.add("明文缺少可统计的零填充，密钥流恢复不适用")
            return null
        }

        val candidates = mutableListOf(key.copyOf())
        for (prefix in KNOWN_PREFIXES) {
            if (audio.size < prefix.size) continue
            val alt = key.copyOf()
            for (i in prefix.indices) {
                alt[i and (QmcConstants.V1_KEY_SIZE - 1)] = (audio[i].toInt() and 0xFF) xor prefix[i]
            }
            candidates.add(alt)
        }

        val probeLen = min(audio.size, PROBE_WINDOW)

        for (candidate in candidates) {
            val head = QmcCipher.qmc1Transform(audio.copyOfRange(0, probeLen), 0, candidate)
            val ext = AudioType.detectExtension(head)
            if (ext == "bin") continue
            if (!verifyQuick(head, ext)) continue

            // 头部过关再全文解密 + 全文校验，避免把「碰巧撞上 magic」的乱码交付出去
            val plain = QmcCipher.qmc1Transform(audio, 0, candidate)
            if (!verifyFull(plain, ext)) {
                log.add("候选密钥解出 $ext 但全文结构校验未通过")
                continue
            }
            log.add("无 EKey 恢复 128 字节密钥流成功，解出 $ext")
            return Result(plain, ext, log, avgVotes)
        }

        log.add("密钥流恢复未通过音频结构校验，回退为「需 EKey」")
        return null
    }

    private fun verifyQuick(head: ByteArray, ext: String): Boolean = when (ext) {
        "flac" -> flacStreamInfoOk(head)
        "ogg" -> head.size > 6 && head[4].toInt() == 0 && (head[5].toInt() and 0xF8) == 0
        "wav" -> hasAscii(head, 8, "WAVE")
        "mp4", "m4a", "m4b" -> hasAscii(head, 4, "ftyp")
        "mp3", "aac" -> true // detectExtension 已做过 3 帧链式校验
        else -> false
    }

    private fun verifyFull(p: ByteArray, ext: String): Boolean = when (ext) {
        "flac" -> verifyFlacChain(p)
        "ogg" -> countBytes(p, intArrayOf(0x4F, 0x67, 0x67, 0x53), 0x400000) >= 3
        "wav" -> hasAscii(p, 8, "WAVE") && hasAscii(p, 12, "fmt ")
        "mp4", "m4a", "m4b" -> hasAscii(p, 4, "ftyp") &&
            (hasAsciiInWindow(p, 0, 0x10000, "moov") || hasAsciiInWindow(p, 0, 0x10000, "mdat"))
        "mp3" -> countFrameSync(p, 0xFE, 0xFA) >= frameLimit(p) / 8192
        "aac" -> countFrameSync(p, 0xFE, 0xF0) >= frameLimit(p) / 8192
        else -> false
    }

    private fun be24(b: ByteArray, off: Int): Int =
        ((b[off].toInt() and 0xFF) shl 16) or
            ((b[off + 1].toInt() and 0xFF) shl 8) or
            (b[off + 2].toInt() and 0xFF)

    private fun flacStreamInfoOk(p: ByteArray): Boolean {
        if (p.size < 42) return false
        if ((p[0].toInt() and 0xFF) != 0x66 || (p[1].toInt() and 0xFF) != 0x4C ||
            (p[2].toInt() and 0xFF) != 0x61 || (p[3].toInt() and 0xFF) != 0x43
        ) {
            return false
        }
        // 第一个 metadata block 必须是 STREAMINFO，长度固定 34
        if ((p[4].toInt() and 0x7F) != 0) return false
        if (be24(p, 5) != 34) return false
        val minBlock = ((p[8].toInt() and 0xFF) shl 8) or (p[9].toInt() and 0xFF)
        val maxBlock = ((p[10].toInt() and 0xFF) shl 8) or (p[11].toInt() and 0xFF)
        return minBlock >= 16 && maxBlock >= minBlock && maxBlock <= 65535
    }

    /** 解析 FLAC metadata 链，并要求链尾紧跟一个合法帧同步。 */
    private fun verifyFlacChain(p: ByteArray): Boolean {
        if (!flacStreamInfoOk(p)) return false
        var off = 4
        var blocks = 0
        while (off + 4 <= p.size && blocks < 32) {
            val flags = p[off].toInt() and 0xFF
            val len = be24(p, off + 1)
            val type = flags and 0x7F
            if (len > 0x100000) return false
            if (type == 0 && (blocks != 0 || len != 34)) return false
            off += 4 + len
            blocks++
            if ((flags and 0x80) != 0) {
                // last block：后面 64 字节内应出现 FLAC 帧同步 0xFF 0xF8..0xFB
                val end = min(off + 64, p.size)
                var i = off
                while (i + 1 < end) {
                    if ((p[i].toInt() and 0xFF) == 0xFF && ((p[i + 1].toInt() and 0xFC) == 0xF8)) {
                        return true
                    }
                    i++
                }
                return false
            }
            if (off > p.size) return false
        }
        return false
    }

    private fun hasAscii(b: ByteArray, off: Int, s: String): Boolean {
        if (off < 0 || off + s.length > b.size) return false
        for (i in s.indices) {
            if ((b[off + i].toInt() and 0xFF) != s[i].code) return false
        }
        return true
    }

    private fun hasAsciiInWindow(b: ByteArray, off: Int, len: Int, s: String): Boolean {
        val end = min(off + len, b.size)
        var i = off
        while (i + s.length <= end) {
            if (hasAscii(b, i, s)) return true
            i++
        }
        return false
    }

    private fun countBytes(b: ByteArray, pattern: IntArray, limit: Int): Int {
        val end = min(b.size, limit)
        var n = 0
        var i = 0
        while (i + pattern.size <= end) {
            var ok = true
            for (j in pattern.indices) {
                if ((b[i + j].toInt() and 0xFF) != pattern[j]) {
                    ok = false
                    break
                }
            }
            if (ok) n++
            i++
        }
        return n
    }

    private fun frameLimit(b: ByteArray) = min(b.size, 0x400000)

    private fun countFrameSync(b: ByteArray, mask: Int, value: Int): Int {
        val end = frameLimit(b)
        var n = 0
        var i = 0
        while (i + 1 < end) {
            if ((b[i].toInt() and 0xFF) == 0xFF && ((b[i + 1].toInt() and mask) == value)) n++
            i++
        }
        return n
    }
}
