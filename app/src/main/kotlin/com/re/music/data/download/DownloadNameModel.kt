package com.re.music.data.download

/**
 * 下载文件命名模板纯 JVM 模型（第 8 口小尾巴）。
 *
 * 支持占位符：`{title}` 歌名、`{artist}` 歌手、`{album}` 专辑、`{source}` 音源名、
 * `{year}` 下载年份、`{ext}` 扩展名（不含点）。
 * - 默认模板 `{artist} - {title}` 与旧版硬编码 `艺术家 - 歌名.ext` 行为完全一致（老用户零感知升级）。
 * - 文件名非法字符替换为 `_`，去除首尾孤立分隔符和末尾空格/点（兼容 Windows / FAT32 资源管理器）。
 * - 总长（含扩展名）上限 120 字符（与原 `sanitize` 一致），超长截断主体但完整保留音频扩展名。
 * - 不认识的 `{xxx}` 原样保留，方便用户在预览里一眼发现拼写错误，不静默吞字。
 */
object DownloadNameModel {

    const val DEFAULT_TEMPLATE = "{artist} - {title}"
    const val MAX_NAME_LENGTH = 120

    private val TOKEN_REGEX = Regex("\\{[a-zA-Z_]+\\}")
    private val ILLEGAL_CHARS_REGEX = Regex("[\\\\/:*?\"<>|\\u0000-\\u001F]")
    private val WHITESPACE_REGEX = Regex("\\s+")
    private val KNOWN_AUDIO_EXTS = setOf("mp3", "flac", "m4a", "aac", "wav", "ogg", "opus", "wma", "ape")

    val PLACEHOLDERS: List<Pair<String, String>> = listOf(
        "{title}" to "歌名",
        "{artist}" to "歌手",
        "{album}" to "专辑",
        "{source}" to "音源",
        "{year}" to "年份",
        "{ext}" to "格式",
    )

    private fun cleanField(raw: String): String = raw
        .replace(ILLEGAL_CHARS_REGEX, "_")
        .replace(WHITESPACE_REGEX, " ")
        .trim(' ', '.')

    private fun cleanBase(raw: String): String {
        val cleaned = cleanField(raw)
        // 去掉歌手/专辑为空时首尾残留的孤立连接符（如默认模板在 artist 为空时得到 " - 歌名"）
        return cleaned
            .trimStart('-', '–', '—', '·', '|', '_', ' ')
            .trimEnd('-', '–', '—', '·', '|', '_', ' ', '.')
    }

    private fun cleanExt(ext: String): String {
        val e = ext.lowercase().filter { it.isLetterOrDigit() }
        return if (e in KNOWN_AUDIO_EXTS) e else e.ifBlank { "mp3" }
    }

    fun buildFileName(
        template: String?,
        title: String,
        artist: String,
        album: String = "",
        sourceLabel: String = "",
        ext: String = "mp3",
        year: Int = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR),
        fallbackName: String = "",
    ): String {
        val extClean = cleanExt(ext)
        val tpl = template?.trim().orEmpty().ifBlank { DEFAULT_TEMPLATE }
        val tokens = mapOf(
            "{title}" to cleanField(title).ifBlank { "未命名" },
            "{artist}" to cleanField(artist),
            "{album}" to cleanField(album),
            "{source}" to cleanField(sourceLabel),
            "{year}" to year.toString(),
            "{ext}" to extClean,
        )
        val rendered = TOKEN_REGEX.replace(tpl) { m -> tokens[m.value] ?: m.value }
        var base = cleanBase(rendered)

        if (base.isEmpty()) {
            // 模板清洗后为空（例如全是非法符号或未知分隔符）：退回默认模板再试一次
            val fallbackRendered = TOKEN_REGEX.replace(DEFAULT_TEMPLATE) { m -> tokens[m.value] ?: m.value }
            base = cleanBase(fallbackRendered)
        }
        if (base.isEmpty()) {
            val fb = cleanBase(fallbackName.substringBeforeLast('.', ""))
            base = fb.ifBlank { "remusic_download" }
        }

        val lower = base.lowercase()
        val hasAudioExt = lower.endsWith(".$extClean") ||
            (tpl.contains("{ext}") && base.substringAfterLast('.', "").lowercase() in KNOWN_AUDIO_EXTS)
        val suffix = if (hasAudioExt) "" else ".$extClean"
        val full = base + suffix
        if (full.length <= MAX_NAME_LENGTH) return full
        val keep = (MAX_NAME_LENGTH - suffix.length).coerceAtLeast(16)
        return base.take(keep).trimEnd(' ', '.', '-') + suffix
    }

    /** 设置页弹窗的实时预览文件名（用固定示例歌曲渲染，让用户保存前就看到真实效果）。 */
    fun previewFileName(template: String?): String = buildFileName(
        template = template,
        title = "晴天",
        artist = "周杰伦",
        album = "叶惠美",
        sourceLabel = "网易云",
        ext = "flac",
        year = 2026,
        fallbackName = "preview",
    )
}
