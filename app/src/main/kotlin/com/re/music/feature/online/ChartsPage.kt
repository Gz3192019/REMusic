package com.re.music.feature.online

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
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
import com.re.music.data.Track
import com.re.music.data.online.NeteaseApi
import com.re.music.data.online.OnlineSong
import com.re.music.ui.design.ImmersiveSubPage
import com.re.music.ui.design.Insets
import com.re.music.ui.design.LocalSubPageTopInset
import com.re.music.ui.shell.CapsuleListBottomPadding
import com.re.music.ui.shell.rememberRemoteArt
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.ui.semantics.Role

/**
 * 排行榜（P9）：网易云 `api/toplist` 的公开榜单，点开用 `api/v6/playlist/detail` 取曲目。
 *
 * 不需要登录 —— 榜单是公开的，登录只影响"我的歌单"。曲目播放仍走 outer 直链（VIP 曲目会被拦）。
 */
@Composable
fun ChartsPage(
    onBack: () -> Unit,
    onPlayTracks: (List<Track>, Int) -> Unit,
    onAppendQueue: (List<Track>) -> Unit = {},
    onPrependQueue: (List<Track>) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val scope = rememberCoroutineScope()

    var charts by remember { mutableStateOf<List<NeteaseApi.Chart>>(emptyList()) }
    var opened by remember { mutableStateOf<NeteaseApi.Chart?>(null) }
    var tracks by remember { mutableStateOf<List<OnlineSong>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    /** 正在解析的曲目 id；null = 空闲。 */
    var busyId by remember { mutableStateOf<String?>(null) }
    val play = rememberOnlinePlayback(
        onPlayTracks = onPlayTracks,
        onAppendQueue = onAppendQueue,
        onError = { message = it },
        onBusy = { busyId = it },
        onPrependQueue = onPrependQueue,
    )

    LaunchedEffect(Unit) {
        loading = true
        charts = NeteaseApi.toplists()
        if (charts.isEmpty()) message = "榜单没有拉到"
        loading = false
    }

    fun open(chart: NeteaseApi.Chart) {
        opened = chart
        tracks = emptyList()
        scope.launch {
            loading = true
            tracks = NeteaseApi.playlistTracks(chart.id)
            if (tracks.isEmpty()) message = "这个榜单的曲目没拉到"
            loading = false
        }
    }

    ImmersiveSubPage(
        title = "排行榜",
        onBack = onBack,
        modifier = modifier,
    ) {
        LazyColumn(
            // 顶部留白走 contentPadding：列表全屏，内容才滚得进顶栏后面
            contentPadding = PaddingValues(top = LocalSubPageTopInset.current, bottom = CapsuleListBottomPadding),
            modifier = Modifier.fillMaxSize(),
        ) {
        if (message.isNotBlank()) {
            item(key = "message") { Text(
                text = message,
                fontSize = 12.5.sp,
                color = colors.onBackgroundVariant,
                modifier = Modifier.padding(horizontal = Insets.page, vertical = 4.dp),
            ) }
        }

        if (charts.isNotEmpty()) {
            item(key = "chart-row") { LazyRow(
                contentPadding = PaddingValues(horizontal = Insets.page, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(charts, key = { it.id }) { chart ->
                    Column(
                        Modifier
                            .width(104.dp)
                            .clickable(role = Role.Button) { open(chart) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        val art = rememberRemoteArt(chart.coverUrl)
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
                            text = chart.name,
                            fontSize = 12.sp,
                            color = if (opened?.id == chart.id) colors.primary else colors.onBackground,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = chart.updateFrequency,
                            fontSize = 10.5.sp,
                            color = colors.onBackgroundVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            } }
        }

        opened?.let { chart ->
            item(key = "opened") { Text(
                text = "「${chart.name}」· ${tracks.size} 首",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onBackgroundVariant,
                modifier = Modifier.padding(horizontal = Insets.page, vertical = 6.dp),
            ) }
        }

        if (loading) {
            item(key = "loading") { Text(
                text = "加载中…",
                fontSize = 12.5.sp,
                color = colors.onBackgroundVariant,
                modifier = Modifier.padding(horizontal = Insets.page, vertical = 8.dp),
            ) }
        }

        if (tracks.isNotEmpty()) {
                // v-1.0.44：改 itemsIndexed，点击时直接用现成的下标，不再 indexOf 整表。
                itemsIndexed(tracks, key = { _, it -> "ch-${it.id}" }) { index, song ->
                    val art = rememberRemoteArt(song.coverUrl)
                    val busy = busyId == song.id
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable(enabled = busyId == null, role = Role.Button) {
                                play(tracks, index)
                            }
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
                                text = if (busy) "正在解析《${song.title}》…" else song.title,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (busy) colors.primary else colors.onBackground,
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
