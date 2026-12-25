package com.re.music.data.unlock

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class B64EncodeTest {

    @Test
    fun rfc4648VectorsMatchStandardEncoder() {
        val vectors = listOf(
            "" to "",
            "f" to "Zg==",
            "fo" to "Zm8=",
            "foo" to "Zm9v",
            "foob" to "Zm9vYg==",
            "fooba" to "Zm9vYmE=",
            "foobar" to "Zm9vYmFy",
        )
        for ((plain, encoded) in vectors) {
            assertEquals(encoded, B64.encode(plain.toByteArray(Charsets.UTF_8)))
            assertArrayEquals(plain.toByteArray(Charsets.UTF_8), B64.decode(encoded))
        }
    }

    @Test
    fun binaryAndUtf8RoundTrip() {
        val allBytes = ByteArray(256) { it.toByte() }
        val encoded = B64.encode(allBytes)
        assertFalse(encoded.contains('\n'))
        assertFalse(encoded.contains('-'))
        assertArrayEquals(allBytes, B64.decode(encoded))

        val text = "你好，Remusic 音乐 🎵"
        assertEquals(text, String(B64.decode(B64.encode(text.toByteArray(Charsets.UTF_8))), Charsets.UTF_8))
    }

    @Test
    fun urlSafeVariantHasNoPlusOrSlashAndDecodesBack() {
        val raw = byteArrayOf(0xFB.toByte(), 0xFF.toByte(), 0xBF.toByte(), 0x00, 0x7F)
        val url = B64.encode(raw, urlSafe = true)
        assertFalse(url.contains('+'))
        assertFalse(url.contains('/'))
        assertArrayEquals(raw, B64.decode(url))
    }
}
