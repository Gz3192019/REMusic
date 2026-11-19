package com.re.music.feature.online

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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.data.online.OnlineSong
import com.re.music.data.online.PlaylistHub
import com.re.music.data.online.Source
import com.re.music.ui.design.Insets
import com.re.music.ui.shell.rememberRemoteArt
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Back

/**
 * 网络歌单详情页（v0.15.12）：从曲库首页的「网络歌单」卡片进来，拉 [PlaylistHub.open] 的曲目。
 *
 * 接口侧的限制（酷狗只回 10 首、酷我要登录）由 [PlaylistHub.PlaylistPage.note] 原样展示，不做假数据。
 */
@Composable
fun OnlinePlaylistPage(
    source: Source,
    id: String,
    onBack: () -> Unit,
    onPlay: (OnlineSong) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
    var page by remember { mutableStateOf<PlaylistHub.PlaylistPage?>(null) }
    var message by remember { mutableStateOf("正在拉取歌单…") }

    LaunchedEffect(source, id) {
        runCatching { PlaylistHub.open(PlaylistHub.Target(source, id)) }
            .onSuccess {
                page = it
                message = it.note
            }
            .onFailure { message = "拉取失败：${it.message}" }
    }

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
                Text(
                    text = page?.name?.ifBlank { "网络歌单" } ?: "网络歌单",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = page?.let { "${source.label} · ${it.tracks.size} 首" } ?: "加载中",
                    fontSize = 11.5.sp,
                    color = colors.onBackgroundVariant,
                )
            }
        }

        val current = page
        if (current == null) {
            Text(
                text = message,
                fontSize = 12.5.sp,
                color = colors.onBackgroundVariant,
                modifier = Modifier.padding(horizontal = Insets.page, vertical = 12.dp),
            )
            return@Column
        }

        LazyColumn(
            contentPadding = PaddingValues(bottom = 28.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "head") {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Insets.page)
                        .padding(bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val art = rememberRemoteArt(current.cover)
                    Box(
                        Modifier
                            .size(88.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(colors.primary.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (art != null) {
                            androidx.compose.foundation.Image(
                                bitmap = art,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Text(
                                text = current.name.take(1),
                                fontSize = 26.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.primary,
                            )
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = current.name,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onBackground,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "共 ${current.total} 首 · 已拉到 ${current.tracks.size} 首",
                            fontSize = 11.5.sp,
                            color = colors.onBackgroundVariant,
                        )
                        if (message.isNotBlank()) {
                            Text(
                                text = message,
                                fontSize = 11.5.sp,
                                color = colors.onBackgroundVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            items(current.tracks, key = { "pl-${it.source.name}-${it.id}" }) { song ->
                val index = current.tracks.indexOf(song) + 1
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { onPlay(song) }
                        .padding(horizontal = Insets.page, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = index.toString(),
                        fontSize = 12.sp,
                        color = colors.onBackgroundVariant,
                        modifier = Modifier.width(24.dp),
                    )
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = song.title,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = song.artist + (if (song.album.isNotBlank()) " · ${song.album}" else ""),
                            fontSize = 11.5.sp,
                            color = colors.onBackgroundVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = formatDuration(song.durationMs),
                        fontSize = 11.5.sp,
                        color = colors.onBackgroundVariant,
                    )
                }
            }
        }
    }
}

private fun formatDuration(ms: Long): String {
    val totalSeconds = ms / 1000
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}
