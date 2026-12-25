package com.re.music.data

import com.re.music.data.lyrics.LyricFormat
import com.re.music.data.lyrics.LyricFormatParser
import com.re.music.data.lyrics.LyricsLoader
import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 第 3 口：多格式歌词单遍识别、词时间、解密与消歧回归。 */
class LyricFormatParserTest {

    private fun encodeKrc(text: String, withBom: Boolean = true): String {
        val key = byteArrayOf(
            0x40, 0x47, 0x61, 0x77, 0x5e, 0x32, 0x74, 0x47,
            0x51, 0x36, 0x31, 0x2d, 0xce.toByte(), 0xd2.toByte(), 0x6e, 0x69,
        )
        val prefix = if (withBom) byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) else ByteArray(0)
        val plain = prefix + text.toByteArray(Charsets.UTF_8)
        val out = java.io.ByteArrayOutputStream()
        java.util.zip.DeflaterOutputStream(out).use { z ->
            z.write(plain)
            z.finish()
        }
        val zip = out.toByteArray()
        val magic = byteArrayOf('k'.code.toByte(), 'r'.code.toByte(), 'c'.code.toByte(), '1'.code.toByte())
        val body = ByteArray(zip.size) { i -> (zip[i].toInt() xor (key[i % 16].toInt() and 0xFF)).toByte() }
        return Base64.getEncoder().encodeToString(magic + body)
    }

    @Test
    fun 格式识别覆盖七种格式() {
        assertEquals(LyricFormat.LRC, LyricFormatParser.detect("[00:01.00]Hello"))
        assertEquals(LyricFormat.ELRC, LyricFormatParser.detect("[00:01.00]<00:01.00>Hel<00:01.50>lo"))
        assertEquals(LyricFormat.KRC, LyricFormatParser.detect("[0,1000]<0,500,0>Hello"))
        assertEquals(LyricFormat.YRC, LyricFormatParser.detect("[0,1000](0,500,0)Hel(500,500,0)lo"))
        assertEquals(LyricFormat.QRC, LyricFormatParser.detect("[0,1000]Hel(0,500)lo(500,500)"))
        assertEquals(LyricFormat.LYRICIFY, LyricFormatParser.detect("[1]Hel(1000,500)lo(1500,500)"))
        assertEquals(LyricFormat.TTML, LyricFormatParser.detect("""<tt><body><p begin="1s">Hi</p></body></tt>"""))
        assertEquals(LyricFormat.PLAIN_TEXT, LyricFormatParser.detect("没有时间轴的歌词"))
    }

    @Test
    fun 消歧_KRC正文括号不误判YRC_QRC行头不误判Lyricify() {
        // KRC 行里出现文字 `(100,200)` 仍然优先按 `<...,...,...>` 判 KRC
        val krc = "[1000,2000]<0,500,0>比例(100,200)<500,300,0>收工"
        assertEquals(LyricFormat.KRC, LyricFormatParser.detect(krc))
        val parsed = LyricsLoader.parseText(krc)
        assertEquals(1, parsed.size)
        assertEquals("比例(100,200)收工", parsed[0].text)
        assertEquals(2, parsed[0].words.size)
        // 只有 [start,dur] 行头、没有三元组或二元组词标记时按 YRC 行级解析
        assertEquals(LyricFormat.YRC, LyricFormatParser.detect("[0,500]普通行"))
    }

    @Test
    fun ELRC按真实标签切片文字不再均分() {
        val lines = LyricsLoader.parseText("[00:10.00]<00:10.00>Hello <00:10.50>world\n[00:15.00]下一句")
        assertEquals("Hello world", lines[0].text)
        assertEquals(2, lines[0].words.size)
        assertEquals("Hello ", lines[0].words[0].text)
        assertEquals(10_000L, lines[0].words[0].startMs)
        assertEquals(10_500L, lines[0].words[0].endMs)
        assertEquals("world", lines[0].words[1].text)
        assertEquals(15_000L, lines[0].words[1].endMs)
    }

    @Test
    fun 单个ELRC标签也能产出词对象() {
        val lines = LyricsLoader.parseText("[00:10.00]<00:10.00>你好\n[00:12.00]再见")
        assertEquals(1, lines[0].words.size)
        assertEquals("你好", lines[0].words[0].text)
        assertEquals(12_000L, lines[0].words[0].endMs)
    }

    @Test
    fun KRC相对词起点加行起点且解析language译文并忽略注音() {
        val langJson = """{"content":[{"type":0,"lyricContent":[["ni","hao"]]},{"type":1,"lyricContent":[["你","好"]]}]}"""
        val b64 = Base64.getEncoder().encodeToString(langJson.toByteArray(Charsets.UTF_8))
        val raw = "[language:$b64]\n[offset:100]\n[1000,2000]<0,300,0>H<300,200,0>i<500,400,0>!"
        val lines = LyricsLoader.parseText(raw)
        assertEquals(1, lines.size)
        assertEquals(1_100L, lines[0].timeMs) // +offset 100
        assertEquals(3_100L, lines[0].endMs) // 行头 duration 2000 + offset 100
        assertEquals("Hi!", lines[0].text)
        assertEquals("你好", lines[0].translation) // 只取 type=1 译文，不取 type=0 注音
        assertEquals(1_100L, lines[0].words[0].startMs)
        assertEquals(1_400L, lines[0].words[1].startMs) // 1000 + 相对 300 + offset 100
        assertEquals(1_600L, lines[0].words[1].endMs)
        assertEquals(3, lines[0].words.size)
    }

    @Test
    fun KRC解密往返_带BOM与不带BOM都完整保留首字() {
        val body = "[0,1000]<0,500,0>Hello"
        val decodedBom = LyricFormatParser.decodeKrcBase64(encodeKrc(body, withBom = true))
        val decodedNoBom = LyricFormatParser.decodeKrcBase64(encodeKrc(body, withBom = false))
        assertEquals(body, decodedBom)
        assertEquals(body, decodedNoBom)
        val lines = LyricsLoader.parseText(decodedNoBom!!)
        assertEquals("Hello", lines[0].text)
        assertEquals("Hello", lines[0].words[0].text)
    }

    @Test
    fun KRC损坏密文返回null不崩溃() {
        assertNull(LyricFormatParser.decodeKrcBase64("a3JjMQ==")) // 只有 krc1 魔数没有正文
        assertNull(LyricFormatParser.decodeKrcBase64("!!!not-base64!!!"))
        assertNull(LyricFormatParser.decodeKrcBase64(Base64.getEncoder().encodeToString(ByteArray(30) { 0x22 })))
    }

    @Test
    fun QRC后置词标记按原文切片并保留行时长() {
        val raw = "[1000,1500]塞纳(1000,200)河畔(1200,300) 咖啡(1500,400)"
        val lines = LyricsLoader.parseText(raw)
        assertEquals(1, lines.size)
        assertEquals(1_000L, lines[0].timeMs)
        assertEquals(2_500L, lines[0].endMs)
        assertEquals("塞纳河畔 咖啡", lines[0].text)
        assertEquals(3, lines[0].words.size)
        assertEquals("塞纳", lines[0].words[0].text)
        assertEquals(1_000L, lines[0].words[0].startMs)
        assertEquals(1_200L, lines[0].words[1].startMs)
    }

    @Test
    fun YRC绝对词时间与JSON署名行处理() {
        val raw = "{\"t\":0,\"c\":[\"作词\"]}\n[1000,1000](1000,200,0)Hel(1200,300,0)lo\n[2000,800]纯行尾"
        val lines = LyricsLoader.parseText(raw)
        assertEquals(2, lines.size)
        assertEquals("Hello", lines[0].text)
        assertEquals(1_200L, lines[0].words[1].startMs)
        assertEquals(1_500L, lines[0].words[1].endMs)
        assertEquals("纯行尾", lines[1].text)
        assertTrue(lines[1].words.isEmpty())
    }

    @Test
    fun Lyricify行起点取最小词起点() {
        val lines = LyricsLoader.parseText("[2]lo(1500,200)Hel(1000,300)")
        assertEquals(1, lines.size)
        assertEquals(1_000L, lines[0].timeMs)
        assertEquals("loHel", lines[0].text.replace(" ", ""))
        assertTrue(lines[0].words.any { it.text.contains("Hel") && it.startMs == 1_000L })
    }

    @Test
    fun HTML包装与实体解码不破坏逐字标签() {
        val raw = "<html><body>[00:10.00]&lt;00:10.00&gt;你<br/>[00:11.00]好</body></html>"
        val lines = LyricsLoader.parseText(raw)
        assertEquals(2, lines.size)
        assertEquals("你", lines[0].text)
        assertEquals(1, lines[0].words.size)
        assertEquals("你", lines[0].words[0].text)
        assertEquals("&lt;不是标签", LyricFormatParser.decodeEntities("&amp;lt;不是标签"))
    }

    @Test
    fun 数字与十六进制实体解码正确() {
        assertEquals("A", LyricFormatParser.decodeEntities("&#65;"))
        assertEquals("A", LyricFormatParser.decodeEntities("&#x41;"))
    }

    @Test
    fun TTML词级span偏移与时钟时间与背景声跳过() {
        val xml = """
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata" ttp:frameRate="30">
              <body><div>
                <p begin="1s" end="3s">
                  <span begin="1s" end="1.5s">Hello</span> <span begin="1.5s" end="2s">world</span>
                  <span ttm:role="x-bg" begin="1s" end="2s">背景声</span>
                </p>
                <p begin="00:00:04.250" end="5s"><span begin="4250ms" end="4600ms">啊</span></p>
                <p begin="6s"><span begin="6000ms">风</span><span ttm:role="x-roman" begin="6000ms">feng</span></p>
              </div></body>
            </tt>
        """.trimIndent()
        assertEquals(LyricFormat.TTML, LyricFormatParser.detect(xml))
        val lines = LyricsLoader.parseText(xml)
        assertEquals(3, lines.size)
        assertEquals("Hello world", lines[0].text)
        assertEquals(1_000L, lines[0].timeMs)
        assertEquals(3_000L, lines[0].endMs)
        assertEquals(2, lines[0].words.size) // 背景声不计入词列表
        assertEquals(1_500L, lines[0].words[1].startMs)
        assertEquals("啊", lines[1].text)
        assertEquals(4_250L, lines[1].timeMs)
        assertEquals("风", lines[2].text)
        assertEquals(2, lines[0].words.size)
    }

    @Test
    fun TTML拒绝外部实体与坏XML不崩溃() {
        val evil = """<!DOCTYPE tt [<!ENTITY x "boom">]><tt><body><p begin="1s">&x;</p></body></tt>"""
        assertTrue(LyricsLoader.parseText(evil).isEmpty())
        val broken = "<tt><body><p begin=\"1s\">未闭合"
        assertTrue(LyricsLoader.parseText(broken).isEmpty())
    }

    @Test
    fun 未识别或纯文本回退标准LRC且纯文本返回空() {
        assertTrue(LyricsLoader.parseText("只有一句话，没有时间标签").isEmpty())
        val lines = LyricsLoader.parseText("[ti:标题]\n[00:01.00]普通歌词")
        assertEquals(1, lines.size)
        assertEquals("普通歌词", lines[0].text)
    }
}
