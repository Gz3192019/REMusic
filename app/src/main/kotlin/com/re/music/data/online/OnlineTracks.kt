package com.re.music.data.online

import com.re.music.data.Track

/**
 * 在线曲目 → 可播放 [Track] 的转换（v0.15.50 从 AppShell 里提出来）。
 *
 * 在线曲目的 id 是负数：本地曲目 id 都来自 MediaStore（正数），
 * 用符号把两类分开，收藏、断点续播这些只认本地 id 的逻辑就不会被在线曲目污染。
 */
object OnlineTracks {

    /**
     * [actualSource] 默认取 [Resolve] 记录的本曲实际出链来源：跨源换源到别的平台时，
     * `format` 直接展示真实播放来源（不动播放页 UI 布局，详情信息/格式行即可见），
     * `onlineSource` 仍保留点中歌曲原始来源用于失败重解析时的身份标识。
     */
    fun of(
        song: OnlineSong,
        url: String,
        actualSource: Source? = Resolve.actualSourceFor(song),
    ): Track {
        val shownSource = actualSource ?: song.source
        return Track(
        id = -(kotlin.math.abs((song.source.name + song.id).hashCode().toLong()) + 1L),
        title = song.title,
        artist = song.artist,
        album = song.album.ifBlank { "在线" },
        durationMs = song.durationMs,
        format = "在线 · ${shownSource.label}",
        albumId = 0L,
        uri = url,
        path = "",
        coverUrl = song.coverUrl,
        onlineId = song.id,
        onlineSource = song.source.name,
        onlineExtra = song.extra,
        onlineMediaMid = song.mediaMid,
        )
    }
}
