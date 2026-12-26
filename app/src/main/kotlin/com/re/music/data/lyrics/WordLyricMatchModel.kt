package com.re.music.data.lyrics

/**
 * 跨源逐字歌词「严匹配」纯 JVM 判定模型（v1.0.121）。
 *
 * 跨源补齐逐字歌词最大的风险是**换错版本**（录音室版歌词安到 Live 版或翻唱版上导致全程错位）。
 * 相比普通歌词兜底用的宽松 `contains` 匹配，这里强制：
 * 1. 基础标题去标点括号后完全相等（不用子串包含，防《晴天》配《晴天娃娃》）；
 * 2. Live / 现场 / 不插电 / 伴奏 / Remix / DJ 等版本标签集合两边完全一致（防 Live 歌词配录音室）；
 * 3. 时长差 ≤ 6 秒（双方时长已知时；即便括号写法的 Live 漏识别，6 秒时长闸也会拦下现场长版）；
 * 4. 双方歌手都明确时，拆分合唱名单后必须有交集（避免把原唱版歌词配给翻唱歌手）。
 */
object WordLyricMatchModel {

    const val MAX_DURATION_DIFF_MS = 6_000L

    private val BRACKET_REGEX = Regex("""[（(\[【][^）)\]】]*[）)\]】]""")
    private val PUNCT_REGEX = Regex("""[\s\-_·'’""“”，,.。!！:：;；/\\&+~～?!？#《》〈〉]+""")
    private val ARTIST_SPLIT_REGEX = Regex("""[/、,&，;；|]|\bfeat\.?\b|\bft\.?\b""", RegexOption.IGNORE_CASE)
    private val UNKNOWN_ARTISTS = setOf("未知", "未知歌手", "未知艺术家", "unknown", "<unknown>", "各种歌手")

    private val VERSION_PATTERNS = listOf(
        "live" to Regex("""(\blive\b|现场|演唱会|live版)""", RegexOption.IGNORE_CASE),
        "acoustic" to Regex("""(\bacoustic\b|不插电|清唱)""", RegexOption.IGNORE_CASE),
        "instrumental" to Regex("""(\binstrumental\b|伴奏版|纯音乐)""", RegexOption.IGNORE_CASE),
        "remix" to Regex("""(\bremix\b|混音版)""", RegexOption.IGNORE_CASE),
        "dj" to Regex("""(\bdj\b|dj版)""", RegexOption.IGNORE_CASE),
    )

    fun normalizeTitle(raw: String): String =
        raw.replace(BRACKET_REGEX, "")
            .lowercase()
            .replace(PUNCT_REGEX, "")
            .trim()

    fun versionTags(raw: String): Set<String> =
        VERSION_PATTERNS.filter { (_, regex) -> regex.containsMatchIn(raw) }.map { it.first }.toSet()

    fun artistTokens(raw: String): Set<String> {
        val base = raw.trim()
        if (base.isEmpty() || base.lowercase() in UNKNOWN_ARTISTS) return emptySet()
        return base.split(ARTIST_SPLIT_REGEX)
            .map { seg ->
                seg.replace(BRACKET_REGEX, "")
                    .lowercase()
                    .replace(PUNCT_REGEX, "")
                    .trim()
            }
            .filter { it.isNotEmpty() && it !in UNKNOWN_ARTISTS }
            .toSet()
    }

    fun isStrictMatch(
        originTitle: String,
        originArtist: String,
        originDurationMs: Long,
        candTitle: String,
        candArtist: String,
        candDurationMs: Long,
    ): Boolean {
        val aTitle = normalizeTitle(originTitle)
        val bTitle = normalizeTitle(candTitle)
        if (aTitle.isEmpty() || bTitle.isEmpty() || aTitle != bTitle) return false
        if (versionTags(originTitle) != versionTags(candTitle)) return false

        if (originDurationMs > 0L && candDurationMs > 0L) {
            if (kotlin.math.abs(originDurationMs - candDurationMs) > MAX_DURATION_DIFF_MS) return false
        }

        val aArtists = artistTokens(originArtist)
        val bArtists = artistTokens(candArtist)
        if (aArtists.isNotEmpty() && bArtists.isNotEmpty()) {
            val overlap = aArtists.any { a ->
                bArtists.any { b ->
                    a == b || (a.length >= 2 && b.contains(a)) || (b.length >= 2 && a.contains(b))
                }
            }
            if (!overlap) return false
        }
        return true
    }

    /**
     * 判断一份歌词是否「真的具备可用的整首逐字」：
     * 至少 3 行通过 [LyricWordTiming.hasReliableWordTiming]，且占有效总行数 ≥30%，
     * 防止只有开头制作人/作词行带词时间就被误判为整首逐字。
     */
    fun hasUsableWordTiming(lines: List<LyricLine>): Boolean {
        if (lines.isEmpty()) return false
        val reliable = lines.count { LyricWordTiming.hasReliableWordTiming(it) }
        return reliable >= 3 && reliable * 10 >= lines.size * 3
    }
}
