package com.re.music.data.unlock

import kotlin.math.min

/**
 * QMC 解密主流程：判定容器 → 取密钥 → 选密码 → 解密 → 嗅探真实格式。
 *
 * 移植自 Flutter 版 `media_unlock/lib/src/qmc/qmc_decryptor.dart`。
 */
internal object QmcDecryptor {

    const val ERR_NO_EMBEDDED_KEY = "NO_EMBEDDED_KEY"
    const val ERR_NOT_QMC = "NOT_QMC"

    class QmcException(message: String, val code: String? = null) : Exception(message)

    data class Result(
        val bytes: ByteArray,
        /** 真实音频格式（不是源文件扩展名）。 */
        val extension: String,
        val footer: QmcFooter.Info? = null,
        val log: List<String> = emptyList(),
    )

    /**
     * 解密内存中的整个文件内容。
     *
     * [ekey] 用于补上文件里没有的密钥（STag / MusicEx 格式）；
     * [extHint] 是嗅探失败时的扩展名兜底（一般传源文件扩展名）。
     */
    fun decrypt(data: ByteArray, ekey: String? = null, extHint: String? = null): Result {
        val log = mutableListOf<String>()
        if (data.isEmpty()) throw QmcException("文件为空", ERR_NOT_QMC)

        val tailStart = if (data.size > 1024) data.size - 1024 else 0
        val tail = data.copyOfRange(tailStart, data.size)

        var footer: QmcFooter.Info? = null
        try {
            footer = QmcFooter.parse(tail)
        } catch (e: QmcFooter.ParseException) {
            log.add("尾部解析失败: ${e.message}")
        }

        if (footer != null) {
            log.add("检测到尾部: ${footer.type.label}，裁剪 ${footer.size} 字节")

            val keyStr = footer.ekey ?: ekey
            if (keyStr != null) {
                if (footer.size > data.size) {
                    throw QmcException("尾部长度超过文件长度，文件可能已损坏")
                }
                val ok = tryKeyVariants(data, footer, keyStr, log)
                if (ok != null) return ok

                // 所有密钥形态都没解出音频头：不再把乱码当音频写出，
                // 只按扩展名兜底返回原始密文，让调用方的标签探测去判死。
                val audio = data.copyOfRange(0, data.size - footer.size)
                val recovered = QmcRecovery.tryRecover(audio)
                if (recovered != null) {
                    log.addAll(recovered.log)
                    return Result(recovered.bytes, recovered.extension, footer, log)
                }
                val ext = fallbackExt(extHint, footer)
                log.add("警告: EKey 与该容器不匹配，按 $ext 兜底，可能仍无法播放")
                return Result(audio, ext, footer, log)
            }

            // 有尾部但无密钥：先按 v1 试着解（少数文件确实能用静态密钥）
            val v1 = QmcCipher.qmc1Transform(data, 0, QmcConstants.V1_STATIC_KEY)
            val v1ext = AudioType.detectExtension(v1)
            if (v1ext != "bin") {
                log.add("按 v1 静态密钥解密成功")
                return Result(v1, v1ext, footer, log)
            }

            // STag / MusicEx 的密钥通常在客户端本地库，但 MapCipher 可从零填充反推
            if (data.size > footer.size) {
                val audio = data.copyOfRange(0, data.size - footer.size)
                val recovered = QmcRecovery.tryRecover(audio)
                if (recovered != null) {
                    log.addAll(recovered.log)
                    return Result(recovered.bytes, recovered.extension, footer, log)
                }
            }

            val extra = buildString {
                footer.mediaMid?.let { append("media_mid: $it\n") }
                footer.mediaFilename?.let { append("文件名: $it\n") }
            }
            throw QmcException(
                "这个文件没有内嵌解密密钥（${footer.type.label} 格式），" +
                    "自动密钥流恢复也未通过音频结构校验。\n$extra" +
                    "如果手机端下载过同一首歌，可以用它导出的密钥库补上；" +
                    "也可以在设置里手动填入 EKey。",
                ERR_NO_EMBEDDED_KEY,
            )
        }

        // 没有尾部 → 旧版静态密钥
        val out = QmcCipher.qmc1Transform(data, 0, QmcConstants.V1_STATIC_KEY)
        val ext = AudioType.detectExtension(out)
        if (ext == "bin") {
            val recovered = QmcRecovery.tryRecover(data)
            if (recovered != null) {
                log.addAll(recovered.log)
                return Result(recovered.bytes, recovered.extension, null, log)
            }
            throw QmcException(
                "不是可识别的 QMC 文件（静态密钥解完不是音频）。\n" +
                    "可能原因：文件未下载完整、已被其它工具处理过，或格式暂不支持。",
                ERR_NOT_QMC,
            )
        }
        log.add("按 v1 静态密钥解密成功")
        return Result(out, ext, null, log)
    }

    /**
     * 老版 QQ 音乐的 EKey 封装并不统一：
     *   * 标准：EncV2 双层 TEA 或 V1 单层 TEA
     *   * 部分客户端 / 导出工具：EKey 本身就是主密钥的 base64
     *   * 尾部还可能是误判，文件其实是纯 v1 静态密钥加密
     */
    private fun tryKeyVariants(
        data: ByteArray,
        footer: QmcFooter.Info,
        keyStr: String,
        log: MutableList<String>,
    ): Result? {
        val audio = data.copyOfRange(0, data.size - footer.size)
        val masters = mutableListOf<ByteArray>()

        runCatching { QmcEkey.decrypt(keyStr) }
            .onSuccess { masters.add(it) }
            .onFailure { log.add("EKey 标准封装解不开: ${it.message}") }

        runCatching {
            val raw = B64.decode(keyStr)
            if (raw.size in 8..2048) masters.add(raw)
        }.onFailure { log.add("EKey 不是裸主密钥: ${it.message}") }

        for (master in masters) {
            runCatching {
                val out = QmcCipher.make(master).decrypt(audio)
                val ext = AudioType.detectExtension(out)
                if (ext != "bin") {
                    val kind = if (master.size <= QmcConstants.MAP_KEY_MAX_LEN) "Map" else "RC4"
                    log.add("主密钥 ${master.size} 字节（$kind），解出 $ext")
                    return Result(out, ext, footer, log)
                }
                null
            }.onFailure { log.add("主密钥解密失败: ${it.message}") }
        }

        val v1 = QmcCipher.qmc1Transform(data, 0, QmcConstants.V1_STATIC_KEY)
        val v1ext = AudioType.detectExtension(v1)
        if (v1ext != "bin") {
            log.add("EKey 与容器都不匹配，按 v1 静态密钥解出 $v1ext")
            return Result(v1, v1ext, footer, log)
        }
        return null
    }

    private fun fallbackExt(hint: String?, footer: QmcFooter.Info?): String {
        if (!hint.isNullOrEmpty()) {
            QmcConstants.DEFAULT_EXT_MAP[hint.lowercase()]?.let { return it }
            if (hint.lowercase() != "bin") return hint.lowercase()
        }
        return "bin"
    }

    /** 仅为对齐原实现的可见性：min 用于尾部窗口计算，防止短文件越界。 */
    @Suppress("unused")
    private fun tailWindow(size: Int) = min(size, 1024)
}
