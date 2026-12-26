package com.re.music.feature.library

import android.graphics.Paint as AndroidPaint
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.re.music.data.Track
import com.re.music.data.stat.ListeningStatsStore
import com.re.music.data.track.CoverOverrideStore
import com.re.music.ui.design.ImmersiveSubPage
import com.re.music.ui.design.Insets
import com.re.music.ui.design.LocalSubPageTopInset
import com.re.music.ui.design.SoftButton
import com.re.music.ui.design.UiStylePrefs
import com.re.music.ui.shell.rememberAlbumArt
import com.re.music.ui.shell.rememberRemoteArt
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Music1
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 听歌统计二级页（v1.0.68，交互与视觉参考 Melox `ListeningStatisticsScreen`）。
 *
 * 支持本周 / 本月 / 全部，周期前后翻页、按「时长 / 次数」切换、环比上周/上月、
 * 可点按查看的柱状图（含纵轴、日均线、选中提示）、Top 歌曲 / 歌手 / 专辑。
 */
@Composable
fun ListeningStatsPage(
    onBack: () -> Unit,
    onOpenTrack: (ListeningStatsStore.TrackStat) -> Unit,
    tracks: List<Track> = emptyList(),
) {
    val colors = MiuixTheme.colorScheme
    val context = LocalContext.current
    var period by rememberSaveable { mutableIntStateOf(0) } // 0=本周 1=本月 2=全部
    var offset by rememberSaveable { mutableIntStateOf(0) } // 0=当前周期，-1=上一周期…
    var metric by rememberSaveable { mutableIntStateOf(0) } // 0=时长 1=次数
    var tick by remember { mutableIntStateOf(0) }
    var showClear by remember { mutableStateOf(false) }

    LaunchedEffect(period) { offset = 0 }
    val minOffset = if (period == 0) -26 else -6

    val now = remember(tick, period, offset) { System.currentTimeMillis() }
    val keys = remember(period, offset, tick) {
        ListeningStatsStore.periodKeys(period, now, offset)
    }
    val prevKeys = remember(period, offset, tick) {
        ListeningStatsStore.previousPeriodKeys(period, now, offset)
    }
    val stats = remember(period, offset, tick) {
        ListeningStatsStore.aggregate(keys)
    }
    val prevStats = remember(period, offset, tick) {
        if (period == 2) null else ListeningStatsStore.aggregate(prevKeys)
    }
    val dayKeys = if (keys.isNotEmpty()) keys else stats.daily.map { it.first }
    val dayValues: List<Long> = when (metric) {
        0 -> {
            val byDay = stats.daily.toMap()
            dayKeys.map { byDay[it] ?: 0L }
        }
        else -> {
            val byDay = stats.dailyPlays.toMap()
            dayKeys.map { (byDay[it] ?: 0).toLong() }
        }
    }
    val labels = remember(dayKeys, period, tick) {
        dayKeys.map { key ->
            when (period) {
                0 -> WEEKDAYS[weekdayIndex(key)]
                1 -> (key % 100).toString()
                else -> SimpleDateFormat("M/d", Locale.CHINA).format(Date(ListeningStatsStore.dayMillis(key)))
            }
        }
    }
    val total = if (metric == 0) stats.listenMs else stats.plays.toLong()
    val prevTotal = when {
        prevStats == null -> 0L
        metric == 0 -> prevStats.listenMs
        else -> prevStats.plays.toLong()
    }
    val average = if (dayValues.isNotEmpty()) total.toDouble() / dayValues.size else null
    val avgText = when {
        average == null -> "—"
        metric == 0 -> formatStatDuration(average.toLong())
        else -> "${average.toInt()} 次"
    }
    val prevName = when {
        offset < 0 -> if (period == 0) "前一周" else "前一月"
        period == 0 -> "上周"
        else -> "上月"
    }
    val compareText = when {
        period == 2 -> "共 ${stats.activeDays} 天有听歌"
        total == 0L && prevTotal == 0L -> "与${prevName}持平"
        total == prevTotal -> "与${prevName}持平"
        else -> {
            val delta = total - prevTotal
            val sign = if (delta > 0) "+" else "-"
            val deltaText = if (metric == 0) formatStatDuration(abs(delta)) else "${abs(delta)} 次"
            "较${prevName} $sign$deltaText"
        }
    }
    val rangeText = remember(period, offset, keys) {
        when (period) {
            2 -> "全部记录"
            0 -> {
                val fmt = SimpleDateFormat("M月d日", Locale.CHINA)
                "${fmt.format(Date(ListeningStatsStore.dayMillis(keys.first())))} – " +
                    fmt.format(Date(ListeningStatsStore.dayMillis(keys.last())))
            }
            else -> SimpleDateFormat("yyyy年M月", Locale.CHINA)
                .format(Date(ListeningStatsStore.dayMillis(keys.first())))
        }
    }
    val periodLabel = when {
        period == 2 -> "全部记录"
        period == 0 && offset == 0 -> "本周"
        period == 0 && offset == -1 -> "上周"
        period == 1 && offset == 0 -> "本月"
        period == 1 && offset == -1 -> "上月"
        period == 0 -> "历史周"
        else -> "历史月"
    }

    val sortedTracks = remember(stats, metric) {
        if (metric == 0) stats.topTracks.sortedByDescending { it.listenMs }.take(10)
        else stats.topTracks.sortedWith(compareByDescending<ListeningStatsStore.TrackStat> { it.plays }.thenByDescending { it.listenMs }).take(10)
    }
    val trackById = remember(tracks) { tracks.associateBy { it.id } }
    val trackByTitleArtist = remember(tracks) {
        tracks.associateBy { it.title.trim().lowercase() + "|" + it.artist.trim().lowercase() }
    }

    ImmersiveSubPage(
        title = "听歌统计",
        onBack = onBack,
        actions = {
            Box(
                Modifier
                    .padding(end = 12.dp)
                    .clip(RoundedCornerShape(50))
                    .background(colors.surfaceVariant)
                    .clickable { metric = 1 - metric }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(
                    text = if (metric == 0) "按时长" else "按次数",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.primary,
                )
            }
        },
    ) {
        val topInset = LocalSubPageTopInset.current
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = Insets.page,
                end = Insets.page,
                top = topInset + 2.dp,
                bottom = 28.dp,
            ),
        ) {
            item(key = "period-tabs") {
                PeriodTabs(period = period, onSelect = { period = it })
            }
            item(key = "period-nav") {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (period != 2) {
                        NavArrow(text = "‹", enabled = offset > minOffset) { offset-- }
                    } else {
                        Spacer(Modifier.width(32.dp))
                    }
                    Column(
                        Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = periodLabel,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onBackground,
                        )
                        Text(
                            text = rangeText,
                            fontSize = 11.5.sp,
                            color = colors.onBackgroundVariant,
                        )
                    }
                    if (period != 2) {
                        NavArrow(text = "›", enabled = offset < 0) { offset++ }
                    } else {
                        Spacer(Modifier.width(32.dp))
                    }
                }
            }
            item(key = "summary-chart") {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(cardBackground(colors.surface))
                        .padding(16.dp),
                ) {
                    Text(
                        text = if (metric == 0) "总听歌时长" else "总播放次数",
                        fontSize = 12.sp,
                        color = colors.onBackgroundVariant,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (metric == 0) formatStatDuration(total) else "$total 次",
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onBackground,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "日均 $avgText · $compareText",
                        fontSize = 12.sp,
                        color = colors.onBackgroundVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(14.dp))
                    key(period, offset, metric) {
                        StatsBarChart(
                            values = dayValues,
                            labels = labels,
                            average = average,
                            axisFormat = { if (metric == 0) formatAxisDuration(it) else it.toString() },
                            valueFormat = { if (metric == 0) formatStatDuration(it) else "$it 次" },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(236.dp),
                        )
                    }
                }
            }

            if (sortedTracks.isNotEmpty()) {
                item(key = "tracks-header") {
                    SectionTitle(
                        title = "听得最多的歌",
                        subtitle = if (metric == 0) "按时长排序" else "按播放次数排序",
                    )
                }
                item(key = "tracks-card") {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .background(cardBackground(colors.surface)),
                    ) {
                        sortedTracks.forEachIndexed { index, stat ->
                            val localTrack = if (stat.localTrackId != 0L) trackById[stat.localTrackId] else {
                                trackByTitleArtist[stat.title.trim().lowercase() + "|" + stat.artist.trim().lowercase()]
                            }
                            StatTrackRow(
                                rank = index + 1,
                                stat = stat,
                                localTrack = localTrack,
                                trailing = if (metric == 0) formatStatDuration(stat.listenMs) else "${stat.plays} 次",
                                onClick = { onOpenTrack(stat) },
                            )
                            if (index != sortedTracks.lastIndex) {
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(start = 68.dp, end = 14.dp)
                                        .height(0.5.dp)
                                        .background(colors.onBackground.copy(alpha = 0.08f)),
                                )
                            }
                        }
                    }
                }
            }

            if (stats.topArtists.isNotEmpty()) {
                item(key = "artists-header") {
                    SectionTitle(title = "常听歌手")
                }
                item(key = "artists-card") {
                    NamedStatCard(stats.topArtists.take(6), metric = metric)
                }
            }
            if (stats.topAlbums.isNotEmpty()) {
                item(key = "albums-header") {
                    SectionTitle(title = "常听专辑")
                }
                item(key = "albums-card") {
                    NamedStatCard(stats.topAlbums.take(6), metric = metric)
                }
            }

            item(key = "clear") {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    SoftButton(
                        text = "清空听歌统计",
                        onClick = { showClear = true },
                        small = true,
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
                    .clip(RoundedCornerShape(24.dp))
                    .background(colors.surface)
                    .padding(20.dp),
            ) {
                Text(
                    text = "清空听歌统计",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onBackground,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "会删除本机全部听歌时长、次数与排行记录，且无法恢复。",
                    fontSize = 13.sp,
                    color = colors.onBackgroundVariant,
                )
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SoftButton(
                        text = "取消",
                        onClick = { showClear = false },
                        modifier = Modifier.weight(1f),
                    )
                    SoftButton(
                        text = "清空",
                        onClick = {
                            ListeningStatsStore.clear(context)
                            tick++
                            showClear = false
                        },
                        modifier = Modifier.weight(1f),
                        filled = true,
                    )
                }
            }
        }
    }
}

private fun cardBackground(surface: Color): Color =
    if (UiStylePrefs.isMiuix()) surface else surface.copy(alpha = 0.88f)

@Composable
private fun PeriodTabs(period: Int, onSelect: (Int) -> Unit) {
    val colors = MiuixTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surfaceVariant.copy(alpha = if (UiStylePrefs.isMiuix()) 1f else 0.55f))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val tabs = listOf("本周", "本月", "全部")
        tabs.forEachIndexed { index, label ->
            val selected = period == index
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (selected) colors.primary.copy(alpha = 0.16f) else Color.Transparent)
                    .clickable { onSelect(index) }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    fontSize = 13.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected) colors.primary else colors.onBackgroundVariant,
                )
            }
        }
    }
}

@Composable
private fun NavArrow(text: String, enabled: Boolean, onClick: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    Box(
        Modifier
            .size(32.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = 22.sp,
            color = if (enabled) colors.onBackground else colors.onBackgroundVariant.copy(alpha = 0.3f),
        )
    }
}

@Composable
private fun SectionTitle(title: String, subtitle: String? = null) {
    val colors = MiuixTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 18.dp, bottom = 8.dp)
            .padding(horizontal = 2.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Text(
            text = title,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.onBackground,
            modifier = Modifier.weight(1f),
        )
        if (subtitle != null) {
            Text(
                text = subtitle,
                fontSize = 11.5.sp,
                color = colors.onBackgroundVariant,
            )
        }
    }
}

@Composable
private fun StatTrackRow(
    rank: Int,
    stat: ListeningStatsStore.TrackStat,
    localTrack: Track?,
    trailing: String,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val localArt = rememberAlbumArt(
        localTrack?.albumId ?: 0L,
        localTrack?.path.orEmpty(),
        localTrack?.coverUrl?.ifBlank { localTrack.matchedCoverUrl } ?: stat.coverUrl,
        overrideCover = localTrack?.let { CoverOverrideStore.overrideOf(it) }.orEmpty(),
    )
    val remoteArt = rememberRemoteArt(stat.coverUrl)
    val art = localArt ?: remoteArt
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = rank.toString(),
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (rank <= 3) colors.primary else colors.onBackgroundVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(22.dp),
        )
        Box(
            Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(colors.surfaceVariant),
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
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Music1),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = colors.onBackgroundVariant.copy(alpha = 0.4f),
                )
            }
        }
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = stat.title.ifBlank { "未知歌曲" },
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = colors.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(1.dp))
            Text(
                text = listOf(stat.artist, stat.album).filter { it.isNotBlank() }.joinToString(" · "),
                fontSize = 11.5.sp,
                color = colors.onBackgroundVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = trailing,
            fontSize = 12.sp,
            color = colors.onBackgroundVariant,
            maxLines = 1,
        )
    }
}

@Composable
private fun NamedStatCard(list: List<ListeningStatsStore.NamedStat>, metric: Int) {
    val colors = MiuixTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(cardBackground(colors.surface))
            .padding(horizontal = 14.dp, vertical = 4.dp),
    ) {
        list.forEachIndexed { index, item ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${index + 1}",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (index < 3) colors.primary else colors.onBackgroundVariant,
                    modifier = Modifier.width(22.dp),
                )
                Text(
                    text = item.name.ifBlank { "未知" },
                    fontSize = 13.5.sp,
                    color = colors.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = if (metric == 0) formatStatDuration(item.listenMs) else "${item.plays} 次",
                    fontSize = 12.sp,
                    color = colors.onBackgroundVariant,
                )
            }
            if (index != list.lastIndex) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(0.5.dp)
                        .background(colors.onBackground.copy(alpha = 0.08f)),
                )
            }
        }
    }
}

/**
 * 柱状图（参考 Melox `ListeningStatisticsChart`）：横向网格 + 纵轴刻度 + 日均线 +
 * 圆角柱体 + 点按/拖动查看某一天的值；没有数据时显示「暂无数据」。
 */
@Composable
private fun StatsBarChart(
    values: List<Long>,
    labels: List<String>,
    average: Double?,
    axisFormat: (Long) -> String,
    valueFormat: (Long) -> String,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val density = LocalDensity.current
    val primary = colors.primary
    val axisColor = colors.onBackgroundVariant.copy(alpha = 0.72f)
    val gridColor = colors.onBackground.copy(alpha = 0.10f)
    val promptBg = colors.surfaceVariant

    val progress = remember(values) { Animatable(0f) }
    LaunchedEffect(values) {
        progress.snapTo(0f)
        progress.animateTo(1f, tween(520))
    }
    var selected by remember(values) { mutableIntStateOf(-1) }
    var pressed by remember(values) { mutableStateOf(false) }
    LaunchedEffect(selected, pressed) {
        if (selected >= 0 && !pressed) {
            delay(1800)
            selected = -1
        }
    }

    val axisPaint = remember(density) {
        AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            textAlign = AndroidPaint.Align.RIGHT
            textSize = with(density) { 10.sp.toPx() }
        }
    }
    val xPaint = remember(density) {
        AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            textAlign = AndroidPaint.Align.CENTER
            textSize = with(density) { 10.sp.toPx() }
        }
    }
    val promptLabelPaint = remember(density) {
        AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            textAlign = AndroidPaint.Align.CENTER
            textSize = with(density) { 10.sp.toPx() }
        }
    }
    val promptValuePaint = remember(density) {
        AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            textAlign = AndroidPaint.Align.CENTER
            textSize = with(density) { 13.sp.toPx() }
            isFakeBoldText = true
        }
    }

    val maxValue = values.maxOrNull() ?: 0L
    val axisMax = max(1L, maxValue)
    val avg = average?.takeIf { it > 0.0 && maxValue > 0L }

    Canvas(
        modifier = modifier.pointerInput(values) {
            awaitEachGesture {
                val plotLeft = 4.dp.toPx()
                val gutter = 42.dp.toPx()
                val plotWidth = (size.width - gutter - plotLeft).coerceAtLeast(1f)
                fun pick(x: Float): Int {
                    if (values.isEmpty()) return -1
                    val idx = ((x - plotLeft) / (plotWidth / values.size)).toInt()
                        .coerceIn(0, values.size - 1)
                    return if (values[idx] > 0L) idx else -1
                }
                val down = awaitFirstDown(requireUnconsumed = false)
                selected = pick(down.position.x)
                pressed = selected >= 0
                if (pressed) {
                    down.consume()
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        val idx = pick(change.position.x)
                        if (idx >= 0) selected = idx
                        change.consume()
                    }
                }
                pressed = false
            }
        },
    ) {
        val gutter = 42.dp.toPx()
        val plotLeft = 4.dp.toPx()
        val plotRight = size.width - gutter
        val plotTop = 42.dp.toPx()
        val plotBottom = size.height - 24.dp.toPx()
        val plotWidth = (plotRight - plotLeft).coerceAtLeast(1f)
        val plotHeight = (plotBottom - plotTop).coerceAtLeast(1f)

        // 横向网格与纵轴刻度
        axisPaint.color = axisColor.toArgb()
        val ticks = listOf(axisMax, axisMax / 2, 0L)
        ticks.forEachIndexed { index, tick ->
            val y = plotTop + plotHeight * (index / 2f)
            drawLine(
                color = gridColor,
                start = Offset(plotLeft, y),
                end = Offset(plotRight, y),
                strokeWidth = if (index == 2) 1.2.dp.toPx() else 1.dp.toPx(),
            )
            drawContext.canvas.nativeCanvas.drawText(
                axisFormat(tick),
                size.width - 2.dp.toPx(),
                y + 3.5.dp.toPx(),
                axisPaint,
            )
        }

        if (values.isEmpty() || maxValue <= 0L) {
            xPaint.color = axisColor.copy(alpha = 0.8f).toArgb()
            drawContext.canvas.nativeCanvas.drawText(
                "暂无数据",
                plotLeft + plotWidth / 2f,
                plotTop + plotHeight / 2f,
                xPaint,
            )
            return@Canvas
        }

        val count = values.size
        val slot = plotWidth / count
        val barWidth = (slot * 0.52f).coerceIn(2.dp.toPx(), 16.dp.toPx())

        // 纵向虚线辅助线
        val gridStep = when {
            count <= 7 -> 1
            count <= 31 -> 5
            else -> max(1, count / 6)
        }
        val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 6.dp.toPx()), 0f)
        for (i in 0..count step gridStep) {
            val x = plotLeft + i * slot
            drawLine(
                color = gridColor.copy(alpha = 0.6f),
                start = Offset(x, plotTop),
                end = Offset(x, plotBottom),
                strokeWidth = 1.dp.toPx(),
                pathEffect = dash,
            )
        }

        // 柱体
        val anim = progress.value
        values.forEachIndexed { index, value ->
            if (value <= 0L) return@forEachIndexed
            val ratio = (value.toFloat() / axisMax.toFloat()).coerceIn(0f, 1f) * anim
            val h = (plotHeight * ratio).coerceAtLeast(2.dp.toPx())
            val left = plotLeft + index * slot + (slot - barWidth) / 2f
            val top = plotBottom - h
            val isSelected = index == selected
            drawRoundRect(
                color = if (isSelected) primary else primary.copy(alpha = 0.82f),
                topLeft = Offset(left, top),
                size = Size(barWidth, h),
                cornerRadius = CornerRadius(min(4.dp.toPx(), barWidth / 2f)),
            )
        }

        // 日均线
        if (avg != null) {
            val avgY = plotBottom - (avg.toFloat() / axisMax.toFloat()).coerceIn(0f, 1f) * plotHeight
            drawLine(
                color = primary.copy(alpha = 0.72f),
                start = Offset(plotLeft, avgY),
                end = Offset(plotRight, avgY),
                strokeWidth = 1.4.dp.toPx(),
            )
            axisPaint.color = primary.toArgb()
            drawContext.canvas.nativeCanvas.drawText(
                "日均 ${axisFormat(avg.toLong())}",
                size.width - 2.dp.toPx(),
                (avgY - 5.dp.toPx()).coerceAtLeast(10.dp.toPx()),
                axisPaint,
            )
        }

        // X 轴标签
        xPaint.color = axisColor.toArgb()
        val labelStep = when {
            count <= 8 -> 1
            else -> ceil(count / 7.0).toInt().coerceAtLeast(1)
        }
        labels.forEachIndexed { index, label ->
            if (index % labelStep == 0 || index == count - 1) {
                val cx = plotLeft + index * slot + slot / 2f
                // 避免末尾标签和上一个太近时重叠
                val previousDrawn = index - labelStep
                if (index == count - 1 && previousDrawn >= 0 &&
                    (index - previousDrawn) * slot < 24.dp.toPx()
                ) {
                    // 不画
                } else {
                    drawContext.canvas.nativeCanvas.drawText(
                        label,
                        cx,
                        size.height - 7.dp.toPx(),
                        xPaint,
                    )
                }
            }
        }

        // 选中柱的提示浮层
        if (selected in values.indices) {
            val i = selected
            val cx = plotLeft + i * slot + slot / 2f
            val boxW = 112.dp.toPx()
            val boxH = 44.dp.toPx()
            val left = (cx - boxW / 2f).coerceIn(0f, size.width - boxW)
            val top = 0f
            drawRoundRect(
                color = promptBg,
                topLeft = Offset(left, top),
                size = Size(boxW, boxH),
                cornerRadius = CornerRadius(12.dp.toPx()),
            )
            promptLabelPaint.color = axisColor.toArgb()
            promptValuePaint.color = colors.onBackground.toArgb()
            drawContext.canvas.nativeCanvas.drawText(
                labels.getOrElse(i) { "" },
                left + boxW / 2f,
                top + 16.dp.toPx(),
                promptLabelPaint,
            )
            drawContext.canvas.nativeCanvas.drawText(
                valueFormat(values[i]),
                left + boxW / 2f,
                top + 34.dp.toPx(),
                promptValuePaint,
            )
        }
    }
}

private fun weekdayIndex(dayKey: Int): Int {
    val cal = Calendar.getInstance()
    cal.timeInMillis = ListeningStatsStore.dayMillis(dayKey)
    return (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7
}

private val WEEKDAYS = listOf("一", "二", "三", "四", "五", "六", "日")

private fun formatStatDuration(ms: Long): String {
    if (ms <= 0L) return "0 分钟"
    return when {
        ms >= 3_600_000L -> {
            val h = ms / 3_600_000L
            val m = (ms % 3_600_000L) / 60_000L
            if (m > 0L) "$h 小时 $m 分" else "$h 小时"
        }
        ms >= 60_000L -> "${ms / 60_000L} 分钟"
        else -> "${(ms / 1000L).coerceAtLeast(1L)} 秒"
    }
}

private fun formatAxisDuration(ms: Long): String = when {
    ms >= 3_600_000L -> String.format(Locale.US, "%.1fh", ms / 3_600_000.0)
    ms >= 60_000L -> "${ms / 60_000L}m"
    ms >= 1000L -> "${ms / 1000L}s"
    else -> "0"
}
