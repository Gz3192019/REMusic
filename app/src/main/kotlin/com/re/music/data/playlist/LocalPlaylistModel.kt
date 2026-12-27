package com.re.music.data.playlist

import com.re.music.data.Track
import com.re.music.data.online.OnlineSong
import com.re.music.data.online.Source
import kotlin.math.abs
import org.json.JSONArray
import org.json.JSONObject

/**
 * 第 8 口：本地自建歌单纯 JVM 数据模型（不依赖 Android 类，可直接跑 JVM 单测）。
 *
 * 与 [com.re.music.data.online.MyPlaylistStore] 刻意分开：后者存的是平台歌单「引用」（实时在线拉取、
 * 排序会被云端覆盖）；本模型存的是**曲目快照**（含本地文件路径 / id 与在线曲目的解析参数），
 * 所以支持离线查看、本地持久拖拽排序、m3u8 / JSON 导入导出而不会被刷新冲掉。
 */
data class LocalPlaylistItem(
    val localTrackId: Long = 0L,
    val title: String,
    val artist: String,
    val album: String = "",
    val durationMs: Long = 0L,
    val uri: String = "",
    val path: String = "",
    val coverUrl: String = "",
    val onlineId: String = "",
    val onlineSource: String = "",
    val onlineExtra: String = "",
    val onlineMediaMid: String = "",
) {
    /** 去重身份键：本地曲目按 MediaStore id / 路径，在线曲目按源 + onlineId。 */
    val key: String
        get() = when {
            onlineId.isNotBlank() && onlineSource.isNotBlank() -> "online:$onlineSource:$onlineId"
            localTrackId > 0L -> "local:$localTrackId"
            path.isNotBlank() -> "path:$path"
            else -> "title:${title.lowercase()}|${artist.lowercase()}|${durationMs / 1000L}"
        }

    val isOnline: Boolean get() = onlineId.isNotBlank() && onlineSource.isNotBlank()

    /** 还原成可播放 Track。本地曲目 uri 为空时优先用 [liveLocal]（当前曲库最新记录）的 uri。 */
    fun toTrack(liveLocal: Track? = null): Track {
        if (!isOnline) {
            val base = liveLocal ?: Track(
                id = if (localTrackId > 0L) localTrackId else stableOnlineId("local|$key"),
                title = title,
                artist = artist,
                album = album,
                durationMs = durationMs,
                format = "本地",
            )
            return base.copy(
                uri = uri.ifBlank { base.uri },
                path = path.ifBlank { base.path },
                title = title.ifBlank { base.title },
                artist = artist.ifBlank { base.artist },
                album = album.ifBlank { base.album },
            )
        }
        val srcName = onlineSource
        return Track(
            id = stableOnlineId(srcName + onlineId),
            title = title,
            artist = artist,
            album = album.ifBlank { "本地歌单" },
            durationMs = durationMs,
            format = "在线",
            uri = uri,
            path = "",
            coverUrl = coverUrl,
            onlineId = onlineId,
            onlineSource = srcName,
            onlineExtra = onlineExtra,
            onlineMediaMid = onlineMediaMid,
        )
    }

    fun toOnlineSong(): OnlineSong? {
        if (!isOnline) return null
        val src = runCatching { Source.valueOf(onlineSource) }.getOrDefault(Source.NETEASE)
        return OnlineSong(
            source = src,
            id = onlineId,
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            extra = onlineExtra,
            coverUrl = coverUrl,
            mediaMid = onlineMediaMid,
        )
    }

    fun toJson(): JSONObject = JSONObject()
        .put("localTrackId", localTrackId)
        .put("title", title)
        .put("artist", artist)
        .put("album", album)
        .put("durationMs", durationMs)
        .put("uri", uri)
        .put("path", path)
        .put("coverUrl", coverUrl)
        .put("onlineId", onlineId)
        .put("onlineSource", onlineSource)
        .put("onlineExtra", onlineExtra)
        .put("onlineMediaMid", onlineMediaMid)

    companion object {
        fun stableOnlineId(seed: String): Long = -(abs(seed.hashCode().toLong()) + 1L)

        fun fromTrack(t: Track): LocalPlaylistItem = LocalPlaylistItem(
            localTrackId = if (t.onlineId.isBlank()) t.id else 0L,
            title = t.title,
            artist = t.artist,
            album = t.album,
            durationMs = t.durationMs,
            // 本地歌持久化文件 uri / path；在线歌的临时直链 uri 不持久化（会过期，播放前重新解析）
            uri = if (t.onlineId.isBlank()) t.uri else "",
            path = t.path,
            coverUrl = t.coverUrl.ifBlank { t.matchedCoverUrl },
            onlineId = t.onlineId,
            onlineSource = t.onlineSource,
            onlineExtra = t.onlineExtra,
            onlineMediaMid = t.onlineMediaMid,
        )

        fun fromJson(o: JSONObject): LocalPlaylistItem? {
            val title = o.optString("title").trim()
            if (title.isEmpty()) return null
            return LocalPlaylistItem(
                localTrackId = o.optLong("localTrackId", 0L),
                title = title,
                artist = o.optString("artist").ifBlank { "未知歌手" },
                album = o.optString("album"),
                durationMs = o.optLong("durationMs", 0L).coerceAtLeast(0L),
                uri = o.optString("uri"),
                path = o.optString("path"),
                coverUrl = o.optString("coverUrl"),
                onlineId = o.optString("onlineId"),
                onlineSource = o.optString("onlineSource"),
                onlineExtra = o.optString("onlineExtra"),
                onlineMediaMid = o.optString("onlineMediaMid"),
            )
        }
    }
}

data class LocalPlaylist(
    val id: String,
    val name: String,
    val createdAt: Long = System.currentTimeMillis(),
    val items: List<LocalPlaylistItem> = emptyList(),
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("name", name)
        .put("createdAt", createdAt)
        .put("items", JSONArray().apply { items.forEach { put(it.toJson()) } })

    companion object {
        fun fromJson(o: JSONObject): LocalPlaylist? {
            val id = o.optString("id").trim()
            if (id.isEmpty()) return null
            val arr = o.optJSONArray("items") ?: JSONArray()
            val list = buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    LocalPlaylistItem.fromJson(obj)?.let { add(it) }
                }
            }
            return LocalPlaylist(
                id = id,
                name = o.optString("name").ifBlank { "未命名歌单" },
                createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                items = list,
            )
        }
    }
}

object LocalPlaylistModel {

    const val FILE_FORMAT = "remusic-local-playlists"
    const val EXT_TAG = "#EXT-X-REMUSIC:"

    /** 拖拽移动（from 移到目标下标 to，越界安全忽略并返回原列表）。 */
    fun move(items: List<LocalPlaylistItem>, from: Int, to: Int): List<LocalPlaylistItem> {
        if (from !in items.indices || to !in items.indices || from == to) return items
        val mutable = items.toMutableList()
        val removed = mutable.removeAt(from)
        mutable.add(to, removed)
        return mutable
    }

    /**
     * 长按拖拽的定高行步进交换计算：纯函数方便单测。
     * @param currentIndex 拖拽项当前所在下标
     * @param offsetPx 相对当前槽位的累计位移（未扣除已交换部分）
     * @param itemHeightPx 单行高度（像素）
     * @return Pair(新下标, 扣除已交换位移后的剩余偏移)
     */
    fun dragStep(currentIndex: Int, offsetPx: Float, itemHeightPx: Float, itemCount: Int): Pair<Int, Float> {
        if (itemHeightPx <= 0f || itemCount <= 0 || currentIndex !in 0 until itemCount) {
            return currentIndex to offsetPx
        }
        val idx = currentIndex
        val offset = offsetPx
        val threshold = itemHeightPx * 0.5f
        // 单步消费：超过半行即交换一格并折算偏移，由 UI 循环调用直到不再交换
        return when {
            idx < itemCount - 1 && offset >= threshold -> (idx + 1) to (offset - itemHeightPx)
            idx > 0 && offset <= -threshold -> (idx - 1) to (offset + itemHeightPx)
            else -> idx to offset
        }
    }

    /** 批量追加曲目（按身份 key 去重，保持已有顺序，新曲目排末尾）；返回 Pair(新列表, 实际新增首数)。 */
    fun appendDistinct(existing: List<LocalPlaylistItem>, incoming: List<LocalPlaylistItem>): Pair<List<LocalPlaylistItem>, Int> {
        val seen = existing.mapTo(HashSet()) { it.key }
        val added = ArrayList<LocalPlaylistItem>()
        for (item in incoming) {
            if (seen.add(item.key)) added.add(item)
        }
        return (existing + added) to added.size
    }

    // ---------------- JSON 导入导出 ----------------

    fun exportJson(playlists: List<LocalPlaylist>): String {
        val root = JSONObject()
            .put("format", FILE_FORMAT)
            .put("version", 1)
        val arr = JSONArray()
        playlists.forEach { arr.put(it.toJson()) }
        root.put("playlists", arr)
        return root.toString(2)
    }

    fun importJson(raw: String): List<LocalPlaylist> {
        val text = raw.trim()
        if (text.isEmpty()) return emptyList()
        val arr = if (text.startsWith("{")) {
            JSONObject(text).optJSONArray("playlists") ?: JSONArray()
        } else if (text.startsWith("[")) {
            JSONArray(text)
        } else {
            return emptyList()
        }
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                LocalPlaylist.fromJson(o)?.let { add(it) }
            }
        }
    }

    // ---------------- M3U8 导入导出（带无损扩展标签） ----------------

    /**
     * 导出 UTF-8 m3u8：标准 #EXTINF + 路径/链接行，另附 `#EXT-X-REMUSIC:<itemJson>` 扩展行，
     * 其它播放器可读标准部分，本 App 回导时读扩展行完整还原在线源与解析参数。
     */
    fun exportM3u8(playlist: LocalPlaylist): String {
        val sb = StringBuilder("#EXTM3U\n")
        for (item in playlist.items) {
            val sec = if (item.durationMs > 0) (item.durationMs / 1000L) else -1L
            val artist = item.artist.ifBlank { "未知歌手" }
            sb.append("#EXTINF:").append(sec).append(',').append(artist).append(" - ").append(item.title).append('\n')
            val extJson = item.toJson().toString().replace("\n", "").replace("\r", "")
            sb.append(EXT_TAG).append(extJson).append('\n')
            val location = item.path.ifBlank { item.uri.ifBlank { "remusic://online/${item.onlineSource}/${item.onlineId}" } }
            sb.append(location).append('\n')
        }
        return sb.toString()
    }

    /** 解析 m3u8（支持本 App 无损扩展行，也兼容普通第三方 m3u / m3u8 文件）。 */
    fun parseM3u8(raw: String): List<LocalPlaylistItem> {
        if (raw.isBlank()) return emptyList()
        val out = ArrayList<LocalPlaylistItem>()
        var pendingInfo: Pair<Long, String>? = null
        var pendingItem: LocalPlaylistItem? = null
        for (rawLine in raw.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            when {
                line.startsWith("#EXTM3U") -> Unit
                line.startsWith(EXT_TAG) -> {
                    pendingItem = runCatching {
                        LocalPlaylistItem.fromJson(JSONObject(line.removePrefix(EXT_TAG).trim()))
                    }.getOrNull()
                }
                line.startsWith("#EXTINF:") -> {
                    val body = line.removePrefix("#EXTINF:").trim()
                    val comma = body.indexOf(',')
                    if (comma >= 0) {
                        val sec = body.substring(0, comma).trim().toDoubleOrNull()?.let { it.toLong() } ?: -1L
                        pendingInfo = (if (sec > 0) sec * 1000L else 0L) to body.substring(comma + 1).trim()
                    }
                }
                line.startsWith("#") -> Unit
                else -> {
                    val extItem = pendingItem
                    val info = pendingInfo
                    when {
                        extItem != null -> out.add(extItem)
                        info != null -> {
                            val label = info.second
                            val dash = label.indexOf(" - ")
                            val artist = if (dash >= 0) label.substring(0, dash).trim() else "未知歌手"
                            val title = if (dash >= 0) label.substring(dash + 3).trim() else label
                            val loc = line
                            out.add(
                                LocalPlaylistItem(
                                    title = title.ifBlank { "未命名" },
                                    artist = artist,
                                    durationMs = info.first,
                                    uri = if (loc.startsWith("http")) loc else "",
                                    path = if (loc.startsWith("/")) loc else "",
                                    onlineId = if (loc.startsWith("remusic://online/")) loc.substringAfterLast('/') else "",
                                    onlineSource = if (loc.startsWith("remusic://online/")) {
                                        loc.removePrefix("remusic://online/").substringBefore('/')
                                    } else "",
                                ),
                            )
                        }
                    }
                    pendingInfo = null
                    pendingItem = null
                }
            }
        }
        return out.distinctBy { it.key }
    }
}
