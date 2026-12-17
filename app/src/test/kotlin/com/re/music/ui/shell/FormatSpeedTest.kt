package com.re.music.ui.shell

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 倍速标签的格式化回归。
 *
 * 早年的坑：0.75× / 1.25× 走 `%.1f` 会显示成 `0.8×` / `1.3×` —— 用户设了 0.75 倍速，
 * 界面却写着 0.8，改回来还得数档位。这条测试把 5 个档位的文案钉死。
 */
class FormatSpeedTest {

    @Test
    fun 五档文案与实际倍速一致() {
        assertEquals("0.75×", formatSpeed(0))
        assertEquals("1.0×", formatSpeed(1))
        assertEquals("1.25×", formatSpeed(2))
        assertEquals("1.5×", formatSpeed(3))
        assertEquals("2.0×", formatSpeed(4))
    }

    @Test
    fun 需要两位小数的档位不能被四舍五入() {
        // 0.75 → %.1f = "0.8"；1.25 → %.1f = "1.3"。守住这两条。
        assertEquals("0.75×", formatSpeed(0))
        assertEquals("1.25×", formatSpeed(2))
    }

    @Test
    fun 文案都能解析回原倍速() {
        val expect = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
        expect.forEachIndexed { i, v ->
            val parsed = formatSpeed(i).removeSuffix("×").toFloat()
            assertEquals("档位 $i 文案解析回来对不上", v, parsed, 1e-4f)
        }
    }
}
