package com.re.music.feature.library

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.ui.graphics.painter.Painter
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.data.Track
import com.re.music.data.online.PlaylistHub
import com.re.music.data.online.Source
import androidx.compose.ui.platform.LocalConfiguration
import com.re.music.ui.design.Insets
import com.re.music.ui.design.UiStylePrefs
import com.re.music.ui.design.responsiveCellWidth
import com.re.music.ui.design.responsiveGridColumns
import com.re.music.ui.shell.rememberAlbumArt
import com.re.music.ui.shell.rememberRemoteArt
import kotlin.random.Random
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Favorites
import top.yukonga.miuix.kmp.icon.symbol.Music1
import top.yukonga.miuix.kmp.icon.symbol.NotesFill
import top.yukonga.miuix.kmp.icon.symbol.Playlist
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.TopDownloads
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

/**
 * 曲库首页（v0.15.11，仿参考稿 home 结构，顶栏/底栏仍用 Miuix 外壳）。
 *
 * 结构：折叠搜索条 → 猜你喜欢横向卡 → 发现入口（每日 30 首 / 全部歌曲 / 我喜欢 / 文件夹）。
 * 全部歌曲与全部专辑都移进二级页（[AllSongsPage]），首页只留推荐与入口。
 * 搜索条跟着大标题一起折：上滑 28dp 内高度与透明度收到 0，顶栏右侧搜索图标同时淡入。
 */
@Composable
fun LibraryPage(
    tracks: List<Track>,
    listState: LazyListState,
    contentPadding: PaddingValues,
    collapse: Float = 0f,
    isScanning: Boolean = false,
    onRequestPermission: () -> Unit = {},
    onTrackLongPress: (Track) -> Unit = {},
    onTrackOpen: (Track) -> Unit = {},
    onOpenSearch: () -> Unit = {},
    onOpenAllSongs: () -> Unit = {},
    /** 「我的歌单」入口（v0.15.47）：账号同步 + 导入的歌单都收在这里。 */
    onOpenMyPlaylists: () -> Unit = {},
    /** 入口卡副标题用；0 表示还没有，文案改成提示去登录/导入。 */
    myPlaylistCount: Int = 0,
    onOpenDiscover: () -> Unit = {},
    /** 排行榜 / 网络歌单：从设置页挪到首页（设置里放这些入口不合直觉，v1.0.9）。 */
    onOpenCharts: () -> Unit = {},
    onOpenPlaylists: () -> Unit = {},
    onOpenFavorites: () -> Unit = {},
    /** 本地收藏入口（v1.0.64：本地/在线收藏分开两个入口）。 */
    localFavoriteCount: Int = 0,
    onlineFavoriteCount: Int = 0,
    onOpenLocalFavorites: () -> Unit = onOpenFavorites,
    onOpenOnlineFavorites: () -> Unit = onOpenFavorites,
    onOpenPlaylist: (Source, String) -> Unit = { _, _ -> },
    onPlayTracks: (List<Track>, Int) -> Unit = { _, _ -> },
    recent: List<Track> = emptyList(),
) {
    // 曲库空的时候**不再整页替换**：以前直接 return 一个「这里还没有音乐」的引导页，
    // 结果连网络歌单、我的歌单、发现入口一起被吃掉了 —— 本地没歌的人等于用不了在线部分。
    // 现在只把「需要本地曲目的卡片」（猜你喜欢 / 每日 30 首 / 全部歌曲 / 最近在听）收起，
    // 顶部换成一张空库引导卡，其余在线功能照常显示。
    val empty = tracks.isEmpty()

    val colors = MiuixTheme.colorScheme

    // lab28：卡片宽度按 Melox 的响应式栅格算（最小 160dp、最少 2 列、竖屏最多 3 列）。
    // 411dp 宽的机器上排 2 列大字卡 —— 与之前写死 112dp（能排 3 张半）是两种观感。
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val gridColumns = responsiveGridColumns(screenWidthDp, Insets.page * 2)
    // v1.0.22：横向条（猜你喜欢 / 网络歌单）**比曲库栅格多排一列**。
    // 这两个区块只是入口预览，按 2 列算出来 179dp 的大封面，两排加起来要占掉半屏多，
    // 一屏只能看到「猜你喜欢」和半截「网络歌单」。多排一列后 411dp 上约 116dp/张，
    // 一屏三张 + 第四张露个边（暗示可横滑），标题和歌手名仍然放得下。
    val railColumns = (gridColumns + 1).coerceAtLeast(3)
    val homeCardWidth = responsiveCellWidth(screenWidthDp, Insets.page * 2, railColumns)

    // 猜你喜欢：本次会话内固定的随机挑选，换个曲库就重挑。
    // key 用 tracks.size 而不是 tracks：元数据回填会不停换掉列表引用，
    // 用 tracks 当 key 等于每回填一首就白洗一遍整个曲库（几百首 × 几十次）。
    val picks = remember(tracks.size) {
        if (tracks.size <= 10) tracks else tracks.shuffled(Random(tracks.size.toLong())).take(10)
    }
    // 每日 30 首：按自然日换一批，同一天反复打开是同一组
    val daily = remember(tracks.size) {
        val daySeed = System.currentTimeMillis() / 86_400_000L
        if (tracks.size <= 30) tracks else tracks.shuffled(Random(daySeed)).take(30)
    }

    // 网络歌单：三平台各取几条热门，拉不到就整块不显示（不摆空卡片）
    var netLists by remember { mutableStateOf<List<PlaylistHub.ListRef>>(emptyList()) }
    LaunchedEffect(Unit) {
        val merged = buildList {
            listOf(Source.NETEASE, Source.QQ, Source.KUGOU).forEach { source ->
                addAll(runCatching { PlaylistHub.recommend(source, 5) }.getOrDefault(emptyList()))
            }
        }
        netLists = merged
    }

    LazyColumn(
        state = listState,
        contentPadding = contentPadding,
        modifier = Modifier
            .fillMaxSize()
            .scrollEndHaptic(),
    ) {
        if (isScanning) {
            item(key = "scan") {
                Text(
                    text = "正在扫描本地音乐…",
                    fontSize = 12.sp,
                    color = colors.onBackgroundVariant,
                    modifier = Modifier.padding(horizontal = Insets.page, vertical = 6.dp),
                )
            }
        }

        item(key = "search") { CollapsingSearchBar(collapse = collapse, onClick = onOpenSearch) }

        if (empty) {
            item(key = "empty-guide") {
                EmptyLibraryCard(
                    isScanning = isScanning,
                    onRequestPermission = onRequestPermission,
                    onOpenSearch = onOpenSearch,
                )
            }
        }

        if (!empty) {
            item(key = "picks-header") { SectionHeader("猜你喜欢", trailing = "换一批") }

            item(key = "picks") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = Insets.page),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(picks, key = { "pick-${it.id}" }) { track ->
                        PickCard(
                            width = homeCardWidth,
                            track = track,
                            onClick = {
                                val index = picks.indexOf(track)
                                onPlayTracks(picks, if (index >= 0) index else 0)
                            },
                            onLongPress = { onTrackLongPress(track) },
                        )
                    }
                }
            }
        }

        if (netLists.isNotEmpty()) {
            item(key = "net-header") {
                SectionHeader("网络歌单", trailing = "更多", onTrailingClick = onOpenDiscover)
            }
            item(key = "net-lists") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = Insets.page),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(netLists, key = { "net-${it.source.name}-${it.id}" }) { ref ->
                        PlaylistMiniCard(
                            width = homeCardWidth,
                            ref = ref,
                            onClick = { onOpenPlaylist(ref.source, ref.id) },
                        )
                    }
                }
            }
        }

        item(key = "discover-header") { SectionHeader("发现") }

        item(key = "entries") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Insets.page),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (empty) {
                        EntryCard(
                            title = "在线搜索",
                            subtitle = "全网找歌，不用本地曲库",
                            icon = rememberSymbolPainter(MiuixIcons.Symbol.Search),
                            modifier = Modifier.weight(1f),
                            onClick = onOpenSearch,
                        )
                        EntryCard(
                            title = "本地收藏",
                            subtitle = "本地 $localFavoriteCount 首",
                            icon = rememberSymbolPainter(MiuixIcons.Symbol.Favorites),
                            modifier = Modifier.weight(1f),
                            onClick = onOpenLocalFavorites,
                        )
                    } else {
                        EntryCard(
                            title = "每日 30 首",
                            subtitle = "今天为你挑了 ${daily.size} 首",
                            icon = rememberSymbolPainter(MiuixIcons.Symbol.Playlist),
                            modifier = Modifier.weight(1f),
                            onClick = { onPlayTracks(daily, 0) },
                        )
                        EntryCard(
                            title = "全部歌曲",
                            subtitle = "${tracks.size} 首 · 可按专辑筛选",
                            icon = rememberSymbolPainter(MiuixIcons.Symbol.Music1),
                            modifier = Modifier.weight(1f),
                            onClick = onOpenAllSongs,
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    EntryCard(
                        title = "本地收藏",
                        subtitle = "$localFavoriteCount 首",
                        icon = rememberSymbolPainter(MiuixIcons.Symbol.Favorites),
                        modifier = Modifier.weight(1f),
                        onClick = onOpenLocalFavorites,
                    )
                    EntryCard(
                        title = "在线收藏",
                        subtitle = "$onlineFavoriteCount 首",
                        icon = rememberSymbolPainter(MiuixIcons.Symbol.Favorites),
                        modifier = Modifier.weight(1f),
                        onClick = onOpenOnlineFavorites,
                    )
                    EntryCard(
                        title = "我的歌单",
                        subtitle = if (myPlaylistCount > 0) "$myPlaylistCount 个" else "登录 / 导入",
                        icon = rememberSymbolPainter(MiuixIcons.Symbol.NotesFill),
                        modifier = Modifier.weight(1f),
                        onClick = onOpenMyPlaylists,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    EntryCard(
                        title = "排行榜",
                        subtitle = "网易云公开榜单",
                        icon = rememberSymbolPainter(MiuixIcons.Symbol.TopDownloads),
                        modifier = Modifier.weight(1f),
                        onClick = onOpenCharts,
                    )
                    EntryCard(
                        title = "网络歌单",
                        subtitle = "各平台歌单与推荐",
                        icon = rememberSymbolPainter(MiuixIcons.Symbol.Playlist),
                        modifier = Modifier.weight(1f),
                        onClick = onOpenPlaylists,
                    )
                }
                Spacer(Modifier.height(16.dp))
            }
        }

        // 最近在听：两列往下排，来自本地播放历史（只记本地曲目）
        if (recent.isNotEmpty()) {
            item(key = "recent-header") { SectionHeader("最近在听") }
            // v-1.0.44：chunked 前先带上下标。原来的写法是每格再 `recent.indexOf(track)`，
            // 每次重组对每格做一次 O(N) 线性扫（最近列表 20 条，量级小，但这是纯冗余）。
            items(
                recent.withIndex().chunked(2),
                key = { row -> "recent-${row.first().value.id}" },
            ) { row ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Insets.page)
                        .padding(bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    row.forEach { (index, track) ->
                        RecentCell(
                            track = track,
                            modifier = Modifier.weight(1f),
                            onClick = { onPlayTracks(recent, index) },
                        )
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

/** 最近在听的小格子：方图 + 歌名 + 歌手，一行两个。 */
@Composable
private fun RecentCell(track: Track, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    val art = rememberAlbumArt(track.albumId, track.path, track.coverUrl, track.matchedCoverUrl)
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surface)
            .clickable(onClick = onClick)
            .padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(10.dp))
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
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.primary,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = track.title,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = track.artist,
                fontSize = 11.sp,
                color = colors.onBackgroundVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 折叠搜索条：高度与透明度跟着 collapse（0→1）收到 0，顶栏图标同一时间淡入。 */
@Composable
private fun CollapsingSearchBar(collapse: Float, onClick: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    val alpha = (1f - collapse * 1.35f).coerceIn(0f, 1f)
    val barHeight = (44f * (1f - collapse) + 0f).dp
    if (barHeight <= 0.dp && alpha <= 0f) return
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Insets.page)
            .padding(top = 4.dp)
            .height(barHeight.coerceAtLeast(0.dp))
            .clip(RoundedCornerShape(22.dp))
            .background(colors.surface.copy(alpha = alpha))
            .clickable(enabled = alpha > 0.2f, onClick = onClick),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Search),
                contentDescription = null,
                modifier = Modifier.size(19.dp),
                tint = colors.onBackgroundVariant.copy(alpha = alpha),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "搜索歌曲、歌手、专辑",
                fontSize = 13.sp,
                color = colors.onBackgroundVariant.copy(alpha = alpha),
            )
        }
    }
}

@Composable
private fun PickCard(
    width: Dp,
    track: Track,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val art = rememberAlbumArt(track.albumId, track.path, track.coverUrl, track.matchedCoverUrl)
    Column(
        modifier = Modifier
            .width(width)
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongPress()
                },
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(15.dp))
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
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.primary,
                )
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            text = track.title,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = track.artist,
            fontSize = 11.5.sp,
            color = colors.onBackgroundVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun EntryCard(
    title: String,
    subtitle: String,
    icon: Painter,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val row: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(colors.primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = icon,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = colors.primary,
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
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
    }
    if (UiStylePrefs.isMiuix()) {
        // Miuix 原生风格：官方 Card（squircle 16dp、按压反馈由 Card 提供）。
        Card(
            modifier = modifier,
            cornerRadius = 16.dp,
            insideMargin = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
            onClick = onClick,
        ) {
            row()
        }
        return
    }
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(colors.surface)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(colors.primary.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = colors.primary,
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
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
}

@Composable
private fun PlaylistMiniCard(width: Dp, ref: PlaylistHub.ListRef, onClick: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    val art = rememberRemoteArt(ref.cover)
    Column(
        modifier = Modifier
            .width(width)
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(15.dp))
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
                    text = ref.name.take(1),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.primary,
                )
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            text = ref.name,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = "${ref.source.label} · ${ref.count} 首",
            fontSize = 11.5.sp,
            color = colors.onBackgroundVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SectionHeader(
    text: String,
    trailing: String? = null,
    onTrailingClick: (() -> Unit)? = null,
) {
    if (UiStylePrefs.isMiuix()) {
        val colors = MiuixTheme.colorScheme
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = text,
                style = MiuixTheme.textStyles.subtitle,
                color = colors.onBackgroundVariant,
                modifier = Modifier.weight(1f),
            )
            if (trailing != null) {
                Text(
                    text = trailing,
                    style = MiuixTheme.textStyles.body2,
                    color = colors.primary,
                    modifier = if (onTrailingClick != null) {
                        Modifier.clickable(onClick = onTrailingClick)
                    } else {
                        Modifier
                    },
                )
            }
        }
        return
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Insets.page, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = MiuixTheme.colorScheme.primary,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) {
            Text(
                text = trailing,
                fontSize = 11.5.sp,
                color = MiuixTheme.colorScheme.onBackgroundVariant,
                modifier = if (onTrailingClick != null) {
                    Modifier.clickable(onClick = onTrailingClick)
                } else {
                    Modifier
                },
            )
        }
    }
}

/** 空曲库时的引导卡：不再整页占满，只占列表最上面一块，下面的在线入口照常留着。 */
@Composable
private fun EmptyLibraryCard(
    isScanning: Boolean,
    onRequestPermission: () -> Unit,
    onOpenSearch: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val body: @Composable () -> Unit = {
        Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(colors.primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Music1),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = colors.primary,
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = if (isScanning) "正在扫描本地音乐…" else "本地曲库还是空的",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (isScanning) {
                        "扫完会自动出现在这里"
                    } else {
                        "扫一遍本地歌曲，或直接用在线搜索找歌"
                    },
                    fontSize = 12.sp,
                    color = colors.onBackgroundVariant,
                    maxLines = 2,
                )
            }
        }
        if (!isScanning) {
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onRequestPermission, modifier = Modifier.weight(1f)) {
                    Text("扫描本地音乐")
                }
                // 次要动作（在线搜索）：Miuix 原生风格走官方 TextButton，Melox 仍用淡主色胶囊
                if (UiStylePrefs.isMiuix()) {
                    TextButton(
                        text = "在线搜索",
                        onClick = onOpenSearch,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(colors.primary.copy(alpha = 0.10f))
                            .clickable(onClick = onOpenSearch),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "在线搜索",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.primary,
                        )
                    }
                }
            }
        }
        }
    }
    if (UiStylePrefs.isMiuix()) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .padding(top = 12.dp, bottom = 6.dp),
            cornerRadius = 16.dp,
            insideMargin = PaddingValues(16.dp),
        ) {
            body()
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Insets.page)
                .padding(top = 12.dp, bottom = 6.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(colors.surface)
                .padding(horizontal = 16.dp, vertical = 16.dp),
        ) {
            body()
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TrackRow(
    track: Track,
    onLongPress: () -> Unit,
    onClick: () -> Unit,
    playing: Boolean = false,
    selectable: Boolean = false,
    selected: Boolean = false,
) {
    val colors = MiuixTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            // indication 走 MiuixTheme 提供的 LocalIndication（onBackground 10% 按压层），
            // 不用自己造 MiuixIndication；长按先震再弹操作表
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
        // lab29：选择模式下的勾选圈（选中为主色实心 + 白勾，未选为 1dp 描边）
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
        val art = rememberAlbumArt(track.albumId, track.path, track.coverUrl, track.matchedCoverUrl)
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
                // lab28：正在播放的那一行标题染成主题色（Melox MusicTrackRow 的同款做法）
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
            // 正在播放：三根小竖条（Melox 行内 playing 指示的简化版，纯绘制、不占宽度）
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


