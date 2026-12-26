package com.re.music.feature.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import kotlin.math.abs

/** 切歌手势方向：0 不切歌，1 下一首（手指上滑），-1 上一首（手指下滑）。 */
internal const val SWIPE_SONG_NONE = 0
internal const val SWIPE_SONG_NEXT = 1
internal const val SWIPE_SONG_PREVIOUS = -1

/**
 * 判断累计位移是否已明确锁定为垂直滑动：
 * 必须超过系统 touchSlop，且纵向幅度严格大于横向（斜滑时优先照顾左右翻页看歌词）。
 */
internal fun isVerticalSwipeDominant(dx: Float, dy: Float, touchSlopPx: Float): Boolean =
    abs(dy) > touchSlopPx && abs(dy) > abs(dx)

/**
 * 根据纵向累计位移解析切歌动作（位移已减阈值前由调用方判断 touchSlop）。
 * @param dy 纵向累计位移（像素，向上为负、向下为正）
 * @param thresholdPx 触发切歌所需的最小纵向位移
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
 * 封面页「上下滑动切换歌曲」手势：
 * - 只接管纵向主导（abs(dy) > touchSlop 且 abs(dy) > abs(dx)）的拖动，绝不消费横向位移，
 *   因此左右滑看歌词（外层 HorizontalPager）完全不受影响；
 * - 单次触摸最多切一首（committed 后余下位移不再连跳），抬手后下一次滑动可再切；
 * - 下拉收起播放页由播放页顶栏的 dismissGesture 承担，封面区垂直手势专用于上下滑切歌。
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
        val thresholdPx = 64.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var dx = 0f
            var dy = 0f
            var axis = 0 // 0=未定方向，1=垂直（本手势接管），2=水平（交给 pager）
            var committed = false
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) break
                val delta = change.positionChange()
                dx += delta.x
                dy += delta.y
                if (axis == 0 && (abs(dx) > touchSlopPx || abs(dy) > touchSlopPx)) {
                    axis = if (isVerticalSwipeDominant(dx, dy, touchSlopPx)) 1 else 2
                }
                if (axis == 1) {
                    if (!committed) {
                        when (resolveVerticalSwipeSongAction(dy, thresholdPx, currentHasNext, currentHasPrevious)) {
                            SWIPE_SONG_NEXT -> {
                                currentOnNext()
                                haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
                                committed = true
                            }
                            SWIPE_SONG_PREVIOUS -> {
                                currentOnPrevious()
                                haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
                                committed = true
                            }
                        }
                    }
                    change.consume()
                }
            }
        }
    }
}
