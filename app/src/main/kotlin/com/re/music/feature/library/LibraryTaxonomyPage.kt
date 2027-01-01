package com.re.music.feature.library

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.data.SettingsStore
import com.re.music.data.Track
import com.re.music.data.library.ArtistFavoritesStore
import com.re.music.data.library.NormalizedAlbum
import com.re.music.data.library.NormalizedArtist
import com.re.music.data.library.normalizeAlbums
import com.re.music.data.library.normalizeArtists
import com.re.music.data.library.parseProtectedArtistNames
import com.re.music.data.track.CoverOverrideStore
import com.re.music.ui.design.AlphabetSideBar
import com.re.music.ui.design.ImmersiveSubPage
import com.re.music.ui.design.Insets
import com.re.music.ui.design.LocalSubPageTopInset
import com.re.music.ui.design.MeloxCard
import com.re.music.ui.design.SegmentedTabs
import com.re.music.ui.design.mirrorIfRtl
import com.re.music.ui.shell.rememberAlbumArt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Favorites
import top.yukonga.miuix.kmp.icon.symbol.FavoritesFill
import top.yukonga.miuix.kmp.icon.symbol.Music
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.ui.semantics.Role
import top.yukonga.miuix.kmp.basic.SmallTitle

private val HeartRed = Color(0xFFE53935)

/**
 * 第 6.4 口「专辑与歌手」浏览页（在 6.3 基础上升级）：
 * - 列表 / 封面网格切换，2/3/4 列偏好 + 大屏横屏自动增列；
 * - 按拼音首字母（`SectionKeys`）分组，右侧复用 `AlphabetSideBar` 带气泡/震感拖拽定位；
 * - 歌手心形收藏（独立 `ArtistFavoritesStore` 持久化）、收藏歌手置顶进「★」段、支持只看收藏。
 */
@Composable
fun LibraryTaxonomyPage(
    tracks: List<Track>,
    settings: SettingsStore,
    onBack: () -> Unit,
    onOpenAlbum: (key: String, title: String, mergeByAlbumArtist: Boolean) -> Unit,
    onOpenArtist: (name: String, splitEnabled: Boolean, protectedRaw: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val gridState = rememberLazyGridState()

    ArtistFavoritesStore.init(context)
    val favRevision = ArtistFavoritesStore.revision.intValue
    val favKeys = remember(favRevision) { ArtistFavoritesStore.favoriteKeys() }

    var tab by remember { mutableIntStateOf(0) }
    var mergeByAlbumArtist by remember { mutableStateOf(settings.libraryMergeAlbumArtist) }
    var splitEnabled by remember { mutableStateOf(settings.librarySplitArtists) }
    var gridMode by remember { mutableStateOf(settings.libraryTaxonomyGrid) }
    var gridColsPref by remember { mutableIntStateOf(settings.libraryTaxonomyColumns) }
    var onlyFavArtists by remember { mutableStateOf(false) }

    val protectedField = rememberTextFieldState(settings.libraryArtistProtectedNames)
    val protectedRaw = protectedField.text.toString()

    LaunchedEffect(protectedRaw) {
        if (protectedRaw != settings.libraryArtistProtectedNames) {
            delay(500L)
            settings.libraryArtistProtectedNames = protectedRaw
        }
    }

    val protectedSet = remember(protectedRaw) { parseProtectedArtistNames(protectedRaw) }
    val albums = remember(tracks, mergeByAlbumArtist) { normalizeAlbums(tracks, mergeByAlbumArtist) }
    val allArtists = remember(tracks, splitEnabled, protectedSet) { normalizeArtists(tracks, splitEnabled, protectedSet) }
    val visibleArtists = remember(allArtists, onlyFavArtists, favKeys) {
        if (onlyFavArtists) allArtists.filter { it.name.lowercase() in favKeys } else allArtists
    }

    val albumPlan = remember(albums) { buildTaxonomyPlan(albums, { it.title }) }
    val artistPlan = remember(visibleArtists, favKeys) {
        buildTaxonomyPlan(visibleArtists, { it.name }, favoriteKeys = favKeys, pinFavorites = true)
    }

    val activeSections = if (tab == 0) albumPlan.sections else artistPlan.sections
    var collapseResetSignal by remember { mutableIntStateOf(0) }
    // 切 Tab 属于程序跳回顶部，同步复位顶栏折叠态（10）
    LaunchedEffect(tab) {
        gridState.scrollToItem(0)
        collapseResetSignal++
    }

    ImmersiveSubPage(
        title = "专辑与歌手",
        onBack = onBack,
        modifier = modifier,
        collapseResetSignal = collapseResetSignal,
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val horizontalPad = Insets.page * 2 + 18.dp
            val columns = if (gridMode) {
                taxonomyColumnCount(gridColsPref, maxWidth.value, horizontalPad.value)
            } else {
                1
            }
            val sideEndPadding = if (activeSections.size > 1) 18.dp else 0.dp

            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                state = gridState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    top = LocalSubPageTopInset.current,
                    bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 16.dp,
                    start = Insets.page,
                    end = Insets.page + sideEndPadding,
                ),
                horizontalArrangement = Arrangement.spacedBy(if (gridMode) 10.dp else 0.dp),
                verticalArrangement = Arrangement.spacedBy(if (gridMode) 10.dp else 3.dp),
            ) {
                item(key = "taxonomy-rules", span = { GridItemSpan(maxLineSpan) }) {
                    MeloxCard {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                            Text("分组规则（只影响本页显示，不改歌曲文件标签）", fontSize = 12.sp, color = colors.primary)
                            Spacer(Modifier.height(8.dp))
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("按「专辑名 + 专辑艺术家」合并专辑", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = colors.onBackground)
                                    Text("同名同专辑艺术家的歌曲合成一张专辑，即使 albumId 不同", fontSize = 11.5.sp, color = colors.onBackgroundVariant)
                                }
                                Switch(
                                    checked = mergeByAlbumArtist,
                                    onCheckedChange = {
                                        mergeByAlbumArtist = it
                                        settings.libraryMergeAlbumArtist = it
                                    },
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("拆分多人艺术家标签", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = colors.onBackground)
                                    Text("按 / ; & 、 分隔后每位歌手都能搜到这首合唱", fontSize = 11.5.sp, color = colors.onBackgroundVariant)
                                }
                                Switch(
                                    checked = splitEnabled,
                                    onCheckedChange = {
                                        splitEnabled = it
                                        settings.librarySplitArtists = it
                                    },
                                )
                            }
                            if (splitEnabled) {
                                TextField(
                                    state = protectedField,
                                    label = "保护不拆的名字（逗号分隔，如 AC/DC）",
                                    useLabelAsPlaceholder = true,
                                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                                )
                            }
                        }
                    }
                }

                item(key = "taxonomy-tabs", span = { GridItemSpan(maxLineSpan) }) {
                    SegmentedTabs(
                        items = listOf("专辑 · ${albums.size}", "歌手 · ${allArtists.size}"),
                        selectedIndex = tab,
                        onSelect = { tab = it },
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    )
                }

                item(key = "taxonomy-view-bar", span = { GridItemSpan(maxLineSpan) }) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TaxonomyChip(label = "封面网格", selected = gridMode, onClick = {
                            gridMode = true
                            settings.libraryTaxonomyGrid = true
                        })
                        TaxonomyChip(label = "列表", selected = !gridMode, onClick = {
                            gridMode = false
                            settings.libraryTaxonomyGrid = false
                        })
                        if (gridMode) {
                            for (c in 2..4) {
                                TaxonomyChip(label = "${c}列", selected = gridColsPref == c, onClick = {
                                    gridColsPref = c
                                    settings.libraryTaxonomyColumns = c
                                })
                            }
                        }
                        if (tab == 1 && favKeys.isNotEmpty()) {
                            TaxonomyChip(label = "只看收藏(${favKeys.size})", selected = onlyFavArtists, onClick = { onlyFavArtists = !onlyFavArtists })
                        }
                    }
                }

                if (tab == 0) {
                    if (albumPlan.cells.isEmpty()) {
                        item(key = "albums-empty", span = { GridItemSpan(maxLineSpan) }) {
                            Text("本地曲库还没有可浏览的专辑", fontSize = 13.sp, color = colors.onBackgroundVariant, modifier = Modifier.padding(24.dp))
                        }
                    }
                    items(
                        items = albumPlan.cells,
                        key = { cell ->
                            when (cell) {
                                is TaxonomyCell.Header -> "ah-${cell.label}"
                                is TaxonomyCell.Item -> "a-${cell.value.key}"
                            }
                        },
                        span = { cell -> if (cell is TaxonomyCell.Header) GridItemSpan(maxLineSpan) else GridItemSpan(1) },
                    ) { cell ->
                        when (cell) {
                            is TaxonomyCell.Header -> SectionHeaderText(cell.title)
                            is TaxonomyCell.Item -> AlbumTile(
                                album = cell.value,
                                gridMode = gridMode,
                                onClick = { onOpenAlbum(cell.value.key, cell.value.title, mergeByAlbumArtist) },
                            )
                        }
                    }
                } else {
                    if (artistPlan.cells.isEmpty()) {
                        item(key = "artists-empty", span = { GridItemSpan(maxLineSpan) }) {
                            Text(
                                if (onlyFavArtists) "还没有符合当前过滤的收藏歌手，点击心形图标收藏" else "本地曲库还没有可浏览的歌手",
                                fontSize = 13.sp,
                                color = colors.onBackgroundVariant,
                                modifier = Modifier.padding(24.dp),
                            )
                        }
                    }
                    items(
                        items = artistPlan.cells,
                        key = { cell ->
                            when (cell) {
                                is TaxonomyCell.Header -> "ph-${cell.label}"
                                is TaxonomyCell.Item -> "p-${cell.value.name.lowercase()}"
                            }
                        },
                        span = { cell -> if (cell is TaxonomyCell.Header) GridItemSpan(maxLineSpan) else GridItemSpan(1) },
                    ) { cell ->
                        when (cell) {
                            is TaxonomyCell.Header -> SectionHeaderText(cell.title)
                            is TaxonomyCell.Item -> {
                                val artist = cell.value
                                val favKey = artist.name.lowercase()
                                val isFav = favKey in favKeys
                                ArtistTile(
                                    artist = artist,
                                    gridMode = gridMode,
                                    isFavorite = isFav,
                                    onToggleFavorite = { ArtistFavoritesStore.toggle(context, artist.name) },
                                    onClick = { onOpenArtist(artist.name, splitEnabled, protectedRaw) },
                                )
                            }
                        }
                    }
                }
            }

            if (activeSections.isNotEmpty()) {
                AlphabetSideBar(
                    sections = activeSections.map { it.label },
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight(0.80f)
                        .padding(end = 2.dp),
                    onSectionSelected = { index ->
                        val target = activeSections.getOrNull(index)?.cellIndex ?: return@AlphabetSideBar
                        // 跳中部保持折叠，跳首组（cellIndex == 0）复位顶栏展开（10）
                        scope.launch {
                            gridState.scrollToItem(target)
                            if (target == 0) collapseResetSignal++
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun TaxonomyChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    Text(
        text = label,
        fontSize = 12.sp,
        fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
        color = if (selected) colors.primary else colors.onBackgroundVariant,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) colors.primary.copy(alpha = 0.14f) else colors.surface)
            .clickable(onClick = onClick, role = Role.Button)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    )
}

@Composable
private fun SectionHeaderText(title: String) {
    // 作为 LazyVerticalGrid 跨列 item，网格 contentPadding.start = Insets.page 已计入父容器边距，
    // 这里水平内缩取 0，使标题左缘与下方封面网格/列表卡片左缘精确对齐。
    SmallTitle(
        text = title,
        insideMargin = PaddingValues(start = 0.dp, end = 0.dp, top = 8.dp, bottom = 8.dp),
    )
}

@Composable
private fun AlbumTile(
    album: NormalizedAlbum,
    gridMode: Boolean,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val rep = album.tracks.firstOrNull()
    val overrideCover = rep?.let { CoverOverrideStore.revision.intValue; CoverOverrideStore.overrideOf(it) }.orEmpty()
    val art = rememberAlbumArt(
        albumId = album.coverAlbumId,
        path = rep?.path.orEmpty(),
        coverUrl = rep?.coverUrl.orEmpty(),
        matchedCoverUrl = rep?.matchedCoverUrl.orEmpty(),
        overrideCover = overrideCover,
    )

    if (gridMode) {
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .background(colors.surface, RoundedCornerShape(14.dp))
                .clickable(onClick = onClick, role = Role.Button)
                .padding(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.primary.copy(alpha = 0.10f)),
                contentAlignment = Alignment.Center,
            ) {
                if (art != null) {
                    Image(bitmap = art, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    Icon(painter = rememberSymbolPainter(MiuixIcons.Symbol.Music), contentDescription = null, tint = colors.primary, modifier = Modifier.size(32.dp))
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(album.title, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, color = colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${album.artistLabel} · ${album.tracks.size}首", fontSize = 11.sp, color = colors.onBackgroundVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    } else {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(colors.surface, RoundedCornerShape(14.dp))
                .clickable(onClick = onClick, role = Role.Button)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)).background(colors.primary.copy(alpha = 0.10f)),
                contentAlignment = Alignment.Center,
            ) {
                if (art != null) {
                    Image(bitmap = art, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    Icon(painter = rememberSymbolPainter(MiuixIcons.Symbol.Music), contentDescription = null, tint = colors.primary, modifier = Modifier.size(24.dp))
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(album.title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${album.artistLabel} · ${album.tracks.size} 首", fontSize = 12.sp, color = colors.onBackgroundVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(painter = rememberSymbolPainter(MiuixIcons.Symbol.ChevronForward), contentDescription = null, tint = colors.onBackgroundVariant, modifier = Modifier.size(18.dp).mirrorIfRtl())
        }
    }
}

@Composable
private fun ArtistTile(
    artist: NormalizedArtist,
    gridMode: Boolean,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val rep = artist.tracks.firstOrNull()
    val art = rememberAlbumArt(
        albumId = rep?.albumId ?: 0L,
        path = rep?.path.orEmpty(),
        coverUrl = rep?.coverUrl.orEmpty(),
        matchedCoverUrl = rep?.matchedCoverUrl.orEmpty(),
    )
    val heartPainter = rememberSymbolPainter(if (isFavorite) MiuixIcons.Symbol.FavoritesFill else MiuixIcons.Symbol.Favorites)
    val heartTint = if (isFavorite) HeartRed else colors.onBackgroundVariant

    if (gridMode) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .background(colors.surface, RoundedCornerShape(14.dp))
                .clickable(onClick = onClick, role = Role.Button)
                .padding(8.dp),
        ) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier.fillMaxWidth(0.78f).aspectRatio(1f).clip(CircleShape).background(colors.primary.copy(alpha = 0.10f)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (art != null) {
                        Image(bitmap = art, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    } else {
                        Text(artist.name.take(1), fontSize = 28.sp, fontWeight = FontWeight.SemiBold, color = colors.primary)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(artist.name, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, color = colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${artist.tracks.size} 首", fontSize = 11.sp, color = colors.onBackgroundVariant)
            }
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(colors.background.copy(alpha = 0.85f), CircleShape)
                    .clickable(onClick = onToggleFavorite, role = Role.Button),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painter = heartPainter, contentDescription = if (isFavorite) "取消收藏歌手" else "收藏歌手", tint = heartTint, modifier = Modifier.size(18.dp))
            }
        }
    } else {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(colors.surface, RoundedCornerShape(14.dp))
                .clickable(onClick = onClick, role = Role.Button)
                .padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(44.dp).clip(CircleShape).background(colors.primary.copy(alpha = 0.10f)),
                contentAlignment = Alignment.Center,
            ) {
                if (art != null) {
                    Image(bitmap = art, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    Text(artist.name.take(1), fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = colors.primary)
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(artist.name, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${artist.tracks.size} 首歌曲", fontSize = 12.sp, color = colors.onBackgroundVariant)
            }
            Box(
                modifier = Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onToggleFavorite, role = Role.Button),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painter = heartPainter, contentDescription = if (isFavorite) "取消收藏歌手" else "收藏歌手", tint = heartTint, modifier = Modifier.size(21.dp))
            }
        }
    }
}
