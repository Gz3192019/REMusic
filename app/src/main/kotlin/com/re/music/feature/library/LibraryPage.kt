package com.re.music.feature.library

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.data.Track
import com.re.music.data.online.Source
import com.re.music.data.stat.ListeningStatsStore
import com.re.music.data.track.CoverOverrideStore
import com.re.music.ui.design.AdaptiveLayout
import com.re.music.ui.design.AdaptiveMultiColumn
import com.re.music.ui.design.Insets
import com.re.music.ui.design.SoftButton
import com.re.music.ui.design.rememberAdaptiveLayoutInfo
import com.re.music.ui.shell.rememberAlbumArt
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Music
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.TextButton

/**
 * 曲库首页（v1.0.67 重构）：只保留本地听歌内容。
 *
 * 从上到下：为你推荐（纯随机本地曲目）→ 最近在听 → 听得最多 → 听歌统计卡片 → 最近添加。
 * 在线推荐 / 发现 / 网络歌单 / 排行榜全部迁到「发现」tab；
 * 文件夹、我的歌单、收藏、下载在「我的」；全部音乐入口也在「我的」。
 */
@Composable
fun LibraryPage(
    tracks: List<Track>,
    listState: LazyListState,
    contentPadding: PaddingValues,
    isScanning: Boolean = false,
    onRequestPermission: () -> Unit = {},
    onTrackLongPress: (Track) -> Unit = {},
    onTrackOpen: (Track) -> Unit = {},
    onOpenDiscover: () -> Unit = {},
    onOpenListeningStats: () -> Unit = {},
    onOpenAllMusic: () -> Unit = {},
    recent: List<Track> = emptyList(),
    mostPlayed: List<ListeningStatsStore.TrackStat> = emptyList(),
    weekStats: ListeningStatsStore.PeriodStats = ListeningStatsStore.PeriodStats(),
    favoriteIds: Set<Long> = emptySet(),
    recentLocalIds: List<Long> = emptyList(),
    recentTopTracks: List<ListeningStatsStore.TrackStat> = emptyList(),
    allTimeTopTracks: List<ListeningStatsStore.TrackStat> = emptyList(),
    lastPlayedDays: Map<String, Int> = emptyMap(),
) {
    val colors = MiuixTheme.colorScheme
    val adaptive = rememberAdaptiveLayoutInfo()
    // 手机竖屏沿用 Insets.page 横滑 rail；平板/手机横屏切多列网格并应用断点页边距（平板 64dp / 横屏 16dp）
    val sectionMargin = if (adaptive.wideCoverGrid) adaptive.pageMargin else Insets.page
    // 本地曲库为空但「最近在听」里还有在线歌曲时，不整页退化成空状态
    val empty = tracks.isEmpty() && recent.isEmpty()
    val trackIndex = remember(tracks) { tracks.associateBy { it.id } }

    val recentAdded = remember(tracks) {
        tracks.filter { it.addedAt > 0L }
            .sortedByDescending { it.addedAt }
            .take(12)
    }
    val topTracks = remember(mostPlayed, trackIndex) {
        mostPlayed.mapNotNull { stat ->
            if (stat.localTrackId != 0L) trackIndex[stat.localTrackId] else {
                tracks.firstOrNull { it.title == stat.title && it.artist == stat.artist }
            }
        }.distinctBy { it.id }.take(10)
    }
    // 首页推荐板块（v1.0.91，参考 YumaPlayer）：遗忘收藏 + 近两周常听 + 探索。
    // 首帧先用同种子随机兜底避免推荐栏晚一帧出现，个性化结果在 Default 线程算完替换。
    var recommendSeed by rememberSaveable { mutableIntStateOf(Random.nextInt()) }
    val fallbackRecommended = remember(tracks, recommendSeed) {
        HomeRecommendations.fallback(tracks, recommendSeed)
    }
    var recommendState by remember { mutableStateOf<Pair<Int, HomeRecommendations.Result>?>(null) }
    var previousRecommendedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var previousSeed by remember { mutableIntStateOf(recommendSeed) }
    // 只把「播放次数」变化当成统计变化；播放中每 5 秒增长的 listenMs 不触发重算。
    val recentPlaysKey = remember(recentTopTracks) { recentTopTracks.map { it.localTrackId to it.plays } }
    val allTimePlaysKey = remember(allTimeTopTracks) { allTimeTopTracks.map { it.localTrackId to it.plays } }
    LaunchedEffect(
        tracks,
        favoriteIds,
        recentLocalIds,
        recentPlaysKey,
        allTimePlaysKey,
        lastPlayedDays,
        recommendSeed,
    ) {
        val seedChanged = recommendSeed != previousSeed
        val previous = if (seedChanged) previousRecommendedIds else emptySet()
        val result = withContext(Dispatchers.Default) {
            HomeRecommendations.recommend(
                tracks = tracks,
                favoriteIds = favoriteIds,
                recentLocalIds = recentLocalIds,
                recentTopTracks = recentTopTracks,
                allTimeTopTracks = allTimeTopTracks,
                lastPlayedDays = lastPlayedDays,
                nowMillis = System.currentTimeMillis(),
                seed = recommendSeed,
                previousIds = previous,
            )
        }
        recommendState = recommendSeed to result
        previousRecommendedIds = result.tracks.map { it.id }.toSet()
        previousSeed = recommendSeed
    }
    val currentRecommendation = recommendState?.takeIf { it.first == recommendSeed }?.second
    val recommended = currentRecommendation?.tracks ?: fallbackRecommended
    val recommendationPersonalized = currentRecommendation?.personalized ?: false
    val recommendPager = rememberPagerState(pageCount = { recommended.size })
    LaunchedEffect(recommendSeed, recommended.size) {
        if (recommended.isNotEmpty()) recommendPager.scrollToPage(0)
    }

    LazyColumn(
        state = listState,
        contentPadding = contentPadding,
        modifier = Modifier.fillMaxSize(),
    ) {
        if (isScanning) {
            item(key = "scan") {
                Text(
                    text = "正在扫描本地音乐…",
                    fontSize = 12.sp,
                    color = colors.onBackgroundVariant,
                    modifier = Modifier.padding(horizontal = sectionMargin, vertical = 6.dp),
                )
            }
        }

        if (empty) {
            item(key = "library-empty") {
                EmptyLibraryCard(
                    isScanning = isScanning,
                    onScan = onRequestPermission,
                    onOpenDiscover = onOpenDiscover,
                    modifier = Modifier.padding(horizontal = sectionMargin, vertical = 10.dp),
                )
            }
            return@LazyColumn
        }

        // ---------- 为你推荐（v1.0.68，参考 Melox 首页推荐） ----------
        if (recommended.isNotEmpty()) {
            item(key = "recommend-header") {
                SectionHeader(
                    title = "为你推荐",
                    subtitle = if (recommendationPersonalized) {
                        "按收藏与最近常听挑的 ${recommended.size} 首"
                    } else {
                        "从曲库随机挑的 ${recommended.size} 首"
                    },
                    action = "换一批",
                    onAction = { recommendSeed = Random.nextInt() },
                    horizontalPadding = sectionMargin,
                )
            }
            item(key = "recommend-rail") {
                HorizontalPager(
                    state = recommendPager,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(232.dp),
                    pageSize = PageSize.Fixed(184.dp),
                    contentPadding = PaddingValues(horizontal = sectionMargin),
                    pageSpacing = 12.dp,
                    beyondViewportPageCount = 1,
                    key = { recommended[it].id },
                ) { page ->
                    val track = recommended[page]
                    RecommendationCard(
                        track = track,
                        onClick = { onTrackOpen(track) },
                        onLongClick = { onTrackLongPress(track) },
                    )
                }
            }
        }

        // ---------- 最近在听（空组连同标题与间距一起省略，播放后自动出现） ----------
        if (recent.isNotEmpty()) {
            item(key = "recent-header") {
                SectionHeader(
                    title = "最近在听",
                    action = if (tracks.isNotEmpty()) "查看全部" else null,
                    onAction = onOpenAllMusic,
                    horizontalPadding = sectionMargin,
                )
            }
            if (adaptive.wideCoverGrid) {
                item(key = "recent-grid") {
                    AdaptiveMultiColumn(
                        items = recent.take(12),
                        columns = adaptive.gridColumns,
                        horizontalPadding = adaptive.pageMargin,
                        cellMaxWidthDp = AdaptiveLayout.CoverCellMaxWidthDp,
                        verticalSpacing = 14.dp,
                        modifier = Modifier.padding(vertical = 4.dp),
                    ) { track ->
                        HomeTrackCard(
                            track = track,
                            subtitle = onlineSourceLabel(track)?.let { "${track.artist} · $it" } ?: track.artist,
                            onClick = { onTrackOpen(track) },
                            onLongClick = { onTrackLongPress(track) },
                            fillWidth = true,
                        )
                    }
                }
            } else {
                item(key = "recent-rail") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = Insets.page),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(recent.take(12), key = { "recent-${it.id}" }) { track ->
                            val sourceLabel = onlineSourceLabel(track)
                            HomeTrackCard(
                                track = track,
                                subtitle = if (sourceLabel != null) {
                                    "${track.artist} · $sourceLabel"
                                } else {
                                    track.artist
                                },
                                onClick = { onTrackOpen(track) },
                                onLongClick = { onTrackLongPress(track) },
                            )
                        }
                    }
                }
            }
        }

        // ---------- 听得最多 ----------
        if (topTracks.isNotEmpty()) {
            item(key = "top-header") {
                SectionHeader(
                    title = "听得最多",
                    action = "听歌统计",
                    onAction = onOpenListeningStats,
                    horizontalPadding = sectionMargin,
                )
            }
            if (adaptive.wideCoverGrid) {
                item(key = "top-grid") {
                    AdaptiveMultiColumn(
                        items = topTracks,
                        columns = adaptive.gridColumns,
                        horizontalPadding = adaptive.pageMargin,
                        cellMaxWidthDp = AdaptiveLayout.CoverCellMaxWidthDp,
                        verticalSpacing = 14.dp,
                        modifier = Modifier.padding(vertical = 4.dp),
                    ) { track ->
                        val stat = mostPlayed.firstOrNull {
                            it.localTrackId == track.id || (it.title == track.title && it.artist == track.artist)
                        }
                        HomeTrackCard(
                            track = track,
                            subtitle = stat?.let { "${it.plays} 次" } ?: track.artist,
                            onClick = { onTrackOpen(track) },
                            onLongClick = { onTrackLongPress(track) },
                            fillWidth = true,
                        )
                    }
                }
            } else {
                item(key = "top-rail") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = Insets.page),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(topTracks, key = { "top-${it.id}" }) { track ->
                            val stat = mostPlayed.firstOrNull {
                                it.localTrackId == track.id || (it.title == track.title && it.artist == track.artist)
                            }
                            HomeTrackCard(
                                track = track,
                                subtitle = stat?.let { "${it.plays} 次" } ?: track.artist,
                                onClick = { onTrackOpen(track) },
                                onLongClick = { onTrackLongPress(track) },
                            )
                        }
                    }
                }
            }
        }

        // ---------- 听歌统计摘要 ----------
        item(key = "stats-card") {
            StatsSummaryCard(
                stats = weekStats,
                onClick = onOpenListeningStats,
                modifier = Modifier
                    .padding(horizontal = sectionMargin)
                    .padding(top = 14.dp),
            )
        }

        // ---------- 最近添加 ----------
        if (recentAdded.isNotEmpty()) {
            item(key = "added-header") {
                SectionHeader(
                    title = "最近添加",
                    action = "全部音乐",
                    onAction = onOpenAllMusic,
                    horizontalPadding = sectionMargin,
                )
            }
            if (adaptive.wideCoverGrid) {
                item(key = "added-grid") {
                    AdaptiveMultiColumn(
                        items = recentAdded,
                        columns = adaptive.gridColumns,
                        horizontalPadding = adaptive.pageMargin,
                        cellMaxWidthDp = AdaptiveLayout.CoverCellMaxWidthDp,
                        verticalSpacing = 14.dp,
                        modifier = Modifier.padding(vertical = 4.dp),
                    ) { track ->
                        HomeTrackCard(
                            track = track,
                            subtitle = track.artist,
                            onClick = { onTrackOpen(track) },
                            onLongClick = { onTrackLongPress(track) },
                            fillWidth = true,
                        )
                    }
                }
            } else {
                item(key = "added-rail") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = Insets.page),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(recentAdded, key = { "added-${it.id}" }) { track ->
                            HomeTrackCard(
                                track = track,
                                subtitle = track.artist,
                                onClick = { onTrackOpen(track) },
                                onLongClick = { onTrackLongPress(track) },
                            )
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    subtitle: String? = null,
    action: String? = null,
    onAction: () -> Unit = {},
    horizontalPadding: Dp = Insets.page,
) {
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding)
            .padding(top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MiuixTheme.textStyles.subtitle,
                color = colors.onBackgroundVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = colors.onBackgroundVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        if (action != null) {
            TextButton(
                text = "$action ›",
                onClick = onAction,
                minWidth = 0.dp,
                minHeight = 48.dp,
                cornerRadius = 8.dp,
                insideMargin = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                colors = ButtonDefaults.textButtonColorsPrimary(),
                textStyle = TextStyle(fontSize = 12.5.sp),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecommendationCard(
    track: Track,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val art = rememberAlbumArt(track.albumId, track.path, track.coverUrl.ifBlank { track.matchedCoverUrl }, overrideCover = CoverOverrideStore.overrideOf(track))
    Box(
        Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(22.dp))
            .background(colors.surfaceVariant)
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                },
            ),
    ) {
        if (art != null) {
            Image(
                bitmap = art,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Music),
                    contentDescription = null,
                    modifier = Modifier.size(46.dp),
                    tint = colors.onBackgroundVariant.copy(alpha = 0.35f),
                )
            }
        }
        Box(
            Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.42f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.80f),
                    ),
                ),
        )
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(14.dp),
        ) {
            Text(
                text = track.title,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = track.artist,
                fontSize = 11.5.sp,
                color = Color.White.copy(alpha = 0.76f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
/** 在线曲目返回来源平台中文名；本地曲目返回 null。 */
private fun onlineSourceLabel(track: Track): String? {
    if (track.onlineSource.isBlank()) return null
    return Source.entries.firstOrNull { it.name == track.onlineSource }?.label ?: track.onlineSource
}

@Composable
private fun HomeTrackCard(
    track: Track,
    subtitle: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    fillWidth: Boolean = false,
) {
    val colors = MiuixTheme.colorScheme
    val art = rememberAlbumArt(track.albumId, track.path, track.coverUrl.ifBlank { track.matchedCoverUrl }, overrideCover = CoverOverrideStore.overrideOf(track))
    Column(
        modifier = (if (fillWidth) Modifier.fillMaxWidth() else Modifier.width(108.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Box(
            modifier = (if (fillWidth) Modifier.fillMaxWidth().aspectRatio(1f) else Modifier.size(108.dp))
                .clip(RoundedCornerShape(14.dp))
                .background(colors.surfaceVariant),
        ) {
            if (art != null) {
                Image(
                    bitmap = art,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Music),
                        contentDescription = null,
                        modifier = Modifier.size(28.dp),
                        tint = colors.onBackgroundVariant.copy(alpha = 0.45f),
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = track.title,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = colors.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = subtitle,
            fontSize = 11.sp,
            color = colors.onBackgroundVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun StatsSummaryCard(
    stats: ListeningStatsStore.PeriodStats,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val bg = colors.surface
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(bg)
            .clickable(onClick = onClick, role = Role.Button)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "本周听歌统计",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onBackground,
                )
                Spacer(Modifier.height(2.dp))
                if (stats.listenMs <= 0L) {
                    Text(
                        text = "还没有听歌记录 · 播放几首歌后自动统计",
                        fontSize = 12.sp,
                        color = colors.onBackgroundVariant,
                    )
                } else {
                    Text(
                        text = "${formatListenMinutes(stats.listenMs)} · ${stats.plays} 次 · ${stats.activeDays} 天有听歌",
                        fontSize = 12.sp,
                        color = colors.onBackgroundVariant,
                    )
                }
            }
            Text("详情 ›", fontSize = 12.5.sp, color = colors.primary)
        }
        if (stats.listenMs > 0L) {
            Spacer(Modifier.height(12.dp))
            val max = stats.daily.maxOfOrNull { it.second }?.coerceAtLeast(1L) ?: 1L
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(46.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                stats.daily.forEach { (day, ms) ->
                    val ratio = (ms.toFloat() / max.toFloat()).coerceIn(0.05f, 1f)
                    Column(
                        Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Bottom,
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height((36f * ratio).dp.coerceAtLeast(3.dp))
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (ms > 0L) colors.primary.copy(alpha = 0.72f) else colors.onBackground.copy(alpha = 0.08f)),
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = (day % 100).toString().padStart(2, '0'),
                            fontSize = 9.sp,
                            color = colors.onBackgroundVariant.copy(alpha = 0.7f),
                        )
                    }
                }
            }
            val top = stats.topTracks.firstOrNull()
            if (top != null) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "最常听：${top.title} · ${top.artist}",
                    fontSize = 12.sp,
                    color = colors.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun EmptyLibraryCard(
    isScanning: Boolean,
    onScan: () -> Unit,
    onOpenDiscover: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(colors.surface)
            .padding(horizontal = 18.dp, vertical = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(colors.primary.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Music),
                contentDescription = null,
                modifier = Modifier.size(28.dp),
                tint = colors.primary,
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = if (isScanning) "正在扫描本地音乐…" else "本地曲库还是空的",
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.onBackground,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "授权后扫描手机里的音频文件，或者去「发现」在线搜歌",
            fontSize = 12.sp,
            color = colors.onBackgroundVariant,
        )
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SoftButton(text = "扫描本地音乐", onClick = onScan, filled = true)
            SoftButton(text = "去发现看看", onClick = onOpenDiscover)
        }
    }
}

private fun formatListenMinutes(ms: Long): String {
    if (ms <= 0L) return "0 分钟"
    val minutes = ms / 60_000L
    if (minutes < 60) return "$minutes 分钟"
    val hours = minutes / 60
    val rest = minutes % 60
    return if (rest == 0L) "$hours 小时" else "$hours 小时 $rest 分钟"
}
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TrackRow(
    track: Track,
    onLongPress: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    playing: Boolean = false,
    selectable: Boolean = false,
    selected: Boolean = false,
) {
    val colors = MiuixTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .combinedClickable(
                interactionSource = interaction,
                onClick = onClick,
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongPress()
                },
            )
            .fillMaxWidth()
            .padding(horizontal = Insets.page)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selectable) {
            Box(
                modifier = Modifier
                    .padding(end = 10.dp)
                    .size(20.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        if (selected) colors.primary else colors.primary.copy(alpha = 0.10f),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    Text(
                        text = "✓",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.surface,
                    )
                }
            }
        }
        val art = rememberAlbumArt(track.albumId, track.path, track.coverUrl, track.matchedCoverUrl, overrideCover = CoverOverrideStore.overrideOf(track))
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(13.dp))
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

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = track.title,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (playing) colors.primary else colors.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(1.dp))
            Text(
                text = track.artist,
                fontSize = 12.5.sp,
                color = colors.onBackgroundVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(Modifier.width(12.dp))

        if (playing) {
            Row(
                modifier = Modifier.padding(end = 8.dp),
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
            text = formatDuration(track.durationMs),
            fontSize = 12.sp,
            color = colors.onBackgroundVariant,
        )
    }
}

private fun formatDuration(ms: Long): String {
    val totalSeconds = ms / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return "%d:%02d".format(minutes, seconds)
}
