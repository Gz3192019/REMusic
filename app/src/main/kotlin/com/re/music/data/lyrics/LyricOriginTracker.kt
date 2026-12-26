package com.re.music.data.lyrics

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * 当前歌词来源标注（v1.0.121，用于歌词页底部小字提示「酷狗 · 逐字歌词」等）。
 *
 * 用歌词首尾行时间+总行数做轻量指纹，防止切歌瞬间或预取命中时把上一首的来源名贴到新歌词上。
 */
object LyricOriginTracker {

    var sourceLabel by mutableStateOf("")
        private set

    var isWord by mutableStateOf(false)
        private set

    private var fingerprint by mutableIntStateOf(0)
    private var hasPublished by mutableStateOf(false)

    private fun fingerprintOf(lines: List<LyricLine>): Int {
        if (lines.isEmpty()) return 0
        var h = lines.size * 31
        h = 31 * h + (lines.firstOrNull()?.timeMs ?: 0L).hashCode()
        h = 31 * h + (lines.getOrNull(1)?.timeMs ?: 0L).hashCode()
        h = 31 * h + (lines.lastOrNull()?.timeMs ?: 0L).hashCode()
        return h
    }

    fun publish(lines: List<LyricLine>, sourceLabel: String, isWord: Boolean) {
        this.sourceLabel = sourceLabel.trim()
        this.isWord = isWord
        this.fingerprint = fingerprintOf(lines)
        this.hasPublished = true
    }

    fun clear() {
        sourceLabel = ""
        isWord = false
        hasPublished = false
        fingerprint = 0
    }

    /** 歌词页底部展示文案；指纹不匹配或内容不符时退化为仅标注「逐字/逐行歌词」，绝不串上一首来源名。 */
    fun displayText(lines: List<LyricLine>): String {
        if (lines.isEmpty()) return ""
        val realWord = lines.any { it.words.isNotEmpty() }
        val sameEntry = hasPublished && fingerprint == fingerprintOf(lines)
        val wordKind = if (realWord) "逐字歌词" else "逐行歌词"
        val src = if (sameEntry && sourceLabel.isNotBlank()) sourceLabel else ""
        return if (src.isNotEmpty()) "$src · $wordKind" else wordKind
    }
}
