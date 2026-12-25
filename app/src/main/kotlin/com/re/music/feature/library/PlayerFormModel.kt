package com.re.music.feature.library

/**
 * 第 5.3 口：播放页形态决策与沉浸封面羽化几何（纯 JVM，可单测）。
 *
 * 参考 Megurine `PlayerScreenModes.kt` / `ImmersiveCoverBleed.kt` 的分类思路独立实现，不拷代码：
 * - 平板横屏（宽≥840dp 且横向）继续走现有双栏分栏，不在分栏内叠加满屏出血；
 * - 多窗口/自由小窗（`isInMultiWindowMode`）或竖屏高度<600dp 的紧凑窗口进入小窗形态，自动禁用沉浸封面并收起底部六图标栏；
 * - 手机横屏（横向且未达平板分栏宽度）进入专属横屏布局，支持左侧封面出血右羽化；
 * - 竖屏常规尺寸支持沉浸封面上下羽化；沉浸模式下封面不做 3D 翻转，切歌改用淡入淡出。
 */
enum class PlayerFormKind {
    PORTRAIT,
    PHONE_LANDSCAPE,
    TABLET_SPLIT,
    COMPACT_WINDOW,
}

data class PlayerFormSpec(
    val kind: PlayerFormKind,
    val immersiveActive: Boolean,
    val immersiveLandscape: Boolean,
    val coverFlipEnabled: Boolean,
    val showBottomIconBar: Boolean,
)

const val IMMERSIVE_PORTRAIT_FEATHER: Float = 0.14f
const val IMMERSIVE_LANDSCAPE_FEATHER: Float = 0.28f
const val TABLET_SPLIT_MIN_WIDTH_DP: Int = 840
const val COMPACT_WINDOW_MAX_HEIGHT_DP: Int = 600

fun resolvePlayerForm(
    widthDp: Int,
    heightDp: Int,
    immersiveCoverSetting: Boolean,
    inMultiWindow: Boolean,
): PlayerFormSpec {
    val landscape = widthDp > heightDp
    val kind = when {
        landscape && widthDp >= TABLET_SPLIT_MIN_WIDTH_DP -> PlayerFormKind.TABLET_SPLIT
        inMultiWindow || (!landscape && heightDp < COMPACT_WINDOW_MAX_HEIGHT_DP) -> PlayerFormKind.COMPACT_WINDOW
        landscape -> PlayerFormKind.PHONE_LANDSCAPE
        else -> PlayerFormKind.PORTRAIT
    }
    val immersiveAllowed = (kind == PlayerFormKind.PORTRAIT && widthDp < 600) || kind == PlayerFormKind.PHONE_LANDSCAPE
    val immersiveActive = immersiveCoverSetting && immersiveAllowed
    return PlayerFormSpec(
        kind = kind,
        immersiveActive = immersiveActive,
        immersiveLandscape = immersiveActive && kind == PlayerFormKind.PHONE_LANDSCAPE,
        coverFlipEnabled = !immersiveActive,
        showBottomIconBar = kind != PlayerFormKind.COMPACT_WINDOW,
    )
}

fun immersiveSmoothstep(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    return x * x * (3f - 2f * x)
}

/**
 * 竖向羽化色标 `(位置, alpha)`：上下各 `feather` 比例内 smoothstep 渐隐，中段 alpha=1。
 * 位置单调递增且落在 `[0, 1]`，可直接映射成 `Brush.verticalGradient` 色标供 `DstIn` 遮罩使用。
 */
fun verticalFeatherStops(feather: Float): List<Pair<Float, Float>> {
    val edge = feather.coerceIn(0f, 0.5f)
    if (edge <= 0.001f) return listOf(0f to 1f, 1f to 1f)
    val steps = 12
    val stops = ArrayList<Pair<Float, Float>>(steps * 2 + 1)
    for (i in 0..steps) {
        val t = i / steps.toFloat()
        stops += (edge * t) to immersiveSmoothstep(t)
    }
    for (i in 1..steps) {
        val t = i / steps.toFloat()
        stops += ((1f - edge) + edge * t) to (1f - immersiveSmoothstep(t))
    }
    return stops
}

/**
 * 右侧横向羽化色标 `(位置, alpha)`：从 `[0, 1-feather]` 保持 alpha=1，末端 `feather` 比例内 smoothstep 降到 0。
 */
fun rightFeatherStops(feather: Float): List<Pair<Float, Float>> {
    val edge = feather.coerceIn(0.001f, 0.999f)
    val steps = 12
    val stops = ArrayList<Pair<Float, Float>>(steps + 2)
    stops += 0f to 1f
    stops += (1f - edge) to 1f
    for (i in 1..steps) {
        val t = i / steps.toFloat()
        stops += ((1f - edge) + edge * t) to (1f - immersiveSmoothstep(t))
    }
    return stops
}
