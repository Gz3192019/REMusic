package com.re.music.feature.search

import com.re.music.data.Track

/**
 * 本地曲库搜索：标题 / 歌手 / 专辑任一字段包含关键词（忽略大小写），保持原曲库顺序。
 *
 * 抽成纯函数是为了两件事：
 * 1. 搜索页把整库 filter 挪到后台线程（`Dispatchers.Default`）执行，这里不依赖任何 UI 状态；
 * 2. 匹配口径能用 JVM 单测锁住，避免改搜索逻辑时悄悄漂移。
 */
internal fun filterLocalTracks(tracks: List<Track>, query: String): List<Track> {
    val q = query.trim()
    if (q.isEmpty()) return emptyList()
    return tracks.filter { t ->
        t.title.contains(q, ignoreCase = true) ||
            t.artist.contains(q, ignoreCase = true) ||
            t.album.contains(q, ignoreCase = true)
    }
}
