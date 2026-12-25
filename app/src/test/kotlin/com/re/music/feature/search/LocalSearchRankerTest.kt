package com.re.music.feature.search

import com.re.music.data.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.0.88 本地搜索 2.0 回归测试。
 *
 * JVM 单测里没有 Android ICU，注入一份只覆盖测试用字的拼音表来验证匹配/打分逻辑；
 * 真机上仍由 AndroidPinyinProvider 走 `Transliterator("Han-Latin")`。
 */
class LocalSearchRankerTest {

    private object TestPinyin : PinyinProvider {
        private val table = mapOf(
            '周' to "zhou", '杰' to "jie", '伦' to "lun", '林' to "lin", '俊' to "jun",
            '晴' to "qing", '天' to "tian", '夜' to "ye", '曲' to "qu",
            '叶' to "ye", '惠' to "hui", '美' to "mei",
            '七' to "qi", '里' to "li", '香' to "xiang",
            '稻' to "dao", '结' to "jie", '论' to "lun",
            '以' to "yi", '父' to "fu", '之' to "zhi", '名' to "ming",
        )

        override fun transliterate(text: String): PinyinResult? {
            val full = StringBuilder()
            val initials = StringBuilder()
            var hasHan = false
            for (char in text) {
                val syllable = table[char]
                if (syllable != null) {
                    full.append(syllable)
                    initials.append(syllable.first())
                    hasHan = true
                } else if (char.isLetterOrDigit()) {
                    val lower = char.lowercaseChar()
                    full.append(lower)
                    initials.append(lower)
                }
            }
            return if (hasHan) PinyinResult(full.toString(), initials.toString()) else null
        }
    }

    private fun track(
        id: Long,
        title: String,
        artist: String = "某歌手",
        album: String = "某专辑",
        path: String = "",
    ) = Track(
        id = id,
        title = title,
        artist = artist,
        album = album,
        durationMs = 200_000L,
        format = "flac",
        path = path,
    )

    private val library = listOf(
        track(1, "晴天", "周杰伦", "叶惠美", "/music/华语/晴天.flac"),
        track(2, "七里香", "周杰伦", "七里香", "/music/华语/七里香.flac"),
        track(3, "以父之名", "周杰伦", "叶惠美", "/music/华语/以父之名.flac"),
        track(4, "夜曲", "林俊杰", "十一月的萧邦", "/music/华语/夜曲.flac"),
        track(5, "Love Story", "Taylor Swift", "Fearless", "/music/欧美/Love Story.flac"),
        track(6, "Blue Sky", "Someone", "Jazz Album", "/music/欧美/Blue Sky.flac"),
    )

    private fun ids(query: String) = filterLocalTracks(library, query, TestPinyin).map { it.id }

    @Test
    fun 中文全称与单字多字前缀() {
        assertEquals(listOf(1L, 2L, 3L), ids("周杰伦"))
        assertEquals(listOf(1L, 2L, 3L), ids("周杰"))
        assertTrue(ids("晴").contains(1L))
        assertEquals(listOf(4L), ids("夜曲"))
    }

    @Test
    fun 拼音全拼与首字母() {
        assertEquals(listOf(1L, 2L, 3L), ids("zhoujielun"))
        assertEquals(listOf(1L, 2L, 3L), ids("zhoujie"))
        assertEquals(listOf(1L, 2L, 3L), ids("zjl"))
        assertEquals(listOf(1L, 2L, 3L), ids("zj"))
        // 首字母只命中林俊杰，不能把周杰伦排到前面
        assertEquals(listOf(4L), ids("ljj"))
    }

    @Test
    fun 多token必须全部命中() {
        assertEquals(listOf(1L), ids("周杰伦 晴天"))
        assertEquals(listOf(1L, 2L, 3L), ids("zj lun"))
        assertEquals(emptyList<Long>(), ids("周杰伦 不存在"))
    }

    @Test
    fun 错别字可按拼音容错命中() {
        // 「周结论」全拼与「周杰伦」相同
        assertEquals(listOf(1L, 2L, 3L), ids("周结论"))
    }

    @Test
    fun 英文缩写与子序列模糊() {
        assertEquals(listOf(5L), ids("ls"))
        assertEquals(listOf(5L), ids("lvst"))
        assertEquals(listOf(5L), ids("love story"))
        assertEquals(listOf(5L), ids("lovestory"))
    }

    @Test
    fun 字段权重标题大于歌手大于专辑大于文件夹() {
        val weighted = listOf(
            track(1, "Echo", "甲", "一", "/music/a/1.flac"),
            track(2, "其它", "Echo", "一", "/music/a/2.flac"),
            track(3, "其它", "甲", "Echo", "/music/a/3.flac"),
            track(4, "其它", "甲", "一", "/music/Echo/4.flac"),
        )
        assertEquals(
            listOf(1L, 2L, 3L, 4L),
            filterLocalTracks(weighted, "echo", TestPinyin).map { it.id },
        )
    }

    @Test
    fun 同分时保持原曲库顺序() {
        val same = listOf(
            track(10, "晴天", "甲", "一"),
            track(11, "晴天", "乙", "二"),
            track(12, "晴天", "丙", "三"),
        )
        assertEquals(
            listOf(10L, 11L, 12L),
            filterLocalTracks(same, "晴天", TestPinyin).map { it.id },
        )
    }

    @Test
    fun 全角与符号不影响命中() {
        val tracks = listOf(
            track(1, "ＡＢＣ　测试", "甲", "一"),
            track(2, "The Fate of Ophelia", "Taylor Swift", "The Life of a Showgirl"),
        )
        assertEquals(listOf(1L), filterLocalTracks(tracks, "abc", TestPinyin).map { it.id })
        assertEquals(listOf(1L), filterLocalTracks(tracks, "ａｂｃ", TestPinyin).map { it.id })
        assertEquals(listOf(2L), filterLocalTracks(tracks, "ophelia", TestPinyin).map { it.id })
    }

    @Test
    fun 五千首曲库预热后仍能正确命中() {
        val big = (1..5000).map { i ->
            track(
                id = i.toLong(),
                title = if (i % 50 == 0) "晴天" else "普通歌曲$i",
                artist = if (i % 50 == 0) "周杰伦" else "歌手${i % 37}",
                album = if (i % 50 == 0) "叶惠美" else "专辑${i % 23}",
                path = "/music/华语/$i.flac",
            )
        }
        warmLocalSearchKeys(big, TestPinyin)
        val hits = filterLocalTracks(big, "zjl", TestPinyin)
        assertEquals(100, hits.size)
        assertEquals(50L, hits.first().id)
        assertTrue(hits.all { it.id % 50L == 0L })
    }
}
