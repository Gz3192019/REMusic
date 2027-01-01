package com.re.music.ui.design

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 曲库字母索引条（lab27，v1.0.173 修正垂直居中与坐标映射一致性）。
 *
 * 条宽 20dp、自适应格高（v2.0.0）：基准 15dp、封顶 30dp；可视空间宽裕时自动拉伸铺满列表可视高度，
 * 分组过多装不下时按「可用高度 ÷ 分组数」等比压缩，特大屏超过 30dp 封顶居中不拉散。
 * 每格高度统一取整数像素节距，字母列作为一个整体在外层传入的可视高度内垂直居中。
 *
 * 触摸 Column 与左侧 44dp 预览气泡挂在同一个固定高度、垂直居中的容器下，
 * 触摸坐标与气泡偏移天然共用同一原点，不受居中位置影响而错位。
 */
@Composable
fun AlphabetSideBar(
    sections: List<String>,
    modifier: Modifier = Modifier,
    onSectionSelected: (Int) -> Unit,
) {
    if (sections.isEmpty()) return
    val colors = MiuixTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val currentSections by rememberUpdatedState(sections)
    val currentOnSelect by rememberUpdatedState(onSectionSelected)

    var active by remember { mutableStateOf(false) }
    var activeIndex by remember { mutableIntStateOf(-1) }

    BoxWithConstraints(modifier) {
        val count = sections.size
        val preferredCellPx = with(density) { AlphabetCellHeight.toPx() }
        val maxCellPx = with(density) { AlphabetMaxCellHeight.toPx() }
        val availableHeightPx = with(density) { maxHeight.toPx() }
        // 整数像素节距：每格实际像素高与手指映射严格一致，自适应拉伸并在可用高度内不溢出
        val cellPxInt = AlphabetIndexMath.cellPitchPx(preferredCellPx, availableHeightPx, count, maxCellPx)
        val cellDp = with(density) { cellPxInt.toDp() }
        val totalHeightDp = cellDp * count
        val totalHeightPx = cellPxInt * count

        // contentAlignment = Center：字母条整体在给定可视高度内垂直居中；
        // 内部容器高度恰好等于所有格子总高，pointerInput 的 y 从 0 起算即为首格顶部。
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .width(AlphabetSideBarWidth)
                    .height(totalHeightDp),
            ) {
            Column(
                Modifier
                    .width(AlphabetSideBarWidth)
                    .height(totalHeightDp)
                    .pointerInput(count, cellPxInt) {
                        fun indexAt(y: Float): Int =
                            AlphabetIndexMath.indexAt(y, cellPxInt, currentSections.size)

                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            active = true
                            var last = indexAt(down.position.y)
                            activeIndex = last
                            currentOnSelect(last)
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)

                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    // 抬手那一刻的位置也要算：`input swipe` 的最后一次 MOVE 常在
                                    // 中途，真正落点在 ACTION_UP 上，漏掉它就会「拖到底只跳到 K」。
                                    val index = indexAt(change.position.y)
                                    if (index != last) {
                                        last = index
                                        activeIndex = index
                                        currentOnSelect(index)
                                    }
                                    break
                                }
                                change.consume()
                                val index = indexAt(change.position.y)
                                if (index != last) {
                                    last = index
                                    activeIndex = index
                                    currentOnSelect(index)
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                            active = false
                            activeIndex = -1
                        }
                    },
            ) {
                sections.forEachIndexed { index, section ->
                    val selected = active && activeIndex == index
                    Box(
                        Modifier
                            .width(AlphabetSideBarWidth)
                            .height(cellDp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = section,
                            fontSize = if (selected) 13.5.sp else 10.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (selected) {
                                colors.primary
                            } else {
                                colors.onBackgroundVariant.copy(alpha = 0.55f)
                            },
                        )
                    }
                }
            }

            // 预览气泡：与上方触摸 Column 共享同一原点（TopStart），右缘停在索引条左缘外 8dp，不遮挡字母
            AnimatedVisibility(
                visible = active && activeIndex in 0 until count,
                enter = fadeIn() + scaleIn(initialScale = 0.8f),
                exit = fadeOut() + scaleOut(targetScale = 0.8f),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset(
                        x = (-52).dp,
                        y = with(density) {
                            val bubblePx = 44.dp.toPx().toInt()
                            (cellPxInt * activeIndex.coerceAtLeast(0) + (cellPxInt - bubblePx) / 2).toDp()
                        },
                    ),
            ) {
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(colors.surface.copy(alpha = 0.92f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = sections.getOrElse(activeIndex) { "" },
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.primary,
                    )
                }
            }
            }
        }
    }
}

val AlphabetSideBarWidth = 20.dp
val AlphabetCellHeight = 15.dp
val AlphabetMaxCellHeight = 30.dp
