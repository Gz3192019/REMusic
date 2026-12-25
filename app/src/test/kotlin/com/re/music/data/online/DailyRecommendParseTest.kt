package com.re.music.data.online

import java.security.MessageDigest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DailyRecommendParseTest {

    @Test
    fun 酷狗签名与参数顺序无关_且随body变化() {
        val a = mapOf("b" to "2", "a" to "1", "c" to "中文参数")
        val b = mapOf("a" to "1", "c" to "中文参数", "b" to "2")
        val expectedInput = "OIlwieks28dk2k092lksi2UIkpa=1b=2c=中文参数bodyOIlwieks28dk2k092lksi2UIkp"
        val expected = MessageDigest.getInstance("MD5")
            .digest(expectedInput.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

        assertEquals(expected, PlaylistHub.kugouSign(a, "body"))
        assertEquals(expected, PlaylistHub.kugouSign(b, "body"))
        assertNotEquals(expected, PlaylistHub.kugouSign(a, "other"))
        assertEquals(32, PlaylistHub.kugouSign(a).length)
    }

    @Test
    fun 酷狗日推解析_字段时长封面专辑与去重() {
        val json = JSONObject(
            """
            {
              "status": 1,
              "error_code": 0,
              "data": {
                "creation_date": "20261224",
                "song_list": [
                  {
                    "hash": "HASH1",
                    "songname": "歌A",
                    "author_name": "歌手A",
                    "album_name": "专A",
                    "album_id": 12345,
                    "time_length": 214,
                    "sizable_cover": "http://imge.kugou.com/soft/collection/{size}/abc.jpg"
                  },
                  {
                    "hash": "HASH1",
                    "songname": "歌A重复"
                  },
                  {
                    "audio_id": 999,
                    "songname": "歌B",
                    "singerinfo": [{"name": "歌手B"}],
                    "audio_info": {"timelength": 240000}
                  },
                  {
                    "hash": "NO_TITLE",
                    "songname": ""
                  }
                ]
              }
            }
            """.trimIndent(),
        )
        val songs = PlaylistHub.parseKugouDailySongs(json)
        assertEquals(2, songs.size)

        val first = songs[0]
        assertEquals(Source.KUGOU, first.source)
        assertEquals("HASH1", first.id)
        assertEquals("歌A", first.title)
        assertEquals("歌手A", first.artist)
        assertEquals("专A", first.album)
        assertEquals(214_000L, first.durationMs)
        assertEquals("https://imge.kugou.com/soft/collection/400/abc.jpg", first.coverUrl)
        assertEquals("12345", first.extra)

        val second = songs[1]
        assertEquals("999", second.id)
        assertEquals("歌手B", second.artist)
        assertEquals(240_000L, second.durationMs)
        assertEquals("", second.extra)
    }

    @Test
    fun 酷狗日推非成功状态返回空() {
        val bad = JSONObject("""{"status": 0, "error_code": 20010, "error": "sign error"}""")
        assertTrue(PlaylistHub.parseKugouDailySongs(bad).isEmpty())
        val emptyData = JSONObject("""{"status": 1, "data": {}}""")
        assertTrue(PlaylistHub.parseKugouDailySongs(emptyData).isEmpty())
    }

    @Test
    fun QQ雷达解析_兼容Track包裹_提取mediaMid并去重() {
        val data = JSONObject(
            """
            {
              "HasMore": true,
              "VecSongs": [
                {
                  "Track": {
                    "mid": "m1",
                    "name": "歌1",
                    "interval": 180,
                    "singer": [{"name": "甲"}, {"name": "乙"}],
                    "album": {"mid": "al1", "name": "专辑1"},
                    "file": {"media_mid": "mm1"}
                  }
                },
                {
                  "Track": {"mid": "m1", "name": "重复歌"}
                },
                {
                  "mid": "m2",
                  "name": "歌2",
                  "interval": 205,
                  "singer": [{"name": "丙"}]
                }
              ]
            }
            """.trimIndent(),
        )
        val (songs, hasMore) = PlaylistHub.parseQqRadarData(data)
        assertTrue(hasMore)
        assertEquals(2, songs.size)
        assertEquals(Source.QQ, songs[0].source)
        assertEquals("m1", songs[0].id)
        assertEquals("甲 / 乙", songs[0].artist)
        assertEquals("mm1", songs[0].mediaMid)
        assertEquals(180_000L, songs[0].durationMs)
        assertEquals("https://y.gtimg.cn/music/photo_new/T002R300x300M000al1.jpg", songs[0].coverUrl)
        assertEquals("m2", songs[1].mediaMid)
    }

    @Test
    fun QQ雷达空数据不崩() {
        val (songs, hasMore) = PlaylistHub.parseQqRadarData(JSONObject("{}"))
        assertTrue(songs.isEmpty())
        assertFalse(hasMore)
    }
}
