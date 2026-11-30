package com.re.music.feature.library

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.data.Track
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.round
import com.re.music.ui.design.Insets
import com.re.music.ui.shell.rememberAlbumArt
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Back
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

/**
 * 播放队列页（lab31 对齐 Melox `screen/playback/QueueSheet.kt` 的行规格）：
 * 封面 48dp、圆角 6dp、行高 = 48 + 16dp；当前这首除了染 primary 还带一个「正在播放」小徽标。
 * 顶部多给一个「清空接下来」，只清当前之后的部分，当前这首和已播过的不动。
 */
private val QueueArtworkSize = 48.dp
private val QueueArtworkCornerRadius = 6.dp
private val QueueRowPadding = 8.dp

@Composable
fun QueuePage(
    queue: List<Track>,
    currentIndex: Int,
    onBack: () -> Unit,
    onJump: (Int) -> Unit,
    onRemove: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onClearUpcoming: () -> Unit = {},
    onMove: (Int, Int) -> Unit = { _, _ -> },
) {
    val colors = MiuixTheme.colorScheme
    val listState = rememberLazyListState()
    val upcomingCount = (queue.size - currentIndex - 1).coerceAtLeast(0)
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val rowPitchPx = with(density) { (QueueArtworkSize + QueueRowPadding * 2).toPx() }

    // lab32：拖拽排序状态。拖动中的行整体跟手偏移，越过半行就与相邻行换位
    var draggingId by remember { mutableStateOf<Long?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    var draggingStartIndex by remember { mutableIntStateOf(-1) }

    // 进队列页先滚到当前这首附近，免得一进来看到的是队列头部
    LaunchedEffect(currentIndex, queue.size) {
        if (currentIndex >= 0) listState.scrollToItem(currentIndex.coerceIn(0, (queue.size - 1).coerceAtLeast(0)))
    }

    Column(
        modifier
            .fillMaxSize()
            .background(colors.background),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(52.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(MiuixIcons.Back, contentDescription = "返回", modifier = Modifier.size(24.dp))
            }
            Column(Modifier.weight(1f)) {
                Text("播放队列", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = colors.onBackground)
                Text(
                    text = "${queue.size} 首 · 接下来 ${upcomingCount} 首",
                    fontSize = 11.5.sp,
                    color = colors.onBackgroundVariant,
                )
            }
            if (upcomingCount > 0) {
                Text(
                    text = "清空接下来",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(colors.primary.copy(alpha = 0.10f))
                        .clickable { onClearUpcoming() }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }

        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            itemsIndexed(queue, key = { _, t -> "queue-${t.id}" }) { index, track ->
                val active = index == currentIndex
                val isDragging = draggingId == track.id
                val liveIndex by rememberUpdatedState(index)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .zIndex(if (isDragging) 1f else 0f)
                        .offset { IntOffset(0, if (isDragging) dragOffset.roundToInt() else 0) }
                        // 长按后拖动换位：越过半行就与相邻行交换（Melox 用 reorderable 库，这里自己算）
                        .pointerInput(track.id) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    draggingId = track.id
                                    draggingStartIndex = liveIndex
                                    dragOffset = 0f
                                },
                                onDrag = { change, amount ->
                                    change.consume()
                                    dragOffset += amount.y
                                    // 以「起始下标 + 拖过了几行」算目标位，一次性搬到目标，
                                    // 不再像上一版那样每越过半行就换一次位——那样 liveIndex 滞后
                                    // 会连着调用 onMove 把队列搅乱（实测把「正在播放」从 01 挪到了 04）。
                                    val target = (draggingStartIndex + (dragOffset / rowPitchPx).roundToInt())
                                        .coerceIn(0, queue.lastIndex)
                                    if (target != liveIndex) onMove(liveIndex, target)
                                },
                                onDragCancel = {
                                    draggingId = null
                                    dragOffset = 0f
                                },
                                onDragEnd = {
                                    draggingId = null
                                    dragOffset = 0f
                                },
                            )
                        }
                        .clickable { if (!isDragging) onJump(index) }
                        .padding(horizontal = Insets.page)
                        .padding(vertical = QueueRowPadding),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "%02d".format(index + 1),
                        fontSize = 11.5.sp,
                        color = if (active) colors.primary else colors.onBackgroundVariant,
                        modifier = Modifier.width(26.dp),
                    )
                    // Melox QueueSheet 的封面：48dp / 6dp 圆角
                    val art = rememberAlbumArt(track.albumId, track.path, track.coverUrl, track.matchedCoverUrl)
                    Box(
                        Modifier
                            .size(QueueArtworkSize)
                            .clip(RoundedCornerShape(QueueArtworkCornerRadius))
                            .background(colors.primary.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (art != null) {
                            Image(
                                bitmap = art,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Text(
                                text = track.title.take(1),
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.primary,
                            )
                        }
                    }

                    Spacer(Modifier.width(12.dp))

                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (active) {
                                // 正在播放：三根小竖条 + 徽标
                                Row(
                                    modifier = Modifier.padding(end = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                    verticalAlignment = Alignment.Bottom,
                                ) {
                                    listOf(6.dp, 10.dp, 8.dp).forEach { barHeight ->
                                        Box(
                                            Modifier
                                                .width(2.dp)
                                                .height(barHeight)
                                                .clip(RoundedCornerShape(1.dp))
                                                .background(colors.primary),
                                        )
                                    }
                                }
                            }
                            Text(
                                text = track.title,
                                fontSize = 14.5.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (active) colors.primary else colors.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                        }
                        Text(
                            text = if (active) "正在播放 · ${track.artist}" else "${track.artist} · ${track.format}",
                            fontSize = 11.5.sp,
                            color = if (active) colors.primary.copy(alpha = 0.8f) else colors.onBackgroundVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "移除",
                        fontSize = 12.sp,
                        color = colors.onBackgroundVariant,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(colors.surface)
                            .clickable { onRemove(index) }
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}


