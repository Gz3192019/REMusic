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
import com.re.music.data.OnlineFavorite
import com.re.music.data.Track
import com.re.music.ui.design.ImmersiveSubPage
import com.re.music.ui.design.Insets
import com.re.music.ui.design.LocalSubPageTopInset
import com.re.music.ui.shell.rememberAlbumArt
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 我喜欢的（收藏页，v1.0.64 支持在线收藏与分类）。
 *
 * - 本地收藏沿用原来的正 id 集合；
 * - 在线收藏按 [OnlineFavorite] 快照保存（opening 时重新解析直链）；
 * - 顶部按「全部 / 本地 / 在线」分类，本地页的两个收藏入口可分别进入对应分类。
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
) {
    val colors = MiuixTheme.colorScheme
    var tab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 2)) }
    val total = tracks.size + online.size
    ImmersiveSubPage(
        title = "我喜欢的音乐",
        subtitle = if (total == 0) "0 首" else "$total 首 · 本地 ${tracks.size} · 在线 ${online.size}",
        onBack = onBack,
        modifier = modifier,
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
                    FavTab("全部 ${total}", tab == 0, { tab = 0 }, Modifier.weight(1f))
                    FavTab("本地 ${tracks.size}", tab == 1, { tab = 1 }, Modifier.weight(1f))
                    FavTab("在线 ${online.size}", tab == 2, { tab = 2 }, Modifier.weight(1f))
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
            } else if ((tab == 0 || tab == 1) && tracks.isNotEmpty()) {
                items(tracks, key = { "fav-${it.id}" }) { track ->
                    FavoriteRow(track = track, onClick = { onOpen(track) })
                }
            }
            if ((tab == 0 || tab == 2) && online.isNotEmpty()) {
                if (tab == 0 && tracks.isNotEmpty()) {
                    item(key = "online-header") {
                        Text(
                            text = "在线收藏",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.onBackgroundVariant,
                            modifier = Modifier.padding(horizontal = Insets.page + 4.dp, vertical = 8.dp),
                        )
                    }
                }
                items(online, key = { "fav-online-${it.key}" }) { fav ->
                    OnlineFavoriteRow(
                        fav = fav,
                        onClick = { onOpenOnline(fav) },
                        onRemove = { onRemoveOnline(fav) },
                    )
                }
            }
            if (total > 0 && ((tab == 1 && tracks.isEmpty()) || (tab == 2 && online.isEmpty()))) {
                item(key = "fav-tab-empty") {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 32.dp, vertical = 56.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (tab == 1) "还没有本地收藏" else "还没有在线收藏，去搜索页打开一首在线歌曲点♥",
                            fontSize = 13.sp,
                            color = colors.onBackgroundVariant,
                        )
                    }
                }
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
    val art = rememberAlbumArt(track.albumId, track.path, track.coverUrl, track.matchedCoverUrl)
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
    val art = rememberAlbumArt(0L, "", fav.coverUrl, fav.coverUrl)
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
                text = "${fav.artist} · 在线收藏",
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