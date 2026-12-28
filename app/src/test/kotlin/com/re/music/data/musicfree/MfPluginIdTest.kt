package com.re.music.data.musicfree

import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v1.0.138：MusicFree 插件 id 白名单——索引里的坏 id 不能拼出 mf_sources 目录外的文件路径。 */
class MfPluginIdTest {

    @Test
    fun `插件 id 只接受安全字符`() {
        assertTrue(MfPlugin.isValidPluginId("mf_demo_0123abcd"))
        assertTrue(MfPlugin.isValidPluginId("plugin-1_x"))
        assertFalse(MfPlugin.isValidPluginId(""))
        assertFalse(MfPlugin.isValidPluginId("../evil"))
        assertFalse(MfPlugin.isValidPluginId("a/b"))
        assertFalse(MfPlugin.isValidPluginId("a\\b"))
        assertFalse(MfPlugin.isValidPluginId("含中文"))
        assertFalse(MfPlugin.isValidPluginId("x".repeat(129)))
    }

    @Test
    fun `索引里带路径的坏 id 读取时直接拒收`() {
        val bad = JSONObject().put("id", "../../etc/passwd").put("name", "evil")
        assertNull(MfPlugin.fromJson(bad))
        val good = JSONObject().put("id", "mf_x_abc").put("name", "ok")
        assertNotNull(MfPlugin.fromJson(good))
    }
}