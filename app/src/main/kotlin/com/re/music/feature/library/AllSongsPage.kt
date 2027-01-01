package com.re.music.feature.library

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.data.Track
import com.re.music.data.library.normalizeAlbums
import com.re.music.data.stat.ListeningStatsStore
import com.re.music.feature.search.filterLocalTracks
import com.re.music.ui.design.AlphabetSideBar
import com.re.music.ui.design.ImmersiveSubPage
import com.re.music.ui.design.Insets
import com.re.music.ui.design.LocalPushLayerActive
import com.re.music.ui.design.LocalSubPageTopInset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.MultiSelect
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.ui.semantics.Role

/**
 * 全部音乐二级页（v1.0.67 升级，参考 Melox 曲库页）。
 *
 * 从「我的」顶部大卡片进入：页内搜索、排序（标题/歌手/专辑/时长/最近添加/播放次数）、
 * 专辑筛选胶囊、A-Z 分组与右侧字母索引、多选。
 */
@Composable
fun AllSongsPage(
    tracks: List<Track>,
    onBack: () -> Unit,
    onPlay: (List<Track>, Int) -> Unit,
    onLongPress: (Track) -> Unit,
    modifier: Modifier = Modifier,
    nowPlayingId: Long? = null,
    onEnqueue: (List<Track>) -> Unit = {},
    mergeByAlbumArtist: Boolean = true,
) {
    val colors = MiuixTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    var albumKey by remember { mutableStateOf<String?>(null) }
    val searchField = rememberTextFieldState()
    val query = searchField.text.toString().trim()
    var sortMode by remember { mutableIntStateOf(TrackSortModel.MODE_TITLE) }
    var sortDescending by remember { mutableStateOf(false) }
    val sortBubbleState = rememberTrackSortBubbleState()

    // 第 6.3 口：专辑筛选胶囊改用「专辑名 + 专辑艺术家」合并后的专辑分组（可关合并退回 albumId）
    val albums = remember(tracks, mergeByAlbumArtist) {
        normalizeAlbums(tracks, mergeByAlbumArtist)
            .sortedByDescending { it.tracks.size }
    }
    val selectedAlbum = albumKey?.let { key -> albums.firstOrNull { it.key == key } }
    // 若合并开关切换或曲库变动导致当前选中的 album.key 已不存在，自动退回「全部」而不是留下空名提示
    androidx.compose.runtime.LaunchedEffect(albums, albumKey) {
        if (albumKey != null && selectedAlbum == null) albumKey = null
    }
    val filteredBase = selectedAlbum?.tracks ?: tracks
    // 第 6.2 口：页内搜索升级为全标签搜索（支持 歌手:xxx / format:flac / file:xxx 语法与拼音），后台计算不卡输入
    val filtered by produceState(initialValue = filteredBase, filteredBase, query) {
        if (query.isBlank()) {
            value = filteredBase
        } else {
            value = withContext(Dispatchers.Default) { filterLocalTracks(filteredBase, query) }
        }
    }
    val currentName = selectedAlbum?.title
    val playCounts = remember(tracks) {
        ListeningStatsStore.allTimeTopTracks(5000).associateBy { it.key }
    }

    // 排序走顶栏右上角玻璃气泡：标题模式保留 A-Z 分组与字母索引，其余维度平铺并支持倒序。
    val grouped: Pair<List<Track>, List<Pair<String, List<Track>>>> = remember(filtered, sortMode, sortDescending, playCounts) {
        fun playsOf(t: Track): Int {
            val direct = playCounts["local:${t.id}"]
            if (direct != null) return direct.plays
            return playCounts.values.firstOrNull {
                it.localTrackId == t.id || (it.title == t.title && it.artist == t.artist)
            }?.plays ?: 0
        }
        TrackSortModel.sortTracks(filtered, sortMode, sortDescending, ::playsOf)
    }
    val ordered = grouped.first
    val sections = grouped.second
    val isAlpha = sortMode == TrackSortModel.MODE_TITLE
    // 每个分组在 LazyColumn 里的起始下标；非字母分组不渲染标题，不占 item
    val sectionStarts = remember(sections, isAlpha) {
        var running = 0
        sections.map { (_, list) ->
            val start = running
            if (isAlpha) running += 1 + list.size else running += list.size
            start
        }
    }
    // Track → 在 ordered 里的下标。点击时原来用 `ordered.indexOf(track)`，是 O(N) 线性扫。
    // 量级说明：data class 的 equals 按字段顺序比较、id 在第一个字段，所以绝大多数比较在第一个
    // Long 上就短路了，5000 首实际只是 5000 次 Long 比较——这不是卡顿源，改成 O(1) 只是顺手。
    // 键用整个 Track 而不是 id：解锁曲目的 id 是 `-(abs(path.hashCode())+1)`，理论上会撞号，
    // 按 id 查会点到另一首去；整对象做键与 indexOf 的语义完全一致（取首处下标）。
    val indexOfTrack = remember(ordered) {
        val map = HashMap<Track, Int>(ordered.size)
        ordered.forEachIndexed { index, track -> map.putIfAbsent(track, index) }
        map
    }
    val listState = rememberLazyListState()
    val sectionScope = rememberCoroutineScope()
    var collapseResetSignal by remember { mutableIntStateOf(0) }

    // lab29：多选。长按不再直接弹操作表以外的路径，这里给出「选择」入口：
    // 进选择模式后点行是勾选；顶栏标题承担「已选 N 项」，底部 2×2 卡片集中承载「全选 / 加入队列 / 取消 / 播放所选」。
    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf(emptySet<Long>()) }
    val allSelected = selectionMode && selectedIds.size == ordered.size && ordered.isNotEmpty()
    val layerActive = LocalPushLayerActive.current
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    fun exitSelection() {
        selectionMode = false
        selectedIds = emptySet()
    }

    // 系统返回先退多选再退页面；栈内被覆盖的隐藏页不抢返回（01）
    BackHandler(enabled = selectionMode && layerActive) { exitSelection() }

    ImmersiveSubPage(
        title = if (selectionMode) "已选 ${selectedIds.size} 项" else "全部音乐",
        onBack = { if (selectionMode) exitSelection() else onBack() },
        modifier = modifier,
        collapseResetSignal = collapseResetSignal,
        overlay = {
            TrackSortBubbleMenu(
                state = sortBubbleState,
                sortMode = sortMode,
                sortDescending = sortDescending,
                onSelectMode = { mode ->
                    sortMode = mode
                    sortDescending = TrackSortModel.defaultDescending(mode)
                },
                onToggleDescending = { sortDescending = !sortDescending },
            )
        },
        actions = {
            // v1.0.173：多选态顶栏不再挂「全选/完成」文字按钮（全部收口到下方多选卡片），只留「已选 N 项」与返回
            if (!selectionMode) {
                TrackSortBubbleButton(sortBubbleState)
                if (ordered.isNotEmpty()) {
                    Spacer(Modifier.width(8.dp))
                    GlassIconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            onPlay(ordered, 0)
                        },
                        size = 36.dp,
                    ) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Play),
                            contentDescription = "播放全部",
                            modifier = Modifier.size(20.dp),
                            tint = colors.onBackground,
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                GlassIconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                        selectionMode = true
                    },
                    size = 36.dp,
                ) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.MultiSelect),
                        contentDescription = "多选",
                        modifier = Modifier.size(20.dp),
                        tint = colors.onBackground,
                    )
                }
            }
        },
    ) {
        Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            // 顶部留白走 contentPadding：列表全屏，内容才滚得进顶栏后面
            contentPadding = PaddingValues(
                top = LocalSubPageTopInset.current,
                bottom = if (selectionMode) navBottom + 150.dp else navBottom + 16.dp,
            ),
            modifier = Modifier.fillMaxSize(),
        ) {
            // 搜索 + 排序也放进列表：跟着一起滚走，顶栏后面才有内容可模糊
            item(key = "all-music-search") {
                TextField(
                    state = searchField,
                    label = "全标签搜索：歌名/歌手/专辑/文件名/格式",
                    useLabelAsPlaceholder = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Insets.page)
                        .padding(top = 2.dp, bottom = 4.dp),
                )
            }
            // 排序已收进顶栏右上角气泡，列表只保留专辑筛选条
            // 筛选条也放进列表：跟着一起滚走，顶栏后面才有内容可模糊
            item(key = "filter-chips") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = Insets.page, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item(key = "filter-all") {
                        FilterChip(
                            label = "全部 · ${tracks.size}",
                            selected = selectedAlbum == null,
                            onClick = { albumKey = null },
                        )
                    }
                    items(albums, key = { "filter-${it.key}" }) { album ->
                        FilterChip(
                            label = "${album.title} · ${album.tracks.size}",
                            selected = selectedAlbum?.key == album.key,
                            onClick = { albumKey = if (albumKey == album.key) null else album.key },
                        )
                    }
                }
            }
            if (selectedAlbum != null) {
                item(key = "album-hint") {
                    Text(
                        text = if (sortMode == TrackSortModel.MODE_TITLE && !sortDescending) {
                            "已筛选「${selectedAlbum.title}」，点击曲目按这张专辑的顺序播放"
                        } else {
                            "已筛选「${selectedAlbum.title}」"
                        },
                        fontSize = 11.5.sp,
                        color = colors.onBackgroundVariant,
                        modifier = Modifier.padding(horizontal = Insets.page, vertical = 8.dp),
                    )
                }
            }
            sections.forEach { (letter, list) ->
                if (isAlpha && letter.isNotBlank()) {
                    item(key = "section-$letter") {
                        Text(
                            text = letter,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onBackgroundVariant.copy(alpha = 0.7f),
                            modifier = Modifier
                                .animateItem()
                                .padding(
                                    start = Insets.page,
                                    top = 10.dp,
                                    bottom = 2.dp,
                                ),
                        )
                    }
                }
                items(list, key = { it.id }) { track ->
                    TrackRow(
                        track = track,
                        playing = track.id == nowPlayingId,
                        selectable = selectionMode,
                        selected = selectedIds.contains(track.id),
                        onLongPress = { if (!selectionMode) onLongPress(track) },
                        onClick = {
                            if (selectionMode) {
                                selectedIds = if (selectedIds.contains(track.id)) {
                                    selectedIds - track.id
                                } else {
                                    selectedIds + track.id
                                }
                            } else {
                                val index = indexOfTrack[track] ?: -1
                                onPlay(ordered, if (index >= 0) index else 0)
                            }
                        },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
            if (filtered.isEmpty()) {
                item(key = "empty") {
                    Text(
                        text = if (query.isNotBlank()) "没有找到匹配「$query」的歌曲" else "这个筛选下没有歌",
                        fontSize = 13.sp,
                        color = colors.onBackgroundVariant,
                        modifier = Modifier.padding(horizontal = Insets.page, vertical = 24.dp),
                    )
                }
            }
        }
        // 右侧字母索引（v1.0.173 修正定位）：严格限制在「半透明顶栏下方 → 底部安全区/多选卡片上方」的可视列表区内，
        // 不再用从屏幕顶端起算的 fillMaxHeight(0.86f) 溢出到顶栏里；AlphabetSideBar 内部在该可视区内整体垂直居中。
        if (isAlpha) {
            Column(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .width(28.dp)
                    .padding(
                        top = LocalSubPageTopInset.current + 4.dp,
                        bottom = if (selectionMode) navBottom + 150.dp else navBottom + 20.dp,
                        end = 4.dp,
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // 固定 24.dp 槽位放「↑ 回到顶部」：不管是否显示都不改变下方字母条的高度与中心位置
                Box(
                    modifier = Modifier.size(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (listState.firstVisibleItemIndex > 0) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clickable(role = Role.Button) {
                                    sectionScope.launch {
                                        listState.scrollToItem(0)
                                        collapseResetSignal++
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "↑",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.primary,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
                AlphabetSideBar(
                    sections = sections.map { it.first },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    onSectionSelected = { index ->
                        val target = sectionStarts.getOrNull(index) ?: return@AlphabetSideBar
                        // 拖动直接 jump：跳到中部保持顶栏折叠，仅跳回首组(index 0)同步展开顶栏（10）
                        sectionScope.launch {
                            listState.scrollToItem(target)
                            if (target == 0) collapseResetSignal++
                        }
                    },
                )
            }
        }

        // 选择模式底部操作卡片（v1.0.173 收口）：顶栏不再挂文字按钮，全选/取消全选与退出全部下移到底部卡片；
        // 已选数量继续由顶栏标题承担，底卡不塞孤立小灰字；2×2 两枚一行等宽并排，窄屏与大字体下也不挤、不折行。
        AnimatedVisibility(
            visible = selectionMode,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = Insets.page, vertical = 12.dp),
            enter = fadeIn(animationSpec = tween(durationMillis = 180)) +
                slideInVertically(animationSpec = tween(durationMillis = 220), initialOffsetY = { it / 2 }),
            exit = fadeOut(animationSpec = tween(durationMillis = 150)) +
                slideOutVertically(animationSpec = tween(durationMillis = 180), targetOffsetY = { it / 2 }),
        ) {
            val picked = remember(ordered, selectedIds) {
                ordered.filter { it.id in selectedIds }
            }
            Card(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 20.dp,
                insideMargin = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SelectionAction(
                        text = if (allSelected) "取消全选" else "全选",
                        primary = false,
                        enabled = ordered.isNotEmpty(),
                        onClick = {
                            selectedIds = if (allSelected) emptySet() else ordered.map { it.id }.toSet()
                        },
                        modifier = Modifier.weight(1f),
                    )
                    SelectionAction(
                        text = "加入队列",
                        primary = false,
                        enabled = picked.isNotEmpty(),
                        onClick = {
                            onEnqueue(picked)
                            exitSelection()
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SelectionAction(
                        text = "取消",
                        primary = false,
                        enabled = true,
                        onClick = { exitSelection() },
                        modifier = Modifier.weight(1f),
                    )
                    SelectionAction(
                        text = "播放所选",
                        primary = true,
                        enabled = picked.isNotEmpty(),
                        onClick = {
                            onPlay(picked, 0)
                            exitSelection()
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}
}

/**
 * 选择模式底部按钮（v1.0.173）：统一走 miuix 官方配色（次操作 `buttonColors()` 中性底，主操作 `buttonColorsPrimary()` 实心主色），
 * 自带官方禁用态颜色与标准按钮语义；2×2 网格内每行两枚等宽 `weight(1f)` 对称并排，主操作仅「播放所选」，未选歌时对应操作禁用不可点。
 */
@Composable
private fun SelectionAction(
    text: String,
    primary: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        cornerRadius = 14.dp,
        minWidth = 0.dp,
        minHeight = 44.dp,
        colors = if (primary) ButtonDefaults.buttonColorsPrimary() else ButtonDefaults.buttonColors(),
        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Text(
            text = text,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
private fun FilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        cornerRadius = 12.dp,
        minHeight = 32.dp,
        minWidth = 0.dp,
        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        colors = if (selected) ButtonDefaults.buttonColorsPrimary() else ButtonDefaults.buttonColors(),
    ) {
        Text(
            text = label,
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
        )
    }
}

