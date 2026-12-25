package com.re.music.data.library

import com.re.music.data.online.OnlineFavorite
import com.re.music.data.online.OnlineFavoriteJson
import org.json.JSONArray
import org.json.JSONObject

/**
 * 「最近在听」的一条历史（v1.0.73）。
 *
 * - [Local] 只存本地曲目 id，展示时从当前曲库里反查（解锁曲目也是负数，但属于本地）。
 * - [Online] 存在线快照（不存会过期的直链），点开时重新解析。
 *
 * 两类条目共用一条时间线，按最近播放顺序排列，因此统一编码成一个 JSON 数组。
 */
sealed class RecentEntry {
    data class Local(val id: Long) : RecentEntry()
    data class Online(val favorite: OnlineFavorite) : RecentEntry()
}

/** 最近播放混合历史的纯数据编解码与去重逻辑，方便单测。 */
object RecentHistory {
    private const val TYPE_LOCAL = "local"
    private const val TYPE_ONLINE = "online"

    /** 解析 JSON；损坏或未知条目直接跳过，不抛异常。 */
    fun decode(raw: String?, limit: Int): List<RecentEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    when (o.optString("type")) {
                        TYPE_LOCAL -> {
                            val id = o.optLong("id", 0L)
                            if (id != 0L && id != -1L) add(RecentEntry.Local(id))
                        }
                        TYPE_ONLINE -> OnlineFavoriteJson.decodeOne(o)?.let {
                            add(RecentEntry.Online(it))
                        }
                    }
                    if (size >= limit) break
                }
            }.distinctBy { keyOf(it) }.take(limit)
        }.getOrDefault(emptyList())
    }

    /** 编码为 JSON 数组，顺序原样保留。 */
    fun encode(entries: List<RecentEntry>): String {
        val arr = JSONArray()
        entries.forEach { entry ->
            when (entry) {
                is RecentEntry.Local -> arr.put(
                    JSONObject()
                        .put("type", TYPE_LOCAL)
                        .put("id", entry.id),
                )
                is RecentEntry.Online -> arr.put(
                    OnlineFavoriteJson.encodeOne(entry.favorite).put("type", TYPE_ONLINE),
                )
            }
        }
        return arr.toString()
    }

    /** 旧版 `recents` 键是一串逗号分隔的本地 id；首次升级时迁移到混合历史。 */
    fun legacyLocal(raw: String?, limit: Int): List<RecentEntry> =
        raw.orEmpty()
            .split(',')
            .mapNotNull { it.trim().toLongOrNull() }
            .filter { it != 0L && it != -1L }
            .distinct()
            .take(limit)
            .map { RecentEntry.Local(it) }

    /** 记录一条本地播放：置顶并去重，不影响在线条目。 */
    fun recordLocal(entries: List<RecentEntry>, id: Long, limit: Int): List<RecentEntry> {
        if (id == 0L || id == -1L) return entries.take(limit)
        val rest = entries.filterNot { it is RecentEntry.Local && it.id == id }
        return (listOf(RecentEntry.Local(id)) + rest).take(limit)
    }

    /** 记录一条在线播放：按 source:id 置顶去重，并用最新快照覆盖旧信息。 */
    fun recordOnline(entries: List<RecentEntry>, favorite: OnlineFavorite, limit: Int): List<RecentEntry> {
        if (favorite.source.isBlank() || favorite.id.isBlank()) return entries.take(limit)
        val key = favorite.key
        val rest = entries.filterNot {
            it is RecentEntry.Online && it.favorite.key == key
        }
        return (listOf(RecentEntry.Online(favorite)) + rest).take(limit)
    }

    private fun keyOf(entry: RecentEntry): String = when (entry) {
        is RecentEntry.Local -> "L:${entry.id}"
        is RecentEntry.Online -> "O:${entry.favorite.key}"
    }
}
