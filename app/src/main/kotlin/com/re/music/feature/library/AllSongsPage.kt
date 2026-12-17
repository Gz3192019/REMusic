package com.re.music.feature.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.data.Track
import com.re.music.ui.design.AlphabetSideBar
import com.re.music.ui.design.ImmersiveSubPage
import com.re.music.ui.design.LocalSubPageTopInset
import com.re.music.ui.design.Insets
import com.re.music.ui.design.UiStylePrefs
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 全部歌曲二级页（v0.15.11）。
 *
 * 全部专辑不再是首页的独立网格，而是这页顶部的一排筛选胶囊：全部 / 各专辑。
 * 选中专辑后列表只显示该专辑曲目，播放队列也跟着变成筛选后的这一摞。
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
) {
    val colors = MiuixTheme.colorScheme
    var albumId by remember { mutableStateOf<Long?>(null) }

    val albums = remember(tracks) {
        tracks.groupBy { it.albumId }
            .map { (id, list) -> AlbumFilter(id, list.first().album.ifBlank { "未知专辑" }, list) }
            .sortedByDescending { it.tracks.size }
    }
    val filtered = albumId?.let { id -> albums.firstOrNull { it.id == id }?.tracks } ?: tracks
    val currentName = albumId?.let { id -> albums.firstOrNull { it.id == id }?.name }

    // lab27：按首字母分组（Melox 的曲库分组逻辑），并在右侧挂字母索引条。
    //
    // v-1.0.44：原来分三步走——排序比较器里对**两个操作数**都调一次 `SectionKeys.of`，
    // 排完再对每首调一次做分组。N=5000 时比较次数约 N·log2N ≈ 6 万，每次比较 2 次 of，
    // 就是 12 万次「首字 → 拼音首字母」查找（每次最多 24 次 ICU Collator 比较）。
    // 现在改成「先算一次键 → 按键排序 → 顺手分组」，of 只跑 N 次。
    val grouped = remember(filtered) {
        val keyed = filtered.map { it to SectionKeys.of(it.title) }
        val sorted = keyed.sortedWith(
            compareBy({ SectionKeys.rank(it.second) }, { it.first.title }),
        )
        val map = LinkedHashMap<String, MutableList<Track>>()
        sorted.forEach { (track, key) -> map.getOrPut(key) { mutableListOf() }.add(track) }
        sorted.map { it.first } to map.entries.toList()
    }
    val ordered = grouped.first
    val sections = grouped.second
    // 每个分组标题在 LazyColumn 里的起始下标（标题占 1 个 item）
    val sectionStarts = remember(sections) {
        var running = 0
        sections.map { (_, list) ->
            val start = running
            running += 1 + list.size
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

    // lab29：多选。长按不再直接弹操作表以外的路径，这里给出「选择」入口：
    // 进选择模式后点行是勾选、顶部显示已选数量与全选、底部给「播放所选 / 加入队列」。
    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf(emptySet<Long>()) }
    val allSelected = selectionMode && selectedIds.size == ordered.size && ordered.isNotEmpty()

    ImmersiveSubPage(
        title = if (selectionMode) "已选 ${selectedIds.size} 项" else "全部歌曲",
        subtitle = if (selectionMode) {
            "点歌名勾选，长按不弹操作表"
        } else {
            (currentName?.let { "$it · " } ?: "") + "${filtered.size} 首"
        },
        onBack = { if (selectionMode) { selectionMode = false; selectedIds = emptySet() } else onBack() },
        modifier = modifier,
        actions = {
            if (selectionMode) {
                Text(
                    text = if (allSelected) "取消全选" else "全选",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .clickable {
                            selectedIds = if (allSelected) emptySet() else ordered.map { it.id }.toSet()
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                )
                Text(
                    text = "完成",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .clickable { selectionMode = false; selectedIds = emptySet() }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                )
            } else {
                Text(
                    text = "选择",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .clickable { selectionMode = true }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        },
    ) {
        Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            // 顶部留白走 contentPadding：列表全屏，内容才滚得进顶栏后面
            contentPadding = PaddingValues(
                top = LocalSubPageTopInset.current,
                bottom = if (selectionMode) 92.dp else 28.dp,
            ),
            modifier = Modifier.fillMaxSize(),
        ) {
            // 筛选条也放进列表：跟着一起滚走，顶栏后面才有内容可模糊
            item(key = "filter-chips") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = Insets.page, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item(key = "filter-all") {
                        FilterChip(
                            label = "全部 · ${tracks.size}",
                            selected = albumId == null,
                            onClick = { albumId = null },
                        )
                    }
                    items(albums, key = { "filter-${it.id}" }) { album ->
                        FilterChip(
                            label = "${album.name} · ${album.tracks.size}",
                            selected = albumId == album.id,
                            onClick = { albumId = album.id },
                        )
                    }
                }
            }
            if (albumId != null) {
                item(key = "album-hint") {
                    Text(
                        text = "已筛选「${currentName ?: ""}」，点击曲目按这张专辑的顺序播放",
                        fontSize = 11.5.sp,
                        color = colors.onBackgroundVariant,
                        modifier = Modifier.padding(horizontal = Insets.page, vertical = 8.dp),
                    )
                }
            }
            sections.forEach { (letter, list) ->
                item(key = "section-$letter") {
                    Text(
                        text = letter,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onBackgroundVariant.copy(alpha = 0.7f),
                        modifier = Modifier.padding(
                            start = Insets.page,
                            top = 10.dp,
                            bottom = 2.dp,
                        ),
                    )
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
                    )
                }
            }
            if (filtered.isEmpty()) {
                item(key = "empty") {
                    Text(
                        text = "这个筛选下没有歌",
                        fontSize = 13.sp,
                        color = colors.onBackgroundVariant,
                        modifier = Modifier.padding(horizontal = Insets.page, vertical = 24.dp),
                    )
                }
            }
        }
        // 右侧字母索引：按住拖动直接跳到该分组（Melox AlphabetSideBar 的几何）
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 2.dp)
                .fillMaxHeight(0.86f),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Melox 的 ScrollTop 段：不在顶部时给一个「回到顶部」的入口
            if (listState.firstVisibleItemIndex > 0) {
                Text(
                    text = "↑",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.primary,
                    modifier = Modifier
                        .padding(bottom = 4.dp)
                        .size(18.dp)
                        .clickable {
                            sectionScope.launch { listState.scrollToItem(0) }
                        },
                    textAlign = TextAlign.Center,
                )
            }
            AlphabetSideBar(
                sections = sections.map { it.key },
                modifier = Modifier.weight(1f),
                onSectionSelected = { index ->
                    val target = sectionStarts.getOrNull(index) ?: return@AlphabetSideBar
                    // 拖动过程中直接 jump，跟手比动画更直接
                    sectionScope.launch { listState.scrollToItem(target) }
                },
            )
        }

        // 选择模式底部操作条：播放所选 / 加入队列
        if (selectionMode) {
            // 选中集合变一次才重算：原来每次重组都 filter 一遍全表，
            // 而播放进度 500ms 回填一次会让这页跟着重组。
            val picked = remember(ordered, selectedIds) {
                ordered.filter { it.id in selectedIds }
            }
            Row(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = Insets.page, vertical = 12.dp)
                    .background(colors.background, RoundedCornerShape(16.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SelectionAction(
                    text = "播放所选",
                    enabled = picked.isNotEmpty(),
                    onClick = {
                        onPlay(picked, 0)
                        selectionMode = false
                        selectedIds = emptySet()
                    },
                )
                SelectionAction(
                    text = "加入队列",
                    enabled = picked.isNotEmpty(),
                    onClick = {
                        onEnqueue(picked)
                        selectionMode = false
                        selectedIds = emptySet()
                    },
                )
                Text(
                    text = "${picked.size} 首",
                    fontSize = 12.sp,
                    color = colors.onBackgroundVariant,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.End,
                )
            }
        }
        }
    }
}

private data class AlbumFilter(
    val id: Long,
    val name: String,
    val tracks: List<Track>,
)

/** 选择模式底部按钮：主色实心，未选歌时半透明且不可点 */
@Composable
private fun SelectionAction(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Text(
        text = text,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        color = if (enabled) colors.primary else colors.onBackgroundVariant.copy(alpha = 0.45f),
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (enabled) colors.primary.copy(alpha = 0.14f)
                else colors.surface.copy(alpha = 0.6f),
            )
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

@Composable
private fun FilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    if (UiStylePrefs.isMiuix()) {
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
        return
    }
    Text(
        text = label,
        fontSize = 12.5.sp,
        fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
        color = if (selected) colors.primary else colors.onBackgroundVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) colors.primary.copy(alpha = 0.14f) else colors.surface)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    )
}

