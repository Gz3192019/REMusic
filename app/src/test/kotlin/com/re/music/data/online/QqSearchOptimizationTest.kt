package com.re.music.data.online

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.0.72（O-10 / O-11 / O-12）QQ 搜索超取、降级词、文件名档位与票据透传。
 */
class QqSearchOptimizationTest {

    @Test
    fun `搜索超取上限保持四倍且封顶 80`() {
        assertEquals(4, OnlineSearch.qqSearchFetchLimit(1))
        assertEquals(40, OnlineSearch.qqSearchFetchLimit(10))
        assertEquals(80, OnlineSearch.qqSearchFetchLimit(20))
        assertEquals(80, OnlineSearch.qqSearchFetchLimit(50))
    }

    @Test
    fun `多词搜索无结果时退回首个词`() {
        assertEquals(listOf("晴天"), OnlineSearch.qqSearchQueries("晴天"))
        assertEquals(listOf("晴天 周杰伦", "晴天"), OnlineSearch.qqSearchQueries("晴天 周杰伦"))
        assertEquals(listOf("七里香-周杰伦", "七里香"), OnlineSearch.qqSearchQueries("七里香-周杰伦"))
        assertEquals(listOf("一路向北 — 周杰伦", "一路向北"), OnlineSearch.qqSearchQueries("一路向北 — 周杰伦"))
        assertTrue(OnlineSearch.qqSearchQueries("   ").isEmpty())
    }

    @Test
    fun `QQ 取流文件名档位先默认再 128k 和 320k`() {
        assertEquals(
            listOf("", "M500abcabc.mp3", "M800abcabc.mp3"),
            OnlineSearch.qqFilenameLadder(" abc "),
        )
        assertEquals(listOf(""), OnlineSearch.qqFilenameLadder("   "))
    }

    @Test
    fun `authst 优先从 qqmusic_key 或 qm_keyst 解析`() {
        assertEquals("ABCDEF", QqEkey.authstOf("uin=123456; qqmusic_key=ABCDEF; qm_keyst=SECOND"))
        assertEquals("SECOND", QqEkey.authstOf("uin=123456; qm_keyst=SECOND"))
        assertEquals("SECOND", QqEkey.authstOf("qqmusic_key=; qm_keyst=SECOND"))
        assertEquals("", QqEkey.authstOf("uin=123456; skey=@abc"))
        assertEquals("", QqEkey.authstOf(""))
    }

    @Test
    fun `ekey 请求把多个文件名合并到一次请求并带上 authst`() {
        val raw = QqEkey.buildRequest(
            module = "music.vkey.GetEkey",
            method = "GetEkey",
            filenames = listOf("M500abcabc.mp3", "M800abcabc.mp3"),
            mediaMid = "abc",
            songMid = "song1",
            uin = "123456",
            authst = "TICKET",
        )
        val root = JSONObject(raw)
        assertEquals("TICKET", root.getJSONObject("comm").getString("authst"))
        assertEquals("123456", root.getJSONObject("comm").getString("uin"))
        val req = root.getJSONObject("req")
        assertEquals("music.vkey.GetEkey", req.getString("module"))
        val param = req.getJSONObject("param")
        assertEquals("abc", param.getString("media_mid"))
        val filenames = param.getJSONArray("filename")
        assertEquals(2, filenames.length())
        assertEquals("M500abcabc.mp3", filenames.getString(0))
        assertEquals("M800abcabc.mp3", filenames.getString(1))
        assertEquals(JSONArray().put("song1").toString(), param.getJSONArray("songmid").toString())
    }

    @Test
    fun `没有 authst 时请求体不写空 authst`() {
        val raw = QqEkey.buildRequest("m", "M", listOf("x.mp3"), "abc", null, null, "")
        val comm = JSONObject(raw).getJSONObject("comm")
        assertFalse(comm.has("authst"))
        assertEquals("0", comm.getString("uin"))
        assertFalse(JSONObject(raw).getJSONObject("req").getJSONObject("param").has("songmid"))
    }
}
