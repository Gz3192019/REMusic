package com.re.music.feature.player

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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.data.Track
import com.re.music.data.track.CoverOverrideStore
import com.re.music.ui.shell.rememberAlbumArt
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Clear
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.RemoveCircle
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.ui.semantics.Role
import com.re.music.ui.design.computeDragEdgeScrollVelocity
import com.re.music.ui.design.dragEdgeFrameDelta

/**
 * 播放队列 —— 照 Melox `screen/playback/QueueSheet.kt`：
 *
 * - 形态是**贴底抽屉**（Miuix 的 `OverlayBottomSheet`，Melox 用的是同一套布局的玻璃版），
 *   不是二级页：背后当前界面压暗、面板从底部升起、保留拖拽指示条，点背景/下拉/返回都能关；
 * - 头部：左关闭 X、中「播放队列」、右「定位当前曲」+「清空」；
 *   第二行居中显示「第几首 / 共几首」（Melox 的 headerBottomContent）；
 * - 行：48dp 封面（6dp 圆角）+ 4dp + 标题/歌手两行；内边距 16/8/12/8，行高 64dp；
 * - 当前这首与正在被拖的那首都铺「按下态」底色；
 * - 行尾两颗 24dp 图标：移到当前之后（按 Melox 的 queueShowsPlayNextAction 条件出现）、减号移除；
 * - 点行切歌并关闭队列（Melox 的 onClick = onJumpTo + onDismiss）；
 * - 拖动是本地草稿列表实时换位，松手才把 (起始, 结束) 交给播放器。
 */
private val QueueArtworkSize = 48.dp
private val QueueArtworkCornerRadius = 6.dp
private val QueueRowVerticalPadding = 8.dp
private val QueueArtworkTextGap = 4.dp
private val QueueRowHeight = QueueArtworkSize + QueueRowVerticalPadding * 2

// 靠近上下边缘多近开始自动滚动，以及贴边时的最大速度（按真实帧间隔换算，高低刷屏同速）
private val QueueAutoScrollEdge = 76.dp
private val QueueAutoScrollMaxSpeed = 420.dp

@Composable
fun QueuePage(
    show: Boolean,
    queue: List<Track>,
    currentIndex: Int,
    onDismiss: () -> Unit,
    onJump: (Int) -> Unit,
    onRemove: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onClearUpcoming: () -> Unit = {},
    onMove: (Int, Int) -> Unit = { _, _ -> },
) {
    val colors = MiuixTheme.colorScheme
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val edgeZonePx = with(density) { QueueAutoScrollEdge.toPx() }
    val maxEdgeSpeedPx = with(density) { QueueAutoScrollMaxSpeed.toPx() }

    // 本地草稿：拖动时就地换位，松手才提交通知播放器
    var draft by remember { mutableStateOf(queue) }
    var dragId by remember { mutableStateOf<Long?>(null) }
    var dragStartIndex by remember { mutableIntStateOf(-1) }
    var dragY by remember { mutableFloatStateOf(0f) }

    // 播放器侧队列变化（播放/移除/清空）时同步草稿；拖动中不打断
    LaunchedEffect(queue, dragId) {
        if (dragId == null) draft = queue
    }

    // Melox：弹出队列就滚到当前这首（顶部留 16dp）
    LaunchedEffect(show) {
        if (show) {
            draft = queue
            withFrameNanos { }
            if (currentIndex in draft.indices) {
                listState.scrollToItem(currentIndex, -with(density) { 16.dp.roundToPx() })
            }
        }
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

    // 边缘自动滚动：按手指深入上下边缘热区比例平滑变速，用真实帧间隔换算（60/120Hz 同速）；
    // 列表滚多少就按新视口重算目标格（手指不动时下方可见行持续变化）
    LaunchedEffect(dragId) {
        var lastFrameNs: Long? = null
        while (dragId != null) {
            val frameNs = withFrameNanos { it }
            val dtNs = lastFrameNs?.let { frameNs - it } ?: 0L
            lastFrameNs = frameNs
            val info = listState.layoutInfo
            val speed = computeDragEdgeScrollVelocity(
                pointerYInViewport = dragY,
                viewportStartPx = info.viewportStartOffset.toFloat(),
                viewportEndPx = info.viewportEndOffset.toFloat(),
                edgeZonePx = edgeZonePx,
                maxSpeedPxPerSec = maxEdgeSpeedPx,
            )
            val step = dragEdgeFrameDelta(speed, dtNs)
            if (step != 0f && listState.dispatchRawDelta(step) != 0f) {
                reorderToPointer()
            }
        }
    }

    OverlayBottomSheet(
        show = show,
        title = "播放队列",
        modifier = modifier,
        insideMargin = DpSize(0.dp, 0.dp),
        enableWindowDim = true,
        onDismissRequest = onDismiss,
        startAction = {
            IconButton(onClick = onDismiss, modifier = Modifier.padding(start = 12.dp)) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Clear),
                    contentDescription = "关闭",
                    tint = colors.onBackground,
                    modifier = Modifier.size(24.dp),
                )
            }
        },
        endAction = {
            Row(
                modifier = Modifier.padding(end = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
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
                    Canvas(Modifier.size(24.dp)) {
                        val r = size.minDimension / 2
                        val stroke = 1.6.dp.toPx()
                        val c = Offset(size.width / 2, size.height / 2)
                        drawCircle(
                            color = colors.onBackground,
                            radius = r * 0.62f,
                            center = c,
                            style = Stroke(stroke),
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
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Delete),
                        contentDescription = "清空接下来",
                        tint = colors.onBackground,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        },
    ) {
        Column(Modifier.fillMaxWidth().fillMaxHeight()) {
            // 第二行：第几首 / 共几首（Melox 的 headerBottomContent）
            Text(
                text = "${(currentIndex + 1).coerceAtLeast(0)} / ${draft.size}",
                style = MiuixTheme.textStyles.footnote1,
                color = colors.onBackgroundVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp, bottom = 8.dp),
            )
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
                    contentPadding = PaddingValues(bottom = 24.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()),
                    modifier = Modifier.fillMaxWidth().weight(1f),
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
                                .clickable(role = Role.Button) {
                                    onJump(index)
                                    onDismiss()
                                }
                                .pointerInput(track.id) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = { offset ->
                                            // 动态查当前下标，不用 pointerInput(track.id) 闭包里可能过期的组合参数 index
                                            val curIdx = draft.indexOfFirst { it.id == track.id }
                                            if (curIdx >= 0) {
                                                val info = listState.layoutInfo.visibleItemsInfo
                                                    .firstOrNull { it.index == curIdx }
                                                dragY = (info?.offset ?: 0) + offset.y
                                                dragId = track.id
                                                dragStartIndex = curIdx
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            }
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            // dragY 是「手指在列表视口里的纵坐标」：起拖时按行首偏移 + 落点算，
                                            // 之后只叠加手指位移，列表自动滚动时目标格随视口变化重算
                                            dragY += dragAmount.y
                                            reorderToPointer()
                                        },
                                        onDragCancel = {
                                            draft = queue
                                            dragId = null
                                            dragStartIndex = -1
                                        },
                                        onDragEnd = {
                                            val end = draft.indexOfFirst { it.id == track.id }
                                            if (dragStartIndex >= 0 && end >= 0 && end != dragStartIndex) {
                                                onMove(dragStartIndex, end)
                                                haptic.performHapticFeedback(HapticFeedbackType.GestureEnd)
                                            }
                                            dragId = null
                                            dragStartIndex = -1
                                        },
                                    )
                                },
                            onRemove = { onRemove(index) },
                            onMoveAfterCurrent = {
                                moveAfterCurrent(draft, index, currentIndex, onMove)
                            },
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
                    drawRect(color = colors.onBackground.copy(alpha = 0.08f))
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
        val art = rememberAlbumArt(track.albumId, track.path, track.coverUrl, track.matchedCoverUrl, overrideCover = CoverOverrideStore.overrideOf(track))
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
                // 减号圆圈（Melox GlassIcons.Remove，对应 Miuix RemoveCircle）：上游原 Remove1 实为导出图，rc08 已正名 Export，此处用真正的减号圆圈
                Icon(rememberSymbolPainter(MiuixIcons.Symbol.RemoveCircle),
                    contentDescription = "从队列移除",
                    tint = colors.onBackground,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
}

