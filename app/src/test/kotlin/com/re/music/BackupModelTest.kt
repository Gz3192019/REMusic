package com.re.music

import com.re.music.data.backup.BackupModel
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupModelTest {
    private fun samplePayload() = BackupModel.Payload(
        exportedAt = 1_766_000_000_000L,
        prefs = listOf(
            BackupModel.PrefItem("skip_silence", "b", true),
            BackupModel.PrefItem("theme_mode", "i", 2),
            BackupModel.PrefItem("play_pos", "l", 123_456_789L),
            BackupModel.PrefItem("eq_pre", "f", 1.5f),
            BackupModel.PrefItem("theme_name", "s", "鎏光·墨"),
            BackupModel.PrefItem("favorites", "ss", setOf("11", "22", "33")),
            BackupModel.PrefItem("download_dir_uri", "s", "content://tree/private"),
        ),
        trackOverridesRaw = "{\"101\":{\"title\":\"新名\"}}",
        coverRaw = "local%7Ca.jpg=https%3A%2F%2Fexample.com%2Fa.jpg",
        filePayloads = mapOf("/data/user/0/com.re.music/files/cover/a.jpg" to "QUJD"),
        sourceOrderRaw = "QQ,KUWO,KUGOU,NETEASE,MIGU",
    )

    @Test
    fun roundTripPreservesTypedPrefsAndPayloads() {
        val encoded = BackupModel.encode(samplePayload())
        val decoded = BackupModel.decode(encoded)
        assertNotNull(decoded)
        decoded!!
        assertEquals(samplePayload().exportedAt, decoded.exportedAt)
        assertEquals("QQ,KUWO,KUGOU,NETEASE,MIGU", decoded.sourceOrderRaw)
        assertEquals(samplePayload().trackOverridesRaw, decoded.trackOverridesRaw)
        assertEquals("QUJD", decoded.filePayloads["/data/user/0/com.re.music/files/cover/a.jpg"])

        val byKey = decoded.prefs.associateBy { it.key }
        assertEquals(true, byKey["skip_silence"]?.value)
        assertEquals(2, byKey["theme_mode"]?.value)
        assertEquals(123_456_789L, byKey["play_pos"]?.value)
        assertEquals(1.5f, byKey["eq_pre"]?.value as Float, 0.0001f)
        assertEquals("鎏光·墨", byKey["theme_name"]?.value)
        assertEquals(setOf("11", "22", "33"), byKey["favorites"]?.value)
        // 下载目录 SAF 授权绑定本机，导出与解析都拒绝迁移
        assertTrue("download_dir_uri" !in byKey)
    }

    @Test
    fun rejectsForeignOrCorruptedFiles() {
        assertNull(BackupModel.decode(""))
        assertNull(BackupModel.decode("not json at all"))
        assertNull(BackupModel.decode("""{"format":"OtherApp","version":1}"""))
        assertNull(BackupModel.decode("""{"format":"REmusicBackup","version":99}"""))
        // 未知 prefs 类型标签被安全跳过，不影响其他键
        val weird = JSONObject()
            .put("format", BackupModel.FORMAT)
            .put("version", 1)
            .put(
                "prefs",
                JSONObject().put("bad", JSONObject().put("t", "unknownType").put("v", 1))
                    .put("ok", JSONObject().put("t", "i").put("v", 5)),
            )
            .toString()
        val decoded = BackupModel.decode(weird)
        assertNotNull(decoded)
        assertEquals(1, decoded!!.prefs.size)
        assertEquals("ok", decoded.prefs.first().key)
    }

    @Test
    fun summaryReportsKeyCounts() {
        val s = BackupModel.summarize(samplePayload())
        assertEquals(6, s.prefCount)
        assertEquals(3, s.localFavoriteCount)
        assertEquals(1, s.coverCount)
        assertEquals(1, s.embeddedFileCount)
        assertTrue(s.hasTrackOverrides)
    }
}
