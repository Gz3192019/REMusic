package com.re.music.data.online

import com.re.music.data.Track

/**
 * 在线曲目 → 可播放 [Track] 的转换（v0.15.50 从 AppShell 里提出来）。
 *
 * 在线曲目的 id 是负数：本地曲目 id 都来自 MediaStore（正数），
 * 用符号把两类分开，收藏、断点续播这些只认本地 id 的逻辑就不会被在线曲目污染。
 */
object OnlineTracks {

    fun of(song: OnlineSong, url: String): Track = Track(
        id = -(kotlin.math.abs((song.source.name + song.id).hashCode().toLong()) + 1L),
        title = song.title,
        artist = song.artist,
        album = song.album.ifBlank { "在线" },
        durationMs = song.durationMs,
        format = "在线 · ${song.source.label}",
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
