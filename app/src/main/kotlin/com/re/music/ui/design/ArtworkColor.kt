package com.re.music.ui.design

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap

/**
 * 从封面里取一个"能代表这张图"的主色。
 *
 * 算法照 Melox（`Example\音乐相关\Melox` 的 `ArtworkColor.kt`）：在 32×32 的网格上采样，
 * 跳过透明的、以及亮度过亮/过暗的像素，再按 **饱和度加权** 求平均——
 * 这样鲜艳的色块权重高，灰扑扑的大片背景色（天空、墙面）压不住它，
 * 直接算术平均会得到发灰的脏色。
 *
 * 取出来的是"原图色"，不在这里提亮或压暗：怎么用到界面上由调用方决定
 * （播放页是「提饱和 2 倍再渐隐到 background」）。
 */
fun ImageBitmap.extractArtworkColor(): Color? {
    if (width <= 0 || height <= 0) return null
    val pixels = toPixelMap()
    val stepX = (width / 32).coerceAtLeast(1)
    val stepY = (height / 32).coerceAtLeast(1)

    var redTotal = 0.0
    var greenTotal = 0.0
    var blueTotal = 0.0
    var weightTotal = 0.0
    var opaqueRedTotal = 0.0
    var opaqueGreenTotal = 0.0
    var opaqueBlueTotal = 0.0
    var opaqueCount = 0

    var y = stepY / 2
    while (y < height) {
        var x = stepX / 2
        while (x < width) {
            val c = pixels[x, y]
            if (c.alpha < 0.5f) {
                x += stepX
                continue
            }
            val red = c.red
            val green = c.green
            val blue = c.blue
            opaqueRedTotal += red
            opaqueGreenTotal += green
            opaqueBlueTotal += blue
            opaqueCount += 1

            val luminance = c.luminance()
            if (luminance < 0.05f || luminance > 0.95f) {
                x += stepX
                continue
            }
            val maximum = maxOf(red, green, blue)
            val minimum = minOf(red, green, blue)
            val saturation = if (maximum == 0f) 0f else (maximum - minimum) / maximum
            val weight = 0.25 + saturation * 1.75
            redTotal += red * weight
            greenTotal += green * weight
            blueTotal += blue * weight
            weightTotal += weight
            x += stepX
        }
        y += stepY
    }

    if (weightTotal == 0.0) {
        if (opaqueCount == 0) return null
        return Color(
            red = (opaqueRedTotal / opaqueCount).toFloat().coerceIn(0f, 1f),
            green = (opaqueGreenTotal / opaqueCount).toFloat().coerceIn(0f, 1f),
            blue = (opaqueBlueTotal / opaqueCount).toFloat().coerceIn(0f, 1f),
        )
    }
    return Color(
        red = (redTotal / weightTotal).toFloat().coerceIn(0f, 1f),
        green = (greenTotal / weightTotal).toFloat().coerceIn(0f, 1f),
        blue = (blueTotal / weightTotal).toFloat().coerceIn(0f, 1f),
    )
}

@Composable
fun rememberArtworkColor(art: ImageBitmap?): Color? =
    remember(art) { art?.extractArtworkColor() }

/**
 * 把取色提饱和后交给界面用：Melox 的动态流背景对封面色是 ×2.5 饱和度，
 * 这里留一个参数，播放页按需传（不要在整个 App 到处用，浓了会脏）。
 */
fun Color.boostSaturation(factor: Float): Color {
    val hsl = Accent.colorToHsl(this)
    return Accent.hslToColor(
        hsl[0],
        (hsl[1] * factor).coerceIn(0f, 1f),
        hsl[2],
    )
}
