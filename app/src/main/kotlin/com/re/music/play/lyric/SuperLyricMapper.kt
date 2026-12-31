package com.re.music.play.lyric

import com.hchen.superlyricapi.Publisher
import com.hchen.superlyricapi.model.Line
import com.hchen.superlyricapi.model.Lyric
import com.hchen.superlyricapi.model.Word
import com.re.music.data.lyrics.LyricLine

/**
 * REmusic 歌词 → SuperLyricApi 5.0 模型的纯 JVM 映射与发布结果分流策略。
 *
 * 不引用任何 Android 框架类，可在本地 JUnit 直接构造 [LyricLine] 验证。
 * 约束对齐 SuperLyricApi [Line] / [Lyric] 构造器与 SuperLyricX `LyricSanitizer`：
 * - `start >= 0`、`end >= start`；
 * - `Line` 列表与 `words` 列表都必须按 `start` 非降序排列；
 * - `Line.end` 不早于本行最后一个逐字的 `end`，避免服务端按行尾裁剪掉后半句逐字；
 * - 行文本空白直接跳过，`title` 空白或整首无有效行返回 `null` 交给桥接器 `clear()`；
 * - `Word` 时间为全曲绝对毫秒，与 REmusic [com.re.music.data.lyrics.LyricWord.startMs] 同口径。
 */
object SuperLyricMapper {

    fun toSuperLyric(
        id: String,
        title: String,
        artist: String,
        album: String,
        durationMs: Long,
        lines: List<LyricLine>,
    ): Lyric? {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty() || lines.isEmpty()) return null
        val mappedLines = lines.mapNotNull(::toLine).sortedBy { it.start }
        if (mappedLines.isEmpty()) return null
        val safeId = id.trim().ifEmpty { "remusic:$cleanTitle" }
        return try {
            Lyric(
                id = safeId,
                title = cleanTitle,
                artist = artist.trim(),
                album = album.trim(),
                duration = durationMs.coerceAtLeast(0L),
                lines = mappedLines,
            )
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    fun toLine(raw: LyricLine): Line? {
        val text = raw.text
        if (text.isBlank()) return null

        val start = raw.timeMs.coerceAtLeast(0L)
        val nonEmptyWords = raw.words
            .filter { it.text.isNotEmpty() }
            .sortedBy { it.startMs }

        val rawWordEnd = nonEmptyWords.maxOfOrNull { it.endMs } ?: 0L
        val fallbackEnd = if (raw.endMs > start) {
            raw.endMs
        } else {
            start + raw.spanMs.coerceAtLeast(800L)
        }
        val end = maxOf(fallbackEnd, rawWordEnd, start)

        val words = nonEmptyWords.map { w ->
            val ws = w.startMs.coerceIn(start, end)
            val we = w.endMs.coerceIn(ws, end)
            Word(w.text, ws, we)
        }

        return try {
            Line(
                text = text,
                start = start,
                end = end,
                words = words.ifEmpty { null },
                translation = raw.translation?.trim()?.takeIf { it.isNotEmpty() },
                phonetic = null,
                isDuet = false,
            )
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    /** 发布结果后续动作。 */
    enum class PublishAction { DONE, RETRY, DROP }

    fun actionFor(result: Publisher.PublishResult): PublishAction = when (result) {
        Publisher.PublishResult.OK,
        Publisher.PublishResult.UNCONFIRMED,
        -> PublishAction.DONE

        Publisher.PublishResult.SERVICE_UNAVAILABLE,
        Publisher.PublishResult.REJECTED_TRACK_MISMATCH,
        -> PublishAction.RETRY

        Publisher.PublishResult.PAYLOAD_TOO_LARGE,
        Publisher.PublishResult.REJECTED,
        Publisher.PublishResult.REJECTED_MALFORMED,
        Publisher.PublishResult.REJECTED_NOT_REGISTERED,
        Publisher.PublishResult.REJECTED_QUOTA,
        -> PublishAction.DROP
    }

    /**
     * 去重签名：只跟曲目、标题、时长与歌词内容/时间轴绑定，不含当前播放进度，播放器 tick 不会触发重复推送。
     * [durationMs] 传本次真正准备发送的时长，保证 `duration=0` 降级重试也能刷新签名状态。
     */
    fun dedupSignature(trackKey: String, lyric: Lyric, durationMs: Long): String =
        "$trackKey|$durationMs|${lyric.hashCode()}"

    /** 单次发布内的短退避间隔（毫秒），由桥接器在后台线程 delay。 */
    fun retryDelayMs(attempt: Int): Long {
        val raw = 200L * (1L shl attempt.coerceIn(0, 4))
        return raw.coerceAtMost(1_500L)
    }
}
