package com.re.music.data.plugin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.0.72（O-13）：内置网易云脚本走带版本号的接口，旧版本能被版本标记识别并覆盖。
 *
 * v1.0.138：实测旧地址 `/api/enhance/player/url/v1` 回 `{"code":404,"接口未找到！"}`
 * （少了一层 `song/`），带 Cookie 也拿不到直链；改为主链路同款 `/api/song/enhance/player/url/v1`
 * 并升到 v3，装过 v2 的设备由 `ensureBuiltins()` 的版本标记自动覆盖。
 */
class ScriptStoreBuiltinTest {

    @Test
    fun `内置网易云脚本为 v3 并使用 song-enhance 接口`() {
        val builtin = ScriptStore.BUILTINS.firstOrNull { it.id == "builtin-netease" }
        assertNotNull(builtin)
        assertEquals(3, builtin!!.version)
        assertTrue(builtin.code.contains("api/song/enhance/player/url/v1"))
        assertFalse("旧的 404 路径不能再出现", builtin.code.contains("/api/enhance/player/url/v1"))
        assertTrue(builtin.code.contains("level=exhigh"))
        assertTrue(builtin.code.contains("encodeType=mp3"))
        assertTrue(builtin.code.contains("first.url"))
    }

    @Test
    fun `其它内置脚本仍有默认版本 1`() {
        assertTrue(ScriptStore.BUILTINS.filter { it.id != "builtin-netease" }.all { it.version == 1 })
    }
}