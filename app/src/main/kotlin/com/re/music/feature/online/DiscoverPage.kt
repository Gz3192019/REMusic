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
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.re.music.data.SettingsStore
import com.re.music.data.Track
import com.re.music.data.online.MyPlaylistStore
import com.re.music.data.online.OnlineSearch
import com.re.music.data.online.OnlineSong
import com.re.music.data.online.PlaylistHub
import com.re.music.data.online.Source
import com.re.music.ui.design.AdaptiveLayout
import com.re.music.ui.design.AdaptiveMultiColumn
import com.re.music.ui.design.ImmersiveSubPage
import com.re.music.ui.design.Insets
import com.re.music.ui.design.LocalSubPageTopInset
import com.re.music.ui.design.Radii
import com.re.music.ui.design.SoftButton
import com.re.music.ui.design.rememberAdaptiveLayoutInfo
import com.re.music.ui.shell.rememberRemoteArt
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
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
    val adaptive = rememberAdaptiveLayoutInfo()
    val sectionMargin = if (adaptive.wideCoverGrid) adaptive.pageMargin else Insets.page
    val detailListMargin = if (adaptive.listColumns > 1 || adaptive.tablet) adaptive.pageMargin else Insets.page

    // v-1.0.56：改用 TextFieldState（value 版 Miuix TextField 已弃用）
    val inputField = rememberTextFieldState()
    var message by remember { mutableStateOf("") }
    var busyId by remember { mutableStateOf<String?>(null) }
    val play = rememberOnlinePlayback(
        onPlayTracks = onPlayTracks,
        onAppendQueue = onAppendQueue,
        onError = { message = it },
        onBusy = { busyId = it },
        onPrependQueue = onPrependQueue,
    )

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
    }

    fun openTarget() {
        val target = PlaylistHub.parse(inputField.text.toString())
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

    // 顶栏走统一外壳：返回键在详情子页里先「回列表」，再退页面
    ImmersiveSubPage(
        title = opened?.name ?: "发现",
        onBack = {
            if (opened != null) {
                opened = null
                message = ""
            } else {
                onBack()
            }
        },
        modifier = modifier,
    ) {
        val page = opened
        if (page != null) {
            LazyColumn(
                // 顶部留白走 contentPadding：列表全屏，内容才滚得进顶栏后面
                contentPadding = PaddingValues(top = LocalSubPageTopInset.current, bottom = 28.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                // 说明文字也放进列表：跟着一起滚走，顶栏后面才有内容可模糊
                if (page.note.isNotBlank()) {
                    item(key = "note") {
                        Text(
                            text = page.note,
                            fontSize = 12.sp,
                            color = colors.onBackgroundVariant,
                            modifier = Modifier.padding(horizontal = detailListMargin, vertical = 4.dp),
                        )
                    }
                }
                if (adaptive.listColumns > 1) {
                    item(key = "tracks-multi") {
                        AdaptiveMultiColumn(
                            items = page.tracks.withIndex().toList(),
                            columns = adaptive.listColumns,
                            horizontalPadding = adaptive.pageMargin,
                            verticalSpacing = 0.dp,
                        ) { indexed ->
                            SongRow(
                                song = indexed.value,
                                busy = busyId == indexed.value.id,
                                horizontalPadding = 0.dp,
                            ) {
                                play(page.tracks, indexed.index)
                            }
                        }
                    }
                } else {
                    itemsIndexed(page.tracks, key = { _, it -> "open-${it.source.name}-${it.id}" }) { index, song ->
                        SongRow(song, busy = busyId == song.id, horizontalPadding = detailListMargin) {
                            play(page.tracks, index)
                        }
                    }
                }
            }
            return@ImmersiveSubPage
        }

        LazyColumn(
            // 顶部留白走 contentPadding：列表全屏，内容才滚得进顶栏后面
            // 底部留出胶囊高度（push 页底部叠了播放胶囊）
            contentPadding = PaddingValues(top = LocalSubPageTopInset.current, bottom = 108.dp),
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
                        state = inputField,
                        label = "https://music.163.com/playlist?id=…",
                        useLabelAsPlaceholder = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        SoftButton(
                            text = if (opening) "打开中…" else "打开",
                            onClick = { openTarget() },
                            enabled = !opening,
                            filled = true,
                        )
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
                DailyRecommendSection(
                    busyId = busyId,
                    onPlay = { list, index -> play(list, index) },
                    onOpenAccounts = onOpenAccounts,
                )
            }

            // ---------- 推荐歌单 ----------
            items(sections, key = { "sec-${it.source.name}" }) { section ->
                Column {
                    SectionTitle("${section.title}推荐歌单", horizontalPadding = sectionMargin)
                    if (adaptive.wideCoverGrid) {
                        AdaptiveMultiColumn(
                            items = section.lists,
                            columns = adaptive.gridColumns,
                            horizontalPadding = adaptive.pageMargin,
                            cellMaxWidthDp = AdaptiveLayout.CoverCellMaxWidthDp,
                            verticalSpacing = 12.dp,
                            modifier = Modifier.padding(vertical = 4.dp),
                        ) { ref ->
                            PlaylistCard(ref = ref, fillWidth = true) {
                                inputField.setTextAndPlaceCursorAtEnd(ref.id)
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
                    } else {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = Insets.page, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(section.lists, key = { "pl-${it.source.name}-${it.id}" }) { ref ->
                                PlaylistCard(ref = ref) {
                                    inputField.setTextAndPlaceCursorAtEnd(ref.id)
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

private val DAILY_SOURCES = listOf(Source.NETEASE, Source.KUGOU, Source.QQ)

private fun dailyChipLabel(s: Source): String = when (s) {
    Source.NETEASE -> "网易云"
    Source.KUGOU -> "酷狗"
    else -> "QQ"
}

/**
 * 多源每日推荐区块（v1.0.92）：网易云 / 酷狗 / QQ 三个胶囊切换。
 * - 默认源：记住上次选择；首次优先已登录网易云，否则酷狗（免登录也能出 30 首日推）。
 * - 酷狗免登录可用（传持久化的访客 dfid/mid 保证同一天日推稳定），登录后自动带 Cookie。
 * - QQ 已登录优先官方每日30首，未登录/接口未开放时用私人雷达兜底并支持「换一批」。
 */
@Composable
private fun DailyRecommendSection(
    busyId: String?,
    onPlay: (List<OnlineSong>, Int) -> Unit,
    onOpenAccounts: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val context = LocalContext.current
    val settings = remember { SettingsStore(context) }
    var source by remember {
        mutableStateOf(
            runCatching { Source.valueOf(settings.lastDailySource) }.getOrNull()
                ?.takeIf { it in DAILY_SOURCES }
                ?: if (OnlineSearch.cookieProvider(Source.NETEASE).isNullOrBlank()) Source.KUGOU else Source.NETEASE,
        )
    }
    var dailyTracks by remember { mutableStateOf<List<OnlineSong>>(emptyList()) }
    var dailyNote by remember { mutableStateOf("") }
    var loginHint by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var reloadTick by remember { mutableIntStateOf(0) }
    var forceRefresh by remember { mutableStateOf(false) }
    val adaptive = rememberAdaptiveLayoutInfo()
    val dailyMargin = if (adaptive.wideCoverGrid) adaptive.pageMargin else Insets.page

    LaunchedEffect(source, reloadTick) {
        val refreshNow = forceRefresh
        forceRefresh = false
        loading = true
        loginHint = false
        dailyNote = if (dailyTracks.isEmpty()) "正在拉取${dailyChipLabel(source)}推荐…" else dailyNote
        val guest = settings.kugouGuestDevice()
        val result = PlaylistHub.daily(
            source = source,
            guestDfid = guest.first,
            guestMid = guest.second,
            refresh = refreshNow,
        )
        // LaunchedEffect 切 key 会自动取消旧协程；结果回来只更新当前源的数据
        dailyTracks = result.tracks
        dailyNote = result.message
        loginHint = result.loginHint
        loading = false
    }

    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = dailyMargin, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "每日推荐",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onBackground,
                modifier = Modifier.weight(1f),
            )
            DAILY_SOURCES.forEachIndexed { index, s ->
                if (index > 0) Spacer(Modifier.width(6.dp))
                val selected = s == source
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (selected) colors.primary.copy(alpha = 0.14f) else colors.surface)
                        .clickable {
                            if (s != source) {
                                source = s
                                settings.lastDailySource = s.name
                            }
                        }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = dailyChipLabel(s),
                        fontSize = 11.5.sp,
                        fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                        color = if (selected) colors.primary else colors.onBackgroundVariant,
                    )
                }
            }
        }

        if (dailyNote.isNotBlank() || (source == Source.QQ && dailyTracks.isNotEmpty())) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = dailyMargin, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = dailyNote,
                    fontSize = 11.5.sp,
                    color = colors.onBackgroundVariant,
                    modifier = Modifier.weight(1f),
                )
                if (source == Source.QQ && !loading) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "换一批",
                        fontSize = 11.5.sp,
                        color = colors.primary,
                        modifier = Modifier.clickable {
                            forceRefresh = true
                            reloadTick++
                        },
                    )
                }
            }
        }

        if (dailyTracks.isEmpty()) {
            Column(Modifier.padding(horizontal = dailyMargin, vertical = 4.dp)) {
                if (!loginHint && !loading) {
                    SoftButton(
                        text = "重试",
                        onClick = {
                            forceRefresh = true
                            reloadTick++
                        },
                        small = true,
                    )
                    if (source != Source.NETEASE) {
                        Spacer(Modifier.height(6.dp))
                        SoftButton(text = "去登录${dailyChipLabel(source)}", onClick = onOpenAccounts, small = true)
                    }
                } else if (loginHint) {
                    SoftButton(text = "去登录网易云", onClick = onOpenAccounts, small = true)
                }
            }
        } else {
            val shown = remember(dailyTracks) { dailyTracks.take(20) }
            if (adaptive.wideCoverGrid) {
                AdaptiveMultiColumn(
                    items = shown.take(adaptive.gridColumns * 2).withIndex().toList(),
                    columns = adaptive.gridColumns,
                    horizontalPadding = dailyMargin,
                    cellMaxWidthDp = AdaptiveLayout.CoverCellMaxWidthDp,
                    verticalSpacing = 12.dp,
                    modifier = Modifier.padding(vertical = 4.dp),
                ) { indexed ->
                    SongCard(
                        song = indexed.value,
                        busy = busyId == indexed.value.id,
                        fillWidth = true,
                    ) {
                        onPlay(shown, indexed.index)
                    }
                }
            } else {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = dailyMargin, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    itemsIndexed(shown, key = { _, it -> "daily-${it.source.name}-${it.id}" }) { index, song ->
                        SongCard(song, busy = busyId == song.id) {
                            onPlay(shown, index)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(title: String, horizontalPadding: Dp = Insets.page) {
    Text(
        text = title,
        fontSize = 15.sp,
        fontWeight = FontWeight.SemiBold,
        color = MiuixTheme.colorScheme.onBackground,
        modifier = Modifier.padding(horizontal = horizontalPadding, vertical = 8.dp),
    )
}

@Composable
private fun PlaylistCard(
    ref: PlaylistHub.ListRef,
    fillWidth: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Column(
        Modifier
            .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier.width(104.dp))
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val art = rememberRemoteArt(ref.cover)
        Box(
            Modifier
                .then(if (fillWidth) Modifier.fillMaxWidth().aspectRatio(1f) else Modifier.size(96.dp))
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
private fun SongCard(
    song: OnlineSong,
    busy: Boolean = false,
    fillWidth: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Column(
        Modifier
            .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier.width(96.dp))
            .clickable(onClick = onClick),
    ) {
        val art = rememberRemoteArt(song.coverUrl)
        Box(
            Modifier
                .then(if (fillWidth) Modifier.fillMaxWidth().aspectRatio(1f) else Modifier.size(96.dp))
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
private fun SongRow(
    song: OnlineSong,
    busy: Boolean = false,
    horizontalPadding: Dp = Insets.page,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val art = rememberRemoteArt(song.coverUrl)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = horizontalPadding, vertical = 8.dp),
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

// ---------------------------------------------------------------------------
// v1.0.67：发现 tab（底栏常驻页）
// ---------------------------------------------------------------------------

/**
 * 发现 tab：顶部在线搜索入口 + 快捷入口 + 每日推荐 + 三平台推荐歌单 + 歌单导入。
 * 对应原 push 版 DiscoverPage 的首页部分（在线播放能力保持不变）。
 */
@Composable
fun DiscoverTab(
    listState: LazyListState,
    contentPadding: PaddingValues,
    onOpenSearch: (Rect) -> Unit,
    onOpenCharts: () -> Unit,
    onOpenPlaylists: () -> Unit,
    onOpenAccounts: () -> Unit,
    onOpenOnlinePlaylist: (Source, String) -> Unit,
    onPlayTracks: (List<Track>, Int) -> Unit,
    onAppendQueue: (List<Track>) -> Unit = {},
    onPrependQueue: (List<Track>) -> Unit = {},
) {
    val colors = MiuixTheme.colorScheme
    var searchBarRect by remember { mutableStateOf(Rect.Zero) }
    val adaptive = rememberAdaptiveLayoutInfo()
    val sectionMargin = if (adaptive.wideCoverGrid) adaptive.pageMargin else Insets.page
    val scope = rememberCoroutineScope()
    val inputField = rememberTextFieldState()
    var message by remember { mutableStateOf("") }
    var busyId by remember { mutableStateOf<String?>(null) }
    var showImport by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    val play = rememberOnlinePlayback(
        onPlayTracks = onPlayTracks,
        onAppendQueue = onAppendQueue,
        onError = { message = it },
        onBusy = { busyId = it },
        onPrependQueue = onPrependQueue,
    )

    var sections by remember { mutableStateOf<List<RecommendSection>>(emptyList()) }
    var recommendLoaded by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val recs = buildList {
            listOf(Source.NETEASE, Source.KUGOU, Source.QQ).forEach { source ->
                val lists = PlaylistHub.recommend(source, 12)
                if (lists.isNotEmpty()) add(RecommendSection(source.label, source, lists))
            }
        }
        sections = recs
        recommendLoaded = true
    }

    fun submitImport() {
        val target = PlaylistHub.parse(inputField.text.toString())
        if (target == null) {
            message = "没认出歌单：粘完整链接（含 playlist / dissid / specialid / pid），或直接输数字 ID"
            return
        }
        message = ""
        importing = true
        scope.launch {
            runCatching { PlaylistHub.open(target) }
                .onSuccess { page ->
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
                    showImport = false
                    onOpenOnlinePlaylist(page.source, page.id)
                }
                .onFailure { message = it.message ?: "打开失败" }
            importing = false
        }
    }

    LazyColumn(
        state = listState,
        contentPadding = contentPadding,
        modifier = Modifier.fillMaxSize(),
    ) {
        // ---------- 在线搜索入口 ----------
        item(key = "discover-search") {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Insets.page)
                    .padding(top = 8.dp)
                    .onGloballyPositioned { searchBarRect = it.boundsInRoot() }
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surface)
                    .clickable { onOpenSearch(searchBarRect) }
                    .padding(horizontal = 14.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("🔍", fontSize = 15.sp)
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "搜索歌曲、歌手、专辑",
                    fontSize = 14.sp,
                    color = colors.onBackgroundVariant,
                    modifier = Modifier.weight(1f),
                )
                Text("搜索 ›", fontSize = 12.5.sp, color = colors.primary)
            }
        }

        // ---------- 快捷入口 ----------
        item(key = "discover-quick") {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Insets.page)
                    .padding(top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DiscoverQuickTile("排", "排行榜", Modifier.weight(1f), onOpenCharts)
                DiscoverQuickTile("单", "网络歌单", Modifier.weight(1f), onOpenPlaylists)
                DiscoverQuickTile("导", "歌单导入", Modifier.weight(1f)) {
                    message = ""
                    showImport = true
                }
                DiscoverQuickTile("号", "账号登录", Modifier.weight(1f), onOpenAccounts)
            }
        }

        if (message.isNotBlank()) {
            item(key = "discover-message") {
                Text(
                    text = message,
                    fontSize = 12.5.sp,
                    color = colors.onBackgroundVariant,
                    modifier = Modifier.padding(horizontal = Insets.page, vertical = 4.dp),
                )
            }
        }

        // ---------- 每日推荐 ----------
        item(key = "discover-daily") {
            DailyRecommendSection(
                busyId = busyId,
                onPlay = { list, index -> play(list, index) },
                onOpenAccounts = onOpenAccounts,
            )
        }

        // ---------- 推荐歌单 ----------
        items(sections, key = { "tab-sec-${it.source.name}" }) { section ->
            Column {
                SectionTitle("${section.title}推荐歌单", horizontalPadding = sectionMargin)
                if (adaptive.wideCoverGrid) {
                    AdaptiveMultiColumn(
                        items = section.lists,
                        columns = adaptive.gridColumns,
                        horizontalPadding = adaptive.pageMargin,
                        cellMaxWidthDp = AdaptiveLayout.CoverCellMaxWidthDp,
                        verticalSpacing = 12.dp,
                        modifier = Modifier.padding(vertical = 4.dp),
                    ) { ref ->
                        PlaylistCard(ref = ref, fillWidth = true) {
                            onOpenOnlinePlaylist(ref.source, ref.id)
                        }
                    }
                } else {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = Insets.page, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(section.lists, key = { "tab-pl-${it.source.name}-${it.id}" }) { ref ->
                            PlaylistCard(ref = ref) {
                                onOpenOnlinePlaylist(ref.source, ref.id)
                            }
                        }
                    }
                }
            }
        }

        if (recommendLoaded && sections.isEmpty()) {
            item(key = "discover-empty-tip") {
                Text(
                    text = "推荐歌单没拉到，检查一下网络再重进",
                    fontSize = 12.5.sp,
                    color = colors.onBackgroundVariant,
                    modifier = Modifier.padding(horizontal = Insets.page, vertical = 8.dp),
                )
            }
        }

        item { Spacer(Modifier.height(24.dp)) }
    }

    if (showImport) {
        Dialog(onDismissRequest = { if (!importing) showImport = false }) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(Radii.md))
                    .background(colors.surface)
                    .padding(16.dp),
            ) {
                Text(
                    text = "导入歌单",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onBackground,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "粘链接或 ID：网易云 / QQ / 酷狗（前 10 首）/ 酷我（需登录）",
                    fontSize = 12.sp,
                    color = colors.onBackgroundVariant,
                )
                Spacer(Modifier.height(10.dp))
                TextField(
                    state = inputField,
                    label = "https://music.163.com/playlist?id=…",
                    useLabelAsPlaceholder = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (message.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(text = message, fontSize = 12.sp, color = colors.onBackgroundVariant)
                }
                Spacer(Modifier.height(14.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.surfaceVariant)
                            .clickable(enabled = !importing) { showImport = false }
                            .padding(vertical = 11.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("取消", fontSize = 14.sp, color = colors.onBackground)
                    }
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.primary.copy(alpha = 0.16f))
                            .clickable(enabled = !importing) { submitImport() }
                            .padding(vertical = 11.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (importing) "打开中…" else "导入",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.primary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscoverQuickTile(
    glyph: String,
    title: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surface)
            .clickable(onClick = onClick)
            .padding(vertical = 11.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(colors.primary.copy(alpha = 0.13f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = glyph,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.primary,
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(text = title, fontSize = 11.5.sp, color = colors.onBackground, maxLines = 1)
    }
}
