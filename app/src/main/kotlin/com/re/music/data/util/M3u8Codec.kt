package com.re.music.data.util
import com.re.music.data.Track

/**
 * M3U8 歌单的读写与本地曲目匹配（v1.0.57）。
 *
 * 只做两件事：
 * - [encode]：把本地曲目列表写成标准 `#EXTM3U` 文本（路径 + `#EXTINF` 歌手/歌名）；
 * - [parse] + [matchIds]：读入任意播放器导出的 M3U/M3U8，按「文件路径优先、`歌手 - 歌名` 兜底」
 *   匹配回本地曲库的曲目 id。
 *
 * 纯 Kotlin、不碰 Android API，方便写 JVM 单测。
 */
data class M3u8Entry(
    /** 路径或 URL（去掉首尾空白；原样保留，匹配时再归一化）。 */
    val location: String,
    /** `#EXTINF` 里的显示名（通常是 `歌手 - 歌名`），没有则为空。 */
    val title: String = "",
)

object M3u8Codec {

    /**
     * 把本地曲目写成 M3U8。
     *
     * 没有文件路径（纯在线曲目）的条目会被跳过——写进去也是过期直链，没有迁移价值。
     */
    fun encode(tracks: List<Track>): String = buildString {
        appendLine("#EXTM3U")
        for (t in tracks) {
            val location = t.path.ifBlank { t.uri }
            if (location.isBlank()) continue
            // content:// 只在本机这份媒体库索引里有效，换机/重装后指向的还是旧 id；
            // 路径全空时才退到 uri，有真实路径就优先写路径。
            val secs = (t.durationMs / 1000L).coerceAtLeast(0L)
            append("#EXTINF:").append(secs).append(',').append(displayTitle(t)).appendLine()
            appendLine(location)
        }
    }

    /**
     * 解析 M3U/M3U8 文本。
     *
     * 容错：UTF-8 BOM、CRLF / LF 混用、空行、注释行、`#EXTINF` 与路径之间的空行都不计较；
     * 缺 `#EXTINF` 的裸路径也收（去重后标题留空）。
     */
    fun parse(text: String): List<M3u8Entry> {
        val result = ArrayList<M3u8Entry>()
        var pendingTitle = ""
        for (rawLine in text.removePrefix("\uFEFF").lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("#EXTINF:")) {
                val comma = line.indexOf(',')
                pendingTitle = if (comma >= 0) line.substring(comma + 1).trim() else ""
                continue
            }
            if (line.startsWith("#")) continue // #EXTM3U 与其他扩展指令
            result.add(M3u8Entry(line, pendingTitle))
            pendingTitle = ""
        }
        return result
    }

    /**
     * 把导入的条目匹配到本地曲库的曲目 id（只返回本地曲目：id > 0）。
     *
     * 匹配顺序：
     * 1. 路径完全一致（统一 `/` 分隔、忽略大小写）；
     * 2. `#EXTINF` 标题与 `artist - title` 或 `title` 一致（小写、压缩空白）；
     * 3. 没有标题时，用文件名去扩展名再比一次歌名。
     *
     * 返回按导入顺序去重后的 id；同一首不会重复出现。
     */
    fun matchIds(entries: List<M3u8Entry>, tracks: List<Track>): List<Long> {
        if (entries.isEmpty() || tracks.isEmpty()) return emptyList()
        val byPath = HashMap<String, Long>(tracks.size)
        val byKey = HashMap<String, Long>(tracks.size)
        val byTitle = HashMap<String, Long>(tracks.size)
        for (t in tracks) {
            if (t.id <= 0L) continue
            if (t.path.isNotBlank()) byPath.putIfAbsent(normalizeLocation(t.path), t.id)
            val full = key(t.artist, t.title)
            if (full.isNotEmpty()) byKey.putIfAbsent(full, t.id)
            val only = key("", t.title)
            if (only.isNotEmpty()) byTitle.putIfAbsent(only, t.id)
        }
        val out = LinkedHashSet<Long>()
        for (e in entries) {
            val id = byPath[normalizeLocation(e.location)]
                ?: run {
                    val t = normalizeTitle(e.title)
                    if (t.isEmpty()) {
                        val stem = fileNameWithoutExt(e.location)
                        normalizeTitle(stem).takeIf { it.isNotEmpty() }?.let { byTitle[key("", it)] }
                    } else {
                        byKey[t] ?: byTitle[t]
                    }
                }
            if (id != null) out.add(id)
        }
        return out.toList()
    }

    private fun displayTitle(t: Track): String {
        val artist = t.artist.trim()
        val title = t.title.trim()
        return when {
            artist.isEmpty() -> title
            title.isEmpty() -> artist
            else -> "$artist - $title"
        }
    }

    private fun normalizeLocation(s: String): String =
        s.trim().replace('\\', '/').trimEnd('/').lowercase()

    /** 标题归一化：小写、合并连续空白，去掉首尾空白。 */
    private fun normalizeTitle(s: String): String =
        s.trim().lowercase().replace(Regex("\\s+"), " ")

    private fun key(artist: String, title: String): String {
        val a = normalizeTitle(artist)
        val t = normalizeTitle(title)
        return when {
            a.isEmpty() && t.isEmpty() -> ""
            a.isEmpty() -> t
            t.isEmpty() -> a
            else -> "$a - $t"
        }
    }

    private fun fileNameWithoutExt(location: String): String {
        val normalized = location.trim().replace('\\', '/')
        val name = normalized.substringAfterLast('/')
        val dot = name.lastIndexOf('.')
        return if (dot > 0) name.substring(0, dot) else name
    }
}
