package com.re.music.data.online

import android.content.Context
import com.re.music.data.Track
import com.re.music.data.lyrics.LyricLine
import com.re.music.data.lyrics.LyricWord
import com.re.music.data.util.AtomicWrite
import com.re.music.data.util.DiagLog
import com.re.music.quietly
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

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

    /** 歌词单独存这个目录，一首一个文件；主 JSON 只留一个 hasLyric 标记。 */
    private const val LYRIC_DIR = "local_meta_lyric"

    /** 批量匹配后的合并落盘延迟：期间又有新结果就继续顺延。 */
    private const val SAVE_DEBOUNCE_MS = 1200L

    /** 相似度低于此值就当作没匹配上，宁可显示字母封面也不配错歌。 */
    private const val MIN_SCORE = 0.52f

    /** 负缓存（没匹配上）的默认保留期：7 天内不再重搜同一首。 */
    private const val NEGATIVE_TTL_MS = 7L * 24L * 60L * 60L * 1000L

    /** 同一首最多尝试匹配几次；到次数后不再自动重试，等用户手动重新匹配清缓存。 */
    private const val MAX_NEGATIVE_ATTEMPTS = 3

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

    /**
     * 内存里的一条缓存。
     *
     * 歌词**不常驻内存**：全库几千首 × 每首几十行 `LyricLine` 长期占着堆，
     * 而任一时刻只用到当前这一首。歌词单独落成 `local_meta_lyric/` 下的一个文件，
     * 这里只记一个 [hasLyric]，用时按 key 读盘。
     */
    private data class CacheEntry(
        val match: Match?,
        val hasLyric: Boolean = false,
        /** 连续未匹配上的尝试次数（命中后清零）；用于限制反复重试。 */
        val attempts: Int = 0,
        /** 最近一次尝试时间（毫秒）；负缓存 TTL 用。 */
        val lastAttemptAt: Long = 0L,
    )

    /** 负缓存是否仍在有效期内（或已达到最大尝试次数）。 */
    private fun negativeFresh(entry: CacheEntry, now: Long): Boolean {
        if (entry.match != null) return false
        if (entry.attempts >= MAX_NEGATIVE_ATTEMPTS) return true
        return entry.lastAttemptAt > 0L && now - entry.lastAttemptAt < NEGATIVE_TTL_MS
    }

    /**
     * 内存缓存。只在 [lock] 里写入，读的时候走 `@Volatile` 快照：
     * 让 [ensureLoaded] 在已加载时可以直接返回，不再每次调用都切一次 IO。
     */
    @Volatile
    private var cache: MutableMap<String, CacheEntry>? = null

    /** 最近一次读盘的歌词（单元素缓存）：同一首反复进出播放页不必重读文件。 */
    private var lastLyricKey: String? = null
    private var lastLyric: List<LyricLine> = emptyList()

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

    /**
     * 读盘一次（只在 IO 上下文调用）。已加载直接返回。
     *
     * 原实现无论缓存是否已加载都先 `withContext(Dispatchers.IO)` 再判断，
     * 冷启动回填 N 首就是 N 次主线程↔IO 往返；改成先看 `@Volatile` 快照。
     */
    private fun ensureLoadedBlocking(context: Context) {
        if (cache != null) return
        val loaded = HashMap<String, CacheEntry>()
        quietly {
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
                    val inline = o.optJSONArray("lyric")
                    val hasLyric = if (inline != null && inline.length() > 0) {
                        // 旧格式把歌词内联在主 JSON 里：迁到单独文件，内存只留标记。
                        val lines = buildList {
                            for (j in 0 until inline.length()) {
                                val l = inline.optJSONObject(j) ?: continue
                                add(lyricLineFromCache(l))
                            }
                        }
                        writeLyricFile(context, key, lines)
                    } else {
                        o.optBoolean("hasLyric", false)
                    }
                    val now = System.currentTimeMillis()
                    val legacyNegative = match == null && !o.has("attempts")
                    val attempts = if (legacyNegative) {
                        // 旧版本把「没匹配上」也写进缓存但没记次数：当成已经试过 1 次，
                        // 保留 7 天 TTL，避免升级后突然把整库重新搜一遍。
                        1
                    } else {
                        o.optInt("attempts", if (match == null) 1 else 0)
                    }
                    val lastAttemptAt = o.optLong(
                        "at",
                        if (match == null) now else 0L,
                    )
                    loaded[key] = CacheEntry(match, hasLyric, attempts, lastAttemptAt)
                }
            }
        }
        synchronized(lock) {
            // 并发首次加载时只认先到的那份，不覆盖别人已经读好的缓存
            if (cache == null) cache = loaded
        }
    }

    private suspend fun ensureLoaded(context: Context) {
        if (cache != null) return
        withContext(Dispatchers.IO) { ensureLoadedBlocking(context) }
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
                if (entry.hasLyric) o.put("hasLyric", true)
                if (entry.attempts > 0) o.put("attempts", entry.attempts)
                if (entry.lastAttemptAt > 0L) o.put("at", entry.lastAttemptAt)
                arr.put(o)
            }
            File(context.filesDir, CACHE_FILE).let { AtomicWrite.text(it, arr.toString()) }
        }
    }

    // ---------- 歌词文件（按需读写，不常驻内存） ----------

    /** 歌词文件按 key 的 SHA-1 命名：歌名里的非法字符与超长路径都不会落到文件名上。 */
    private fun lyricFile(context: Context, key: String): File =
        File(File(context.filesDir, LYRIC_DIR), sha1Hex(key).take(24) + ".json")

    private fun readLyricFile(context: Context, key: String): List<LyricLine> {
        val file = lyricFile(context, key)
        if (!file.isFile) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(lyricLineFromCache(o))
                }
            }
        }.getOrElse {
            DiagLog.event("match", "歌词文件读取失败（$key）：${it.javaClass.simpleName}: ${it.message ?: "无消息"}")
            emptyList()
        }
    }

    private fun writeLyricFile(context: Context, key: String, lines: List<LyricLine>): Boolean {
        if (lines.isEmpty()) return false
        return runCatching {
            val dir = File(context.filesDir, LYRIC_DIR)
            if (!dir.isDirectory) dir.mkdirs()
            val arr = JSONArray()
            lines.forEach { arr.put(lyricLineToCache(it)) }
            AtomicWrite.text(lyricFile(context, key), arr.toString())
            true
        }.onFailure {
            DiagLog.event("match", "歌词文件写入失败（$key）：${it.javaClass.simpleName}: ${it.message ?: "无消息"}")
        }.getOrDefault(false)
    }

    /** 单元素缓存：同一首反复进出播放页不必重读文件。 */
    private fun lyricOf(key: String, load: () -> List<LyricLine>): List<LyricLine> {
        synchronized(lock) { if (lastLyricKey == key) return lastLyric }
        val lines = load()
        synchronized(lock) {
            lastLyricKey = key
            lastLyric = lines
        }
        return lines
    }

    private fun sha1Hex(raw: String): String =
        MessageDigest.getInstance("SHA-1").digest(raw.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    /**
     * 歌词行 ↔ 缓存字段。
     *
     * 之前只存 `t` / `x` 两个字段，翻译行、行尾时间与逐字时间全部丢失：
     * 缓存命中时双语歌词变单语、逐字点亮退化成整行。旧缓存没有这些字段时走默认值
     * （translation 为 null、endMs 回落到 timeMs、words 为空），不会读出错数据。
     */
    internal fun lyricLineToCache(l: LyricLine): JSONObject = JSONObject()
        .put("t", l.timeMs)
        .put("x", l.text)
        .put("tr", l.translation ?: "")
        .put("e", l.endMs)
        .put(
            "w",
            JSONArray().apply {
                l.words.forEach { w ->
                    put(JSONObject().put("x", w.text).put("s", w.startMs).put("e", w.endMs))
                }
            },
        )

    internal fun lyricLineFromCache(o: JSONObject): LyricLine {
        val timeMs = o.optLong("t")
        return LyricLine(
            timeMs = timeMs,
            text = o.optString("x"),
            translation = o.optString("tr").takeIf { it.isNotEmpty() },
            endMs = o.optLong("e", timeMs),
            words = o.optJSONArray("w")?.let { arr ->
                buildList {
                    for (i in 0 until arr.length()) {
                        val w = arr.optJSONObject(i) ?: continue
                        add(LyricWord(text = w.optString("x"), startMs = w.optLong("s"), endMs = w.optLong("e")))
                    }
                }
            } ?: emptyList(),
        )
    }

    // ---------- 对外 API ----------

    /**
     * 批量读已匹配结果（冷启动回填用）：整批只进一次 IO 区块。
     *
     * 逐首调 [cached] 时，5000 首的库要做 5000 次 key 归一化 + 查表，
     * 外加（未加载时）逐首切线程；这里一次性在 IO 上完成整批查询。
     */
    suspend fun cachedAll(context: Context, tracks: List<Track>): Map<Long, Match> =
        withContext(Dispatchers.IO) {
            ensureLoadedBlocking(context)
            batchLookup(tracks) { key -> entryOf(key)?.match }
        }

    /**
     * 纯查表逻辑：只回填还没有在线 id 的曲目，返回 `track.id → Match`。
     * 抽成 internal 供 JVM 单测直接验证过滤与归一化口径。
     */
    internal fun batchLookup(tracks: List<Track>, lookup: (String) -> Match?): Map<Long, Match> =
        buildMap {
            for (track in tracks) {
                if (track.onlineId.isNotBlank()) continue
                val match = lookup(keyOf(track)) ?: continue
                put(track.id, match)
            }
        }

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
        val key = keyOf(track)
        if (entryOf(key)?.hasLyric != true) return emptyList()
        return withContext(Dispatchers.IO) { lyricOf(key) { readLyricFile(context, key) } }
    }

    /**
     * 联网匹配一首本地曲目：搜标题+歌手，评分选最佳。
     * 结果（含"这次没匹配上"）都会写缓存，避免反复请求。
     */
    suspend fun match(context: Context, track: Track): Match? {
        ensureLoaded(context)
        val key = keyOf(track)
        val now = System.currentTimeMillis()
        val existing = entryOf(key)
        if (existing != null) {
            if (existing.match != null) return existing.match
            // 负缓存未到期（或已试满次数）：不再发请求，直接当作没匹配上
            if (negativeFresh(existing, now)) return null
        }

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
        // 「这次没匹配上」（match == null）同样要写进去，并记下尝试次数与时间，
        // 用来限制重复请求（7 天 TTL / 最多 3 次）。
        val nextEntry = CacheEntry(
            match = match,
            hasLyric = existing?.hasLyric == true,
            attempts = if (match == null) (existing?.attempts ?: 0) + 1 else 0,
            lastAttemptAt = now,
        )
        putEntry(key, nextEntry)
        // 只标脏、合并落盘：批量匹配是连续几十次小写入，逐首重写整个 JSON 是 O(n²)
        scheduleSave(context)
        return match
    }

    /**
     * 冷启动/扫描完成后的后台回填候选（v1.0.64）：
     * - 跳过已有在线 id、已经匹配过的本地曲目；
     * - 跳过仍在 TTL 内的负缓存，避免整库空转；
     * - 优先当前正在播放的曲目，其余保持原顺序，批量上限由调用方控制。
     */
    suspend fun backfillCandidates(
        context: Context,
        tracks: List<Track>,
        prioritizeId: Long? = null,
        limit: Int = 60,
    ): List<Track> = withContext(Dispatchers.IO) {
        ensureLoadedBlocking(context)
        val now = System.currentTimeMillis()
        val pending = tracks.filter { track ->
            if (track.onlineId.isNotBlank() || track.metaMatched) return@filter false
            val entry = entryOf(keyOf(track))
            if (entry != null) {
                if (entry.match != null) return@filter false
                if (negativeFresh(entry, now)) return@filter false
            }
            true
        }
        val ordered = if (prioritizeId != null) {
            pending.sortedByDescending { it.id == prioritizeId }
        } else {
            pending
        }
        ordered.take(limit)
    }

    /**
     * 联网取歌词并缓存。优先用已匹配的 onlineId；[match] 传入本次匹配结果可省一次搜索。
     * 本地同名 .lrc 存在时不调用这里（由调用方判断）。
     */
    suspend fun lyrics(context: Context, track: Track, match: Match?): List<LyricLine> {
        ensureLoaded(context)
        val key = keyOf(track)
        if (entryOf(key)?.hasLyric == true) {
            val cached = withContext(Dispatchers.IO) { lyricOf(key) { readLyricFile(context, key) } }
            if (cached.isNotEmpty()) return cached
        }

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
            val saved = withContext(Dispatchers.IO) { writeLyricFile(context, key, result) }
            if (saved) {
                val cur = entryOf(key)
                putEntry(key, (cur ?: CacheEntry(match = null)).copy(hasLyric = true))
                scheduleSave(context)
            }
        }
        return result
    }

    /**
     * 只清歌词缓存（保留封面/在线 id 匹配），用于「重新获取歌词」。
     * 同时清掉对应在线歌曲在 OnlineSearch 里的内存/磁盘歌词缓存，否则会原样读回旧词。
     */
    suspend fun clearLyrics(context: Context, track: Track) {
        ensureLoaded(context)
        val key = keyOf(track)
        val m = entryOf(key)?.match
        if (m != null && m.onlineId.isNotBlank()) {
            val song = OnlineSong(
                source = runCatching { Source.valueOf(m.onlineSource) }.getOrDefault(COVER_SOURCE),
                id = m.onlineId,
                title = track.title,
                artist = track.artist,
                album = track.album,
                durationMs = track.durationMs,
                extra = m.onlineExtra,
            )
            OnlineSearch.clearLyrics(song)
        }
        entryOf(key)?.let { putEntry(key, it.copy(hasLyric = false)) }
        synchronized(lock) {
            if (lastLyricKey == key) {
                lastLyricKey = null
                lastLyric = emptyList()
            }
        }
        withContext(Dispatchers.IO) { runCatching { lyricFile(context, key).delete() } }
        flush(context)
    }

    /** 清掉某首的匹配与歌词缓存，用于「重新匹配」入口。 */
    suspend fun clear(context: Context, track: Track) {
        ensureLoaded(context)
        val key = keyOf(track)
        synchronized(lock) {
            cache?.remove(key)
            if (lastLyricKey == key) {
                lastLyricKey = null
                lastLyric = emptyList()
            }
        }
        withContext(Dispatchers.IO) { runCatching { lyricFile(context, key).delete() } }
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
