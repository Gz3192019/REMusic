package com.re.music.ui

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 预返回手势几何的回归测试。
 *
 * 这几条是纯函数（不碰 Compose 状态、不碰 Android API），原来埋在 AppShell 的两千行里，
 * 每次改动画只能靠真机拖手势看效果。抽出来以后改坏了这里就能拦住。
 *
 * 重点守两条曾经踩过的坑：
 *   1. `backSpread` 的方向 —— 返回进度 0=刚摸到边缘、1=拉到底，卡片是「越拉越小越远」，
 *      反过来就是用户报的「拉到卡片回原位」「卡在半空」。
 *   2. 整像素吸附 —— 不吸附的话边缘落在子像素上会糊。
 */
class BackGestureMathTest {

    private val eps = 1e-4f

    // ---------------- backSpread：严格跟手、单调、钳位 ----------------

    @Test
    fun backSpread_是线性的() {
        assertEquals(0f, backSpread(0f), eps)
        assertEquals(0.25f, backSpread(0.25f), eps)
        assertEquals(0.5f, backSpread(0.5f), eps)
        assertEquals(1f, backSpread(1f), eps)
    }

    @Test
    fun backSpread_越拉越大_方向不能反() {
        // 这条就是「拉到卡片回原位」的回归：必须单调递增。
        var prev = -1f
        var x = 0f
        while (x <= 1f) {
            val v = backSpread(x)
            assertTrue("backSpread 在 x=$x 处回退了（$prev -> $v）", v >= prev)
            prev = v
            x += 0.05f
        }
    }

    @Test
    fun backSpread_越界钳到01() {
        assertEquals(0f, backSpread(-0.5f), eps)
        assertEquals(1f, backSpread(1.7f), eps)
    }

    // ---------------- snapScaleToPixel：缩放后的宽度落在整像素 ----------------

    @Test
    fun snapScaleToPixel_乘回去是整数像素() {
        val extent = 1080f
        for (scale in listOf(0.68f, 0.7f, 0.8333f, 0.91f, 0.97f, 1f)) {
            val s = snapScaleToPixel(scale, extent)
            val px = s * extent
            assertEquals("scale=$scale 吸附后 $px 不是整像素", 0f, px - Math.round(px), 1e-2f)
            // 吸附只是微调，不能把缩放改得面目全非
            assertTrue("scale=$scale 吸附偏离过大：$scale -> $s", abs(s - scale) < 0.01f)
        }
    }

    @Test
    fun snapScaleToPixel_extent为0时原样返回() {
        // 首帧还没量到尺寸，extent=0；除零会算出 NaN/Infinity，页面直接消失
        assertEquals(0.8f, snapScaleToPixel(0.8f, 0f), eps)
        assertEquals(0.8f, snapScaleToPixel(0.8f, -10f), eps)
    }

    // ---------------- snapTranslationToPixel：左边缘落在整像素 ----------------

    @Test
    fun snapTranslationToPixel_左边缘是整数像素() {
        val extent = 1080f
        for (scale in listOf(0.68f, 0.75f, 0.9f)) {
            for (t in listOf(0f, 13.7f, -42.3f, 180.55f)) {
                val snapped = snapTranslationToPixel(t, scale, extent)
                val edge = extent * (1f - scale) / 2f + snapped
                assertEquals(
                    "scale=$scale t=$t 左边缘 $edge 不是整像素",
                    0f,
                    edge - Math.round(edge),
                    1e-2f,
                )
            }
        }
    }

    @Test
    fun snapTranslationToPixel_extent为0时原样返回() {
        assertEquals(37.5f, snapTranslationToPixel(37.5f, 0.8f, 0f), eps)
    }

    // ---------------- backVerticalShift：跟手漂移 ----------------

    @Test
    fun backVerticalShift_方向跟手指一致() {
        val h = 2400f
        val up = backVerticalShift(-300f, h, 0.68f, 24f)
        val down = backVerticalShift(300f, h, 0.68f, 24f)
        assertTrue("手指向上（负 delta）卡片应向上移，实际 $up", up < 0f)
        assertTrue("手指向下（正 delta）卡片应向下移，实际 $down", down > 0f)
        // 对称
        assertEquals(abs(up), abs(down), 1e-3f)
    }

    @Test
    fun backVerticalShift_不超出缩小后腾出的空隙() {
        val h = 2400f
        val scale = 0.68f
        val margin = 24f
        val maxShift = (h - h * scale) / 2f - margin
        // 拉得再远也不能飘出屏幕
        for (delta in listOf(100f, 500f, 1200f, 5000f, -5000f)) {
            val shift = abs(backVerticalShift(delta, h, scale, margin))
            assertTrue("delta=$delta 位移 $shift 超过上限 $maxShift", shift <= maxShift + 1e-3f)
        }
    }

    @Test
    fun backVerticalShift_增速递减_越拉越迟钝() {
        // 曲线是 1-(1-r)²，导数 2(1-r)：起手最快、越拉越慢（缓出），拉到半屏高后基本不再动。
        // 这条守的是「别把这条曲线改成线性」—— 线性的话卡片会一路跟手指飘到头。
        val h = 2400f
        val a = abs(backVerticalShift(200f, h, 0.68f, 24f)) - abs(backVerticalShift(100f, h, 0.68f, 24f))
        val b = abs(backVerticalShift(1200f, h, 0.68f, 24f)) - abs(backVerticalShift(1100f, h, 0.68f, 24f))
        assertTrue("前段增量 $a 应明显大于后段增量 $b", a > b * 3f)
    }

    @Test
    fun backVerticalShift_位移单调不减() {
        val h = 2400f
        var prev = -1f
        var d = 0f
        while (d <= 3000f) {
            val v = abs(backVerticalShift(d, h, 0.68f, 24f))
            assertTrue("delta=$d 处位移回退了（$prev -> $v）", v >= prev - 1e-3f)
            prev = v
            d += 50f
        }
    }

    @Test
    fun backVerticalShift_拉过半屏高就饱和() {
        // delta 超过半屏高以后 r 钳在 1，再拉也不动
        val h = 2400f
        val atHalf = abs(backVerticalShift(1200f, h, 0.68f, 24f))
        val beyond = abs(backVerticalShift(9000f, h, 0.68f, 24f))
        assertEquals(atHalf, beyond, 1e-3f)
    }

    @Test
    fun backVerticalShift_高度为0时不动() {
        assertEquals(0f, backVerticalShift(300f, 0f, 0.68f, 24f), eps)
    }

    @Test
    fun backVerticalShift_缩放为1时没有空隙可移() {
        // scale=1 时卡片和屏幕等大，maxShift<=0，任何手指位移都不该让页面动
        assertEquals(0f, backVerticalShift(300f, 2400f, 1f, 24f), eps)
    }

    // ---------------- 缓动 ----------------

    @Test
    fun FastOutExtraSlowIn_端点与单调() {
        assertEquals(0f, FastOutExtraSlowIn.transform(0f), 1e-3f)
        assertEquals(1f, FastOutExtraSlowIn.transform(1f), 1e-3f)
        var prev = -1f
        var x = 0f
        while (x <= 1f) {
            val v = FastOutExtraSlowIn.transform(x)
            assertTrue("缓动在 x=$x 处回退（$prev -> $v）", v >= prev - 1e-4f)
            prev = v
            x += 0.05f
        }
    }

    @Test
    fun FastOutExtraSlowIn_快启动慢收尾() {
        // 前 1/6 走到 0.4：明显快于线性
        assertTrue(
            "前 1/6 应已走完约 40%，实际 ${FastOutExtraSlowIn.transform(1f / 6f)}",
            FastOutExtraSlowIn.transform(1f / 6f) > 0.3f,
        )
        // 最后 1/6 只走一点点：明显慢于线性
        val tail = FastOutExtraSlowIn.transform(1f) - FastOutExtraSlowIn.transform(5f / 6f)
        assertTrue("最后 1/6 应只走一小段，实际 $tail", tail < 0.2f)
    }

    @Test
    fun pushPageEasing_端点与单调() {
        assertEquals(0f, pushPageEasing.transform(0f), 1e-3f)
        assertEquals(1f, pushPageEasing.transform(1f), 1e-2f)
        var prev = -1f
        var x = 0f
        while (x <= 1f) {
            val v = pushPageEasing.transform(x)
            assertTrue("push 缓动在 x=$x 处回退（$prev -> $v）", v >= prev - 1e-4f)
            prev = v
            x += 0.05f
        }
    }

    @Test
    fun pushPageEasing_起手快于线性() {
        assertTrue(
            "前 1/4 应明显快于线性，实际 ${pushPageEasing.transform(0.25f)}",
            pushPageEasing.transform(0.25f) > 0.4f,
        )
    }

    @Test
    fun backCardCorner_跟手程度插值并钳位() {
        assertEquals(0f, backCardCorner(0f).value, eps)
        assertEquals(BACK_CARD_CORNER.value * 0.5f, backCardCorner(0.5f).value, eps)
        assertEquals(BACK_CARD_CORNER.value, backCardCorner(1f).value, eps)
        assertEquals(0f, backCardCorner(-0.3f).value, eps)
        assertEquals(BACK_CARD_CORNER.value, backCardCorner(1.4f).value, eps)
    }

    // ---------------- 常量 ----------------

    @Test
    fun 预返回常量与原实现一致() {
        assertEquals(0.68f, BACK_MIN_SCALE, eps)
        assertEquals(0.26f, BACK_FOLLOW_WIDTH_RATIO, eps)
        assertEquals(380, BACK_COMMIT_MS)
        assertEquals(0.8f, BACK_SLIDE_WIDTH_RATIO, eps)
    }
}
