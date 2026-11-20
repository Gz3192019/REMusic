package com.re.music.ui.design

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp as lerpC
import androidx.compose.ui.graphics.toArgb
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * 全局强调色引擎 —— 照搬老版 `core/design/accent.dart` 与 `data/art/cover_repository.dart`。
 *
 * 核心思路：种子色不直接当主色用，而是「保留色相 + 夹紧亮度/饱和度」派生出 7 个语义色，
 * 再由 Theme 铺满整套 ColorScheme。这样暗封面不会糊成灰、纯红 logo 不会像警告弹窗。
 * 纯 Kotlin 算法，不引第三方取色库。
 */
data class Accent(
    val seed: Color,
    val primary: Color,
    val onPrimary: Color,
    val soft: Color,
    val glow: Color,
    val wash: Color,
    val deep: Color,
) {
    companion object {
        /** 缺封面/库空时的品牌色：取 Miuix 的 primary，澎湃OS 那一支蓝。 */
        val BRAND_SEED = Color(0xFF3482FF)

        // 品牌色是唯一「不派生」的特例——派生会被夹紧拉偏，跟澎湃OS 观感对不上。
        private val BRAND_LIGHT = Color(0xFF3482FF)
        private val BRAND_DARK = Color(0xFF277AF7)
        private val ON_DARK = Color(0xFF0B0B0C)

        /** 没封面时按文件路径哈希稳定选的 8 个备选色，深色底上都不刺眼。 */
        private val FALLBACKS = listOf(
            Color(0xFFE0A458), Color(0xFF6E9BD1), Color(0xFF9B7BD4), Color(0xFF4FB3A5),
            Color(0xFFD9746A), Color(0xFF7FAE72), Color(0xFFD08CB0), Color(0xFF8E9AA8),
        )

        fun fromSeed(seed: Color, dark: Boolean): Accent {
            val hsl = colorToHsl(seed)
            if (isBrand(seed)) {
                return fromPrimary(if (dark) BRAND_DARK else BRAND_LIGHT, hsl, dark)
            }
            // 无彩色种子（明度拉到顶/拉到底，或干脆选了黑白灰）：
            // 这时 colorToHsl 给的 hue 是 0°，下面再按饱和下限补饱和，等于凭空造一个红色——
            // 表现就是「面板往上拉应该越白，结果整屏变红」。这里直接走中性路径，不补色相。
            if (hsl[1] < 0.08f) {
                val g = if (dark) 0.66f else 0.44f
                return fromPrimary(Color(g, g, g), hsl, dark, 0f)
            }
            // 太灰的封面给一点色相倾向，太艳的压下去；深色当文字用要亮，浅色当实底要深。
            val sat = hsl[1].coerceIn(if (dark) 0.30f else 0.40f, 0.72f)
            val light = if (dark) 0.63f else 0.42f
            return fromPrimary(hslToColor(hsl[0], sat, light), hsl, dark, sat)
        }

        private fun fromPrimary(
            primary: Color,
            hsl: FloatArray,
            dark: Boolean,
            saturation: Float? = null,
        ): Accent {
            val sat = saturation ?: hsl[1].coerceIn(0.30f, 0.72f)
            val onPrimary = if (relativeLuminance(primary) > 0.55f) ON_DARK else Color.White
            return Accent(
                seed = hslToColor(hsl[0], sat, hsl[2]),
                primary = primary,
                onPrimary = onPrimary,
                soft = primary.copy(alpha = if (dark) 0.16f else 0.12f),
                glow = primary.copy(alpha = if (dark) 0.32f else 0.20f),
                wash = hslToColor(hsl[0], sat * 0.9f, if (dark) 0.22f else 0.86f),
                deep = hslToColor(hsl[0], sat * 0.7f, if (dark) 0.07f else 0.94f),
            )
        }

        /** 换歌/换色时让整屏颜色「化」过去，而不是瞬间跳。 */
        fun lerp(a: Accent, b: Accent, t: Float): Accent = Accent(
            seed = lerpC(a.seed, b.seed, t),
            primary = lerpC(a.primary, b.primary, t),
            onPrimary = lerpC(a.onPrimary, b.onPrimary, t),
            soft = lerpC(a.soft, b.soft, t),
            glow = lerpC(a.glow, b.glow, t),
            wash = lerpC(a.wash, b.wash, t),
            deep = lerpC(a.deep, b.deep, t),
        )

        /** FNV-1a 哈希任意 key（通常是文件路径）→ 稳定的备选色，同一首歌永远同色。 */
        fun seedForKey(key: String): Color {
            var hash = 0x811c9dc5.toInt()
            for (ch in key) {
                hash = (hash xor ch.code) * 0x01000193.toInt()
            }
            return FALLBACKS[((hash and 0x7FFFFFFF) % FALLBACKS.size)]
        }

        /**
         * 从封面位图取主色：缩到 32×32，跳过近黑/近白/灰，按色相分 24 桶加权投票，
         * 取票数最高桶的加权均值。不用平均色——平均会把暖色和冷色混成一团灰。
         */
        fun dominantColor(src: Bitmap): Color? {
            if (src.width == 0 || src.height == 0) return null
            val scaled = if (src.width == 32 && src.height == 32) {
                src
            } else {
                Bitmap.createScaledBitmap(src, 32, 32, false)
            }
            return try {
                val buckets = 24
                val weight = FloatArray(buckets)
                val sumR = FloatArray(buckets)
                val sumG = FloatArray(buckets)
                val sumB = FloatArray(buckets)
                val px = IntArray(32 * 32)
                scaled.getPixels(px, 0, 32, 0, 0, 32, 32)
                for (argb in px) {
                    val a = (argb ushr 24) and 0xFF
                    if (a < 200) continue
                    val r = (argb ushr 16) and 0xFF
                    val g = (argb ushr 8) and 0xFF
                    val b = argb and 0xFF
                    val mx = max(r, max(g, b))
                    val mn = min(r, min(g, b))
                    val delta = mx - mn
                    // 近黑/近白/灰不携带「这张图是什么颜色」的信息
                    if (mx < 28 || mn > 236 || delta < 14) continue
                    val hue = when (mx) {
                        r -> ((g - b).toFloat() / delta) % 6f
                        g -> (b - r).toFloat() / delta + 2f
                        else -> (r - g).toFloat() / delta + 4f
                    }.let { ((it * 60f) + 360f) % 360f }
                    val bucket = (hue / (360f / buckets)).toInt() % buckets
                    val w = (delta.toFloat() / mx) * (0.35f + 0.65f * (mx / 255f))
                    weight[bucket] += w
                    sumR[bucket] += r * w
                    sumG[bucket] += g * w
                    sumB[bucket] += b * w
                }
                var best = -1
                var bestW = 0f
                for (i in 0 until buckets) {
                    if (weight[i] > bestW) {
                        bestW = weight[i]
                        best = i
                    }
                }
                if (best < 0 || bestW <= 0f) null else Color(
                    red = (sumR[best] / bestW / 255f).coerceIn(0f, 1f),
                    green = (sumG[best] / bestW / 255f).coerceIn(0f, 1f),
                    blue = (sumB[best] / bestW / 255f).coerceIn(0f, 1f),
                )
            } finally {
                if (scaled !== src) scaled.recycle()
            }
        }

        private fun isBrand(c: Color): Boolean =
            (c.toArgb() and 0xFFFFFF) == (BRAND_SEED.toArgb() and 0xFFFFFF)

        /** sRGB 相对亮度（线性化），用于自动选黑/白前景。 */
        private fun relativeLuminance(c: Color): Float {
            fun linear(v: Float) = if (v <= 0.03928f) v / 12.92f else ((v + 0.055f) / 1.055f).pow(2.4f)
            return 0.2126f * linear(c.red) + 0.7152f * linear(c.green) + 0.0722f * linear(c.blue)
        }

        /** RGB(0..1) → HSL：h 单位度 [0,360)，s/l 单位 [0,1]。选色 UI 需要读写 HSL，故公开。 */
        fun colorToHsl(c: Color): FloatArray {
            val r = c.red
            val g = c.green
            val b = c.blue
            val mx = max(r, max(g, b))
            val mn = min(r, min(g, b))
            val d = mx - mn
            val l = (mx + mn) / 2f
            if (d < 1e-6f) return floatArrayOf(0f, 0f, l)
            val s = d / (1f - abs(2f * l - 1f)
                .let { if (it < 1e-6f) 1e-6f else it })
            val h = when (mx) {
                r -> ((g - b) / d) % 6f
                g -> (b - r) / d + 2f
                else -> (r - g) / d + 4f
            }.let { ((it * 60f) + 360f) % 360f }
            return floatArrayOf(h, s.coerceIn(0f, 1f), l)
        }

        fun hslToColor(hDeg: Float, s: Float, l: Float): Color {
            val h = ((hDeg % 360f) + 360f) % 360f
            // 明度必须夹在 0..1：拖动/滑杆可能给出 0.9999 或 1.0001，
            // 不夹的话 c 会算出负值，顶端本该是白的色板会染回色相色（用户看到的"变红"）。
            val ll = l.coerceIn(0f, 1f)
            val ss = s.coerceIn(0f, 1f)
            if (ll >= 0.999f) return Color(1f, 1f, 1f)
            if (ll <= 0.001f) return Color(0f, 0f, 0f)
            val c = (1f - abs(2f * ll - 1f)) * ss
            val x = c * (1f - abs((h / 60f) % 2f - 1f))
            val m = ll - c / 2f
            val (r, g, b) = when ((h / 60f).toInt() % 6) {
                0 -> Triple(c, x, 0f)
                1 -> Triple(x, c, 0f)
                2 -> Triple(0f, c, x)
                3 -> Triple(0f, x, c)
                4 -> Triple(x, 0f, c)
                else -> Triple(c, 0f, x)
            }
            return Color(
                (r + m).coerceIn(0f, 1f),
                (g + m).coerceIn(0f, 1f),
                (b + m).coerceIn(0f, 1f),
            )
        }

        private fun Float.pow(n: Float): Float = Math.pow(this.toDouble(), n.toDouble()).toFloat()
    }
}

/** 一个可选的固定强调色种子，照搬老版 `core/design/presets.dart`。 */
data class AccentPreset(val id: String, val label: String, val seed: Color)

object AccentPresets {
    const val DEFAULT_ID = "miuix"
    // 前 6 档索引与 0.15.27 的旧 accentId 一一对应，老用户升级后配色不变；
    // 后 3 档补老版色板。种子仍走 Accent.fromSeed 派生，深浅主题保持同一色相。
    val all = listOf(
        AccentPreset("miuix", "澎湃蓝", Color(0xFF3482FF)), // 0 默认
        AccentPreset("red", "绯红", Color(0xFFE5484D)),      // 1 旧红
        AccentPreset("blue", "晴空蓝", Color(0xFF3B82F6)),   // 2 旧蓝
        AccentPreset("green", "青竹", Color(0xFF30A46C)),    // 3 旧绿
        AccentPreset("cyan", "青瓷", Color(0xFF00A6A6)),     // 4 旧青
        AccentPreset("violet", "薰衣草", Color(0xFF8E4EC6)), // 5 旧紫
        AccentPreset("amber", "琥珀", Color(0xFFE0A458)),    // 6
        AccentPreset("pink", "樱粉", Color(0xFFFB7299)),     // 7
        AccentPreset("coral", "陶土", Color(0xFFD9746A)),    // 8
    )

    fun byId(id: String?): AccentPreset = all.firstOrNull { it.id == id } ?: all.first()
    fun labels(): List<String> = all.map { it.label }
}
