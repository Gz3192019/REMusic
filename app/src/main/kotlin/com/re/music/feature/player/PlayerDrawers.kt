package com.re.music.feature.player

import android.content.Context
import android.media.AudioManager
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.distinctUntilChanged
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.re.music.feature.settings.SoundCardFrame
import com.re.music.feature.settings.SoundEffectsHub
import com.re.music.play.PlaybackController
import com.re.music.play.PresetEq
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.semantics.Role

internal fun speedOptionLabel(v: Float): String {
    val text = if (v % 1f == 0f) v.toInt().toString() else v.toString().trimEnd('0')
    return "${text}x"
}

/**
 * 睡眠定时抽屉（v1.0.74）：播放页不再弹 Dialog，改成跟 Melox `SleepTimerSheet` 一样的
 * 底部抽屉；内容仍与设置页 [SleepTimerSheet] 共用同一套
 * 小时/分钟轮与 00:00=关闭语义。
 */
@Composable
internal fun SleepTimerSheet(
    show: Boolean,
    currentMinutes: Int,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val tertiary = colors.onBackgroundVariant.copy(alpha = 0.68f)
    var hour by remember { mutableIntStateOf((currentMinutes / 60).coerceIn(0, 12)) }
    var minute by remember { mutableIntStateOf((currentMinutes % 60).coerceIn(0, 59)) }
    LaunchedEffect(show) {
        if (show) {
            hour = (currentMinutes / 60).coerceIn(0, 12)
            minute = (currentMinutes % 60).coerceIn(0, 59)
        }
    }
    val total = hour * 60 + minute
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    OverlayBottomSheet(
        show = show,
        title = "睡眠定时",
        enableWindowDim = true,
        onDismissRequest = onDismiss,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(top = 4.dp, bottom = bottomInset + 16.dp),
        ) {
            Text(
                text = if (total == 0) "当前：关闭" else "当前：$hour 小时 $minute 分后暂停",
                fontSize = 11.5.sp,
                color = tertiary,
                modifier = Modifier.padding(bottom = 6.dp),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("小时", fontSize = 11.sp, color = tertiary)
                    DampedWheelPicker(
                        value = hour,
                        onValueChange = { hour = it },
                        range = 0..12,
                        label = { "$it" },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("分钟", fontSize = 11.sp, color = tertiary)
                    DampedWheelPicker(
                        value = minute,
                        onValueChange = { minute = it },
                        range = 0..59,
                        label = { if (it < 10) "0$it" else "$it" },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.surfaceVariant)
                        .clickable(role = Role.Button) { onConfirm(0) }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("关闭定时", fontSize = 14.sp, color = colors.onBackground)
                }
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.primary)
                        .clickable(role = Role.Button) { onConfirm(total) }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("确定", fontSize = 14.sp, color = colors.onPrimary)
                }
            }
        }
    }
}

/**
 * 播放页的「播放与音效」底部抽屉（v1.0.134 对标 Melox `AudioSettingsSheet` 的紧凑菜单形态）：
 * 只放播放倍速卡 + [SoundEffectsHub] 模块入口层（链路状态摘要 + 5 个模块行），高度包裹内容，
 * 不再把 88% 屏高的推子与网格长页塞进抽屉里；点模块由调用方先关抽屉再压栈打开独立详情页。
 */
@Composable
internal fun TrackAudioSheet(
    show: Boolean,
    speedLevels: List<Float>,
    speedValue: Float,
    onSelectSpeed: (Float) -> Unit,
    eq: PresetEq,
    player: PlaybackController,
    currentStyleId: String,
    onOpenModule: (String) -> Unit,
    onBypassAll: () -> Unit,
    onDismiss: () -> Unit,
    renderInRootScaffold: Boolean = true,
) {
    val colors = MiuixTheme.colorScheme
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    OverlayBottomSheet(
        show = show,
        title = "播放与音效",
        insideMargin = DpSize(0.dp, 0.dp),
        enableWindowDim = true,
        renderInRootScaffold = renderInRootScaffold,
        onDismissRequest = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
        ) {
            SoundCardFrame {
                Text(
                    text = "播放倍速",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.onBackground,
                )
                Spacer(Modifier.height(10.dp))
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(horizontal = 2.dp),
                ) {
                    items(speedLevels.size, key = { "speed-$it" }) { idx ->
                        val value = speedLevels[idx]
                        val selected = abs(value - speedValue) < 0.001f
                        val bg by animateColorAsState(
                            targetValue = if (selected) colors.primary else colors.surfaceVariant,
                            animationSpec = tween(200),
                            label = "speedBg",
                        )
                        val fg by animateColorAsState(
                            targetValue = if (selected) colors.onPrimary else colors.onBackgroundVariant,
                            animationSpec = tween(200),
                            label = "speedFg",
                        )
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(bg)
                                .clickable(role = Role.Button) { onSelectSpeed(value) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = speedOptionLabel(value),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = fg,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            SoundEffectsHub(
                eq = eq,
                player = player,
                currentStyleId = currentStyleId,
                onOpenModule = onOpenModule,
                onBypassAll = onBypassAll,
            )
            Spacer(Modifier.height(bottomInset + 12.dp))
        }
    }
}
/**
 * 带轻微阻尼与触感/声音反馈的滚轮（v1.0.80 定时关闭专用，参照 miuix NumberPicker 手势逻辑改写）。
 *
 * 与原生 NumberPicker 的差别：
 * - 甩动衰减更快（frictionMultiplier 4.2）且回弹用略欠阻尼的 spring，停得稳但不生硬；
 * - 每滚过一格触发一次 CLOCK_TICK 轻震 + 系统按键轻音；声音走 AudioManager.playSoundEffect，
 *   遵守系统静音/触感设置，不需要额外权限。
 */
@Composable
private fun DampedWheelPicker(
    value: Int,
    onValueChange: (Int) -> Unit,
    range: IntRange,
    label: (Int) -> String,
    modifier: Modifier = Modifier,
    itemHeight: Dp = 45.dp,
    visibleItemCount: Int = 5,
) {
    val colors = MiuixTheme.colorScheme
    val selectedColor = colors.onSurface
    val unselectedColor = colors.onSurfaceSecondary
    val titleStyle = MiuixTheme.textStyles.title1.copy(fontWeight = FontWeight.SemiBold)
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val coercedValue = value.coerceIn(range)
    val itemCount = range.last - range.first + 1
    val currentIndex = coercedValue - range.first
    val halfVisibleCount = visibleItemCount / 2
    val view = LocalView.current
    val context = LocalContext.current
    val audio = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }
    val density = LocalDensity.current
    var itemHeightPx by remember(itemHeight, density) { mutableIntStateOf(with(density) { itemHeight.roundToPx() }) }

    var dragOffset by remember { mutableFloatStateOf(0f) }
    val flingAnim = remember { Animatable(0f) }
    var isDragging by remember { mutableStateOf(false) }
    var isUserScrolling by remember { mutableStateOf(false) }
    val totalOffset by remember { computedStateOf { dragOffset + flingAnim.value } }

    fun feedbackTick() {
        try {
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            audio?.playSoundEffect(AudioManager.FX_KEY_CLICK, 0.18f)
        } catch (_: Throwable) {
        }
    }

    LaunchedEffect(coercedValue) {
        if (!isDragging && dragOffset == 0f) flingAnim.snapTo(0f)
    }

    val effectiveIndex by remember(currentIndex, itemCount) {
        computedStateOf {
            (currentIndex + totalOffset.roundToInt()).coerceIn(0, itemCount - 1)
        }
    }
    var lastTickIndex by remember { mutableIntStateOf(currentIndex) }
    LaunchedEffect(Unit) {
        snapshotFlow { effectiveIndex }
            .distinctUntilChanged()
            .collect { index ->
                if (index != lastTickIndex) {
                    if (isUserScrolling) feedbackTick()
                    lastTickIndex = index
                }
            }
    }

    val totalHeight = itemHeight * visibleItemCount
    val draggableState = rememberDraggableState { delta ->
        if (itemHeightPx > 0) {
            val newOffset = dragOffset - delta / itemHeightPx
            dragOffset = newOffset.coerceIn(
                -(currentIndex.toFloat()),
                (itemCount - 1 - currentIndex).toFloat(),
            )
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(totalHeight)
            .clipToBounds()
            .draggable(
                orientation = Orientation.Vertical,
                state = draggableState,
                onDragStarted = {
                    flingAnim.stop()
                    dragOffset += flingAnim.value
                    dragOffset = dragOffset.coerceIn(
                        -(currentIndex.toFloat()),
                        (itemCount - 1 - currentIndex).toFloat(),
                    )
                    flingAnim.snapTo(0f)
                    isDragging = true
                    isUserScrolling = true
                },
                onDragStopped = { velocity ->
                    isDragging = false
                    if (itemHeightPx > 0) {
                        val currentDragOffset = dragOffset
                        dragOffset = 0f
                        flingAnim.snapTo(currentDragOffset)
                        val velocityInItems = -velocity / itemHeightPx
                        // 比原生更阻尼：摩擦系数更大，冲一下就慢慢停住
                        val decay = exponentialDecay<Float>(frictionMultiplier = 4.2f)
                        val min = -(currentIndex.toFloat())
                        val max = (itemCount - 1 - currentIndex).toFloat()
                        flingAnim.updateBounds(min, max)
                        flingAnim.animateDecay(velocityInItems, decay)
                        flingAnim.updateBounds(Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY)
                        val snappedTarget = flingAnim.value.roundToInt().toFloat()
                        flingAnim.animateTo(
                            targetValue = snappedTarget,
                            animationSpec = spring(dampingRatio = 0.86f, stiffness = 520f),
                        )
                        val offsetInt = flingAnim.value.roundToInt()
                        val newIndex = (currentIndex + offsetInt).coerceIn(0, itemCount - 1)
                        val newValue = range.first + newIndex
                        if (newValue != coercedValue) currentOnValueChange(newValue)
                        isUserScrolling = false
                        flingAnim.snapTo(0f)
                    }
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (itemHeightPx > 0) {
            val roundedOffset = totalOffset.roundToInt()
            val halfSpan = halfVisibleCount + 0.5f
            for (i in -halfVisibleCount - 1..halfVisibleCount + 1) {
                key(i) {
                    val itemIndex = currentIndex + i + roundedOffset
                    if (itemIndex in 0..<itemCount) {
                        val distance = i.toFloat() - (totalOffset - roundedOffset)
                        val normalized = (abs(distance) / halfSpan).coerceIn(0f, 1f)
                        Text(
                            text = label(range.first + itemIndex),
                            color = lerp(selectedColor, unselectedColor, normalized),
                            style = titleStyle,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.graphicsLayer {
                                alpha = (1f - normalized) * (1f - normalized * 0.5f)
                                val scale = 1f - 0.2f * normalized
                                scaleX = scale
                                scaleY = scale
                                translationY = distance * itemHeightPx
                            },
                        )
                    }
                }
            }
        }
    }
}
