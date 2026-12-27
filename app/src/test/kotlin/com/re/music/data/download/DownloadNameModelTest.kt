package com.re.music.data.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadNameModelTest {

    @Test
    fun defaultTemplateMatchesLegacyNaming() {
        assertEquals("周杰伦 - 晴天.flac", DownloadNameModel.buildFileName("", "晴天", "周杰伦", ext = "flac"))
        assertEquals("周杰伦 - 晴天.mp3", DownloadNameModel.buildFileName(null, "晴天", "周杰伦", ext = "mp3"))
        assertEquals(DownloadNameModel.DEFAULT_TEMPLATE, "{artist} - {title}")
    }

    @Test
    fun placeholdersRenderAndExtIsNeverDoubled() {
        assertEquals(
            "晴天 - 周杰伦 - 叶惠美 - 网易云 - 2026.flac",
            DownloadNameModel.buildFileName(
                "{title} - {artist} - {album} - {source} - {year}",
                title = "晴天", artist = "周杰伦", album = "叶惠美", sourceLabel = "网易云", ext = "flac", year = 2026,
            ),
        )
        assertEquals("晴天.flac", DownloadNameModel.buildFileName("{title}.{ext}", "晴天", "周杰伦", ext = "flac"))
        assertEquals("晴天.mp3", DownloadNameModel.buildFileName("{title}", "晴天", "周杰伦", ext = "MP3"))
        assertEquals("mp3歌曲.mp3", DownloadNameModel.buildFileName("{title}", "mp3歌曲", "A", ext = "mp3"))
    }

    @Test
    fun illegalCharsAndOrphanSeparatorsAreCleaned() {
        // Windows 反斜杠与正斜杠及冒号星号都要替换为下划线
        val name = DownloadNameModel.buildFileName("{artist} - {title}", "a\\b/c:d*", "歌手", ext = "flac")
        assertFalse(name.contains('\\'))
        assertFalse(name.contains('/'))
        assertFalse(name.contains(':'))
        assertFalse(name.contains('*'))
        assertTrue(name.contains("a_b_c_d"))
        assertTrue(name.endsWith(".flac"))

        // 歌手为空时默认模板得到 " - 晴天"，不应留下开头孤立的 "- "
        assertEquals("晴天.flac", DownloadNameModel.buildFileName("", "晴天", "", ext = "flac"))
        // 末尾空格与点必须去掉（否则 Windows 资源管理器打不开）
        val dotEnd = DownloadNameModel.buildFileName("{title}", "Title.", "", ext = "flac")
        assertEquals("Title.flac", dotEnd)
    }

    @Test
    fun lengthLimitKeepsExtensionAndEmptyFallbackWorks() {
        val longTitle = "长".repeat(200)
        val name = DownloadNameModel.buildFileName("{title}", longTitle, "A", ext = "mp3")
        assertEquals(DownloadNameModel.MAX_NAME_LENGTH, name.length)
        assertTrue(name.endsWith(".mp3"))

        assertEquals("周杰伦 - 晴天.flac", DownloadNameModel.buildFileName("...", "晴天", "周杰伦", ext = "flac"))
        assertEquals("fallback.flac", DownloadNameModel.buildFileName("///", "???", "___", ext = "flac", fallbackName = "fallback.mp3"))
    }

    @Test
    fun unknownPlaceholderKeptVisibleAndPreviewWorks() {
        val out = DownloadNameModel.buildFileName("{titl} - {artist}", "晴天", "周杰伦", ext = "mp3")
        assertEquals("{titl} - 周杰伦.mp3", out)
        assertEquals("周杰伦 - 晴天.flac", DownloadNameModel.previewFileName(""))
        assertTrue(DownloadNameModel.PLACEHOLDERS.size == 6)
    }
}
