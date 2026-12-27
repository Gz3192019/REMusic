package com.re.music.data

import com.re.music.data.ai.AiExplainModel
import com.re.music.data.online.ListenMoeModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ListenMoeAndAiModelTest {

    @Test
    fun `listen moe graphql parsing extracts song artist cover`() {
        val sample = """
            {"data":{"playStatistics":{"songs":[
              {"song":{"id":"101","title":"星座になれたら","duration":240,"artists":[{"name":"結束バンド"}],"albums":[{"name":"結束バンド","image":"abc.jpg"}]}},
              {"song":{"id":"102","title":"Some Song","titleRomaji":"Some Song","duration":180,"artists":[{"name":"A"},{"name":"B"}],"albums":[]}}
            ]}}}
        """.trimIndent()
        val list = ListenMoeModel.parseRecent(sample)
        assertEquals(2, list.size)
        assertEquals("結束バンド", list[0].artist)
        assertTrue(list[0].coverUrl.contains("abc.jpg") && list[0].coverUrl.startsWith("https://cdn.listen.moe/covers/"))
        assertEquals("A / B", list[1].artist)
        val track = ListenMoeModel.streamTrack(ListenMoeModel.Channel.JPOP)
        assertEquals("RADIO", track.format)
        assertTrue(track.id < 0L)
        assertEquals("https://listen.moe/fallback", track.uri)
    }

    @Test
    fun `ai completion url normalize and reply parsing`() {
        assertEquals("https://api.deepseek.com/v1/chat/completions", AiExplainModel.completionUrl("https://api.deepseek.com/v1/"))
        assertEquals("https://example.com/v1/chat/completions", AiExplainModel.completionUrl("https://example.com/v1/chat/completions"))
        val raw = """{"choices":[{"message":{"role":"assistant","content":"这是一段解读"}}]}"""
        assertEquals("这是一段解读", AiExplainModel.parseReply(raw))
        val body = AiExplainModel.buildBody("test-model", "晴天", "周杰伦", "叶惠美", "[00:01.00]故事的小黄花")
        assertTrue(body.contains("晴天") && body.contains("test-model"))
    }
}
