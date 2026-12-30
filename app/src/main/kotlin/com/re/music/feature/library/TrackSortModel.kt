package com.re.music.feature.library

import com.re.music.data.Track

/**
 * 曲库曲目列表的排序模型（纯逻辑，供全部音乐页与文件夹曲目页共用）。
 *
 * 交互对齐 Megurine 曲库排序气泡：字段列表 + 独立「倒序」开关；
 * 切到「时长 / 最近添加 / 播放次数」时默认给出「长优先 / 最新优先 / 最多播放优先」。
 */
object TrackSortModel {
    const val MODE_TITLE = 0
    const val MODE_ARTIST = 1
    const val MODE_ALBUM = 2
    const val MODE_DURATION = 3
    const val MODE_ADDED = 4
    const val MODE_PLAYS = 5

    val LABELS: List<String> = listOf("标题 A-Z", "歌手", "专辑", "时长", "最近添加", "播放次数")

    fun defaultDescending(mode: Int): Boolean = when (mode) {
        MODE_DURATION, MODE_ADDED, MODE_PLAYS -> true
        else -> false
    }

    /**
     * 返回排序后的扁平列表 [Pair.first] 与字母分组列表 [Pair.second]。
     * 仅「标题」排序启用 A-Z 分组（倒序时分组与组内同步倒序）；其余维度平铺（分组列表只含一个空标题组）。
     */
    fun sortTracks(
        tracks: List<Track>,
        mode: Int,
        descending: Boolean,
        playsOf: (Track) -> Int = { 0 },
    ): Pair<List<Track>, List<Pair<String, List<Track>>>> {
        val safeMode = mode.coerceIn(0, LABELS.lastIndex)
        if (safeMode == MODE_TITLE) {
            val indexed = tracks.map { it to SectionKeys.of(it.title) }
            val sorted = indexed
                .sortedWith(compareBy({ SectionKeys.rank(it.second) }, { it.second }, { it.first.title }))
                .let { if (descending) it.asReversed() else it }
                .map { it.first }
            val grouped = LinkedHashMap<String, MutableList<Track>>()
            for (track in sorted) {
                val key = SectionKeys.of(track.title)
                grouped.getOrPut(key) { ArrayList() }.add(track)
            }
            return sorted to grouped.map { (k, v) -> k to v }
        }
        val sorted = when (safeMode) {
            MODE_ARTIST -> if (descending) tracks.sortedByDescending { it.artist.lowercase() } else tracks.sortedBy { it.artist.lowercase() }
            MODE_ALBUM -> if (descending) tracks.sortedByDescending { it.album.lowercase() } else tracks.sortedBy { it.album.lowercase() }
            MODE_DURATION -> if (descending) tracks.sortedByDescending { it.durationMs } else tracks.sortedBy { it.durationMs }
            MODE_ADDED -> if (descending) tracks.sortedByDescending { it.addedAt } else tracks.sortedBy { it.addedAt }
            else -> if (descending) tracks.sortedByDescending { playsOf(it) } else tracks.sortedBy { playsOf(it) }
        }
        return sorted to listOf("" to sorted)
    }
}
