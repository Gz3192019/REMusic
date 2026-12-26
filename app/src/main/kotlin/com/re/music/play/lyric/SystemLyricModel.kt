package com.re.music.play.lyric

import com.re.music.data.lyrics.LyricLine
import kotlin.math.abs

/**
 * 超级岛歌词与状态栏歌词共用的纯 JVM 计算模型。
 *
 * 独立成无 Android 依赖的纯对象，方便 JUnit 直接验证切分、行号定位、长句滚动窗口与节流逻辑。
 * 超级岛 Focus 通知的更新频率受 SystemUI 性能约束，这里用「最小发送间隔 + key 去重 + 长句窗口位移」
 * 兼顾可见流畅度与系统负载。
 */
object SystemLyricModel {

    /** 大岛左右两段文本。 */
    data class IslandSplit(val left: String, val right: String)

    /** 状态栏歌词当前主行与副行（副行优先当前行翻译，其次下一句主文本）。 */
    data class StatusBarText(val primary: String, val secondary: String)

    /** 默认最小 Focus 刷新间隔（毫秒），避免 SystemUI 高频重排闪烁或掉帧。 */
    const val DEFAULT_ISLAND_INTERVAL_MS = 1_500L

    /** 当前行定位提前量（毫秒），抵消音频解码到扬声器输出的微小缓冲延迟。 */
    const val LINE_LEAD_MS = 80L

    /** 字符显示宽度权重：空白 0，中日韩全角字符 2，其余 1。 */
    fun charWeight(char: Char): Int {
        if (char.isWhitespace()) return 0
        val code = char.code
        return when {
            code in 0x1100..0x115F -> 2
            code in 0x2E80..0xA4CF && code != 0x303F -> 2
            code in 0xAC00..0xD7A3 -> 2
            code in 0xF900..0xFAFF -> 2
            code in 0xFE30..0xFE6F -> 2
            code in 0xFF00..0xFFEF -> 2
            code in 0x20000..0x2FA1F -> 2
            else -> 1
        }
    }

    fun weightOf(text: String): Int = text.sumOf(::charWeight)

    fun weightForCharacters(characters: Int): Int = characters.coerceAtLeast(1) * 2

    /** 按显示权重截取前 N 个权重单位（尽量在最近的空白处收尾，避免英文单词从中间断开）。 */
    fun takeByWeight(text: String, maxWeight: Int): String {
        val normalized = text.trim()
        if (normalized.isEmpty() || maxWeight <= 0) return ""
        var weight = 0
        var end = 0
        var lastSpaceEnd = -1
        for ((index, ch) in normalized.withIndex()) {
            val next = weight + charWeight(ch)
            if (next > maxWeight) break
            weight = next
            end = index + 1
            if (ch.isWhitespace()) lastSpaceEnd = end
        }
        val usedWeight = weightOf(normalized.substring(0, end))
        // 若截断处落在英文单词中间且后面还有内容，优先回退到最近空格（整句太短或纯中文无空格则保留原截断）
        if (lastSpaceEnd > 0 && end < normalized.length) {
            val nextChar = normalized[end]
            val prevChar = normalized[end - 1]
            if (!prevChar.isWhitespace() && !nextChar.isWhitespace() &&
                charWeight(prevChar) == 1 && charWeight(nextChar) == 1 && lastSpaceEnd >= (usedWeight / 2).coerceAtLeast(4)
            ) {
                return normalized.substring(0, lastSpaceEnd).trim()
            }
        }
        return normalized.substring(0, end).trim()
    }

    private fun isSplitBreak(ch: Char): Boolean =
        ch.isWhitespace() || ch in "，。！？、；：,.!?;:|/·—…-"

    /**
     * 把一句歌词按左右两栏权重做平衡切分，并在得分相近时优先在空格或标点处断开。
     * 若整句超出左右总容量，返回 `null` 由调用方走 [windowForLine] 做随播放进度滚动的窗口截取。
     */
    fun splitBalanced(text: String, leftMaxWeight: Int, rightMaxWeight: Int): IslandSplit? {
        val chars = text.trim().toList()
        if (chars.isEmpty()) return IslandSplit("", "")
        var best: Triple<Int, Int, Int>? = null // (score, splitIndex, endIndex)
        val totalWeight = chars.sumOf { charWeight(it) }
        if (totalWeight > leftMaxWeight + rightMaxWeight) return null

        for (endIndex in chars.size downTo 1) {
            for (splitIndex in 1 until endIndex) {
                val left = chars.subList(0, splitIndex).joinToString("").trim()
                val right = chars.subList(splitIndex, endIndex).joinToString("").trim()
                if (left.isEmpty() && right.isEmpty()) continue
                val lw = weightOf(left)
                val rw = weightOf(right)
                if (lw > leftMaxWeight || rw > rightMaxWeight) continue
                // 左右视觉权重按 1:1 平衡；断开位置优先空格/标点；优先包含更多原句内容
                val breakBonus = when {
                    splitIndex < chars.size && isSplitBreak(chars[splitIndex - 1]) -> 0
                    splitIndex < chars.size && isSplitBreak(chars[splitIndex]) -> 2
                    else -> 18
                }
                val leftBias = if (lw >= rw) 1 else 4
                val score = abs(lw - rw) * 10 + (leftMaxWeight + rightMaxWeight - lw - rw) * 2 +
                    (chars.size - endIndex) * 24 + breakBonus + leftBias
                if (best == null || score < best.first) {
                    best = Triple(score, splitIndex, endIndex)
                }
            }
        }
        val found = best ?: return null
        return IslandSplit(
            left = chars.subList(0, found.second).joinToString("").trim(),
            right = chars.subList(found.second, found.third).joinToString("").trim(),
        )
    }

    /**
     * 超宽长句滚动窗口：按当前句的演唱进度 [lineProgress]（0..1）在总文本上平移左右两栏窗口，
     * 使长句不必依赖系统跑马灯也能逐步展示后半段。句尾留出一点余量避免末字被截。
     */
    fun windowForLine(
        text: String,
        leftMaxWeight: Int,
        rightMaxWeight: Int,
        lineProgress: Float,
    ): IslandSplit {
        val normalized = text.trim()
        if (normalized.isEmpty()) return IslandSplit("♪", "")
        val leftBudget = leftMaxWeight.coerceAtLeast(2)
        val rightBudget = rightMaxWeight.coerceAtLeast(2)
        splitBalanced(normalized, leftBudget, rightBudget)?.let { return it }

        val chars = normalized.toList()
        val totalWeight = weightOf(normalized).coerceAtLeast(1)
        val windowBudget = (leftBudget + rightBudget).coerceAtLeast(4)
        val maxStartWeight = (totalWeight - windowBudget).coerceAtLeast(0)
        val startTargetWeight = (maxStartWeight * lineProgress.coerceIn(0f, 1f)).toInt()

        var acc = 0
        var startIdx = 0
        for (i in chars.indices) {
            if (acc >= startTargetWeight) {
                startIdx = i
                break
            }
            acc += charWeight(chars[i])
            startIdx = i + 1
        }
        // 左栏终点：从 startIdx 往后累计不超过 leftBudget 权重
        var leftAcc = 0
        var leftEndIdx = startIdx
        for (i in startIdx until chars.size) {
            val next = leftAcc + charWeight(chars[i])
            if (next > leftBudget) break
            leftAcc = next
            leftEndIdx = i + 1
        }
        // 右栏终点：接着左栏往后累计不超过 rightBudget 权重
        var rightAcc = 0
        var rightEndIdx = leftEndIdx
        for (i in leftEndIdx until chars.size) {
            val next = rightAcc + charWeight(chars[i])
            if (next > rightBudget) break
            rightAcc = next
            rightEndIdx = i + 1
        }

        val left = chars.subList(startIdx, leftEndIdx).joinToString("").trim()
        val right = chars.subList(leftEndIdx, rightEndIdx).joinToString("").trim()
        return IslandSplit(left.ifBlank { "♪" }, right)
    }

    /** 按最大权重取字符串末尾片段（用于长句左栏承接上文）。 */
    fun takeLastByWeight(text: String, maxWeight: Int): String {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || maxWeight <= 0) return ""
        var weight = 0
        var start = trimmed.length
        for (i in trimmed.lastIndex downTo 0) {
            val next = weight + charWeight(trimmed[i])
            if (next > maxWeight) break
            weight = next
            start = i
        }
        return trimmed.substring(start).trimStart()
    }

    /**
     * 大岛文本计算入口：优先平衡切分整句；整句超宽时按行内进度滚动窗口。
     *
     * @param showLeftCover 左栏是否带封面图（带封面时左栏可用宽度略收窄）
     */
    fun buildIslandSplit(
        lyricText: String,
        showLeftCover: Boolean,
        lineProgress: Float,
        leftChars: Int = 8,
        rightChars: Int = 7,
    ): IslandSplit {
        val leftWeight = weightForCharacters(if (showLeftCover) (leftChars - 2).coerceAtLeast(4) else leftChars)
        val rightWeight = weightForCharacters(rightChars)
        val balanced = splitBalanced(lyricText, leftWeight, rightWeight)
        if (balanced != null) return balanced
        return windowForLine(lyricText, leftWeight, rightWeight, lineProgress)
    }

    /**
     * 当前演唱行索引：前奏（第一句之前）返回 -1；空歌词也返回 -1。
     * 使用二分查找，支持超大 LRC 列表。
     */
    fun currentLineIndex(lines: List<LyricLine>, positionMs: Long, leadMs: Long = LINE_LEAD_MS): Int {
        if (lines.isEmpty()) return -1
        val effectivePos = positionMs + leadMs.coerceAtLeast(0L)
        if (effectivePos < lines.first().timeMs) return -1
        var lo = 0
        var hi = lines.lastIndex
        var ans = 0
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (lines[mid].timeMs <= effectivePos) {
                ans = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return ans
    }

    /**
     * 计算状态栏主/副行文本。
     * 无歌词或前奏时主行显示「歌名 · 歌手」（或纯歌名），副行为空；演唱中按 [showSecondary] 决定是否给副行。
     */
    fun statusBarText(
        trackTitle: String,
        trackArtist: String,
        lines: List<LyricLine>,
        index: Int,
        showSecondary: Boolean,
    ): StatusBarText {
        val fallbackTitle = trackTitle.ifBlank { "♪" }
        if (lines.isEmpty() || index !in lines.indices) {
            val artistPart = trackArtist.trim().takeIf { it.isNotBlank() && it != "未知歌手" }
            val sub = artistPart ?: ""
            return StatusBarText(primary = fallbackTitle, secondary = sub)
        }
        val current = lines[index]
        val primary = current.text.trim().ifBlank { fallbackTitle }
        if (!showSecondary) return StatusBarText(primary = primary, secondary = "")
        val translation = current.translation?.trim().orEmpty()
        if (translation.isNotBlank() && translation != primary) {
            return StatusBarText(primary = primary, secondary = translation)
        }
        // 下一句非空文本（最多预看一行）
        for (i in (index + 1) until minOf(lines.size, index + 4)) {
            val next = lines[i].text.trim()
            if (next.isNotBlank()) return StatusBarText(primary = primary, secondary = next)
        }
        return StatusBarText(primary = primary, secondary = "")
    }

    fun clampProgress(positionMs: Long, durationMs: Long): Int {
        if (durationMs <= 0L) return 0
        return ((positionMs.coerceIn(0L, durationMs) * 100L) / durationMs).toInt().coerceIn(0, 100)
    }

    fun lineProgress(positionMs: Long, line: LyricLine?): Float {
        if (line == null) return 0f
        val span = (line.endMs - line.timeMs).takeIf { it > 0L } ?: 4_000L
        return ((positionMs - line.timeMs).toFloat() / span.toFloat()).coerceIn(0f, 1f)
    }

    fun hexColor(argb: Int): String = "#FF%06X".format(0xFFFFFF and argb)

    /**
     * 超级岛窗口水平坐标（统一以 Gravity.TOP | Gravity.START 为基准）：
     * align 0=靠左、1=居中、2=靠右；结果限制窗口至少有 1/3 留在屏幕内，防止滑杆拉飞后找不到歌词。
     */
    fun computeWindowX(
        screenWidthPx: Int,
        windowWidthPx: Int,
        align: Int,
        marginPx: Int,
        offsetPx: Int,
    ): Int {
        if (screenWidthPx <= 0 || windowWidthPx <= 0) return 0
        val base = when (align.coerceIn(0, 2)) {
            0 -> marginPx
            2 -> screenWidthPx - windowWidthPx - marginPx
            else -> (screenWidthPx - windowWidthPx) / 2
        }
        val minX = -windowWidthPx / 3
        val maxX = (screenWidthPx - windowWidthPx / 3).coerceAtLeast(minX)
        return (base + offsetPx).coerceIn(minX, maxX)
    }

    /** 桌面歌词行内跟唱进度：优先按逐字时间戳精确插值，普通 LRC 回落线性进度。 */
    fun karaokeProgress(line: LyricLine?, positionMs: Long): Float {
        if (line == null) return 0f
        val words = line.words
        if (words.isEmpty()) return lineProgress(positionMs, line)
        val totalWeight = words.sumOf { w -> (w.endMs - w.startMs).coerceAtLeast(1L) }.toFloat()
        if (totalWeight <= 0f) return lineProgress(positionMs, line)
        var sungWeight = 0f
        for (w in words) {
            val span = (w.endMs - w.startMs).coerceAtLeast(1L)
            when {
                positionMs >= w.endMs -> sungWeight += span
                positionMs <= w.startMs -> Unit
                else -> sungWeight += span * ((positionMs - w.startMs).toFloat() / span.toFloat())
            }
        }
        return (sungWeight / totalWeight).coerceIn(0f, 1f)
    }

    /** 桌面歌词双行文本：主行当前句（前奏/无词显示歌名），副行优先翻译其次下一句、末行回落歌手。 */
    fun desktopLyricText(
        trackTitle: String,
        trackArtist: String,
        lines: List<LyricLine>,
        index: Int,
        positionMs: Long,
        showSecondary: Boolean,
    ): Pair<String, String> {
        val current = if (index in lines.indices) lines[index] else null
        val primary = current?.text?.trim().orEmpty().ifBlank { trackTitle }
        if (!showSecondary) return primary to ""
        val secondary = when {
            current != null && !current.translation.isNullOrBlank() -> current.translation.trim()
            index >= 0 -> lines.getOrNull(index + 1)?.text?.trim().orEmpty().ifBlank { trackArtist }
            positionMs >= 0L -> lines.firstOrNull()?.text?.trim().orEmpty().ifBlank { trackArtist }
            else -> trackArtist
        }
        return primary to secondary
    }
}
