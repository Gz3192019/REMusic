package com.re.music.ui.shell

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 倍速标签的格式化回归（v1.0.61 修复）。
 *
 * 早年的坑：0.75× / 1.25× 走 `%.1f` 会显示成 `0.8×` / `1.3×`；
 * 另一个坑：实际档位已扩到 7 档（含 0.5× / 1.75×），设置页却还在按旧的 5 档列表取下标，
 * 导致标签整体错位、选 2.0× 下标越界。这里把 [SpeedLevels] 与全部 7 档文案一起钉死。
 */
class FormatSpeedTest {

    @Test
    fun 七档档位顺序固定() {
        assertEquals(
            listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f),
            SpeedLevels,
        )
    }

    @Test
    fun 七档文案与实际倍速一致() {
        assertEquals("0.5×", formatSpeed(0))
        assertEquals("0.75×", formatSpeed(1))
        assertEquals("1.0×", formatSpeed(2))
        assertEquals("1.25×", formatSpeed(3))
        assertEquals("1.5×", formatSpeed(4))
        assertEquals("1.75×", formatSpeed(5))
        assertEquals("2.0×", formatSpeed(6))
    }

    @Test
    fun 需要两位小数的档位不能被四舍五入() {
        // 0.75 / 1.25 / 1.75 走 %.1f 会被四舍五入成 0.8 / 1.3 / 1.8
        assertEquals("0.75×", formatSpeed(1))
        assertEquals("1.25×", formatSpeed(3))
        assertEquals("1.75×", formatSpeed(5))
        assertEquals("0.75×", formatSpeedLabel(0.75f))
        assertEquals("1.75×", formatSpeedLabel(1.75f))
    }

    @Test
    fun 每个档位文案都能解析回原倍速() {
        SpeedLevels.forEachIndexed { i, v ->
            val parsed = formatSpeed(i).removeSuffix("×").toFloat()
            assertEquals("档位 $i 文案解析回来对不上", v, parsed, 1e-4f)
            assertEquals(v, SpeedLevels[i], 1e-4f)
        }
    }

    @Test
    fun 脏下标与整点倍速格式稳定() {
        assertEquals("1.0×", formatSpeed(-1))
        assertEquals("1.0×", formatSpeed(99))
        assertEquals("1.0×", formatSpeedLabel(1f))
        assertEquals("2.0×", formatSpeedLabel(2f))
        assertEquals("0.5×", formatSpeedLabel(0.5f))
    }
}
