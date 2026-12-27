package com.re.music.feature.library

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.data.Track
import com.re.music.data.online.MyPlaylistStore
import com.re.music.data.online.OnlineFavorite
import com.re.music.data.online.Source
import com.re.music.data.track.CoverOverrideStore
import com.re.music.feature.online.QqPlaylistRow
import com.re.music.ui.design.AdaptiveMultiColumn
import com.re.music.ui.design.Insets
import com.re.music.ui.design.UiStylePrefs
import com.re.music.ui.design.rememberAdaptiveLayoutInfo
import com.re.music.ui.shell.rememberAlbumArt
import com.re.music.ui.shell.rememberRemoteArt
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Download
import top.yukonga.miuix.kmp.icon.symbol.Folder
import top.yukonga.miuix.kmp.icon.symbol.Music1
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 「我的」页（v1.0.69）。
 *
 * 顶部账号卡片（已登录 QQ 时显示 QQ 头像）与「全部音乐」大卡；
 * 收藏与歌单直接平铺在本页，各只展示一部分（收藏取前 3 条、歌单取前 4 条），
 * 右上角箭头点开完整二级页；收藏分区在歌单分区上方。
 * 文件夹 / 下载收在下方两宫格。
 */
@Composable
fun MyPage(
    actions: MyPageCallbacks,
    
    listState: LazyListState,
    
    contentPadding: PaddingValues,
    
    trackCount: Int,
    
    totalDurationMs: Long,
    
    accountSummary: String,
    
    folderCount: Int,
    
    downloadActive: Int,
    
    downloadDone: Int,
    
    accountAvatarUrl: String? = null,
    
    localFavorites: List<Track> = emptyList(),
    
    onlineFavorites: List<OnlineFavorite> = emptyList(),
    
    playlists: List<MyPlaylistStore.Entry> = emptyList(),
) {
    val colors = MiuixTheme.colorScheme
    var favTab by rememberSaveable { mutableIntStateOf(0) }
    var playlistTab by rememberSaveable { mutableIntStateOf(0) }
    val selfPlaylists = remember(playlists) {
        playlists.filter { it.origin != MyPlaylistStore.Origin.FAVORITE }
    }
    val favoritePlaylists = remember(playlists) {
        playlists.filter { it.origin == MyPlaylistStore.Origin.FAVORITE }
    }
    val currentPlaylists = if (playlistTab == 0) selfPlaylists else favoritePlaylists
    val adaptive = rememberAdaptiveLayoutInfo()
    // 单列（手机竖屏）保持 Insets.page 不变；多列或平板列表改用断点页边距（平板 64dp / 手机横屏 16dp）
    val listHeaderMargin = if (adaptive.listColumns > 1 || adaptive.tablet) adaptive.pageMargin else Insets.page

    LazyColumn(
        state = listState,
        contentPadding = contentPadding,
        modifier = Modifier.fillMaxSize(),
    ) {
        // 账号卡在最上，接着是文件夹 / 下载两宫格，再往下是全部音乐大卡
        item(key = "my-account") {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Insets.page)
                    .padding(top = 8.dp),
            ) {
                MyAccountCard(accountSummary, accountAvatarUrl, actions.onOpenAccounts)
            }
        }
        item(key = "my-grid") {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Insets.page)
                    .padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MyGridCard(
                    title = "文件夹",
                    subtitle = if (folderCount > 0) "$folderCount 个目录" else "按目录浏览",
                    icon = rememberSymbolPainter(MiuixIcons.Symbol.Folder),
                    modifier = Modifier.weight(1f),
                    onClick = actions.onOpenFolders,
                )
                MyGridCard(
                    title = "下载",
                    subtitle = if (downloadActive > 0) "$downloadActive 个进行中 · $downloadDone 首已下载"
                    else "$downloadDone 首已下载",
                    icon = rememberSymbolPainter(MiuixIcons.Symbol.Download),
                    modifier = Modifier.weight(1f),
                    onClick = actions.onOpenDownloads,
                )
            }
        }
        item(key = "my-allmusic") {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Insets.page)
                    .padding(top = 12.dp),
            ) {
                AllMusicCard(
                    trackCount = trackCount,
                    totalDurationMs = totalDurationMs,
                    onOpen = actions.onOpenAllMusic,
                    onPlayAll = actions.onPlayAll,
                    onShuffleAll = actions.onShuffleAll,
                )
            }
        }

        item(key = "my-dup-taxonomy-grid") {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Insets.page)
                    .padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MyGridCard(
                    title = "歌曲去重",
                    subtitle = "重复文件安全清理",
                    icon = rememberSymbolPainter(MiuixIcons.Symbol.Delete),
                    modifier = Modifier.weight(1f),
                    onClick = actions.onOpenDuplicates,
                )
                MyGridCard(
                    title = "专辑歌手",
                    subtitle = "合并与拆分浏览",
                    icon = rememberSymbolPainter(MiuixIcons.Symbol.Music1),
                    modifier = Modifier.weight(1f),
                    onClick = actions.onOpenTaxonomy,
                )
            }
        }

        // ---------- 收藏（半展开，位于歌单上方） ----------
        item(key = "fav-header") {
            ExpandableTabsHeader(
                tabs = listOf(
                    "本地收藏" to localFavorites.size,
                    "网络收藏" to onlineFavorites.size,
                ),
                selected = favTab,
                onSelect = { favTab = it },
                onExpand = { actions.onOpenFavoritesTab(favTab) },
                horizontalPadding = listHeaderMargin,
            )
        }
        if (favTab == 0) {
            if (localFavorites.isEmpty()) {
                item(key = "fav-empty-local") {
                    SectionEmptyHint(
                        text = "还没有本地收藏，长按歌曲可加入收藏",
                        onClick = { actions.onOpenFavoritesTab(0) },
                    )
                }
            } else if (adaptive.listColumns > 1) {
                item(key = "fav-local-multi") {
                    AdaptiveMultiColumn(
                        items = localFavorites.take(3),
                        columns = adaptive.listColumns,
                        horizontalPadding = adaptive.pageMargin,
                        verticalSpacing = 2.dp,
                    ) { track ->
                        FavoriteTrackPreviewRow(
                            track = track,
                            onClick = { actions.onOpenFavoriteTrack(track) },
                            horizontalPadding = 0.dp,
                            coverSize = 52.dp,
                        )
                    }
                }
            } else {
                items(
                    localFavorites.take(3),
                    key = { "fav-local-${it.id}" },
                ) { track ->
                    FavoriteTrackPreviewRow(
                        track = track,
                        onClick = { actions.onOpenFavoriteTrack(track) },
                    )
                }
            }
        } else {
            if (onlineFavorites.isEmpty()) {
                item(key = "fav-empty-online") {
                    SectionEmptyHint(
                        text = "还没有网络收藏，去搜索页点 ♥ 收藏",
                        onClick = { actions.onOpenFavoritesTab(1) },
                    )
                }
            } else if (adaptive.listColumns > 1) {
                item(key = "fav-online-multi") {
                    AdaptiveMultiColumn(
                        items = onlineFavorites.take(3),
                        columns = adaptive.listColumns,
                        horizontalPadding = adaptive.pageMargin,
                        verticalSpacing = 2.dp,
                    ) { fav ->
                        OnlineFavoritePreviewRow(
                            fav = fav,
                            onClick = { actions.onOpenOnlineFavorite(fav) },
                            horizontalPadding = 0.dp,
                            coverSize = 52.dp,
                        )
                    }
                }
            } else {
                items(
                    onlineFavorites.take(3),
                    key = { "fav-online-${it.key}" },
                ) { fav ->
                    OnlineFavoritePreviewRow(
                        fav = fav,
                        onClick = { actions.onOpenOnlineFavorite(fav) },
                    )
                }
            }
        }

        item(key = "my-local-playlists-entry") {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Insets.page)
                    .padding(top = 10.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.surfaceVariant)
                    .clickable { actions.onOpenLocalPlaylists() }
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(text = "本地自建歌单", fontSize = 14.sp, color = colors.onSurface, fontWeight = FontWeight.Medium)
                    Text(text = "离线快照 · 拖拽排序 · JSON / m3u8 导入导出", fontSize = 11.5.sp, color = colors.onBackgroundVariant)
                }
                Text(text = "›", fontSize = 18.sp, color = colors.primary)
            }
        }

        // ---------- 歌单（半展开，直接平铺） ----------
        item(key = "playlist-header") {
            ExpandableTabsHeader(
                tabs = listOf(
                    "自建歌单" to selfPlaylists.size,
                    "收藏歌单" to favoritePlaylists.size,
                ),
                selected = playlistTab,
                onSelect = { playlistTab = it },
                onExpand = { actions.onOpenMyPlaylistsTab(playlistTab) },
                showPlus = true,
                onPlus = actions.onOpenImportPlaylist,
                horizontalPadding = listHeaderMargin,
            )
        }
        if (currentPlaylists.isEmpty()) {
            item(key = "playlist-empty-$playlistTab") {
                SectionEmptyHint(
                    text = if (playlistTab == 0) "还没有歌单，登录账号同步或点 ＋ 导入"
                    else "QQ 收藏歌单需在同步设置里主动开启",
                    onClick = { actions.onOpenMyPlaylistsTab(playlistTab) },
                )
            }
        } else if (adaptive.listColumns > 1) {
            item(key = "mypl-multi-$playlistTab") {
                AdaptiveMultiColumn(
                    items = currentPlaylists.take(4),
                    columns = adaptive.listColumns,
                    horizontalPadding = adaptive.pageMargin,
                    verticalSpacing = 4.dp,
                ) { entry ->
                    QqPlaylistRow(
                        entry = entry,
                        onClick = { actions.onOpenPlaylist(entry.source, entry.id) },
                        horizontalPadding = 0.dp,
                        coverSize = 56.dp,
                    )
                }
            }
        } else {
            items(
                currentPlaylists.take(4),
                key = { "mypl-${it.origin.name}-${it.key}" },
            ) { entry ->
                QqPlaylistRow(
                    entry = entry,
                    onClick = { actions.onOpenPlaylist(entry.source, entry.id) },
                )
            }
        }

        item(key = "my-bottom-spacer") {
            Spacer(Modifier.height(24.dp))
        }
    }
}
/**
 * 「我的」页回调集合：只封装纯函数回调、不封装易变业务状态。
 *  * 调用方每次组合自然创建新实例，语义与原逐个 lambda 参数完全一致。
 */
class MyPageCallbacks(
    val onOpenAccounts: () -> Unit,
    val onOpenAllMusic: () -> Unit,
    val onOpenDuplicates: () -> Unit = {},
    val onOpenTaxonomy: () -> Unit = {},
    val onOpenFolders: () -> Unit,
    val onOpenFavoritesTab: (Int) -> Unit = {},
    val onOpenMyPlaylistsTab: (Int) -> Unit = {},
    val onOpenLocalPlaylists: () -> Unit = {},
    val onOpenImportPlaylist: () -> Unit = {},
    val onOpenFavoriteTrack: (Track) -> Unit = {},
    val onOpenOnlineFavorite: (OnlineFavorite) -> Unit = {},
    val onOpenPlaylist: (Source, String) -> Unit = { _, _ -> },
    val onOpenDownloads: () -> Unit,
    val onPlayAll: () -> Unit = {},
    val onShuffleAll: () -> Unit = {},
)


/**
 * 「收藏 / 歌单」分区页头：左侧是 QQ 音乐同款页签（选中项加粗放大 + 数量），
 * 右侧可选 ＋ 以及展开完整二级页的箭头。
 */
@Composable
private fun ExpandableTabsHeader(
    tabs: List<Pair<String, Int>>,
    selected: Int,
    onSelect: (Int) -> Unit,
    onExpand: () -> Unit,
    showPlus: Boolean = false,
    onPlus: () -> Unit = {},
    horizontalPadding: Dp = Insets.page,
) {
    val colors = MiuixTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding)
            .padding(top = 18.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEachIndexed { index, (label, count) ->
            PreviewTab(
                label = label,
                count = count,
                selected = selected == index,
                onClick = { onSelect(index) },
            )
            if (index != tabs.lastIndex) Spacer(Modifier.width(14.dp))
        }
        Spacer(Modifier.weight(1f))
        if (showPlus) {
            Box(
                Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onPlus),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "＋",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Light,
                    color = colors.onBackground,
                )
            }
        }
        Box(
            Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onExpand),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "›",
                fontSize = 25.sp,
                color = colors.onBackgroundVariant,
            )
        }
    }
}

@Composable
private fun PreviewTab(
    label: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Row(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 7.dp, horizontal = 1.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Text(
            text = label,
            fontSize = if (selected) 18.sp else 15.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = if (selected) colors.onBackground else colors.onBackgroundVariant.copy(alpha = 0.78f),
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = count.toString(),
            fontSize = if (selected) 13.sp else 12.sp,
            color = if (selected) colors.onBackground.copy(alpha = 0.58f)
            else colors.onBackgroundVariant.copy(alpha = 0.62f),
            modifier = Modifier.padding(bottom = 2.dp),
        )
    }
}

@Composable
private fun SectionEmptyHint(text: String, onClick: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = Insets.page, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            fontSize = 12.5.sp,
            color = colors.onBackgroundVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "查看 ›",
            fontSize = 12.5.sp,
            color = colors.primary,
        )
    }
}

@Composable
private fun FavoriteTrackPreviewRow(
    track: Track,
    onClick: () -> Unit,
    horizontalPadding: Dp = Insets.page,
    coverSize: Dp = 64.dp,
) {
    val colors = MiuixTheme.colorScheme
    val art = rememberAlbumArt(track.albumId, track.path, track.coverUrl.ifBlank { track.matchedCoverUrl }, overrideCover = CoverOverrideStore.overrideOf(track))
    PreviewTrackRow(
        title = track.title,
        subtitle = listOf(track.artist, track.album).filter { it.isNotBlank() }.joinToString(" · "),
        art = art,
        fallbackTint = colors.onBackgroundVariant.copy(alpha = 0.4f),
        onClick = onClick,
        horizontalPadding = horizontalPadding,
        coverSize = coverSize,
    )
}

@Composable
private fun OnlineFavoritePreviewRow(
    fav: OnlineFavorite,
    onClick: () -> Unit,
    horizontalPadding: Dp = Insets.page,
    coverSize: Dp = 64.dp,
) {
    val colors = MiuixTheme.colorScheme
    val art = rememberAlbumArt(0L, "", fav.coverUrl, fav.coverUrl, overrideCover = CoverOverrideStore.overrideOfOnline(fav.source, fav.id))
    PreviewTrackRow(
        title = fav.title.ifBlank { "未知歌曲" },
        subtitle = listOf(fav.artist, fav.album).filter { it.isNotBlank() }.joinToString(" · ")
            .ifBlank { fav.source },
        art = art,
        fallbackTint = colors.onBackgroundVariant.copy(alpha = 0.4f),
        onClick = onClick,
        horizontalPadding = horizontalPadding,
        coverSize = coverSize,
    )
}

@Composable
private fun PreviewTrackRow(
    title: String,
    subtitle: String,
    art: androidx.compose.ui.graphics.ImageBitmap?,
    fallbackTint: Color,
    onClick: () -> Unit,
    horizontalPadding: Dp = Insets.page,
    coverSize: Dp = 64.dp,
) {
    val colors = MiuixTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = horizontalPadding, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(coverSize)
                .clip(RoundedCornerShape(15.dp))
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
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Music1),
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                        tint = fallbackTint,
                    )
                }
            }
            PlayCornerBadge(Modifier.align(Alignment.BottomEnd))
        }
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = subtitle,
                fontSize = 12.sp,
                color = colors.onBackgroundVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PlayCornerBadge(modifier: Modifier = Modifier) {
    Box(
        modifier
            .padding(6.dp)
            .size(21.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.32f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = rememberSymbolPainter(MiuixIcons.Symbol.Play),
            contentDescription = null,
            modifier = Modifier.size(11.dp),
            tint = Color.White,
        )
    }
}

@Composable
private fun MyAccountCard(summary: String, avatarUrl: String?, onClick: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    val avatar = rememberRemoteArt(avatarUrl.orEmpty())
    MyCardSurface(onClick = onClick, cornerRadius = 20.dp) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(colors.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                if (avatar != null) {
                    Image(
                        bitmap = avatar,
                        contentDescription = "QQ 头像",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Text(
                        text = "♪",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.primary,
                    )
                }
            }
            Spacer(Modifier.width(13.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = "账号登录",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = summary,
                    fontSize = 12.sp,
                    color = colors.onBackgroundVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = "管理 ›",
                fontSize = 12.5.sp,
                color = colors.primary,
            )
        }
    }
}

@Composable
private fun AllMusicCard(
    trackCount: Int,
    totalDurationMs: Long,
    onOpen: () -> Unit,
    onPlayAll: () -> Unit,
    onShuffleAll: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    MyCardSurface(onClick = onOpen, cornerRadius = 22.dp) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 15.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.primary.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Music1),
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                        tint = colors.primary,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "全部音乐",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onBackground,
                        maxLines = 1,
                    )
                    Text(
                        text = "$trackCount 首 · ${formatTotalDuration(totalDurationMs)}",
                        fontSize = 12.sp,
                        color = colors.onBackgroundVariant,
                        maxLines = 1,
                    )
                }
                Text(
                    text = "›",
                    fontSize = 24.sp,
                    color = colors.onBackgroundVariant,
                )
            }
            if (trackCount > 0) {
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MyActionChip("播放全部", Modifier.weight(1f), onPlayAll)
                    MyActionChip("随机播放", Modifier.weight(1f), onShuffleAll)
                }
            }
        }
    }
}

@Composable
private fun MyActionChip(text: String, modifier: Modifier, onClick: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    Box(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(colors.primary.copy(alpha = 0.12f))
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = colors.primary,
        )
    }
}

@Composable
private fun MyGridCard(
    title: String,
    subtitle: String,
    icon: Painter,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    MyCardSurface(onClick = onClick, cornerRadius = 18.dp, modifier = modifier) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 13.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(colors.primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = icon,
                    contentDescription = null,
                    modifier = Modifier.size(19.dp),
                    tint = colors.primary,
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    fontSize = 11.sp,
                    color = colors.onBackgroundVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun MyCardSurface(
    onClick: () -> Unit,
    cornerRadius: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    if (UiStylePrefs.isMiuix()) {
        Card(
            modifier = modifier.fillMaxWidth(),
            cornerRadius = cornerRadius,
            insideMargin = PaddingValues(0.dp),
            onClick = onClick,
        ) {
            content()
        }
    } else {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(cornerRadius))
                .background(colors.surface)
                .clickable(onClick = onClick),
        ) {
            content()
        }
    }
}

private fun formatTotalDuration(ms: Long): String {
    if (ms <= 0L) return "暂无时长"
    val totalMinutes = ms / 60_000L
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return if (hours > 0) "${hours}小时${minutes}分" else "${minutes}分钟"
}
