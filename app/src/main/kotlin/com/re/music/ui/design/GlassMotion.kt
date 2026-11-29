package com.re.music.ui.design

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.tween
import top.yukonga.miuix.kmp.anim.folmeSpring
import kotlin.math.max

/**
 * 动效规格表。
 *
 * 数值不是自己拍的，逐条照 Melox 的 `GlassMotion`（`third_party/miuix/glass/src/.../GlassMotion.kt`，
 * Apache-2.0，compose-miuix-ui 原作）搬过来，只把 API 换成我们依赖里现成的 `folmeSpring`。
 * 目的只有一个：让 REmusic 的按压、指示器、顶栏、转场手感和 Miuix 原生组件一致。
 *
 * 原则：**改数值先改这里**，组件里不要再写裸 `spring(...)` / `tween(...)`，
 * 否则两套曲线并存，手感又会碎掉。
 */
object GlassMotion {

    /** 位移类弹簧的收敛阈值，照 Folme 的 `0.002 × 0.75`。 */
    private const val TRANSFORM_THRESHOLD = 0.0015f

    /** 照 Melox `springOf(damping, response)`：response 是阻尼振荡周期，秒。 */
    fun <T> springOf(damping: Float, response: Float): SpringSpec<T> =
        folmeSpring(damping = damping, response = response)

    /** 位移类弹簧额外带一个收敛阈值，避免 0.0001 级的尾抖继续跑帧。 */
    fun transformSpring(damping: Float, response: Float): SpringSpec<Float> =
        folmeSpring(damping = damping, response = response, visibilityThreshold = TRANSFORM_THRESHOLD)

    // ---- 按压 ----------------------------------------------------------------

    /** 按下去：0.99 阻尼、0.15s 响应——几乎不过冲，落得干脆。 */
    fun <T> pressDown(): SpringSpec<T> = springOf(0.99f, 0.15f)

    /** 松手回弹：同阻尼、0.3s 响应——比按下慢一倍，读起来是"松手"而不是"弹飞"。 */
    fun <T> pressUp(): SpringSpec<T> = springOf(0.99f, 0.3f)

    /** 按压缩进量：整个短边扣掉 10dp，而不是按比例。 */
    const val PRESS_INSET_DP: Float = 10f

    /** 按压缩放的下限，小控件不至于缩成一个点。 */
    const val PRESS_SCALE_MIN: Float = 0.9f

    /** 算一个表面的按压缩放：短边越短缩得越多，封底 0.9。 */
    fun pressScale(shorterSidePx: Float, density: Float): Float = if (shorterSidePx <= 0f) {
        1f
    } else {
        max((shorterSidePx - PRESS_INSET_DP * density) / shorterSidePx, PRESS_SCALE_MIN)
    }

    // ---- 底栏 ----------------------------------------------------------------

    /** 指示器前缘：0.7 / 0.4s，走的时候先拉伸。 */
    fun <T> navIndicator(): SpringSpec<T> = springOf(0.7f, 0.4f)

    /** 指示器后缘：0.75 / 0.5s，比前缘慢，胶囊因此被拉长。 */
    fun <T> navIndicatorTrail(): SpringSpec<T> = springOf(0.75f, 0.5f)

    /** 底栏跟随拖拽：临界阻尼 1 / 0.15s，跟手不飘。 */
    fun <T> navDragFollow(): SpringSpec<T> = springOf(1f, 0.15f)

    /** 指示器填充色进入按压。 */
    fun navPressEnter(): SpringSpec<androidx.compose.ui.graphics.Color> = springOf(1f, 0.2f)

    /** 指示器填充色离开按压。 */
    fun navPressExit(): SpringSpec<androidx.compose.ui.graphics.Color> = springOf(0.95f, 0.35f)

    /** 底栏显隐。 */
    fun <T> navShowHide(): SpringSpec<T> = springOf(1f, 0.3f)

    // ---- 顶栏 ----------------------------------------------------------------

    /** 顶栏展开成大标题。 */
    fun <T> barExpand(): SpringSpec<T> = springOf(1f, 0.3f)

    /** 顶栏收成小标题，比展开快一倍。 */
    fun <T> barCollapse(): SpringSpec<T> = springOf(1f, 0.15f)

    /** 大标题跟手滚动。 */
    fun <T> barTrack(): SpringSpec<T> = springOf(1f, 0.6f)

    // ---- 通用 ----------------------------------------------------------------

    /** 分段标签 / 选项卡指示器的默认弹簧。 */
    fun <T> default(): SpringSpec<T> = springOf(0.95f, 0.35f)

    /** 元素带缩放入场。 */
    fun <T> scaleIn(): SpringSpec<T> = springOf(0.6f, 0.35f)

    /** 元素带缩放退场。 */
    fun <T> scaleOut(): SpringSpec<T> = springOf(0.75f, 0.2f)

    /** 弹窗进场。 */
    fun <T> popupEnter(): SpringSpec<T> = springOf(0.8f, 0.28f)

    /** 弹窗退场。 */
    fun <T> popupExit(): SpringSpec<T> = springOf(0.95f, 0.2f)

    /** 底栏内容（填充色、目的色）用 150ms 的缓入缓出曲线，不弹簧。 */
    fun navContentFloat(): FiniteAnimationSpec<Float> = tween(
        durationMillis = 150,
        easing = CubicBezierEasing(0.33f, 0f, 0.67f, 1f),
    )

    /** 半透明淡入：80ms 线性，比几何先到位，避免"先看见一个透明的壳"。 */
    fun fadeIn(): FiniteAnimationSpec<Float> = tween(durationMillis = 80, easing = androidx.compose.animation.core.LinearEasing)

    /** 淡出：150ms 线性，比淡入慢，避免读成一闪。 */
    fun fadeOut(): FiniteAnimationSpec<Float> = tween(durationMillis = 150, easing = androidx.compose.animation.core.LinearEasing)
}

