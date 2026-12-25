package com.re.music.feature.search

import com.re.music.data.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryTagQueryTest {

    private fun t(
        id: Long,
        title: String,
        artist: String,
        format: String = "flac",
        path: String,
    ) = Track(id, title, artist, "专辑", 200_000L, format, path = path, fileSize = 10_000_000L)

    private val songs = listOf(
        t(1, "晴天", "周杰伦", "flac", "/music/华语/01 晴天.flac"),
        t(2, "Live Intro", "Unknown", "mp3", "/music/live/intro_edit.mp3"),
        t(3, "夜曲", "周杰伦", "ape", "/music/华语/夜曲.ape"),
    )

    @Test
    fun parsePlainAndFieldTokens() {
        val terms = parseTagQuery("周杰伦 format:flac 歌手：林俊杰")
        assertEquals(3, terms.size)
        assertEquals(null, terms[0].restrictTo)
        assertEquals("周杰伦", terms[0].text)
        assertEquals(TrackSearchTag.FORMAT, terms[1].restrictTo)
        assertEquals("flac", terms[1].text)
        assertEquals(TrackSearchTag.ARTIST, terms[2].restrictTo)
        assertEquals("林俊杰", terms[2].text)

        assertEquals(TrackSearchTag.TITLE, parseTagQuery("歌名：晴天")[0].restrictTo)
        assertEquals("flac", parseTagQuery("format:.flac")[0].text)
        // 未认识的标签前缀按普通关键词整段保留
        val unknown = parseTagQuery("foo:bar")[0]
        assertEquals(null, unknown.restrictTo)
        assertEquals("foo:bar", unknown.text)
    }

    @Test
    fun formatFilterOnlyMatchesFormat() {
        val hits = filterLocalTracks(songs, "format:flac")
        assertEquals(listOf(1L), hits.map { it.id })

        val apeHits = filterLocalTracks(songs, "格式:ape")
        assertEquals(listOf(3L), apeHits.map { it.id })
    }

    @Test
    fun artistPrefixDoesNotMatchFilenameOrTitle() {
        // "intro" 出现在文件名 intro_edit 与标题 Live Intro 中，但歌手是 Unknown
        val byArtist = filterLocalTracks(songs, "artist:intro")
        assertTrue(byArtist.isEmpty())
        val byFile = filterLocalTracks(songs, "file:intro")
        assertTrue(byFile.map { it.id }.contains(2L))
    }

    @Test
    fun unrestrictedCanMatchFormatAndPathAndRespectLimit() {
        assertTrue(filterLocalTracks(songs, "flac").any { it.id == 1L })
        assertTrue(filterLocalTracks(songs, "path:live").any { it.id == 2L })
        assertEquals(1, filterLocalTracks(songs, "周杰伦", limit = 1).size)
    }

    @Test
    fun fileNameStemExtraction() {
        assertEquals("01. Intro", fileNameStemOfPath("/a/b/01. Intro.flac"))
        assertEquals("song.mp3", fileNameOfPath("/a/song.mp3"))
        assertEquals("", fileNameOfPath(""))
    }
}
