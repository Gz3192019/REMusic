package com.re.music.data

import android.content.Context
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 逐字时间：`<mm:ss.xx>` 增强 LRC 才有的粒度，没有就留空走整行插值。
 *
 * `@Immutable` 是给 Compose 看的：`List` 字段默认被当成不稳定类型，
 * 持有它的 Composable 无法跳过重组；歌词页逐字点亮时每帧都会推进进度，
 * 不标的话未变化的行也会跟着重组一遍。
 */
@Immutable
data class LyricWord(val text: String, val startMs: Long, val endMs: Long)

/**
 * 一行歌词（lab8 起带翻译与行尾时间）。
 *
 * `translation` 来自同时间戳的第二条文本——双语 LRC 最常见的写法就是
 * `[00:12.00]原文` 紧跟一条 `[00:12.00]译文`，以前被去重逻辑整段吞掉。
 * `endMs` 是下一行的起始时间，用来给「逐字点亮」算插值；`words` 有值时按词推进。
 */
@Immutable
data class LyricLine(
    val timeMs: Long,
    val text: String,
    val translation: String? = null,
    val endMs: Long = timeMs,
    val words: List<LyricWord> = emptyList(),
) {
    /** 这一行的演唱时长，最少按 800ms 算，免得短句瞬间全亮。 */
    val spanMs: Long get() = (endMs - timeMs).takeIf { it > 0 } ?: 800L
}

/**
 * 歌词解析（lab8 重写）。
 *
 * 相比旧版只认 `[mm:ss.mmm]词`，现在多认这些：
 * - `[ti:]` `[ar:]` `[al:]` `[by:]` `[offset:±N]` 等元信息标签（旧版会把带时间的行漏出来）；
 * - 同一时间戳的第二条文本当翻译，不再按重复行丢掉；
 * - 增强 LRC 的逐字标签 `<mm:ss.xx>`，解成 [LyricWord]；
 * - 一行多个时间标签、一行里塞多句（`\n`）都拆开。
 */
object LyricsLoader {

    private val TIME_TAG = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    private val WORD_TAG = Regex("""<(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?>""")
    private val OFFSET_TAG = Regex("""\[offset:\s*([+-]?\d+)]""", RegexOption.IGNORE_CASE)
    private val META_TAG = Regex("""^\[[a-zA-Z]+:.*]$""")

    suspend fun load(
        context: Context,
        path: String,
        title: String = "",
        artist: String = "",
    ): List<LyricLine> {
        if (path.isBlank()) return emptyList()
        return withContext(Dispatchers.IO) {
            // 同目录同名 .lrc，找不到就按「歌手 - 歌名」/「歌名」做变体匹配
            val sidecar = findLocalLrc(path, title, artist)
                ?.let { lrc -> runCatching { parse(lrc.readText()) }.getOrDefault(emptyList()) }
                .orEmpty()
            // v1.0.87：旁挂 .lrc 之外再读音频内嵌歌词；两份都有时优先时间轴更全的那份
            val embedded = EmbeddedLyricsExtractor.extract(path)
                ?.let { raw -> runCatching { parse(raw) }.getOrDefault(emptyList()) }
                .orEmpty()
            chooseRicherLyrics(sidecar, embedded)
        }
    }

    /**
     * 旁挂 .lrc 与内嵌歌词都拿到时选信息更全的一份：
     * 先比带词级时间的行数（逐字/逐词歌词更值钱），再比总行数；完全打平保持旁挂优先。
     */
    internal fun chooseRicherLyrics(sidecar: List<LyricLine>, embedded: List<LyricLine>): List<LyricLine> {
        if (sidecar.isEmpty()) return embedded
        if (embedded.isEmpty()) return sidecar
        val sidecarWords = sidecar.count { it.words.isNotEmpty() }
        val embeddedWords = embedded.count { it.words.isNotEmpty() }
        return when {
            embeddedWords > sidecarWords -> embedded
            embeddedWords < sidecarWords -> sidecar
            embedded.size > sidecar.size -> embedded
            else -> sidecar
        }
    }

    /**
     * 在同目录找同名 .lrc，找不到就按「歌手 - 歌名」/「歌名」做变体匹配。
     *
     * 很多下载包的歌词文件并不跟音频完全同名（比如歌名带「(Live)」、歌手前后缀、
     * 全半角差异），单靠 `path 换后缀` 会漏。这里在同一目录下的 .lrc 里挑「文件名含歌名」
     * 且「长度差最小」的那个，宁可多匹配，也不要只认死一个名字。
     */
    private fun findLocalLrc(path: String, title: String, artist: String): File? {
        val dir = File(path).parentFile ?: return null
        // 精确同名
        val exact = File(path.substringBeforeLast('.') + ".lrc")
        if (exact.isFile) return exact
        // 变体：目录下所有 .lrc，按文件名是否含歌名/歌手打分
        val candidates = dir.listFiles { f -> f.isFile && f.extension.equals("lrc", ignoreCase = true) }
            ?: return null
        if (candidates.isEmpty()) return null

        val t = title.trim()
        val a = artist.trim()
        if (t.isBlank() && a.isBlank()) return null

        fun scoreName(name: String): Int {
            val base = name.substringBeforeLast('.').trim()
            if (base.isEmpty()) return Int.MAX_VALUE
            val hasTitle = t.isNotBlank() && base.contains(t, ignoreCase = true)
            val hasArtist = a.isNotBlank() && base.contains(a, ignoreCase = true)
            if (!hasTitle && !hasArtist) return Int.MAX_VALUE
            // 命中歌手 + 歌名权重最高；长度差越小越像
            val bonus = if (hasTitle && hasArtist) 0 else 1
            return bonus * 1000 + kotlin.math.abs(base.length - t.length)
        }

        return candidates.minByOrNull { scoreName(it.name) }
            ?.takeIf { scoreName(it.name) != Int.MAX_VALUE }
    }

    internal fun parse(raw: String): List<LyricLine> = parseText(raw)

    /** 在线歌词（接口直接给 LRC 文本）也走这一套解析。 */
    fun parseText(raw: String): List<LyricLine> {
        val offsetMs = OFFSET_TAG.find(raw)?.groupValues?.get(1)?.toLongOrNull() ?: 0L

        data class Entry(val ms: Long, val text: String, val words: List<Pair<Long, String>>)

        val entries = mutableListOf<Entry>()
        raw.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty() || META_TAG.matches(line)) return@forEach
            val tags = TIME_TAG.findAll(line).toList()
            if (tags.isEmpty()) return@forEach
            val body = line.substring(tags.last().range.last + 1).trim()
            // 一行多句：`\n` 是歌词里真实的换行转义，按时间分摊不了就整段保留成一句
            val texts = if (body.contains("\\n")) body.split("\\n") else listOf(body)

            tags.forEach { tag ->
                val ms = tagTimeMs(tag.groupValues) + offsetMs
                texts.forEach { text ->
                    val wordMatches = WORD_TAG.findAll(text).toList()
                    val clean = if (wordMatches.isEmpty()) {
                        text
                    } else {
                        // 逐字标签在文本里是内联的，去掉标签后剩下的才是可见文字
                        WORD_TAG.replace(text, "")
                    }.trim()
                    entries += Entry(
                        ms = ms,
                        text = clean,
                        words = wordMatches.map { m ->
                            tagTimeMs(m.groupValues) + offsetMs to ""
                        },
                    )
                }
            }
        }

        if (entries.isEmpty()) return emptyList()
        entries.sortBy { it.ms }

        // 行尾时间取自「下一个不同的时间点」，最后一个给 4 秒兜底。
        // 用去重后的时间轴，否则双语那两条同时间戳的译文会把上一行的 endMs 压成 0。
        val distinctTimes = entries.map { it.ms }.distinct().sorted()
        val lines = mutableListOf<LyricLine>()
        entries.forEachIndexed { index, entry ->
            if (entry.text.isEmpty()) return@forEachIndexed
            val nextTime = distinctTimes.firstOrNull { it > entry.ms }
            val prev = lines.lastOrNull()
            // 同时间戳的第二条文本 = 译文，挂到上一行，不再新增行
            if (prev != null && prev.timeMs == entry.ms && prev.text != entry.text) {
                lines[lines.lastIndex] = prev.copy(translation = entry.text)
                return@forEachIndexed
            }
            lines += LyricLine(
                timeMs = entry.ms,
                text = entry.text,
                endMs = nextTime ?: (entry.ms + 4_000L),
                words = splitWords(entry.text, entry.words, nextTime ?: (entry.ms + 4_000L)),
            )
        }
        // punctuation-only 行（"♪"、"…"）只当时长边界，不显示
        return lines.filter { it.text.count { c -> c.isLetterOrDigit() } > 0 }
    }

    /** 逐字标签只给了每段的起点，按「下一段起点」补齐区间。 */
    private fun splitWords(
        text: String,
        starts: List<Pair<Long, String>>,
        lineEnd: Long,
    ): List<LyricWord> {
        if (starts.size < 2 || text.isEmpty()) return emptyList()
        // 标签数通常比字数少（按词/句块打点），按标签顺序把文字均分给每一段
        val segments = starts.size
        val charsPer = text.length.toFloat() / segments
        return starts.mapIndexed { index, (start, _) ->
            val from = (charsPer * index).toInt().coerceIn(0, text.length)
            val to = (charsPer * (index + 1)).toInt().coerceIn(from, text.length)
            val end = starts.getOrNull(index + 1)?.first ?: lineEnd
            LyricWord(text.substring(from, to), start, end)
        }.filter { it.text.isNotEmpty() }
    }

    private fun tagTimeMs(groups: List<String>): Long {
        val min = groups.getOrNull(1)?.toLongOrNull() ?: 0L
        val sec = groups.getOrNull(2)?.toLongOrNull() ?: 0L
        val frac = groups.getOrNull(3).orEmpty()
        val millis = when (frac.length) {
            0 -> 0L
            1 -> frac.toLong() * 100
            2 -> frac.toLong() * 10
            else -> frac.take(3).toLong()
        }
        return min * 60_000 + sec * 1000 + millis
    }
}
