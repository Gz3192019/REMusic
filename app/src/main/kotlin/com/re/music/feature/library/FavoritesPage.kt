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
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.re.music.data.Track
import com.re.music.data.online.OnlineFavorite
import com.re.music.data.track.CoverOverrideStore
import com.re.music.ui.design.ImmersiveSubPage
import com.re.music.ui.design.Insets
import com.re.music.ui.design.LocalSubPageTopInset
import com.re.music.ui.shell.rememberAlbumArt
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 收藏页（v1.0.66 合并入口，页内分本地 / 网络两页签）。
 *
 * - 本地收藏沿用原来的正 id 集合；
 * - 网络收藏按 [OnlineFavorite] 快照保存（打开时重新解析直链）；
 * - 顶部只有「本地 / 网络」两个分类，默认进入本地。
 */
@Composable
fun FavoritesPage(
    tracks: List<Track>,
    onBack: () -> Unit,
    onOpen: (Track) -> Unit,
    modifier: Modifier = Modifier,
    online: List<OnlineFavorite> = emptyList(),
    initialTab: Int = 0,
    onOpenOnline: (OnlineFavorite) -> Unit = {},
    onRemoveOnline: (OnlineFavorite) -> Unit = {},
    /** v1.0.67：收藏导入导出从设置页迁到收藏右上角「更多」菜单。 */
    onExportM3u8: (() -> Unit)? = null,
    onImportM3u8: (() -> Unit)? = null,
) {
    val colors = MiuixTheme.colorScheme
    var tab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 1)) }
    var menuOpen by remember { mutableStateOf(false) }
    val total = tracks.size + online.size
    ImmersiveSubPage(
        title = "收藏",
        onBack = onBack,
        modifier = modifier,
        actions = {
            if (onExportM3u8 != null || onImportM3u8 != null) {
                Text(
                    text = "更多",
                    fontSize = 14.sp,
                    color = colors.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { menuOpen = true }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        },
    ) {
        LazyColumn(
            contentPadding = PaddingValues(top = LocalSubPageTopInset.current + 4.dp, bottom = 28.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "fav-tabs") {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Insets.page, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FavTab("本地 ${tracks.size}", tab == 0, { tab = 0 }, Modifier.weight(1f))
                    FavTab("网络 ${online.size}", tab == 1, { tab = 1 }, Modifier.weight(1f))
                }
            }
            if (total == 0) {
                item(key = "fav-empty") {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 32.dp, vertical = 72.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "还没有收藏。长按一首歌，在操作表里点「加入收藏」\n在线歌曲播放页和剪贴板胶囊上的♥也可以收藏",
                            fontSize = 13.sp,
                            color = colors.onBackgroundVariant,
                        )
                    }
                }
            } else if (tab == 0) {
                if (tracks.isEmpty()) {
                    item(key = "fav-local-empty") {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 32.dp, vertical = 56.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "还没有本地收藏",
                                fontSize = 13.sp,
                                color = colors.onBackgroundVariant,
                            )
                        }
                    }
                } else {
                    items(tracks, key = { "fav-${it.id}" }) { track ->
                        FavoriteRow(track = track, onClick = { onOpen(track) })
                    }
                }
            } else {
                if (online.isEmpty()) {
                    item(key = "fav-online-empty") {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 32.dp, vertical = 56.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "还没有网络收藏，去搜索页打开一首在线歌曲点♥",
                                fontSize = 13.sp,
                                color = colors.onBackgroundVariant,
                            )
                        }
                    }
                } else {
                    items(online, key = { "fav-online-${it.key}" }) { fav ->
                        OnlineFavoriteRow(
                            fav = fav,
                            onClick = { onOpenOnline(fav) },
                            onRemove = { onRemoveOnline(fav) },
                        )
                    }
                }
            }
        }
    }
    if (menuOpen) {
        Dialog(onDismissRequest = { menuOpen = false }) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(colors.surface)
                    .padding(16.dp),
            ) {
                Text(
                    text = "收藏操作",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onBackground,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                if (onExportM3u8 != null) {
                    Text(
                        text = "导出收藏 M3U8",
                        fontSize = 15.sp,
                        color = colors.onBackground,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                menuOpen = false
                                onExportM3u8()
                            }
                            .padding(horizontal = 10.dp, vertical = 12.dp),
                    )
                }
                if (onImportM3u8 != null) {
                    Text(
                        text = "导入 M3U8",
                        fontSize = 15.sp,
                        color = colors.onBackground,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                menuOpen = false
                                onImportM3u8()
                            }
                            .padding(horizontal = 10.dp, vertical = 12.dp),
                    )
                }
                Text(
                    text = "取消",
                    fontSize = 14.sp,
                    color = colors.onBackgroundVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { menuOpen = false }
                        .padding(vertical = 11.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun FavTab(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MiuixTheme.colorScheme
    Box(
        modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) colors.primary.copy(alpha = 0.14f) else colors.surfaceVariant.copy(alpha = 0.55f))
            .clickable { onClick() }
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) colors.primary else colors.onBackgroundVariant,
        )
    }
}

@Composable
private fun FavoriteRow(track: Track, onClick: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    val art = rememberAlbumArt(track.albumId, track.path, track.coverUrl, track.matchedCoverUrl, overrideCover = CoverOverrideStore.overrideOf(track))
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = Insets.page)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(colors.surface),
        ) {
            if (art != null) {
                Image(
                    bitmap = art,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = track.title,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
                color = colors.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${track.artist} · ${track.format}",
                fontSize = 11.5.sp,
                color = colors.onBackgroundVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun OnlineFavoriteRow(
    fav: OnlineFavorite,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val art = rememberAlbumArt(0L, "", fav.coverUrl, fav.coverUrl, overrideCover = CoverOverrideStore.overrideOfOnline(fav.source, fav.id))
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = Insets.page)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(colors.surface),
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
                    text = fav.title.take(1),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.primary,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = fav.title,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
                color = colors.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${fav.artist} · 网络收藏",
                fontSize = 11.5.sp,
                color = colors.onBackgroundVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = "移除",
            fontSize = 11.5.sp,
            color = colors.onBackgroundVariant,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .clickable { onRemove() }
                .padding(horizontal = 8.dp, vertical = 5.dp),
        )
    }
}
