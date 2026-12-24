package com.re.music.feature.library

import kotlin.math.PI
import kotlin.math.sin

/**
 * 封面翻转（借鉴路线第 5 口小步 2，参考 Megurine `CoverFlip.kt` 思路独立实现，不拷代码）。
 *
 * 纯 JVM 几何与状态迁移函数：不引 Compose / Android 类，方便 JUnit 直跑。
 * 相比 v1.0.74 的老翻转新增两点核心能力：
 * 1. 帧几何分离：进度允许弹簧过冲到 1.04，`raw` 参与旋转角度计算，但透明度/模糊用夹取后的 `p`，
 *    翻到正位时角度精确归 0，背面不镜像。
 * 2. 快速连切决策：动画进行中若新封面就是正面原封面（A→B→A 且还没翻过半），反向折返回正面，
 *    不再硬着头皮翻到错误的背面或只换背面图。
 */
internal data class CoverFlipFrame(
    val showBack: Boolean,
    val rotationY: Float,
    val sideOnAlpha: Float,
    val edgeBlurFraction: Float,
)

internal fun coverFlipFrame(progress: Float, direction: Int): CoverFlipFrame {
    val raw = progress.coerceIn(0f, 1.08f)
    val p = raw.coerceIn(0f, 1f)
    val showBack = p >= 0.5f
    val sign = if (direction < 0) -1f else 1f
    val wave = sin(PI * p).toFloat()
    return CoverFlipFrame(
        showBack = showBack,
        rotationY = sign * (180f * raw - if (showBack) 180f else 0f),
        sideOnAlpha = 1f - 0.55f * wave,
        edgeBlurFraction = if (raw <= 0f || raw >= 1f) 0f else wave,
    )
}

internal enum class FlipTransitionAction {
    /** 当前不在翻转，开始一轮新翻转。 */
    START,

    /** 翻转途中目标又变了：替换背面封面继续翻完（p>=0.5 时直接收尾）。 */
    RETARGET,

    /** 还没翻过半（p<0.5）又切回了正面封面：原路翻回正面。 */
    REVERSE,

    /** 目标已在背面队列里：不打断当前翻转。 */
    IGNORE,
}

internal fun flipTransitionPlan(
    isFlipping: Boolean,
    progress: Float,
    targetIsFront: Boolean,
    targetIsBack: Boolean,
): FlipTransitionAction {
    if (!isFlipping) return FlipTransitionAction.START
    if (targetIsBack) return FlipTransitionAction.IGNORE
    if (targetIsFront && progress < 0.5f) return FlipTransitionAction.REVERSE
    return FlipTransitionAction.RETARGET
}
