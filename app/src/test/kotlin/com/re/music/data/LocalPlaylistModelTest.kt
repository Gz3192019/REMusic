package com.re.music.data

import com.re.music.data.playlist.LocalPlaylist
import com.re.music.data.playlist.LocalPlaylistItem
import com.re.music.data.playlist.LocalPlaylistModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalPlaylistModelTest {

    private fun localItem(id: Long, title: String) = LocalPlaylistItem(
        localTrackId = id, title = title, artist = "歌手$title", path = "/sdcard/$title.mp3", uri = "content://media/$id",
    )

    private fun onlineItem(id: String, title: String) = LocalPlaylistItem(
        title = title, artist = "在线歌手", onlineId = id, onlineSource = "PLUGIN", onlineExtra = "mf_test",
        onlineMediaMid = "mid_$id",
    )

    @Test
    fun `local and online items keep identity and roundtrip json`() {
        val pl = LocalPlaylist(
            id = "p1", name = "我的本地歌单", createdAt = 123L,
            items = listOf(localItem(11L, "晴天"), onlineItem("abc", "周杰伦精选")),
        )
        val raw = LocalPlaylistModel.exportJson(listOf(pl))
        val back = LocalPlaylistModel.importJson(raw)
        assertEquals(1, back.size)
        assertEquals(pl, back[0])
        assertEquals(11L, back[0].items[0].toTrack().id)
        assertEquals("content://media/11", back[0].items[0].toTrack().uri)
        val ot = back[0].items[1].toTrack()
        assertTrue(ot.id < 0L)
        assertEquals("PLUGIN", ot.onlineSource)
        assertEquals("abc", ot.onlineId)
        assertEquals("mf_test", ot.onlineExtra)
        assertEquals("mid_abc", ot.onlineMediaMid)
        assertEquals("", back[0].items[1].toTrack().uri)
    }

    @Test
    fun `appendDistinct dedupes and move reorders safely`() {
        val base = listOf(localItem(1L, "A"), onlineItem("x", "B"))
        val (next, added) = LocalPlaylistModel.appendDistinct(
            base,
            listOf(localItem(1L, "A"), localItem(2L, "C"), onlineItem("x", "B")),
        )
        assertEquals(1, added)
        assertEquals(3, next.size)
        val moved = LocalPlaylistModel.move(next, 2, 0)
        assertEquals(listOf(2L, 1L), listOf(moved[0].localTrackId, moved[1].localTrackId))
        assertEquals(next, LocalPlaylistModel.move(next, -1, 0))
    }

    @Test
    fun `m3u8 roundtrip preserves online metadata and parses third party m3u`() {
        val pl = LocalPlaylist(
            id = "p2", name = "导出测试",
            items = listOf(localItem(5L, "夜曲"), onlineItem("mid123", "稻香")),
        )
        val text = LocalPlaylistModel.exportM3u8(pl)
        assertTrue(text.startsWith("#EXTM3U"))
        val parsed = LocalPlaylistModel.parseM3u8(text)
        assertEquals(pl.items, parsed)

        val thirdParty = """
            #EXTM3U
            #EXTINF:200,陈奕迅 - 富士山下
            /storage/emulated/0/Music/fuji.mp3
            #EXTINF:180,周杰伦 - 七里香
            https://example.com/qili.mp3
        """.trimIndent()
        val thirdParsed = LocalPlaylistModel.parseM3u8(thirdParty)
        assertEquals(2, thirdParsed.size)
        assertEquals("陈奕迅", thirdParsed[0].artist)
        assertEquals("富士山下", thirdParsed[0].title)
        assertEquals("/storage/emulated/0/Music/fuji.mp3", thirdParsed[0].path)
        assertEquals(200_000L, thirdParsed[0].durationMs)
    }

    @Test
    fun `dragStep swaps at half row and respects edges`() {
        val (idxDown, remDown) = LocalPlaylistModel.dragStep(0, 60f, 100f, 3)
        assertEquals(1, idxDown)
        assertEquals(-40f, remDown)
        val (idxUp, _) = LocalPlaylistModel.dragStep(1, -55f, 100f, 3)
        assertEquals(0, idxUp)
        val (top, _) = LocalPlaylistModel.dragStep(0, -200f, 100f, 3)
        assertEquals(0, top)
        val (bottom, _) = LocalPlaylistModel.dragStep(2, 300f, 100f, 3)
        assertEquals(2, bottom)
    }
}
