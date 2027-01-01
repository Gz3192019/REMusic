package com.re.music.feature.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.data.Track
import com.re.music.data.library.DuplicateGroup
import com.re.music.data.library.DuplicateMode
import com.re.music.data.library.findDuplicateReport
import com.re.music.data.library.formatBytesShort
import com.re.music.ui.design.ImmersiveSubPage
import com.re.music.ui.design.Insets
import com.re.music.ui.design.LocalSubPageTopInset
import com.re.music.ui.design.SegmentedTabs
import com.re.music.ui.design.SubPageCard
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.TextButton

/**
 * 第 6.2 口「歌曲去重」二级页。
 *
 * - 两种模式：同名同歌手时长接近 / 文件大小完全一致；
 * - 每组给出「推荐保留」与「多余副本」，默认只勾选多余副本，用户可逐项改；
 * - 点击「删除选中」先经页内二次确认说明，再交给系统 `MediaStore.createDeleteRequest` 弹窗授权，
 *   应用绝不绕过系统弹窗静默删除音频。
 */
@Composable
fun DuplicatesPage(
    tracks: List<Track>,
    onBack: () -> Unit,
    onRequestDeleteTracks: (List<Track>) -> Unit,
    onPlay: (List<Track>, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    var modeIndex by remember { mutableIntStateOf(0) }
    val mode = if (modeIndex == 0) DuplicateMode.NAME_ARTIST_DURATION else DuplicateMode.SAME_SIZE
    val report = remember(tracks, mode) { findDuplicateReport(tracks, mode) }

    var selectedIds by remember(modeIndex) { mutableStateOf(report.suggestedIds) }
    var confirmOpen by remember { mutableStateOf(false) }

    val liveIds = remember(report) {
        report.groups.flatMap { g -> g.tracks.map { it.id } }.toSet()
    }
    val effectiveSelected = selectedIds.intersect(liveIds)
    val selectedTracks = remember(report, effectiveSelected) {
        report.groups
            .flatMap { g -> g.tracks.filter { it.id in effectiveSelected } }
            .distinctBy { it.id }
    }
    val selectedBytes = selectedTracks.sumOf { it.fileSize }

    ImmersiveSubPage(
        title = "歌曲去重",
        onBack = onBack,
        modifier = modifier,
        bottomBar = {
            if (report.groups.isNotEmpty()) {
                SubPageCard(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 10.dp),
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "已勾选 ${selectedTracks.size} 首",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onBackground,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                "可释放约 ${formatBytesShort(selectedBytes)} · 需系统确认",
                                fontSize = 12.sp,
                                color = colors.onBackgroundVariant,
                            )
                        }
                        Button(
                            onClick = { confirmOpen = true },
                            enabled = selectedTracks.isNotEmpty(),
                        ) {
                            Text("删除选中", fontSize = 14.sp)
                        }
                    }
                }
            }
        },
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = LocalSubPageTopInset.current,
                bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 116.dp,
            ),
        ) {
            item(key = "dup-tabs") {
                SegmentedTabs(
                    items = listOf("同名同歌手", "同文件大小"),
                    selectedIndex = modeIndex,
                    onSelect = { modeIndex = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Insets.page, vertical = 4.dp),
                )
            }
            item(key = "dup-summary") {
                SubPageCard {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Text(
                            if (report.groups.isEmpty()) "没有发现重复歌曲"
                            else "共 ${report.groups.size} 组重复 · 建议清理 ${report.suggestedIds.size} 首 · 可释放 ${formatBytesShort(report.suggestedBytes)}",
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onBackground,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "开关打开表示「选中删除」，推荐保留项默认关闭。点歌曲信息可试听；删除时系统会再弹一次授权确认，应用不会自动删文件。",
                            fontSize = 12.sp,
                            color = colors.onBackgroundVariant,
                        )
                        if (report.groups.isNotEmpty()) {
                            Row(Modifier.padding(top = 6.dp)) {
                                TextButton(
                                    text = "勾选全部建议",
                                    onClick = { selectedIds = report.suggestedIds },
                                    minWidth = 0.dp,
                                    minHeight = 48.dp,
                                    cornerRadius = 9.dp,
                                    insideMargin = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    colors = ButtonDefaults.textButtonColorsPrimary(),
                                    textStyle = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                                )
                                TextButton(
                                    text = "清空勾选",
                                    onClick = { selectedIds = emptySet() },
                                    minWidth = 0.dp,
                                    minHeight = 48.dp,
                                    cornerRadius = 9.dp,
                                    insideMargin = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    colors = ButtonDefaults.textButtonColorsPrimary(),
                                    textStyle = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                                )
                            }
                        }
                    }
                }
            }

            items(report.groups, key = { it.id }) { group ->
                DuplicateGroupCard(
                    group = group,
                    selectedIds = effectiveSelected,
                    onToggle = { id, on ->
                        selectedIds = if (on) selectedIds + id else selectedIds - id
                    },
                    onPlay = { idx -> onPlay(group.tracks, idx) },
                )
            }

            if (report.groups.isEmpty()) {
                item(key = "dup-empty") {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 48.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "试试切换「同文件大小」模式，或先在曲库完成一次扫描",
                            fontSize = 13.sp,
                            color = colors.onBackgroundVariant,
                        )
                    }
                }
            }
        }
    }

    OverlayBottomSheet(
        show = confirmOpen,
        onDismissRequest = { confirmOpen = false },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 20.dp),
        ) {
            Text(
                "确认删除选中的 ${selectedTracks.size} 个音频文件？",
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onBackground,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "点「去系统确认」后，Android 会弹出系统删除确认框，只有你在系统弹窗里允许，对应歌曲文件才会从磁盘删除。推荐保留的那份不会被删。",
                fontSize = 13.sp,
                color = colors.onBackgroundVariant,
            )
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = { confirmOpen = false },
                    modifier = Modifier.weight(1f),
                ) { Text("取消") }
                Button(
                    onClick = {
                        confirmOpen = false
                        onRequestDeleteTracks(selectedTracks)
                    },
                    modifier = Modifier.weight(1.4f),
                    enabled = selectedTracks.isNotEmpty(),
                ) { Text("去系统确认删除", fontSize = 13.sp) }
            }
        }
    }
}

@Composable
private fun DuplicateGroupCard(
    group: DuplicateGroup,
    selectedIds: Set<Long>,
    onToggle: (Long, Boolean) -> Unit,
    onPlay: (Int) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    SubPageCard {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
            Text(
                group.reason,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = colors.primary,
            )
            Spacer(Modifier.height(6.dp))
            group.tracks.forEachIndexed { index, track ->
                if (index > 0) HorizontalDivider(Modifier.padding(vertical = 6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(
                        Modifier
                            .weight(1f)
                            .clickable(role = Role.Button) { onPlay(index) },
                    ) {
                        Text(
                            text = (if (track.id == group.keepId) "推荐保留 · " else "多余副本 · ") + track.title,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (track.id == group.keepId) colors.primary else colors.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "${track.artist} · ${track.album} · ${track.format.uppercase()} · ${formatBytesShort(track.fileSize)}",
                            fontSize = 12.sp,
                            color = colors.onBackgroundVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (track.path.isNotBlank()) {
                            Text(
                                track.path,
                                fontSize = 11.sp,
                                color = colors.onBackgroundVariant.copy(alpha = 0.7f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Switch(
                        checked = track.id in selectedIds,
                        onCheckedChange = { on -> onToggle(track.id, on) },
                    )
                }
            }
        }
    }
}
