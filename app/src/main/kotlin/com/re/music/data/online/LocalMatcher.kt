package com.re.music.data.online

import android.content.Context
import com.re.music.data.AtomicWrite
import com.re.music.data.LyricLine
import com.re.music.data.LyricsLoader
import com.re.music.data.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import kotlin.math.abs

/**
 * 本地曲目的联网元数据匹配：封面 + 歌词。
 *
 * 本地文件大多只有作者/标题，没有封面和图词。这里用标题+歌手去在线搜索，
 * 选相似度最高的一首，把封面 URL / 在线 id 回填给本地曲目：
 * - 封面交给 `RemoteArtCache` 走 URL 加载；
 * - 歌词用回填的在线 id 走 `OnlineSearch.lyrics()`。
 *
 * 两条硬约束：
 * 1. 结果落盘（filesDir），冷启动直接读缓存，不对整库反复发请求；
 * 2. 匹配是尽力而为——搜不到、网络差、相似度不够都留空，绝不乱配错封面/歌词。
 */
object LocalMatcher {

    private const val CACHE_FILE = "local_meta_match.json"
    private const val LYRIC_DIR = "local_lyrics"

    /** 批量匹配后的合并落盘延迟：期间又有新结果就继续顺延。 */
    private const val SAVE_DEBOUNCE_MS = 1200L

    /** 相似度低于此值就当作没匹配上，宁可显示字母封面也不配错歌。 */
    private const val MIN_SCORE = 0.52f

    /** 封面搜索用网易云：搜索、详情封面、歌词三个接口都公开且稳定。 */
    private val COVER_SOURCE = Source.NETEASE

    data class Match(
        val onlineId: String,
        val onlineSource: String,
        val onlineExtra: String,
        val coverUrl: String,
        val score: Float,
        /** 匹配到的专辑名：本地 ID3 的 album 不可信时用它顶上。 */
        val album: String = "",
    )

    // ---------- 磁盘缓存：key = 归一化的 歌手|标题 ----------

    private data class CacheEntry(
        val match: Match?,
        val lyric: List<LyricLine>,
    )

    private var cache: MutableMap<String, CacheEntry>? = null

    /**
     * 缓存读写锁。落盘是 debounce 到后台协程的，与前台匹配流程不在同一个协程里，
     * 直接共用 HashMap 会在「一边 put 一边 toMap」时抛 ConcurrentModificationException。
     */
    private val lock = Any()

    /** debounce 落盘用；独立于调用方协程，调用方被取消也要把结果写完。 */
    private val saveScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var saveJob: Job? = null

    private fun putEntry(key: String, entry: CacheEntry) {
        synchronized(lock) { cache?.set(key, entry) }
    }

    private fun entryOf(key: String): CacheEntry? = synchronized(lock) { cache?.get(key) }

    /**
     * 合并落盘：批量匹配时每首都会产生新结果，逐首全量重写 JSON 是 O(n²) 磁盘写。
     * 这里只在最后一首之后（或静默 [SAVE_DEBOUNCE_MS]）写一次。
     */
    private fun scheduleSave(context: Context) {
        val app = context.applicationContext
        saveJob?.cancel()
        saveJob = saveScope.launch {
            delay(SAVE_DEBOUNCE_MS)
            save(app)
        }
    }

    /** 立即落盘：批量匹配收尾、手动「重新匹配」、进程可能被回收前调用。 */
    suspend fun flush(context: Context) {
        saveJob?.cancel()
        saveJob = null
        save(context)
    }

    private suspend fun ensureLoaded(context: Context) = withContext(Dispatchers.IO) {
        if (cache != null) return@withContext
        val loaded = HashMap<String, CacheEntry>()
        runCatching {
            val file = File(context.filesDir, CACHE_FILE)
            if (file.isFile) {
                val arr = JSONArray(file.readText())
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val key = o.optString("key").ifBlank { continue }
                    val m = o.optJSONObject("match")
                    val match = if (m == null || m.optString("onlineId").isBlank()) null else Match(
                        onlineId = m.optString("onlineId"),
                        onlineSource = m.optString("onlineSource"),
                        onlineExtra = m.optString("onlineExtra"),
                        coverUrl = m.optString("coverUrl"),
                        score = m.optDouble("score", 0.0).toFloat(),
                        album = m.optString("album"),
                    )
                    val lyricArr = o.optJSONArray("lyric")
                    val lyric = if (lyricArr == null) emptyList() else buildList {
                        for (j in 0 until lyricArr.length()) {
                            val l = lyricArr.optJSONObject(j) ?: continue
                            add(LyricLine(l.optLong("t"), l.optString("x")))
                        }
                    }
                    loaded[key] = CacheEntry(match, lyric)
                }
            }
        }
        synchronized(lock) { cache = loaded }
    }

    private suspend fun save(context: Context) = withContext(Dispatchers.IO) {
        // 先取快照再序列化，避免与前台 put 并发
        val snapshot = synchronized(lock) { cache?.toMap().orEmpty() }
        if (snapshot.isEmpty()) return@withContext
        runCatching {
            val arr = JSONArray()
            snapshot.forEach { (key, entry) ->
                val o = JSONObject().put("key", key)
                entry.match?.let { m ->
                    o.put(
                        "match",
                        JSONObject()
                            .put("onlineId", m.onlineId)
                            .put("onlineSource", m.onlineSource)
                            .put("onlineExtra", m.onlineExtra)
                            .put("coverUrl", m.coverUrl)
                            .put("score", m.score)
                            .put("album", m.album),
                    )
                }
                if (entry.lyric.isNotEmpty()) {
                    val la = JSONArray()
                    entry.lyric.forEach { l -> la.put(JSONObject().put("t", l.timeMs).put("x", l.text)) }
                    o.put("lyric", la)
                }
                arr.put(o)
            }
            File(context.filesDir, CACHE_FILE).let { AtomicWrite.text(it, arr.toString()) }
        }
    }

    // ---------- 对外 API ----------

    /**
     * 从缓存读已匹配结果（冷启动回填用）。返回 null 表示这条还没匹配过。
     */
    suspend fun cached(context: Context, track: Track): Match? {
        ensureLoaded(context)
        return entryOf(keyOf(track))?.match
    }

    /**
     * 读取该曲目缓存的联网歌词；本地同名 .lrc 优先，这里只返回联网缓存的那份。
     */
    suspend fun cachedLyrics(context: Context, track: Track): List<LyricLine> {
        ensureLoaded(context)
        return entryOf(keyOf(track))?.lyric.orEmpty()
    }

    /**
     * 联网匹配一首本地曲目：搜标题+歌手，评分选最佳。
     * 结果（含"这次没匹配上"）都会写缓存，避免反复请求。
     */
    suspend fun match(context: Context, track: Track): Match? {
        ensureLoaded(context)
        val key = keyOf(track)
        entryOf(key)?.let { return it.match }

        val keyword = buildKeyword(track)
        val candidates = runCatching {
            OnlineSearch.search(COVER_SOURCE, keyword, limit = 12)
        }.getOrDefault(emptyList())

        val best = candidates
            .map { it to score(track, it) }
            .filter { it.second >= MIN_SCORE }
            .maxByOrNull { it.second }

        val match = best?.let { (song, sc) ->
            Match(
                onlineId = song.id,
                onlineSource = song.source.name,
                onlineExtra = song.extra,
                coverUrl = song.coverUrl,
                score = sc,
                album = song.album,
            )
        }
        // 走到这里说明缓存里没有这条（有的话开头就返回了），
        // 「这次没匹配上」（match == null）同样要写进去，免得每轮冷启动对同一首反复重搜
        putEntry(key, CacheEntry(match, entryOf(key)?.lyric.orEmpty()))
        // 只标脏、合并落盘：批量匹配是连续几十次小写入，逐首重写整个 JSON 是 O(n²)
        scheduleSave(context)
        return match
    }

    /**
     * 联网取歌词并缓存。优先用已匹配的 onlineId；[match] 传入本次匹配结果可省一次搜索。
     * 本地同名 .lrc 存在时不调用这里（由调用方判断）。
     */
    suspend fun lyrics(context: Context, track: Track, match: Match?): List<LyricLine> {
        ensureLoaded(context)
        val key = keyOf(track)
        entryOf(key)?.lyric?.let { if (it.isNotEmpty()) return it }

        val m = match ?: entryOf(key)?.match ?: return emptyList()
        if (m.onlineId.isBlank()) return emptyList()
        val song = OnlineSong(
            source = runCatching { Source.valueOf(m.onlineSource) }.getOrDefault(COVER_SOURCE),
            id = m.onlineId,
            title = track.title,
            artist = track.artist,
            album = track.album,
            durationMs = track.durationMs,
            extra = m.onlineExtra,
        )
        val result = OnlineSearch.lyrics(song)
        if (result.isNotEmpty()) {
            putEntry(key, CacheEntry(entryOf(key)?.match, result))
            scheduleSave(context)
        }
        return result
    }

    /** 清掉某首的匹配与歌词缓存，用于「重新匹配」入口。 */
    suspend fun clear(context: Context, track: Track) {
        ensureLoaded(context)
        synchronized(lock) { cache?.remove(keyOf(track)) }
        // 显式操作：立刻落盘，不等 debounce
        flush(context)
    }

    // ---------- 匹配算法 ----------

    private fun keyOf(track: Track): String = normalize("${track.artist}|${track.title}")

    /** 搜索词：歌手+标题命中率最高；歌手是「未知」时只用标题。 */
    private fun buildKeyword(track: Track): String {
        val artist = track.artist.trim()
        val useArtist = artist.isNotBlank() && artist !in setOf("未知", "未知艺术家", "未知歌手", "<unknown>")
        return if (useArtist) "$artist ${track.title}" else track.title
    }

    /**
     * 归一化：小写、去空白与常见标点、去「现场版/Live/伴奏」等后缀噪音。
     * 只用于比较，不改展示文本。
     *
     * 两个正则提成常量：keyOf() 每次查缓存都会调 normalize，匹配一首歌又要对 12 个候选
     * 各调两次，写在函数体里等于每次重新编译一遍 pattern。
     */
    private fun normalize(raw: String): String = raw.lowercase(Locale.ROOT)
        .replace(BRACKET_NOISE, "")
        .replace(PUNCT_NOISE, "")
        .replace("现场版", "")
        .replace("live", "")
        .replace("伴奏", "")
        .replace("instrumental", "")

    private val BRACKET_NOISE = Regex("""[（(\[【][^）)\]】]*[）)\]】]""")
    private val PUNCT_NOISE = Regex("""[\s\-_·'’"",.!！，。:：;；/\\&+]""")

    /**
     * 综合评分 0..1：标题 55% + 歌手 35% + 时长 10%。
     * 标题用包含关系 + 编辑距离，歌手要求有一定重合。
     */
    private fun score(track: Track, song: OnlineSong): Float {
        val t0 = normalize(track.title)
        val t1 = normalize(song.title)
        if (t0.isEmpty() || t1.isEmpty()) return 0f
        val title = when {
            t0 == t1 -> 1f
            t0 in t1 || t1 in t0 -> 0.9f
            else -> similarity(t0, t1)
        }
        // 标题差太远直接否掉，避免"同歌手不同歌"被配上
        if (title < 0.55f) return 0f

        val a0 = normalize(track.artist)
        val a1 = normalize(song.artist)
        val artist = when {
            a0.isEmpty() || a0 in setOf("未知", "未知艺术家", "未知歌手") -> 0.6f // 没有歌手信息时不加分也不重罚
            a0 == a1 -> 1f
            a0 in a1 || a1 in a0 -> 0.85f
            else -> similarity(a0, a1)
        }

        val duration = if (track.durationMs > 0 && song.durationMs > 0) {
            val diff = abs(track.durationMs - song.durationMs).toFloat()
            (1f - (diff / track.durationMs.toFloat()).coerceIn(0f, 1f))
        } else 0.5f

        return title * 0.55f + artist * 0.35f + duration * 0.10f
    }

    /** 基于编辑距离的相似度，短串比较够用。 */
    private fun similarity(a: String, b: String): Float {
        if (a == b) return 1f
        if (a.isEmpty() || b.isEmpty()) return 0f
        val maxLen = maxOf(a.length, b.length)
        val prev = IntArray(b.length + 1) { it }
        val cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(cur[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
            }
            for (j in 0..b.length) prev[j] = cur[j]
        }
        return (1f - prev[b.length].toFloat() / maxLen).coerceIn(0f, 1f)
    }
}
