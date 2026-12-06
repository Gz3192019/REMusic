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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import com.re.music.data.TrackText
import com.re.music.data.online.OnlineSearch
import com.re.music.data.online.OnlineSong
import com.re.music.data.online.Resolve
import com.re.music.ui.shell.rememberRemoteArt
import com.re.music.data.online.Source
import com.re.music.ui.design.Insets
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Download
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 搜索页（push 页）。
 *
 * 一个输入框同时覆盖「本地曲库 + 五个在线平台」：本地命中排在前面，在线结果按源打标签。
 * 点在线结果会先解析直链再交给播放层 —— 解不出来（QQ 未登录、酷狗需签名）就在页面上直说，
 * 不做"点了没反应"这种假动作。
 */
/**
 * 搜索页的会话状态。
 *
 * 为什么要提到外面：搜索页是 push 页，点一首歌进播放页时它会整页退出组合
 * （`openPush` 落位后把底板 `underRoute` 撤掉，见 AppShell），页面里 `remember` 的东西
 * 随之全部销毁 —— 返回时关键词、结果、滚动位置都没了，只能重搜一遍。
 * 状态挂在 AppShell 的 remember 上就能跨页存活。
 */
@Stable
class SearchSession {
    var keyword by mutableStateOf("")
    var selected by mutableStateOf<Source?>(null)
    var localOnly by mutableStateOf(false)
    var online by mutableStateOf<List<OnlineSong>>(emptyList())
    var local by mutableStateOf<List<Track>>(emptyList())
    var loading by mutableStateOf(false)
    var message by mutableStateOf("")
    var lastQuery by mutableStateOf("")
    /** 列表滚动位置：返回时停在上次看到的那一行，而不是跳回顶部 */
    val listState = LazyListState()
    /** 点歌序号：连续点两首时，先点那首的解析可能后回来，靠它作废旧结果 */
    var playToken by mutableStateOf(0)
}

@Composable
fun SearchPage(
    localTracks: List<Track>,
    session: SearchSession,
    onBack: () -> Unit,
    onPlayLocal: (Track) -> Unit,
    onPlayOnline: (OnlineSong, String) -> Unit,
    onDownload: (OnlineSong) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val scope = rememberCoroutineScope()
    val s = session

    fun runSearch() {
        val q = s.keyword.trim()
        if (q.isBlank() || s.loading) return
        s.lastQuery = q
        s.loading = true
        s.message = ""
        s.online = emptyList()

        val localHit = if (s.selected != null) {
            emptyList()
        } else {
            localTracks.filter { t ->
                t.title.contains(q, ignoreCase = true) ||
                    t.artist.contains(q, ignoreCase = true) ||
                    t.album.contains(q, ignoreCase = true)
            }
        }
        s.local = localHit

        if (s.localOnly) {
            s.loading = false
            if (localHit.isEmpty()) s.message = "本地没有匹配的曲目"
            return
        }

        // 先取一次快照：协程里读可空 state 会被后续重组改掉，用 !! 有 NPE 风险
        val target = s.selected
        scope.launch {
            // 不能用 runCatching 包整段：它会连 CancellationException 一起吞掉，
            // 页面退出时协程被取消也会被当成「搜索失败」，而且 loading 会一直留在 true
            // （状态现在挂在 session 上，页面销毁不会重置，下次进来就再也搜不动）。
            try {
                val list = if (target == null) {
                    OnlineSearch.searchAll(q)
                } else {
                    OnlineSearch.search(target, q, 20)
                }
                s.online = list
                if (list.isEmpty() && localHit.isEmpty()) s.message = "没有搜到结果"
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                s.message = "在线搜索失败：${e.message ?: "网络不可用"}"
            } finally {
                s.loading = false
            }
        }
    }

    fun playOnline(song: OnlineSong) {
        if (!song.source.playable) {
            s.message = "${song.source.label} 目前只做搜索：播放接口需要签名/登录，排在 D2 里"
            return
        }
        // 连着点两首时，先点那首的解析可能后一个回来；不挡住就会把后点的替换掉，
        // 用户看到的是「列表里点的是 B，播出来是 A」
        s.playToken += 1
        val token = s.playToken
        // 解析可能要几秒（洛雪脚本 + 跨平台兜底），先给个可见反馈，别像「点了没反应」
        s.message = "正在解析：${song.title}…"
        scope.launch {
            val url = try {
                Resolve.url(song)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            if (token != s.playToken) return@launch
            if (url.isNullOrBlank()) {
                // Resolve 已经把「本平台 / 洛雪源 / 跨平台同名」三层的失败原因攒起来了
                s.message = Resolve.lastReason.ifBlank {
                    "${song.source.label}：没有可用的直链（付费或版权限制）"
                }
            } else {
                s.message = ""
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
                Icon(rememberSymbolPainter(MiuixIcons.Symbol.Back), contentDescription = "返回", modifier = Modifier.size(24.dp))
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
                value = s.keyword,
                onValueChange = { s.keyword = it },
                label = "歌名 / 歌手 / 专辑",
                useLabelAsPlaceholder = true,
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { runSearch() }),
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(10.dp))
            Button(onClick = { runSearch() }, enabled = !s.loading) {
                Text(if (s.loading) "搜索中" else "搜索", fontSize = 14.sp)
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
                SourceChip(label = "全部", selected = s.selected == null && !s.localOnly) {
                    s.selected = null
                    s.localOnly = false
                }
            }
            item {
                SourceChip(label = "本地", selected = s.localOnly) {
                    s.selected = null
                    s.localOnly = true
                }
            }
            items(Source.all, key = { it.name }) { source ->
                SourceChip(label = source.label, selected = s.selected == source) {
                    s.selected = source
                    s.localOnly = false
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        if (s.message.isNotBlank()) {
            Text(
                text = s.message,
                fontSize = 12.5.sp,
                color = colors.onBackgroundVariant,
                modifier = Modifier.padding(horizontal = Insets.page),
            )
        }
        if (s.lastQuery.isNotBlank() && (s.local.isNotEmpty() || s.online.isNotEmpty())) {
            Text(
                text = "「$s.lastQuery」本地 ${s.local.size} 条 · 在线 ${s.online.size} 条",
                fontSize = 12.sp,
                color = colors.onBackgroundVariant,
                modifier = Modifier.padding(horizontal = Insets.page, vertical = 6.dp),
            )
        }

        LazyColumn(
            state = s.listState,
            contentPadding = PaddingValues(bottom = 28.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(s.local, key = { "local-${it.id}" }) { track ->
                ResultRow(
                    title = track.title,
                    subtitle = buildString {
                        append(track.artist)
                        // 专辑名走同一层清洗：文件里写坏的「J Ⅲ MP3 Player」这类不再占一行
                        val albumText = TrackText.album(track)
                        if (albumText.isNotBlank()) append(" · ").append(albumText)
                        if (track.durationMs > 0) append(" · ").append(mmss(track.durationMs))
                    },
                    badge = "本地",
                    dimmed = false,
                    coverUrl = track.coverUrl,
                    onClick = { onPlayLocal(track) },
                )
            }
            items(s.online, key = { "${it.source.name}-${it.id}" }) { song ->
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
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Download),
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

