package com.re.music.data.playlist

import android.content.Context
import com.re.music.data.Track
import com.re.music.data.util.AtomicWrite
import com.re.music.quietly
import java.io.File
import org.json.JSONArray

/**
 * 本地自建歌单持久化（第 8 口）：落盘 `filesDir/local_playlists.json`（AtomicWrite，写 .tmp 再 rename）。
 * 所有公开方法都要求传 [Context] 并在首次访问时自动 ensureLoaded，不依赖 AppShell 手动 init 顺序，
 * 也支持在 UI 或备份恢复桥里直接调用。
 */
object LocalPlaylistStore {

    private val lock = Any()
    private var file: File? = null
    private var cache: List<LocalPlaylist> = emptyList()
    private var loaded = false

    private fun ensureLoaded(context: Context) {
        synchronized(lock) {
            if (file == null) {
                file = File(context.applicationContext.filesDir, "local_playlists.json")
            }
            if (loaded) return
            cache = runCatching { read() }.getOrDefault(emptyList())
            loaded = true
        }
    }

    fun all(context: Context): List<LocalPlaylist> {
        ensureLoaded(context)
        synchronized(lock) { return cache }
    }

    fun find(context: Context, id: String): LocalPlaylist? = all(context).firstOrNull { it.id == id }

    fun create(context: Context, name: String): LocalPlaylist {
        ensureLoaded(context)
        val clean = name.trim().ifBlank { "新建歌单 ${all(context).size + 1}" }
        val created = LocalPlaylist(
            id = "lp_${System.currentTimeMillis()}_${(0..9999).random()}",
            name = clean,
            createdAt = System.currentTimeMillis(),
        )
        synchronized(lock) {
            cache = listOf(created) + cache
            persist()
        }
        return created
    }

    fun rename(context: Context, id: String, name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        update(context) { list -> list.map { if (it.id == id) it.copy(name = clean) else it } }
    }

    fun delete(context: Context, id: String) {
        update(context) { list -> list.filterNot { it.id == id } }
    }

    /** 向歌单追加曲目（自动去重），返回实际新增首数。 */
    fun addTracks(context: Context, playlistId: String, tracks: List<Track>): Int {
        ensureLoaded(context)
        var addedCount = 0
        update(context) { list ->
            list.map { p ->
                if (p.id != playlistId) return@map p
                val (next, added) = LocalPlaylistModel.appendDistinct(p.items, tracks.map { LocalPlaylistItem.fromTrack(it) })
                addedCount = added
                p.copy(items = next)
            }
        }
        return addedCount
    }

    fun removeItem(context: Context, playlistId: String, itemKey: String) {
        update(context) { list ->
            list.map { p ->
                if (p.id == playlistId) p.copy(items = p.items.filterNot { it.key == itemKey }) else p
            }
        }
    }

    fun replaceItems(context: Context, playlistId: String, items: List<LocalPlaylistItem>) {
        update(context) { list ->
            list.map { if (it.id == playlistId) it.copy(items = items) else it }
        }
    }

    fun moveItem(context: Context, playlistId: String, from: Int, to: Int) {
        if (from == to) return
        update(context) { list ->
            list.map { p ->
                if (p.id == playlistId) p.copy(items = LocalPlaylistModel.move(p.items, from, to)) else p
            }
        }
    }

    /**
     * 导入歌单：为每个导入歌单生成新的本地 id（避免与现有 id 冲突覆盖掉用户已有歌单），返回导入的歌单数。
     */
    fun importNew(context: Context, incoming: List<LocalPlaylist>): Int {
        if (incoming.isEmpty()) return 0
        ensureLoaded(context)
        val now = System.currentTimeMillis()
        val stamped = incoming.mapIndexed { idx, p ->
            p.copy(id = "lp_import_${now}_$idx", createdAt = now + idx)
        }
        update(context) { list -> stamped + list }
        return stamped.size
    }

    private fun update(context: Context, transform: (List<LocalPlaylist>) -> List<LocalPlaylist>) {
        ensureLoaded(context)
        synchronized(lock) {
            cache = transform(cache)
            persist()
        }
    }

    private fun read(): List<LocalPlaylist> {
        val f = file ?: return emptyList()
        if (!f.exists()) return emptyList()
        return runCatching { LocalPlaylistModel.importJson(f.readText(Charsets.UTF_8)) }.getOrDefault(emptyList())
    }

    private fun persist() {
        val f = file ?: return
        // 统一写成带 format 头的对象，导入端两种格式都兼容
        val wrapper = org.json.JSONObject()
            .put("format", LocalPlaylistModel.FILE_FORMAT)
            .put("version", 1)
            .put("playlists", JSONArray().apply { cache.forEach { put(it.toJson()) } })
            .toString()
        quietly { AtomicWrite.text(f, wrapper) }
    }
}
