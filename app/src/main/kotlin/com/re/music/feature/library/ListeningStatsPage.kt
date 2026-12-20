package com.re.music.feature.library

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.re.music.data.stat.ListeningStatsStore
import com.re.music.ui.design.ImmersiveSubPage
import com.re.music.ui.design.Insets
import com.re.music.ui.design.LocalSubPageTopInset
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 听歌统计二级页（v1.0.67）：本周 / 本月 / 全部。
 *
 * 入口只放在曲库首页：听得最多 + 统计卡片；设置页不放。
 */
@Composable
fun ListeningStatsPage(
    onBack: () -> Unit,
    onOpenTrack: (ListeningStatsStore.TrackStat) -> Unit = {},
) {
    val context = LocalContext.current
    val colors = MiuixTheme.colorScheme
    var period by remember { mutableIntStateOf(0) }
    var tick by remember { mutableIntStateOf(ListeningStatsStore.revision) }
    var showClear by remember { mutableStateOf(false) }

    val stats = remember(period, tick) {
        val now = System.currentTimeMillis()
        val keys = when (period) {
            0 -> ListeningStatsStore.weekKeys(now)
            1 -> ListeningStatsStore.monthKeys(now)
            else -> emptyList()
        }
        ListeningStatsStore.aggregate(keys)
    }

    ImmersiveSubPage(
        title = "听歌统计",
        subtitle = when (period) {
            0 -> "本周"
            1 -> "本月"
            else -> "全部时间"
        },
        onBack = onBack,
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = Insets.page,
                end = Insets.page,
                top = LocalSubPageTopInset.current + 4.dp,
                bottom = 32.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "period-tabs") {
                PeriodTabs(selected = period, onSelect = { period = it })
            }
            item(key = "summary") {
                SummaryRow(stats)
            }
            item(key = "chart") {
                DailyChartCard(stats)
            }
            if (stats.topTracks.isNotEmpty()) {
                item(key = "top-track-header") {
                    Text(
                        text = "最常听的歌",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onBackground,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                itemsIndexed(stats.topTracks, key = { _, t -> "tt-${t.key}" }) { index, stat ->
                    RankRow(
                        rank = index + 1,
                        title = stat.title,
                        subtitle = stat.artist.ifBlank { "未知歌手" },
                        value = "${formatStatTime(stat.listenMs)} · ${stat.plays} 次",
                        onClick = { onOpenTrack(stat) },
                    )
                }
            }
            if (stats.topArtists.isNotEmpty()) {
                item(key = "top-artist-header") {
                    Text(
                        text = "最常听的歌手",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onBackground,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                itemsIndexed(stats.topArtists, key = { _, a -> "ta-${a.name}" }) { index, stat ->
                    RankRow(
                        rank = index + 1,
                        title = stat.name.ifBlank { "未知歌手" },
                        subtitle = "${stat.plays} 次",
                        value = formatStatTime(stat.listenMs),
                        onClick = {},
                    )
                }
            }
            if (stats.topAlbums.isNotEmpty()) {
                item(key = "top-album-header") {
                    Text(
                        text = "最常听的专辑",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onBackground,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                itemsIndexed(stats.topAlbums, key = { _, a -> "al-${a.name}" }) { index, stat ->
                    RankRow(
                        rank = index + 1,
                        title = stat.name.ifBlank { "未知专辑" },
                        subtitle = "${stat.plays} 次",
                        value = formatStatTime(stat.listenMs),
                        onClick = {},
                    )
                }
            }
            if (stats.listenMs <= 0L) {
                item(key = "empty-tip") {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(colors.surface)
                            .padding(vertical = 26.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "这段时间还没有听歌记录",
                            fontSize = 13.sp,
                            color = colors.onBackgroundVariant,
                        )
                    }
                }
            }
            item(key = "clear") {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.surface)
                        .clickable(enabled = stats.listenMs > 0L || ListeningStatsStore.hasData()) {
                            showClear = true
                        }
                        .padding(vertical = 13.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "清空听歌统计",
                        fontSize = 14.sp,
                        color = if (ListeningStatsStore.hasData()) colors.error else colors.onBackgroundVariant,
                    )
                }
            }
        }
    }

    if (showClear) {
        Dialog(onDismissRequest = { showClear = false }) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(colors.surface)
                    .padding(18.dp),
            ) {
                Text(
                    text = "清空听歌统计？",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onBackground,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "所有历史听歌时长与排行都会被删除，且无法恢复。",
                    fontSize = 12.5.sp,
                    color = colors.onBackgroundVariant,
                )
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(13.dp))
                            .background(colors.surfaceVariant)
                            .clickable { showClear = false }
                            .padding(vertical = 11.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("取消", fontSize = 14.sp, color = colors.onBackground)
                    }
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(13.dp))
                            .background(colors.error.copy(alpha = 0.14f))
                            .clickable {
                                ListeningStatsStore.clear(context)
                                tick++
                                showClear = false
                            }
                            .padding(vertical = 11.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("清空", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = colors.error)
                    }
                }
            }
        }
    }
}

@Composable
private fun PeriodTabs(selected: Int, onSelect: (Int) -> Unit) {
    val colors = MiuixTheme.colorScheme
    val labels = listOf("本周", "本月", "全部")
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surface)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        labels.forEachIndexed { index, label ->
            val active = index == selected
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(11.dp))
                    .background(if (active) colors.primary.copy(alpha = 0.16f) else androidx.compose.ui.graphics.Color.Transparent)
                    .clickable { onSelect(index) }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    fontSize = 13.5.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (active) colors.primary else colors.onBackgroundVariant,
                )
            }
        }
    }
}

@Composable
private fun SummaryRow(stats: ListeningStatsStore.PeriodStats) {
    val colors = MiuixTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        SummaryCell("听歌时长", formatStatTime(stats.listenMs), Modifier.weight(1f))
        SummaryCell("播放次数", "${stats.plays} 次", Modifier.weight(1f))
        SummaryCell("活跃天数", "${stats.activeDays} 天", Modifier.weight(1f))
    }
}

@Composable
private fun SummaryCell(label: String, value: String, modifier: Modifier = Modifier) {
    val colors = MiuixTheme.colorScheme
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surface)
            .padding(horizontal = 10.dp, vertical = 13.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = value,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.onBackground,
            maxLines = 1,
        )
        Spacer(Modifier.height(3.dp))
        Text(text = label, fontSize = 11.sp, color = colors.onBackgroundVariant)
    }
}

@Composable
private fun DailyChartCard(stats: ListeningStatsStore.PeriodStats) {
    val colors = MiuixTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(colors.surface)
            .padding(horizontal = 14.dp, vertical = 14.dp),
    ) {
        Text(
            text = "每日听歌时长",
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.onBackground,
        )
        Spacer(Modifier.height(12.dp))
        if (stats.daily.isEmpty()) {
            Text(
                text = "暂无数据",
                fontSize = 12.sp,
                color = colors.onBackgroundVariant,
            )
            return@Column
        }
        val max = stats.daily.maxOfOrNull { it.second }?.coerceAtLeast(1L) ?: 1L
        Row(
            Modifier
                .fillMaxWidth()
                .height(110.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            stats.daily.forEach { (day, ms) ->
                val ratio = if (ms <= 0L) 0.04f else (ms.toFloat() / max.toFloat()).coerceIn(0.08f, 1f)
                Column(
                    Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom,
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height((80f * ratio).dp.coerceAtLeast(2.dp))
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (ms > 0L) colors.primary.copy(alpha = 0.72f) else colors.onBackground.copy(alpha = 0.08f)),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = (day % 100).toString().padStart(2, '0'),
                        fontSize = 9.sp,
                        color = colors.onBackgroundVariant.copy(alpha = 0.75f),
                    )
                }
            }
        }
    }
}

@Composable
private fun RankRow(
    rank: Int,
    title: String,
    subtitle: String,
    value: String,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surface)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(
                    if (rank <= 3) colors.primary.copy(alpha = 0.16f)
                    else colors.onBackground.copy(alpha = 0.06f),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = rank.toString(),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (rank <= 3) colors.primary else colors.onBackgroundVariant,
            )
        }
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = colors.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                fontSize = 11.5.sp,
                color = colors.onBackgroundVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(text = value, fontSize = 11.5.sp, color = colors.onBackgroundVariant)
    }
}

private fun formatStatTime(ms: Long): String {
    if (ms <= 0L) return "0 分钟"
    val totalMinutes = ms / 60_000L
    if (totalMinutes < 60) return "$totalMinutes 分钟"
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return if (minutes == 0L) "$hours 小时" else "$hours 小时 $minutes 分"
}