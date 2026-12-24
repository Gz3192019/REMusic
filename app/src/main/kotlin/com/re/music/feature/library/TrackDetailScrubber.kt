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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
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
 *
 * v1.0.99（借鉴第 5.1 口辉光进度条）：新增纯 Compose 辉光层——播放头径向光晕 + 已播段淡色外发光，
 * 在 `drawBehind` 阶段读取 [progressProvider] 与 `barHeight`，不增加每帧重组，也不引入 API 33 专属 RuntimeShader；
 * 按下拖动时光晕半径与亮度同步抬升，松手回落。`glow = false` 时与原 6dp/12dp 进度条完全一致。
 */
@Composable
internal fun ScrubBar(
    positionProvider: () -> Long,
    durationMs: Long,
    onSeek: (Long) -> Unit,
    glow: Boolean,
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
                    modifier = Modifier
                        .width(trackWidth + barExpansion)
                        .drawBehind {
                            if (!glow) return@drawBehind
                            val spec = scrubGlowSpec(
                                trackWidthPx = size.width,
                                canvasHeightPx = size.height,
                                barHeightPx = barHeight.toPx(),
                                progress = progressProvider(),
                                seeking = seeking,
                            )
                            if (spec.headAlpha <= 0f || spec.headX <= 0f) return@drawBehind
                            val cx = spec.headX.coerceIn(0f, size.width)
                            val cy = spec.centerY
                            // 已播段外发光：比进度条略高、圆角更大的低透明色带
                            val barGlowH = barHeight.toPx() * 1.8f
                            drawRoundRect(
                                color = indicator.copy(alpha = spec.barAlpha),
                                topLeft = Offset(0f, cy - barGlowH / 2f),
                                size = Size(cx, barGlowH),
                                cornerRadius = CornerRadius(barGlowH / 2f, barGlowH / 2f),
                            )
                            // 播放头柔光球：多层径向渐变自然衰减，不依赖硬件加速模糊 API
                            val center = Offset(cx, cy)
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colorStops = arrayOf(
                                        0.0f to indicator.copy(alpha = spec.headAlpha),
                                        0.4f to indicator.copy(alpha = spec.headAlpha * 0.55f),
                                        1.0f to Color.Transparent,
                                    ),
                                    center = center,
                                    radius = spec.haloRadiusPx,
                                ),
                                radius = spec.haloRadiusPx,
                                center = center,
                            )
                        },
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

/** 进度条辉光几何与强度参数（纯 JVM 数据，单测安全）。 */
internal data class ScrubGlowSpec(
    val headX: Float,
    val centerY: Float,
    val haloRadiusPx: Float,
    val headAlpha: Float,
    val barAlpha: Float,
)

/**
 * 辉光参数：播放头 x 按进度比例定位，光晕半径随条高放大（按下 12dp 时光晕约为静止 6dp 的 2 倍），
 * 亮度在按下拖动时提升；进度为 0（未起播）时不画光球避免起点一团亮斑。
 */
internal fun scrubGlowSpec(
    trackWidthPx: Float,
    canvasHeightPx: Float,
    barHeightPx: Float,
    progress: Float,
    seeking: Boolean,
): ScrubGlowSpec {
    val safeW = trackWidthPx.coerceAtLeast(0f)
    val p = progress.coerceIn(0f, 1f)
    return ScrubGlowSpec(
        headX = safeW * p,
        centerY = canvasHeightPx.coerceAtLeast(0f) / 2f,
        haloRadiusPx = barHeightPx.coerceAtLeast(1f) * (if (seeking) 2.5f else 2.3f),
        headAlpha = if (p <= 0f) 0f else if (seeking) 0.44f else 0.26f,
        barAlpha = if (seeking) 0.18f else 0.09f,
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
