package com.re.music.data.library
import com.re.music.data.Track

/**
 * 第 6.3 口「专辑合并 + 艺术家拆分」纯 JVM 归一化模型（独立实现，思路参考 Halcyon `LibraryNormalizer` / `ArtistNameUtils`，不拷代码）。
 *
 * 原则：
 * - 只计算「浏览分组键」，绝不改写 `Track.album` / `Track.artist` 原文，也绝不改文件内标签；
 * - 专辑合并键 = 规范化专辑名 + 有效专辑艺术家（albumArtist 缺失/<unknown> 时回退 track.artist）；
 * - 艺术家拆分符按策划案：`/` `;`（含全角 `；`） `&` `、`；支持保护名（如 `AC/DC` 不被斜杠拆开）。
 */
data class NormalizedAlbum(
    val key: String,
    val title: String,
    val artistLabel: String,
    val coverAlbumId: Long,
    val tracks: List<Track>,
)

data class NormalizedArtist(
    val name: String,
    val tracks: List<Track>,
)

val DEFAULT_PROTECTED_ARTISTS: Set<String> = setOf("AC/DC")

private val UNKNOWN_PLACEHOLDERS = setOf(
    "unknown", "unknownartist", "unknownartists", "unknownalbum",
    "未知艺术家", "未知歌手", "未知艺人", "未知专辑",
)

private fun normalizePlaceholderKey(raw: String): String =
    raw.trim().lowercase().replace(Regex("[\\s_\\-:：/\\\\|,.，。;；()\\[\\]{}<>《》]+"), "")

/** `<unknown>`、空白等系统占位视为无标签（返回空串）；真实文本去首尾空格返回。 */
fun cleanTagOrEmpty(raw: String?): String {
    val t = raw?.trim().orEmpty()
    if (t.isEmpty() || t.equals("<unknown>", ignoreCase = true)) return ""
    if (normalizePlaceholderKey(t) in UNKNOWN_PLACEHOLDERS) return ""
    return t
}

private val PROTECT_TOKEN = Regex("\u0000(\\d+)\u0000")

fun splitArtistNames(
    raw: String?,
    splitEnabled: Boolean = true,
    protectedNames: Set<String> = DEFAULT_PROTECTED_ARTISTS,
): List<String> {
    val cleaned = raw?.trim().orEmpty()
    if (cleaned.isEmpty() || cleaned.equals("<unknown>", ignoreCase = true)) return emptyList()
    if (!splitEnabled) return listOf(cleaned)

    // 先把保护名整体替换为不含分隔符的哨兵 token，切完再原样恢复（保护大小写原貌）
    var masked = cleaned
    val restore = LinkedHashMap<String, String>()
    var tokenIndex = 0
    for (p in protectedNames) {
        val name = p.trim()
        if (name.isEmpty()) continue
        val regex = Regex(Regex.escape(name), RegexOption.IGNORE_CASE)
        if (!regex.containsMatchIn(masked)) continue
        val token = "\u0000${tokenIndex++}\u0000"
        masked = regex.replace(masked) { _ -> token }
        restore[token] = name
    }

    val parts = masked.split(Regex("[/;；&、]"))
        .map { part -> PROTECT_TOKEN.replace(part.trim()) { m -> restore[m.value] ?: m.value }.trim() }
        .filter { it.isNotBlank() && !it.equals("<unknown>", ignoreCase = true) }

    val out = ArrayList<String>()
    val seen = HashSet<String>()
    for (part in parts) {
        if (seen.add(part.lowercase())) out.add(part)
    }
    return out
}

/** 保护名输入串解析：按换行或中英文逗号分隔（不能用 `/` `&` 分隔，因为保护名本身就可能含它们）。 */
fun parseProtectedArtistNames(raw: String): Set<String> =
    raw.split(Regex("[,，\\n\\r]+"))
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .toCollection(LinkedHashSet())

fun cleanAlbumTitle(raw: String?): String = cleanTagOrEmpty(raw)

fun effectiveAlbumArtist(track: Track): String {
    cleanTagOrEmpty(track.albumArtist).let { if (it.isNotEmpty()) return it }
    cleanTagOrEmpty(track.artist).let { if (it.isNotEmpty()) return it }
    return "未知艺术家"
}

private fun keyPart(raw: String): String = raw.trim().replace(Regex("\\s+"), " ").lowercase()

fun isLocalTaxonomyTrack(track: Track): Boolean =
    track.path.isNotBlank() || track.uri.startsWith("content://media")

/**
 * 专辑浏览分组键：
 * - mergeByAlbumArtist=true：规范化专辑名 + 规范化有效专辑艺术家（不同 albumId 的同专辑也能合并）；
 * - mergeByAlbumArtist=false：沿用 MediaStore `albumId`（`albumId=0` 的无标签项按专辑名兜底）。
 */
fun albumGroupKeyOf(track: Track, mergeByAlbumArtist: Boolean = true): String {
    val titleKey = keyPart(cleanAlbumTitle(track.album).ifBlank { "未知专辑" })
    if (!mergeByAlbumArtist) {
        return if (track.albumId > 0L) "id:${track.albumId}" else "untagged:$titleKey"
    }
    return "a:$titleKey|${keyPart(effectiveAlbumArtist(track))}"
}

fun normalizeAlbums(tracks: List<Track>, mergeByAlbumArtist: Boolean = true): List<NormalizedAlbum> {
    val local = tracks.filter(::isLocalTaxonomyTrack)
    return local.groupBy { albumGroupKeyOf(it, mergeByAlbumArtist) }
        .map { (key, list) ->
            val bestTitle = list.firstNotNullOfOrNull { cleanAlbumTitle(it.album).takeIf(String::isNotEmpty) } ?: "未知专辑"
            val bestArtist = effectiveAlbumArtist(list.first())
            val coverAlbumId = list.firstOrNull { it.albumId > 0L }?.albumId ?: 0L
            NormalizedAlbum(
                key = key,
                title = bestTitle,
                artistLabel = bestArtist,
                coverAlbumId = coverAlbumId,
                tracks = list.sortedBy { it.title },
            )
        }
        .sortedWith(compareBy({ it.title.lowercase() }, { it.artistLabel.lowercase() }))
}

fun normalizeArtists(
    tracks: List<Track>,
    splitEnabled: Boolean = true,
    protectedNames: Set<String> = DEFAULT_PROTECTED_ARTISTS,
): List<NormalizedArtist> {
    val buckets = LinkedHashMap<String, MutableList<Track>>()
    val displayNames = HashMap<String, String>()
    for (t in tracks) {
        if (!isLocalTaxonomyTrack(t)) continue
        val names = splitArtistNames(t.artist, splitEnabled, protectedNames).ifEmpty { listOf("未知艺术家") }
        for (name in names) {
            val k = name.lowercase()
            val list = buckets.getOrPut(k) { ArrayList() }
            if (list.none { it.id == t.id }) list.add(t)
            val prevName = displayNames[k]
            if (prevName == null || (prevName == prevName.lowercase() && name != name.lowercase())) {
                displayNames[k] = name
            }
        }
    }
    return buckets.entries.map { (k, list) ->
        NormalizedArtist(name = displayNames[k] ?: k, tracks = list)
    }.sortedBy { it.name.lowercase() }
}

fun matchesArtist(
    track: Track,
    targetArtist: String,
    splitEnabled: Boolean = true,
    protectedNames: Set<String> = DEFAULT_PROTECTED_ARTISTS,
): Boolean {
    val target = targetArtist.trim()
    if (target.isEmpty()) return false
    if (track.artist.trim().equals(target, ignoreCase = true)) return true
    val names = splitArtistNames(track.artist, splitEnabled, protectedNames).ifEmpty { listOf("未知艺术家") }
    return names.any { it.equals(target, ignoreCase = true) }
}
