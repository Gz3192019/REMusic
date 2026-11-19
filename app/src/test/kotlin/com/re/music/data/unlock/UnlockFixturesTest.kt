package com.re.music.data.unlock

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest

/**
 * 解密核心的回归测试。
 *
 * 样本与期望输出直接来自 Flutter 版 `packages/media_unlock/test/data`：
 * 每对 `xxx.enc` + `xxx.enc.expected`，前者是加密文件，后者是逐字节正确的明文。
 * 这样任何时候改算法，只要有一条字节不对，这里就会红。
 */
class UnlockFixturesTest {

    private fun load(name: String): ByteArray =
        javaClass.classLoader!!.getResourceAsStream("unlock/$name")?.readBytes()
            ?: error("缺少测试样本 unlock/$name")

    private fun sha256(b: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(b)
            .joinToString("") { "%02x".format(it) }

    // ---------- 固定向量 ----------

    @Test
    fun simpleKey_matchesRustImplementation() {
        assertArrayEquals(
            intArrayOf(105, 86, 70, 56, 43, 32, 21, 11),
            TcTea.simpleKey,
        )
    }

    @Test
    fun v1StaticKey_transformsZerosToItself() {
        assertEquals(128, QmcConstants.V1_STATIC_KEY.size)
        val zeros = ByteArray(128)
        val out = QmcCipher.qmc1Transform(zeros, 0, QmcConstants.V1_STATIC_KEY)
        assertArrayEquals(
            QmcConstants.V1_STATIC_KEY.map { it.toByte() }.toByteArray(),
            out,
        )
    }

    @Test
    fun keyCompress_vector() {
        val key = IntArray(32) { it }
        val compressed = QmcCipher.keyCompress(key)
        assertEquals(128, compressed.size)
        assertArrayEquals(
            intArrayOf(59, 121, 128, 186, 127, 56, 128, 251, 59, 251, 128, 56, 127, 186, 128, 121),
            compressed.copyOfRange(0, 16),
        )
    }

    @Test
    fun ekey_v1Map() {
        val master = QmcEkey.decrypt("AAECAwQFBgdxbn98kUPSbveGGaCLiORAieFUKaL4E1I=")
        assertEquals(
            "000102030405060708090a0b0c0d0e0f",
            master.joinToString("") { "%02x".format(it) },
        )
    }

    // ---------- 文件端到端 ----------

    @Test
    fun v1Static_tkmDecrypts() {
        val blob = load("a_static.tkm")
        val expected = load("a_static.tkm.expected")
        val result = MediaUnlocker.decrypt(blob)
        assertEquals(MediaUnlocker.Format.QMC, result.format)
        assertArrayEquals(expected, result.bytes)
        assertEquals("flac", result.extension)
    }

    @Test
    fun embeddedEkey_mapFileDecrypts() {
        assertFixture("b_map.mflac", "flac")
    }

    @Test
    fun embeddedEkey_rc4FileDecrypts() {
        assertFixture("c_rc4.mgg", "ogg")
    }

    @Test
    fun qtagFileDecrypts() {
        assertFixture("d_qtag.mgg", "ogg")
    }

    @Test
    fun stagWithoutKey_throwsNoEmbeddedKey() {
        assertNoKey("e_stag.mflac")
    }

    @Test
    fun musicExWithoutKey_throwsNoEmbeddedKey() {
        assertNoKey("f_musicex.mflac")
    }

    @Test
    fun ncmDecrypts() {
        val blob = load("g_ncm.ncm")
        val expected = load("g_ncm.ncm.expected")
        val result = MediaUnlocker.decrypt(blob)
        assertEquals(MediaUnlocker.Format.NCM, result.format)
        assertEquals("flac", result.extension)
        assertArrayEquals(expected, result.bytes)
    }

    @Test
    fun kgmDecrypts() {
        val blob = load("h_kgm.kgm")
        val expected = load("h_kgm.kgm.expected")
        val result = MediaUnlocker.decrypt(blob)
        assertEquals(MediaUnlocker.Format.KGM, result.format)
        assertEquals("ogg", result.extension)
        assertArrayEquals(expected, result.bytes)
    }

    @Test
    fun xmDecrypts() {
        val blob = load("i_xm.xm")
        val expected = load("i_xm.xm.expected")
        val result = MediaUnlocker.decrypt(blob)
        assertEquals(MediaUnlocker.Format.XM, result.format)
        assertEquals("flac", result.extension)
        assertArrayEquals(expected, result.bytes)
    }

    @Test
    fun plainFlac_isNotMistakenForQmc() {
        val plain = load("a_static.tkm.expected")
        val tail = plain.copyOfRange(maxOf(0, plain.size - 1024), plain.size)
        assertEquals(null, QmcFooter.parse(tail))
    }

    // ---------- 工具 ----------

    private fun assertFixture(name: String, expectedExt: String) {
        val blob = load(name)
        val expected = load("$name.expected")
        val result = MediaUnlocker.decrypt(blob)
        assertEquals(MediaUnlocker.Format.QMC, result.format)
        assertEquals(expectedExt, result.extension)
        assertEquals(expected.size, result.bytes.size)
        assertEquals(sha256(expected), sha256(result.bytes))
        assertTrue("日志不能为空", result.log.isNotEmpty())
    }

    private fun assertNoKey(name: String) {
        val blob = load(name)
        val error = runCatching { MediaUnlocker.decrypt(blob) }.exceptionOrNull()
            ?: error("$name 应该报 NO_EMBEDDED_KEY，但解出了内容")
        val qmc = error as? QmcDecryptor.QmcException
            ?: error("$name 抛的不是 QmcException: $error")
        assertEquals(QmcDecryptor.ERR_NO_EMBEDDED_KEY, qmc.code)
    }
}
