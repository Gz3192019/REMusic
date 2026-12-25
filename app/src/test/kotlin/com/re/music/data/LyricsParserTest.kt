package com.re.music.data

import com.re.music.data.lyrics.LyricsLoader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 歌词解析的回归测试。
 *
 * 这套解析器同时服务本地 `.lrc` 与四家在线歌词，格式变体多（翻译行、逐字标签、
 * 一行多时间标签、元信息标签、offset）。以前全靠真机看屏幕确认，现在每种变体钉一条断言。
 */
class LyricsParserTest {

    @Test
    fun 基础时间标签按分秒毫秒换算() {
        val lines = LyricsLoader.parseText("[00:12.34]第一句\n[01:05.5]第二句")
        assertEquals(2, lines.size)
        assertEquals(12_340L, lines[0].timeMs)
        assertEquals("第一句", lines[0].text)
        // 一位小数按十分之一秒算
        assertEquals(65_500L, lines[1].timeMs)
    }

    @Test
    fun 行尾时间取下一行起点_最后一行给四秒兜底() {
        val lines = LyricsLoader.parseText("[00:10.00]甲\n[00:14.00]乙")
        assertEquals(14_000L, lines[0].endMs)
        assertEquals(18_000L, lines[1].endMs)
    }

    @Test
    fun 同时间戳的第二条文本挂成译文而不新增行() {
        val lines = LyricsLoader.parseText("[00:10.00]原文\n[00:10.00]translation")
        assertEquals(1, lines.size)
        assertEquals("原文", lines[0].text)
        assertEquals("translation", lines[0].translation)
    }

    @Test
    fun 元信息标签与空行被丢掉() {
        val lines = LyricsLoader.parseText("[ti:歌名]\n[ar:歌手]\n\n[00:10.00]正文")
        assertEquals(1, lines.size)
        assertEquals("正文", lines[0].text)
    }

    @Test
    fun offset_标签整体平移时间轴() {
        val lines = LyricsLoader.parseText("[offset:+500]\n[00:10.00]正文")
        assertEquals(10_500L, lines[0].timeMs)
    }

    @Test
    fun 逐字标签解成词且正文不含标签() {
        val lines = LyricsLoader.parseText("[00:10.00]<00:10.00>你<00:10.50>好")
        assertEquals(1, lines.size)
        assertEquals("你好", lines[0].text)
        assertEquals(2, lines[0].words.size)
        assertEquals("你", lines[0].words[0].text)
        assertEquals(10_500L, lines[0].words[1].startMs)
    }

    @Test
    fun 一行多个时间标签拆成多行() {
        val lines = LyricsLoader.parseText("[00:10.00][00:20.00]同一句")
        assertEquals(2, lines.size)
        assertEquals(10_000L, lines[0].timeMs)
        assertEquals(20_000L, lines[1].timeMs)
    }

    @Test
    fun 纯符号行只当时长边界不显示() {
        val lines = LyricsLoader.parseText("[00:10.00]♪\n[00:12.00]正文")
        assertEquals(1, lines.size)
        assertEquals("正文", lines[0].text)
    }

    @Test
    fun 没有时间标签的输入返回空列表() {
        assertTrue(LyricsLoader.parseText("").isEmpty())
        assertTrue(LyricsLoader.parseText("没有时间标签的文本").isEmpty())
    }
}
