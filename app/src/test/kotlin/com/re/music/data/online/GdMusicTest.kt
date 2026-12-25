package com.re.music.data.online

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * GD 音乐台协议回归测试（v-1.0.60）。
 *
 * 签名是整条链路最容易静默失败的地方（401 后所有子源看起来都「没结果」），
 * 这里锁死站点改过轮常量的 MD5 向量、JS 风格编码、版本号规范化与最终签名。
 */
class GdMusicTest {

    @Test
    fun 站点改过轮常量的MD5向量() {
        // 站点前端 md5 与标准 MD5 只差 K[59]；输出仍为标准小端 hex
        assertEquals("4e14d89449dc3eb6dc40e92c7e9c2009", GdSign.md5Hex(""))
        assertEquals("1634c1657af051dbb717ee86ac4bb7c2", GdSign.md5Hex("abc"))
        assertEquals("5087f57967e3bd7ba7c77425c30878aa", GdSign.md5Hex("test"))
    }

    @Test
    fun 编码与站点jsencodeuricomponent一致() {
        assertEquals("%E6%99%B4%E5%A4%A9%20%E5%91%A8%E6%9D%B0%E4%BC%A6", GdSign.jsEncode("晴天 周杰伦"))
        assertEquals("a%26b%2Bc%2Fd%3De%3Ff%23g", GdSign.jsEncode("a&b+c/d=e?f#g"))
        // 站点自定义编码把 ! * ' ( ) 也转义，只保留字母数字与 - _ . ~
        assertEquals("A-Z_a.z~%21%2A%27%28%29", GdSign.jsEncode("A-Z_a.z~!*'()"))
        assertEquals("100%25", GdSign.jsEncode("100%"))
    }

    @Test
    fun 版本号规范化按点分段左补零() {
        assertEquals("20261122", GdSign.normalizeVersion("2026.11.22"))
        assertEquals("20260105", GdSign.normalizeVersion("2026.1.5"))
    }

    @Test
    fun 签名取MD5末8位大写并只取时间前9位() {
        val payload = GdSign.jsEncode("晴天 周杰伦")
        assertEquals(
            "E7502972",
            GdSign.sign(
                serverTime = "1797702231",
                host = GdMusic.HOST,
                normalizedVersion = GdSign.normalizeVersion(GdMusic.VERSION),
                payload = payload,
            ),
        )
    }

    @Test
    fun 搜索结果解析与id唯一前缀() {
        val raw = """
            [
              {"id":"2668397359","name":"晴天","artist":["周杰伦"],"album":"叶惠美",
               "pic_id":"109951170413587092","url_id":"2668397359","lyric_id":"2668397359",
               "source":"netease","extra_data":{"duration":269}},
              {"id":"bad","name":"","artist":["x"]},
              {"id":"3389504","name":"晴天","artist":["Jay Chou"],"album":"",
               "pic_id":"p","url_id":"3389504","lyric_id":"3389504","source":"joox","extra_data":null}
            ]
        """.trimIndent()
        val root = GdMusic.Root("netease", "网易云")
        val hits = GdMusic.parseHits(root, raw)
        assertEquals(2, hits.size)
        assertEquals(Source.GD, hits[0].source)
        assertEquals("netease:2668397359", hits[0].id)
        assertEquals("周杰伦", hits[0].artist)
        assertEquals("叶惠美", hits[0].album)
        assertEquals(269_000L, hits[0].durationMs)
        assertEquals("netease", GdMusic.Meta.decode(hits[0])?.root)
        assertEquals("2668397359", GdMusic.Meta.decode(hits[0])?.lyricId)
        assertEquals("netease", hits[0].extra.let { GdMusic.Meta.decode(hits[0])?.root })
        assertEquals(0L, hits[1].durationMs)
        assertEquals("", hits[1].album)
    }

    @Test
    fun meta编解码往返与兼容只有id() {
        val meta = GdMusic.Meta(root = "joox", urlId = "bLnv0PqDX_qAlIqapc+Okw==", picId = "p", lyricId = "l")
        val song = OnlineSong(
            source = Source.GD,
            id = "joox:bLnv0PqDX_qAlIqapc+Okw==",
            title = "晴天",
            artist = "周杰倫",
            album = "",
            durationMs = 1_000L,
            extra = meta.encode(),
        )
        assertEquals(meta, GdMusic.Meta.decode(song))
        assertEquals("JOOX", GdMusic.subLabel(song))
        // 老数据 / 只有 id 时仍能拆出 root + urlId
        val legacy = song.copy(extra = "")
        assertEquals("joox", GdMusic.Meta.decode(legacy)?.root)
        assertEquals("bLnv0PqDX_qAlIqapc+Okw==", GdMusic.Meta.decode(legacy)?.urlId)
        assertNull(GdMusic.Meta.decode(song.copy(id = "bad", extra = "")))
    }

    @Test
    fun 相对地址统一转绝对https() {
        assertEquals("https://m801.music.126.net/a.mp3", GdMusic.normalizeUrl("https://m801.music.126.net/a.mp3"))
        assertEquals("https://i0.hdslb.com/a.jpg", GdMusic.normalizeUrl("//i0.hdslb.com/a.jpg"))
        assertEquals(
            "https://music.gdstudio.org/cache/apple_1721464906.256.m4a",
            GdMusic.normalizeUrl("cache/apple_1721464906.256.m4a"),
        )
        assertEquals("", GdMusic.normalizeUrl("  "))
    }

    @Test
    fun 精选子源顺序固定且包含三个互补源() {
        assertEquals(listOf("joox", "tidal", "netease"), GdMusic.ROOTS.map { it.id })
        assertTrue(GdMusic.ROOTS.all { it.label.isNotBlank() })
    }

    @Test
    fun 全部可用子源保持固定顺序() {
        assertEquals(
            listOf("joox", "tidal", "netease", "kuwo", "embeat", "apple", "bilibili"),
            GdMusic.ALL_ROOTS.map { it.id },
        )
        assertEquals(GdMusic.ROOTS, GdMusic.ALL_ROOTS.take(3))
        assertTrue(GdMusic.ALL_ROOTS.all { it.label.isNotBlank() })
    }

    @Test
    fun GD独立子源枚举与全部子源一一对应() {
        val dedicated = Source.entries.filter { it.gdRoot != null }
        assertEquals(
            listOf("joox", "tidal", "netease", "kuwo", "embeat", "apple", "bilibili"),
            dedicated.map { it.gdRoot },
        )
        assertEquals(GdMusic.ALL_ROOTS.map { it.id }, dedicated.map { it.gdRoot })
        assertTrue(Source.GD.isGd)
        assertTrue(dedicated.all { it.isGd && it.playable })
        assertFalse(Source.PLUGIN.isGd)
        assertFalse(Source.NETEASE.isGd)
    }

    @Test
    fun 独立子源解析保留来源并取B站封面() {
        val root = GdMusic.Root("bilibili", "B站")
        val raw = """
            [
              {"id":"BV1xx","name":"晴天","artist":["VV音乐局"],"pic_id":"//i0.hdslb.com/a.jpg",
               "url_id":"BV1xx","lyric_id":"BV1xx","source":"bilibili","extra_data":null}
            ]
        """.trimIndent()
        val hits = GdMusic.parseHits(root, raw, Source.GD_BILIBILI)
        assertEquals(1, hits.size)
        assertEquals(Source.GD_BILIBILI, hits[0].source)
        assertEquals("bilibili:BV1xx", hits[0].id)
        assertEquals("https://i0.hdslb.com/a.jpg", hits[0].coverUrl)
        assertEquals("B站", GdMusic.subLabel(hits[0]))
        // 非 B 站子源不直接使用 pic_id（避免误把其它平台的图床参数当图片地址）
        val otherRaw = """[{"url_id":"123","name":"晴天","artist":["周杰伦"],"pic_id":"//i0.hdslb.com/a.jpg"}]"""
        assertEquals("", GdMusic.parseHits(GdMusic.Root("kuwo", "酷我"), otherRaw, Source.GD_KUWO).single().coverUrl)
    }
}
