package com.re.music.feature.library

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.re.music.data.Track
import com.re.music.ui.design.Insets
import com.re.music.ui.shell.rememberAlbumArt
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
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
 *
 * lab33 拖拽排序：
 * - 长按后在**列表层**接管手势（不再挂在每一行上）——被拖那一行即使滚出屏幕也不会把拖动打断；
 * - 拖动期间队列本身不动，只有被拖的那张卡浮在手指下面，其余行动画让出一格，
 *   目标槽位再垫一层浅色带 + 上下主色细线，一眼能看出会插到哪两首之间；
 * - 只有把卡片拖到上下边缘带（76dp）时列表才自动滚动，中间拖动时列表不动；
 * - 松手才真正 `onMove(from, to)`。
 */
private val QueueArtworkSize = 48.dp
private val QueueArtworkCornerRadius = 6.dp
private val QueueRowPadding = 8.dp
private val QueueRowHeight = QueueArtworkSize + QueueRowPadding * 2

// 靠近上下边缘多近开始自动滚动，以及每帧滚多少
private val QueueAutoScrollEdge = 76.dp
private val QueueAutoScrollStep = 3.dp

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
    val rowPitchPx = with(density) { QueueRowHeight.toPx() }
    val edgeZonePx = with(density) { QueueAutoScrollEdge.toPx() }
    val autoScrollStepPx = with(density) { QueueAutoScrollStep.toPx() }

    // 拖动状态：拖动中的下标 / 目标下标 / 手指在视口里的 y（px）
    var draggingIndex by remember { mutableIntStateOf(-1) }
    var dragTargetIndex by remember { mutableIntStateOf(-1) }
    var dragPointerY by remember { mutableFloatStateOf(0f) }
    var dragEdgeDir by remember { mutableFloatStateOf(0f) }
    // 拖动刚结束那一小会儿屏蔽行点击，免得松手被当成「点这首播放」
    var clickLockUntil by remember { mutableLongStateOf(0L) }
    // 落位反馈：搬完的那首整行染一层主色，再从 1 淡回 0
    var settling by remember { mutableStateOf(false) }
    var settleFromY by remember { mutableFloatStateOf(0f) }
    var settleToY by remember { mutableFloatStateOf(0f) }
    val settle = remember { Animatable(0f) }
    var flashTrackId by remember { mutableStateOf<Long?>(null) }
    val flashAlpha = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()

    // 手指高度落在哪一行：直接和 listState 的可见项区间比
    fun indexAt(y: Float): Int {
        val info = listState.layoutInfo.visibleItemsInfo
        if (info.isEmpty()) return -1
        val hit = info.firstOrNull { y >= it.offset && y < it.offset + it.size }
        if (hit != null) return hit.index
        return if (y < info.first().offset) info.first().index else info.last().index
    }

    fun updateTarget() {
        val next = indexAt(dragPointerY)
        if (next >= 0 && next != dragTargetIndex) {
            if (dragTargetIndex >= 0) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            dragTargetIndex = next
        }
    }

    // 落位后那一行点亮一次，再淡回正常
    fun flashMoved(id: Long) {
        flashTrackId = id
        scope.launch {
            flashAlpha.snapTo(1f)
            flashAlpha.animateTo(
                targetValue = 0f,
                animationSpec = tween(820, easing = LinearOutSlowInEasing),
            )
            flashTrackId = null
        }
    }

    // 松手：先让卡片自己滑进目标槽位，落定才真换位 —— 直接换位会让整列表跳一下
    fun commitDrag(from: Int, to: Int) {
        if (from < 0 || to < 0 || from == to || from >= queue.size || to >= queue.size) {
            draggingIndex = -1
            dragTargetIndex = -1
            return
        }
        clickLockUntil = android.os.SystemClock.elapsedRealtime() + 350L
        val movedId = queue[from].id
        val slotTop = listState.layoutInfo.visibleItemsInfo
            .firstOrNull { it.index == to }?.offset
        if (slotTop == null) {
            onMove(from, to)
            draggingIndex = -1
            dragTargetIndex = -1
            flashMoved(movedId)
            return
        }
        settleFromY = dragPointerY
        settleToY = slotTop + rowPitchPx / 2f
        settling = true
        scope.launch {
            try {
                settle.snapTo(0f)
                settle.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(190, easing = FastOutSlowInEasing),
                )
            } finally {
                onMove(from, to)
                draggingIndex = -1
                dragTargetIndex = -1
                settling = false
                settle.snapTo(0f)
            }
            flashMoved(movedId)
        }
    }

    // 边缘自动滚动：每帧推一点，目标位跟着重算
    LaunchedEffect(draggingIndex) {
        while (draggingIndex >= 0) {
            val dir = dragEdgeDir
            if (dir != 0f) {
                if (listState.dispatchRawDelta(dir * autoScrollStepPx) != 0f) updateTarget()
            }
            withFrameNanos { }
        }
    }

    // 进队列页先滚到当前这首附近，免得一进来看到的是队列头部（只在进页面时对齐一次）
    LaunchedEffect(Unit) {
        if (currentIndex >= 0) {
            listState.scrollToItem(currentIndex.coerceIn(0, (queue.size - 1).coerceAtLeast(0)))
        }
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

        Box(Modifier.fillMaxSize()) {
            // 目标槽位：拖动时垫一条浅色带 + 上下两条主色细线
            if (draggingIndex >= 0 && dragTargetIndex != draggingIndex) {
                val slotTop = listState.layoutInfo.visibleItemsInfo
                    .firstOrNull { it.index == dragTargetIndex }?.offset
                if (slotTop != null) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(QueueRowHeight)
                            .offset { IntOffset(0, slotTop) }
                            .drawBehind {
                                drawRect(colors.primary.copy(alpha = 0.05f))
                                val w = 2.dp.toPx()
                                drawRect(
                                    color = colors.primary.copy(alpha = 0.45f),
                                    size = Size(size.width, w),
                                )
                                drawRect(
                                    color = colors.primary.copy(alpha = 0.45f),
                                    topLeft = Offset(0f, size.height - w),
                                    size = Size(size.width, w),
                                )
                            },
                    )
                }
            }

            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        // 长按拖动：手势挂在列表本身，被拖那行滚出屏幕也不会把拖动打断
                        detectDragGesturesAfterLongPress(
                            onDragStart = { offset ->
                                val startIndex = indexAt(offset.y)
                                if (startIndex >= 0) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    draggingIndex = startIndex
                                    dragTargetIndex = startIndex
                                    dragPointerY = offset.y
                                    dragEdgeDir = 0f
                                }
                            },
                            onDrag = { change, _ ->
                                if (draggingIndex < 0) return@detectDragGesturesAfterLongPress
                                change.consume()
                                dragPointerY = change.position.y
                                updateTarget()
                                val viewportH = listState.layoutInfo.viewportSize.height.toFloat()
                                dragEdgeDir = when {
                                    dragPointerY < edgeZonePx -> -1f
                                    dragPointerY > viewportH - edgeZonePx -> 1f
                                    else -> 0f
                                }
                            },
                            onDragCancel = {
                                draggingIndex = -1
                                dragTargetIndex = -1
                                dragEdgeDir = 0f
                            },
                            onDragEnd = {
                                val from = draggingIndex
                                val to = dragTargetIndex
                                dragEdgeDir = 0f
                                commitDrag(from, to)
                            },
                        )
                    },
            ) {
                itemsIndexed(queue, key = { _, t -> "queue-${t.id}" }) { index, track ->
                    val active = index == currentIndex
                    val from = draggingIndex
                    val target = dragTargetIndex
                    val isDragged = index == from

                    // 被跨过的行让出一格：往下拖 -> 中间的行往上让；往上拖 -> 往下让
                    val shiftTargetPx = when {
                        from < 0 || isDragged -> 0f
                        target > from && index > from && index <= target -> -rowPitchPx
                        target < from && index >= target && index < from -> rowPitchPx
                        else -> 0f
                    }
                    val shiftPx by animateFloatAsState(
                        targetValue = shiftTargetPx,
                        animationSpec = if (from < 0) {
                            tween(0)
                        } else {
                            spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)
                        },
                        label = "queueRowShift",
                    )

                    if (isDragged) {
                        // 原槽位留空，卡片由下面的浮层画在手指处
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(QueueRowHeight),
                        )
                    } else {
                        QueueRowContent(
                            index = index,
                            track = track,
                            active = active,
                            highlight = if (flashTrackId == track.id) flashAlpha.value else 0f,
                            modifier = Modifier
                                .fillMaxWidth()
                                .offset { IntOffset(0, shiftPx.roundToInt()) }
                                .clickable {
                                    if (android.os.SystemClock.elapsedRealtime() > clickLockUntil) onJump(index)
                                },
                            onRemove = {
                                if (android.os.SystemClock.elapsedRealtime() > clickLockUntil) onRemove(index)
                            },
                        )
                    }
                }
            }

            // 被拖的那张卡：浮在手指下面，拿起时从 0.94 放大到 1
            if (draggingIndex >= 0 && draggingIndex < queue.size) {
                val appear = remember { Animatable(0f) }
                LaunchedEffect(Unit) {
                    appear.animateTo(
                        targetValue = 1f,
                        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
                    )
                }
                QueueRowContent(
                    index = draggingIndex,
                    track = queue[draggingIndex],
                    active = draggingIndex == currentIndex,
                    // 卡片上的序号跟着「将要落进的那一格」走，不会还挂着拖动前的编号
                    displayIndex = if (dragTargetIndex >= 0) dragTargetIndex else draggingIndex,
                    modifier = Modifier
                        .fillMaxWidth()
                        .offset {
                            // 松手后卡片自己滑进目标槽位，落定才换位
                            val y = if (settling) {
                                settleFromY + (settleToY - settleFromY) * settle.value
                            } else {
                                dragPointerY
                            }
                            IntOffset(0, (y - rowPitchPx / 2f).roundToInt())
                        }
                        .graphicsLayer {
                            val t = appear.value
                            val shrink = 1f - 0.05f * settle.value
                            scaleX = (0.92f + 0.08f * t) * shrink
                            scaleY = scaleX
                            alpha = t
                        }
                        .padding(horizontal = 6.dp)
                        .shadow(12.dp, RoundedCornerShape(14.dp))
                        .background(colors.surface, RoundedCornerShape(14.dp)),
                )
            }
        }
    }
}

@Composable
private fun QueueRowContent(
    index: Int,
    track: Track,
    active: Boolean,
    highlight: Float = 0f,
    displayIndex: Int = index,
    modifier: Modifier = Modifier,
    onRemove: (() -> Unit)? = null,
) {
    val colors = MiuixTheme.colorScheme
    Row(
        modifier
            // 落位反馈：整行先染一层主色，再随 highlight 淡回透明
            .drawBehind {
                if (highlight > 0f) {
                    drawRoundRect(
                        color = colors.primary.copy(alpha = 0.16f * highlight),
                        cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx()),
                    )
                }
            }
            .padding(horizontal = Insets.page)
            .padding(vertical = QueueRowPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "%02d".format(displayIndex + 1),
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
                .then(if (onRemove != null) Modifier.clickable { onRemove() } else Modifier)
                .padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}





