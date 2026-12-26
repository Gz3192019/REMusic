package com.re.music.data.lyrics

import kotlin.math.roundToInt

/**
 * 逐字歌词「按真实词级时间戳填色」的纯 JVM 计算模型（v1.0.120）。
 *
 * 重做原因（v1.0.11 lab16 当年错位的根因）：
 * 1. 旧实现先用 `Σword.text.length / line.text.length` 算一个比例，再去切 `text.substring(0, litCount)`；
 *    词文本首尾空格、标点合并差异导致分子分母口径不一致，越唱越滞后。
 * 2. 无 `words` 的普通逐行 LRC 也按「整行时间（含句尾到下一行前的间奏空白）× 总字数」均分假上色，
 *    拖长音、快嘴、句间停顿全对不上。
 *
 * 本实现的铁律：
 * - 先用 `mapWordCharSpans` 在**原行文本**里找到每个词的真实字符区间 `[start, end)`，点亮直接作用于下标区间，不做字数比例换算；
 * - 词与词之间的换气空隙，`litCharEnd` **停在上一词的末尾**（不随整行时间偷跑）；
 * - 只有处于当前词 `[timeStartMs, timeEndMs)` 内时，才在这**一个词的区间内部**插值（误差上限 = 一个词时长）；
 * - `hasReliableWordTiming` 不通过（无词级时间、映射成功率过低、覆盖字符过少）一律返回 false，UI 回退整行高亮绝不假逐字。
 */
object LyricWordTiming {

    data class WordCharSpan(
        val start: Int,
        val end: Int,
        val timeStartMs: Long,
        val timeEndMs: Long,
    )

    /**
     * 把 `words` 依次对齐到 [text] 的真实字符区间（`[start, end)`，不含被合并进词文本的首尾空格）。
     * 用游标顺序向后匹配（忽略大小写兜底），支持英文词间空格、标点与重复词，匹配不上的词跳过不硬凑。
     */
    fun mapWordCharSpans(text: String, words: List<LyricWord>): List<WordCharSpan> {
        if (text.isEmpty() || words.isEmpty()) return emptyList()
        val out = ArrayList<WordCharSpan>(words.size)
        var cursor = 0
        for (w in words) {
            val key = w.text.trim()
            if (key.isEmpty()) continue
            val endTime = if (w.endMs > w.startMs) w.endMs else w.startMs + 1L
            var idx = text.indexOf(key, cursor)
            if (idx < 0) idx = text.indexOf(key, cursor, ignoreCase = true)
            if (idx < 0) idx = text.indexOf(key)
            if (idx < 0) idx = text.indexOf(key, ignoreCase = true)
            if (idx < 0 || idx + key.length > text.length) continue
            val endIdx = idx + key.length
            out.add(WordCharSpan(start = idx, end = endIdx, timeStartMs = w.startMs, timeEndMs = endTime))
            cursor = endIdx
        }
        // 保留 words 的时间顺序（通常即原文顺序）；若有乱序/重叠，下游 litCharEnd 用 maxOf 保证前缀只增不减
        return out
    }

    /**
     * 判断该行是否有足够可靠的真实逐字时间可以启用逐字填色。
     * 校验映射成功率、原文非空白字符覆盖率以及行起点偏差，残缺 YRC 不会半途启用。
     */
    fun hasReliableWordTiming(line: LyricLine): Boolean {
        if (line.words.isEmpty() || line.text.isBlank()) return false
        val spans = mapWordCharSpans(line.text, line.words)
        if (spans.isEmpty()) return false
        if (spans.size * 5 < line.words.size * 3) return false // 映射成功率 < 60%

        val nonBlankTotal = line.text.count { !it.isWhitespace() }
        if (nonBlankTotal == 0) return false
        val coveredChars = spans.sumOf { s ->
            line.text.substring(s.start.coerceIn(0, line.text.length), s.end.coerceIn(s.start, line.text.length))
                .count { !it.isWhitespace() }
        }
        if (coveredChars * 10 < nonBlankTotal * 4) return false // 原文非空白字符覆盖 < 40%

        val firstStart = spans.minOf { it.timeStartMs }
        if (firstStart < line.timeMs - 2_500L) return false // 首词早于行头 2.5s 以上，时间轴口径不一致
        if (!spans.zipWithNext().all { (a, b) -> b.timeStartMs >= a.timeStartMs }) return false // 时间必须单调递增
        return spans.last().timeEndMs > line.timeMs
    }

    /**
     * 计算 [positionMs] 时刻已唱前缀的字符结束下标 `litEnd`（点亮 `text[0 until litEnd]`）。
     *
     * - 尚未开口：`0`（或首个词之前非空白的未唱部分不亮，统一从 0 起）；
     * - 词间换气空隙：停在上一词末尾 `span.end`，不偷跑；
     * - 词内演唱中：仅在该词 `[start, end)` 内按时间线性分配字符下标。
     */
    fun litCharEnd(text: String, spans: List<WordCharSpan>, positionMs: Long): Int {
        if (text.isEmpty() || spans.isEmpty()) return 0
        var lit = 0
        for (s in spans) {
            if (positionMs >= s.timeEndMs) {
                lit = s.end
                continue
            }
            if (positionMs <= s.timeStartMs) {
                // 词间空隙：保持上一词末尾边界，绝不偷跑下一词
                return lit.coerceIn(0, text.length)
            }
            val dur = (s.timeEndMs - s.timeStartMs).coerceAtLeast(1L)
            val frac = ((positionMs - s.timeStartMs).toFloat() / dur).coerceIn(0f, 1f)
            val charsInWord = (s.end - s.start).coerceAtLeast(0)
            val inside = s.start + (charsInWord * frac).roundToInt()
            return maxOf(lit, inside).coerceIn(0, text.length)
        }
        return lit.coerceIn(0, text.length)
    }

    /**
     * 网易云同时返回 YRC（逐字）与 LRC（逐行）时是否采用 YRC：
     * 要求至少一半以上的行带词级时间、且行数覆盖不低于 LRC 的 60%，防止残缺逐字文件造成歌词大面积丢失或半首有半首无。
     */
    fun shouldUseYrc(yrcLines: List<LyricLine>, lrcLines: List<LyricLine>): Boolean {
        if (yrcLines.isEmpty()) return false
        if (lrcLines.isEmpty()) return true
        val yTotal = yrcLines.size
        val yWordLines = yrcLines.count { hasReliableWordTiming(it) }
        if (yWordLines < maxOf(4, (yTotal * 0.5f).toInt())) return false
        return yTotal * 10 >= lrcLines.size * 6
    }

    /** 将独立返回的翻译 LRC（如网易云 tlyric）按时间戳（±100ms 容差）补到尚无翻译的行上，保留原翻译不覆盖。 */
    fun mergeTranslationLines(base: List<LyricLine>, tlyricLines: List<LyricLine>): List<LyricLine> {
        if (base.isEmpty() || tlyricLines.isEmpty()) return base
        val candidates = tlyricLines.filter { !it.text.isNullOrBlank() }
        if (candidates.isEmpty()) return base
        return base.map { line ->
            if (!line.translation.isNullOrBlank()) return@map line
            val match = candidates.firstOrNull { kotlin.math.abs(it.timeMs - line.timeMs) <= 100L }
            if (match != null) line.copy(translation = match.text.trim()) else line
        }
    }
}
