package com.re.music.feature.library

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.data.Track
import com.re.music.data.online.MyPlaylistStore
import com.re.music.data.online.OnlineFavorite
import com.re.music.data.online.Source
import com.re.music.data.track.CoverOverrideStore
import com.re.music.ui.design.Insets
import com.re.music.ui.design.PlayerGlyphs
import com.re.music.ui.design.Radii
import com.re.music.ui.design.UiStylePrefs
import com.re.music.ui.design.meloxGlass
import com.re.music.ui.design.rememberAdaptiveLayoutInfo
import com.re.music.ui.isInDarkTheme
import com.re.music.ui.shell.rememberAlbumArt
import com.re.music.ui.shell.rememberRemoteArt
import top.yukonga.miuix.kmp.basic.Badge
import top.yukonga.miuix.kmp.basic.BadgedBox
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.TabRowDefaults
import top.yukonga.miuix.kmp.basic.TabRowWithContour
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Download
import top.yukonga.miuix.kmp.icon.symbol.Favorites
import top.yukonga.miuix.kmp.icon.symbol.Folder
import top.yukonga.miuix.kmp.icon.symbol.Music
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.icon.symbol.Playlist
import top.yukonga.miuix.kmp.icon.symbol.Profile
import top.yukonga.miuix.kmp.icon.symbol.SmartAlbum
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PressFeedbackType

/**
 * 「我的」主页（v1.0.151 按 MIUI X / miuix 原生语言重新设计）。
 *
 * 信息层级自上而下：
 * 1. 账号卡：头像 / 一句话状态 / 官方 ChevronForward 箭头，点击走官方 Sink 按压反馈进账号管理；
 * 2. 全部音乐主卡：大标题与曲库规模/总时长摘要（点进全部音乐）+ 官方实心「播放全部」与次色「随机播放」按钮；
 * 3. 曲库服务四宫格单卡：文件夹 / 下载（带官方 Badge 进行中角标）/ 专辑歌手 / 歌曲去重，主题色单图标 + 柔和砖底，不写解释小字；
 * 4. 收藏卡：官方 TabRowWithContour 分段（本地/网络数量）+ Crossfade 平滑切换 + 卡片包裹的预览行与对齐文字起点的细分隔线；
 * 5. 歌单卡：自建/收藏分段 + 平滑切换 + 底部独立「本地歌单」ArrowPreference（m3u8 / JSON 离线歌单），区分离线与线上歌单。
 *
 * 所有标准控件统一走 miuix 官方组件；卡面在开启「毛玻璃卡片」时自动切换 meloxGlass 材质，其余时候用官方 20dp Card。
 * 保留 [listState] 与 [contentPadding] 契约，顶栏折叠与底部播放胶囊避让由 AppShell 继续驱动。
 */
@Composable
fun MyPage(
    actions: MyPageCallbacks,
    modifier: Modifier = Modifier,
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
    var favTab by rememberSaveable { mutableIntStateOf(0) }
    var playlistTab by rememberSaveable { mutableIntStateOf(0) }
    val selfPlaylists = remember(playlists) {
        playlists.filter { it.origin != MyPlaylistStore.Origin.FAVORITE }
    }
    val favoritePlaylists = remember(playlists) {
        playlists.filter { it.origin == MyPlaylistStore.Origin.FAVORITE }
    }
    val adaptive = rememberAdaptiveLayoutInfo()
    // 手机竖屏展示 4 条预览最匀称；横屏/平板卡片更宽，展示 6 条减少二次跳转。
    val previewLimit = if (adaptive.listColumns > 1) 6 else 4
    val favSelected = favTab.coerceIn(0, 1)
    val playlistSelected = playlistTab.coerceIn(0, 1)
    val colors = MiuixTheme.colorScheme

    LazyColumn(
        state = listState,
        contentPadding = contentPadding,
        modifier = modifier.fillMaxSize(),
    ) {
        item(key = "my-account", contentType = "my_card") {
            MyAccountCard(
                accountSummary = accountSummary,
                avatarUrl = accountAvatarUrl,
                onClick = actions.onOpenAccounts,
                modifier = Modifier.padding(horizontal = Insets.page).padding(top = 2.dp),
            )
        }

        item(key = "my-allmusic", contentType = "my_card") {
            AllMusicHeroCard(
                trackCount = trackCount,
                totalDurationMs = totalDurationMs,
                onOpen = actions.onOpenAllMusic,
                onPlayAll = actions.onPlayAll,
                onShuffleAll = actions.onShuffleAll,
                modifier = Modifier.padding(horizontal = Insets.page).padding(top = Insets.cardGap),
            )
        }

        item(key = "my-quick-tools", contentType = "my_card") {
            MyCard(modifier = Modifier.padding(horizontal = Insets.page).padding(top = Insets.cardGap)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    MyQuickAction(
                        icon = rememberSymbolPainter(MiuixIcons.Symbol.Folder),
                        label = "文件夹",
                        onClick = actions.onOpenFolders,
                        modifier = Modifier.weight(1f),
                    )
                    MyQuickAction(
                        icon = rememberSymbolPainter(MiuixIcons.Symbol.Download),
                        label = "下载",
                        onClick = actions.onOpenDownloads,
                        badgeCount = downloadActive,
                        modifier = Modifier.weight(1f),
                    )
                    MyQuickAction(
                        icon = rememberSymbolPainter(MiuixIcons.Symbol.SmartAlbum),
                        label = "专辑歌手",
                        onClick = actions.onOpenTaxonomy,
                        modifier = Modifier.weight(1f),
                    )
                    MyQuickAction(
                        icon = rememberSymbolPainter(MiuixIcons.Symbol.Delete),
                        label = "歌曲去重",
                        onClick = actions.onOpenDuplicates,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        item(key = "my-favorites", contentType = "my_section") {
            Column(modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
                MySectionHeader(
                    title = "收藏",
                    actions = {
                        IconButton(
                            onClick = { actions.onOpenFavoritesTab(favSelected) },
                            modifier = Modifier.size(32.dp),
                            minWidth = 32.dp,
                            minHeight = 32.dp,
                        ) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.ChevronForward),
                                contentDescription = "查看全部收藏",
                                tint = colors.onSurfaceVariantActions,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    },
                )
                MyCard(modifier = Modifier.padding(horizontal = Insets.page)) {
                    MySegmentedTabs(
                        tabs = listOf("本地 ${localFavorites.size}", "网络 ${onlineFavorites.size}"),
                        selected = favSelected,
                        onSelect = { favTab = it },
                        modifier = Modifier.padding(horizontal = 14.dp).padding(top = 14.dp, bottom = 4.dp),
                    )
                    Crossfade(
                        targetState = favSelected,
                        animationSpec = tween(durationMillis = 220),
                        label = "myFavPreview",
                    ) { tabIndex ->
                        if (tabIndex == 0) {
                            if (localFavorites.isEmpty()) {
                                MyEmptyState(
                                    icon = rememberSymbolPainter(MiuixIcons.Symbol.Favorites),
                                    text = "还没有本地收藏",
                                    actionText = "查看收藏",
                                    onClick = { actions.onOpenFavoritesTab(0) },
                                )
                            } else {
                                val shown = localFavorites.take(previewLimit)
                                Column(modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 6.dp)) {
                                    shown.forEachIndexed { index, track ->
                                        key(track.id) {
                                            MyTrackPreviewRow(
                                                title = track.title.ifBlank { "未命名" },
                                                subtitle = listOf(track.artist, track.album).filter { it.isNotBlank() }.joinToString(" · "),
                                                art = rememberAlbumArt(
                                                    track.albumId,
                                                    track.path,
                                                    track.coverUrl.ifBlank { track.matchedCoverUrl },
                                                    overrideCover = CoverOverrideStore.overrideOf(track),
                                                ),
                                                onClick = { actions.onOpenFavoriteTrack(track) },
                                            )
                                        }
                                        if (index < shown.lastIndex) MyRowDivider()
                                    }
                                }
                            }
                        } else {
                            if (onlineFavorites.isEmpty()) {
                                MyEmptyState(
                                    icon = rememberSymbolPainter(MiuixIcons.Symbol.Favorites),
                                    text = "还没有网络收藏",
                                    actionText = "查看网络收藏",
                                    onClick = { actions.onOpenFavoritesTab(1) },
                                )
                            } else {
                                val shown = onlineFavorites.take(previewLimit)
                                Column(modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 6.dp)) {
                                    shown.forEachIndexed { index, fav ->
                                        key(fav.key) {
                                            MyTrackPreviewRow(
                                                title = fav.title.ifBlank { "未知歌曲" },
                                                subtitle = listOf(fav.artist, fav.album).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { fav.source },
                                                art = rememberAlbumArt(
                                                    0L,
                                                    "",
                                                    fav.coverUrl,
                                                    fav.coverUrl,
                                                    overrideCover = CoverOverrideStore.overrideOfOnline(fav.source, fav.id),
                                                ),
                                                onClick = { actions.onOpenOnlineFavorite(fav) },
                                            )
                                        }
                                        if (index < shown.lastIndex) MyRowDivider()
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item(key = "my-playlists", contentType = "my_section") {
            Column(modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
                MySectionHeader(
                    title = "歌单",
                    actions = {
                        IconButton(
                            onClick = actions.onOpenImportPlaylist,
                            modifier = Modifier.size(32.dp),
                            minWidth = 32.dp,
                            minHeight = 32.dp,
                        ) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Add),
                                contentDescription = "导入歌单",
                                tint = colors.primary,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                        IconButton(
                            onClick = { actions.onOpenMyPlaylistsTab(playlistSelected) },
                            modifier = Modifier.size(32.dp),
                            minWidth = 32.dp,
                            minHeight = 32.dp,
                        ) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.ChevronForward),
                                contentDescription = "查看全部歌单",
                                tint = colors.onSurfaceVariantActions,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    },
                )
                MyCard(modifier = Modifier.padding(horizontal = Insets.page)) {
                    MySegmentedTabs(
                        tabs = listOf("自建 ${selfPlaylists.size}", "收藏 ${favoritePlaylists.size}"),
                        selected = playlistSelected,
                        onSelect = { playlistTab = it },
                        modifier = Modifier.padding(horizontal = 14.dp).padding(top = 14.dp, bottom = 4.dp),
                    )
                    Crossfade(
                        targetState = playlistSelected,
                        animationSpec = tween(durationMillis = 220),
                        label = "myPlaylistPreview",
                    ) { tabIndex ->
                        val list = if (tabIndex == 0) selfPlaylists else favoritePlaylists
                        if (list.isEmpty()) {
                            MyEmptyState(
                                icon = rememberSymbolPainter(MiuixIcons.Symbol.Playlist),
                                text = if (tabIndex == 0) "还没有自建歌单" else "还没有收藏歌单",
                                actionText = "去发现 / 导入歌单",
                                onClick = actions.onOpenImportPlaylist,
                            )
                        } else {
                            val shown = list.take(previewLimit)
                            Column(modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 4.dp)) {
                                shown.forEachIndexed { index, entry ->
                                    key(entry.key) {
                                        MyPlaylistPreviewRow(
                                            title = entry.name,
                                            subtitle = myPlaylistSubtitle(
                                                sourceLabel = entry.source.label,
                                                count = entry.count,
                                                imported = entry.origin == MyPlaylistStore.Origin.IMPORTED,
                                            ),
                                            coverUrl = entry.cover,
                                            onClick = { actions.onOpenPlaylist(entry.source, entry.id) },
                                        )
                                    }
                                    if (index < shown.lastIndex) MyRowDivider()
                                }
                            }
                        }
                    }
                    // 本地离线歌单（m3u8 / JSON）与上面的线上自建/收藏歌单分开，作为卡内独立入口。
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = colors.dividerLine,
                    )
                    ArrowPreference(
                        title = "本地歌单",
                        onClick = actions.onOpenLocalPlaylists,
                        insideMargin = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 14.dp),
                        endActions = {
                            Text(
                                text = "m3u8 / JSON",
                                fontSize = 12.sp,
                                color = colors.onSurfaceVariantActions,
                            )
                        },
                    )
                }
            }
        }
    }
}

/** 统一卡面：默认走官方 20dp squircle Card（可点按 Sink + 按压染色）；开启毛玻璃卡片时走纯绘制 meloxGlass。 */
@Composable
private fun MyCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (UiStylePrefs.glassActive()) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .meloxGlass(cornerRadius = Radii.card)
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
            content = content,
        )
    } else {
        Card(
            modifier = modifier.fillMaxWidth(),
            cornerRadius = Radii.card,
            insideMargin = PaddingValues(0.dp),
            colors = CardDefaults.defaultColors(),
            pressFeedbackType = if (onClick != null) PressFeedbackType.Sink else PressFeedbackType.None,
            showIndication = onClick != null,
            onClick = onClick,
            content = content,
        )
    }
}

@Composable
private fun MyAccountCard(
    accountSummary: String,
    avatarUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val avatar = rememberRemoteArt(avatarUrl.orEmpty())
    MyCard(modifier = modifier, onClick = onClick) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(colors.primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                if (avatar != null) {
                    Image(
                        bitmap = avatar,
                        contentDescription = "账号头像",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Profile),
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = myAccountTitle(accountSummary),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = myAccountSubtitle(accountSummary),
                    fontSize = 12.5.sp,
                    color = colors.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(10.dp))
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.ChevronForward),
                contentDescription = null,
                tint = colors.onSurfaceVariantActions,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun AllMusicHeroCard(
    trackCount: Int,
    totalDurationMs: Long,
    onOpen: () -> Unit,
    onPlayAll: () -> Unit,
    onShuffleAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    MyCard(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 18.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onOpen)
                    .padding(vertical = 4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "全部音乐",
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onBackground,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.ChevronForward),
                        contentDescription = "打开全部音乐",
                        tint = colors.onSurfaceVariantActions,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (trackCount > 0) {
                        listOfNotNull("$trackCount 首歌曲", myLibraryDurationLabel(totalDurationMs)).joinToString(" · ")
                    } else {
                        "扫描本地音乐后即可播放全部"
                    },
                    fontSize = 13.sp,
                    color = colors.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = onPlayAll,
                    enabled = trackCount > 0,
                    modifier = Modifier.weight(1f),
                    cornerRadius = 14.dp,
                    minHeight = 44.dp,
                    colors = ButtonDefaults.buttonColorsPrimary(),
                    insideMargin = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Play),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(text = "播放全部", fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
                }
                Button(
                    onClick = onShuffleAll,
                    enabled = trackCount > 0,
                    modifier = Modifier.weight(1f),
                    cornerRadius = 14.dp,
                    minHeight = 44.dp,
                    colors = ButtonDefaults.buttonColors(),
                    insideMargin = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Icon(
                        imageVector = PlayerGlyphs.Shuffle,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(text = "随机播放", fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
private fun MyQuickAction(
    icon: Painter,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badgeCount: Int = 0,
) {
    val colors = MiuixTheme.colorScheme
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BadgedBox(
            badge = {
                if (badgeCount > 0) {
                    Badge(
                        containerColor = colors.primary,
                        contentColor = colors.onPrimary,
                    ) {
                        Text(text = if (badgeCount > 99) "99+" else badgeCount.toString(), fontSize = 10.sp)
                    }
                }
            },
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = icon,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
        Spacer(Modifier.height(9.dp))
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = colors.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun MySectionHeader(
    title: String,
    actions: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            // 右侧 end 留 13dp（Insets.page - 7dp），32dp 按钮内 18dp 图标两侧各 7dp，图标右缘恰好落在 Insets.page（20dp）上。
            .padding(start = Insets.page, end = Insets.page - 7.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            color = MiuixTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f),
        )
        actions()
    }
}

@Composable
private fun MySegmentedTabs(
    tabs: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val dark = isInDarkTheme()
    // 项目色板把 surface 映射成精确卡面色；让选中胶囊等于卡面色、轨道按卡面压暗，
    // 这样浅色白卡、深色 #242424 卡与主题染色卡在明暗两态下选中胶囊都清晰浮起。
    val trackColor = Color.Black.copy(alpha = if (dark) 0.38f else 0.055f)
    val pillColor = colors.surface
    TabRowWithContour(
        tabs = tabs,
        selectedTabIndex = selected,
        onTabSelected = onSelect,
        modifier = modifier,
        height = 38.dp,
        colors = TabRowDefaults.tabRowColors(
            backgroundColor = trackColor,
            selectedBackgroundColor = pillColor,
            contentColor = colors.onSurfaceVariantSummary,
            selectedContentColor = colors.onBackground,
        ),
    )
}

@Composable
private fun MyTrackPreviewRow(
    title: String,
    subtitle: String,
    art: androidx.compose.ui.graphics.ImageBitmap?,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    BasicComponent(
        onClick = onClick,
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        startAction = {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(13.dp))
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
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Music),
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        },
    ) {
        Text(
            text = title,
            fontSize = 15.5.sp,
            fontWeight = FontWeight.Medium,
            color = colors.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (subtitle.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                fontSize = 12.sp,
                color = colors.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun MyPlaylistPreviewRow(
    title: String,
    subtitle: String,
    coverUrl: String,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val art = rememberRemoteArt(coverUrl)
    BasicComponent(
        onClick = onClick,
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        startAction = {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(13.dp))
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
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Playlist),
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        },
    ) {
        Text(
            text = title,
            fontSize = 15.5.sp,
            fontWeight = FontWeight.Medium,
            color = colors.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = subtitle,
            fontSize = 12.sp,
            color = colors.onSurfaceVariantSummary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 与卡内 48dp 封面 + 16dp 边距 + BasicComponent 固定 8dp 槽间距后的文字左缘（16+48+8=72dp）精确对齐。 */
@Composable
private fun MyRowDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 72.dp, end = 16.dp),
        thickness = 0.5.dp,
        color = MiuixTheme.colorScheme.dividerLine,
    )
}

@Composable
private fun MyEmptyState(
    icon: Painter,
    text: String,
    actionText: String,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(colors.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = icon,
                contentDescription = null,
                tint = colors.onSurfaceVariantActions,
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = text,
            fontSize = 14.sp,
            color = colors.onSurfaceVariantSummary,
        )
        Spacer(Modifier.height(8.dp))
        TextButton(
            text = actionText,
            onClick = onClick,
            minHeight = 34.dp,
            cornerRadius = 17.dp,
            insideMargin = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
            colors = ButtonDefaults.textButtonColors(),
        )
    }
}

/** 账号卡主标题：已登录时直接展示平台组合（如「网易云音乐 / QQ 音乐」），未登录给固定短标题。 */
internal fun myAccountTitle(accountSummary: String): String {
    if (!accountSummary.startsWith("已登录")) return "音乐账号"
    val labels = accountSummary.substringAfter('：', "").ifBlank {
        accountSummary.substringAfter(':', "")
    }.trim()
    return labels.ifBlank { "音乐账号" }
}

/** 账号卡副标题：只保留一句短说明，不重复 AppShell 里冗长的引导串。 */
internal fun myAccountSubtitle(accountSummary: String): String =
    if (accountSummary.startsWith("已登录")) "已登录 · 管理账号与同步" else "登录后同步歌单与收藏"

/** 曲库总时长的人性化短标签；无有效时长返回 null 让摘要只显示首数。 */
internal fun myLibraryDurationLabel(ms: Long): String? {
    if (ms <= 0L) return null
    val totalSeconds = ms / 1000L
    if (totalSeconds < 60L) return "${totalSeconds.coerceAtLeast(1L)} 秒"
    val totalMinutes = totalSeconds / 60L
    val hours = totalMinutes / 60L
    val minutes = totalMinutes % 60L
    return if (hours > 0L) "${hours} 小时 ${minutes} 分" else "${minutes} 分钟"
}

/** 歌单行元数据：只展示客观来源与首数，链接导入的标明导入。 */
internal fun myPlaylistSubtitle(sourceLabel: String, count: Int, imported: Boolean): String {
    val head = if (imported) "${sourceLabel}导入" else sourceLabel
    return "$head · $count 首"
}

/**
 * 「我的」页回调集合：只封装纯函数回调、不封装易变业务状态。
 * 调用方每次组合自然创建新实例，语义与原逐个 lambda 参数完全一致。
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
