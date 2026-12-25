package com.re.music.data.track

import com.re.music.data.Track
import com.re.music.data.online.OnlineSong
import com.re.music.data.online.Source

/**
 * 曲目操作菜单（TrackActionSheet）里的纯业务决策模型：不依赖 Android Context / Toast / DownloadManager，
 * UI 层只拿计算结果去执行落盘、入队与弹提示，所有分支规则可 JVM 单测直测。
 */
object TrackActionModel {

    const val TOAST_RESTORED = "已恢复原标签"
    const val TOAST_LOCAL_SAVED = "已保存歌曲信息（不改动原文件）"
    const val TOAST_ONLINE_SAVED = "已更新本次显示信息（在线曲目）"

    data class MetadataEditOutcome(
        val updated: Track,
        val toastText: String,
        val restoredOriginal: Boolean,
        /** 在线曲目首次编辑时记下的会话原标签（供调用方写入会话缓存）；非首次或本地曲目为 null。 */
        val sessionOriginalToCache: TrackMetaModel.Fields? = null,
    )

    /**
     * 计算一次元数据编辑的结果与提示文案。
     * - 本地曲目（id > 0）：调用 [localSave] 走 TrackOverrideStore 持久化，返回 Pair(更新后曲目, 是否已清空覆盖)。
     * - 在线曲目（id <= 0）：仅会话内生效，orig 取会话首次保存的原标签（[sessionOriginal] 为 null 时用当前 base）。
     */
    fun resolveMetadataEdit(
        base: Track,
        input: TrackMetaModel.Fields,
        sessionOriginal: TrackMetaModel.Fields?,
        localSave: (Track, TrackMetaModel.Fields) -> Pair<Track, Boolean>,
    ): MetadataEditOutcome {
        if (base.id > 0L) {
            val (updated, cleared) = localSave(base, input)
            return MetadataEditOutcome(
                updated = updated,
                toastText = if (cleared) TOAST_RESTORED else TOAST_LOCAL_SAVED,
                restoredOriginal = cleared,
            )
        }
        val orig = sessionOriginal ?: TrackMetaModel.of(base)
        val res = TrackMetaModel.resolve(input, orig)
        val updated = TrackMetaModel.applyResolution(base, res)
        return MetadataEditOutcome(
            updated = updated,
            toastText = if (res.isNoOverride) TOAST_RESTORED else TOAST_ONLINE_SAVED,
            restoredOriginal = res.isNoOverride,
            sessionOriginalToCache = if (sessionOriginal == null) orig else null,
        )
    }

    data class DownloadSpec(
        val url: String,
        val title: String,
        val artist: String,
        val sourceLabel: String,
        val song: OnlineSong?,
    )

    /** 与原先菜单内联判断完全一致：仅 id < 0 且 uri 以 http 开头的曲目可下载。 */
    fun downloadSpec(track: Track): DownloadSpec? {
        if (track.id >= 0L || !track.uri.startsWith("http")) return null
        val song = if (track.onlineId.isNotBlank() && track.onlineSource.isNotBlank()) {
            OnlineSong(
                source = runCatching { Source.valueOf(track.onlineSource) }.getOrDefault(Source.NETEASE),
                id = track.onlineId,
                title = track.title,
                artist = track.artist,
                album = track.album,
                durationMs = track.durationMs,
                extra = track.onlineExtra,
                coverUrl = track.coverUrl.ifBlank { track.matchedCoverUrl },
                mediaMid = track.onlineMediaMid,
            )
        } else {
            null
        }
        return DownloadSpec(
            url = track.uri,
            title = track.title,
            artist = track.artist,
            sourceLabel = track.onlineSource.ifBlank { "在线" },
            song = song,
        )
    }
}
