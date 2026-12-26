package com.re.music

import com.re.music.data.lyrics.LyricLine
import com.re.music.data.lyrics.LyricWord
import com.re.music.data.lyrics.LyricWordTiming
import com.re.music.data.lyrics.WordLyricMatchModel
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WordLyricMatchModelTest {

    @Test
    fun strictTitleRejectsSubstringMismatch() {
        assertTrue(WordLyricMatchModel.isStrictMatch("晴天", "周杰伦", 269_000L, "晴天 (原唱)", "周杰伦", 268_500L))
        assertFalse(WordLyricMatchModel.isStrictMatch("晴天", "周杰伦", 269_000L, "晴天娃娃", "周杰伦", 269_000L))
        assertFalse(WordLyricMatchModel.isStrictMatch("晴天", "周杰伦", 269_000L, "晴天 DJ 版", "周杰伦", 269_000L))
    }

    @Test
    fun liveTagAndDurationWindowBlockVersionMismatch() {
        // 标题括号里带 Live 被删掉后基础标题相同，靠 versionTags 拦截
        assertFalse(WordLyricMatchModel.isStrictMatch("起风了", "买辣椒也用券", 300_000L, "起风了 (Live)", "买辣椒也用券", 301_000L))
        // 标题里没标 Live 但时长差 40 秒，也必须被 6 秒闸拦下
        assertFalse(WordLyricMatchModel.isStrictMatch("起风了", "买辣椒也用券", 300_000L, "起风了", "买辣椒也用券", 340_000L))
        // 原版 live 对 live 且时长相近才放行
        assertTrue(WordLyricMatchModel.isStrictMatch("起风了 (Live)", "买辣椒也用券", 300_000L, "起风了（Live现场版）", "买辣椒也用券", 303_000L))
    }

    @Test
    fun artistMatchingHandlesCollabAndRejectsDifferentCoverSinger() {
        // 翻唱歌手不同：拒绝
        assertFalse(WordLyricMatchModel.isStrictMatch("兰亭序", "周杰伦", 240_000L, "兰亭序", "某翻唱歌手", 240_000L))
        // 合唱拆分顺序不同但有交集：放行
        assertTrue(WordLyricMatchModel.isStrictMatch("告白气球", "周杰伦", 215_000L, "告白气球", "杨瑞代/周杰伦", 214_000L))
        // 未知歌手时不卡歌手但时长卡严
        assertTrue(WordLyricMatchModel.isStrictMatch("兰亭序", "未知歌手", 240_000L, "兰亭序", "周杰伦", 242_000L))
        assertFalse(WordLyricMatchModel.isStrictMatch("兰亭序", "未知歌手", 240_000L, "兰亭序", "周杰伦", 290_000L))
    }

    @Test
    fun wordTimingNeedsAtLeastThreeReliableLinesAndRatio() {
        val oneWordLine = LyricLine(
            timeMs = 1000L, text = "只有一行词", endMs = 2000L,
            words = listOf(LyricWord("只有", 1000L, 1400L), LyricWord("一行词", 1400L, 1900L)),
        )
        val plain = (1..20).map { LyricLine(timeMs = 1000L * it, text = "普通第${it}句歌词") }
        assertFalse(WordLyricMatchModel.hasUsableWordTiming(listOf(oneWordLine)))
        assertFalse(WordLyricMatchModel.hasUsableWordTiming(listOf(oneWordLine) + plain))

        val manyWordLines = (1..6).map {
            LyricLine(
                timeMs = 1000L * it, text = "第${it}句演唱词", endMs = 1000L * it + 900L,
                words = listOf(LyricWord("第", 1000L * it, 1000L * it + 300L), LyricWord("${it}句演唱词", 1000L * it + 300L, 1000L * it + 900L)),
            )
        }
        assertTrue(WordLyricMatchModel.hasUsableWordTiming(manyWordLines))
    }

    @Test
    fun repeatedCharDoesNotPullLitIndexBackwards() {
        val text = "啦啦啦"
        val spans = LyricWordTiming.mapWordCharSpans(text, listOf(
            LyricWord("啦", 100L, 300L),
            LyricWord("啦", 400L, 600L),
            LyricWord("啦", 700L, 900L),
        ))
        assertTrue(spans.size == 3 && spans[0].start == 0 && spans[1].start == 1 && spans[2].start == 2)
        assertTrue(LyricWordTiming.litCharEnd(text, spans, 350L) <= LyricWordTiming.litCharEnd(text, spans, 650L))
    }
}
