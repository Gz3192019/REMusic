package com.re.music.data.lyrics

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.StringReader
import java.math.BigDecimal
import java.util.zip.InflaterInputStream
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.roundToLong
import org.json.JSONObject
import org.w3c.dom.Element
import org.w3c.dom.Node

/** 歌词文件格式（v1.0.94 第 3 口：统一格式分发，借鉴 Halcyon 单遍检测思路独立实现）。 */
enum class LyricFormat {
    LRC,
    ELRC,
    TTML,
    KRC,
    YRC,
    QRC,
    LYRICIFY,
    PLAIN_TEXT,
}

/**
 * 统一歌词格式解析与 KRC 解码（纯 Kotlin/JVM，不依赖 Android 类，便于 JVM 单测）。
 *
 * 支持：
 * - 单遍格式识别：LRC / ELRC / TTML / KRC / YRC / QRC / Lyricify，词标记冲突消歧
 *   （KRC `<相对,时长,0>`、YRC `(绝对,时长,0)`、QRC `文字(起点,时长)`、`[起点,时长]` 行头）；
 * - HTML 包装解包（`<br>` 转换行、剥 `<style>/<script>` 与容器标签）与 HTML 实体解码；
 * - KRC 解密：Base64 → 去 `krc1` 4 字节头 → 16 字节 XOR → zlib 解压（纯 JDK `InflaterInputStream`）；
 * - 未识别格式回退标准 LRC；纯无时间轴文本按工程既有契约返回空列表。
 *
 * 注意：只解析时间轴与原文/已有译文，不生成翻译、罗马音或音译。
 */
object LyricFormatParser {

    private val BOM_TRIM_CHARS = charArrayOf('\uFEFF', '\u0000', ' ', '\t', '\r', '\n')
    private val TTML_ROOT_REGEX = Regex("""<(?:[^<>/\s:]+:)?tt(?=[\s/>]|$)""", RegexOption.IGNORE_CASE)

    private val LRC_LINE_TIME = Regex("""^\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,6}))?]""")
    private val LRC_ANY_TIME = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,6}))?]""")
    private val ELRC_WORD = Regex("""<(\d{1,3}):(\d{1,2})(?:[.:](\d{1,6}))?>""")
    private val OFFSET_TAG = Regex("""\[offset:\s*([+-]?\d+)]""", RegexOption.IGNORE_CASE)
    private val META_TAG = Regex("""^[A-Za-z][A-Za-z0-9 _\-]*:.*""")

    private val MS_HEADER = Regex("""^\[(\d+),(\d+)](.*)$""")
    private val KRC_WORD = Regex("""<(\d+),(\d+),\d+>""")
    private val YRC_WORD = Regex("""\((\d+),(\d+),\d+\)""")
    private val PAIR_WORD = Regex("""\((\d+),(\d+)\)""")
    private val LYRICIFY_ATTR = Regex("""^\[(\d+)]""")
    private val LANGUAGE_HEADER = Regex("""^\[language:(.*)]$""", RegexOption.IGNORE_CASE)

    private val HTML_MARKER = Regex("""<(?:html|body)(?=[\s/>])|<br(?:\s*/?>|\s+[^>]*>)""", RegexOption.IGNORE_CASE)
    private val BR_TAG = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)
    private val STYLE_BLOCK = Regex("""<style[\s\S]*?</style>""", RegexOption.IGNORE_CASE)
    private val SCRIPT_BLOCK = Regex("""<script[\s\S]*?</script>""", RegexOption.IGNORE_CASE)
    private val WRAPPER_TAG = Regex(
        """</?(?:html|body|div|p|span|head|style|script|font)[^>]*>""",
        RegexOption.IGNORE_CASE,
    )
    private val NUM_ENTITY = Regex("""&#(\d+);""")
    private val HEX_ENTITY = Regex("""&#x([0-9a-fA-F]+);""")

    // KRC XOR 固定密钥（公开格式参数）
    private val KRC_XOR_KEY = byteArrayOf(
        0x40, 0x47, 0x61, 0x77, 0x5e, 0x32, 0x74, 0x47,
        0x51, 0x36, 0x31, 0x2d, 0xce.toByte(), 0xd2.toByte(), 0x6e, 0x69,
    )
    private val BASE64_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

    // ---------------- 对外入口 ----------------

    /** 单遍检测歌词格式；输入为已解密的明文文本。 */
    fun detect(raw: String): LyricFormat {
        val trimmed = raw.trim(*BOM_TRIM_CHARS)
        if (trimmed.isEmpty()) return LyricFormat.PLAIN_TEXT
        if (isTtmlCandidate(trimmed)) return LyricFormat.TTML

        val scanTarget = unwrapHtmlWrapper(trimmed)
        var sawLrc = false
        var sawMsHeader = false
        var sawYrcWord = false
        var sawQrcWord = false
        var sawLyricify = false
        var sawKrcLanguage = false

        for (rawLine in scanTarget.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            if (LANGUAGE_HEADER.matches(line)) {
                sawKrcLanguage = true
                continue
            }
            val lrcMatch = LRC_LINE_TIME.find(line)
            if (lrcMatch != null) {
                sawLrc = true
                if (ELRC_WORD.containsMatchIn(line.substring(lrcMatch.range.last + 1))) {
                    return LyricFormat.ELRC
                }
                continue
            }
            val msMatch = MS_HEADER.matchEntire(line)
            if (msMatch != null) {
                sawMsHeader = true
                val body = msMatch.groupValues[3]
                // 3 元组无歧义，发现即返回，避免正文里普通括号 `(12,34)` 干扰
                if (KRC_WORD.containsMatchIn(body)) return LyricFormat.KRC
                if (YRC_WORD.containsMatchIn(body)) {
                    sawYrcWord = true
                    return LyricFormat.YRC
                }
                if (PAIR_WORD.containsMatchIn(body)) sawQrcWord = true
                continue
            }
            // 纯元信息标签（ti/ar/offset/id 等）跳过
            if (line.startsWith('[') && line.endsWith(']') && META_TAG.matches(line.removeSurrounding("[", "]"))) {
                continue
            }
            val withoutAttr = LYRICIFY_ATTR.replaceFirst(line, "")
            if (PAIR_WORD.containsMatchIn(withoutAttr)) sawLyricify = true
        }

        return when {
            sawMsHeader -> when {
                sawKrcLanguage -> LyricFormat.KRC
                sawYrcWord -> LyricFormat.YRC
                sawQrcWord -> LyricFormat.QRC
                else -> LyricFormat.YRC
            }
            sawLrc -> LyricFormat.LRC
            sawLyricify -> LyricFormat.LYRICIFY
            else -> LyricFormat.PLAIN_TEXT
        }
    }

    /** 解析任意支持的歌词格式为统一 [LyricLine]；解析失败返回空列表，绝不抛异常。 */
    fun parse(raw: String): List<LyricLine> = runCatching {
        val trimmed = raw.trim(*BOM_TRIM_CHARS)
        if (trimmed.isEmpty()) return emptyList()
        val format = detect(trimmed)
        val offsetMs = OFFSET_TAG.find(trimmed)?.groupValues?.get(1)?.toLongOrNull() ?: 0L

        when (format) {
            LyricFormat.TTML -> {
                val ttml = parseTtml(trimmed, offsetMs)
                if (ttml.isNotEmpty()) ttml else parseLrc(unwrappedText(trimmed), offsetMs)
            }
            LyricFormat.KRC -> parseKrc(unwrappedText(trimmed), offsetMs)
            LyricFormat.YRC -> parseYrc(unwrappedText(trimmed), offsetMs)
            LyricFormat.QRC -> parseQrc(unwrappedText(trimmed), offsetMs)
            LyricFormat.LYRICIFY -> parseLyricify(unwrappedText(trimmed), offsetMs)
            LyricFormat.LRC, LyricFormat.ELRC, LyricFormat.PLAIN_TEXT ->
                parseLrc(unwrappedText(trimmed), offsetMs)
        }
    }.getOrDefault(emptyList())

    // ---------------- HTML 解包与实体解码 ----------------

    private fun isTtmlCandidate(trimmed: String): Boolean =
        trimmed.startsWith('<') && TTML_ROOT_REGEX.containsMatchIn(trimmed)

    private fun unwrappedText(raw: String): String = unwrapHtmlWrapper(raw)

    fun unwrapHtmlWrapper(content: String): String {
        val trimmed = content.trim(*BOM_TRIM_CHARS)
        if (trimmed.isEmpty() || isTtmlCandidate(trimmed)) return content
        var text = content
        val hasHtml = HTML_MARKER.containsMatchIn(content)
        if (hasHtml) {
            text = text.replace(BR_TAG, "\n")
                .replace(STYLE_BLOCK, "")
                .replace(SCRIPT_BLOCK, "")
                .replace(WRAPPER_TAG, "")
        }
        // 非 TTML 歌词文本统一做一次实体解码，让 &lt;00:10.00&gt; 这类转义逐字标签恢复
        return decodeEntities(text)
    }

    fun decodeEntities(content: String): String {
        if (!content.contains('&')) return content
        var s = content
            .replace("&lt;", "<", ignoreCase = true)
            .replace("&gt;", ">", ignoreCase = true)
            .replace("&quot;", "\"", ignoreCase = true)
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&nbsp;", " ")
        s = NUM_ENTITY.replace(s) { m ->
            val code = m.groupValues[1].toIntOrNull()
            if (code != null && code in 9..0x10FFFF && code != 11 && code != 12) {
                Character.toChars(code).concatToString()
            } else m.value
        }
        s = HEX_ENTITY.replace(s) { m ->
            val code = m.groupValues[1].toIntOrNull(16)
            if (code != null && code in 9..0x10FFFF) {
                Character.toChars(code).concatToString()
            } else m.value
        }
        // &amp; 必须最后替换，避免把 `&amp;lt;` 二次解成 `<`
        return s.replace("&amp;", "&")
    }

    // ---------------- KRC 解码 ----------------

    /** 解码酷狗接口下发的 Base64 KRC 密文；失败返回 null。 */
    fun decodeKrcBase64(base64: String): String? = runCatching {
        decodeKrcBytes(decodeBase64(base64))
    }.getOrNull()

    /** 解码本地 `.krc` 文件原始字节，严格校验 `krc1` 魔数 + XOR + zlib；不符返回 null（明文兜底由调用方处理）。 */
    fun decodeKrcBytes(fileBytes: ByteArray): String? {
        if (fileBytes.size <= 4) return null
        val hasMagic = fileBytes[0] == 'k'.code.toByte() && fileBytes[1] == 'r'.code.toByte() &&
            fileBytes[2] == 'c'.code.toByte() && fileBytes[3] == '1'.code.toByte()
        if (!hasMagic) return null
        val body = ByteArray(fileBytes.size - 4)
        for (i in body.indices) {
            body[i] = ((fileBytes[i + 4].toInt() and 0xFF) xor (KRC_XOR_KEY[i % 16].toInt() and 0xFF)).toByte()
        }
        val inflated = InflaterInputStream(ByteArrayInputStream(body)).use { it.readBytes() }
        return String(inflated, Charsets.UTF_8).removePrefix("\uFEFF")
    }

    /** 纯 Kotlin Base64 解码（兼容 minSdk 24，忽略空白，遇到 `=` 结束；非法字符跳过）。 */
    internal fun decodeBase64(input: String): ByteArray {
        val out = ByteArrayOutputStream(input.length * 3 / 4)
        var acc = 0
        var bits = 0
        for (c in input) {
            if (c == '=') break
            val v = BASE64_ALPHABET.indexOf(c)
            if (v < 0) continue
            acc = (acc shl 6) or v
            bits += 6
            if (bits >= 8) {
                bits -= 8
                out.write((acc ushr bits) and 0xFF)
            }
        }
        return out.toByteArray()
    }

    // ---------------- 中间结构 ----------------

    private class RawLine(
        val startMs: Long,
        val endMs: Long? = null,
        val text: String,
        val words: List<LyricWord> = emptyList(),
        val translation: String? = null,
    )

    /** 所有解析器输出未加 offset 的时间轴，在这里统一平移一次并补齐行尾与词尾。 */
    private fun finalizeLines(raw: List<RawLine>, offsetMs: Long): List<LyricLine> {
        if (raw.isEmpty()) return emptyList()
        val sorted = raw.sortedBy { it.startMs }
        val distinctTimes = sorted.map { it.startMs + offsetMs }.distinct().sorted()
        val out = ArrayList<LyricLine>(sorted.size)
        sorted.forEach { e ->
            val start = e.startMs + offsetMs
            if (e.text.isBlank()) return@forEach
            val nextTime = distinctTimes.firstOrNull { it > start }
            val prev = out.lastOrNull()
            // 同时间戳第二条不同文本挂成译文（LRC 双语惯例），已有头部译文时不覆盖
            if (prev != null && prev.timeMs == start && prev.text != e.text &&
                prev.translation == null && e.translation == null
            ) {
                out[out.lastIndex] = prev.copy(translation = e.text)
                return@forEach
            }
            val headerEnd = e.endMs?.plus(offsetMs)?.takeIf { it > start }
            val end = headerEnd ?: nextTime ?: (start + 4_000L)
            val shiftedWords = e.words.map { it.copy(startMs = it.startMs + offsetMs, endMs = it.endMs + offsetMs) }
            val maxWordEnd = shiftedWords.maxOfOrNull { it.endMs } ?: 0L
            val safeEnd = maxOf(end, maxWordEnd, start + 1L)
            val fixedWords = shiftedWords.mapIndexed { idx, w ->
                if (idx == shiftedWords.lastIndex && w.endMs <= w.startMs) {
                    w.copy(endMs = maxOf(w.startMs + 1L, safeEnd))
                } else w
            }.filter { it.text.isNotEmpty() && it.endMs > it.startMs }
            out += LyricLine(
                timeMs = start,
                text = e.text.trim(),
                translation = e.translation?.takeIf { it.isNotBlank() },
                endMs = safeEnd,
                words = fixedWords,
            )
        }
        return out.filter { it.text.count { c -> c.isLetterOrDigit() } > 0 }
    }

    /** 通用毫秒行头后的词片段提取：标记在前，文字在后（KRC/YRC 共用结构，时间不加 offset）。 */
    private fun prefixMarkedWords(
        body: String,
        markerRegex: Regex,
        lineStart: Long,
        absoluteWordTime: Boolean,
    ): Pair<String, List<LyricWord>> {
        val matches = markerRegex.findAll(body).toList()
        val fullText = decodeEntities(markerRegex.replace(body, ""))
        if (matches.isEmpty()) return fullText.trim() to emptyList()

        val words = mutableListOf<LyricWord>()
        // 首个标记前的未打点文字拼进第一个词，避免漏字
        val prefix = decodeEntities(body.substring(0, matches.first().range.first))
        matches.forEachIndexed { i, m ->
            val segStart = m.range.last + 1
            val segEnd = matches.getOrNull(i + 1)?.range?.first ?: body.length
            val rawSeg = decodeEntities(body.substring(segStart, segEnd))
            val a = m.groupValues[1].toLongOrNull() ?: return@forEachIndexed
            val dur = m.groupValues[2].toLongOrNull() ?: 0L
            val ws = if (absoluteWordTime) a else lineStart + a
            val we = ws + dur
            val seg = if (i == 0 && prefix.isNotEmpty()) prefix + rawSeg else rawSeg
            if (seg.isEmpty()) return@forEachIndexed
            if (seg.isBlank()) {
                if (words.isNotEmpty()) {
                    val last = words.removeAt(words.lastIndex)
                    words.add(last.copy(text = last.text + seg))
                }
            } else {
                words += LyricWord(text = seg, startMs = ws, endMs = we)
            }
        }
        return fullText.trim() to words
    }

    // ---------------- LRC / ELRC ----------------

    private fun parseLrc(text: String, offsetMs: Long): List<LyricLine> {
        val rawEntries = mutableListOf<RawLine>()
        for (rawLine in text.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            val tags = LRC_ANY_TIME.findAll(line).toList()
            if (tags.isEmpty()) continue
            val body = line.substring(tags.last().range.last + 1).trim()
            val texts = if (body.contains("\\n")) body.split("\\n") else listOf(body)
            for (tag in tags) {
                val ms = lrcTagMs(tag)
                for (t in texts) {
                    val matches = ELRC_WORD.findAll(t).toList()
                    if (matches.isEmpty()) {
                        rawEntries += RawLine(startMs = ms, text = decodeEntities(t).trim())
                    } else {
                        val clean = decodeEntities(ELRC_WORD.replace(t, "")).trim()
                        val words = mutableListOf<LyricWord>()
                        matches.forEachIndexed { i, m ->
                            val segStart = m.range.last + 1
                            val segEnd = matches.getOrNull(i + 1)?.range?.first ?: t.length
                            // 修复旧版「按标签数均分文字」的偏差：按真实标签边界切片
                            val seg = decodeEntities(t.substring(segStart, segEnd))
                            if (seg.isEmpty()) return@forEachIndexed
                            val ws = lrcTagMs(m)
                            if (seg.isBlank()) {
                                if (words.isNotEmpty()) {
                                    val last = words.removeAt(words.lastIndex)
                                    words.add(last.copy(text = last.text + seg))
                                }
                            } else {
                                val nextWs = matches.getOrNull(i + 1)?.let { lrcTagMs(it) } ?: ws
                                words += LyricWord(seg, ws, nextWs)
                            }
                        }
                        rawEntries += RawLine(startMs = ms, text = clean, words = words)
                    }
                }
            }
        }
        return finalizeLines(rawEntries, offsetMs)
    }

    private fun lrcTagMs(match: MatchResult): Long {
        val g = match.groupValues
        val min = g.getOrNull(1)?.toLongOrNull() ?: 0L
        val sec = g.getOrNull(2)?.toLongOrNull() ?: 0L
        val frac = g.getOrNull(3).orEmpty()
        val ms = when (frac.length) {
            0 -> 0L
            1 -> frac.toLong() * 100
            2 -> frac.toLong() * 10
            else -> frac.take(3).toLong()
        }
        return min * 60_000L + sec * 1_000L + ms
    }

    // ---------------- KRC ----------------

    private fun parseKrc(text: String, offsetMs: Long): List<LyricLine> {
        val translations = parseKrcLanguageTranslations(text)
        val entries = mutableListOf<RawLine>()
        var lyricIndex = 0
        for (rawLine in text.removePrefix("\uFEFF").lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() || LANGUAGE_HEADER.matches(line)) continue
            val header = MS_HEADER.matchEntire(line)
            if (header == null) continue
            val curIndex = lyricIndex++
            val lineStart = header.groupValues[1].toLongOrNull() ?: continue
            val lineDur = header.groupValues[2].toLongOrNull() ?: 0L
            val body = header.groupValues[3]
            val (clean, words) = prefixMarkedWords(body, KRC_WORD, lineStart, absoluteWordTime = false)
            entries += RawLine(
                startMs = lineStart,
                endMs = lineStart + lineDur,
                text = clean,
                words = words,
                translation = translations.getOrNull(curIndex),
            )
        }
        return finalizeLines(entries, offsetMs)
    }

    private fun parseKrcLanguageTranslations(text: String): List<String> = runCatching {
        val langLine = text.lineSequence().map { it.trim() }.firstOrNull { it.startsWith("[language:", ignoreCase = true) }
            ?: return emptyList()
        val encoded = langLine.substring(10).substringBeforeLast(']').trim()
        val jsonText = String(decodeBase64(encoded), Charsets.UTF_8)
        val content = JSONObject(jsonText).optJSONArray("content") ?: return emptyList()
        val out = mutableListOf<String>()
        for (i in 0 until content.length()) {
            val item = content.optJSONObject(i) ?: continue
            if (item.optInt("type") != 1) continue
            val rows = item.optJSONArray("lyricContent") ?: continue
            for (r in 0 until rows.length()) {
                val row = rows.optJSONArray(r) ?: continue
                val sb = StringBuilder()
                for (c in 0 until row.length()) sb.append(row.optString(c))
                out += sb.toString()
            }
        }
        out
    }.getOrDefault(emptyList())

    // ---------------- YRC / QRC ----------------

    private fun parseYrc(text: String, offsetMs: Long): List<LyricLine> {
        val entries = mutableListOf<RawLine>()
        for (rawLine in text.removePrefix("\uFEFF").lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            if (line.startsWith('{') && line.endsWith('}')) continue // 网易 YRC 制作人 JSON 行
            val header = MS_HEADER.matchEntire(line) ?: continue
            val lineStart = header.groupValues[1].toLongOrNull() ?: continue
            val lineDur = header.groupValues[2].toLongOrNull() ?: 0L
            val (clean, words) = prefixMarkedWords(
                header.groupValues[3], YRC_WORD, lineStart, absoluteWordTime = true,
            )
            entries += RawLine(startMs = lineStart, endMs = lineStart + lineDur, text = clean, words = words)
        }
        return finalizeLines(entries, offsetMs)
    }

    /** QRC 与 Lyricify 都是「文字(start,dur)」后置标记；QRC 有 `[lineStart,lineDur]` 行头，Lyricify 取词最小起点。 */
    private fun parsePostfixWords(
        body: String,
        lineStart: Long?,
        lineEndHint: Long?,
    ): RawLine? {
        val matches = PAIR_WORD.findAll(body).toList()
        if (matches.isEmpty()) return null
        val words = mutableListOf<LyricWord>()
        var cursor = 0
        for (m in matches) {
            val rawText = decodeEntities(body.substring(cursor, m.range.first))
            cursor = m.range.last + 1
            val ws = m.groupValues[1].toLongOrNull() ?: continue
            val dur = m.groupValues[2].toLongOrNull() ?: 0L
            if (rawText.isEmpty()) continue
            if (rawText.isBlank()) {
                if (words.isNotEmpty()) {
                    val last = words.removeAt(words.lastIndex)
                    words.add(last.copy(text = last.text + rawText))
                }
            } else {
                words += LyricWord(text = rawText, startMs = ws, endMs = ws + dur)
            }
        }
        if (words.isEmpty()) return null
        val clean = decodeEntities(PAIR_WORD.replace(body, "")).trim()
        val start = lineStart ?: words.minOf { it.startMs }
        val end = lineEndHint ?: words.maxOf { it.endMs }
        return RawLine(startMs = start, endMs = end, text = clean, words = words)
    }

    private fun parseQrc(text: String, offsetMs: Long): List<LyricLine> {
        val entries = mutableListOf<RawLine>()
        for (rawLine in text.removePrefix("\uFEFF").lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            val header = MS_HEADER.matchEntire(line) ?: continue
            val lineStart = header.groupValues[1].toLongOrNull() ?: continue
            val lineDur = header.groupValues[2].toLongOrNull() ?: 0L
            parsePostfixWords(header.groupValues[3], lineStart, lineStart + lineDur)?.let { entries += it }
        }
        return finalizeLines(entries, offsetMs)
    }

    private fun parseLyricify(text: String, offsetMs: Long): List<LyricLine> {
        val entries = mutableListOf<RawLine>()
        for (rawLine in text.removePrefix("\uFEFF").lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            val attr = LYRICIFY_ATTR.find(line)
            val body = if (attr != null) line.substring(attr.range.last + 1) else line
            parsePostfixWords(body, null, null)?.let { entries += it }
        }
        return finalizeLines(entries, offsetMs)
    }

    // ---------------- TTML ----------------

    private val TTML_IGNORED_ROLES = setOf("x-bg", "x-translation", "x-roman", "x-romanization", "translation")
    private val TTML_OFFSET_TIME = Regex("""^(\d+(?:\.\d*)?|\.\d+)\s*(h|ms|m|s|f|t)$""", RegexOption.IGNORE_CASE)
    private val TTML_SMPTE = Regex("""^(\d+):(\d+):(\d+):(\d+)$""")
    private val TTML_CLOCK = Regex("""^(?:(?:(\d+):)?(\d+):)?(\d*)(?:\.(\d*))?$""")

    private class TtmlClock(val frameRate: Double, val tickRate: Double, val baseMs: Long) {
        fun at(raw: String): Long? = parseTtmlTimeMs(raw, frameRate, tickRate)?.plus(baseMs)
    }

    private fun parseTtmlTimeMs(raw: String, frameRate: Double = 30.0, tickRate: Double = 1.0): Long? {
        val value = raw.trim().replace(',', '.')
        if (value.isEmpty()) return null
        TTML_OFFSET_TIME.matchEntire(value)?.let { m ->
            val count = m.groupValues[1].toBigDecimalOrNull() ?: return null
            return when (m.groupValues[2].lowercase()) {
                "h" -> count.multiply(BigDecimal(3_600_000L)).toLong()
                "m" -> count.multiply(BigDecimal(60_000L)).toLong()
                "s" -> count.multiply(BigDecimal(1_000L)).toLong()
                "ms" -> count.toLong()
                "f" -> if (frameRate > 0) (count.toDouble() * 1000.0 / frameRate).roundToLong() else null
                "t" -> if (tickRate > 0) (count.toDouble() * 1000.0 / tickRate).roundToLong() else null
                else -> null
            }
        }
        TTML_SMPTE.matchEntire(value)?.let { m ->
            if (frameRate <= 0) return null
            val h = m.groupValues[1].toLongOrNull() ?: return null
            val min = m.groupValues[2].toLongOrNull() ?: return null
            val s = m.groupValues[3].toLongOrNull() ?: return null
            val f = m.groupValues[4].toLongOrNull() ?: return null
            return h * 3_600_000L + min * 60_000L + s * 1_000L + (f * 1000.0 / frameRate).roundToLong()
        }
        TTML_CLOCK.matchEntire(value)?.let { m ->
            val secText = m.groupValues[3]
            val fracText = m.groupValues[4]
            if (secText.isEmpty() && fracText.isEmpty()) return null
            val h = m.groupValues[1].takeIf { it.isNotEmpty() }?.toLongOrNull() ?: 0L
            val min = m.groupValues[2].takeIf { it.isNotEmpty() }?.toLongOrNull() ?: 0L
            val s = secText.takeIf { it.isNotEmpty() }?.toLongOrNull() ?: 0L
            val fracMs = fracText.takeIf { it.isNotEmpty() }?.padEnd(3, '0')?.take(3)?.toLongOrNull() ?: 0L
            return h * 3_600_000L + min * 60_000L + s * 1_000L + fracMs
        }
        return null
    }

    private fun parseTtml(xmlText: String, offsetMs: Long): List<LyricLine> {
        if (xmlText.contains("<!DOCTYPE", ignoreCase = true) || xmlText.contains("<!ENTITY", ignoreCase = true)) {
            return emptyList()
        }
        val doc = runCatching {
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = false
                isIgnoringComments = true
                isCoalescing = true
                listOf(
                    "http://apache.org/xml/features/disallow-doctype-decl" to true,
                    "http://xml.org/sax/features/external-general-entities" to false,
                    "http://xml.org/sax/features/external-parameter-entities" to false,
                    "http://apache.org/xml/features/nonvalidating/load-external-dtd" to false,
                ).forEach { (k, v) -> try { setFeature(k, v) } catch (_: Exception) {} }
                try { setExpandEntityReferences(false) } catch (_: Exception) {}
            }
            factory.newDocumentBuilder().parse(org.xml.sax.InputSource(StringReader(xmlText)))
        }.getOrNull() ?: return emptyList()

        val root = doc.documentElement ?: return emptyList()
        if (localTag(root) != "tt") return emptyList()
        val frameRate = root.getAttribute("ttp:frameRate").takeIf { it.isNotBlank() }
            ?.toDoubleOrNull() ?: 30.0
        val tickRate = root.getAttribute("ttp:tickRate").takeIf { it.isNotBlank() }
            ?.toDoubleOrNull() ?: 1.0
        val rootClock = TtmlClock(frameRate, tickRate, 0L)

        val bodies = root.getElementsByTagName("*").let { list ->
            (0 until list.length).map { list.item(it) as? Element }.filterNotNull().filter { localTag(it) == "body" }
        }
        val scope: Element = bodies.firstOrNull() ?: root
        val pList = scope.getElementsByTagName("*").let { list ->
            (0 until list.length).map { list.item(it) as? Element }.filterNotNull().filter { localTag(it) == "p" }
        }
        val paragraphs = if (pList.isNotEmpty()) pList else listOf(scope).filter { localTag(it) == "p" }

        val out = mutableListOf<RawLine>()
        for (p in paragraphs) {
            val words = mutableListOf<LyricWord>()
            collectTtmlWords(p, rootClock, words)
            val explicitStart = p.getAttribute("begin").takeIf { it.isNotBlank() }?.let { rootClock.at(it) }
            val explicitEnd = p.getAttribute("end").takeIf { it.isNotBlank() }?.let { rootClock.at(it) }
            val start = explicitStart ?: words.minOfOrNull { it.startMs } ?: continue
            val text = if (words.isNotEmpty()) words.joinToString("") { it.text }.trim() else visibleTtmlText(p).trim()
            if (text.isEmpty()) continue
            out += RawLine(startMs = start, endMs = explicitEnd, text = text, words = words)
        }
        return finalizeLines(out, offsetMs)
    }

    private fun localTag(el: Element): String = el.tagName.substringAfter(':')

    private fun roleOf(el: Element): String =
        el.getAttribute("ttm:role").ifBlank { el.getAttribute("role") }

    private fun collectTtmlWords(el: Element, clock: TtmlClock, out: MutableList<LyricWord>) {
        val children = el.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i) ?: continue
            if (node.nodeType == Node.TEXT_NODE) {
                val t = node.nodeValue.orEmpty()
                if (t.isNotEmpty() && out.isNotEmpty()) {
                    val last = out.removeAt(out.lastIndex)
                    out.add(last.copy(text = last.text + t))
                }
                continue
            }
            if (node.nodeType != Node.ELEMENT_NODE) continue
            val child = node as Element
            if (roleOf(child) in TTML_IGNORED_ROLES) continue
            val beginAttr = child.getAttribute("begin")
            if (beginAttr.isNotBlank()) {
                val s = clock.at(beginAttr) ?: continue
                val endAttr = child.getAttribute("end")
                val e = endAttr.takeIf { it.isNotBlank() }?.let { clock.at(it) } ?: s
                val txt = visibleTtmlText(child)
                if (txt.isNotEmpty()) {
                    out += LyricWord(text = txt, startMs = s, endMs = e)
                    // 词后紧跟的空白文本节点由下一轮 TEXT_NODE 拼回该词，保持英文单词间空格
                }
            } else {
                collectTtmlWords(child, clock, out)
            }
        }
    }

    private fun visibleTtmlText(node: Node): String {
        if (node is Element && roleOf(node) in TTML_IGNORED_ROLES) return ""
        if (node.nodeType == Node.TEXT_NODE) return node.nodeValue.orEmpty()
        val sb = StringBuilder()
        val children = node.childNodes
        for (i in 0 until children.length) {
            sb.append(visibleTtmlText(children.item(i)))
        }
        return sb.toString()
    }
}
