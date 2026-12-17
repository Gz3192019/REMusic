package com.re.music.data.online

import com.re.music.data.Track
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 冷启动批量回填查表的回归测试（v-1.0.46）。
 *
 * 逐首 cached() 会把「哪条该查、哪条跳过」的逻辑散在界面循环里；
 * 抽成纯函数后在这里锁死：已有在线 id 的不查、未命中的跳过、key 走归一化。
 */
class LocalMatcherBatchTest {

    private fun track(
        id: Long,
        artist: String,
        title: String,
        onlineId: String = "",
    ) = Track(id, title, artist, "", 0L, "MP3", onlineId = onlineId)

    @Test
    fun 批量查表返回命中项且跳过已有在线id的曲目() {
        val tracks = listOf(
            track(1, "周杰伦", "晴天"),
            track(2, "周杰伦", "以父之名"),
            track(3, "Taylor Swift", "Blank Space", onlineId = "online-3"),
        )
        val seen = ArrayList<String>()
        val result = LocalMatcher.batchLookup(tracks) { key ->
            seen += key
            if (key == "周杰伦|晴天") {
                LocalMatcher.Match("n1", "NETEASE", "", "http://cover", 0.9f, "叶惠美")
            } else {
                null
            }
        }
        assertEquals(setOf(1L), result.keys)
        assertEquals("n1", result[1L]?.onlineId)
        assertEquals(listOf("周杰伦|晴天", "周杰伦|以父之名"), seen)
    }

    @Test
    fun 查表key经过归一化() {
        var key = ""
        LocalMatcher.batchLookup(listOf(track(9, " 周杰伦 ", "晴天 (Live)"))) {
            key = it
            null
        }
        assertEquals("周杰伦|晴天", key)
    }
}
