package com.re.music.data

import com.re.music.data.lyrics.EmbeddedLyricsExtractor
import com.re.music.data.lyrics.LyricLine
import com.re.music.data.lyrics.LyricsLoader
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.0.87 内嵌歌词抽取测试。
 *
 * 手工拼最小合法容器，不依赖外部样本：ID3v2 USLT/SYLT、MP4 ©lyr、FLAC Vorbis Comment、Ogg Vorbis。
 */
class EmbeddedLyricsExtractorTest {

    @Test
    fun ID3_USLT_读取UTF8同步歌词() {
        val text = "[00:01.00]第一句\n[00:03.50]第二句"
        val payload = byteArrayOf(3) +
            "eng".toByteArray(StandardCharsets.US_ASCII) +
            byteArrayOf(0) +
            text.toByteArray(StandardCharsets.UTF_8)
        val file = writeTemp("uslt.mp3", id3Tag(frame("USLT", payload)))
        val raw = EmbeddedLyricsExtractor.extract(file.absolutePath)
        assertEquals(text, raw)
        assertEquals(2, LyricsLoader.parseText(raw!!).size)
    }

    @Test
    fun ID3_SYLT_拼成LRC时间轴() {
        val body = ByteArrayOutputStream()
        body.write(byteArrayOf(3))
        body.write("eng".toByteArray(StandardCharsets.US_ASCII))
        body.write(byteArrayOf(2)) // 毫秒时间戳
        body.write(byteArrayOf(1))
        body.write(byteArrayOf(0)) // 空描述
        body.write("第一句".toByteArray(StandardCharsets.UTF_8))
        body.write(byteArrayOf(0))
        body.write(int32(1000))
        body.write("第二句".toByteArray(StandardCharsets.UTF_8))
        body.write(byteArrayOf(0))
        body.write(int32(2340))
        val file = writeTemp("sylt.mp3", id3Tag(frame("SYLT", body.toByteArray())))
        val raw = EmbeddedLyricsExtractor.extract(file.absolutePath)
        assertEquals("[00:01.00]第一句\n[00:02.34]第二句", raw)
        assertEquals(2, LyricsLoader.parseText(raw!!).size)
    }

    @Test
    fun MP4_读取lyr盒() {
        val text = "[00:05.00]MP4 歌词"
        val data = box("data", int32(1) + int32(0) + text.toByteArray(StandardCharsets.UTF_8))
        val lyr = boxRaw("©lyr", data)
        val ilst = box("ilst", lyr)
        val meta = box("meta", int32(0) + ilst)
        val udta = box("udta", meta)
        val moov = box("moov", udta)
        val file = writeTemp("test.m4a", box("ftyp", "M4A ".toByteArray(StandardCharsets.US_ASCII)) + moov)
        assertEquals(text, EmbeddedLyricsExtractor.extract(file.absolutePath))
    }

    @Test
    fun FLAC_读取VorbisComment() {
        val comment = "LYRICS=[00:02.00]FLAC 歌词"
        val vc = ByteArrayOutputStream()
        vc.write(int32le(6))
        vc.write("vendor".toByteArray(StandardCharsets.UTF_8))
        vc.write(int32le(1))
        vc.write(int32le(comment.toByteArray(StandardCharsets.UTF_8).size))
        vc.write(comment.toByteArray(StandardCharsets.UTF_8))
        val body = vc.toByteArray()
        val header = byteArrayOf((0x80 or 4).toByte(), 0, 0, body.size.toByte())
        val file = writeTemp("test.flac", "fLaC".toByteArray(StandardCharsets.US_ASCII) + header + body)
        assertEquals(comment.substringAfter('='), EmbeddedLyricsExtractor.extract(file.absolutePath))
    }

    @Test
    fun Ogg_读取VorbisComment() {
        val comment = "UNSYNCEDLYRICS=[00:07.00]Ogg 歌词"
        val vc = ByteArrayOutputStream()
        vc.write(int32le(6))
        vc.write("vendor".toByteArray(StandardCharsets.UTF_8))
        vc.write(int32le(1))
        vc.write(int32le(comment.toByteArray(StandardCharsets.UTF_8).size))
        vc.write(comment.toByteArray(StandardCharsets.UTF_8))
        val payload = byteArrayOf(0x03) + "vorbis".toByteArray(StandardCharsets.US_ASCII) + vc.toByteArray()
        val file = writeTemp("test.ogg", "OggS".toByteArray(StandardCharsets.US_ASCII) + ByteArray(20) + payload)
        assertEquals(comment.substringAfter('='), EmbeddedLyricsExtractor.extract(file.absolutePath))
    }

    @Test
    fun 损坏文件与无歌词文件返回null() {
        val broken = writeTemp("broken.mp3", "ID3\u0003\u0000\u0000\u007f\u007f\u007f\u007f".toByteArray(StandardCharsets.ISO_8859_1))
        assertNull(EmbeddedLyricsExtractor.extract(broken.absolutePath))
        val empty = writeTemp("empty.mp3", ByteArray(64))
        assertNull(EmbeddedLyricsExtractor.extract(empty.absolutePath))
        assertNull(EmbeddedLyricsExtractor.extract(""))
        assertNull(EmbeddedLyricsExtractor.extract("Z:/definitely/not/here.mp3"))
    }

    @Test
    fun 旁挂与内嵌歌词选择时间轴更全的一份() {
        val sidecar = listOf(LyricLine(1000, "旧"), LyricLine(2000, "旧二"))
        val embedded = listOf(LyricLine(1000, "新"), LyricLine(2000, "新二"), LyricLine(3000, "新三"))
        assertTrue(LyricsLoader.chooseRicherLyrics(sidecar, embedded) == embedded)
        // 行数相同保持旁挂优先
        assertEquals(sidecar, LyricsLoader.chooseRicherLyrics(sidecar, sidecar.map { it.copy(text = "内嵌") }))
        assertEquals(sidecar, LyricsLoader.chooseRicherLyrics(sidecar, emptyList()))
    }

    // ---------------- test fixtures ----------------

    private fun writeTemp(name: String, bytes: ByteArray): File {
        val dir = File(System.getProperty("java.io.tmpdir"), "re-music-lyrics-test")
        dir.mkdirs()
        val file = File(dir, "${System.nanoTime()}-$name")
        file.writeBytes(bytes)
        file.deleteOnExit()
        return file
    }

    private fun id3Tag(vararg frames: ByteArray): ByteArray {
        val body = frames.fold(ByteArrayOutputStream()) { acc, bytes -> acc.apply { write(bytes) } }.toByteArray()
        return "ID3".toByteArray(StandardCharsets.US_ASCII) +
            byteArrayOf(3, 0, 0) +
            synchsafe(body.size) +
            body
    }

    private fun frame(id: String, payload: ByteArray): ByteArray =
        id.toByteArray(StandardCharsets.US_ASCII) + int32(payload.size) + byteArrayOf(0, 0) + payload

    private fun synchsafe(value: Int): ByteArray = byteArrayOf(
        ((value ushr 21) and 0x7F).toByte(),
        ((value ushr 14) and 0x7F).toByte(),
        ((value ushr 7) and 0x7F).toByte(),
        (value and 0x7F).toByte(),
    )

    private fun int32(value: Int): ByteArray = byteArrayOf(
        ((value ushr 24) and 0xFF).toByte(),
        ((value ushr 16) and 0xFF).toByte(),
        ((value ushr 8) and 0xFF).toByte(),
        (value and 0xFF).toByte(),
    )

    private fun int32le(value: Int): ByteArray = byteArrayOf(
        (value and 0xFF).toByte(),
        ((value ushr 8) and 0xFF).toByte(),
        ((value ushr 16) and 0xFF).toByte(),
        ((value ushr 24) and 0xFF).toByte(),
    )

    private fun box(type: String, payload: ByteArray): ByteArray = boxRaw(type, payload)

    private fun boxRaw(type: String, payload: ByteArray): ByteArray {
        val typeBytes = type.toByteArray(StandardCharsets.ISO_8859_1)
        require(typeBytes.size == 4)
        return int32(8 + payload.size) + typeBytes + payload
    }
}
