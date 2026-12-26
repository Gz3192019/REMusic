package com.re.music

import com.re.music.data.lyrics.LyricFormatParser
import com.re.music.data.lyrics.LyricLine
import com.re.music.data.lyrics.LyricWord
import com.re.music.data.lyrics.LyricWordTiming
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricWordTimingTest {

    @Test
    fun englishSpacesMapToExactTextIndicesNotCharRatios() {
        // YRC 词文本可能把空格并进上一词或留在下一词：words 原始字数之和可能 ≠ 去空格后的原文字数
        val line = LyricLine(
            timeMs = 1000L,
            text = "Hello my world",
            endMs = 3500L,
            words = listOf(
                LyricWord("Hello ", 1000L, 1500L),
                LyricWord(" my", 1500L, 2300L),
                LyricWord("world", 2300L, 3200L),
            ),
        )
        assertTrue(LyricWordTiming.hasReliableWordTiming(line))
        val spans = LyricWordTiming.mapWordCharSpans(line.text, line.words)
        assertEquals(listOf(0, 6, 9), spans.map { it.start })
        assertEquals(listOf(5, 8, 14), spans.map { it.end })

        // 唱到 world 正中间（2750ms）：必须已经亮完 Hello 与 my，且进入 world 区间内部
        val mid = LyricWordTiming.litCharEnd(line.text, spans, 2750L)
        assertTrue("expected mid inside world [9,14), got $mid", mid in 9 until 14)
        // 唱完 Hello 与 my 后处于词间空隙，边界必须停在 8（my 末尾），绝不偷跑
        val gap = LyricWordTiming.litCharEnd(line.text, spans, 2250L)
        assertEquals(8, gap)
    }

    @Test
    fun longSustainedWordDoesNotAdvanceIntoNextUnsungWord() {
        val text = "我爱你呀"
        val spans = listOf(
            LyricWordTiming.WordCharSpan(0, 1, 0L, 400L),
            LyricWordTiming.WordCharSpan(1, 2, 400L, 800L),
            // 「你」拖长音唱 4 秒
            LyricWordTiming.WordCharSpan(2, 3, 800L, 4800L),
            LyricWordTiming.WordCharSpan(3, 4, 4800L, 5200L),
        )
        // 2000ms 时按整行进度均分（总长 5200ms）早已把「呀」也部分点亮；
        // 按真实词时间，「我」「爱」「你」的前缀区间必须已亮到 index >= 2，且绝不能偷跑到「呀」区间末端 4。
        val lit = LyricWordTiming.litCharEnd(text, spans, 2000L)
        assertTrue("expected lit in 2..2 while 你 sustained, got $lit", lit == 2)
        // 1600ms 词间空隙(假设爱 0.4-0.8 已完，你 0.8 已开始)前，900ms 时「你」刚开始 10%，不能提前亮完「你」
        assertEquals(2, LyricWordTiming.litCharEnd(text, spans, 900L))
        // 4600ms「你」即将唱完，仍未进入「呀」区间末端 4 或至少绝不超过「你」末尾 3
        val late = LyricWordTiming.litCharEnd(text, spans, 4600L)
        assertTrue("expected lit <= 3 before next word starts, got $late", late <= 3)
        assertTrue("expected previous words fully lit by 4600ms, got $late", late >= 2)
    }

    @Test
    fun litCharEndExactBehaviorInsideLongWordAndGaps() {
        val text = "慢慢唱"
        val spans = listOf(
            LyricWordTiming.WordCharSpan(0, 2, 1000L, 2000L),
            LyricWordTiming.WordCharSpan(2, 3, 3000L, 6000L),
        )
        assertEquals(0, LyricWordTiming.litCharEnd(text, spans, 900L))
        assertEquals(1, LyricWordTiming.litCharEnd(text, spans, 1500L))
        assertEquals(2, LyricWordTiming.litCharEnd(text, spans, 2000L))
        // 2000~3000ms 是换气空隙：必须停在 2，不能往第三字跑
        assertEquals(2, LyricWordTiming.litCharEnd(text, spans, 2900L))
        assertEquals(2, LyricWordTiming.litCharEnd(text, spans, 3200L))
        assertEquals(3, LyricWordTiming.litCharEnd(text, spans, 6000L))
    }

    @Test
    fun plainLrcNeverFakesWordColoring() {
        val parsed = LyricFormatParser.parse(
            "[00:01.00]这是一句普通歌词\n[00:05.00]第二句普通歌词\n",
        )
        assertTrue(parsed.isNotEmpty())
        assertFalse(LyricWordTiming.hasReliableWordTiming(parsed.first()))
        assertEquals(0, LyricWordTiming.litCharEnd(parsed.first().text, emptyList(), 3000L))
    }

    @Test
    fun realYrcStringEndToEndMapsAndAdvancesWithWords() {
        val raw = """
            [1000,3500](1000,600,0)晚(1600,500,0)风(2100,900,0)吹(3000,500,0)过
            [4600,2000](4600,800,0)街(5400,1200,0)头
        """.trimIndent()
        assertEquals(LyricFormatParser.detect(raw), com.re.music.data.lyrics.LyricFormat.YRC)
        val lines = LyricFormatParser.parse(raw)
        assertEquals(2, lines.size)
        val first = lines.first()
        assertTrue("first line should have reliable words", LyricWordTiming.hasReliableWordTiming(first))
        val spans = LyricWordTiming.mapWordCharSpans(first.text, first.words)
        // 2000ms 时「晚」「风」已唱完，正在唱「吹」(2100 未开始 → 其实处于 2100 前的空隙，停在「风」末尾)
        assertEquals(2, LyricWordTiming.litCharEnd(first.text, spans, 2050L))
        // 2300ms 正在唱「吹」（2100~3000），前两个字「晚风」一定已亮完（下标 >= 2）
        val lit = LyricWordTiming.litCharEnd(first.text, spans, 2300L)
        assertTrue("expected lit >= 2 when singing 吹, got $lit", lit >= 2)
        // 3500ms 后 4600ms 开口前，不能提前亮第二行（本行边界仍留在本行末字）
        assertEquals(first.text.length, LyricWordTiming.litCharEnd(first.text, spans, 4000L))
    }

    @Test
    fun shouldUseYrcRequiresEnoughWordCoverage() {
        val lrc = (1..20).map { LyricLine(timeMs = it * 2000L, text = "行$it") }
        val partialYrc = (1..20).map { idx ->
            if (idx <= 3) {
                LyricLine(timeMs = idx * 2000L, text = "行$idx", words = listOf(LyricWord("行", idx * 2000L, idx * 2000L + 400L), LyricWord("$idx", idx * 2000L + 400L, idx * 2000L + 800L)))
            } else {
                LyricLine(timeMs = idx * 2000L, text = "行$idx")
            }
        }
        assertFalse(LyricWordTiming.shouldUseYrc(partialYrc, lrc))

        val fullYrc = (1..20).map { idx ->
            val t = idx * 2000L
            LyricLine(timeMs = t, text = "行$idx", words = listOf(LyricWord("行", t, t + 400L), LyricWord("$idx", t + 400L, t + 800L)))
        }
        assertTrue(LyricWordTiming.shouldUseYrc(fullYrc, lrc))
        assertFalse(LyricWordTiming.shouldUseYrc(emptyList(), lrc))
    }

    @Test
    fun translationMergeFillsMissingWithoutOverwriting() {
        val base = listOf(
            LyricLine(timeMs = 1000L, text = "你好", translation = "已有翻译"),
            LyricLine(timeMs = 2000L, text = "世界"),
            LyricLine(timeMs = 3000L, text = "远方"),
        )
        val tlyric = listOf(
            LyricLine(timeMs = 1010L, text = "Hello"),
            LyricLine(timeMs = 2000L, text = "World"),
            LyricLine(timeMs = 5000L, text = "Elsewhere"),
        )
        val merged = LyricWordTiming.mergeTranslationLines(base, tlyric)
        assertEquals("已有翻译", merged[0].translation)
        assertEquals("World", merged[1].translation)
        assertEquals(null, merged[2].translation)
    }
}
