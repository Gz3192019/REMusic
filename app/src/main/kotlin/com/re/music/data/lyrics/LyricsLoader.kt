package com.re.music.data.lyrics

import android.content.Context
import androidx.compose.runtime.Immutable
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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

    suspend fun load(
        context: Context,
        path: String,
        title: String = "",
        artist: String = "",
        /** 第 8 口：用户自定义歌词覆盖文本（非空时优先于旁挂与内嵌歌词）。 */
        overrideText: String = "",
    ): List<LyricLine> {
        if (overrideText.isNotBlank()) {
            return withContext(Dispatchers.IO) { parse(overrideText) }
        }
        if (path.isBlank()) return emptyList()
        return withContext(Dispatchers.IO) {
            // 同目录旁挂歌词：除 .lrc 外也认 .krc / .qrc / .ttml（本地逐字歌词）；多份都有时选词时间更全的
            val sidecars = findLocalLyricSidecars(path, title, artist)
                .mapNotNull { f ->
                    runCatching {
                        val raw = if (f.extension.equals("krc", ignoreCase = true)) {
                            val bytes = f.readBytes()
                            // 加密 .krc 走 krc1 解码；外部工具导出的未加密明文 .krc 直接按文本读
                            LyricFormatParser.decodeKrcBytes(bytes) ?: bytes.toString(Charsets.UTF_8)
                        } else {
                            f.readText(Charsets.UTF_8)
                        }
                        raw?.let { parse(it) }.orEmpty()
                    }.getOrDefault(emptyList())
                }
            val sidecar = sidecars.reduceOrNull { best, next -> chooseRicherLyrics(best, next) }.orEmpty()
            // v1.0.87：旁挂歌词之外再读音频内嵌歌词；两份都有时优先时间轴更全的那份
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

    private val SIDECAR_EXTENSIONS = listOf("lrc", "krc", "qrc", "ttml")


    internal fun parse(raw: String): List<LyricLine> = parseText(raw)

    /** 统一歌词解析入口：单遍识别 LRC / ELRC / TTML / KRC / YRC / QRC / Lyricify 并回退标准 LRC。 */
    fun parseText(raw: String): List<LyricLine> = LyricFormatParser.parse(raw)

    private fun findLocalLyricSidecars(path: String, title: String, artist: String): List<File> {
        val dir = File(path).parentFile ?: return emptyList()
        val baseName = path.substringAfterLast(File.separatorChar).substringBeforeLast('.')
        val picked = linkedMapOf<String, File>()

        // 1) 精确同名优先（每种后缀最多挑一个，最终交给 chooseRicherLyrics 比逐字/行数）
        for (ext in SIDECAR_EXTENSIONS) {
            val exact = File(dir, "$baseName.$ext")
            if (exact.isFile) picked[ext] = exact
        }

        // 2) 变体匹配：文件名含歌名/歌手且长度最接近（未命中精确同名的后缀也补一份）
        val candidates = dir.listFiles { f ->
            f.isFile && f.extension.lowercase() in SIDECAR_EXTENSIONS
        }.orEmpty()
        val t = title.trim()
        val a = artist.trim()
        if ((t.isNotBlank() || a.isNotBlank()) && candidates.isNotEmpty()) {
            fun scoreName(name: String): Int {
                val base = name.substringBeforeLast('.').trim()
                if (base.isEmpty()) return Int.MAX_VALUE
                val hasTitle = t.isNotBlank() && base.contains(t, ignoreCase = true)
                val hasArtist = a.isNotBlank() && base.contains(a, ignoreCase = true)
                if (!hasTitle && !hasArtist) return Int.MAX_VALUE
                val bonus = if (hasTitle && hasArtist) 0 else 1
                return bonus * 1000 + kotlin.math.abs(base.length - t.length)
            }
            for (ext in SIDECAR_EXTENSIONS) {
                if (picked.containsKey(ext)) continue
                val best = candidates.filter { it.extension.equals(ext, ignoreCase = true) }
                    .minByOrNull { scoreName(it.name) }
                    ?.takeIf { scoreName(it.name) != Int.MAX_VALUE }
                if (best != null) picked[ext] = best
            }
        }
        return picked.values.toList()
    }
}
