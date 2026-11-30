package com.re.music.feature.library

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.text.style.TextAlign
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
import top.yukonga.miuix.kmp.icon.extended.Delete
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

/**
 * 播放队列页 —— 行规格照 Melox `screen/playback/QueueSheet.kt` 源码：
 * 封面 48dp / 圆角 6dp / 封面到文字间距 4dp；行内边距 start 16 top 8 end 12 bottom 8（行高 64dp）；
 * 标题 `headline2` Medium，歌手 `footnote1` 弱色；当前这首用「按下态」底色常亮表示，
 * 不加序号、不加徽标、不加格式后缀。行尾是两颗 24dp 图标：移到当前之后 / 从队列移除。
 *
 * 拖拽排序沿用 lab35 的列表层长按拖动（浮卡 + 让位 + 边缘自动滚动 + 松手滑进槽位）。
 */
private val QueueArtworkSize = 48.dp
private val QueueArtworkCornerRadius = 6.dp
private val QueueRowVerticalPadding = 8.dp
private val QueueArtworkTextGap = 4.dp
private val QueueRowHeight = QueueArtworkSize + QueueRowVerticalPadding * 2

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

    // Melox 的「移到当前之后」：行尾那颗图标；当前行自己、以及已经在当前之后第一位的行不显示
    fun moveAfterCurrent(index: Int) {
        val target = when {
            index !in queue.indices -> return
            currentIndex !in queue.indices -> return
            index == currentIndex -> return
            index < currentIndex -> currentIndex
            else -> currentIndex + 1
        }
        if (target in queue.indices && target != index) onMove(index, target)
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
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Text(
                    text = "播放队列",
                    style = MiuixTheme.textStyles.headline2,
                    fontWeight = FontWeight.Medium,
                    color = colors.onBackground,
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

        // Melox 队列头下的「第几首 / 共几首」，居中、弱色
        Text(
            text = "${(currentIndex + 1).coerceAtLeast(0)} / ${queue.size}",
            style = MiuixTheme.textStyles.footnote1,
            color = colors.onBackgroundVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp),
        )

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
                            track = track,
                            active = active,
                            highlight = if (flashTrackId == track.id) flashAlpha.value else 0f,
                            showPlayNext = currentIndex >= 0 &&
                                index != currentIndex &&
                                index != currentIndex + 1,
                            moveDown = index < currentIndex,
                            modifier = Modifier
                                .fillMaxWidth()
                                .offset { IntOffset(0, shiftPx.roundToInt()) }
                                .clickable {
                                    if (android.os.SystemClock.elapsedRealtime() > clickLockUntil) onJump(index)
                                },
                            onRemove = {
                                if (android.os.SystemClock.elapsedRealtime() > clickLockUntil) onRemove(index)
                            },
                            onMoveAfterCurrent = {
                                if (android.os.SystemClock.elapsedRealtime() > clickLockUntil) {
                                    moveAfterCurrent(index)
                                }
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
                    track = queue[draggingIndex],
                    active = draggingIndex == currentIndex,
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
    track: Track,
    active: Boolean,
    highlight: Float = 0f,
    showPlayNext: Boolean = false,
    moveDown: Boolean = false,
    modifier: Modifier = Modifier,
    onRemove: (() -> Unit)? = null,
    onMoveAfterCurrent: (() -> Unit)? = null,
) {
    val colors = MiuixTheme.colorScheme
    Row(
        modifier
            // 当前这首：Melox 是「按下态」底色常亮；落位反馈再叠一层会淡回的主色
            .drawBehind {
                val base = if (active) 0.10f else 0f
                val alpha = (base + 0.16f * highlight).coerceAtMost(0.26f)
                if (alpha > 0f) {
                    drawRoundRect(
                        color = colors.primary.copy(alpha = alpha),
                        cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx()),
                    )
                }
            }
            .padding(
                start = 16.dp,
                top = QueueRowVerticalPadding,
                end = 12.dp,
                bottom = QueueRowVerticalPadding,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Melox QueueSheet：48dp 封面 + 6dp 圆角，封面到文字 4dp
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

        Spacer(Modifier.width(QueueArtworkTextGap))

        Column(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = track.title,
                style = MiuixTheme.textStyles.headline2,
                fontWeight = FontWeight.Medium,
                color = colors.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = track.artist.ifBlank { "未知艺术家" },
                style = MiuixTheme.textStyles.footnote1,
                color = colors.onBackgroundVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (showPlayNext && onMoveAfterCurrent != null) {
            IconButton(onClick = onMoveAfterCurrent) {
                Canvas(modifier = Modifier.size(24.dp)) {
                    val w = size.width
                    val h = size.height
                    val lineW = 2.dp.toPx()
                    // 目标：移到当前之后 —— 行在下方就向下贴线，在上方就向上贴线
                    val lineY = if (moveDown) h - lineW * 2 else lineW * 2
                    drawLine(
                        color = colors.onBackground,
                        start = androidx.compose.ui.geometry.Offset(w * 0.28f, lineY),
                        end = androidx.compose.ui.geometry.Offset(w * 0.72f, lineY),
                        strokeWidth = lineW,
                    )
                    val headY = if (moveDown) h - lineW * 3.5f else lineW * 3.5f
                    val tailY = if (moveDown) h * 0.30f else h * 0.70f
                    drawLine(
                        color = colors.onBackground,
                        start = androidx.compose.ui.geometry.Offset(w / 2f, tailY),
                        end = androidx.compose.ui.geometry.Offset(w / 2f, headY),
                        strokeWidth = lineW,
                    )
                    val dir = if (moveDown) 1f else -1f
                    drawLine(
                        color = colors.onBackground,
                        start = androidx.compose.ui.geometry.Offset(w / 2f, headY),
                        end = androidx.compose.ui.geometry.Offset(w * 0.35f, headY - 3.dp.toPx() * dir),
                        strokeWidth = lineW,
                    )
                    drawLine(
                        color = colors.onBackground,
                        start = androidx.compose.ui.geometry.Offset(w / 2f, headY),
                        end = androidx.compose.ui.geometry.Offset(w * 0.65f, headY - 3.dp.toPx() * dir),
                        strokeWidth = lineW,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
        }

        if (onRemove != null) {
            IconButton(onClick = onRemove) {
                Icon(
                    MiuixIcons.Delete,
                    contentDescription = "从队列移除",
                    tint = colors.onBackground,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
}





