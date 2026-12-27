package com.re.music.data.musicfree

import com.re.music.data.online.Source
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MfModelTest {

    @Test
    fun `normalize ESM export default to CommonJS`() {
        val out = MfModel.normalizeSource("export default { platform: 'demo', async search() { return { data: [] } } };")
        assertTrue(out.startsWith("module.exports ="))
        assertEquals("module.exports = { a: 1 }", MfModel.normalizeSource("module.exports = { a: 1 }"))
    }

    @Test
    fun `parse search result and rebuild fallback item roundtrip`() {
        val json = """{"isEnd":false,"data":[
          {"id":"abc1","title":"歌A","artist":"歌手A","album":"专辑","duration":200,"artwork":"https://img/a.jpg"},
          {"id":"abc2","title":"","artist":"空标题忽略"}
        ]}"""
        val parsed = MfModel.parseSearchResult("mf_demo", json, 20)
        assertEquals(1, parsed.songs.size)
        val s = parsed.songs[0]
        assertEquals(Source.PLUGIN, s.source)
        assertEquals("mf_demo_abc1", s.id)
        assertEquals("mf:mf_demo", s.extra)
        assertEquals(200_000L, s.durationMs)
        assertTrue(MfModel.isMfExtra(s.extra))
        assertEquals("mf_demo", MfModel.pluginIdOfExtra(s.extra))

        val rawMap = MfModel.extractRawItems("mf_demo", json)
        assertTrue("mf_demo_abc1" in rawMap)
        val rebuild = org.json.JSONObject(MfModel.rebuildMusicItem(s))
        assertEquals("abc1", rebuild.getString("id"))
        assertEquals(200L, rebuild.getLong("duration"))
    }

    @Test
    fun `media url and lyric result variants parse`() {
        assertEquals("https://a.com/1.mp3", MfModel.parseMediaUrl("""{"url":"https://a.com/1.mp3"}"""))
        assertEquals("https://a.com/2.mp3", MfModel.parseMediaUrl(""""https://a.com/2.mp3""""))
        assertNull(MfModel.parseMediaUrl("null"))
        assertEquals("[00:01.00]你好", MfModel.parseLyricText("""{"lrc":"[00:01.00]你好"}"""))
    }

    @Test
    fun `appendQuery and SSRF guard`() {
        val u = MfModel.appendQuery("https://api.example.com/search", """{"kw":"晴天 a","page":1,"empty":null}""")
        assertTrue(u.startsWith("https://api.example.com/search?"))
        assertTrue("page=1" in u && "kw=" in u)
        assertFalse("null" in u)

        assertTrue(MfModel.isPublicHttpUrl("https://music.163.com/api/song"))
        assertFalse(MfModel.isPublicHttpUrl("http://127.0.0.1:8080/"))
        assertFalse(MfModel.isPublicHttpUrl("http://localhost/api"))
        assertFalse(MfModel.isPublicHttpUrl("http://192.168.1.1/admin"))
        assertFalse(MfModel.isPublicHttpUrl("http://172.16.0.5/"))
        assertFalse(MfModel.isPublicHttpUrl("file:///data/data/com.re.music/x"))
    }
}
