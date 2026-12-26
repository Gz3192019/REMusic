package com.re.music.data.track

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.mutableIntStateOf
import com.re.music.data.Track
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * 自定义封面覆盖映射（借鉴 Megurine `CoverOverrideStore` 思路独立实现，不拷代码）。
 *
 * **不改用户原始音频文件的标签**，只在本机 SharedPreferences 存「曲目 key → 封面来源（URL 或本地 JPEG 绝对路径）」，
 * 上限 400 条 LRU 淘汰；覆盖的本地图片复制存到应用私有目录，还原封面或淘汰出队列时自动清理。
 * `revision` 是 Compose `State`，任何读取 [overrideOf] 的 composable 会自动订阅变更。
 */
object CoverOverrideStore {
    private const val PREFS_NAME = "remusic_cover_override"
    private const val KEY_ITEMS = "items"
    const val MAX_ITEMS = 400

    private val map = CoverOverrideMap(MAX_ITEMS)
    private var prefs: SharedPreferences? = null
    private val lock = Any()

    val revision = mutableIntStateOf(0)

    fun init(context: Context) {
        val app = context.applicationContext
        synchronized(lock) {
            if (prefs != null) return
            val sp = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs = sp
            map.loadRaw(sp.getString(KEY_ITEMS, "").orEmpty())
            revision.intValue++
        }
    }

    /** 读取曲目当前自定义封面（非空表示有覆盖）。在 composable 内调用即订阅 revision。 */
    fun overrideOf(track: Track): String {
        revision.intValue // Compose 订阅锚点（非组合期调用无副作用）
        synchronized(lock) { return map.get(trackKey(track)) }
    }

    fun trackKey(track: Track): String = coverOverrideKey(track.onlineSource, track.onlineId, track.path, track.id)

    /** 在线收藏快照等非完整 Track 场景读取覆盖封面（同样订阅 revision 自动刷新）。 */
    fun overrideOfOnline(onlineSource: String, onlineId: String): String {
        if (onlineId.isBlank()) return ""
        revision.intValue
        synchronized(lock) { return map.get(coverOverrideKey(onlineSource, onlineId, "", 0L)) }
    }

    fun entriesSnapshot(): Map<String, String> = synchronized(lock) { map.entriesSnapshot() }

    fun encodeAll(): String = synchronized(lock) { map.encode() }

    fun decodeEntries(raw: String): Map<String, String> =
        CoverOverrideMap(MAX_ITEMS).apply { loadRaw(raw) }.entriesSnapshot()

    /** 备份恢复合并写入（同名 key 覆盖，其余本机项保留），返回合并条数。 */
    fun mergeEntries(context: Context, incoming: Map<String, String>): Int {
        if (incoming.isEmpty()) return 0
        val mergedCount: Int
        val evicted: List<String>
        synchronized(lock) {
            init(context)
            val count = incoming.count { (k, v) -> k.isNotBlank() && v.isNotBlank() }
            val ev = ArrayList<String>()
            incoming.forEach { (k, v) ->
                if (k.isNotBlank() && v.isNotBlank()) ev.addAll(map.put(k, v))
            }
            evicted = ev
            persistLocked()
            revision.intValue++
            mergedCount = count
        }
        evicted.filter { it.startsWith("/") }.forEach { path -> deleteLocalFileIfUnused(path) }
        return mergedCount
    }

    fun put(context: Context, track: Track, value: String) {
        if (value.isBlank()) return
        val evicted: List<String>
        synchronized(lock) {
            init(context)
            evicted = map.put(trackKey(track), value)
            persistLocked()
            revision.intValue++
        }
        evicted.filter { it.startsWith("/") }.forEach { path -> deleteLocalFileIfUnused(path) }
    }

    fun remove(context: Context, track: Track) {
        val removed: String?
        synchronized(lock) {
            init(context)
            removed = map.remove(trackKey(track))
            persistLocked()
            revision.intValue++
        }
        if (removed != null && removed.startsWith("/")) deleteLocalFileIfUnused(removed)
    }

    private fun deleteLocalFileIfUnused(path: String) {
        val referenced = synchronized(lock) { map.values().contains(path) }
        if (!referenced) runCatching { java.io.File(path).delete() }
    }

    private fun persistLocked() {
        val sp = prefs ?: return
        putRaw(sp, map.encode())
    }

    @android.annotation.SuppressLint("UseKtx")
    private fun putRaw(sp: SharedPreferences, value: String) {
        sp.edit().putString(KEY_ITEMS, value).apply()
    }
}

/** 纯 JVM 存储键生成：在线曲按源+id 聚合，本地曲按路径（无路径退回 id）聚合。 */
internal fun coverOverrideKey(onlineSource: String, onlineId: String, path: String, id: Long): String =
    if (onlineId.isNotBlank()) "online|$onlineSource|$onlineId" else "local|${path.ifBlank { id.toString() }}"

/** 本地图片解码采样比：保证缩放后长边接近 targetPx 而不溢出内存。 */
internal fun computeCoverSampleSize(width: Int, height: Int, targetPx: Int): Int {
    if (width <= 0 || height <= 0 || targetPx <= 0) return 1
    var sample = 1
    while (maxOf(width / (sample * 2), height / (sample * 2)) >= targetPx) sample *= 2
    return sample
}

/**
 * 纯 JVM 有序 Map 包装：LRU 上限淘汰 + `k=v\n` 全转义持久化编解码（UTF-8 URLEncoder，兼容 URL 与路径中的任意符号）。
 */
internal class CoverOverrideMap(
    private val maxEntries: Int = 400,
) {
    private val entries = LinkedHashMap<String, String>()

    fun entriesSnapshot(): Map<String, String> = LinkedHashMap(entries)

    fun get(key: String): String = entries[key].orEmpty()

    /** 返回本次被淘汰的 value 列表（用于清理孤儿本地文件）。 */
    fun put(key: String, value: String): List<String> {
        if (key.isBlank() || value.isBlank()) return emptyList()
        entries.remove(key)
        entries[key] = value
        val evicted = ArrayList<String>()
        val it = entries.entries.iterator()
        while (entries.size > maxEntries && it.hasNext()) {
            val next = it.next()
            evicted.add(next.value)
            it.remove()
        }
        return evicted
    }

    fun remove(key: String): String? = entries.remove(key)

    fun values(): Collection<String> = entries.values.toList()
    fun size(): Int = entries.size

    fun encode(): String = buildString {
        entries.forEach { (k, v) ->
            append(enc(k)).append('=').append(enc(v)).append('\n')
        }
    }.trimEnd('\n')

    fun loadRaw(raw: String) {
        entries.clear()
        if (raw.isBlank()) return
        raw.lineSequence().forEach { line ->
            val idx = line.indexOf('=')
            if (idx <= 0) return@forEach
            runCatching {
                val k = URLDecoder.decode(line.substring(0, idx), "UTF-8")
                val v = URLDecoder.decode(line.substring(idx + 1), "UTF-8")
                put(k, v)
            }
        }
    }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
}

/** 候选封面 URL 去空白、去重并截断（纯 JVM）。 */
internal fun dedupeCoverUrls(urls: List<String>, limit: Int = 24): List<String> =
    urls.asSequence().map { it.trim() }.filter { it.isNotBlank() }.distinct().take(limit).toList()
