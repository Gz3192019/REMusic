package com.re.music.data

import com.re.music.data.track.TrackShareModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackShareModelTest {

    private fun t(
        id: Long = 1L,
        title: String = "晴天",
        artist: String = "周杰伦",
        album: String = "叶惠美",
        format: String = "flac",
        uri: String = "content://media/external/audio/media/1",
        onlineSource: String = "",
        onlineId: String = "",
    ) = Track(id, title, artist, album, 240_000L, format, uri = uri, onlineSource = onlineSource, onlineId = onlineId)

    @Test
    fun localContentUriCanShareAudioFile() {
        assertTrue(TrackShareModel.canShareAudioFile(t()))
        assertFalse(TrackShareModel.canShareAudioFile(t(uri = "file:///sdcard/a.flac")))
        assertFalse(TrackShareModel.canShareAudioFile(t(uri = "")))
        // 本地歌匹配过封面 onlineId 非空，只要 MediaStore content uri 在仍可分享文件
        assertTrue(TrackShareModel.canShareAudioFile(t(onlineId = "123", onlineSource = "NETEASE")))
        // 在线负 id 歌曲不分享本地流，走文案链接
        assertFalse(TrackShareModel.canShareAudioFile(t(id = -99L, uri = "https://example.com/a.mp3")))
    }

    @Test
    fun audioMimeTypeMapping() {
        assertEquals("audio/flac", TrackShareModel.audioMimeType(t(format = "FLAC")))
        assertEquals("audio/mpeg", TrackShareModel.audioMimeType(t(format = "MP3")))
        assertEquals("audio/mp4", TrackShareModel.audioMimeType(t(format = "m4a")))
        assertEquals("audio/ogg", TrackShareModel.audioMimeType(t(format = "opus")))
        assertEquals("audio/wav", TrackShareModel.audioMimeType(t(format = "wav")))
        assertEquals("audio/x-ms-wma", TrackShareModel.audioMimeType(t(format = "wma")))
        assertEquals("audio/*", TrackShareModel.audioMimeType(t(format = "未知")))
        assertEquals("audio/*", TrackShareModel.audioMimeType(t(format = "")))
    }

    @Test
    fun officialSongUrlOnlyForReliablePlatforms() {
        assertEquals("https://music.163.com/song?id=186016", TrackShareModel.officialSongUrl(t(onlineSource = "NETEASE", onlineId = "186016")))
        assertEquals("https://music.163.com/song?id=186016", TrackShareModel.officialSongUrl(t(onlineSource = "网易云", onlineId = "186016")))
        assertEquals("https://y.qq.com/n/ryqq/songDetail/abc123", TrackShareModel.officialSongUrl(t(onlineSource = "QQ", onlineId = "abc123")))
        assertEquals("https://www.kuwo.cn/play_detail/12345", TrackShareModel.officialSongUrl(t(onlineSource = "KUWO", onlineId = "12345")))
        assertEquals("https://music.migu.cn/v3/music/song/987", TrackShareModel.officialSongUrl(t(onlineSource = "咪咕", onlineId = "987")))
        // 数字校验：非数字 id 不给拼数字型链接
        assertNull(TrackShareModel.officialSongUrl(t(onlineSource = "NETEASE", onlineId = "abc")))
        assertNull(TrackShareModel.officialSongUrl(t(onlineSource = "KUWO", onlineId = "abc")))
        // 酷狗等不拼不可靠外链
        assertNull(TrackShareModel.officialSongUrl(t(onlineSource = "KUGOU", onlineId = "abcdef")))
        assertNull(TrackShareModel.officialSongUrl(t()))
    }

    @Test
    fun buildShareTextFormatsCleanly() {
        val withLink = TrackShareModel.buildShareText(t(onlineSource = "NETEASE", onlineId = "186016"))
        assertEquals("《晴天》 - 周杰伦 · 专辑《叶惠美》\nhttps://music.163.com/song?id=186016", withLink)
        assertEquals("《晴天》 - 周杰伦 · 专辑《叶惠美》", TrackShareModel.buildShareText(t()))
        assertEquals("《晴天》 - 周杰伦", TrackShareModel.buildShareText(t(album = "未知专辑")))
        assertEquals("《晴天》", TrackShareModel.buildShareText(t(artist = "", album = "")))
        assertEquals("《未知歌曲》", TrackShareModel.buildShareText(t(title = " ", artist = "", album = "")))
    }
}
