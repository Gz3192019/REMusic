package com.re.music.feature.online

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.data.online.NeteaseApi
import com.re.music.data.online.OnlineSong
import com.re.music.ui.design.Insets
import com.re.music.ui.shell.rememberRemoteArt
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Back
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 网络歌单（D4）：网易云账号的「我的歌单 → 歌单曲目」。
 *
 * 依赖 Cookie 登录（设置 → 账号登录 → 网易云）。没登录就只显示一句指路，
 * 不去猜 uid、也不拿别人的歌单充数。
 */
@Composable
fun PlaylistsPage(
    onBack: () -> Unit,
    onPlayTrack: (OnlineSong) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val scope = rememberCoroutineScope()

    var account by remember { mutableStateOf<NeteaseApi.Account?>(null) }
    var checked by remember { mutableStateOf(false) }
    var playlists by remember { mutableStateOf<List<NeteaseApi.Playlist>>(emptyList()) }
    var opened by remember { mutableStateOf<NeteaseApi.Playlist?>(null) }
    var tracks by remember { mutableStateOf<List<OnlineSong>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        loading = true
        val me = NeteaseApi.account()
        account = me
        if (me != null) {
            playlists = NeteaseApi.myPlaylists(me.uid)
            if (playlists.isEmpty()) message = "账号下没有拉到歌单"
        }
        checked = true
        loading = false
    }

    fun open(playlist: NeteaseApi.Playlist) {
        opened = playlist
        tracks = emptyList()
        scope.launch {
            loading = true
            tracks = NeteaseApi.playlistTracks(playlist.id)
            if (tracks.isEmpty()) message = "这个歌单的曲目没拉到"
            loading = false
        }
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
                Text("网络歌单", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = colors.onBackground)
                Text(
                    text = account?.let { "${it.nickname} · ${playlists.size} 个歌单" }
                        ?: if (checked) "未登录网易云" else "正在读取账号…",
                    fontSize = 11.5.sp,
                    color = colors.onBackgroundVariant,
                )
            }
        }

        if (checked && account == null) {
            Column(Modifier.padding(horizontal = Insets.page, vertical = 20.dp)) {
                Text(
                    text = "网络歌单要用网易云账号的 Cookie 认人。先去「设置 → 账号登录 → 网易云」登录，回来再看。",
                    fontSize = 13.sp,
                    color = colors.onBackgroundVariant,
                )
            }
            return@Column
        }

        if (message.isNotBlank()) {
            Text(
                text = message,
                fontSize = 12.5.sp,
                color = colors.onBackgroundVariant,
                modifier = Modifier.padding(horizontal = Insets.page, vertical = 4.dp),
            )
        }

        if (playlists.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = Insets.page, vertical = 6.dp),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
            ) {
                items(playlists, key = { it.id }) { playlist ->
                    Column(
                        Modifier
                            .width(104.dp)
                            .clickable { open(playlist) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        val art = rememberRemoteArt(playlist.coverUrl)
                        Box(
                            Modifier
                                .size(96.dp)
                                .clip(RoundedCornerShape(12.dp))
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
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = playlist.name,
                            fontSize = 12.sp,
                            color = if (opened?.id == playlist.id) colors.primary else colors.onBackground,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${playlist.trackCount} 首",
                            fontSize = 10.5.sp,
                            color = colors.onBackgroundVariant,
                        )
                    }
                }
            }
        }

        opened?.let { playlist ->
            Text(
                text = "「${playlist.name}」· ${tracks.size} 首",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onBackgroundVariant,
                modifier = Modifier.padding(horizontal = Insets.page, vertical = 6.dp),
            )
        }

        if (loading) {
            Text(
                text = "加载中…",
                fontSize = 12.5.sp,
                color = colors.onBackgroundVariant,
                modifier = Modifier.padding(horizontal = Insets.page, vertical = 8.dp),
            )
        }

        if (tracks.isNotEmpty()) {
            LazyColumn(
                contentPadding = PaddingValues(bottom = 28.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(tracks, key = { "pl-${it.id}" }) { song ->
                    val art = rememberRemoteArt(song.coverUrl)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onPlayTrack(song) }
                            .padding(horizontal = Insets.page, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(8.dp))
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
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = song.title,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${song.artist} · ${song.album}",
                                fontSize = 11.5.sp,
                                color = colors.onBackgroundVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}
