package com.re.music.ui.shell

/**
 * 液态折射底栏（第 5.4 口）的纯 JVM 参数模型：不依赖 Android / Compose，
 * 供底栏着色器参数与单测共用。SDF 折射思路参考液态玻璃圆角矩形距离场，独立实现不拷代码。
 */
data class LiquidNavBarSpec(
    val lensActive: Boolean,
    val barBlurDp: Float,
    val barRefractionHeightDp: Float,
    val barRefractionAmountDp: Float,
    val barChromaticAberration: Float,
    val indicatorDroplet: Boolean,
)

data class LensDropletFrame(
    val refractionHeightDp: Float,
    val refractionAmountDp: Float,
    val chromaticAberration: Float,
    val scaleX: Float,
    val scaleY: Float,
    val tintAlpha: Float,
)

const val NAV_BAR_FROSTED_BLUR_DP: Float = 25f

/**
 * 底栏材质决策：「液态折射底栏」开关打开，且全局玻璃可用、有采样层、支持运行时着色器，
 * 才进入液态折射模式；任一条件不满足退回普通乳白磨砂底栏（25dp 模糊、无水滴折射）。
 */
fun resolveLiquidNavBarSpec(
    switchOn: Boolean,
    glassEnabled: Boolean,
    hasBackdrop: Boolean,
    runtimeShaderSupported: Boolean,
): LiquidNavBarSpec {
    val lens = switchOn && glassEnabled && hasBackdrop && runtimeShaderSupported
    return if (lens) {
        LiquidNavBarSpec(
            lensActive = true,
            barBlurDp = 8f,
            barRefractionHeightDp = 26f,
            barRefractionAmountDp = 30f,
            barChromaticAberration = 0.22f,
            indicatorDroplet = true,
        )
    } else {
        LiquidNavBarSpec(
            lensActive = false,
            barBlurDp = NAV_BAR_FROSTED_BLUR_DP,
            barRefractionHeightDp = 0f,
            barRefractionAmountDp = 0f,
            barChromaticAberration = 0f,
            indicatorDroplet = false,
        )
    }
}

/**
 * 指示水滴一帧的参数：
 * - 按下进度 [pressedFraction]（0..1）越大，折射带与位移越强、色散越明显、表面色染越薄（看得清弯折）；
 * - 移动速度 [velocityPxPerSec]（取绝对值，方向对称）带来体积守恒的横向拉伸 / 纵向压扁，封顶 20%。
 */
fun lensDropletFrame(pressedFraction: Float, velocityPxPerSec: Float): LensDropletFrame {
    val p = pressedFraction.coerceIn(0f, 1f)
    val stretch = (kotlin.math.abs(velocityPxPerSec) / 14_000f).coerceIn(0f, 0.20f)
    return LensDropletFrame(
        refractionHeightDp = 8f + 7f * p,
        refractionAmountDp = 10f + 10f * p,
        chromaticAberration = 0.14f + 0.26f * p,
        scaleX = 1f + stretch,
        scaleY = (1f - stretch * 0.6f).coerceAtLeast(0.78f),
        tintAlpha = 0.12f - 0.05f * p,
    )
}

/**
 * 圆角矩形有符号距离场（SDF）：中心在原点，负值在内部、0 在轮廓、正值在外部。
 * 用于单测验证水滴/胶囊折射带宽相对轮廓的几何关系。
 */
fun roundedRectSdf(px: Float, py: Float, halfWidth: Float, halfHeight: Float, cornerRadius: Float): Float {
    val r = cornerRadius.coerceIn(0f, minOf(halfWidth, halfHeight))
    val qx = kotlin.math.abs(px) - (halfWidth - r)
    val qy = kotlin.math.abs(py) - (halfHeight - r)
    val outside = kotlin.math.hypot(qx.coerceAtLeast(0f), qy.coerceAtLeast(0f))
    return outside + minOf(maxOf(qx, qy), 0f) - r
}
