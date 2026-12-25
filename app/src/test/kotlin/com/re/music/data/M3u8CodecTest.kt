package com.re.music.data

import com.re.music.data.util.M3u8Codec
import com.re.music.data.util.M3u8Entry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class M3u8CodecTest {

    private fun track(
        id: Long,
        title: String,
        artist: String = "",
        path: String = "",
        durationMs: Long = 180_000L,
        uri: String = "content://media/external/audio/media/$id",
    ) = Track(
        id = id,
        title = title,
        artist = artist,
        album = "",
        durationMs = durationMs,
        format = "mp3",
        uri = uri,
        path = path,
    )

    @Test
    fun encode_writesHeaderExtinfAndPath() {
        val text = M3u8Codec.encode(
            listOf(
                track(1, "晴天", "周杰伦", "/storage/emulated/0/Music/晴天.mp3", 269_000L),
                track(2, "无路径在线曲", "某人", ""),
            ),
        )
        val lines = text.trim().lines()
        assertEquals("#EXTM3U", lines[0])
        assertEquals("#EXTINF:269,周杰伦 - 晴天", lines[1])
        assertEquals("/storage/emulated/0/Music/晴天.mp3", lines[2])
        // 没有本地路径时退回 uri 写出，保证同机恢复时仍能定位到条目
        assertEquals(5, lines.size)
        assertEquals("content://media/external/audio/media/2", lines[4])
    }

    @Test
    fun encode_skipsEntriesWithoutAnyLocation() {
        val text = M3u8Codec.encode(listOf(track(1, "空", "x", "", uri = "")))
        assertEquals("#EXTM3U", text.trim())
    }

    @Test
    fun parse_handlesBomCrlfCommentsAndMissingTitle() {
        val raw = "\uFEFF#EXTM3U\r\n\r\n#EXTINF:123,歌手 - 歌名\r\n/storage/a.mp3\r\n# some comment\r\n/storage/b.flac\r\n"
        val entries = M3u8Codec.parse(raw)
        assertEquals(2, entries.size)
        assertEquals("/storage/a.mp3", entries[0].location)
        assertEquals("歌手 - 歌名", entries[0].title)
        assertEquals("/storage/b.flac", entries[1].location)
        assertEquals("", entries[1].title)
    }

    @Test
    fun parse_emptyTextReturnsEmpty() {
        assertTrue(M3u8Codec.parse("").isEmpty())
        assertTrue(M3u8Codec.parse("#EXTM3U\n\n").isEmpty())
    }

    @Test
    fun matchIds_prefersPathAndNormalizesSeparatorsAndCase() {
        val tracks = listOf(
            track(11, "晴天", "周杰伦", "/storage/emulated/0/Music/晴天.mp3"),
            track(12, "晴天", "周杰伦", "/storage/other/晴天.mp3"),
        )
        val text = "#EXTINF:1,别人\r\n/Storage/Emulated/0/Music/晴天.mp3\r\n"
        val ids = M3u8Codec.matchIds(M3u8Codec.parse(text), tracks)
        assertEquals(listOf(11L), ids)
    }

    @Test
    fun matchIds_fallsBackToArtistTitleKey() {
        val tracks = listOf(track(21, "七里香", "周杰伦", "/mnt/a/七里香.mp3"))
        val ids = M3u8Codec.matchIds(
            listOf(M3u8Entry("D:\\Music\\copy\\x.mp3", "周杰伦 - 七里香")),
            tracks,
        )
        assertEquals(listOf(21L), ids)
    }

    @Test
    fun matchIds_titleOnlyAndFileNameStem() {
        val tracks = listOf(
            track(31, "稻香", "周杰伦", "/mnt/a/稻香.mp3"),
            track(32, "夜曲", "周杰伦", "/mnt/a/夜曲.flac"),
        )
        val ids = M3u8Codec.matchIds(
            listOf(
                M3u8Entry("/other/place.mp3", "稻香"),
                M3u8Entry("D:\\olds\\夜曲.flac", ""),
            ),
            tracks,
        )
        assertEquals(listOf(31L, 32L), ids)
    }

    @Test
    fun matchIds_dedupesAndSkipsNonLocalTracks() {
        val tracks = listOf(
            track(41, "晴天", "周杰伦", "/mnt/a/晴天.mp3"),
            track(-7, "晴天", "周杰伦", "/mnt/b/晴天.mp3"),
        )
        val ids = M3u8Codec.matchIds(
            listOf(
                M3u8Entry("/mnt/a/晴天.mp3", ""),
                M3u8Entry("/mnt/a/晴天.mp3", ""),
                M3u8Entry("/mnt/nowhere.mp3", "周杰伦 - 晴天"),
            ),
            tracks,
        )
        assertEquals(listOf(41L), ids)
    }

    @Test
    fun roundTrip_matchesAllEncodedLocalTracks() {
        val tracks = listOf(
            track(51, "A", "甲", "/x/a.mp3"),
            track(52, "B", "乙", "/x/b.flac"),
        )
        val encoded = M3u8Codec.encode(tracks)
        val ids = M3u8Codec.matchIds(M3u8Codec.parse(encoded), tracks)
        assertEquals(listOf(51L, 52L), ids)
    }
}
