package com.re.music.data.online

import java.net.URLDecoder
import java.net.URLEncoder
import java.util.LinkedHashMap

/**
 * 在线智能换源策略（v1.0.98，借鉴 Megurine StreamResolver 思路独立实现）。
 *
 * 与 v1.0.65「跨源谁先回可播地址就用谁」的纯竞速相比，这里把四件事拆开且全部做成纯 JVM 逻辑：
 * 1. **源优先级 + 单曲偏好**：源顺序可持久化（源优先级拖拽页直接改 [StreamSourcePreferences.setOrder]），
 *    单曲手动切源可置顶到该曲偏好源；播放失败 `force` 重解析时把上一来源旋转到队尾（自动下一源）。
 * 2. **候选匹配打分**：严格同名、歌手集合吻合度、时长接近度加权打分；数学上保证任何严格匹配都高于任何宽松匹配，
 *    同一源内也按分数从高到低试候选，不再「搜到第几条就先试哪条」。
 * 3. **失败负缓存**：某源搜不到/解不出可播同名曲记 5 分钟源级 miss（TTL 内跨源搜索直接跳过该源）；
 *    全平台一致确认「没有同名可播版本」（FailureKind.EMPTY，不含超时/报错）记 90 秒整曲免重试，防止连点反复轰炸五个平台。
 * 4. **宽限收割**：并发源都继续发请求保速度，但首个成功回来后留一小段宽限期等高优先级/高分候选，
 *    最终按「分数优先、同分看源优先级」取胜者，不再让偶然先回的冷门源盖过用户首选源。
 */

// ---------------------------------------------------------------------------
// 标题与歌手归一化（从 Resolve 抽出共用，Resolve 内部直接复用，规则保持逐字一致）
// ---------------------------------------------------------------------------

internal fun foldHan(s: String): String {
    if (s.none { it in HAN_VARIANTS }) return s
    return buildString(s.length) {
        for (ch in s) append(HAN_VARIANTS[ch] ?: ch)
    }
}

internal fun normalizeTitle(raw: String): String = foldHan(raw.lowercase()).replace(TITLE_NOISE, "")

/** 归一化后完全一致——用来区分「原版」和「网友改编 / Live / 重制」。 */
internal fun exactTitle(a: String, b: String): Boolean {
    val x = normalizeTitle(a)
    val y = normalizeTitle(b)
    return x.isNotEmpty() && x == y
}

internal fun sameTitle(a: String, b: String): Boolean {
    val x = normalizeTitle(a)
    val y = normalizeTitle(b)
    if (x.isEmpty() || y.isEmpty()) return false
    if (x == y) return true
    // 短歌名不做「包含」判定：避免《你的》把《在你的身边》认成同一首
    if (minOf(x.length, y.length) < 4) return false
    if (kotlin.math.abs(x.length - y.length) > 4) return false
    return x.contains(y) || y.contains(x)
}

internal fun splitArtists(raw: String): List<String> =
    raw.split('/', '&', ',', '，', '、', ';', '；', '·')
        .map { foldHan(it.trim().lowercase()) }
        .filter { it.isNotEmpty() && !it.contains("未知") && !it.contains("unknown") }
        .distinct()

internal fun sameArtist(a: String, b: String): Boolean {
    if (a == b) return true
    if (minOf(a.length, b.length) < 2) return false
    return a.contains(b) || b.contains(a)
}

internal fun artistsOverlap(candidate: String, target: String): Boolean {
    val want = splitArtists(target)
    if (want.isEmpty()) return true
    val got = splitArtists(candidate)
    if (got.isEmpty()) return false
    return got.any { g -> want.any { w -> sameArtist(g, w) } }
}

private val TITLE_NOISE = Regex("""[\s\-—_·・,，.。()（）\[\]【】/\\|"“”‘’]+""")

private val HAN_VARIANTS: Map<Char, Char> = mapOf(
    '倫' to '伦', '傑' to '杰', '陳' to '陈', '張' to '张', '劉' to '刘', '楊' to '杨',
    '華' to '华', '鄧' to '邓', '榮' to '荣', '學' to '学', '國' to '国', '樂' to '乐',
    '隊' to '队', '團' to '团', '麗' to '丽', '馮' to '冯', '趙' to '赵', '孫' to '孙',
    '馬' to '马', '龍' to '龙', '鳳' to '凤', '飛' to '飞', '雲' to '云', '夢' to '梦',
    '靜' to '静', '蕭' to '萧', '費' to '费', '齊' to '齐', '許' to '许', '謙' to '谦',
    '譚' to '谭', '詠' to '咏', '蘇' to '苏', '漢' to '汉', '語' to '语', '愛' to '爱',
    '聲' to '声', '線' to '线', '東' to '东', '車' to '车', '門' to '门', '陽' to '阳',
    '風' to '风', '這' to '这', '個' to '个', '們' to '们', '時' to '时', '間' to '间',
    '會' to '会', '過' to '过', '說' to '说', '對' to '对', '無' to '无', '與' to '与',
    '為' to '为', '從' to '从', '來' to '来', '後' to '后', '裡' to '里', '還' to '还',
    '開' to '开', '關' to '关', '實' to '实', '點' to '点', '電' to '电', '聽' to '听',
    '見' to '见', '樣' to '样', '讓' to '让', '進' to '进',
)

// ---------------------------------------------------------------------------
// 候选匹配打分
// ---------------------------------------------------------------------------

internal const val STREAM_TITLE_EXACT_SCORE = 60
internal const val STREAM_TITLE_LOOSE_SCORE = 32
internal const val STREAM_SCORE_DISQUALIFIED = -1

/** 严格同名 + 歌手集合一致 + 时长差 <=8s 即达到高置信门槛，达到后只等最短宽限期。 */
internal const val STREAM_SCORE_HIGH_CONFIDENCE = 96

internal const val STREAM_DURATION_TOLERANCE_MS = 20_000L

/**
 * 候选打分：返回 [STREAM_SCORE_DISQUALIFIED] 表示硬规则淘汰（标题不匹配、歌手完全对不上、时长差 >20s）。
 *
 * 分值上严格保证 `最低严格分(82) > 最高宽松分(78)`，所以宽松轮/混合排序永远不会让改编/现场版压过原版。
 */
internal fun scoreStreamCandidate(
    title: String,
    artist: String,
    durationMs: Long,
    candTitle: String,
    candArtist: String,
    candDurationMs: Long,
    looseAllowed: Boolean,
): Int {
    val titleScore = when {
        exactTitle(candTitle, title) -> STREAM_TITLE_EXACT_SCORE
        looseAllowed && sameTitle(candTitle, title) -> STREAM_TITLE_LOOSE_SCORE
        else -> return STREAM_SCORE_DISQUALIFIED
    }
    val wantArtists = splitArtists(artist)
    val artistScore = when {
        wantArtists.isEmpty() -> 12
        !artistsOverlap(candArtist, artist) -> return STREAM_SCORE_DISQUALIFIED
        else -> {
            val gotArtists = splitArtists(candArtist)
            val exactSet = gotArtists.size == wantArtists.size &&
                gotArtists.all { g -> wantArtists.any { w -> g == w } }
            if (exactSet) 26 else 18
        }
    }
    val durationScore = if (durationMs > 0L && candDurationMs > 0L) {
        val diff = kotlin.math.abs(durationMs - candDurationMs)
        when {
            diff <= 1_500L -> 20
            diff <= 4_000L -> 16
            diff <= 8_000L -> 10
            diff <= STREAM_DURATION_TOLERANCE_MS -> 4
            else -> return STREAM_SCORE_DISQUALIFIED
        }
    } else {
        8
    }
    return titleScore + artistScore + durationScore
}

/** 单个源的跨源最优可播候选（已过完探测）。 */
internal data class ScoredCross(
    val url: String,
    val score: Int,
    val priorityRank: Int,
    val source: Source,
)

/** 候选胜者：先比匹配分数（高者胜），同分比源优先级（rank 小者胜）。 */
internal fun pickBestCross(candidates: List<ScoredCross>): ScoredCross? =
    candidates.maxWithOrNull(compareBy({ it.score }, { -it.priorityRank }))

/**
 * 首个可播结果到手后，还要不要继续等高优先级源（返回剩余等待毫秒，0 表示立即收割）。
 *
 * - 高置信候选只等 `graceMs`（默认 1.2s），让首选源有机会追上更快的次选源；
 * - 非高置信候选（如歌手仅部分重合）最多等 `maxGraceMs`（默认 2.8s）博一个更高分版本；
 * - 所有源都完成时外层循环立刻结束，不会白等满窗口。
 */
internal fun crossWaitWindowMs(
    bestScore: Int,
    sinceFirstMs: Long,
    graceMs: Long = 1_200L,
    maxGraceMs: Long = 2_800L,
): Long {
    val window = if (bestScore >= STREAM_SCORE_HIGH_CONFIDENCE) graceMs else maxGraceMs
    return (window - sinceFirstMs).coerceAtLeast(0L)
}

// ---------------------------------------------------------------------------
// 失败负缓存（源级 miss + 整曲 EMPTY 免重试）
// ---------------------------------------------------------------------------

internal class StreamNegativeCache(
    private val maxEntries: Int = 1024,
    private val sourceMissTtlMs: Long = DEFAULT_SOURCE_MISS_TTL_MS,
    private val emptySongTtlMs: Long = DEFAULT_EMPTY_SONG_TTL_MS,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private data class Expiry(val expiresAt: Long, val reason: String = "")

    private val lock = Any()
    private val sourceMisses = LinkedHashMap<String, Expiry>(32, 0.75f, true)
    private val songMisses = LinkedHashMap<String, Expiry>(16, 0.75f, true)

    fun isSourceMiss(source: Source, title: String, artist: String): Boolean = synchronized(lock) {
        val key = sourceMissKey(source, title, artist)
        val entry = sourceMisses[key] ?: return false
        if (now() >= entry.expiresAt) {
            sourceMisses.remove(key)
            return false
        }
        true
    }

    fun markSourceMiss(source: Source, title: String, artist: String) {
        synchronized(lock) {
            pruneLocked()
            sourceMisses[sourceMissKey(source, title, artist)] = Expiry(now() + sourceMissTtlMs)
            evictLocked(sourceMisses)
        }
    }

    fun clearSourceMiss(source: Source, title: String, artist: String) {
        synchronized(lock) {
            sourceMisses.remove(sourceMissKey(source, title, artist))
        }
    }

    /** 仅缓存「确认全平台无同名可播版本」的 EMPTY 失败原因，超时/报错不调用此方法。 */
    fun markEmptySong(songKey: String, reason: String) {
        if (reason.isBlank()) return
        synchronized(lock) {
            pruneLocked()
            songMisses[songKey] = Expiry(now() + emptySongTtlMs, reason)
            evictLocked(songMisses)
        }
    }

    fun getEmptySong(songKey: String): String? = synchronized(lock) {
        val entry = songMisses[songKey] ?: return null
        if (now() >= entry.expiresAt) {
            songMisses.remove(songKey)
            return null
        }
        entry.reason
    }

    fun clearSong(songKey: String) {
        synchronized(lock) { songMisses.remove(songKey) }
    }

    fun invalidateSource(source: Source) {
        synchronized(lock) {
            val prefix = "${source.name}|"
            sourceMisses.keys.removeAll { it.startsWith(prefix) }
            songMisses.keys.removeAll { it.startsWith(prefix) }
        }
    }

    fun clear() {
        synchronized(lock) {
            sourceMisses.clear()
            songMisses.clear()
        }
    }

    fun sourceMissCount(): Int = synchronized(lock) { pruneLocked(); sourceMisses.size }

    private fun pruneLocked() {
        val nowMs = now()
        sourceMisses.entries.removeAll { it.value.expiresAt <= nowMs }
        songMisses.entries.removeAll { it.value.expiresAt <= nowMs }
    }

    private fun evictLocked(map: LinkedHashMap<String, Expiry>) {
        val iter = map.keys.iterator()
        while (map.size > maxEntries && iter.hasNext()) {
            iter.next().let { _ -> iter.remove() }
        }
    }

    companion object {
        const val DEFAULT_SOURCE_MISS_TTL_MS = 5L * 60L * 1000L
        const val DEFAULT_EMPTY_SONG_TTL_MS = 90_000L

        fun sourceMissKey(source: Source, title: String, artist: String): String =
            "${source.name}|${foldHan(title.trim().lowercase())}|${foldHan(artist.trim().lowercase())}"

        fun songKey(song: OnlineSong): String =
            "${song.source.name}|${song.id}|${song.title.trim()}|${song.artist.trim()}"
    }
}

// ---------------------------------------------------------------------------
// 源优先级列表与单曲偏好持久化（Store 注入 SharedPreferences，纯 JVM 可测）
// ---------------------------------------------------------------------------

internal object StreamSourcePreferences {
    /** 参与源优先级排序与拖拽的五平台（与旧 fallbackOrder 原生集合一致）。 */
    val CROSS_SOURCES: List<Source> = listOf(
        Source.KUWO, Source.KUGOU, Source.NETEASE, Source.QQ, Source.MIGU,
    )

    val DEFAULT_ORDER: List<Source> = CROSS_SOURCES

    interface Store {
        fun loadOrder(): String
        fun saveOrder(raw: String)
        fun loadPreferred(): String
        fun savePreferred(raw: String)
    }

    @Volatile
    var store: Store? = null

    private val lock = Any()
    private var order: List<Source> = DEFAULT_ORDER
    private val preferred = LinkedHashMap<String, String>(16, 0.75f, true)

    fun init() {
        synchronized(lock) {
            val s = store ?: return@synchronized
            order = decodeOrder(s.loadOrder())
            preferred.clear()
            preferred.putAll(decodePreferred(s.loadPreferred()))
        }
    }

    fun currentOrder(): List<Source> = synchronized(lock) { order }

    /** 更新全局源优先级（供源优先级拖拽页调用），落盘并立即生效。 */
    fun setOrder(next: List<Source>) {
        val normalized = normalizeOrder(next)
        synchronized(lock) {
            order = normalized
            store?.saveOrder(encodeOrder(normalized))
        }
    }

    fun preferredFor(songKey: String): Source? = synchronized(lock) {
        preferred[songKey]?.let { runCatching { Source.valueOf(it) }.getOrNull() }
    }

    /** 手动切源覆盖：记录该曲指定来源（null 表示清除偏好恢复全局顺序）。 */
    fun setPreferred(songKey: String, source: Source?) {
        synchronized(lock) {
            if (source == null) preferred.remove(songKey) else {
                preferred.remove(songKey)
                preferred[songKey] = source.name
                while (preferred.size > MAX_PREFERRED) {
                    val oldest = preferred.keys.firstOrNull() ?: break
                    preferred.remove(oldest)
                }
            }
            store?.savePreferred(encodePreferred(preferred))
        }
    }

    /**
     * 计算一次跨源解析的候选源顺序：
     * 1. 过滤到当前可用（健康/未熔断）的源并排除点歌来源自身；
     * 2. [advanceAfter] 非空时把该源旋转到队尾（失败后从「下一源」开始试）；
     * 3. 若该曲有手动指定偏好源，置顶偏好源（手动覆盖优先于自动轮换）。
     */
    fun effectiveOrder(
        available: List<Source>,
        exclude: Source,
        songKey: String? = null,
        advanceAfter: Source? = null,
    ): List<Source> = synchronized(lock) {
        val custom = order
        val base = ArrayList<Source>(available.size + custom.size)
        for (s in custom) {
            if (s != exclude && s in available && s !in base) base += s
        }
        for (s in available) {
            if (s != exclude && s !in base) base += s
        }
        if (advanceAfter != null) {
            val idx = base.indexOf(advanceAfter)
            if (idx >= 0) {
                val rotated = base.drop(idx + 1) + base.take(idx + 1)
                base.clear()
                base.addAll(rotated)
            }
        }
        val wantPreferred = songKey?.let { preferred[it] }
            ?.let { runCatching { Source.valueOf(it) }.getOrNull() }
        if (wantPreferred != null && wantPreferred in base) {
            base.remove(wantPreferred)
            base.add(0, wantPreferred)
        }
        base
    }

    internal fun normalizeOrder(input: List<Source>): List<Source> {
        val out = ArrayList<Source>(CROSS_SOURCES.size)
        for (s in input) if (s in CROSS_SOURCES && s !in out) out += s
        for (s in DEFAULT_ORDER) if (s !in out) out += s
        return out
    }

    internal fun encodeOrder(order: List<Source>): String = order.joinToString(",") { it.name }

    internal fun decodeOrder(raw: String): List<Source> {
        val parsed = raw.split(',').mapNotNull { name ->
            name.trim().takeIf { it.isNotEmpty() }
                ?.let { runCatching { Source.valueOf(it) }.getOrNull() }
        }
        return normalizeOrder(parsed)
    }

    internal fun encodePreferred(map: Map<String, String>): String =
        map.entries.joinToString(";") { (k, v) ->
            URLEncoder.encode(k, "UTF-8") + "=" + URLEncoder.encode(v, "UTF-8")
        }

    internal fun decodePreferred(raw: String): Map<String, String> {
        if (raw.isBlank()) return emptyMap()
        val out = LinkedHashMap<String, String>()
        for (part in raw.split(';')) {
            val eq = part.indexOf('=')
            if (eq <= 0) continue
            try {
                val k = URLDecoder.decode(part.substring(0, eq), "UTF-8")
                val v = URLDecoder.decode(part.substring(eq + 1), "UTF-8")
                if (Source.entries.any { it.name == v }) out[k] = v
            } catch (_: Exception) {
                // 忽略编码损坏的单项，不拖垮整条偏好
            }
        }
        return out
    }

    private const val MAX_PREFERRED = 512
}
