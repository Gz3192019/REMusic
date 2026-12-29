package com.re.music.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

// 预返回动画参数与几何。
//
// 算法照抄 StegoTank（SetGo）的 AospSuiteTransition / CrossActivityPredictive:
// 卡片跟着手势缩放 + 沿手势方向推开，松手后滑行到站、尾部才淡出。
//
// 抽成独立文件的原因：这几条是**纯函数**，不碰 Compose 状态、也不碰 Android API，
// 可以在 JVM 单测里直接验（见 BackGestureMathTest）。原来它们埋在 AppShell 里，
// 每次改动画都要靠真机拖手势看效果，改错了也拿不出证据。

/**
 * 根页翻页弹簧：数值照 Melox `PlayerPagerNavigationSpringSpec`（miuix 上游同款）。
 * stiffness 322.2 / 临界阻尼略偏硬 / visibilityThreshold 0.5：2→0 跨两页也在半秒内干脆落位，
 * 原来 420 刚度 + 0.01 阈值尾巴拖到 0.7s，跨两页（曲库→我的）会明显发黏。
 */
internal val pageSpring = spring<Float>(
    stiffness = 322.2f,
    dampingRatio = 32.31f / (2f * kotlin.math.sqrt(322.2f)),
    visibilityThreshold = 0.5f,
)

/**
 * Miuix 导航程序化转场曲线：照 `NavSettleEasing(0.8f, 0.95f)` 实现（欠阻尼二阶系统）。
 * 起手快、中段顺、尾段慢慢收，和 500ms 的 programmatic tween 配套。
 */
private class MiuixNavSettleEasing(
    private val response: Float,
    private val dampingRatio: Float,
) : Easing {
    private val r: Float
    private val w: Float
    private val c2: Float

    init {
        val period = 6.283185307179586 / response.toDouble()
        val periodSq = period * period
        val damping = 4.0 * Math.PI * dampingRatio.toDouble() / response.toDouble()
        w = (sqrt(4.0 * periodSq - damping * damping) / 2.0).toFloat()
        r = (-damping / 2.0).toFloat()
        c2 = r / w
    }

    override fun transform(fraction: Float): Float {
        val t = fraction.toDouble()
        val decay = exp(r.toDouble() * t)
        return (1.0 + decay * (-cos(w.toDouble() * t) + c2.toDouble() * sin(w.toDouble() * t))).toFloat()
    }
}

internal val pushPageEasing: Easing = MiuixNavSettleEasing(0.8f, 0.95f)

/** push 页程序化进出：照 Miuix 默认导航 500ms tween，不再用偏硬的弹簧。 */
internal val pushTween = tween<Float>(durationMillis = 500, easing = pushPageEasing)

/** 播放页 sheet 的位移缓动：起手快、落地稳，避免和弹簧叠加后过冲（lab18）。 */
internal val sheetEase: Easing = FastOutSlowInEasing

/** sheet 收口的弹簧：临界阻尼、响应 0.2s（照 Melox 的 folmeSpring(1f, 0.2f)）。 */
internal val sheetSpring = spring<Float>(dampingRatio = 1f, stiffness = 700f)

/**
 * 播放胶囊 → 播放页容器展开：比旧的 700 刚度更松一档，临界阻尼不过冲，
 * 配合上沿/圆角的容器形变显得从容，而不是「整页咚一下顶上来」。
 */
internal val playerSheetSpring = spring<Float>(dampingRatio = 1f, stiffness = 420f)

/** 播放页缩回胶囊：单调缓出，避免欠阻尼尾部回弹造成闪动。 */
internal val playerSheetCloseTween = tween<Float>(durationMillis = 320, easing = FastOutSlowInEasing)

/** 圆形铺开页（搜索/设置）程序化进出：单调缓动，避免欠阻尼尾部过零把圆缩没又弹出来闪一下。 */
internal val circleRevealTween = tween<Float>(durationMillis = 360, easing = FastOutSlowInEasing)

/**
 * 官方 FastOutExtraSlowIn：快启动、极慢收尾（分段三次贝塞尔，节点在 (1/6, 0.4)）。
 * 松手后页面是「滑行到站」而不是「嗖」一下到位。
 */
internal val FastOutExtraSlowIn: Easing = run {
    val knotX = 0.166666f
    val knotY = 0.4f
    val first = CubicBezierEasing(0.05f / knotX, 0f, 0.133333f / knotX, 0.06f / knotY)
    val second = CubicBezierEasing(
        (0.208333f - knotX) / (1f - knotX),
        (0.82f - knotY) / (1f - knotY),
        (0.25f - knotX) / (1f - knotX),
        (1f - knotY) / (1f - knotY),
    )
    Easing { fraction ->
        if (fraction < knotX) knotY * first.transform(fraction / knotX)
        else knotY + (1f - knotY) * second.transform((fraction - knotX) / (1f - knotX))
    }
}

/** 跟手到底时卡片的最小缩放。 */
internal const val BACK_MIN_SCALE = 0.68f

/** 跟手/松手/滑入时顶层卡片的圆角（拉满时最大）。 */
internal val BACK_CARD_CORNER = 24.dp

/** 按推开程度插值圆角：全屏时保持直角，缩成卡片后四角圆起来。 */
internal fun backCardCorner(spread: Float) = BACK_CARD_CORNER * spread.coerceIn(0f, 1f)

/** 跟手到底时卡片沿手势方向的推开量（占屏宽比例）。 */
internal const val BACK_FOLLOW_WIDTH_RATIO = 0.26f

/** 松手提交的滑出时长（毫秒），与 [FastOutExtraSlowIn] 配合。 */
internal const val BACK_COMMIT_MS = 380

/** 松手提交时二次加速滑出的终点（占屏宽比例）。 */
internal const val BACK_SLIDE_WIDTH_RATIO = 0.8f

/** 垂直跟手时卡片与屏幕边缘至少留出的空隙。 */
internal val BACK_EDGE_MARGIN = 8.dp

/**
 * 系统手势进度（0..1）→ 卡片「被推开」的程度（0..1）。线性，拉多少走多少。
 *
 * **方向别搞反**：SetGo 里的 progress 是「顶层页剩余可见度」（1=全屏，0=完全退出），
 * 而 Android 的 `BackEvent.progress` 是「返回进度」（0=刚摸到边缘，1=拉到底），两者互补。
 * 直接把返回进度喂进 `MIN + (1-MIN)*x` 就会变成「越拉越大、拉到头回到全屏」，
 * 表现正是「拉到卡片回原位」「卡在半空」。
 *
 * 这里也不做 SetGo 的 BackGestureEasing 整形：那条曲线会让卡片明显落后手指，
 * 而这里要的是严格跟手。
 */
internal fun backSpread(progress: Float): Float = progress.coerceIn(0f, 1f)

/** scale 吸附到整像素，防子像素模糊。 */
internal fun snapScaleToPixel(scale: Float, extent: Float): Float =
    if (extent <= 0f) scale else scale.times(extent).roundToInt() / extent

/** 左边缘吸附到整像素（translation 相应微调）。 */
internal fun snapTranslationToPixel(translation: Float, scale: Float, extent: Float): Float {
    if (extent <= 0f) return translation
    val half = extent * (1f - scale) / 2f
    return (half + translation).roundToInt() - half
}

/**
 * 垂直跟手：页面跟随手指上下轻微漂移。
 * 位移量受「缩小后多出来的空隙」限制，所以不会飘出屏幕，也不会跟着手指抖。
 */
internal fun backVerticalShift(rawDelta: Float, height: Float, scale: Float, marginPx: Float): Float {
    if (height <= 0f) return 0f
    val half = height / 2f
    val ratio = min(half, abs(rawDelta)) / half
    // 1 - (1-r)² 缓出：导数 2(1-r)，起手最快、越拉越迟钝，拉过半屏高后 r 钳在 1 不再动。
    val damped = 1f - (1f - ratio) * (1f - ratio)
    val maxShift = ((height - height * scale) / 2f - marginPx).coerceAtLeast(0f)
    return maxShift * damped * (if (rawDelta < 0f) -1f else 1f)
}
