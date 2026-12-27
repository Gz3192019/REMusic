package com.re.music.data.share

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IslandShareModelTest {

    @Test
    fun `direct links match official templates`() {
        assertEquals("https://music.163.com/song?id=347230", IslandShareModel.directLink("347230", "NETEASE"))
        assertEquals("https://y.qq.com/n/ryqq/songDetail/0039MnYb0qxYhV", IslandShareModel.directLink("123", "QQ", "0039MnYb0qxYhV"))
        assertEquals("https://www.kuwo.cn/play_detail/882177", IslandShareModel.directLink("882177", "KUWO"))
        assertNull(IslandShareModel.directLink("abc", "NETEASE"))
        assertNull(IslandShareModel.directLink("123", "KUGOU"))
    }

    @Test
    fun `island param json has param_v2 param_island shareData structure`() {
        val raw = IslandShareModel.buildIslandParam("晴天", "周杰伦", "https://music.163.com/song?id=1")
        val shareData = JSONObject(raw)
            .getJSONObject("param_v2")
            .getJSONObject("param_island")
            .getJSONObject("shareData")
        assertEquals("晴天", shareData.getString("title"))
        assertEquals("周杰伦", shareData.getString("content"))
        assertEquals("https://music.163.com/song?id=1", shareData.getString("shareContent"))
    }

    @Test
    fun `netease fallback match handles parenthesized suffix and multi artist`() {
        val candidates = listOf(
            Triple("10", "晴天 (Live)", "别人"),
            Triple("11", "晴天", "周杰伦"),
            Triple("12", "晴天", "周杰伦"),
        )
        assertEquals("https://music.163.com/song?id=11", IslandShareModel.pickNeteaseMatch("晴天 (伴奏版)", "周杰伦 / 某某", candidates))
        assertNull(IslandShareModel.pickNeteaseMatch("完全不存在的歌XYZ", "无名", candidates))
    }
}
