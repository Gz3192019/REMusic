package com.re.music.feature.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.re.music.ui.design.Insets
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Back
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 全部歌曲二级页（v0.15.11）。
 *
 * 全部专辑不再是首页的独立网格，而是这页顶部的一排筛选胶囊：全部 / 各专辑。
 * 选中专辑后列表只显示该专辑曲目，播放队列也跟着变成筛选后的这一摞。
 */
@Composable
fun AllSongsPage(
    tracks: List<Track>,
    onBack: () -> Unit,
    onPlay: (List<Track>, Int) -> Unit,
    onLongPress: (Track) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    var albumId by remember { mutableStateOf<Long?>(null) }

    val albums = remember(tracks) {
        tracks.groupBy { it.albumId }
            .map { (id, list) -> AlbumFilter(id, list.first().album.ifBlank { "未知专辑" }, list) }
            .sortedByDescending { it.tracks.size }
    }
    val filtered = albumId?.let { id -> albums.firstOrNull { it.id == id }?.tracks } ?: tracks
    val currentName = albumId?.let { id -> albums.firstOrNull { it.id == id }?.name }

    Column(
        modifier
            .fillMaxSize()
            .background(colors.background),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(52.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(MiuixIcons.Back, contentDescription = "返回", modifier = Modifier.size(24.dp))
            }
            Column(Modifier.weight(1f)) {
                Text("全部歌曲", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = colors.onBackground)
                Text(
                    text = (currentName?.let { "$it · " } ?: "") + "${filtered.size} 首",
                    fontSize = 11.5.sp,
                    color = colors.onBackgroundVariant,
                )
            }
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = Insets.page, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "filter-all") {
                FilterChip(
                    label = "全部 · ${tracks.size}",
                    selected = albumId == null,
                    onClick = { albumId = null },
                )
            }
            items(albums, key = { "filter-${it.id}" }) { album ->
                FilterChip(
                    label = "${album.name} · ${album.tracks.size}",
                    selected = albumId == album.id,
                    onClick = { albumId = album.id },
                )
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(bottom = 28.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (albumId != null) {
                item(key = "album-hint") {
                    Text(
                        text = "已筛选「${currentName ?: ""}」，点击曲目按这张专辑的顺序播放",
                        fontSize = 11.5.sp,
                        color = colors.onBackgroundVariant,
                        modifier = Modifier.padding(horizontal = Insets.page, vertical = 8.dp),
                    )
                }
            }
            items(filtered, key = { it.id }) { track ->
                TrackRow(
                    track = track,
                    onLongPress = { onLongPress(track) },
                    onClick = {
                        val index = filtered.indexOf(track)
                        onPlay(filtered, if (index >= 0) index else 0)
                    },
                )
            }
            if (filtered.isEmpty()) {
                item(key = "empty") {
                    Text(
                        text = "这个筛选下没有歌",
                        fontSize = 13.sp,
                        color = colors.onBackgroundVariant,
                        modifier = Modifier.padding(horizontal = Insets.page, vertical = 24.dp),
                    )
                }
            }
        }
    }
}

private data class AlbumFilter(
    val id: Long,
    val name: String,
    val tracks: List<Track>,
)

@Composable
private fun FilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    Text(
        text = label,
        fontSize = 12.5.sp,
        fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
        color = if (selected) colors.primary else colors.onBackgroundVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) colors.primary.copy(alpha = 0.14f) else colors.surface)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    )
}
