package com.re.music.data.online

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamPolicyTest {

    @Test
    fun strictMatchAlwaysOutscoresLooseAndRejectsMismatch() {
        val strictBest = scoreStreamCandidate(
            "晴天", "周杰伦", 269_000L,
            "晴天", "周杰伦", 269_800L, false,
        )
        assertEquals(106, strictBest)
        assertTrue(strictBest >= STREAM_SCORE_HIGH_CONFIDENCE)

        val strictMin = scoreStreamCandidate(
            "晴天", "周杰伦", 269_000L,
            "晴天", "周杰伦 / 费玉清", 288_500L, false,
        )
        assertEquals(82, strictMin)
        val looseMax = scoreStreamCandidate(
            "夜曲Live现场", "周杰伦", 269_000L,
            "夜曲Live", "周杰伦", 269_500L, true,
        )
        assertEquals(78, looseMax)
        assertTrue("strictMin=$strictMin must exceed looseMax=$looseMax", strictMin > looseMax)

        // 歌手完全不匹配（翻唱他人）与时长差超 20s 硬淘汰
        assertEquals(
            STREAM_SCORE_DISQUALIFIED,
            scoreStreamCandidate("晴天", "周杰伦", 269_000L, "晴天", "某某翻唱", 269_000L, false),
        )
        assertEquals(
            STREAM_SCORE_DISQUALIFIED,
            scoreStreamCandidate("晴天", "周杰伦", 269_000L, "晴天", "周杰伦", 290_000L, false),
        )
        // 原曲歌手未知时仍允许按歌名匹配
        assertTrue(scoreStreamCandidate("晴天", "未知歌手", 0L, "晴天", "周杰伦", 0L, false) > 0)
    }

    @Test
    fun pickBestCrossUsesScoreThenPriorityRank() {
        val lowScoreFast = ScoredCross("https://a", score = 85, priorityRank = 0, source = Source.KUWO)
        val highScoreSlow = ScoredCross("https://b", score = 102, priorityRank = 3, source = Source.QQ)
        val sameScoreHighRank = ScoredCross("https://c", score = 85, priorityRank = 2, source = Source.NETEASE)

        assertEquals("https://b", pickBestCross(listOf(lowScoreFast, highScoreSlow))?.url)
        assertEquals("https://a", pickBestCross(listOf(lowScoreFast, sameScoreHighRank))?.url)
        assertNull(pickBestCross(emptyList()))
    }

    @Test
    fun crossWaitWindowUsesShortGraceForHighScoreAndLongerForLowScore() {
        val high = STREAM_SCORE_HIGH_CONFIDENCE
        assertEquals(1_200L, crossWaitWindowMs(high, sinceFirstMs = 0L))
        assertEquals(1L, crossWaitWindowMs(high, sinceFirstMs = 1_199L))
        assertEquals(0L, crossWaitWindowMs(high, sinceFirstMs = 1_200L))

        assertEquals(1_300L, crossWaitWindowMs(80, sinceFirstMs = 1_500L))
        assertEquals(0L, crossWaitWindowMs(80, sinceFirstMs = 2_800L))
        assertEquals(500L, crossWaitWindowMs(high, sinceFirstMs = 0L, graceMs = 500L, maxGraceMs = 900L))
        assertEquals(0L, crossWaitWindowMs(80, sinceFirstMs = 900L, graceMs = 500L, maxGraceMs = 900L))
    }

    @Test
    fun negativeCacheTracksTtlClearsAndSourceInvalidation() {
        var now = 10_000L
        val cache = StreamNegativeCache(
            maxEntries = 16,
            sourceMissTtlMs = 1_000L,
            emptySongTtlMs = 500L,
            now = { now },
        )
        assertFalse(cache.isSourceMiss(Source.KUGOU, "晴天", "周杰伦"))
        cache.markSourceMiss(Source.KUGOU, "晴天", "周杰伦")
        assertTrue(cache.isSourceMiss(Source.KUGOU, "晴天", "周杰伦"))
        now += 999L
        assertTrue(cache.isSourceMiss(Source.KUGOU, "晴天", "周杰伦"))
        now += 1L
        assertFalse(cache.isSourceMiss(Source.KUGOU, "晴天", "周杰伦"))

        cache.markSourceMiss(Source.KUWO, "晴天", "周杰伦")
        cache.clearSourceMiss(Source.KUWO, "晴天", "周杰伦")
        assertFalse(cache.isSourceMiss(Source.KUWO, "晴天", "周杰伦"))

        val key = "NETEASE|1|晴天|周杰伦"
        cache.markEmptySong(key, "没找到同一歌手的可播版本")
        assertEquals("没找到同一歌手的可播版本", cache.getEmptySong(key))
        now += 500L
        assertNull(cache.getEmptySong(key))

        cache.markEmptySong("KUWO|2|七里香|周杰伦", "无版权")
        cache.markSourceMiss(Source.KUWO, "七里香", "周杰伦")
        cache.invalidateSource(Source.KUWO)
        assertNull(cache.getEmptySong("KUWO|2|七里香|周杰伦"))
        assertFalse(cache.isSourceMiss(Source.KUWO, "七里香", "周杰伦"))
    }

    @Test
    fun sourcePreferencesOrderRotationAndPersistenceRoundTrip() {
        var savedOrder = ""
        var savedPreferred = ""
        val fakeStore = object : StreamSourcePreferences.Store {
            override fun loadOrder(): String = savedOrder
            override fun saveOrder(raw: String) { savedOrder = raw }
            override fun loadPreferred(): String = savedPreferred
            override fun savePreferred(raw: String) { savedPreferred = raw }
        }
        val prevStore = StreamSourcePreferences.store
        try {
            StreamSourcePreferences.store = fakeStore
            StreamSourcePreferences.setPreferred("netease|9|晴天|周杰伦", null)
            StreamSourcePreferences.setOrder(listOf(Source.QQ, Source.KUWO))
            assertEquals(
                listOf(Source.QQ, Source.KUWO, Source.KUGOU, Source.NETEASE, Source.MIGU),
                StreamSourcePreferences.currentOrder(),
            )

            val available = listOf(Source.KUWO, Source.KUGOU, Source.QQ, Source.NETEASE)
            assertEquals(
                listOf(Source.QQ, Source.KUWO, Source.NETEASE),
                StreamSourcePreferences.effectiveOrder(available, exclude = Source.KUGOU),
            )

            // 手动偏好源置顶
            StreamSourcePreferences.setPreferred("k1", Source.NETEASE)
            val withPreferred = StreamSourcePreferences.effectiveOrder(
                available, exclude = Source.KUGOU, songKey = "k1", advanceAfter = Source.QQ,
            )
            assertEquals(Source.NETEASE, withPreferred.first())

            // 未指定手动偏好时：advanceAfter 把上一来源转到队尾（自动下一源）
            StreamSourcePreferences.setPreferred("k1", null)
            assertEquals(
                listOf(Source.KUWO, Source.NETEASE, Source.QQ),
                StreamSourcePreferences.effectiveOrder(
                    listOf(Source.QQ, Source.KUWO, Source.NETEASE),
                    exclude = Source.MIGU,
                    advanceAfter = Source.QQ,
                ),
            )

            // 模拟重启恢复：init 从 fakeStore 重新加载
            StreamSourcePreferences.setPreferred("含=分号;与中文", Source.MIGU)
            StreamSourcePreferences.store = null
            StreamSourcePreferences.store = fakeStore
            StreamSourcePreferences.init()
            assertEquals(Source.MIGU, StreamSourcePreferences.preferredFor("含=分号;与中文"))
            assertEquals(Source.QQ, StreamSourcePreferences.currentOrder().first())
        } finally {
            StreamSourcePreferences.store = prevStore
            StreamSourcePreferences.init()
        }
    }

    @Test
    fun normalizationRulesRemainConsistent() {
        assertEquals("周杰伦", foldHan("周杰倫"))
        assertTrue(exactTitle("晴 天", "晴天"))
        assertFalse(exactTitle("晴天 (Live)", "晴天"))
        assertFalse(sameTitle("你的", "在你的身边"))
        assertTrue(artistsOverlap("周杰伦 / 费玉清", "周杰伦"))
        assertFalse(artistsOverlap("张学友", "周杰伦"))
        assertNotNull(StreamSourcePreferences.DEFAULT_ORDER)
    }
}
