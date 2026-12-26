package com.re.music

import com.re.music.data.lyrics.LyricLine
import com.re.music.play.lyric.SystemLyricModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v1.0.123：超级岛 / 状态栏歌词切分、当前行定位、副行与窗口几何纯逻辑测试。 */
class SystemLyricModelTest {

    @Test
    fun charWeightDistinguishesCjkLatinAndWhitespace() {
        assertEquals(2, SystemLyricModel.charWeight('中'))
        assertEquals(2, SystemLyricModel.charWeight('あ'))
        assertEquals(2, SystemLyricModel.charWeight('한'))
        assertEquals(1, SystemLyricModel.charWeight('a'))
        assertEquals(0, SystemLyricModel.charWeight(' '))
    }

    @Test
    fun takeByWeightAvoidsCuttingLatinWordWhenSpaceAvailable() {
        // 权重上限 10："Hello " 占 5，"wor" 占 3 -> 遇到下一个 "l" 超限时回退到空格
        val out = SystemLyricModel.takeByWeight("Hello world again", 10)
        assertFalse(out.endsWith("wor"))
        assertTrue(out.startsWith("Hello"))
    }

    @Test
    fun splitBalancedPreservesTextAndRespectsBudget() {
        val text = "我想就这样牵着你的手不放开"
        val leftBudget = 16
        val rightBudget = 14
        val split = SystemLyricModel.splitBalanced(text, leftBudget, rightBudget)
        assertNotNull(split)
        split!!
        assertTrue(split.left.isNotBlank())
        assertTrue(split.right.isNotBlank())
        assertTrue(SystemLyricModel.weightOf(split.left) <= leftBudget)
        assertTrue(SystemLyricModel.weightOf(split.right) <= rightBudget)
        assertEquals(text.replace(" ", ""), (split.left + split.right).replace(" ", ""))
    }

    @Test
    fun buildIslandSplitFitsBudgetAndScrollsLongLine() {
        val longLine = "这是一段特别长的歌词用来测试超级岛左右两栏在超出容量时的平滑滚动窗口表现"
        val showCover = true
        val leftBudget = SystemLyricModel.weightForCharacters(6) // showCover=true 时 leftChars=8 -> 6
        val rightBudget = SystemLyricModel.weightForCharacters(7)

        val startSplit = SystemLyricModel.buildIslandSplit(longLine, showCover, 0f)
        val midSplit = SystemLyricModel.buildIslandSplit(longLine, showCover, 0.5f)
        val endSplit = SystemLyricModel.buildIslandSplit(longLine, showCover, 1f)

        for (s in listOf(startSplit, midSplit, endSplit)) {
            assertTrue("left weight ${SystemLyricModel.weightOf(s.left)}", SystemLyricModel.weightOf(s.left) <= leftBudget)
            assertTrue("right weight ${SystemLyricModel.weightOf(s.right)}", SystemLyricModel.weightOf(s.right) <= rightBudget)
            assertTrue(s.left.isNotBlank())
            assertTrue(s.right.isNotBlank())
        }
        // 句首出现在起始窗口、句尾出现在末尾窗口（trim 后局部匹配最后两字）
        assertTrue(startSplit.left.contains("这是") || startSplit.right.contains("这是"))
        assertTrue(endSplit.right.endsWith("表现"))
        assertNotEquals(startSplit.left + startSplit.right, endSplit.left + endSplit.right)
    }

    private fun assertNotEquals(a: Any?, b: Any?) {
        org.junit.Assert.assertNotEquals(a, b)
    }

    @Test
    fun currentLineIndexHandlesIntroAndExactTimestamps() {
        val lines = listOf(
            LyricLine(timeMs = 1_000L, text = "第一句"),
            LyricLine(timeMs = 4_000L, text = "第二句"),
            LyricLine(timeMs = 9_000L, text = "第三句"),
        )
        assertEquals(-1, SystemLyricModel.currentLineIndex(emptyList(), 5_000L))
        assertEquals(-1, SystemLyricModel.currentLineIndex(lines, 0L))
        // leadMs 默认 80ms：920ms + 80ms = 1000ms 命中第一行
        assertEquals(0, SystemLyricModel.currentLineIndex(lines, 920L))
        assertEquals(1, SystemLyricModel.currentLineIndex(lines, 4_000L))
        assertEquals(1, SystemLyricModel.currentLineIndex(lines, 6_000L))
        assertEquals(2, SystemLyricModel.currentLineIndex(lines, 50_000L))
    }

    @Test
    fun statusBarTextPrefersTranslationThenNextLineAndHandlesIntro() {
        val lines = listOf(
            LyricLine(timeMs = 1_000L, text = "你好", translation = "Hello"),
            LyricLine(timeMs = 4_000L, text = "世界"),
            LyricLine(timeMs = 8_000L, text = "最后一句"),
        )
        val intro = SystemLyricModel.statusBarText("晴天", "周杰伦", lines, -1, showSecondary = false)
        assertEquals("晴天", intro.primary)
        assertEquals("周杰伦", intro.secondary)

        val withTrans = SystemLyricModel.statusBarText("晴天", "周杰伦", lines, 0, showSecondary = true)
        assertEquals("你好", withTrans.primary)
        assertEquals("Hello", withTrans.secondary)

        val withNext = SystemLyricModel.statusBarText("晴天", "周杰伦", lines, 1, showSecondary = true)
        assertEquals("世界", withNext.primary)
        assertEquals("最后一句", withNext.secondary)

        val lastLine = SystemLyricModel.statusBarText("晴天", "周杰伦", lines, 2, showSecondary = true)
        assertEquals("最后一句", lastLine.primary)
        assertEquals("", lastLine.secondary)

        val noSub = SystemLyricModel.statusBarText("晴天", "周杰伦", lines, 0, showSecondary = false)
        assertEquals("", noSub.secondary)
    }

    @Test
    fun progressHexColorAndWindowXAreBounded() {
        assertEquals(0, SystemLyricModel.clampProgress(-10L, 100L))
        assertEquals(50, SystemLyricModel.clampProgress(50L, 100L))
        assertEquals(100, SystemLyricModel.clampProgress(150L, 100L))
        assertEquals(0, SystemLyricModel.clampProgress(10L, 0L))
        assertEquals("#FF00FF00", SystemLyricModel.hexColor(0xFF00FF00.toInt()))

        // 屏幕宽 1080，窗口宽 756，边距 40
        assertEquals(40, SystemLyricModel.computeWindowX(1080, 756, 0, 40, 0))
        assertEquals(162, SystemLyricModel.computeWindowX(1080, 756, 1, 40, 0))
        assertEquals(284, SystemLyricModel.computeWindowX(1080, 756, 2, 40, 0))
        // 极大偏移也不让窗口完全飞出屏幕
        val farLeft = SystemLyricModel.computeWindowX(1080, 756, 0, 40, -99999)
        val farRight = SystemLyricModel.computeWindowX(1080, 756, 2, 40, 99999)
        assertTrue(farLeft + 756 > 0)
        assertTrue(farRight < 1080)
    }
}
