package com.re.music

import com.hchen.superlyricapi.Publisher
import com.re.music.data.lyrics.LyricLine
import com.re.music.data.lyrics.LyricWord
import com.re.music.play.lyric.SuperLyricMapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SuperLyricMapperTest {

    private fun line(t: Long, text: String, end: Long = t + 2000L, words: List<LyricWord> = emptyList(), tr: String? = null) =
        LyricLine(timeMs = t, text = text, translation = tr, endMs = end, words = words)

    private fun lyricOf(lines: List<LyricLine>, title: String = "标题", dur: Long = 180_000L) =
        SuperLyricMapper.toSuperLyric("remusic:test:1", title, "歌手", "专辑", dur, lines)

    @Test
    fun basicMappingTrimsMetadataAndTranslation() {
        val l = requireNotNull(lyricOf(listOf(line(0L, "第一句", 2000L, tr = "  First  "), line(2000L, "第二句", 4000L)), "  歌名  "))
        assertEquals("remusic:test:1", l.id)
        assertEquals("歌名", l.title)
        assertEquals("歌手", l.artist)
        assertEquals("专辑", l.album)
        assertEquals(180_000L, l.duration)
        assertEquals(2, l.lines.size)
        assertEquals("First", l.lines[0].translation)
        assertNull(l.lines[1].translation)
        assertFalse(l.lines[0].isDuet)
        assertNull(l.lines[0].phonetic)
    }

    @Test
    fun invalidTitleOrEmptyLinesReturnsNull() {
        assertNull(lyricOf(listOf(line(0L, "有效行")), title = "   "))
        assertNull(lyricOf(listOf(line(0L, "有效行")), title = ""))
        assertNull(lyricOf(emptyList()))
        assertNull(lyricOf(listOf(line(0L, "   "), line(1000L, "\t"))))
    }

    @Test
    fun negativeTimesClampedAndWordsSorted() {
        val w = listOf(LyricWord("丙", 2200L, 3200L), LyricWord("", 50L, 60L), LyricWord("甲", -100L, 1200L), LyricWord("乙", 1500L, 2000L))
        val m = requireNotNull(SuperLyricMapper.toLine(line(-200L, "甲乙丙", -50L, w, tr = "   ")))
        assertTrue(m.start >= 0L && m.end >= m.start)
        assertNull(m.translation)
        val ws = requireNotNull(m.words)
        assertEquals(listOf("甲", "乙", "丙"), ws.map { it.text })
        assertTrue(ws.all { it.start >= m.start && it.end <= m.end && it.end >= it.start })
        assertTrue(ws.zipWithNext().all { (a, b) -> a.start <= b.start })
    }

    @Test
    fun linesSortedAndLineEndExpandedToCoverWords() {
        val l1 = line(5000L, "后句", 6000L)
        val l2 = line(1000L, "晚结尾词", 1500L, listOf(LyricWord("晚", 1000L, 1200L), LyricWord("词", 1300L, 2400L)))
        val l = requireNotNull(lyricOf(listOf(l1, l2)))
        assertEquals(listOf(1000L, 5000L), l.lines.map { it.start })
        assertTrue(l.lines[0].end >= 2400L)
        assertEquals("晚词", requireNotNull(l.lines[0].words).map { it.text }.joinToString(""))
    }

    @Test
    fun fallbackSpanAndDurationClamp() {
        val m = requireNotNull(SuperLyricMapper.toLine(LyricLine(1000L, "整句", endMs = 1000L)))
        assertEquals(1000L, m.start)
        assertTrue(m.end - m.start >= 800L)
        assertNull(m.words)
        val l = requireNotNull(lyricOf(listOf(line(0L, "负时长")), dur = -50L))
        assertEquals(0L, l.duration)
    }

    @Test
    fun actionMappingMatchesPolicy() {
        assertEquals(SuperLyricMapper.PublishAction.DONE, SuperLyricMapper.actionFor(Publisher.PublishResult.OK))
        assertEquals(SuperLyricMapper.PublishAction.DONE, SuperLyricMapper.actionFor(Publisher.PublishResult.UNCONFIRMED))
        assertEquals(SuperLyricMapper.PublishAction.RETRY, SuperLyricMapper.actionFor(Publisher.PublishResult.SERVICE_UNAVAILABLE))
        assertEquals(SuperLyricMapper.PublishAction.RETRY, SuperLyricMapper.actionFor(Publisher.PublishResult.REJECTED_TRACK_MISMATCH))
        assertEquals(SuperLyricMapper.PublishAction.DROP, SuperLyricMapper.actionFor(Publisher.PublishResult.PAYLOAD_TOO_LARGE))
        assertEquals(SuperLyricMapper.PublishAction.DROP, SuperLyricMapper.actionFor(Publisher.PublishResult.REJECTED))
        assertEquals(SuperLyricMapper.PublishAction.DROP, SuperLyricMapper.actionFor(Publisher.PublishResult.REJECTED_MALFORMED))
        assertEquals(SuperLyricMapper.PublishAction.DROP, SuperLyricMapper.actionFor(Publisher.PublishResult.REJECTED_NOT_REGISTERED))
        assertEquals(SuperLyricMapper.PublishAction.DROP, SuperLyricMapper.actionFor(Publisher.PublishResult.REJECTED_QUOTA))
        assertEquals(9, Publisher.PublishResult.values().size)
    }

    @Test
    fun dedupAndRetryDelayRules() {
        val a = requireNotNull(lyricOf(listOf(line(0L, "你好"))))
        val b = requireNotNull(lyricOf(listOf(line(0L, "你好"))))
        assertEquals(SuperLyricMapper.dedupSignature("k", a, 180_000L), SuperLyricMapper.dedupSignature("k", b, 180_000L))
        assertNotEquals(SuperLyricMapper.dedupSignature("k", a, 0L), SuperLyricMapper.dedupSignature("k", a, 180_000L))
        assertEquals(200L, SuperLyricMapper.retryDelayMs(0))
        assertEquals(400L, SuperLyricMapper.retryDelayMs(1))
        assertEquals(800L, SuperLyricMapper.retryDelayMs(2))
        assertEquals(1500L, SuperLyricMapper.retryDelayMs(3))
        assertEquals(1500L, SuperLyricMapper.retryDelayMs(10))
    }
}
