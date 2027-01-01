package com.re.music.feature.settings

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.feature.eq.MiniSwitch
import com.re.music.play.dsp.DSP_BANDS
import com.re.music.play.dsp.GRAPHIC_EQ_BAND_COUNT
import com.re.music.play.dsp.GRAPHIC_EQ_MAX_DB
import com.re.music.play.dsp.GRAPHIC_EQ_MIN_DB
import com.re.music.play.dsp.GraphicEqPreset
import com.re.music.play.dsp.graphicFreqFullLabel
import com.re.music.play.dsp.graphicFreqShortLabel
import com.re.music.play.dsp.graphicGainLabel
import com.re.music.play.dsp.matchGraphicEqPreset
import com.re.music.play.dsp.snapGraphicEqGain
import top.yukonga.miuix.kmp.basic.SliderDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.VerticalSlider
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.ui.semantics.Role

/**
 * 对标 Melox `EqualizerScreen` 的 10 段图形均衡器（v1.0.133）：
 *
 * - 没有频响曲线、滤波类型、Q 值或前级概念，只有「开关 + 曲风预设横排 + 10 根纵向推子 + 重置」；
 * - 直接驱动 [com.re.music.play.dsp.SoundProfile] 自带的 10 段 DSP（31Hz…16kHz），与上方音色风格共用一条链与持久化；
 * - 滑轨采用 Melox 同款「自绘圆角轨道与圆点 + 透明官方 VerticalSlider 覆盖」结构：视觉轨道与触摸滑块同源同高，
 *   不再使用 Crossfade / animateContentSize 叠多套横向编辑器，彻底杜绝半透明悬空滑轨；
 * - 关闭状态下推子半透明、点击预设或拖动任一推子都会自动开启；重置让 10 根推子弹簧归位到 0。
 */
@Composable
internal fun GraphicEqSection(
    enabled: Boolean,
    gains: List<Float>,
    onToggleEnabled: (Boolean) -> Unit,
    onSelectPreset: (GraphicEqPreset) -> Unit,
    onGainChange: (Int, Float, Boolean) -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
    trackHeight: Dp = 184.dp,
) {
    val colors = MiuixTheme.colorScheme
    val activePreset = remember(gains) { matchGraphicEqPreset(gains) }
    var draggingIndex by remember { mutableIntStateOf(-1) }
    val presetListState = rememberLazyListState()

    val dimAlpha by animateFloatAsState(
        targetValue = if (enabled) 1f else 0.62f,
        animationSpec = tween(220),
        label = "graphicEqAlpha",
    )

    // 重置或点选离屏预设后，把选中胶囊平滑滚回可见区域（对标 Melox reset 后露出 Custom）。
    LaunchedEffect(activePreset) {
        val target = GraphicEqPreset.entries.indexOf(activePreset).coerceAtLeast(0)
        val info = presetListState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == target }
        if (info == null) {
            presetListState.animateScrollToItem(target)
        } else {
            val start = presetListState.layoutInfo.viewportStartOffset
            val end = presetListState.layoutInfo.viewportEndOffset
            if (info.offset < start || info.offset + info.size > end) {
                presetListState.animateScrollToItem(target)
            }
        }
    }

    SoundCard(
        title = "均衡器",
        modifier = modifier,
        subtitle = if (enabled) "App 内置 10 段 · 与上方音色共用引擎" else "已关闭 · 拖动推子或选预设即开启",
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val canReset = enabled && gains.any { kotlin.math.abs(it) > 0.01f }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = canReset, onClick = onReset, role = Role.Button)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = "重置",
                        fontSize = 12.sp,
                        color = if (canReset) colors.primary else colors.onBackgroundVariant.copy(alpha = 0.45f),
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.width(2.dp))
                MiniSwitch(checked = enabled, onCheckedChange = onToggleEnabled)
            }
        },
    ) {
        LazyRow(
            state = presetListState,
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 2.dp),
        ) {
            items(GraphicEqPreset.entries, key = { it.name }) { preset ->
                AnimatedChip(
                    label = preset.label,
                    selected = activePreset == preset,
                    onClick = { onSelectPreset(preset) },
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 22.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            val draggingBand = if (draggingIndex in 0 until GRAPHIC_EQ_BAND_COUNT) draggingIndex else -1
            val readoutText = if (draggingBand >= 0) {
                "${graphicFreqFullLabel(DSP_BANDS[draggingBand])}  ·  ${graphicGainLabel(gains.getOrElse(draggingBand) { 0f })} dB"
            } else {
                "上下推子调高低音 · 0 为原声 · 拖动自动开启"
            }
            Crossfade(
                targetState = readoutText,
                animationSpec = tween(160),
                label = "eqReadoutFade",
            ) { text ->
                Text(
                    text = text,
                    fontSize = if (draggingBand >= 0) 12.5.sp else 11.5.sp,
                    fontWeight = if (draggingBand >= 0) FontWeight.Medium else FontWeight.Normal,
                    color = if (draggingBand >= 0) colors.primary else colors.onBackgroundVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Spacer(Modifier.height(6.dp))
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val railWidth = 12.dp
            val firstCenterOffset = 12.dp
            val colPitch = ((maxWidth - firstCenterOffset * 2) / (GRAPHIC_EQ_BAND_COUNT - 1))
                .coerceAtLeast(20.dp)
            val sidePadding = (firstCenterOffset - colPitch / 2).coerceAtLeast(0.dp)

            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = sidePadding),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    for (index in 0 until GRAPHIC_EQ_BAND_COUNT) {
                        val gain = gains.getOrElse(index) { 0f }
                        val isDragging = index == draggingIndex
                        val labelColor by animateColorAsState(
                            targetValue = when {
                                isDragging -> colors.primary
                                gain != 0f && enabled -> colors.onBackground
                                else -> colors.onBackgroundVariant
                            },
                            animationSpec = tween(180),
                            label = "faderLabelColor",
                        )
                        Column(
                            modifier = Modifier
                                .width(colPitch)
                                .alpha(dimAlpha),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            GraphicEqFader(
                                gain = gain,
                                enabled = enabled,
                                dragging = isDragging,
                                railWidth = railWidth,
                                trackHeight = trackHeight,
                                onGainChange = { value, smooth ->
                                    if (draggingIndex != index && smooth) draggingIndex = index
                                    onGainChange(index, value, smooth)
                                },
                                onDragEnd = { if (draggingIndex == index) draggingIndex = -1 },
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = graphicFreqShortLabel(DSP_BANDS[index]),
                                fontSize = 10.sp,
                                fontWeight = if (isDragging) FontWeight.Medium else FontWeight.Normal,
                                color = if (isDragging) colors.primary else colors.onBackgroundVariant,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = graphicGainLabel(gain),
                                fontSize = 10.5.sp,
                                fontWeight = if (isDragging) FontWeight.Medium else FontWeight.Normal,
                                color = labelColor,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GraphicEqFader(
    gain: Float,
    enabled: Boolean,
    dragging: Boolean,
    railWidth: Dp,
    trackHeight: Dp,
    onGainChange: (Float, Boolean) -> Unit,
    onDragEnd: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    // 拖动时 1:1 跟手（snap），松手或点选预设/重置时弹簧滑到位，避免手指延迟与跳档抽搐。
    val drawGain by animateFloatAsState(
        targetValue = gain,
        animationSpec = if (dragging) snap() else spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
        label = "faderDrawGain",
    )
    val knobRadius by animateFloatAsState(
        targetValue = if (dragging) 6.5f else 5.5f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium),
        label = "faderKnobRadius",
    )
    val stemColor by animateColorAsState(
        targetValue = if (enabled) colors.primary else colors.primary.copy(alpha = 0.55f),
        animationSpec = tween(200),
        label = "faderStemColor",
    )
    val railColor by animateColorAsState(
        targetValue = colors.surfaceVariant,
        animationSpec = tween(200),
        label = "faderRailColor",
    )
    val centerMarkColor = colors.dividerLine.copy(alpha = 0.85f)
    val knobInnerColor = colors.surface

    val transparentSliderColors = SliderDefaults.sliderColors(
        foregroundColor = Color.Transparent,
        disabledForegroundColor = Color.Transparent,
        backgroundColor = Color.Transparent,
        disabledBackgroundColor = Color.Transparent,
        thumbColor = Color.Transparent,
        disabledThumbColor = Color.Transparent,
        keyPointColor = Color.Transparent,
        keyPointForegroundColor = Color.Transparent,
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(trackHeight),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val trackW = railWidth.toPx().coerceAtMost(size.width)
            val radius = trackW / 2f
            val left = center.x - radius
            val travel = (size.height - trackW).coerceAtLeast(0f)
            // 与 miuix VerticalSlider 内部 centerY = thumbRadius + (1-f)*availableHeight 严格一致：
            // gain = -6..+6 → centerY = center.y - gain/12 * travel（底部 -6dB，顶部 +6dB）。
            val posY = center.y - (drawGain / 12f) * travel
            val rounded = CornerRadius(radius)

            drawRoundRect(
                color = railColor,
                topLeft = Offset(left, 0f),
                size = Size(trackW, size.height),
                cornerRadius = rounded,
            )
            // 0dB 中位参考刻线（横贯本列中心，一眼看出中点位置）。
            drawLine(
                color = centerMarkColor,
                start = Offset(center.x - 10.dp.toPx(), center.y),
                end = Offset(center.x + 10.dp.toPx(), center.y),
                strokeWidth = 1.dp.toPx(),
            )
            val stemTop = minOf(posY, center.y)
            val stemLen = kotlin.math.abs(posY - center.y)
            if (stemLen > 0.4f) {
                drawRoundRect(
                    color = stemColor,
                    topLeft = Offset(left, stemTop),
                    size = Size(trackW, stemLen),
                    cornerRadius = CornerRadius(minOf(radius, stemLen / 2f)),
                )
            }
            val kr = knobRadius.dp.toPx()
            drawCircle(color = stemColor, radius = kr, center = Offset(center.x, posY))
            drawCircle(color = knobInnerColor, radius = kr * 0.44f, center = Offset(center.x, posY))
        }
        VerticalSlider(
            value = gain,
            onValueChange = { v -> onGainChange(snapGraphicEqGain(v), true) },
            modifier = Modifier.fillMaxSize(),
            enabled = true,
            valueRange = GRAPHIC_EQ_MIN_DB..GRAPHIC_EQ_MAX_DB,
            steps = 23,
            onValueChangeFinished = onDragEnd,
            width = railWidth,
            colors = transparentSliderColors,
            hapticEffect = SliderDefaults.SliderHapticEffect.Step,
        )
    }
}
