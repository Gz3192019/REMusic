package com.re.music.feature.library

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToLong
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme


/**
 * 进度条：照 Melox 的 `PlayerProgress` 观感（Miuix 线性指示器 + 按下加粗）。
 *
 * 之前是 8dp 轨道 + 18dp 圆头，视觉上像老式滑块。Melox 的做法是：
 * - 静止 **6dp**，按下拉到 **12dp** 并左右各撑出 4dp（`spring(0.85/550)`），松手弹回；
 * - 没有圆头滑块，整条就是指示器本体；
 * - 前景取主色 @60%，轨道取前景 @30%（同一色系的淡色，不是灰）；
 * - 触摸目标 24dp，按下即跳转，拖动跟手，松手才真的 seek。
 */
@Composable
internal fun ScrubBar(
    positionProvider: () -> Long,
    durationMs: Long,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val safeDuration = durationMs.coerceAtLeast(1L)
    // v-1.0.56：进度不在组合期读。原来 `val positionMs = positionProvider()` 写在组合体里，
    // 播放中每 500ms 回填一次进度，整块 ScrubBar 都要重算 fraction 与两个时间文本。
    // 现在：进度条在 progress lambda 里读（Miuix 的 LinearProgressIndicator 在 draw 阶段调它，
    // 只重绘不重组）；左侧已播时间拆进 ElapsedTimeText 子 composable，只有它自己重组。
    var seekingMs by remember { mutableFloatStateOf(0f) }
    var seeking by remember { mutableStateOf(false) }
    val progressProvider: () -> Float = {
        val displayed = if (seeking) seekingMs else positionProvider().toFloat()
        (displayed.coerceIn(0f, safeDuration.toFloat()) / safeDuration.toFloat()).coerceIn(0f, 1f)
    }

    val barHeight by animateDpAsState(
        targetValue = if (seeking) 12.dp else 6.dp,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 550f),
        label = "scrubHeight",
    )
    val barExpansion by animateDpAsState(
        targetValue = if (seeking) 8.dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 550f),
        label = "scrubExpansion",
    )
    val indicator = colors.primary.copy(alpha = 0.6f)

    Column(modifier) {
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .height(24.dp),
        ) {
            val trackWidth = maxWidth
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(24.dp)
                    .pointerInput(safeDuration) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            fun positionAt(x: Float): Long {
                                val f = if (size.width == 0) 0f else (x / size.width).coerceIn(0f, 1f)
                                seekingMs = f * safeDuration.toFloat()
                                return seekingMs.roundToLong()
                            }
                            positionAt(down.position.x)
                            seeking = true
                            down.consume()
                            var completed = false
                            try {
                                completed = drag(down.id) { change ->
                                    positionAt(change.position.x)
                                    change.consume()
                                }
                                if (completed) onSeek(seekingMs.roundToLong())
                            } finally {
                                seeking = false
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                LinearProgressIndicator(
                    progress = progressProvider,
                    colors = ProgressIndicatorDefaults.progressIndicatorColors(
                        foregroundColor = indicator,
                        backgroundColor = indicator.copy(alpha = 0.3f),
                    ),
                    height = barHeight,
                    modifier = Modifier.width(trackWidth + barExpansion),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            ElapsedTimeText(
                positionProvider = positionProvider,
                seeking = seeking,
                seekingMs = seekingMs,
                safeDuration = safeDuration,
                color = colors.onBackgroundVariant,
            )
            Text(
                text = trackDuration(durationMs),
                fontSize = 11.5.sp,
                color = colors.onBackgroundVariant,
            )
        }
    }
}

/** 进度条左侧的已播时间：进度回填只让这一个 Text 重组，不带动整条进度条。 */
@Composable
private fun ElapsedTimeText(
    positionProvider: () -> Long,
    seeking: Boolean,
    seekingMs: Float,
    safeDuration: Long,
    color: Color,
) {
    val shown = if (seeking) seekingMs else positionProvider().toFloat()
    val ms = shown.coerceIn(0f, safeDuration.toFloat()).toLong()
    Text(
        text = trackDuration(ms),
        fontSize = 11.5.sp,
        color = color,
    )
}

/** 「回到当前」右边的当前时间：进度回填只重组这一个 Text。 */
@Composable
internal fun CurrentPositionText(
    positionProvider: () -> Long,
    color: Color,
) {
    Text(
        text = trackDuration(positionProvider()),
        fontSize = 12.sp,
        color = color,
    )
}
