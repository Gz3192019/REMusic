package com.re.music.feature.search

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.data.Track
import com.re.music.data.online.GdMusic
import com.re.music.data.online.OnlineSearch
import com.re.music.data.online.OnlineSong
import com.re.music.data.online.Resolve
import com.re.music.data.online.Source
import com.re.music.data.track.TrackText
import com.re.music.ui.design.ImmersiveSubPage
import com.re.music.ui.design.Insets
import com.re.music.ui.design.LocalSubPageTopInset
import com.re.music.ui.design.UiStylePrefs
import com.re.music.ui.shell.rememberRemoteArt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Download
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 搜索页（push 页）。
 *
 * 一个输入框同时覆盖「本地曲库 + 多个在线来源」：本地命中排在前面，在线结果按源打标签。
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
class SearchSession(initialOnlineSource: Source? = null) {
    // v-1.0.56：关键词改用 TextFieldState 承载（Miuix 的 value/onValueChange 版 TextField 已弃用）。
    // 页面销毁重进时状态照样活在 Session 里；外部只读 keyword，写入统一走 keywordField。
    val keywordField = TextFieldState()
    val keyword: String get() = keywordField.text.toString()
    var selected by mutableStateOf(initialOnlineSource)
    // 默认只搜本地：进搜索页先拿本地命中（零请求、毫秒级），要在线再去点平台。
    // 以前默认是「全部」，输入一个字就把五个平台的搜索全发出去，弱网下按钮长时间灰着。
    // v1.0.63：上次选过在线来源时恢复该来源（不自动发请求），用户点搜索才联网。
    var localOnly by mutableStateOf(initialOnlineSource == null)
    /** 上次选中的在线来源：本地无结果时一键「搜在线」默认用它，切回本地也不丢。 */
    var lastOnlineSource by mutableStateOf(initialOnlineSource)
    var online by mutableStateOf<List<OnlineSong>>(emptyList())
    var local by mutableStateOf<List<Track>>(emptyList())
    var loading by mutableStateOf(false)
    var message by mutableStateOf("")
    var lastQuery by mutableStateOf("")
    /** 列表滚动位置：返回时停在上次看到的那一行，而不是跳回顶部 */
    val listState = LazyListState()
    /** 点歌序号：连续点两首时，先点那首的解析可能后回来，靠它作废旧结果 */
    var playToken by mutableStateOf(0)
    /** 搜索序号：取消/切源后旧搜索回来也不能覆盖新结果 */
    var searchToken by mutableIntStateOf(0)
}

@Composable
fun SearchPage(
    localTracks: List<Track>,
    session: SearchSession,
    onBack: () -> Unit,
    onPlayLocal: (Track) -> Unit,
    onPlayOnline: (OnlineSong, String) -> Unit,
    onDownload: (OnlineSong) -> Unit = {},
    onRememberOnlineSource: (Source) -> Unit = {},
    /** 桌面「全部音乐搜索」快捷方式进入时自动聚焦弹键盘；普通进入默认 false。 */
    autoFocus: Boolean = false,
    onAutoFocusConsumed: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val scope = rememberCoroutineScope()
    val s = session
    val searchFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    LaunchedEffect(autoFocus) {
        if (!autoFocus) return@LaunchedEffect
        // 等进场首帧布局完成再请求焦点，避免页面滑入动画期间焦点请求被吞
        delay(150)
        try {
            searchFocusRequester.requestFocus()
        } catch (_: Throwable) {
        }
        keyboardController?.show()
        onAutoFocusConsumed()
    }
    // v1.0.88：进入搜索页就在后台预热搜索键，首次查询不再临时算全库拼音
    LaunchedEffect(localTracks) {
        withContext(Dispatchers.Default) { warmLocalSearchKeys(localTracks) }
    }
    val mainSources = remember { Source.all.filter { it.gdRoot == null } }
    val gdSubSources = remember { Source.all.filter { it.gdRoot != null } }

    var searchJob by remember { mutableStateOf<Job?>(null) }

    fun cancelActiveSearch() {
        searchJob?.cancel()
        searchJob = null
        s.searchToken += 1
        s.loading = false
    }

    fun runSearch() {
        val q = s.keyword.trim()
        if (q.isBlank()) return
        cancelActiveSearch()
        val token = s.searchToken
        s.lastQuery = q
        s.loading = true
        s.message = ""
        s.online = emptyList()
        s.local = emptyList()

        // 本地过滤挪进协程并切到 Default：原来在点击回调里对全库同步 filter，
        // 5000 首 × 标题/歌手/专辑三个字段的 contains 全压在主线程序上。
        // 先取一份命令快照：协程里读可空 state 会被后续重组改掉，用 !! 有 NPE 风险。
        val localOnly = s.localOnly
        val target = if (localOnly) null else s.selected
        searchJob = scope.launch {
            val localHit = if (localOnly) {
                withContext(Dispatchers.Default) { filterLocalTracks(localTracks, q) }
            } else {
                emptyList()
            }
            if (token != s.searchToken) return@launch
            s.local = localHit
            if (localOnly) {
                s.loading = false
                searchJob = null
                if (localHit.isEmpty()) s.message = "本地没有匹配的曲目"
                return@launch
            }
            // 不能用 runCatching 包整段：它会连 CancellationException 一起吞掉，
            // 页面退出时协程被取消也会被当成「搜索失败」。
            try {
                val list = if (target == null) {
                    OnlineSearch.searchAll(q)
                } else {
                    OnlineSearch.search(target, q, 20)
                }
                if (token != s.searchToken) return@launch
                s.online = list
                if (list.isEmpty() && localHit.isEmpty()) s.message = "没有搜到结果"
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (token == s.searchToken) s.message = "在线搜索失败：${e.message ?: "网络不可用"}"
            } finally {
                if (token == s.searchToken) {
                    s.loading = false
                    searchJob = null
                }
            }
        }
    }

    fun chooseOnline(source: Source) {
        cancelActiveSearch()
        s.selected = source
        s.localOnly = false
        s.lastOnlineSource = source
        s.online = emptyList()
        s.message = ""
        onRememberOnlineSource(source)
        // 已经搜过同一关键词时，切平台直接按新来源重搜；否则只清掉旧结果等用户点搜索
        if (s.keyword.trim().isNotBlank() && s.keyword.trim() == s.lastQuery) runSearch()
    }

    fun chooseLocal() {
        cancelActiveSearch()
        s.selected = null
        s.localOnly = true
        s.online = emptyList()
        s.message = ""
        if (s.keyword.trim().isNotBlank() && s.keyword.trim() == s.lastQuery) runSearch()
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

    ImmersiveSubPage(
        title = "搜索",
        onBack = onBack,
        modifier = modifier,
    ) {
        Spacer(Modifier.fillMaxWidth().height(LocalSubPageTopInset.current))

        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Insets.page),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextField(
                state = s.keywordField,
                label = "歌名 / 歌手 / 专辑",
                useLabelAsPlaceholder = true,
                lineLimits = TextFieldLineLimits.SingleLine,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                onKeyboardAction = KeyboardActionHandler { runSearch() },
                modifier = Modifier.weight(1f).focusRequester(searchFocusRequester),
            )
            Spacer(Modifier.width(10.dp))
            // 不能用 enabled = !loading：Miuix 的禁用态就是一块灰底，搜索中整颗按钮变灰，
            // 看起来像"卡住了"。保持可点（runSearch 自己挡重复触发），搜索中换成转圈 + 文案。
            Button(onClick = { runSearch() }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (s.loading) {
                        SearchSpinner(size = 13.dp, color = colors.onPrimary)
                        Spacer(Modifier.width(7.dp))
                    }
                    Text(if (s.loading) "搜索中" else "搜索", fontSize = 14.sp)
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // 来源：本地（默认）+ 在线平台。
        // v1.0.63：主行把 7 个 GD 独立子源折叠进「GD 音乐台」下的二级筛选——
        // 主行只留 5 个原生平台 + GD 音乐台 + 脚本源，不再横向挤成一长条。
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = Insets.page),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                SourceChip(label = "本地", selected = s.localOnly) {
                    chooseLocal()
                }
            }
            items(mainSources, key = { it.name }) { source ->
                val active = if (source == Source.GD) s.selected?.isGd == true else s.selected == source
                SourceChip(label = source.label, selected = active) {
                    chooseOnline(source)
                }
            }
        }

        // GD 二级筛选：精选聚合（JOOX/TIDAL/网易云）+ 7 个独立子源短名。
        if (!s.localOnly && s.selected?.isGd == true) {
            Spacer(Modifier.height(6.dp))
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = Insets.page),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    SourceChip(label = "精选聚合", selected = s.selected == Source.GD) {
                        chooseOnline(Source.GD)
                    }
                }
                items(gdSubSources, key = { "gd-${it.name}" }) { source ->
                    SourceChip(
                        label = source.label.removePrefix("GD·"),
                        selected = s.selected == source,
                    ) {
                        chooseOnline(source)
                    }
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
        // 本地无结果时不用再让用户自己去找平台：一键切到上次选过的在线源（没选过用网易云）并立即搜。
        if (!s.loading && s.localOnly && s.lastQuery.isNotBlank() &&
            s.keyword.trim() == s.lastQuery && s.local.isEmpty()
        ) {
            val suggested = s.lastOnlineSource ?: Source.NETEASE
            Box(Modifier.padding(horizontal = Insets.page, vertical = 4.dp)) {
                Button(onClick = {
                    chooseOnline(suggested)
                }) {
                    Text("搜在线：${suggested.label}", fontSize = 13.sp)
                }
            }
        }
        if (s.lastQuery.isNotBlank() && (s.local.isNotEmpty() || s.online.isNotEmpty())) {
            Text(
                // 注意花括号：写成 "$s.lastQuery" 只会替换 $s，后面 ".lastQuery" 是字面量，
                // 结果会把 SearchSession 的 toString（release 下被 R8 改名成 cv2@xxxx）显示出来。
                text = if (s.localOnly) {
                    "「${s.lastQuery}」本地 ${s.local.size} 条"
                } else {
                    "「${s.lastQuery}」本地 ${s.local.size} 条 · 在线 ${s.online.size} 条"
                },
                fontSize = 12.sp,
                color = colors.onBackgroundVariant,
                modifier = Modifier.padding(horizontal = Insets.page, vertical = 6.dp),
            )
        }

        // 搜索中的可视化：以前只有按钮上两个字变灰，弱网下看不出到底在动还是在死。
        // 这里用跳动的频谱条占住结果区，顺带说明正在搜哪个范围。
        if (s.loading && s.local.isEmpty() && s.online.isEmpty()) {
            SearchingPanel(
                keyword = s.lastQuery.ifBlank { s.keyword.trim() },
                scopeLabel = if (s.localOnly) "本地曲库" else (s.selected?.label ?: "在线平台"),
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
                        if (song.source == Source.GD) {
                            val sub = GdMusic.subLabel(song)
                            if (sub.isNotBlank()) append(" · GD·").append(sub)
                        }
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
    if (UiStylePrefs.isMiuix()) {
        Button(
            onClick = onClick,
            cornerRadius = 12.dp,
            minHeight = 32.dp,
            minWidth = 0.dp,
            insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            colors = if (selected) ButtonDefaults.buttonColorsPrimary() else ButtonDefaults.buttonColors(),
        ) {
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                maxLines = 1,
                softWrap = false,
            )
        }
        return
    }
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

@Composable
private fun mmss(ms: Long): String {
    val sec = (ms / 1000).coerceAtLeast(0)
    return "${sec / 60}:${(sec % 60).toString().padStart(2, '0')}"
}

/**
 * 搜索中的占位面板。
 *
 * 之所以不用一条 CircularProgressIndicator：这个页面的搜索是「一路并发打接口」，
 * 用时不确定（本地毫秒级、在线可能几秒），转圈时间一长就像卡死。跳动的频谱条 + 明确的
 * 搜索范围，能让人分清「在动」和「没了」。
 */
@Composable
private fun SearchingPanel(keyword: String, scopeLabel: String) {
    val colors = MiuixTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 46.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SpectrumBars(width = 96.dp, height = 26.dp, color = colors.primary)
        Spacer(Modifier.height(14.dp))
        Text(
            text = if (keyword.isBlank()) "正在搜索…" else "正在搜索「$keyword」",
            fontSize = 13.sp,
            color = colors.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
        Text(text = scopeLabel, fontSize = 11.5.sp, color = colors.onBackgroundVariant)
    }
}

/** 七根错相位跳动的条，1 秒一轮。 */
@Composable
private fun SpectrumBars(width: Dp, height: Dp, color: Color) {
    val transition = rememberInfiniteTransition(label = "searching")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "phase",
    )
    val bars = 7
    Canvas(Modifier.size(width, height)) {
        val slot = size.width / (bars * 2f - 1f)
        for (i in 0 until bars) {
            // 三角波 0→1→0，每条错开 1/7 相位：整体看起来像一段跑动的频谱
            val p = (phase + i / bars.toFloat()) % 1f
            val k = if (p < 0.5f) p * 2f else (1f - p) * 2f
            val h = size.height * (0.22f + 0.78f * k)
            drawRoundRect(
                color = color,
                topLeft = Offset(i * slot * 2f, size.height - h),
                size = Size(slot, h),
                cornerRadius = CornerRadius(slot / 2f, slot / 2f),
            )
        }
    }
}

/** 按钮上的小转圈（整圈 850ms，110° 弧，避免细线在深色底上看不见）。 */
@Composable
private fun SearchSpinner(size: Dp, color: Color) {
    val transition = rememberInfiniteTransition(label = "spinner")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "angle",
    )
    Canvas(Modifier.size(size)) {
        drawArc(
            color = color,
            startAngle = angle,
            sweepAngle = 110f,
            useCenter = false,
            style = Stroke(width = this.size.minDimension * 0.18f, cap = StrokeCap.Round),
        )
    }
}

