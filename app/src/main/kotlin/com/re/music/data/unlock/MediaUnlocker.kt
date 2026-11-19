package com.re.music.data.unlock

/**
 * 统一入口：按文件头自动判断是 NCM / KGM / VPR / XM / QMC，再走对应解密器。
 *
 * 移植自 Flutter 版 `media_unlock/lib/src/unlocker.dart`。
 */
internal object MediaUnlocker {

    enum class Format(val label: String) {
        NCM("网易云 NCM"),
        KGM("酷狗 KGM"),
        VPR("酷狗 VPR"),
        XM("喜马拉雅 XM"),
        QMC("QQ 音乐 QMC"),
    }

    data class Result(
        val bytes: ByteArray,
        val extension: String,
        val format: Format,
        val log: List<String>,
        val cover: ByteArray? = null,
    )

    /** 解密内存中的整个文件。[ekey] 只对 QMC 的 STag / MusicEx 有用。 */
    fun decrypt(data: ByteArray, ekey: String? = null, extHint: String? = null): Result {
        if (data.isEmpty()) throw IllegalArgumentException("文件为空")

        if (NcmDecryptor.looksLike(data)) {
            val r = NcmDecryptor.decrypt(data)
            val log = mutableListOf("NCM 主密钥 ${r.masterKey.size} 字节")
            r.cover?.let { log.add("封面 ${it.size} 字节") }
            return Result(
                bytes = r.audio,
                extension = extOr(r.audio, extHint, "mp3"),
                format = Format.NCM,
                log = log,
                cover = r.cover,
            )
        }

        if (KgmDecryptor.looksLike(data)) {
            val isVpr = KgmDecryptor.isVpr(data)
            val r = KgmDecryptor.decrypt(data)
            return Result(
                bytes = r.audio,
                extension = extOr(r.audio, extHint, "mp3"),
                format = if (isVpr) Format.VPR else Format.KGM,
                log = listOf(if (isVpr) "VPR 掩码（含 vprKey）" else "KGM 掩码"),
            )
        }

        if (XmDecryptor.looksLike(data)) {
            val r = XmDecryptor.decrypt(data)
            return Result(
                bytes = r.audio,
                extension = extOr(r.audio, extHint, "m4a"),
                format = Format.XM,
                log = listOf("XM 三段解密完成"),
            )
        }

        // 兜底：QMC（含无尾部、按 v1 静态密钥处理的旧文件）
        val qmc = QmcDecryptor.decrypt(data, ekey = ekey, extHint = extHint)
        return Result(
            bytes = qmc.bytes,
            extension = qmc.extension,
            format = Format.QMC,
            log = qmc.log,
        )
    }

    private fun extOr(audio: ByteArray, hint: String?, fallback: String): String {
        val ext = AudioType.detectExtension(audio)
        if (ext != "bin") return ext
        if (hint != null) {
            QmcConstants.DEFAULT_EXT_MAP[hint.lowercase()]?.let { return it }
        }
        return fallback
    }

    /** 能被这套解密器处理的全部扩展名（含复合扩展名末尾那一段）。 */
    val SUPPORTED_EXTENSIONS: Set<String> get() = QmcConstants.UNLOCK_EXTENSIONS
}
