package com.re.music.feature.search

/**
 * 第 6.2 口「全标签搜索」纯 JVM 查询解析（不依赖 Android 类，便于单测）。
 *
 * 支持两类查询混排（空格分隔，全部命中才进结果）：
 * 1. 普通关键词：在标题 / 歌手 / 专辑 / 目录 / 文件名 / 格式 / 路径 7 个字段里按权重匹配；
 * 2. 字段限定：`标签:值` 或 `标签：值`（半角全角冒号都支持），只在指定标签里匹配。
 *    支持中英文标签别名，如 `artist:周杰伦`、`歌手:陈奕迅`、`format:flac`、`file:intro`。
 */
enum class TrackSearchTag(val fieldIndex: Int) {
    TITLE(0),
    ARTIST(1),
    ALBUM(2),
    FOLDER(3),
    FILE_NAME(4),
    FORMAT(5),
    PATH(6),
}

data class TagQueryTerm(
    val text: String,
    val restrictTo: TrackSearchTag?,
)

private val TAG_ALIASES: Map<String, TrackSearchTag> = buildMap {
    listOf("title", "song", "track", "歌名", "标题", "歌曲").forEach { put(it, TrackSearchTag.TITLE) }
    listOf("artist", "singer", "歌手", "艺术家", "演唱").forEach { put(it, TrackSearchTag.ARTIST) }
    listOf("album", "专辑", "唱片").forEach { put(it, TrackSearchTag.ALBUM) }
    listOf("folder", "dir", "文件夹", "目录").forEach { put(it, TrackSearchTag.FOLDER) }
    listOf("file", "filename", "name", "文件", "文件名").forEach { put(it, TrackSearchTag.FILE_NAME) }
    listOf("format", "type", "ext", "格式", "后缀").forEach { put(it, TrackSearchTag.FORMAT) }
    listOf("path", "路径", "位置").forEach { put(it, TrackSearchTag.PATH) }
}

fun parseTagQuery(rawQuery: String): List<TagQueryTerm> {
    if (rawQuery.isBlank()) return emptyList()
    val parts = rawQuery.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    val out = ArrayList<TagQueryTerm>(parts.size)
    for (part in parts) {
        val half = part.indexOf(':')
        val full = part.indexOf('：')
        val sep = when {
            half >= 0 && full >= 0 -> minOf(half, full)
            half >= 0 -> half
            else -> full
        }
        if (sep > 0 && sep < part.length - 1) {
            val alias = part.substring(0, sep).trim().lowercase()
            val tag = TAG_ALIASES[alias]
            if (tag != null) {
                var value = part.substring(sep + 1).trim()
                if (tag == TrackSearchTag.FORMAT && value.startsWith('.')) {
                    value = value.removePrefix(".").trim()
                }
                if (value.isNotEmpty()) {
                    out.add(TagQueryTerm(value, tag))
                    continue
                }
            }
        }
        out.add(TagQueryTerm(part, null))
    }
    return out
}

/** 路径最后一段文件名；无 `/` 时原样返回非空路径。 */
fun fileNameOfPath(path: String): String {
    val norm = path.replace('\\', '/').trimEnd('/')
    if (norm.isBlank()) return ""
    val slash = norm.lastIndexOf('/')
    return if (slash >= 0) norm.substring(slash + 1) else norm
}

/** 去掉最后扩展名的文件名（如 `01. Intro.flac` -> `01. Intro`）。 */
fun fileNameStemOfPath(path: String): String {
    val name = fileNameOfPath(path)
    val dot = name.lastIndexOf('.')
    return if (dot > 0) name.substring(0, dot) else name
}
