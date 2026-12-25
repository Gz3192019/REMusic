package com.re.music.data

import com.re.music.data.library.matchesArtist
import com.re.music.data.library.normalizeAlbums
import com.re.music.data.library.normalizeArtists
import com.re.music.data.library.parseProtectedArtistNames
import com.re.music.data.library.splitArtistNames
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryNormalizerTest {

    private fun t(
        id: Long,
        artist: String,
        album: String = "专辑",
        albumArtist: String = "",
        albumId: Long = 1L,
        uri: String = "content://media/external/audio/media/$id",
    ) = Track(id, "song$id", artist, album, 200_000L, "flac", albumId = albumId, uri = uri, albumArtist = albumArtist)

    @Test
    fun splitSeparatorsWithProtectedSlashName() {
        val raw = "周杰伦 / 林俊杰; 陈奕迅；王菲、 邓紫棋 &  AC/DC "
        val names = splitArtistNames(raw, true, setOf("AC/DC"))
        assertEquals(listOf("周杰伦", "林俊杰", "陈奕迅", "王菲", "邓紫棋", "AC/DC"), names)
    }

    @Test
    fun splitDedupeCaseAndDisabledMode() {
        assertEquals(listOf("Jay"), splitArtistNames("Jay; jay / JAY"))
        assertEquals(listOf("周杰伦 / 林俊杰"), splitArtistNames("周杰伦 / 林俊杰", splitEnabled = false))
        assertTrue(splitArtistNames("<unknown>").isEmpty())
    }

    @Test
    fun parseProtectedKeepsSlashAndAmpersandNames() {
        val set = parseProtectedArtistNames("AC/DC, Simon & Garfunkel\nAC/DC")
        assertEquals(setOf("AC/DC", "Simon & Garfunkel"), set)
    }

    @Test
    fun albumMergeCombinesDifferentAlbumIdsByAlbumNameAndAlbumArtist() {
        val a = t(1, "The Beatles", album = "Abbey Road", albumArtist = "", albumId = 10)
        // 第二首 albumId 不同、大小写/空格略差、显式写了 albumArtist，但能跟第一首回退 artist 合并
        val b = t(2, "The Beatles", album = "  abbey road ", albumArtist = "the beatles", albumId = 20)
        val c = t(3, "Other Band", album = "Abbey Road", albumArtist = "Other Band", albumId = 10)

        val mergeOn = normalizeAlbums(listOf(a, b, c), mergeByAlbumArtist = true)
        assertEquals(2, mergeOn.size)
        val merged = mergeOn.first { it.tracks.size == 2 }
        assertEquals("Abbey Road", merged.title)
        assertEquals("The Beatles", merged.artistLabel)

        // 关闭合并开关后退回按 albumId 聚合
        val legacy = normalizeAlbums(listOf(a, b), mergeByAlbumArtist = false)
        assertEquals(2, legacy.size)
    }

    @Test
    fun multiArtistsAppearUnderEachSplitArtistWithoutDuplicates() {
        val t1 = t(1, "周杰伦 / 林俊杰", album = "合唱")
        val t2 = t(2, "林俊杰; 林俊杰", album = "独唱")
        val t3 = Track(3, "online", "周杰伦", "专辑", 1, "mp3", uri = "https://example.com/a.mp3")

        val artists = normalizeArtists(listOf(t1, t2, t3), splitEnabled = true)
        val map = artists.associate { it.name to it.tracks.map { x -> x.id } }
        assertEquals(listOf(1L), map["周杰伦"])
        assertEquals(setOf(1L, 2L), map["林俊杰"]?.toSet())
        assertEquals(2, map["林俊杰"]?.size)
        assertFalse(map.containsKey("周杰伦 / 林俊杰"))

        assertTrue(matchesArtist(t1, "林俊杰"))
        assertFalse(matchesArtist(t1, "张学友"))
    }
}
