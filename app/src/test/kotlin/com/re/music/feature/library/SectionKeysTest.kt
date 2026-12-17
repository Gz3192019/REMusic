package com.re.music.feature.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 分组键与排序序号的规则锁定。
 *
 * v-1.0.44 给 [SectionKeys] 加了首字缓存与 Map 查表；缓存一旦写错，会表现为
 * 「同两个字在不同时间算出不同分组」这种最难查的问题，所以这里对每个分支都钉一条断言。
 */
class SectionKeysTest {

    @Test
    fun `数字开头归 0`() {
        assertEquals(SectionKeys.DIGIT, SectionKeys.of("123 序曲"))
        assertEquals(SectionKeys.DIGIT, SectionKeys.of("007"))
    }

    @Test
    fun `全角数字同样归 0`() {
        assertEquals(SectionKeys.DIGIT, SectionKeys.of("１２３"))
    }

    @Test
    fun `半角字母归大写本身`() {
        assertEquals("A", SectionKeys.of("Alan Walker"))
        assertEquals("Z", SectionKeys.of("Zedd"))
    }

    @Test
    fun `小写字母归大写`() {
        assertEquals("M", SectionKeys.of("mili"))
    }

    @Test
    fun `全角字母归对应半角大写`() {
        assertEquals("A", SectionKeys.of("Ａlan"))
        assertEquals("B", SectionKeys.of("ｂeta"))
    }

    @Test
    fun `空白标题归其它`() {
        assertEquals(SectionKeys.OTHER, SectionKeys.of(""))
        assertEquals(SectionKeys.OTHER, SectionKeys.of("   "))
    }

    @Test
    fun `符号开头归其它`() {
        assertEquals(SectionKeys.OTHER, SectionKeys.of("!!!")) // 首字 ! 落不到任何边界字之前
        assertEquals(SectionKeys.OTHER, SectionKeys.of("「引用」"))
    }

    @Test
    fun `汉字按拼音首字母归属`() {
        assertEquals("A", SectionKeys.of("啊"))
        assertEquals("B", SectionKeys.of("芭"))
        assertEquals("Z", SectionKeys.of("匝"))
    }

    @Test
    fun `标题前导空白不影响分组`() {
        assertEquals("A", SectionKeys.of("  啊"))
        assertEquals(SectionKeys.DIGIT, SectionKeys.of("\t9"))
    }

    @Test
    fun `同一首字重复调用结果一致`() {
        // 缓存路径与冷路径必须给出同一个键，否则排序会随调用次序漂移。
        val first = SectionKeys.of("晴天")
        repeat(50) { assertEquals(first, SectionKeys.of("晴天")) }
    }

    @Test
    fun `rank 与 order 下标一致`() {
        SectionKeys.order.forEachIndexed { index, key ->
            assertEquals(index, SectionKeys.rank(key))
        }
    }

    @Test
    fun `rank 对未知键排到最后`() {
        assertEquals(SectionKeys.order.size, SectionKeys.rank("?"))
        assertEquals(SectionKeys.order.size, SectionKeys.rank(""))
    }

    @Test
    fun `order 是 数字 字母 其它 且不重复`() {
        assertEquals(SectionKeys.DIGIT, SectionKeys.order.first())
        assertEquals(SectionKeys.OTHER, SectionKeys.order.last())
        assertEquals(28, SectionKeys.order.size)
        assertEquals(SectionKeys.order.size, SectionKeys.order.distinct().size)
        // 数字与字母之间、字母与其它之间都要有确定顺序
        assertTrue(SectionKeys.rank(SectionKeys.DIGIT) < SectionKeys.rank("A"))
        assertTrue(SectionKeys.rank("Z") < SectionKeys.rank(SectionKeys.OTHER))
    }

    @Test
    fun `排序按键与标题得到稳定分组`() {
        // 复刻 AllSongsPage 的排序口径：先分组序号，再标题。
        val titles = listOf("晴天", "Zedd", "123", "Alan", "啊", "「引用」", "芭")
        val sorted = titles
            .map { it to SectionKeys.of(it) }
            .sortedWith(compareBy({ SectionKeys.rank(it.second) }, { it.first }))
            .map { it.first }
        // 晴天 → 拼音首字母 Q，落在 Z 之前；「引用」的「「归 #，排最后。
        assertEquals(listOf("123", "Alan", "啊", "芭", "晴天", "Zedd", "「引用」"), sorted)
    }
}
