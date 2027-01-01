package com.re.music.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.data.online.Source
import com.re.music.data.online.SourceOrderModel
import com.re.music.data.online.StreamSourcePreferences
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Playlist
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.withFrameNanos
import com.re.music.ui.design.computeDragEdgeScrollVelocity
import com.re.music.ui.design.dragEdgeFrameDelta

/**
 * 跨源优先级排序弹层（v1.0.119）。
 *
 * 接入 v1.0.98 起已就绪的 [StreamSourcePreferences.setOrder]：拖动或点击上下移后立即写盘并更新内存，
 * 后续跨源智能换源与回退解析按新顺序执行，无需重启。
 */
@Composable
fun SourcePrioritySheet(
    show: Boolean,
    onDismiss: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    var order by remember { mutableStateOf(StreamSourcePreferences.currentOrder()) }
    var draggingSource by remember { mutableStateOf<Source?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var accumOffset by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(show) {
        if (show) {
            order = StreamSourcePreferences.currentOrder()
            draggingSource = null
            dragOffsetY = 0f
            accumOffset = 0f
        }
    }

    val density = LocalDensity.current
    val stepPx = with(density) { 68.dp.toPx() }
    val edgeZonePx = with(density) { 64.dp.toPx() }
    val maxEdgeSpeedPx = with(density) { 420.dp.toPx() }
    val listState = rememberLazyListState()
    var pointerViewportY by remember { mutableFloatStateOf(0f) }

    // 手指位移与自动滚动位移共用同一入口：自动滚动多少就把多少折算进剩余偏移，
    // 抵消被拖行槽位随列表滚动产生的位移，让拖动行在屏幕上始终钉在手指下方不跳变
    fun applySourceDragDelta(deltaY: Float) {
        val active = draggingSource ?: return
        accumOffset += deltaY
        val curIdx = order.indexOf(active)
        if (curIdx >= 0) {
            val slotDelta = (accumOffset / stepPx).roundToInt()
            if (slotDelta != 0) {
                val nextOrder = SourceOrderModel.moveBySlotDelta(order, curIdx, slotDelta)
                if (nextOrder != order) {
                    val movedDelta = nextOrder.indexOf(active) - curIdx
                    order = nextOrder
                    StreamSourcePreferences.setOrder(order)
                    accumOffset -= movedDelta * stepPx
                }
            }
        }
        dragOffsetY = accumOffset
    }

    // 长按拖拽靠近列表上下边缘时自动滚动，手指离开边缘热区或松手即停
    LaunchedEffect(draggingSource) {
        var lastFrameNs: Long? = null
        while (draggingSource != null) {
            val frameNs = withFrameNanos { it }
            val dtNs = lastFrameNs?.let { frameNs - it } ?: 0L
            lastFrameNs = frameNs
            val info = listState.layoutInfo
            val speed = computeDragEdgeScrollVelocity(
                pointerYInViewport = pointerViewportY,
                viewportStartPx = info.viewportStartOffset.toFloat(),
                viewportEndPx = info.viewportEndOffset.toFloat(),
                edgeZonePx = edgeZonePx,
                maxSpeedPxPerSec = maxEdgeSpeedPx,
            )
            val step = dragEdgeFrameDelta(speed, dtNs)
            if (step != 0f) {
                val consumed = listState.dispatchRawDelta(step)
                if (consumed != 0f) applySourceDragDelta(consumed)
            }
        }
    }

    OverlayBottomSheet(
        show = show,
        title = "跨源优先级",
        enableWindowDim = true,
        onDismissRequest = onDismiss,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(top = 2.dp, bottom = 24.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "换源时按以下顺序优先尝试其它平台，第 1 位最先试。",
                    fontSize = 12.sp,
                    color = colors.onBackgroundVariant,
                    modifier = Modifier.weight(1f),
                )
            }
            Text(
                text = "长按列表行拖动换位，或点右侧「上移 / 下移」微调；每次调整立即生效。",
                fontSize = 12.sp,
                color = colors.onBackgroundVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
            )

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.defaultColors(
                    color = colors.surfaceContainerHigh.copy(alpha = 0.55f),
                ),
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp)
                        .padding(vertical = 4.dp),
                    userScrollEnabled = draggingSource == null,
                ) {
                    itemsIndexed(items = order, key = { _, src -> src.name }) { index, src ->
                        val isDragging = draggingSource == src
                        SourcePriorityRow(
                            index = index,
                            source = src,
                            isFirst = index == 0,
                            isLast = index == order.lastIndex,
                            dragging = isDragging,
                            dragOffsetY = if (isDragging) dragOffsetY else 0f,
                            onMoveUp = {
                                order = SourceOrderModel.move(order, index, index - 1)
                                StreamSourcePreferences.setOrder(order)
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            },
                            onMoveDown = {
                                order = SourceOrderModel.move(order, index, index + 1)
                                StreamSourcePreferences.setOrder(order)
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem()
                                .pointerInput(src.name, stepPx) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = { localOffset ->
                                            draggingSource = src
                                            accumOffset = 0f
                                            dragOffsetY = 0f
                                            pointerViewportY = (listState.layoutInfo.visibleItemsInfo
                                                .firstOrNull { it.key == src.name }?.offset ?: 0).toFloat() + localOffset.y
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            pointerViewportY += dragAmount.y
                                            applySourceDragDelta(dragAmount.y)
                                        },
                                        onDragEnd = {
                                            draggingSource = null
                                            dragOffsetY = 0f
                                            accumOffset = 0f
                                            pointerViewportY = 0f
                                        },
                                        onDragCancel = {
                                            draggingSource = null
                                            dragOffsetY = 0f
                                            accumOffset = 0f
                                            pointerViewportY = 0f
                                        },
                                    )
                                },
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(
                    text = "恢复默认顺序",
                    onClick = {
                        order = StreamSourcePreferences.DEFAULT_ORDER
                        StreamSourcePreferences.setOrder(order)
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    },
                )
                Spacer(Modifier.width(8.dp))
                TextButton(
                    text = "完成",
                    onClick = onDismiss,
                )
            }
        }
    }
}

@Composable
private fun SourcePriorityRow(
    index: Int,
    source: Source,
    isFirst: Boolean,
    isLast: Boolean,
    dragging: Boolean,
    dragOffsetY: Float,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = modifier
            .height(64.dp)
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (dragging) colors.primary.copy(alpha = 0.14f) else colors.surfaceContainer.copy(alpha = 0.45f),
            )
            .graphicsLayer {
                translationY = dragOffsetY
                alpha = if (dragging) 0.96f else 1f
            }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(if (index == 0) colors.primary else colors.primary.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = (index + 1).toString(),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = if (index == 0) colors.onPrimary else colors.primary,
            )
        }
        Spacer(Modifier.width(12.dp))
        Icon(
            painter = rememberSymbolPainter(MiuixIcons.Symbol.Playlist),
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = colors.onBackgroundVariant,
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = source.label,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = colors.onBackground,
            )
            Text(
                text = if (index == 0) "第一顺位" else "第 ${index + 1} 顺位",
                fontSize = 11.sp,
                color = colors.onBackgroundVariant,
            )
        }
        TextButton(
            text = "上移",
            onClick = onMoveUp,
            enabled = !isFirst,
            minHeight = 32.dp,
            minWidth = 0.dp,
            insideMargin = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 4.dp),
        )
        TextButton(
            text = "下移",
            onClick = onMoveDown,
            enabled = !isLast,
            minHeight = 32.dp,
            minWidth = 0.dp,
            insideMargin = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}
