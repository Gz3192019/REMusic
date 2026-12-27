package com.re.music.play.web

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebRemoteModelTest {

    @Test
    fun `query parsing and token auth`() {
        val q = WebRemoteModel.parseQuery("/api/cmd?token=abc123&cmd=jump&value=3")
        assertEquals("abc123", q["token"])
        assertTrue(WebRemoteModel.isAuthorized("abc123", q))
        assertFalse(WebRemoteModel.isAuthorized("other", q))
        assertEquals("jump" to 3L, WebRemoteModel.parseCommand(q))
        assertEquals("" to 0L, WebRemoteModel.parseCommand(mapOf("cmd" to "shutdown", "token" to "abc123")))
    }

    @Test
    fun `state json shape matches frontend`() {
        val s = JSONObject(WebRemoteModel.stateJson(true, "歌名", "歌手", true, 12_000L, 180_000L, listOf("A", "B"), 1))
        assertTrue(s.getBoolean("ok"))
        assertTrue(s.getBoolean("isPlaying"))
        assertEquals(1, s.getInt("curIndex"))
        assertEquals(2, s.getJSONArray("queue").length())
        assertTrue(WebRemoteModel.INDEX_HTML.contains("/api/state"))
    }
}
