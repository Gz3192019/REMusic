package com.re.music.data

import com.re.music.data.library.ReplayGainTags
import java.io.ByteArrayOutputStream
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplayGainTagsTest {

    private lateinit var dir: File

    private fun tempFile(bytes: ByteArray): File {
        if (!this::dir.isInitialized) {
            dir = kotlin.io.path.createTempDirectory("rg-test").toFile()
        }
        val f = File.createTempFile("rg_", ".bin", dir)
        f.writeBytes(bytes)
        return f
    }

    // ---------------------------------------------------------------- builders

    private fun syncSafe(v: Int): ByteArray = byteArrayOf(
        ((v shr 21) and 0x7F).toByte(),
        ((v shr 14) and 0x7F).toByte(),
        ((v shr 7) and 0x7F).toByte(),
        (v and 0x7F).toByte(),
    )

    private fun be32(v: Int): ByteArray = byteArrayOf(
        ((v shr 24) and 0xFF).toByte(),
        ((v shr 16) and 0xFF).toByte(),
        ((v shr 8) and 0xFF).toByte(),
        (v and 0xFF).toByte(),
    )

    private fun le32(v: Int): ByteArray = byteArrayOf(
        (v and 0xFF).toByte(),
        ((v shr 8) and 0xFF).toByte(),
        ((v shr 16) and 0xFF).toByte(),
        ((v shr 24) and 0xFF).toByte(),
    )

    private fun bytesOf(vararg parts: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        for (p in parts) out.write(p)
        return out.toByteArray()
    }

    private fun id3Frame(id: String, data: ByteArray, version: Int): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(id.toByteArray(Charsets.ISO_8859_1))
        if (version == 2) {
            out.write(byteArrayOf(((data.size shr 16) and 0xFF).toByte(), ((data.size shr 8) and 0xFF).toByte(), (data.size and 0xFF).toByte()))
        } else {
            if (version >= 4) out.write(syncSafe(data.size)) else out.write(be32(data.size))
            out.write(0)
            out.write(0)
        }
        out.write(data)
        return out.toByteArray()
    }

    private fun txxxData(desc: String, value: String, encoding: Int = 3): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(encoding)
        val cs = when (encoding) {
            1 -> Charsets.UTF_16LE
            2 -> Charsets.UTF_16BE
            3 -> Charsets.UTF_8
            else -> Charsets.ISO_8859_1
        }
        if (encoding == 1) {
            out.write(byteArrayOf(0xFF.toByte(), 0xFE.toByte())) // UTF-16 BOM
        }
        out.write(desc.toByteArray(cs))
        if (encoding == 1 || encoding == 2) {
            out.write(0)
            out.write(0)
        } else {
            out.write(0)
        }
        if (encoding == 1) out.write(byteArrayOf(0xFF.toByte(), 0xFE.toByte()))
        out.write(value.toByteArray(cs))
        return out.toByteArray()
    }

    private fun id3File(version: Int, vararg frames: ByteArray): ByteArray {
        val body = bytesOf(*frames)
        return bytesOf(
            "ID3".toByteArray(),
            byteArrayOf(version.toByte(), 0, 0),
            syncSafe(body.size),
            body,
        )
    }

    private fun flacFile(comments: List<String>): ByteArray {
        val vc = ByteArrayOutputStream()
        val vendor = "test".toByteArray()
        vc.write(le32(vendor.size))
        vc.write(vendor)
        vc.write(le32(comments.size))
        for (c in comments) {
            val b = c.toByteArray(Charsets.UTF_8)
            vc.write(le32(b.size))
            vc.write(b)
        }
        val vcBytes = vc.toByteArray()
        val out = ByteArrayOutputStream()
        out.write("fLaC".toByteArray())
        // STREAMINFO（非末块）
        out.write(byteArrayOf(0x00, 0, 0, 34))
        out.write(ByteArray(34))
        // VORBIS_COMMENT（末块 type=4）
        out.write(byteArrayOf(0x84.toByte(), ((vcBytes.size shr 16) and 0xFF).toByte(), ((vcBytes.size shr 8) and 0xFF).toByte(), (vcBytes.size and 0xFF).toByte()))
        out.write(vcBytes)
        return out.toByteArray()
    }

    private fun vorbisCommentBytes(comments: List<String>): ByteArray {
        val vc = ByteArrayOutputStream()
        val vendor = "test".toByteArray()
        vc.write(le32(vendor.size))
        vc.write(vendor)
        vc.write(le32(comments.size))
        for (c in comments) {
            val b = c.toByteArray(Charsets.UTF_8)
            vc.write(le32(b.size))
            vc.write(b)
        }
        return vc.toByteArray()
    }

    /** 把若干完整 packet 塞进一个 Ogg 页（每个 packet < 255 字节）。 */
    private fun oggPage(vararg packets: ByteArray): ByteArray {
        val lacing = ByteArrayOutputStream()
        val payload = ByteArrayOutputStream()
        for (p in packets) {
            require(p.size < 255)
            lacing.write(p.size)
            payload.write(p)
        }
        val head = ByteArrayOutputStream()
        head.write("OggS".toByteArray())
        head.write(0) // version
        head.write(0) // header type
        head.write(ByteArray(8)) // granule
        head.write(le32(1)) // serial
        head.write(le32(0)) // seq
        head.write(le32(0)) // checksum (解析器不校验)
        head.write(lacing.size())
        return bytesOf(head.toByteArray(), lacing.toByteArray(), payload.toByteArray())
    }

    private fun mp4Box(type: String, payload: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(be32(8 + payload.size))
        out.write(type.toByteArray(Charsets.ISO_8859_1))
        out.write(payload)
        return out.toByteArray()
    }

    private fun mp4FreeformFile(name: String, value: String): ByteArray {
        val mean = mp4Box("mean", bytesOf(ByteArray(4), "com.apple.iTunes".toByteArray()))
        val nm = mp4Box("name", bytesOf(ByteArray(4), name.toByteArray()))
        val data = mp4Box("data", bytesOf(byteArrayOf(0, 0, 0, 1), ByteArray(4), value.toByteArray()))
        val freeform = mp4Box("----", bytesOf(mean, nm, data))
        val ilst = mp4Box("ilst", freeform)
        val meta = mp4Box("meta", bytesOf(ByteArray(4), ilst))
        val udta = mp4Box("udta", meta)
        val moov = mp4Box("moov", udta)
        val ftyp = mp4Box("ftyp", bytesOf("M4A ".toByteArray(), ByteArray(4), "mp42".toByteArray()))
        return bytesOf(ftyp, moov)
    }

    // ---------------------------------------------------------------- tests

    @Test
    fun id3v23_txxx_trackAndAlbumGain() {
        val file = tempFile(
            id3File(
                3,
                id3Frame("TXXX", txxxData("REPLAYGAIN_TRACK_GAIN", "-7.25 dB"), 3),
                id3Frame("TXXX", txxxData("REPLAYGAIN_ALBUM_GAIN", "-6.10 dB"), 3),
            ),
        )
        val info = ReplayGainTags.read(file)
        assertTrue(info != null)
        assertEquals(-7.25f, info!!.trackGainDb!!, 0.001f)
        assertEquals(-6.10f, info.albumGainDb!!, 0.001f)
        assertEquals(-7.25f, info.preferredDb!!, 0.001f)
    }

    @Test
    fun id3v24_txxx_usesSyncSafeSize() {
        val file = tempFile(
            id3File(
                4,
                id3Frame("TXXX", txxxData("replaygain_track_gain", "+3.5 dB"), 4),
            ),
        )
        val info = ReplayGainTags.read(file)
        assertEquals(3.5f, info?.preferredDb!!, 0.001f)
    }

    @Test
    fun id3v23_txxx_utf16DescriptionAndValue() {
        val file = tempFile(
            id3File(
                3,
                id3Frame("TXXX", txxxData("ReplayGain_Track_Gain", "-2.0 dB", encoding = 1), 3),
            ),
        )
        assertEquals(-2.0f, ReplayGainTags.read(file)?.preferredDb!!, 0.001f)
    }

    @Test
    fun id3v22_txxFrame() {
        val file = tempFile(
            id3File(
                2,
                id3Frame("TXX", txxxData("replaygain_track_gain", "-4.5 dB"), 2),
            ),
        )
        assertEquals(-4.5f, ReplayGainTags.read(file)?.preferredDb!!, 0.001f)
    }

    @Test
    fun id3_rva2_masterChannel() {
        val data = bytesOf(
            "master".toByteArray(),
            byteArrayOf(0),
            byteArrayOf(1), // channel 1 = master
            byteArrayOf(0xFF.toByte(), 0x00.toByte()), // -256 / 512 = -0.5 dB
            byteArrayOf(0), // peak bits
        )
        val file = tempFile(id3File(3, id3Frame("RVA2", data, 3)))
        assertEquals(-0.5f, ReplayGainTags.read(file)?.preferredDb!!, 0.001f)
    }

    @Test
    fun id3_albumOnly_fallsBackToAlbum() {
        val file = tempFile(
            id3File(3, id3Frame("TXXX", txxxData("replaygain_album_gain", "-5.00 dB"), 3)),
        )
        val info = ReplayGainTags.read(file)!!
        assertNull(info.trackGainDb)
        assertEquals(-5f, info.albumGainDb!!, 0.001f)
        assertEquals(-5f, info.preferredDb!!, 0.001f)
    }

    @Test
    fun flac_vorbisComment() {
        val file = tempFile(
            flacFile(
                listOf(
                    "TITLE=晴天",
                    "REPLAYGAIN_TRACK_GAIN=-8.10 dB",
                    "REPLAYGAIN_ALBUM_GAIN=-7.00 dB",
                ),
            ),
        )
        val info = ReplayGainTags.read(file)!!
        assertEquals(-8.10f, info.trackGainDb!!, 0.001f)
        assertEquals(-7.00f, info.albumGainDb!!, 0.001f)
    }

    @Test
    fun oggOpus_tags_andR128Conversion() {
        val p1 = bytesOf("OpusHead".toByteArray(), ByteArray(11))
        val p2 = bytesOf("OpusTags".toByteArray(), vorbisCommentBytes(listOf("R128_TRACK_GAIN=-2304")))
        val file = tempFile(oggPage(p1, p2))
        val info = ReplayGainTags.read(file)!!
        // R128: -2304 / 256 = -9 dB（相对 -23 LUFS），转 -18 LUFS 口径 +5 → -4 dB
        assertEquals(-4f, info.trackGainDb!!, 0.001f)
    }

    @Test
    fun oggVorbis_comment() {
        val p1 = bytesOf(byteArrayOf(1), "vorbis".toByteArray(), ByteArray(23))
        val p2 = bytesOf(byteArrayOf(3), "vorbis".toByteArray(), vorbisCommentBytes(listOf("REPLAYGAIN_TRACK_GAIN=-6.00 dB")))
        val file = tempFile(oggPage(p1, p2))
        assertEquals(-6f, ReplayGainTags.read(file)?.preferredDb!!, 0.001f)
    }

    @Test
    fun mp4Freeform_ilst() {
        val file = tempFile(mp4FreeformFile("replaygain_track_gain", "-9.25 dB"))
        assertEquals(-9.25f, ReplayGainTags.read(file)?.preferredDb!!, 0.001f)
    }

    @Test
    fun mp4_freeformAlbumGain() {
        val file = tempFile(mp4FreeformFile("REPLAYGAIN_ALBUM_GAIN", "-7.5 dB"))
        val info = ReplayGainTags.read(file)!!
        assertNull(info.trackGainDb)
        assertEquals(-7.5f, info.albumGainDb!!, 0.001f)
    }

    @Test
    fun noTags_returnsNull() {
        // ID3v2 头 + 一个无关的 TIT2 帧
        val title = bytesOf(byteArrayOf(3), "晴天".toByteArray())
        val file = tempFile(id3File(3, id3Frame("TIT2", title, 3)))
        assertNull(ReplayGainTags.read(file))
        // 非音频随机字节
        assertNull(ReplayGainTags.read(tempFile(byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10))))
        // 空文件
        assertNull(ReplayGainTags.read(tempFile(ByteArray(0))))
    }

    @Test
    fun corruptedTag_doesNotThrow() {
        val bad = bytesOf("ID3".toByteArray(), byteArrayOf(3, 0, 0), syncSafe(5000), "TXXX".toByteArray(), be32(99999))
        assertNull(ReplayGainTags.read(tempFile(bad)))
        // 假的 FLAC 头后没内容
        assertNull(ReplayGainTags.read(tempFile("fLaC".toByteArray())))
        // 假的 MP4 头后没内容
        assertNull(ReplayGainTags.read(tempFile(bytesOf(be32(16), "ftyp".toByteArray(), "M4A ".toByteArray()))))
    }

    @Test
    fun parseGainValue_formats() {
        assertEquals(-7.25f, ReplayGainTags.parseGainValue(" -7.25 dB ")!!, 0.0001f)
        assertEquals(3.1f, ReplayGainTags.parseGainValue("+3.1dB")!!, 0.0001f)
        assertEquals(256f, ReplayGainTags.parseGainValue("256")!!, 0.0001f)
        assertNull(ReplayGainTags.parseGainValue("unknown"))
        assertNull(ReplayGainTags.parseGainValue(""))
    }
}
