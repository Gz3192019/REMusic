package com.re.music.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** 一行歌词。 */
data class LyricLine(val timeMs: Long, val text: String)

/**
 * 同名 .lrc 歌词解析。
 *
 * 只认最常见的两种行：`[mm:ss]词` 和 `[mm:ss.mmm]`，多时间标签按同一句拆开。
 * 没有 .lrc 就返回空列表，播放页据此隐藏歌词区，不编造内容。
 */
object LyricsLoader {

    /**
     * LRC 时间标签。提成常量只编译一次——每次切歌都会走 [parseText]，
     * 原来写在函数体里等于每首歌都重新编译一次正则。
     */
    private val TIME_TAG = Regex("""\[(\d{1,2}):(\d{1,2})(?:\.(\d{1,3}))?]""")

    suspend fun load(context: Context, path: String): List<LyricLine> {
        if (path.isBlank()) return emptyList()
        val lrc = File(path.substringBeforeLast('.') + ".lrc")
        if (!lrc.isFile) return emptyList()
        return withContext(Dispatchers.IO) {
            runCatching { parse(lrc.readText()) }.getOrDefault(emptyList())
        }
    }

    internal fun parse(raw: String): List<LyricLine> = parseText(raw)

    /** 在线歌词（接口直接给 LRC 文本）也走这一套解析。 */
    fun parseText(raw: String): List<LyricLine> {
        val lines = mutableListOf<LyricLine>()
        raw.lineSequence().forEach { line ->
            val tags = TIME_TAG.findAll(line).toList()
            if (tags.isEmpty()) return@forEach
            val text = line.substring(tags.last().range.last + 1).trim()
            if (text.isEmpty()) return@forEach
            tags.forEach { tag ->
                val min = tag.groupValues[1].toLong()
                val sec = tag.groupValues[2].toLong()
                val frac = tag.groupValues[3]
                val millis = when (frac.length) {
                    0 -> 0L
                    1 -> frac.toLong() * 100
                    2 -> frac.toLong() * 10
                    else -> frac.take(3).toLong()
                }
                lines += LyricLine(min * 60_000 + sec * 1000 + millis, text)
            }
        }
        return lines.sortedBy { it.timeMs }
    }
}
