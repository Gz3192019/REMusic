package com.re.music.data.online

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.0.63 搜索/取流五项优化的确定性单测：
 * 洛雪熔断时钟、搜索相关度降权、全部搜索源过滤。
 */
class SearchOptimizationTest {

    private fun song(
        id: String,
        title: String,
        artist: String = "周杰伦",
        source: Source = Source.GD,
    ) = OnlineSong(source, id, title, artist, "", 0L)

    @Test
    fun 洛雪连续失败两次进入冷却_冷却结束后半开重试() {
        var now = 0L
        val fuse = LxFuse(failThreshold = 2, cooldownMs = 60_000L, now = { now })

        assertFalse(fuse.shouldSkip())
        fuse.recordFailure()
        assertFalse("单次失败不应熔断", fuse.shouldSkip())
        fuse.recordFailure()
        assertTrue("连续两次失败应进入冷却", fuse.shouldSkip())

        now = 59_999L
        assertTrue(fuse.shouldSkip())
        now = 60_000L
        assertFalse("冷却到期应自动允许半开重试", fuse.shouldSkip())

        fuse.recordFailure()
        assertTrue("半开再次失败应立即重新冷却", fuse.shouldSkip())

        fuse.recordSuccess()
        assertFalse("成功一次应完全恢复", fuse.shouldSkip())
        fuse.recordFailure()
        assertFalse("恢复后重新从一次失败计数", fuse.shouldSkip())
    }

    @Test
    fun 翻唱与营销前缀在查询不含标记时降权() {
        val cover = song("1", "晴天 (原唱 周杰伦)", artist = "RyaVocal")
        val clean = song("2", "晴天")
        val bili = song("3", "【Hi-Res无损音质】晴天")
        val live = song("4", "晴天 (Live)")
        val ranked = OnlineSearch.rank(listOf(cover, clean, bili, live), "晴天 周杰伦")

        assertEquals("原版应排在翻唱/现场之前", "2", ranked.first().id)
        assertTrue("翻唱不应排在无营销前缀的干净结果之前", ranked.indexOf(cover) > ranked.indexOf(clean))
        assertTrue("Live 不应排在干净结果之前", ranked.indexOf(live) > ranked.indexOf(clean))
        assertTrue("营销前缀 B站标题应略降权", ranked.indexOf(bili) > ranked.indexOf(clean))
    }

    @Test
    fun 查询自身包含标记时不降权() {
        val live = song("1", "晴天 (Live)")
        val clean = song("2", "晴天")
        // 同分时 sortedByDescending 稳定：输入里 live 在前，不应因 live 标记被压到后面
        val ranked = OnlineSearch.rank(listOf(live, clean), "晴天 live")
        assertEquals("1", ranked.first().id)
    }

    @Test
    fun 全部搜索排除GD独立子源但保留聚合与原生源() {
        SourceHealth.resetAll()
        val sources = OnlineSearch.searchAllSources()
        assertTrue("应保留 GD 聚合源", Source.GD in sources)
        assertTrue("应保留原生源", Source.NETEASE in sources && Source.KUWO in sources)
        assertTrue("不应包含任何 GD 独立子源", sources.none { it.gdRoot != null })
        assertTrue("不应包含 PLUGIN 之外的未知过滤异常", Source.PLUGIN in sources)
    }
}
