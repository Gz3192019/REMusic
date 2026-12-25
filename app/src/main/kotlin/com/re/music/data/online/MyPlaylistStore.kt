package com.re.music.data.online

import android.content.Context
import com.re.music.data.util.AtomicWrite
import com.re.music.quietly
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/**
 * 「我的歌单」本地台账（v0.15.47）。
 *
 * 存的是一份**引用**，不是曲目快照：平台歌单随时会变，本地只记
 * 「哪个源 + 哪个歌单 id + 名字/封面/曲目数」，点开时再去平台拉当前曲目。
 *
 * 两类来源共用一张表：
 * - [Origin.ACCOUNT]：登录账号后同步下来的「我的歌单」（目前网易云已通，其它平台登录后接进来即可）
 * - [Origin.IMPORTED]：发现页粘链接导入过的歌单
 *
 * 落盘 `filesDir/my_playlists.json`，走 [AtomicWrite]（写 .tmp 再 rename），
 * 进程被杀不会留下半截 JSON 把整张表读空。
 */
object MyPlaylistStore {

    enum class Origin(val label: String) {
        ACCOUNT("账号"),
        IMPORTED("导入"),
        /** 平台「收藏的歌单」（v1.0.64：QQ 音乐收藏歌单，需用户主动开启同步）。 */
        FAVORITE("收藏"),
    }

    data class Entry(
        val source: Source,
        val id: String,
        val name: String,
        val cover: String = "",
        val count: Int = 0,
        val origin: Origin = Origin.IMPORTED,
        val addedAt: Long = System.currentTimeMillis(),
    ) {
        /** 去重键：同一个源的同一个歌单只留一条。 */
        val key: String get() = "${source.name}:$id"
    }

    private val lock = Any()
    private var file: File? = null
    private var cache: List<Entry> = emptyList()
    private var loaded = false

    /** 在 AppShell 启动时调一次；重复调用无副作用。 */
    fun init(context: Context) {
        if (file != null) return
        synchronized(lock) {
            if (file != null) return
            file = File(context.applicationContext.filesDir, "my_playlists.json")
        }
        // v-1.0.56：不在 init 里同步读盘（原来冷启动首帧就在主线程把 JSON 读完）；
        // 首次访问 all() / add* 时由 ensureLoaded() 按需加载。AppShell 的条数读取已挪到 IO。
    }

    fun all(): List<Entry> {
        ensureLoaded()
        synchronized(lock) { return cache }
    }

    fun isEmpty(): Boolean = all().isEmpty()

    /** 手动导入：插到「导入」段最前；同 key 已存在则覆盖（名字/封面可能变了）。 */
    fun addImported(entry: Entry) {
        ensureLoaded()
        synchronized(lock) {
            val rest = cache.filterNot { it.key == entry.key }
            val account = rest.filter { it.origin == Origin.ACCOUNT }
            val imported = rest.filter { it.origin == Origin.IMPORTED }
            cache = account + listOf(entry.copy(origin = Origin.IMPORTED)) + imported
            persist()
        }
    }

    /**
     * 账号同步：把这个源下面所有 [Origin.ACCOUNT] 条目整批换掉（平台侧删歌单/改名都能反映过来），
     * 手动导入的不动。平台一个歌单都没返回时调用方不该调这里 —— 那更像 cookie 失效，
     * 直接用空列表覆盖等于把用户的列表清空。
     */
    fun replaceAccount(source: Source, entries: List<Entry>) {
        ensureLoaded()
        synchronized(lock) {
            val rest = cache.filterNot { it.source == source && it.origin == Origin.ACCOUNT }
            val fresh = entries.map { it.copy(source = source, origin = Origin.ACCOUNT) }
            val account = (fresh + rest.filter { it.origin == Origin.ACCOUNT })
                .distinctBy { it.key }
            val favorite = rest.filter { it.origin == Origin.FAVORITE }
            val imported = rest.filter { it.origin == Origin.IMPORTED }
            cache = account + favorite + imported
            persist()
        }
    }

    /**
     * 账号「收藏歌单」同步（v1.0.64）：整批替换该源的 [Origin.FAVORITE]，
     * 自建歌单 / 导入歌单不动。传空列表可清空该源收藏歌单。
     */
    fun replaceFavorites(source: Source, entries: List<Entry>) {
        ensureLoaded()
        synchronized(lock) {
            val rest = cache.filterNot { it.source == source && it.origin == Origin.FAVORITE }
            val fresh = entries.map {
                it.copy(source = source, origin = Origin.FAVORITE)
            }
            val account = rest.filter { it.origin == Origin.ACCOUNT }
            val favorite = (fresh + rest.filter { it.origin == Origin.FAVORITE })
                .distinctBy { it.key }
            val imported = rest.filter { it.origin == Origin.IMPORTED }
            // 同 key 可能在自建与收藏里同时出现（自己建的歌单又收藏了）：收藏条目只保留一条，
            // 但不要干掉同名 key 的自建记录；UI 展示按 origin 分组，两边都可存在。
            cache = account + favorite + imported
            persist()
        }
    }

    /** 关闭某源收藏歌单同步时，清掉本地缓存，避免仍显示/读取旧的收藏列表。 */
    fun clearFavorites(source: Source) {
        replaceFavorites(source, emptyList())
    }

    fun remove(source: Source, id: String) {
        ensureLoaded()
        synchronized(lock) {
            cache = cache.filterNot { it.source == source && it.id == id }
            persist()
        }
    }

    // ---------------- 落盘 ----------------

    private fun ensureLoaded() {
        if (loaded) return
        synchronized(lock) {
            if (loaded) return
            cache = runCatching { read() }.getOrDefault(emptyList())
            loaded = true
        }
    }

    private fun read(): List<Entry> {
        val f = file ?: return emptyList()
        if (!f.exists()) return emptyList()
        val arr = JSONArray(f.readText())
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id")
                if (id.isBlank()) continue
                val sourceName = o.optString("source")
                val source = Source.entries.firstOrNull { it.name == sourceName } ?: continue
                add(
                    Entry(
                        source = source,
                        id = id,
                        name = o.optString("name").ifBlank { "未命名歌单" },
                        cover = o.optString("cover"),
                        count = o.optInt("count"),
                        origin = runCatching { Origin.valueOf(o.optString("origin")) }
                                .getOrDefault(Origin.IMPORTED),
                        addedAt = o.optLong("addedAt"),
                    ),
                )
            }
        }
    }

    private fun persist() {
        val f = file ?: return
        val arr = JSONArray()
        for (e in cache) {
            arr.put(
                JSONObject()
                    .put("source", e.source.name)
                    .put("id", e.id)
                    .put("name", e.name)
                    .put("cover", e.cover)
                    .put("count", e.count)
                    .put("origin", e.origin.name)
                    .put("addedAt", e.addedAt),
            )
        }
        quietly { AtomicWrite.text(f, arr.toString()) }
    }
}
