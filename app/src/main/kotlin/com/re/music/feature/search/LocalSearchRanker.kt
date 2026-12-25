package com.re.music.feature.search

import android.icu.text.Transliterator
import android.os.Build
import com.re.music.data.Track
import com.re.music.feature.library.SectionKeys
import java.text.Normalizer
import kotlin.text.CharCategory

/**
 * 本地曲库搜索排名（v1.0.88，借鉴 NeriPlayer `SearchTextMatcher` + Auxio `SearchEngine`，
 * 独立实现）。
 *
 * 能力：
 * - 标题 / 歌手 / 专辑 / 文件夹四字段加权；
 * - 归一化（全角半角、大小写、变音符号、标点）；
 * - 中文全拼 / 拼音首字母 / 英文词首缩写；
 * - 多 token 全命中（空格分词）；
 * - 精确 > 前缀 > 包含 > 子序列模糊（带 gap penalty）；
 * - 同分保持原曲库顺序。
 *
 * 性能：
 * - 字段搜索键按字段文本做全局 LRU（4096 条），曲库扫描后可在后台预热；
 * - 纯函数不依赖 UI，调用方放在 `Dispatchers.Default`；
 * - 拼音优先 Android ICU `Han-Latin`，低版本/失败回退 [SectionKeys] 首字母。
 */
internal fun filterLocalTracks(
    tracks: List<Track>,
    query: String,
    provider: PinyinProvider = AndroidPinyinProvider,
    limit: Int = Int.MAX_VALUE,
): List<Track> {
    if (limit <= 0) return emptyList()
    // 第 6.2 口全标签搜索：支持普通多关键词 + `标签:值` 字段限定（歌名/歌手/专辑/文件夹/文件名/格式/路径）
    val terms = parseTagQuery(query)
    val queryTokens = terms.mapNotNull { term ->
        val norm = normalizeSearchText(term.text)
        if (norm.isEmpty()) return@mapNotNull null
        val variants = norm.split(' ').filter { it.isNotEmpty() }.flatMap { queryVariants(it, provider) }.distinct()
        if (variants.isEmpty()) null else QueryToken(variants, term.restrictTo?.fieldIndex)
    }
    if (queryTokens.isEmpty()) return emptyList()

    val hits = ArrayList<ScoredTrack>()
    for (index in tracks.indices) {
        val track = tracks[index]
        val fields = arrayOf(
            searchField(track.title, provider),                    // 0 TITLE
            searchField(track.artist, provider),                   // 1 ARTIST
            searchField(track.album, provider),                    // 2 ALBUM
            searchField(folderOf(track.path), provider),           // 3 FOLDER
            searchField(fileNameStemOfPath(track.path).ifBlank { track.title }, provider), // 4 FILE_NAME
            searchField(track.format, provider),                   // 5 FORMAT
            searchField(track.path, provider),                     // 6 PATH
        )
        val score = scoreTrack(queryTokens, fields)
        if (score > 0) hits.add(ScoredTrack(index, track, score))
    }
    hits.sortWith(compareByDescending<ScoredTrack> { it.score }.thenBy { it.index })
    val capped = if (hits.size > limit) hits.subList(0, limit) else hits
    return capped.map { it.track }
}

/** 后台预热搜索键，避免首次输入时全库现算拼音。 */
internal fun warmLocalSearchKeys(tracks: List<Track>, provider: PinyinProvider = AndroidPinyinProvider) {
    for (track in tracks) {
        searchField(track.title, provider)
        searchField(track.artist, provider)
        searchField(track.album, provider)
        searchField(folderOf(track.path), provider)
        searchField(fileNameStemOfPath(track.path).ifBlank { track.title }, provider)
        searchField(track.format, provider)
        searchField(track.path, provider)
    }
}

// ---------------- 拼音 ----------------

internal data class PinyinResult(
    val compact: String,
    val initials: String,
)

internal interface PinyinProvider {
    /** 返回 null 表示文本里没有汉字 / 当前环境不支持拼音。 */
    fun transliterate(text: String): PinyinResult?
}

internal object AndroidPinyinProvider : PinyinProvider {
    private val lock = Any()

    private val transliterator: Transliterator? by lazy {
        if (Build.VERSION.SDK_INT >= 29) {
            runCatching { Transliterator.getInstance("Han-Latin") }.getOrNull()
        } else {
            null
        }
    }

    override fun transliterate(text: String): PinyinResult? {
        if (text.none(::isHan)) return null
        val device = transliterator
        if (Build.VERSION.SDK_INT >= 29 && device != null) {
            val raw = synchronized(lock) {
                runCatching { transliterateOnDevice(device, text) }.getOrNull()
            }
            val spaced = if (raw.isNullOrBlank()) "" else normalizePinyinSpaced(raw)
            if (spaced.isNotEmpty()) {
                val tokens = spaced.split(' ').filter { it.isNotEmpty() }
                val compact = tokens.joinToString("")
                if (compact.isNotEmpty()) {
                    val initials = tokens.joinToString("") { it.first().toString() }
                    return PinyinResult(compact, initials)
                }
            }
        }
        // 低版本 / Transliterator 不可用：回退现有 SectionKeys 的 ICU 首字母
        val initials = fallbackInitials(text)
        return if (initials.isNotEmpty()) PinyinResult("", initials) else null
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.Q)
    private fun transliterateOnDevice(device: Transliterator, text: String): String? =
        device.transliterate(text)

    private fun fallbackInitials(text: String): String = buildString {
        for (char in text) {
            when {
                char in 'a'..'z' -> append(char)
                char in 'A'..'Z' -> append(char.lowercaseChar())
                char in '0'..'9' -> append(char)
                isHan(char) -> {
                    val key = SectionKeys.of(char.toString())
                    if (key.length == 1 && key[0] in 'A'..'Z') append(key[0].lowercaseChar())
                }
            }
        }
    }
}

/** Han-Latin 输出带声调/空格：去音调、只留小写字母数字，并保留词间空格。 */
private fun normalizePinyinSpaced(raw: String): String {
    val folded = Normalizer.normalize(raw, Normalizer.Form.NFKD)
    val out = StringBuilder(folded.length)
    var needSpace = false
    for (char in folded) {
        val lower = when {
            char in 'A'..'Z' -> char.lowercaseChar()
            else -> char
        }
        when {
            char.category == CharCategory.NON_SPACING_MARK -> Unit
            lower in 'a'..'z' || lower in '0'..'9' -> {
                if (needSpace && out.isNotEmpty()) out.append(' ')
                out.append(lower)
                needSpace = false
            }
            else -> if (out.isNotEmpty()) needSpace = true
        }
    }
    return out.toString()
}

private fun isHan(char: Char): Boolean {
    val code = char.code
    return (code in 0x4E00..0x9FFF) ||
        (code in 0x3400..0x4DBF) ||
        (code in 0xF900..0xFAFF) ||
        (code in 0x20000..0x2FA1F)
}

// ---------------- 归一化与搜索键 ----------------

// 下标与 TrackSearchTag.fieldIndex 对齐：标题40 歌手30 专辑20 目录10 文件名15 格式9 路径5（原四字段权重不变）
private val FIELD_WEIGHTS = intArrayOf(40, 30, 20, 10, 15, 9, 5)

private const val MAX_KEY_CACHE = 4096
private const val MAX_PINYIN_CACHE = 4096

private data class ScoredTrack(val index: Int, val track: Track, val score: Int)
private data class QueryToken(val variants: List<String>, val fieldIndex: Int?)
private data class SearchField(val candidates: List<String>)

private data class FieldCacheKey(val provider: PinyinProvider, val text: String)

private val keyCacheLock = Any()

/** 字段文本 → 候选串 LRU；注意：命中率靠歌手/专辑/文件夹的高重复度。 */
private val keyCache = object : LinkedHashMap<FieldCacheKey, SearchField>(64, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<FieldCacheKey, SearchField>?): Boolean =
        size > MAX_KEY_CACHE
}

private val pinyinCacheLock = Any()
private val pinyinCache = object : LinkedHashMap<FieldCacheKey, String>(64, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<FieldCacheKey, String>?): Boolean =
        size > MAX_PINYIN_CACHE
}

private fun searchField(raw: String, provider: PinyinProvider): SearchField {
    if (raw.isBlank()) return EmptyField
    val normalized = normalizeSearchText(raw)
    if (normalized.isEmpty()) return EmptyField
    val key = FieldCacheKey(provider, normalized)
    synchronized(keyCacheLock) { keyCache[key] }?.let { return it }

    val tokens = normalized.split(' ').filter { it.isNotEmpty() }
    val compact = tokens.joinToString("")
    val candidates = ArrayList<String>(6).apply {
        add(normalized)
        if (compact != normalized) add(compact)
        if (tokens.size > 1) {
            val acronym = tokens.joinToString("") { it.first().toString() }
            if (acronym.length > 1) add(acronym)
        }
        val pinyin = pinyinFor(raw, provider)
        if (pinyin != null) {
            if (pinyin.compact.isNotEmpty()) add(pinyin.compact)
            if (pinyin.initials.length > 1) add(pinyin.initials)
        }
    }.distinct()
    val field = SearchField(candidates)
    synchronized(keyCacheLock) {
        keyCache[key] = field
    }
    return field
}

private val EmptyField = SearchField(emptyList())

/** 单字段拼音缓存：同一文本不重复走 ICU。 */
private fun pinyinFor(raw: String, provider: PinyinProvider): PinyinResult? {
    if (raw.none(::isHan)) return null
    val text = raw.trim()
    if (text.isEmpty()) return null
    val key = FieldCacheKey(provider, text)
    synchronized(pinyinCacheLock) { pinyinCache[key] }?.let { cached ->
        return if (cached.isEmpty()) null else decodePinyinCache(cached)
    }
    val computed = provider.transliterate(raw)
    val encoded = if (computed == null || computed.compact.isEmpty() && computed.initials.isEmpty()) {
        ""
    } else {
        computed.compact + "\u0001" + computed.initials
    }
    synchronized(pinyinCacheLock) {
        pinyinCache[key] = encoded
    }
    return computed
}

private fun decodePinyinCache(encoded: String): PinyinResult {
    val sep = encoded.indexOf('\u0001')
    if (sep < 0) return PinyinResult(encoded, "")
    return PinyinResult(encoded.substring(0, sep), encoded.substring(sep + 1))
}

private fun queryVariants(token: String, provider: PinyinProvider): List<String> {
    val variants = ArrayList<String>(3).apply { add(token) }
    if (token.any(::isHan)) {
        val pinyin = pinyinFor(token, provider)
        if (pinyin != null) {
            if (pinyin.compact.isNotEmpty()) variants.add(pinyin.compact)
            if (pinyin.initials.length > 1) variants.add(pinyin.initials)
        }
    }
    return variants.distinct()
}

private fun normalizeSearchText(input: String): String {
    if (input.isEmpty()) return ""
    val folded = Normalizer.normalize(input, Normalizer.Form.NFKD)
    val out = StringBuilder(folded.length)
    var needSpace = false
    for (char in folded) {
        val half = when {
            char == '\u3000' -> ' '
            char in '\uFF01'..'\uFF5E' -> (char.code - 0xFEE0).toChar()
            else -> char
        }
        if (half.category == CharCategory.NON_SPACING_MARK) continue
        val lower = half.lowercaseChar()
        if (lower.isLetterOrDigit()) {
            if (needSpace && out.isNotEmpty()) out.append(' ')
            out.append(lower)
            needSpace = false
        } else {
            needSpace = true
        }
    }
    return out.toString()
}

private fun folderOf(path: String): String {
    if (path.isBlank()) return ""
    val normalized = path.replace('\\', '/').trimEnd('/')
    val fileSlash = normalized.lastIndexOf('/')
    if (fileSlash <= 0) return ""
    val dir = normalized.substring(0, fileSlash)
    val parentSlash = dir.lastIndexOf('/')
    return if (parentSlash >= 0) dir.substring(parentSlash + 1) else dir
}

// ---------------- 匹配与打分 ----------------

private fun scoreTrack(tokens: List<QueryToken>, fields: Array<SearchField>): Int {
    var total = 0
    for (token in tokens) {
        var best = 0
        for (fieldIndex in fields.indices) {
            if (token.fieldIndex != null && fieldIndex != token.fieldIndex) continue
            val field = fields[fieldIndex]
            if (field.candidates.isEmpty()) continue
            val fieldWeight = FIELD_WEIGHTS[fieldIndex]
            for (candidate in field.candidates) {
                for (variant in token.variants) {
                    val quality = matchScore(variant, candidate)
                    if (quality > 0) {
                        val score = quality * 100 + fieldWeight
                        if (score > best) best = score
                    }
                }
            }
        }
        if (best == 0) return 0
        total += best
    }
    return total
}

private fun matchScore(query: String, candidate: String): Int {
    if (query.isEmpty() || candidate.isEmpty()) return 0
    if (query == candidate) return 100
    if (candidate.startsWith(query)) {
        return 82 - (candidate.length - query.length).coerceAtMost(10)
    }
    if (candidate.contains(query)) {
        return 62 - candidate.indexOf(query).coerceAtMost(10)
    }
    if (query.length < 2 || candidate.length < query.length) return 0
    val gaps = subsequenceGap(query, candidate) ?: return 0
    if (query.isAsciiToken()) {
        // 纯 ASCII 子序列容易误伤：要求首字一致，且跳字不超过 query 长度
        if (query[0] != candidate[0]) return 0
        if (gaps > maxOf(1, query.length)) return 0
    }
    return (34 - gaps.coerceAtMost(24)).coerceAtLeast(1)
}

/** 返回子序列匹配跨度的未匹配字符数；不匹配返回 null。 */
private fun subsequenceGap(query: String, candidate: String): Int? {
    var qi = 0
    var start = -1
    var end = -1
    for (i in candidate.indices) {
        if (qi < query.length && candidate[i] == query[qi]) {
            if (start < 0) start = i
            end = i
            qi += 1
        }
    }
    if (qi != query.length || start < 0 || end < 0) return null
    return (end - start + 1) - query.length
}

private fun String.isAsciiToken(): Boolean = isNotEmpty() && all { it in 'a'..'z' || it in '0'..'9' }
