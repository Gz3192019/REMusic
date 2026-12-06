package com.re.music.feature.online

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.itemsIndexed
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
import com.re.music.data.Track
import com.re.music.data.online.PlaylistHub
import com.re.music.data.online.Source
import com.re.music.ui.design.Insets
import com.re.music.ui.shell.rememberRemoteArt
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back

/**
 * 网络歌单详情页（v0.15.12 / v0.15.50 重做播放）。
 *
 * 接口侧的限制（酷狗只回 10 首、酷我要登录）由 [PlaylistHub.PlaylistPage.note] 原样展示，不做假数据。
 *
 * 播放走 [rememberOnlinePlayback]：先把点中的那首解析出来起播，后面的曲目在后台
 * 边解析边追加进队列（「下一首」可用）；解析失败会把原因摊在页面上，
 * 不再是「点了没反应」。
 */
@Composable
fun OnlinePlaylistPage(
    source: Source,
    id: String,
    onBack: () -> Unit,
    onPlayTracks: (List<Track>, Int) -> Unit,
    onAppendQueue: (List<Track>) -> Unit = {},
    onPrependQueue: (List<Track>) -> Unit = {},
    /** 当前正在播放的曲目：用来给对应那一行做选中样式。 */
    nowPlaying: Track? = null,
    modifier: Modifier = Modifier,
) {
    val colors = top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
    var page by remember { mutableStateOf<PlaylistHub.PlaylistPage?>(null) }
    var message by remember { mutableStateOf("正在拉取歌单…") }
    /** 正在解析的曲目 id；null = 空闲。 */
    var busyId by remember { mutableStateOf<String?>(null) }
    /** 播不了的曲目 → 原因，列表里标红用（v0.15.55）。 */
    var failed by remember { mutableStateOf<Map<String, String>>(emptyMap()) }

    val play = rememberOnlinePlayback(
        onPlayTracks = onPlayTracks,
        onAppendQueue = onAppendQueue,
        onError = { message = it },
        onBusy = { busyId = it },
        onPrependQueue = onPrependQueue,
        onFailed = { songId, reason -> failed = failed + (songId to reason) },
        // 之前标红过的再点一次成功，就把红标摘掉：预取阶段的失败可能只是一次超时
        onPlayable = { songId -> if (failed.containsKey(songId)) failed = failed - songId },
    )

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
                Icon(rememberSymbolPainter(MiuixIcons.Symbol.Back), contentDescription = "返回", modifier = Modifier.size(24.dp))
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
            // 底部留出胶囊高度：不加的话最后一行会被悬浮的播放胶囊压住
            contentPadding = PaddingValues(bottom = 104.dp),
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
                        // 解析失败 / 接口限制都显示在这里，不再静默
                        if (message.isNotBlank()) {
                            Text(
                                text = message,
                                fontSize = 11.5.sp,
                                color = if (message.startsWith("《") || message.startsWith("已跳过") || message.startsWith("这几首")) {
                                    ErrorRed
                                } else {
                                    colors.onBackgroundVariant
                                },
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (failed.isNotEmpty()) {
                            Text(
                                // 只有「真的点过、真的没拿到地址」才会进这个表；
                                // 后台预取失败不再标红，所以这个数字不会一动就几十
                                text = "${failed.size} 首试过播不了（已标红，再点一次会重试）",
                                fontSize = 11.5.sp,
                                color = ErrorRed,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            itemsIndexed(
                items = current.tracks,
                key = { _, song -> "pl-${song.source.name}-${song.id}" },
            ) { index, song ->
                val busy = busyId == song.id
                // 选中态靠 onlineId + onlineSource 配对：Track.id 是本地散列，和列表 id 不是一回事
                val playing = nowPlaying?.onlineId == song.id &&
                    nowPlaying.onlineSource == song.source.name
                val failure = failed[song.id]
                Row(
                    Modifier
                        .fillMaxWidth()
                        // 选中：整行主色淡底 + 左侧竖条，和未选中一眼能分开
                        .background(
                            if (playing) colors.primary.copy(alpha = 0.10f)
                            else androidx.compose.ui.graphics.Color.Transparent,
                        )
                        .clickable(enabled = busyId == null) { play(current.tracks, index) }
                        .padding(horizontal = Insets.page, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .width(3.dp)
                            .height(30.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(
                                if (playing) colors.primary
                                else androidx.compose.ui.graphics.Color.Transparent,
                            ),
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = if (busy) "···" else (index + 1).toString(),
                        fontSize = 12.sp,
                        color = when {
                            busy || playing -> colors.primary
                            failure != null -> ErrorRed
                            else -> colors.onBackgroundVariant
                        },
                        modifier = Modifier.width(24.dp),
                    )
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = song.title,
                            fontSize = 14.5.sp,
                            fontWeight = if (playing) FontWeight.SemiBold else FontWeight.Medium,
                            color = when {
                                failure != null -> ErrorRed
                                playing || busy -> colors.primary
                                else -> colors.onBackground
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            // 播不了时把原因顶到副标题，用户不用长按也不用翻日志
                            text = failure
                                ?: (song.artist + if (song.album.isNotBlank()) " · ${song.album}" else ""),
                            fontSize = 11.5.sp,
                            color = if (failure != null) ErrorRed.copy(alpha = 0.85f) else colors.onBackgroundVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = formatDuration(song.durationMs),
                        fontSize = 11.5.sp,
                        color = if (playing) colors.primary else colors.onBackgroundVariant,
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

/** 解析失败的提示色：深浅色主题下都能看清的红。 */
private val ErrorRed = androidx.compose.ui.graphics.Color(0xFFE5484D)
