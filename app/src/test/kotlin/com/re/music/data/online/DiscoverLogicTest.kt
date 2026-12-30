package com.re.music.data.online

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 「发现」主页纯逻辑单测（v1.0.152）。 */
class DiscoverLogicTest {

    @Test
    fun recommendPageOffset_cyclesAndGuards() {
        assertEquals(0, DiscoverLogic.recommendPageOffset(0, 12))
        assertEquals(12, DiscoverLogic.recommendPageOffset(1, 12))
        assertEquals(48, DiscoverLogic.recommendPageOffset(4, 12))
        assertEquals(0, DiscoverLogic.recommendPageOffset(5, 12))
        assertEquals(24, DiscoverLogic.recommendPageOffset(7, 12))
        assertEquals(0, DiscoverLogic.recommendPageOffset(-1, 12))
        assertEquals(0, DiscoverLogic.recommendPageOffset(2, 0))
    }

    @Test
    fun normalizeRecommendPage_handlesNegative() {
        assertEquals(0, DiscoverLogic.normalizeRecommendPage(0))
        assertEquals(4, DiscoverLogic.normalizeRecommendPage(-1))
        assertEquals(0, DiscoverLogic.normalizeRecommendPage(5))
        assertEquals(3, DiscoverLogic.normalizeRecommendPage(13))
    }

    @Test
    fun rotateWindow_wrapsAround() {
        val src = listOf(1, 2, 3, 4, 5)
        assertEquals(listOf(1, 2, 3), DiscoverLogic.rotateWindow(src, 0, 3))
        assertEquals(listOf(4, 5, 1), DiscoverLogic.rotateWindow(src, 3, 3))
        assertEquals(listOf(4, 5, 1), DiscoverLogic.rotateWindow(src, -2, 3))
        assertEquals(emptyList<Int>(), DiscoverLogic.rotateWindow(src, 0, 0))
        assertEquals(emptyList<Int>(), DiscoverLogic.rotateWindow(emptyList<Int>(), 2, 3))
    }

    @Test
    fun rotateWindow_shortListNeverRepeatsItems() {
        val src = listOf("a", "b", "c")
        assertEquals(listOf("b", "c", "a"), DiscoverLogic.rotateWindow(src, 1, 10))
        assertEquals(listOf("b", "c"), DiscoverLogic.rotateWindow(src, 4, 2))
        assertEquals(listOf("a", "b"), DiscoverLogic.rotateWindow(src, 3, 2))
    }

    @Test
    fun compactPlayCountLabel_formatsAndFiltersZero() {
        assertEquals("128.5万", DiscoverLogic.compactPlayCountLabel("128.5 万播放"))
        assertEquals("1.0亿", DiscoverLogic.compactPlayCountLabel("1.0 亿播放"))
        assertEquals("860", DiscoverLogic.compactPlayCountLabel("860 播放"))
        assertEquals("", DiscoverLogic.compactPlayCountLabel("0 播放"))
        assertEquals("", DiscoverLogic.compactPlayCountLabel(""))
        assertEquals("", DiscoverLogic.compactPlayCountLabel("   "))
    }

    @Test
    fun formatTrackDuration_formatsClockWithoutZeroFallback() {
        assertEquals("", DiscoverLogic.formatTrackDuration(0L))
        assertEquals("", DiscoverLogic.formatTrackDuration(-500L))
        assertEquals("0:05", DiscoverLogic.formatTrackDuration(5_999L))
        assertEquals("1:05", DiscoverLogic.formatTrackDuration(65_000L))
        assertEquals("62:03", DiscoverLogic.formatTrackDuration(3_723_000L))
    }

    @Test
    fun isSongPlaying_matchesOnlineIdAndSource() {
        val song = OnlineSong(Source.QQ, "abc", "歌", "手", "", 10_000L)
        assertTrue(DiscoverLogic.isSongPlaying("abc", "QQ", song))
        assertFalse(DiscoverLogic.isSongPlaying("abc", "NETEASE", song))
        assertFalse(DiscoverLogic.isSongPlaying("xyz", "QQ", song))
        assertFalse(DiscoverLogic.isSongPlaying(null, null, song))
        assertFalse(DiscoverLogic.isSongPlaying("", "QQ", song))
    }

    @Test
    fun preferredNonEmptySource_picksPreferredOrFirstAvailable() {
        val sources = listOf("网易", "酷狗", "QQ")
        val map = mapOf<String, List<String>>(
            "网易" to emptyList(),
            "酷狗" to listOf("s1"),
            "QQ" to listOf("s2"),
        )
        assertEquals("酷狗", DiscoverLogic.preferredNonEmptySource(sources, map, "网易"))
        assertEquals("QQ", DiscoverLogic.preferredNonEmptySource(sources, map, "QQ"))
        val allEmpty = mapOf<String, List<String>>("网易" to emptyList())
        assertEquals("网易", DiscoverLogic.preferredNonEmptySource(sources, allEmpty, "网易"))
    }

    @Test
    fun dailyEmptyHint_concise() {
        assertEquals("登录网易云后同步每日推荐", DiscoverLogic.dailyEmptyHint(true, "网易云"))
        assertEquals("暂时没拉到日推，点重试或下拉刷新", DiscoverLogic.dailyEmptyHint(false, "酷狗"))
    }

    @Test
    fun sourceTabLabel_shortLabels() {
        assertEquals("网易云", DiscoverLogic.sourceTabLabel(Source.NETEASE))
        assertEquals("酷狗", DiscoverLogic.sourceTabLabel(Source.KUGOU))
        assertEquals("QQ音乐", DiscoverLogic.sourceTabLabel(Source.QQ))
    }
}
