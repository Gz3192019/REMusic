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
import com.re.music.data.Track
import com.re.music.data.online.MyPlaylistStore
import com.re.music.data.online.OnlineSong
import com.re.music.data.online.PlaylistHub
import com.re.music.data.online.Source
import com.re.music.ui.design.Insets
import com.re.music.ui.design.Radii
import com.re.music.ui.shell.rememberRemoteArt
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Back
import top.yukonga.miuix.kmp.theme.MiuixTheme

private data class RecommendSection(
    val title: String,
    val source: Source,
    val lists: List<PlaylistHub.ListRef>,
)

/**
 * 发现页（v0.15.6）：每日推荐 + 三平台推荐歌单 + 歌单导入。
 *
 * 数据全部来自 [PlaylistHub] 实测过的接口；拉不到就显示原因，
 * 不做「假装有内容」的空白卡片。
 */
@Composable
fun DiscoverPage(
    onBack: () -> Unit,
    onPlayTracks: (List<Track>, Int) -> Unit,
    onOpenAccounts: () -> Unit,
    onAppendQueue: (List<Track>) -> Unit = {},
    onPrependQueue: (List<Track>) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val scope = rememberCoroutineScope()

    var input by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var busyId by remember { mutableStateOf<String?>(null) }
    val play = rememberOnlinePlayback(
        onPlayTracks = onPlayTracks,
        onAppendQueue = onAppendQueue,
        onError = { message = it },
        onBusy = { busyId = it },
        onPrependQueue = onPrependQueue,
    )

    var dailyTracks by remember { mutableStateOf<List<OnlineSong>>(emptyList()) }
    var dailyNote by remember { mutableStateOf("正在拉取每日推荐…") }
    var sections by remember { mutableStateOf<List<RecommendSection>>(emptyList()) }
    var recommendLoaded by remember { mutableStateOf(false) }

    var opened by remember { mutableStateOf<PlaylistHub.PlaylistPage?>(null) }
    var opening by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val recs = buildList {
            listOf(Source.NETEASE, Source.KUGOU, Source.QQ).forEach { source ->
                val lists = PlaylistHub.recommend(source, 12)
                if (lists.isNotEmpty()) add(RecommendSection(source.label, source, lists))
            }
        }
        sections = recs
        recommendLoaded = true
        val daily = PlaylistHub.daily()
        dailyTracks = daily.tracks
        dailyNote = daily.message
    }

    fun openTarget() {
        val target = PlaylistHub.parse(input)
        if (target == null) {
            message = "没认出歌单：粘完整链接（含 playlist / dissid / specialid / pid），或直接输数字 ID"
            return
        }
        message = ""
        opening = true
        opened = null
        scope.launch {
            runCatching { PlaylistHub.open(target) }
                .onSuccess { page ->
                    opened = page
                    // v0.15.47：导入过的歌单记进「我的歌单」台账，曲库首页入口点进去就能看到
                    MyPlaylistStore.addImported(
                        MyPlaylistStore.Entry(
                            source = page.source,
                            id = page.id,
                            name = page.name,
                            cover = page.cover,
                            count = if (page.total > 0) page.total else page.tracks.size,
                            origin = MyPlaylistStore.Origin.IMPORTED,
                        ),
                    )
                    if (page.tracks.isEmpty()) message = "这个歌单没拉到曲目"
                }
                .onFailure { message = it.message ?: "打开失败" }
            opening = false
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
            IconButton(onClick = {
                if (opened != null) {
                    opened = null
                    message = ""
                } else {
                    onBack()
                }
            }) {
                Icon(MiuixIcons.Back, contentDescription = "返回", modifier = Modifier.size(24.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = opened?.name ?: "发现",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = opened?.let { "${it.source.label} · ${it.tracks.size} 首" }
                        ?: "每日推荐 · 推荐歌单 · 歌单导入",
                    fontSize = 11.5.sp,
                    color = colors.onBackgroundVariant,
                )
            }
        }

        val page = opened
        if (page != null) {
            if (page.note.isNotBlank()) {
                Text(
                    text = page.note,
                    fontSize = 12.sp,
                    color = colors.onBackgroundVariant,
                    modifier = Modifier.padding(horizontal = Insets.page, vertical = 4.dp),
                )
            }
            LazyColumn(
                contentPadding = PaddingValues(bottom = 28.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(page.tracks, key = { "open-${it.source.name}-${it.id}" }) { song ->
                    SongRow(song, busy = busyId == song.id) {
                        play(page.tracks, page.tracks.indexOf(song))
                    }
                }
            }
            return@Column
        }

        LazyColumn(
            // 底部留出胶囊高度（push 页底部叠了播放胶囊）
            contentPadding = PaddingValues(bottom = 108.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item {
                // ---------- 导入 ----------
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Insets.page)
                        .padding(top = 4.dp, bottom = 12.dp)
                        .clip(RoundedCornerShape(Radii.md))
                        .background(colors.surface)
                        .padding(12.dp),
                ) {
                    Text(
                        text = "导入歌单",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onBackground,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "粘链接或 ID：网易云 / QQ / 酷狗（前 10 首）/ 酷我（需登录）",
                        fontSize = 11.5.sp,
                        color = colors.onBackgroundVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    TextField(
                        value = input,
                        onValueChange = { input = it },
                        label = "https://music.163.com/playlist?id=…",
                        useLabelAsPlaceholder = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        Button(onClick = { openTarget() }, enabled = !opening) {
                            Text(if (opening) "打开中…" else "打开", fontSize = 13.sp)
                        }
                    }
                }
            }

            if (message.isNotBlank()) {
                item {
                    Text(
                        text = message,
                        fontSize = 12.5.sp,
                        color = colors.onBackgroundVariant,
                        modifier = Modifier.padding(horizontal = Insets.page, vertical = 4.dp),
                    )
                }
            }

            // ---------- 每日推荐 ----------
            item {
                SectionTitle("每日推荐")
                if (dailyTracks.isEmpty()) {
                    Column(Modifier.padding(horizontal = Insets.page)) {
                        Text(
                            text = dailyNote,
                            fontSize = 12.5.sp,
                            color = colors.onBackgroundVariant,
                        )
                        Spacer(Modifier.height(6.dp))
                        Button(onClick = onOpenAccounts) {
                            Text("去登录网易云", fontSize = 13.sp)
                        }
                    }
                } else {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = Insets.page, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(dailyTracks.take(20), key = { "daily-${it.id}" }) { song ->
                            SongCard(song, busy = busyId == song.id) {
                                val shown = dailyTracks.take(20)
                                play(shown, shown.indexOf(song))
                            }
                        }
                    }
                }
            }

            // ---------- 推荐歌单 ----------
            items(sections, key = { "sec-${it.source.name}" }) { section ->
                Column {
                    SectionTitle("${section.title}推荐歌单")
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = Insets.page, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(section.lists, key = { "pl-${it.source.name}-${it.id}" }) { ref ->
                            PlaylistCard(ref = ref) {
                                input = ref.id
                                message = ""
                                opening = true
                                scope.launch {
                                    runCatching { PlaylistHub.open(PlaylistHub.Target(ref.source, ref.id)) }
                                        .onSuccess { opened = it }
                                        .onFailure { message = it.message ?: "打开失败" }
                                    opening = false
                                }
                            }
                        }
                    }
                }
            }

            if (recommendLoaded && sections.isEmpty()) {
                item {
                    Text(
                        text = "推荐歌单没拉到，检查一下网络再重进",
                        fontSize = 12.5.sp,
                        color = colors.onBackgroundVariant,
                        modifier = Modifier.padding(horizontal = Insets.page, vertical = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(title: String) {
    Text(
        text = title,
        fontSize = 15.sp,
        fontWeight = FontWeight.SemiBold,
        color = MiuixTheme.colorScheme.onBackground,
        modifier = Modifier.padding(horizontal = Insets.page, vertical = 8.dp),
    )
}

@Composable
private fun PlaylistCard(ref: PlaylistHub.ListRef, onClick: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    Column(
        Modifier
            .width(104.dp)
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val art = rememberRemoteArt(ref.cover)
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
            text = ref.name,
            fontSize = 12.sp,
            color = colors.onBackground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        val sub = when {
            ref.count > 0 -> "${ref.count} 首"
            ref.subtitle.isNotBlank() -> ref.subtitle
            else -> ref.source.label
        }
        Text(text = sub, fontSize = 10.5.sp, color = colors.onBackgroundVariant)
    }
}

@Composable
private fun SongCard(song: OnlineSong, busy: Boolean = false, onClick: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    Column(
        Modifier
            .width(96.dp)
            .clickable(onClick = onClick),
    ) {
        val art = rememberRemoteArt(song.coverUrl)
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
            text = if (busy) "解析中…" else song.title,
            fontSize = 12.sp,
            color = if (busy) colors.primary else colors.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = song.artist,
            fontSize = 10.5.sp,
            color = colors.onBackgroundVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SongRow(song: OnlineSong, busy: Boolean = false, onClick: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    val art = rememberRemoteArt(song.coverUrl)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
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
