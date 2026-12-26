package com.re.music.feature.player

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/** 切歌手势方向：0 不切歌，1 下一首（手指上滑），-1 上一首（手指下滑）。 */
internal const val SWIPE_SONG_NONE = 0
internal const val SWIPE_SONG_NEXT = 1
internal const val SWIPE_SONG_PREVIOUS = -1

/** 纵向锁定锥角比例：abs(dy) 至少为 abs(dx) 的 1.5 倍（偏离竖直方向不超过约 34°）才接管，避免斜滑/点按钮误触。 */
private const val VERTICAL_DOMINANCE_RATIO = 1.5f

/** 松手结算触发切歌所需的最小纵向净位移（dp）。 */
internal const val VERTICAL_SWIPE_TRIGGER_DP = 96

/**
 * 判断累计位移是否已明确锁定为垂直滑动：
 * 必须超过 touchSlop 的 1.5 倍，且纵向幅度至少为横向的 1.5 倍（斜滑优先留给左右翻页看歌词/点击控件）。
 */
internal fun isVerticalSwipeDominant(dx: Float, dy: Float, touchSlopPx: Float): Boolean =
    abs(dy) > touchSlopPx * 1.5f && abs(dy) >= abs(dx) * VERTICAL_DOMINANCE_RATIO

/**
 * 松手时根据纵向净位移解析切歌动作（向上为负、向下为正）：
 * 手指拖动途中不切歌、松手才结算，滑过一段后往回拉低于阈值即可取消。
 */
internal fun resolveVerticalSwipeSongAction(
    dy: Float,
    thresholdPx: Float,
    hasNext: Boolean,
    hasPrevious: Boolean,
): Int = when {
    dy <= -thresholdPx -> if (hasNext) SWIPE_SONG_NEXT else SWIPE_SONG_NONE
    dy >= thresholdPx -> if (hasPrevious) SWIPE_SONG_PREVIOUS else SWIPE_SONG_NONE
    else -> SWIPE_SONG_NONE
}

/**
 * 封面页「上下滑动切换歌曲」手势（v1.0.117 调低灵敏度版）：
 * - **松手才结算**：拖动途中只累计位移不立即切歌，往回拉回阈值内松手即取消，消除「一碰就切」的误触感；
 * - **高阈值 + 窄方向锥角**：净位移阈值 96dp，纵向需为横向 1.5 倍以上才锁定垂直；
 * - **横向零消费**：未锁定垂直前不消费任何事件，锁定垂直后只消费纵向事件，左右滑看歌词交给外层 HorizontalPager；
 * - 下拉收起播放页由播放页顶栏的 dismissGesture 承担。
 */
@Composable
internal fun Modifier.trackSwipeChangeTrack(
    hasNext: Boolean,
    hasPrevious: Boolean,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
): Modifier {
    val currentHasNext by rememberUpdatedState(hasNext)
    val currentHasPrevious by rememberUpdatedState(hasPrevious)
    val currentOnNext by rememberUpdatedState(onNext)
    val currentOnPrevious by rememberUpdatedState(onPrevious)
    val haptics = LocalHapticFeedback.current

    return this.pointerInput(Unit) {
        val touchSlopPx = viewConfiguration.touchSlop
        val thresholdPx = VERTICAL_SWIPE_TRIGGER_DP.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var dx = 0f
            var dy = 0f
            var axis = 0 // 0=未定方向，1=垂直（松手结算），2=水平/已让出（本手势不再切歌）
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: run {
                    axis = 2
                    break
                }
                if (!change.pressed) break
                // 手势已被子组件（如进度条）消费时让出，不误切歌
                if (axis == 0 && change.isConsumed) {
                    axis = 2
                    break
                }
                val delta = change.positionChange()
                dx += delta.x
                dy += delta.y
                if (axis == 0 && (abs(dx) > touchSlopPx || abs(dy) > touchSlopPx)) {
                    axis = if (isVerticalSwipeDominant(dx, dy, touchSlopPx)) 1 else 2
                }
                if (axis == 1) {
                    change.consume()
                }
            }
            // 仅正常抬手且已锁定垂直时按最终净位移结算；中途拉回阈值内则不动作
            if (axis == 1) {
                when (resolveVerticalSwipeSongAction(dy, thresholdPx, currentHasNext, currentHasPrevious)) {
                    SWIPE_SONG_NEXT -> {
                        currentOnNext()
                        haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
                    }
                    SWIPE_SONG_PREVIOUS -> {
                        currentOnPrevious()
                        haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
                    }
                }
            }
        }
    }
}
