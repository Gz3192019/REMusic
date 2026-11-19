package com.re.music.feature.search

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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.data.Track
import com.re.music.data.online.OnlineSearch
import com.re.music.data.online.OnlineSong
import com.re.music.data.online.Resolve
import com.re.music.ui.shell.rememberRemoteArt
import com.re.music.data.online.Source
import com.re.music.ui.design.Insets
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Back
import top.yukonga.miuix.kmp.icon.extended.Download
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 搜索页（push 页）。
 *
 * 一个输入框同时覆盖「本地曲库 + 五个在线平台」：本地命中排在前面，在线结果按源打标签。
 * 点在线结果会先解析直链再交给播放层 —— 解不出来（QQ 未登录、酷狗需签名）就在页面上直说，
 * 不做"点了没反应"这种假动作。
 */
@Composable
fun SearchPage(
    localTracks: List<Track>,
    onBack: () -> Unit,
    onPlayLocal: (Track) -> Unit,
    onPlayOnline: (OnlineSong, String) -> Unit,
    onDownload: (OnlineSong) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val scope = rememberCoroutineScope()

    var keyword by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<Source?>(null) }
    var localOnly by remember { mutableStateOf(false) }
    var online by remember { mutableStateOf<List<OnlineSong>>(emptyList()) }
    var local by remember { mutableStateOf<List<Track>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var lastQuery by remember { mutableStateOf("") }

    fun runSearch() {
        val q = keyword.trim()
        if (q.isBlank() || loading) return
        lastQuery = q
        loading = true
        message = ""
        online = emptyList()

        val localHit = if (selected != null) {
            emptyList()
        } else {
            localTracks.filter { t ->
                t.title.contains(q, ignoreCase = true) ||
                    t.artist.contains(q, ignoreCase = true) ||
                    t.album.contains(q, ignoreCase = true)
            }
        }
        local = localHit

        if (localOnly) {
            loading = false
            if (localHit.isEmpty()) message = "本地没有匹配的曲目"
            return
        }

        // 先取一次快照：协程里读可空 state 会被后续重组改掉，用 !! 有 NPE 风险
        val target = selected
        scope.launch {
            val result = runCatching {
                if (target == null) {
                    OnlineSearch.searchAll(q)
                } else {
                    OnlineSearch.search(target, q, 20)
                }
            }
            loading = false
            result.onSuccess {
                online = it
                if (it.isEmpty() && localHit.isEmpty()) message = "没有搜到结果"
            }.onFailure {
                message = "在线搜索失败：${it.message ?: "网络不可用"}"
            }
        }
    }

    fun playOnline(song: OnlineSong) {
        if (!song.source.playable) {
            message = "${song.source.label} 目前只做搜索：播放接口需要签名/登录，排在 D2 里"
            return
        }
        scope.launch {
            message = ""
            val url = runCatching { Resolve.url(song) }.getOrNull()
            if (url.isNullOrBlank()) {
                message = when (song.source) {
                    Source.QQ -> "QQ 音乐：这首需要登录账号才拿得到播放地址（去设置 → 账号登录）"
                    Source.PLUGIN -> "脚本源：脚本没给直链（可能只做了搜索，或这首要换脚本解析）"
                    else -> "${song.source.label}：这首没有可用的免费直链（付费或版权限制）"
                }
            } else {
                onPlayOnline(song, url)
            }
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
            Text(
                text = "搜索",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = colors.onBackground,
                modifier = Modifier.weight(1f),
            )
        }

        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Insets.page),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextField(
                value = keyword,
                onValueChange = { keyword = it },
                label = "歌名 / 歌手 / 专辑",
                useLabelAsPlaceholder = true,
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { runSearch() }),
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(10.dp))
            Button(onClick = { runSearch() }, enabled = !loading) {
                Text(if (loading) "搜索中" else "搜索", fontSize = 14.sp)
            }
        }

        Spacer(Modifier.height(10.dp))

        // 来源：本地 + 五平台，窄屏放不下就横向滚，绝不把字挤成竖排
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = Insets.page),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                SourceChip(label = "全部", selected = selected == null && !localOnly) {
                    selected = null
                    localOnly = false
                }
            }
            item {
                SourceChip(label = "本地", selected = localOnly) {
                    selected = null
                    localOnly = true
                }
            }
            items(Source.all, key = { it.name }) { source ->
                SourceChip(label = source.label, selected = selected == source) {
                    selected = source
                    localOnly = false
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        if (message.isNotBlank()) {
            Text(
                text = message,
                fontSize = 12.5.sp,
                color = colors.onBackgroundVariant,
                modifier = Modifier.padding(horizontal = Insets.page),
            )
        }
        if (lastQuery.isNotBlank() && (local.isNotEmpty() || online.isNotEmpty())) {
            Text(
                text = "「$lastQuery」本地 ${local.size} 条 · 在线 ${online.size} 条",
                fontSize = 12.sp,
                color = colors.onBackgroundVariant,
                modifier = Modifier.padding(horizontal = Insets.page, vertical = 6.dp),
            )
        }

        LazyColumn(
            contentPadding = PaddingValues(bottom = 28.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(local, key = { "local-${it.id}" }) { track ->
                ResultRow(
                    title = track.title,
                    subtitle = buildString {
                        append(track.artist)
                        if (track.album.isNotBlank()) append(" · ").append(track.album)
                        if (track.durationMs > 0) append(" · ").append(mmss(track.durationMs))
                    },
                    badge = "本地",
                    dimmed = false,
                    coverUrl = track.coverUrl,
                    onClick = { onPlayLocal(track) },
                )
            }
            items(online, key = { "${it.source.name}-${it.id}" }) { song ->
                ResultRow(
                    title = song.title,
                    subtitle = buildString {
                        append(song.artist)
                        if (song.album.isNotBlank()) append(" · ").append(song.album)
                        if (song.durationMs > 0) append(" · ").append(mmss(song.durationMs))
                        if (!song.source.playable) append(" · 仅搜索")
                    },
                    badge = song.source.label,
                    dimmed = !song.source.playable,
                    coverUrl = song.coverUrl,
                    onClick = { playOnline(song) },
                    onDownload = if (song.source.playable) ({ onDownload(song) }) else null,
                )
            }
        }
    }
}

@Composable
private fun ResultRow(
    title: String,
    subtitle: String,
    badge: String,
    dimmed: Boolean,
    coverUrl: String = "",
    onDownload: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val art = rememberRemoteArt(coverUrl)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = Insets.page)
            .padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(40.dp)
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
                text = title,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
                color = if (dimmed) colors.onBackground.copy(alpha = 0.72f) else colors.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                fontSize = 11.5.sp,
                color = colors.onBackgroundVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(10.dp))
        Box(
            Modifier
                .clip(RoundedCornerShape(50))
                .background(colors.surface)
                .padding(horizontal = 8.dp, vertical = 3.dp),
        ) {
            Text(text = badge, fontSize = 10.5.sp, color = colors.onBackgroundVariant)
        }
        if (onDownload != null) {
            IconButton(onClick = onDownload, modifier = Modifier.size(34.dp)) {
                Icon(
                    imageVector = MiuixIcons.Download,
                    contentDescription = "下载到本地",
                    modifier = Modifier.size(18.dp),
                    tint = colors.onBackgroundVariant,
                )
            }
        }
    }
}

@Composable
private fun SourceChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) colors.primary.copy(alpha = 0.18f) else colors.surface)
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) colors.primary else colors.onBackground,
            maxLines = 1,
            softWrap = false,
        )
    }
}

private fun mmss(ms: Long): String {
    val sec = (ms / 1000).coerceAtLeast(0)
    return "${sec / 60}:${(sec % 60).toString().padStart(2, '0')}"
}

