package com.re.music.data.plugin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v1.0.72（O-13）：内置网易云脚本走带版本号的 v2 接口，旧版本能被版本标记识别并覆盖。 */
class ScriptStoreBuiltinTest {

    @Test
    fun `内置网易云脚本为 v2 并使用 enhance 接口`() {
        val builtin = ScriptStore.BUILTINS.firstOrNull { it.id == "builtin-netease" }
        assertNotNull(builtin)
        assertEquals(2, builtin!!.version)
        assertTrue(builtin.code.contains("api/enhance/player/url/v1"))
        assertTrue(builtin.code.contains("level=exhigh"))
        assertTrue(builtin.code.contains("encodeType=mp3"))
        assertTrue(builtin.code.contains("first.url"))
    }

    @Test
    fun `其它内置脚本仍有默认版本 1`() {
        assertTrue(ScriptStore.BUILTINS.filter { it.id != "builtin-netease" }.all { it.version == 1 })
    }
}
