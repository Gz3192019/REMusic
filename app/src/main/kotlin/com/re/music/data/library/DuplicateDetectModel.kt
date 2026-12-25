package com.re.music.data.library
import com.re.music.data.Track

/**
 * 第 6.2 口「重复歌曲检测」纯 JVM 模型（不依赖 Android 类，便于单测）。
 *
 * 安全原则：
 * - 只处理本地 MediaStore 文件（id > 0、非纯在线条目、非解锁临时负 id）；
 * - 每组算出「推荐保留」与「建议清理的多余副本」，只做建议不做自动删除；
 * - 绝不联网、不改原文件标签。
 */
enum class DuplicateMode {
    /** 规范化曲名 + 歌手相同，且时长相差在容差内（按锚点聚类，防时长漂移链式并组）。 */
    NAME_ARTIST_DURATION,

    /** 文件大小完全一致（且时长相近），适合找出改名/改标签但内容没变的同一份音频。 */
    SAME_SIZE,
}

data class DuplicateGroup(
    val id: String,
    val reason: String,
    /** 已按保留优先级排序：第 0 个是推荐保留项，其余是建议清理候选。 */
    val tracks: List<Track>,
    val keepId: Long,
)

data class DuplicateReport(
    val groups: List<DuplicateGroup>,
    val suggestedIds: Set<Long>,
    val suggestedBytes: Long,
)

private val LOSSLESS_FORMATS = setOf("FLAC", "APE", "WAV", "ALAC", "TTA", "DSF", "DFF")

/**
 * 是否属于有本地文件实体的 MediaStore 曲目（正 id）。
 * 注意：本地歌联网匹配封面后 onlineId/onlineSource 也会非空，只要 path 或 content://media uri 还在，
 * 它就是本地文件，不能被误判成纯在线歌排除在去重/删除之外。
 */
fun isLocalMediaFileTrack(t: Track): Boolean {
    if (t.id <= 0L) return false
    if (t.path.isNotBlank()) return true
    return t.uri.startsWith("content://media")
}

private fun isLocalDedupCandidate(t: Track): Boolean = isLocalMediaFileTrack(t)

private fun normalizeDupText(raw: String): String =
    raw.lowercase().replace(Regex("[\\s\\p{Punct}（）【】、，。；：]+"), "")

/** 去掉文件名常见的系统副本后缀：「xxx (1)」「xxx（2）」「xxx - 副本」「xxx_副本」。 */
internal fun stripCopySuffix(name: String): String {
    var s = name.trim()
    s = s.replace(Regex("\\s*[(（]\\d+[)）]\\s*$"), "")
    s = s.replace(Regex("\\s*[-_]?\\s*(副本|copy)$", RegexOption.IGNORE_CASE), "")
    return s.trim().ifBlank { name.trim() }
}

private fun isCopyNamed(t: Track): Boolean {
    val stem = fileStemOf(t)
    return stripCopySuffix(stem) != stem
}

private fun fileStemOf(t: Track): String {
    val src = t.path.ifBlank { t.title }
    val norm = src.replace('\\', '/')
    val name = norm.substringAfterLast('/', norm)
    val dot = name.lastIndexOf('.')
    return if (dot > 0) name.substring(0, dot) else name
}

private fun losslessRank(t: Track): Int =
    if (t.format.uppercase().removePrefix(".") in LOSSLESS_FORMATS) 0 else 1

private fun cacheDirPenalty(t: Track): Int {
    val p = t.path.lowercase().replace('\\', '/')
    return if ("/cache/" in p || "/.cache/" in p || "/android/data/" in p) 1 else 0
}

/**
 * 保留优先级排序器：无损格式 > 非副本命名 > 文件更大（码率/品质通常更高） > 时长更长 > 非缓存目录 > 更早入库 id。
 */
private val KEEPER_COMPARATOR: Comparator<Track> =
    compareBy<Track> { losslessRank(it) }
        .thenBy { if (isCopyNamed(it)) 1 else 0 }
        .thenByDescending { it.fileSize }
        .thenByDescending { it.durationMs }
        .thenBy { cacheDirPenalty(it) }
        .thenBy { it.id }

/** 按锚点时长聚类：同一组内任意曲目相对组内第一首的时长差都不超过容差，避免 0/2/4 秒链式串成大组。 */
private fun clusterByDuration(list: List<Track>, toleranceMs: Long): List<List<Track>> {
    val sorted = list.sortedBy { it.durationMs }
    val clusters = ArrayList<MutableList<Track>>()
    var current = ArrayList<Track>()
    var anchor = 0L
    for (t in sorted) {
        if (current.isEmpty()) {
            current = arrayListOf(t)
            anchor = t.durationMs
        } else {
            val diff = if (t.durationMs <= 0L || anchor <= 0L) 0L else kotlin.math.abs(t.durationMs - anchor)
            if (diff <= toleranceMs) {
                current.add(t)
            } else {
                if (current.size >= 2) clusters.add(current)
                current = arrayListOf(t)
                anchor = t.durationMs
            }
        }
    }
    if (current.size >= 2) clusters.add(current)
    return clusters
}

fun findDuplicateReport(
    tracks: List<Track>,
    mode: DuplicateMode,
    durationToleranceMs: Long = 2500L,
): DuplicateReport {
    val candidates = tracks.filter(::isLocalDedupCandidate)
    val groups = ArrayList<DuplicateGroup>()
    val seenClusterIds = HashSet<String>()

    val buckets: List<Pair<String, List<Track>>> = when (mode) {
        DuplicateMode.NAME_ARTIST_DURATION -> {
            val map = LinkedHashMap<String, MutableList<Track>>()
            for (t in candidates) {
                val cleanTitle = stripCopySuffix(t.title)
                val key = normalizeDupText(cleanTitle) + "|" + normalizeDupText(t.artist)
                if (normalizeDupText(cleanTitle).isEmpty()) continue
                map.getOrPut(key) { ArrayList() }.add(t)
            }
            map.map { (k, v) -> k to v }
        }
        DuplicateMode.SAME_SIZE -> {
            candidates.filter { it.fileSize >= 1024L }
                .groupBy { it.fileSize }
                .filterKeys { it > 0L }
                .map { (size, list) -> "size:$size" to list }
        }
    }

    for ((bucketKey, bucket) in buckets) {
        for ((index, cluster) in clusterByDuration(bucket, durationToleranceMs).withIndex()) {
            val sorted = cluster.sortedWith(KEEPER_COMPARATOR)
            val keep = sorted.first()
            val idsKey = sorted.map { it.id }.sorted().joinToString(",")
            if (!seenClusterIds.add(idsKey)) continue
            val reason = when (mode) {
                DuplicateMode.NAME_ARTIST_DURATION -> "同名同歌手 · 时长相差在 ${durationToleranceMs / 1000f} 秒内"
                DuplicateMode.SAME_SIZE -> "文件大小完全一致（${formatBytesShort(keep.fileSize)}）"
            }
            groups.add(
                DuplicateGroup(
                    id = "$bucketKey#$index",
                    reason = reason,
                    tracks = sorted,
                    keepId = keep.id,
                ),
            )
        }
    }

    val withBytes = groups.map { g ->
        val bytes = g.tracks.filter { it.id != g.keepId }.sumOf { it.fileSize }
        Triple(g, bytes, g.tracks.size - 1)
    }.sortedWith(compareByDescending<Triple<DuplicateGroup, Long, Int>> { it.second }.thenByDescending { it.third })

    val finalGroups = withBytes.map { it.first }
    val suggestedIds = LinkedHashSet<Long>()
    var suggestedBytes = 0L
    for (g in finalGroups) {
        for (t in g.tracks) {
            if (t.id != g.keepId) {
                suggestedIds.add(t.id)
                suggestedBytes += t.fileSize
            }
        }
    }
    return DuplicateReport(finalGroups, suggestedIds, suggestedBytes)
}

fun formatBytesShort(bytes: Long): String {
    if (bytes <= 0L) return "大小未知"
    val mb = bytes / 1024.0 / 1024.0
    return if (mb >= 1024.0) {
        String.format(java.util.Locale.US, "%.2f GB", mb / 1024.0)
    } else if (mb >= 1.0) {
        String.format(java.util.Locale.US, "%.1f MB", mb)
    } else {
        "${maxOf(1L, bytes / 1024L)} KB"
    }
}
