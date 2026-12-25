package com.re.music.data.online

import com.re.music.feature.online.playlistSubtitle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistHubNoteTest {

    @Test
    fun noNoteWhenFullyLoaded() {
        assertEquals("", PlaylistHub.qqTruncationNote(loaded = 120, total = 120))
    }

    @Test
    fun noteWhenTotalExceedsLoaded() {
        val note = PlaylistHub.qqTruncationNote(loaded = 1200, total = 1500)
        assertTrue(note.contains("1200"))
        assertTrue(note.contains("1500"))
    }

    @Test
    fun noteAtPageCapEvenIfTotalUnknown() {
        val note = PlaylistHub.qqTruncationNote(loaded = 1200, total = 0)
        assertTrue(note.contains("1200"))
        assertTrue(note.contains("上限"))
    }

    @Test
    fun playlistSubtitleShowsOriginTag() {
        val selfBuilt = MyPlaylistStore.Entry(
            source = Source.QQ,
            id = "1",
            name = "我的歌单",
            count = 15,
            origin = MyPlaylistStore.Origin.ACCOUNT,
        )
        assertTrue(playlistSubtitle(selfBuilt).contains("自建"))
        val favorite = selfBuilt.copy(origin = MyPlaylistStore.Origin.FAVORITE, count = 12)
        assertTrue(playlistSubtitle(favorite).contains("收藏"))
        val imported = selfBuilt.copy(origin = MyPlaylistStore.Origin.IMPORTED, count = 0)
        assertTrue(playlistSubtitle(imported).contains("手动导入"))
    }
}
