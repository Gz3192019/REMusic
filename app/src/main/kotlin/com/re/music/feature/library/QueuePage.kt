package com.re.music.feature.library

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import top.yukonga.miuix.kmp.icon.extended.Clear
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.data.Track
import com.re.music.ui.design.Insets
import com.re.music.ui.shell.rememberAlbumArt
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Back
import top.yukonga.miuix.kmp.icon.extended.Delete
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

/**
 * 播放队列 —— 整体照 Melox `screen/playback/QueueSheet.kt` 的源码做：
 *
 * - 行：48dp 封面（6dp 圆角）+ 4dp + 标题/歌手两行；内边距 16/8/12/8，行高 64dp；
 * - 当前这首与正在被拖的那首都是「按下态」底色（Melox 的 `holdDownState`）；
 * - 行尾两颗 24dp 图标：移到当前之后（按 `queueShowsPlayNextAction` 条件出现）、从队列移除；
 * - 拖动是**本地草稿列表实时换位**（Melox 用 reorderable），没有浮卡、没有阴影、没有落点色带：
 *   换位动画交给 `Modifier.animateItem()` 的 spring，位置由列表自己消化；
 * - 松手才把 (起始下标, 结束下标) 交给播放器提交，和 Melox 的 `finishDraggedItem` 一致。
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
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val edgeZonePx = with(density) { QueueAutoScrollEdge.toPx() }
    val autoScrollStepPx = with(density) { QueueAutoScrollStep.toPx() }

    // 本地草稿：拖动时就地换位，松手才提交通知播放器
    var draft by remember { mutableStateOf(queue) }
    var dragId by remember { mutableStateOf<Long?>(null) }
    var dragStartIndex by remember { mutableIntStateOf(-1) }
    var dragY by remember { mutableFloatStateOf(0f) }
    var scrollDir by remember { mutableFloatStateOf(0f) }

    // 播放器侧队列变化（播放/移除/清空）时同步草稿；拖动中不打断
    LaunchedEffect(queue, dragId) {
        if (dragId == null) draft = queue
    }

    fun indexAt(y: Float): Int {
        val info = listState.layoutInfo.visibleItemsInfo
        if (info.isEmpty()) return -1
        val hit = info.firstOrNull { y >= it.offset && y < it.offset + it.size }
        if (hit != null) return hit.index
        return if (y < info.first().offset) info.first().index else info.last().index
    }

    // 手指位置换算成目标格，和草稿里的当前位置不同就立刻换位（Melox 的 onMove 分支）
    fun reorderToPointer() {
        val id = dragId ?: return
        val from = draft.indexOfFirst { it.id == id }
        val to = indexAt(dragY)
        if (from < 0 || to < 0 || to >= draft.size || to == from) return
        draft = draft.toMutableList().apply { add(to, removeAt(from)) }
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    // 边缘自动滚动：拖动中每帧推一点，推完重算目标格
    LaunchedEffect(dragId) {
        while (dragId != null) {
            val dir = scrollDir
            if (dir != 0f) {
                if (listState.dispatchRawDelta(dir * autoScrollStepPx) != 0f) reorderToPointer()
            }
            withFrameNanos { }
        }
    }

    // Melox：打开队列就滚到当前这首（顶部留 16dp）
    LaunchedEffect(Unit) {
        val size = draft.size
        if (currentIndex in 0 until size) {
            listState.scrollToItem(currentIndex, -with(density) { 16.dp.roundToPx() })
        }
    }

    // 进来时从底部升起（Melox 的队列是弹层，不是整页）
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val rise by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(280, easing = FastOutSlowInEasing),
        label = "queueRise",
    )

    // 压暗背景 + 从底部升起的圆角面板
    Box(
        modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.34f * rise))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { onBack() },
    ) {
    Column(
        Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .fillMaxSize(0.9f)
            .graphicsLayer { translationY = (1f - rise) * 420.dp.toPx() }
            .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
            .background(colors.background)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {},
    ) {
        // —— 头部（照截图）：左关闭 X / 中 标题 + 第几首·共几首 / 右 定位当前、清空
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 8.dp, top = 10.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = MiuixIcons.Clear,
                    contentDescription = "关闭",
                    tint = colors.onBackground,
                    modifier = Modifier.size(22.dp),
                )
            }
            Column(
                Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "播放队列",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.onBackground,
                )
                Text(
                    text = "${(currentIndex + 1).coerceAtLeast(0)} / ${draft.size}",
                    style = MiuixTheme.textStyles.footnote1,
                    color = colors.onBackgroundVariant,
                )
            }
            IconButton(onClick = {
                if (currentIndex in draft.indices) {
                    scope.launch {
                        listState.animateScrollToItem(
                            currentIndex,
                            -with(density) { 16.dp.roundToPx() },
                        )
                    }
                }
            }) {
                // 定位到正在播放：十字准星（Melox 用 drawable，这里等价的 Canvas 画）
                Canvas(Modifier.size(22.dp)) {
                    val r = size.minDimension / 2
                    val stroke = 1.6.dp.toPx()
                    val c = androidx.compose.ui.geometry.Offset(size.width / 2, size.height / 2)
                    drawCircle(
                        color = colors.onBackground,
                        radius = r * 0.62f,
                        center = c,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(stroke),
                    )
                    drawCircle(color = colors.onBackground, radius = r * 0.16f, center = c)
                    drawLine(colors.onBackground, c.copy(y = 0f), c.copy(y = r * 0.30f), stroke)
                    drawLine(
                        colors.onBackground,
                        c.copy(y = size.height - r * 0.30f),
                        c.copy(y = size.height),
                        stroke,
                    )
                    drawLine(colors.onBackground, c.copy(x = 0f), c.copy(x = r * 0.30f), stroke)
                    drawLine(
                        colors.onBackground,
                        c.copy(x = size.width - r * 0.30f),
                        c.copy(x = size.width),
                        stroke,
                    )
                }
            }
            IconButton(onClick = onClearUpcoming) {
                Icon(
                    imageVector = MiuixIcons.Delete,
                    contentDescription = "清空接下来",
                    tint = colors.onBackground,
                    modifier = Modifier.size(22.dp),
                )
            }
        }

        if (draft.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "队列是空的",
                    style = MiuixTheme.textStyles.footnote1,
                    color = colors.onBackgroundVariant,
                )
            }
        } else {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp),
                modifier = Modifier.fillMaxSize(),
                userScrollEnabled = dragId == null,
            ) {
                itemsIndexed(draft, key = { _, t -> "queue-${t.id}" }) { index, track ->
                    val isDragging = track.id == dragId
                    val active = index == currentIndex
                    // Melox：这行能不能「移到当前之后」
                    val showPlayNext = currentIndex >= 0 &&
                        index != currentIndex &&
                        index != currentIndex + 1
                    QueueRow(
                        track = track,
                        active = active,
                        dragging = isDragging,
                        showPlayNext = showPlayNext,
                        moveDown = index < currentIndex,
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem()
                            .clickable { onJump(index) }
                            .pointerInput(track.id) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = { offset ->
                                        val info = listState.layoutInfo.visibleItemsInfo
                                            .firstOrNull { it.index == index }
                                        dragY = (info?.offset ?: 0) + offset.y
                                        dragId = track.id
                                        dragStartIndex = index
                                        scrollDir = 0f
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        // dragY 是「手指在列表视口里的纵坐标」：起拖时按行首偏移 + 落点算，
                                        // 之后只叠加手指位移，列表自己滚动时目标格会跟着变
                                        dragY += dragAmount.y
                                        val viewportH = listState.layoutInfo.viewportSize.height.toFloat()
                                        scrollDir = when {
                                            dragY < edgeZonePx -> -1f
                                            dragY > viewportH - edgeZonePx -> 1f
                                            else -> 0f
                                        }
                                        reorderToPointer()
                                    },
                                    onDragCancel = {
                                        draft = queue
                                        dragId = null
                                        dragStartIndex = -1
                                        scrollDir = 0f
                                    },
                                    onDragEnd = {
                                        val end = draft.indexOfFirst { it.id == track.id }
                                        if (dragStartIndex >= 0 && end >= 0 && end != dragStartIndex) {
                                            onMove(dragStartIndex, end)
                                            haptic.performHapticFeedback(HapticFeedbackType.GestureEnd)
                                        }
                                        dragId = null
                                        dragStartIndex = -1
                                        scrollDir = 0f
                                    },
                                )
                            },
                        onRemove = { onRemove(index) },
                        onMoveAfterCurrent = { moveAfterCurrent(draft, index, currentIndex, onMove) },
                    )
                }
            }
        }
    }
}

    }
/** Melox `queueMoveTargetAfterCurrent`：把这一首挪到当前这首的后面一格。 */
private fun moveAfterCurrent(
    list: List<Track>,
    itemIndex: Int,
    currentIndex: Int,
    onMove: (Int, Int) -> Unit,
) {
    if (itemIndex !in list.indices || currentIndex !in list.indices) return
    if (itemIndex == currentIndex) return
    val target = if (itemIndex < currentIndex) currentIndex else currentIndex + 1
    if (target in list.indices && target != itemIndex) onMove(itemIndex, target)
}

@Composable
private fun QueueRow(
    track: Track,
    active: Boolean,
    dragging: Boolean,
    showPlayNext: Boolean,
    moveDown: Boolean,
    modifier: Modifier = Modifier,
    onRemove: (() -> Unit)? = null,
    onMoveAfterCurrent: (() -> Unit)? = null,
) {
    val colors = MiuixTheme.colorScheme
    Row(
        modifier
            // Melox holdDownState：当前这首 / 正在拖的这首，整行按下态底色常亮
            .drawBehind {
                if (active || dragging) {
                    drawRoundRect(
                        color = colors.primary.copy(alpha = 0.10f),
                        cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx()),
                    )
                }
            }
            .height(QueueRowHeight)
            .padding(
                start = 16.dp,
                top = QueueRowVerticalPadding,
                end = 12.dp,
                bottom = QueueRowVerticalPadding,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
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
                fontSize = 16.sp,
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
                        start = Offset(w * 0.28f, lineY),
                        end = Offset(w * 0.72f, lineY),
                        strokeWidth = lineW,
                    )
                    val headY = if (moveDown) h - lineW * 3.5f else lineW * 3.5f
                    val tailY = if (moveDown) h * 0.30f else h * 0.70f
                    drawLine(
                        color = colors.onBackground,
                        start = Offset(w / 2f, tailY),
                        end = Offset(w / 2f, headY),
                        strokeWidth = lineW,
                    )
                    val dir = if (moveDown) 1f else -1f
                    drawLine(
                        color = colors.onBackground,
                        start = Offset(w / 2f, headY),
                        end = Offset(w * 0.35f, headY - 3.dp.toPx() * dir),
                        strokeWidth = lineW,
                    )
                    drawLine(
                        color = colors.onBackground,
                        start = Offset(w / 2f, headY),
                        end = Offset(w * 0.65f, headY - 3.dp.toPx() * dir),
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
