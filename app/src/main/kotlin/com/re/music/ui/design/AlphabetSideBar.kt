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
import androidx.compose.foundation.layout.fillMaxHeight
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
 * 曲库字母索引条（lab27），几何照 Melox `component/library/AlphabetSideBar.kt`：
 * 条宽 20dp、单格首选 15dp；当分组多到装不下时按「可用高度 ÷ 分组数」等比压缩，
 * 所以 27 格在 500dp 高的列表里会变成 11dp 一格 —— 手指映射必须跟着实测节距走，
 * 否则底部几个字母会跳错（lab27 第一版就是固定按 15dp 算的，实测 M 之后全部偏移）。
 *
 * 按住时当前字母放大，并在条左侧弹出一颗 44dp 的预览气泡；切字母给一次触感。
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
        val raw = maxHeight / sections.size
        val cellPitch = if (raw > AlphabetCellHeight) AlphabetCellHeight else raw
        val cellPx = with(density) { cellPitch.toPx() }.coerceAtLeast(1f)

        Box(Modifier.fillMaxHeight()) {
            Column(
                Modifier
                    .width(AlphabetSideBarWidth)
                    .fillMaxHeight()
                    .pointerInput(sections.size, cellPx) {
                        fun indexAt(y: Float): Int =
                            (y / cellPx).toInt().coerceIn(0, currentSections.lastIndex)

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
                            .height(cellPitch),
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

            // 预览气泡：贴在索引条左侧，只在按住时出现
            AnimatedVisibility(
                visible = active && activeIndex >= 0,
                enter = fadeIn() + scaleIn(initialScale = 0.8f),
                exit = fadeOut() + scaleOut(targetScale = 0.8f),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(
                        x = (-26).dp,
                        y = cellPitch * activeIndex.coerceAtLeast(0) + (cellPitch - 44.dp) / 2,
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

val AlphabetSideBarWidth = 20.dp
val AlphabetCellHeight = 15.dp
