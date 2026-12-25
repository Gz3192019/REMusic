package com.re.music.feature.library

import java.util.Locale

/**
 * 第 6.4 口「多列/封面网格 + 侧边定位条 + 歌手收藏」纯 JVM 模型（独立实现，不拷代码）。
 *
 * 关键点：
 * - 每个分组在扁平网格中渲染为 1 个整行 `Header` + N 个内容格，因此列表项在 `LazyVerticalGrid` 中的 item 下标
 *   就是它在 `cells` 里的下标，`scrollToItem(anchor.cellIndex)` 无需额外补偿；
 * - 歌手收藏的「★」段置顶（排在 `0` 之前），其余分组键直接复用工程既有 `SectionKeys`（数字→0，拼音首字母→A..Z，其余→#）。
 */
sealed interface TaxonomyCell<out T> {
    data class Header(val label: String, val title: String) : TaxonomyCell<Nothing>
    data class Item<out T>(val value: T, val label: String) : TaxonomyCell<T>
}

data class TaxonomySectionAnchor(
    val label: String,
    val displayTitle: String,
    val itemCount: Int,
    /** 该分组 Header 在网格列表中的 item 下标，供 `LazyGridState.scrollToItem` 直接跳转。 */
    val cellIndex: Int,
)

data class TaxonomyPlan<out T>(
    val cells: List<TaxonomyCell<T>>,
    val sections: List<TaxonomySectionAnchor>,
)

const val FAVORITE_SECTION_LABEL = "★"

private fun sectionLabelOrder(label: String): Int =
    if (label == FAVORITE_SECTION_LABEL) -1 else SectionKeys.rank(label)

fun taxonomyHeaderTitle(label: String): String = when (label) {
    FAVORITE_SECTION_LABEL -> "★ 已收藏歌手"
    SectionKeys.DIGIT -> "0-9 数字"
    SectionKeys.OTHER -> "# 其他"
    else -> label
}

fun <T> buildTaxonomyPlan(
    items: List<T>,
    nameOf: (T) -> String,
    favoriteKeys: Set<String> = emptySet(),
    favKeyOf: (T) -> String = { nameOf(it).trim().lowercase(Locale.ROOT) },
    pinFavorites: Boolean = false,
    sectionKeyOf: (String) -> String = { SectionKeys.of(it) },
): TaxonomyPlan<T> {
    if (items.isEmpty()) return TaxonomyPlan(emptyList(), emptyList())

    val tagged = items.map { item ->
        val fav = pinFavorites && favKeyOf(item) in favoriteKeys
        val label = if (fav) FAVORITE_SECTION_LABEL else sectionKeyOf(nameOf(item))
        Triple(item, label, nameOf(item).trim().lowercase(Locale.ROOT))
    }
    val sorted = tagged.sortedWith(
        compareBy<Triple<T, String, String>> { sectionLabelOrder(it.second) }
            .thenBy { it.third }
            .thenBy { it.second },
    )

    val cells = ArrayList<TaxonomyCell<T>>()
    val anchors = ArrayList<TaxonomySectionAnchor>()
    var currentLabel: String? = null
    var count = 0
    var headerIndex = 0

    fun flush() {
        val lbl = currentLabel ?: return
        anchors.add(
            TaxonomySectionAnchor(
                label = lbl,
                displayTitle = taxonomyHeaderTitle(lbl),
                itemCount = count,
                cellIndex = headerIndex,
            ),
        )
    }

    for ((item, label, _) in sorted) {
        if (label != currentLabel) {
            if (currentLabel != null) flush()
            currentLabel = label
            count = 0
            headerIndex = cells.size
            cells.add(TaxonomyCell.Header(label, taxonomyHeaderTitle(label)))
        }
        cells.add(TaxonomyCell.Item(item, label))
        count++
    }
    if (currentLabel != null) flush()
    return TaxonomyPlan(cells, anchors)
}

/**
 * 网格列数自适应：
 * - 用户选定偏好列数（2..4，允许 2..5 范围夹取）为下限；
 * - 大屏 / 横屏按最小单格宽度（2列→160dp，3列→122dp，4列→96dp）自动增列，最多 8 列。
 */
fun taxonomyColumnCount(preferredColumns: Int, availableWidthDp: Float, horizontalPaddingDp: Float = 32f): Int {
    val pref = preferredColumns.coerceIn(2, 5)
    val minCell = when (pref) {
        2 -> 160f
        3 -> 122f
        else -> 96f
    }
    val contentW = (availableWidthDp - horizontalPaddingDp).coerceAtLeast(minCell)
    val fit = (((contentW + 12f) / (minCell + 12f)).toInt()).coerceIn(pref, 8)
    return fit
}

data class ArtistFavoriteRecord(
    val key: String,
    val displayName: String,
    val addedAtMs: Long,
)

private fun cleanField(s: String): String = s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim()

fun encodeArtistFavorites(records: List<ArtistFavoriteRecord>): String =
    records.joinToString("\n") { "${cleanField(it.key)}\t${cleanField(it.displayName)}\t${it.addedAtMs}" }

fun decodeArtistFavorites(raw: String?): List<ArtistFavoriteRecord> {
    if (raw.isNullOrBlank()) return emptyList()
    val out = LinkedHashMap<String, ArtistFavoriteRecord>()
    for (line in raw.lineSequence()) {
        if (line.isBlank()) continue
        val parts = line.split('\t')
        val name = parts.getOrElse(1) { parts[0] }.trim()
        if (name.isEmpty()) continue
        val key = parts[0].trim().ifEmpty { name.lowercase(Locale.ROOT) }
        val ts = parts.getOrNull(2)?.toLongOrNull() ?: 0L
        if (key !in out) out[key] = ArtistFavoriteRecord(key, name, ts)
    }
    return out.values.toList()
}

/** 切换收藏：已存在则移除返回 false；否则加在列表尾部（上限 500 条，满时淘汰最旧一条）返回 true。 */
fun toggledArtistFavorites(
    current: List<ArtistFavoriteRecord>,
    name: String,
    nowMs: Long,
    maxEntries: Int = 500,
): Pair<List<ArtistFavoriteRecord>, Boolean> {
    val trimmed = name.trim()
    if (trimmed.isEmpty()) return current to false
    val key = trimmed.lowercase(Locale.ROOT)
    val existingIdx = current.indexOfFirst { it.key == key }
    if (existingIdx >= 0) {
        return current.toMutableList().apply { removeAt(existingIdx) } to false
    }
    val next = current.toMutableList().apply {
        add(ArtistFavoriteRecord(key, trimmed, nowMs))
        while (size > maxEntries.coerceAtLeast(1)) removeAt(0)
    }
    return next to true
}
