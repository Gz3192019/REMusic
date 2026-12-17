package com.re.music.data.online

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 锁死 QQ 搜索请求体里那些「改一个值就整站搜不到歌」的参数。
 *
 * 2026-12-15 回归：`search_type=1` 时接口回 `code=0` 但 `song.list` 恒为空，
 * QQ 内置音源在源中心表现为「搜索永远 0 条」。改成 0 才恢复。
 */
class QqSearchPayloadTest {

    @Test
    fun `search_type 必须是 0 才有单曲结果`() {
        val payload = OnlineSearch.qqSearchPayload("晴天", 12, "0")
        val param = payload.getJSONObject("req").getJSONObject("param")
        assertEquals(0, param.getInt("search_type"))
    }

    @Test
    fun `请求体其它关键参数保持原样`() {
        val payload = OnlineSearch.qqSearchPayload("晴天", 12, "123456")
        val comm = payload.getJSONObject("comm")
        assertEquals(19, comm.getInt("ct"))
        assertEquals(1859, comm.getInt("cv"))
        assertEquals("123456", comm.getString("uin"))

        val req = payload.getJSONObject("req")
        assertEquals("DoSearchForQQMusicDesktop", req.getString("method"))
        assertEquals("music.search.SearchCgiService", req.getString("module"))

        val param = req.getJSONObject("param")
        assertEquals("晴天", param.getString("query"))
        assertEquals(12, param.getInt("num_per_page"))
        assertEquals(1, param.getInt("page_num"))
    }
}
