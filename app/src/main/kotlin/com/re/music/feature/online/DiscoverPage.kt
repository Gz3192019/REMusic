package com.re.music.feature.online

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.data.SettingsStore
import com.re.music.data.Track
import com.re.music.data.online.DiscoverLogic
import com.re.music.data.online.MyPlaylistStore
import com.re.music.data.online.NeteaseApi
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
import com.re.music.ui.design.UiStylePrefs
import com.re.music.ui.design.meloxGlass
import com.re.music.ui.design.rememberAdaptiveLayoutInfo
import com.re.music.ui.isInDarkTheme
import com.re.music.ui.shell.rememberRemoteArt
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.PullToRefresh
import top.yukonga.miuix.kmp.basic.TabRowDefaults
import top.yukonga.miuix.kmp.basic.TabRowWithContour
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.rememberPullToRefreshState
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Import
import top.yukonga.miuix.kmp.icon.symbol.ListView
import top.yukonga.miuix.kmp.icon.symbol.Music1
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.icon.symbol.Playlist
import top.yukonga.miuix.kmp.icon.symbol.Profile
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PressFeedbackType

/**
 * 发现页（v0.15.6）：每日推荐 + 三平台推荐歌单 + 歌单导入。
 *
 * 数据全部来自 [PlaylistHub] 实测过的接口；拉不到就显示原因，
 * 不做「假装有内容」的空白卡片。
 */
private data class RecommendSection(
    val title: String,
    val source: Source,
    val lists: List<PlaylistHub.ListRef>,
)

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
// 发现 tab（底栏常驻主页）：v1.0.152 按 MIUI X 原生大卡 + 沉浸封面语言重做
// ---------------------------------------------------------------------------

private val REC_FETCH_LIMIT = 12
private val DiscoverErrorRed = Color(0xFFE5484D)

private class DailyCardState(
    val tracks: List<OnlineSong> = emptyList(),
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val message: String = "",
    val loginHint: Boolean = false,
)

/**
 * 发现主页（v1.0.152 MIUI X 重设计）。
 *
 * 信息层级自上而下（顶栏右上角搜索按钮与圆形铺开动画保持不动，不在页内重复放搜索框）：
 * 1. 快捷入口单卡：排行榜 / 歌单导入 / 云端歌单（原误导性的「网络歌单」改名，它是网易云账号云端列表）/ 账号登录，
 *    全部官方 Symbol 图标 + 主题色柔和砖底；
 * 2. 每日推荐大卡：官方 TabRowWithContour 三平台分段 + Crossfade 过渡，纵向曲目预览（48dp 圆角封面、正在播放主色高亮、
 *    时长/解析中/失败状态），底部官方「播放全部」+「全部 N 首 / 收起」按钮，原位平滑展开整份日推；
 * 3. 排行榜速览：网易云公开榜单沉浸方形大卡横滑，点卡片直达可播放的榜单曲目详情，右侧箭头进完整排行榜；
 * 4. 推荐歌单：三平台并发请求、按源独立完成即时上屏；官方分段切换 + 自适应列数正方形沉浸大卡网格（封面铺底、
 *    底部渐变白字标题、左上角播放量胶囊），右上角官方「换一批」走真实分页窗口；整页支持官方 PullToRefresh 下拉刷新。
 *
 * 所有标准控件统一走 miuix 官方组件；卡面在开启「毛玻璃卡片」时切换 meloxGlass 材质，其余为 20dp Card。
 * 保留 [listState] 与 [contentPadding] 契约，顶栏折叠与底部播放胶囊避让仍由 AppShell 驱动。
 */
@Composable
fun DiscoverTab(
    listState: LazyListState,
    contentPadding: PaddingValues,
    onOpenCharts: () -> Unit,
    onOpenPlaylists: () -> Unit,
    onOpenAccounts: () -> Unit,
    onOpenOnlinePlaylist: (Source, String) -> Unit,
    onPlayTracks: (List<Track>, Int) -> Unit,
    modifier: Modifier = Modifier,
    onAppendQueue: (List<Track>) -> Unit = {},
    onPrependQueue: (List<Track>) -> Unit = {},
    nowPlaying: Track? = null,
) {
    val colors = MiuixTheme.colorScheme
    val context = LocalContext.current
    val settings = remember { SettingsStore(context) }
    val adaptive = rememberAdaptiveLayoutInfo()
    val sectionMargin = if (adaptive.wideCoverGrid) adaptive.pageMargin else Insets.page
    val scope = rememberCoroutineScope()

    var showImport by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var importError by remember { mutableStateOf("") }
    var playMessage by remember { mutableStateOf("") }
    var busyId by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    val inputField = rememberTextFieldState()

    val play = rememberOnlinePlayback(
        onPlayTracks = onPlayTracks,
        onAppendQueue = onAppendQueue,
        onError = { playMessage = it },
        onBusy = { busyId = it },
        onPrependQueue = onPrependQueue,
        onFailed = { songId, reason -> failed = failed + (songId to reason) },
        onPlayable = { songId -> if (failed.containsKey(songId)) failed = failed - songId },
    )

    LaunchedEffect(playMessage) {
        if (playMessage.isNotBlank()) {
            delay(5_000L)
            playMessage = ""
        }
    }

    // ---------------- 每日推荐状态（三源并发预拉，切平台零等待） ----------------
    val dailyStates = remember { mutableStateMapOf<Source, DailyCardState>() }
    val dailyTokens = remember { HashMap<Source, Int>() }
    var dailyTab by rememberSaveable {
        val saved = runCatching { Source.valueOf(settings.lastDailySource) }.getOrNull()
            ?.takeIf { it in DAILY_SOURCES }
            ?: if (OnlineSearch.cookieProvider(Source.NETEASE).isNullOrBlank()) Source.KUGOU else Source.NETEASE
        mutableIntStateOf(DAILY_SOURCES.indexOf(saved).coerceAtLeast(0))
    }
    var dailyExpanded by rememberSaveable { mutableStateOf(false) }
    var autoDailyFallbackDone by rememberSaveable { mutableStateOf(false) }
    val selectedDailySource = DAILY_SOURCES.getOrElse(dailyTab) { Source.KUGOU }

    suspend fun fetchDaily(source: Source, refreshCache: Boolean) {
        val token = (dailyTokens[source] ?: 0) + 1
        dailyTokens[source] = token
        val prev = dailyStates[source]
        dailyStates[source] = DailyCardState(
            tracks = prev?.tracks.orEmpty(),
            loading = true,
            loaded = prev?.loaded ?: false,
            message = prev?.message.orEmpty(),
            loginHint = prev?.loginHint ?: false,
        )
        val guest = settings.kugouGuestDevice()
        val result = runCatching {
            PlaylistHub.daily(
                source = source,
                guestDfid = guest.first,
                guestMid = guest.second,
                refresh = refreshCache,
            )
        }.getOrNull()
        if (dailyTokens[source] == token) {
            dailyStates[source] = if (result != null) {
                DailyCardState(
                    tracks = result.tracks,
                    loading = false,
                    loaded = true,
                    message = result.message,
                    loginHint = result.loginHint,
                )
            } else {
                DailyCardState(
                    tracks = prev?.tracks.orEmpty(),
                    loading = false,
                    loaded = true,
                    message = prev?.message.orEmpty(),
                    loginHint = prev?.loginHint ?: false,
                )
            }
        }
    }

    // ---------------- 推荐歌单状态（按源独立即时上屏 + 分页换一批） ----------------
    val recMap = remember { mutableStateMapOf<Source, List<PlaylistHub.ListRef>>() }
    val recLoadingMap = remember { mutableStateMapOf<Source, Boolean>() }
    var recGeneration by remember { mutableIntStateOf(0) }
    var recPage by remember { mutableIntStateOf(0) }
    var recTab by rememberSaveable { mutableIntStateOf(0) }
    var autoRecFallbackDone by rememberSaveable { mutableStateOf(false) }

    suspend fun loadRecommendPage(targetPage: Int, forceRefresh: Boolean) {
        val page = DiscoverLogic.normalizeRecommendPage(targetPage)
        val gen = recGeneration + 1
        recGeneration = gen
        val sources = DiscoverLogic.recommendSources
        sources.forEach { recLoadingMap[it] = true }
        try {
            coroutineScope {
                sources.map { source ->
                    async {
                        val list = runCatching {
                            PlaylistHub.recommend(source, REC_FETCH_LIMIT, page = page, forceRefresh = forceRefresh)
                        }.getOrDefault(emptyList())
                        if (recGeneration == gen) {
                            recMap[source] = list
                            recLoadingMap[source] = false
                        }
                    }
                }.awaitAll()
            }
        } finally {
            if (recGeneration == gen) sources.forEach { recLoadingMap[it] = false }
        }
    }

    // ---------------- 排行榜速览 ----------------
    var charts by remember { mutableStateOf<List<NeteaseApi.Chart>>(emptyList()) }

    // ---------------- 首次加载（结构化并发：页面销毁自动取消未完成子任务） ----------------
    LaunchedEffect(Unit) {
        coroutineScope {
            val chartsJob = launch {
                val list = runCatching { NeteaseApi.toplists() }.getOrNull()
                if (!list.isNullOrEmpty()) charts = list
            }
            val dailyJob = launch {
                coroutineScope { DAILY_SOURCES.forEach { s -> launch { fetchDaily(s, refreshCache = false) } } }
            }
            val recJob = launch { loadRecommendPage(0, forceRefresh = false) }

            dailyJob.join()
            if (!autoDailyFallbackDone) {
                autoDailyFallbackDone = true
                val tracksBySource = DAILY_SOURCES.associateWith { dailyStates[it]?.tracks.orEmpty() }
                val best = DiscoverLogic.preferredNonEmptySource(DAILY_SOURCES, tracksBySource, selectedDailySource)
                if (best != selectedDailySource) {
                    dailyTab = DAILY_SOURCES.indexOf(best).coerceAtLeast(0)
                }
            }

            recJob.join()
            if (!autoRecFallbackDone) {
                autoRecFallbackDone = true
                val listsBySource = DiscoverLogic.recommendSources.associateWith { recMap[it].orEmpty() }
                val preferred = DiscoverLogic.recommendSources.getOrElse(recTab) { Source.NETEASE }
                val best = DiscoverLogic.preferredNonEmptySource(DiscoverLogic.recommendSources, listsBySource, preferred)
                if (best != preferred) recTab = DiscoverLogic.recommendSources.indexOf(best).coerceAtLeast(0)
            }
            chartsJob.join()
        }
    }

    // ---------------- 下拉刷新 ----------------
    var isRefreshing by remember { mutableStateOf(false) }
    LaunchedEffect(isRefreshing) {
        if (isRefreshing) {
            coroutineScope {
                DAILY_SOURCES.forEach { s -> launch { fetchDaily(s, refreshCache = true) } }
                launch { loadRecommendPage(recPage, forceRefresh = true) }
                launch {
                    val list = runCatching { NeteaseApi.toplists() }.getOrNull()
                    if (!list.isNullOrEmpty()) charts = list
                }
            }
            isRefreshing = false
        }
    }

    fun submitImport() {
        val target = PlaylistHub.parse(inputField.text.toString())
        if (target == null) {
            importError = "没认出歌单，请粘完整链接或直接输数字 ID"
            return
        }
        importError = ""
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
                .onFailure { importError = it.message ?: "打开失败，请稍后重试" }
            importing = false
        }
    }

    val refreshTexts = remember { listOf("下拉刷新", "松开刷新", "正在刷新", "已更新") }

    PullToRefresh(
        isRefreshing = isRefreshing,
        onRefresh = { isRefreshing = true },
        modifier = modifier.fillMaxSize(),
        pullToRefreshState = rememberPullToRefreshState(),
        contentPadding = contentPadding,
        color = colors.primary,
        refreshTexts = refreshTexts,
    ) {
        LazyColumn(
            state = listState,
            contentPadding = contentPadding,
            modifier = Modifier.fillMaxSize(),
        ) {
            // 1. 快捷入口单卡
            item(key = "discover-quick", contentType = "discover_card") {
                DiscoverCard(modifier = Modifier.padding(horizontal = sectionMargin).padding(top = 2.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        DiscoverQuickAction(
                            icon = rememberSymbolPainter(MiuixIcons.Symbol.ListView),
                            label = "排行榜",
                            onClick = onOpenCharts,
                            modifier = Modifier.weight(1f),
                        )
                        DiscoverQuickAction(
                            icon = rememberSymbolPainter(MiuixIcons.Symbol.Import),
                            label = "歌单导入",
                            onClick = {
                                importError = ""
                                showImport = true
                            },
                            modifier = Modifier.weight(1f),
                        )
                        DiscoverQuickAction(
                            icon = rememberSymbolPainter(MiuixIcons.Symbol.Playlist),
                            label = "云端歌单",
                            onClick = onOpenPlaylists,
                            modifier = Modifier.weight(1f),
                        )
                        DiscoverQuickAction(
                            icon = rememberSymbolPainter(MiuixIcons.Symbol.Profile),
                            label = "账号登录",
                            onClick = onOpenAccounts,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // 2. 每日推荐大卡
            item(key = "discover-daily", contentType = "discover_section") {
                Column(modifier = Modifier.fillMaxWidth().padding(top = 18.dp)) {
                    DiscoverSectionHeader(
                        title = "每日推荐",
                        horizontalPadding = sectionMargin,
                        actions = {
                            val curLoading = dailyStates[selectedDailySource]?.loading == true
                            IconButton(
                                onClick = { scope.launch { fetchDaily(selectedDailySource, refreshCache = true) } },
                                enabled = !curLoading,
                                modifier = Modifier.size(32.dp),
                                minWidth = 32.dp,
                                minHeight = 32.dp,
                            ) {
                                if (curLoading) {
                                    InfiniteProgressIndicator(modifier = Modifier.size(16.dp), color = colors.primary)
                                } else {
                                    Icon(
                                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Refresh),
                                        contentDescription = "刷新日推",
                                        tint = colors.onSurfaceVariantActions,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        },
                    )
                    DiscoverCard(modifier = Modifier.padding(horizontal = sectionMargin)) {
                        DiscoverSegmentedTabs(
                            tabs = DAILY_SOURCES.map { dailyChipLabel(it) },
                            selected = dailyTab.coerceIn(0, DAILY_SOURCES.lastIndex),
                            onSelect = { index ->
                                dailyTab = index
                                dailyExpanded = false
                                DAILY_SOURCES.getOrNull(index)?.let { settings.lastDailySource = it.name }
                            },
                            modifier = Modifier.padding(horizontal = 14.dp).padding(top = 14.dp, bottom = 4.dp),
                            onCard = true,
                        )
                        Crossfade(
                            targetState = selectedDailySource,
                            animationSpec = tween(durationMillis = 220),
                            label = "discoverDailyBody",
                        ) { source ->
                            val state = dailyStates[source] ?: DailyCardState(loading = true)
                            val previewLimit = if (adaptive.listColumns > 1) 6 else 5
                            if (state.tracks.isNotEmpty()) {
                                val tracks = state.tracks
                                val shown = if (dailyExpanded) tracks else tracks.take(previewLimit)
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 4.dp)
                                        .animateContentSize(animationSpec = tween(durationMillis = 280)),
                                ) {
                                    shown.forEachIndexed { index, song ->
                                        key(song.source.name + ":" + song.id) {
                                            val realIndex = tracks.indexOfFirst { it.id == song.id && it.source == song.source }
                                                .coerceAtLeast(0)
                                            DiscoverTrackRow(
                                                song = song,
                                                busy = busyId == song.id,
                                                failed = failed.containsKey(song.id),
                                                playing = DiscoverLogic.isSongPlaying(
                                                    nowPlaying?.onlineId,
                                                    nowPlaying?.onlineSource,
                                                    song,
                                                ),
                                                onClick = { play(tracks, realIndex) },
                                            )
                                            if (index < shown.lastIndex) {
                                                HorizontalDivider(
                                                    modifier = Modifier.padding(start = 72.dp, end = 16.dp),
                                                    thickness = 0.5.dp,
                                                    color = colors.dividerLine,
                                                )
                                            }
                                        }
                                    }
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp)
                                        .padding(top = 8.dp, bottom = 14.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Button(
                                        onClick = { play(tracks, 0) },
                                        enabled = tracks.isNotEmpty(),
                                        modifier = Modifier.weight(1f),
                                        cornerRadius = 14.dp,
                                        minHeight = 44.dp,
                                        colors = ButtonDefaults.buttonColorsPrimary(),
                                        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    ) {
                                        Icon(
                                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Play),
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(text = "播放全部", fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
                                    }
                                    if (tracks.size > previewLimit) {
                                        Button(
                                            onClick = { dailyExpanded = !dailyExpanded },
                                            modifier = Modifier.weight(1f),
                                            cornerRadius = 14.dp,
                                            minHeight = 44.dp,
                                            colors = ButtonDefaults.buttonColors(),
                                            insideMargin = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                        ) {
                                            Text(
                                                text = if (dailyExpanded) "收起" else "全部 ${tracks.size} 首",
                                                fontSize = 14.5.sp,
                                                fontWeight = FontWeight.Medium,
                                            )
                                        }
                                    }
                                }
                            } else if (state.loading || !state.loaded) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 34.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    InfiniteProgressIndicator(modifier = Modifier.size(22.dp), color = colors.primary)
                                    Spacer(Modifier.width(10.dp))
                                    Text(text = "正在拉取日推…", fontSize = 13.5.sp, color = colors.onSurfaceVariantSummary)
                                }
                            } else {
                                DiscoverEmptyAction(
                                    text = DiscoverLogic.dailyEmptyHint(state.loginHint, dailyChipLabel(source)),
                                    actionText = "重试",
                                    onAction = { scope.launch { fetchDaily(source, refreshCache = true) } },
                                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
                                    secondaryText = if (state.loginHint) "去登录" else null,
                                    onSecondary = if (state.loginHint) onOpenAccounts else null,
                                )
                            }
                        }
                    }
                }
            }

            if (playMessage.isNotBlank()) {
                item(key = "discover-play-msg") {
                    DiscoverCard(modifier = Modifier.padding(horizontal = sectionMargin).padding(top = 12.dp)) {
                        Text(
                            text = playMessage,
                            fontSize = 12.5.sp,
                            color = DiscoverErrorRed,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                        )
                    }
                }
            }

            // 3. 排行榜速览（拉不到榜单时整块隐藏，不塞空卡）
            if (charts.isNotEmpty()) {
                item(key = "discover-charts", contentType = "discover_section") {
                    Column(modifier = Modifier.fillMaxWidth().padding(top = 18.dp)) {
                        DiscoverSectionHeader(
                            title = "排行榜",
                            horizontalPadding = sectionMargin,
                            actions = {
                                IconButton(
                                    onClick = onOpenCharts,
                                    modifier = Modifier.size(32.dp),
                                    minWidth = 32.dp,
                                    minHeight = 32.dp,
                                ) {
                                    Icon(
                                        painter = rememberSymbolPainter(MiuixIcons.Symbol.ChevronForward),
                                        contentDescription = "查看全部排行榜",
                                        tint = colors.onSurfaceVariantActions,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            },
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = sectionMargin),
                            horizontalArrangement = Arrangement.spacedBy(Insets.cardGap),
                        ) {
                            itemsIndexed(
                                items = charts.take(8),
                                key = { _, chart -> "discover-chart-${chart.id}" },
                            ) { index, chart ->
                                Box(modifier = Modifier.animateItem()) {
                                    DiscoverChartCoverCard(
                                        chart = chart,
                                        rank = index + 1,
                                        onClick = { onOpenOnlinePlaylist(Source.NETEASE, chart.id) },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 4. 推荐歌单（平台分段 + 大卡网格）
            item(key = "discover-recommend", contentType = "discover_section") {
                val recSources = DiscoverLogic.recommendSources
                val recSelected = recTab.coerceIn(0, recSources.lastIndex)
                val recSource = recSources[recSelected]
                val recLoading = recLoadingMap[recSource] == true
                Column(modifier = Modifier.fillMaxWidth().padding(top = 18.dp).padding(bottom = 20.dp)) {
                    DiscoverSectionHeader(
                        title = "推荐歌单",
                        horizontalPadding = sectionMargin,
                        actions = {
                            IconButton(
                                onClick = {
                                    val nextPage = DiscoverLogic.normalizeRecommendPage(recPage + 1)
                                    recPage = nextPage
                                    scope.launch { loadRecommendPage(nextPage, forceRefresh = false) }
                                },
                                enabled = !recLoading,
                                modifier = Modifier.size(32.dp),
                                minWidth = 32.dp,
                                minHeight = 32.dp,
                            ) {
                                if (recLoading) {
                                    InfiniteProgressIndicator(modifier = Modifier.size(16.dp), color = colors.primary)
                                } else {
                                    Icon(
                                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Refresh),
                                        contentDescription = "换一批推荐歌单",
                                        tint = colors.primary,
                                        modifier = Modifier.size(19.dp),
                                    )
                                }
                            }
                        },
                    )
                    DiscoverSegmentedTabs(
                        tabs = recSources.map { DiscoverLogic.sourceTabLabel(it) },
                        selected = recSelected,
                        onSelect = { recTab = it },
                        modifier = Modifier
                            .padding(horizontal = sectionMargin)
                            .padding(bottom = 14.dp),
                        onCard = false,
                    )
                    Crossfade(
                        targetState = recSource,
                        animationSpec = tween(durationMillis = 220),
                        label = "discoverRecGrid",
                    ) { source ->
                        val lists = recMap[source].orEmpty()
                        val loading = recLoadingMap[source] == true
                        val columns = if (adaptive.wideCoverGrid) adaptive.gridColumns.coerceIn(2, 4) else 2
                        val shown = lists.take(columns * 3)
                        when {
                            shown.isNotEmpty() -> {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    shown.chunked(columns).forEachIndexed { rowIndex, rowItems ->
                                        val isLastRow = rowIndex >= shown.chunked(columns).lastIndex
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = sectionMargin)
                                                .padding(bottom = if (isLastRow) 0.dp else Insets.cardGap),
                                            horizontalArrangement = Arrangement.spacedBy(Insets.cardGap),
                                        ) {
                                            rowItems.forEach { ref ->
                                                Box(modifier = Modifier.weight(1f)) {
                                                    DiscoverSquareListCard(
                                                        ref = ref,
                                                        onClick = { onOpenOnlinePlaylist(ref.source, ref.id) },
                                                        modifier = Modifier.fillMaxWidth(),
                                                    )
                                                }
                                            }
                                            repeat(columns - rowItems.size) {
                                                Spacer(modifier = Modifier.weight(1f))
                                            }
                                        }
                                    }
                                }
                            }
                            loading -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    InfiniteProgressIndicator(modifier = Modifier.size(22.dp), color = colors.primary)
                                    Spacer(Modifier.width(10.dp))
                                    Text(text = "正在拉取推荐歌单…", fontSize = 13.5.sp, color = colors.onSurfaceVariantSummary)
                                }
                            }
                            else -> {
                                DiscoverEmptyAction(
                                    text = "该源推荐暂时没拉到",
                                    actionText = "重试",
                                    onAction = {
                                        scope.launch { loadRecommendPage(recPage, forceRefresh = true) }
                                    },
                                    modifier = Modifier.padding(vertical = 10.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    OverlayDialog(
        show = showImport,
        title = "导入歌单",
        summary = "网易云 / QQ / 酷狗（前 10 首）/ 酷我（需登录）链接或 ID",
        onDismissRequest = { if (!importing) showImport = false },
    ) {
        Column(Modifier.fillMaxWidth()) {
            TextField(
                state = inputField,
                label = "https://music.163.com/playlist?id=…",
                useLabelAsPlaceholder = true,
                modifier = Modifier.fillMaxWidth(),
            )
            if (importError.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(text = importError, fontSize = 12.sp, color = DiscoverErrorRed)
            }
            Spacer(Modifier.height(14.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TextButton(
                    text = "取消",
                    onClick = { showImport = false },
                    enabled = !importing,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = if (importing) "打开中…" else "导入",
                    onClick = { submitImport() },
                    enabled = !importing,
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

// ---------------- 发现主页专用私有组件（与 v1.0.151「我的」页同一套 20dp 卡面与间距语言） ----------------

@Composable
private fun DiscoverCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (UiStylePrefs.glassActive()) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .meloxGlass(cornerRadius = Radii.card),
            content = content,
        )
    } else {
        Card(
            modifier = modifier.fillMaxWidth(),
            cornerRadius = Radii.card,
            insideMargin = PaddingValues(0.dp),
            colors = CardDefaults.defaultColors(),
            pressFeedbackType = PressFeedbackType.None,
            showIndication = false,
            content = content,
        )
    }
}

@Composable
private fun DiscoverSectionHeader(
    title: String,
    actions: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = Insets.page,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = horizontalPadding, end = (horizontalPadding - 7.dp).coerceAtLeast(0.dp), bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            color = MiuixTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f),
        )
        actions()
    }
}

@Composable
private fun DiscoverQuickAction(
    icon: Painter,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(colors.primary.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = icon,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(24.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = label,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            color = colors.onBackground,
            maxLines = 1,
        )
    }
}

@Composable
private fun DiscoverSegmentedTabs(
    tabs: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onCard: Boolean = true,
) {
    val colors = MiuixTheme.colorScheme
    val dark = isInDarkTheme()
    val trackColor = if (onCard) {
        Color.Black.copy(alpha = if (dark) 0.38f else 0.055f)
    } else {
        colors.surfaceVariant
    }
    TabRowWithContour(
        tabs = tabs,
        selectedTabIndex = selected,
        onTabSelected = onSelect,
        modifier = modifier,
        height = 38.dp,
        colors = TabRowDefaults.tabRowColors(
            backgroundColor = trackColor,
            selectedBackgroundColor = colors.surface,
            contentColor = colors.onSurfaceVariantSummary,
            selectedContentColor = colors.onBackground,
        ),
    )
}

@Composable
private fun DiscoverCoverImage(
    url: String,
    icon: Painter,
    modifier: Modifier = Modifier,
    iconSize: Dp = 28.dp,
) {
    val colors = MiuixTheme.colorScheme
    val art = rememberRemoteArt(url)
    Crossfade(
        targetState = art,
        animationSpec = tween(durationMillis = 240),
        modifier = modifier,
        label = "discoverCoverFade",
    ) { bmp ->
        Box(
            modifier = Modifier.fillMaxSize().background(colors.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (bmp != null) {
                Image(
                    bitmap = bmp,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    painter = icon,
                    contentDescription = null,
                    tint = colors.primary.copy(alpha = 0.7f),
                    modifier = Modifier.size(iconSize),
                )
            }
        }
    }
}

@Composable
private fun DiscoverTrackRow(
    song: OnlineSong,
    busy: Boolean,
    failed: Boolean,
    playing: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    BasicComponent(
        onClick = onClick,
        modifier = modifier,
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 9.dp),
        startAction = {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(colors.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                DiscoverCoverImage(
                    url = song.coverUrl,
                    icon = rememberSymbolPainter(MiuixIcons.Symbol.Music1),
                    iconSize = 20.dp,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        },
        endActions = {
            when {
                busy -> InfiniteProgressIndicator(modifier = Modifier.size(18.dp), color = colors.primary)
                failed -> Text(text = "点重试", fontSize = 11.5.sp, color = DiscoverErrorRed)
                else -> {
                    val duration = DiscoverLogic.formatTrackDuration(song.durationMs)
                    if (duration.isNotEmpty()) {
                        Text(text = duration, fontSize = 12.sp, color = colors.onSurfaceVariantSummary)
                    }
                }
            }
        },
    ) {
        Text(
            text = song.title.ifBlank { "未命名" },
            fontSize = 15.5.sp,
            fontWeight = if (playing || busy) FontWeight.SemiBold else FontWeight.Medium,
            color = when {
                busy || playing -> colors.primary
                failed -> DiscoverErrorRed
                else -> colors.onBackground
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val sub = listOf(song.artist, song.album).filter { it.isNotBlank() }.joinToString(" · ")
        if (sub.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = sub,
                fontSize = 12.sp,
                color = colors.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun DiscoverChartCoverCard(
    chart: NeteaseApi.Chart,
    rank: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.width(160.dp),
        onClick = onClick,
        cornerRadius = Radii.card,
        insideMargin = PaddingValues(0.dp),
        colors = CardDefaults.defaultColors(),
        pressFeedbackType = PressFeedbackType.Sink,
        showIndication = true,
    ) {
        Box(modifier = Modifier.fillMaxWidth().aspectRatio(1f)) {
            DiscoverCoverImage(
                url = chart.coverUrl,
                icon = rememberSymbolPainter(MiuixIcons.Symbol.ListView),
                iconSize = 34.dp,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.42f to Color.Transparent,
                                1.0f to Color.Black.copy(alpha = 0.68f),
                            ),
                        ),
                    ),
            )
            DiscoverCoverTag(
                text = "No.$rank",
                modifier = Modifier.align(Alignment.TopStart).padding(10.dp),
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(horizontal = 13.dp)
                    .padding(bottom = 12.dp),
            ) {
                Text(
                    text = chart.name,
                    color = Color.White,
                    fontSize = 14.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = chart.updateFrequency.ifBlank { "精选榜单" },
                    color = Color.White.copy(alpha = 0.78f),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun DiscoverSquareListCard(
    ref: PlaylistHub.ListRef,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier,
        onClick = onClick,
        cornerRadius = Radii.card,
        insideMargin = PaddingValues(0.dp),
        colors = CardDefaults.defaultColors(),
        pressFeedbackType = PressFeedbackType.Sink,
        showIndication = true,
    ) {
        Box(modifier = Modifier.fillMaxWidth().aspectRatio(1f)) {
            DiscoverCoverImage(
                url = ref.cover,
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Playlist),
                iconSize = 34.dp,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.42f to Color.Transparent,
                                1.0f to Color.Black.copy(alpha = 0.70f),
                            ),
                        ),
                    ),
            )
            val playLabel = DiscoverLogic.compactPlayCountLabel(ref.subtitle)
            if (playLabel.isNotEmpty()) {
                DiscoverCoverTag(
                    text = playLabel,
                    modifier = Modifier.align(Alignment.TopStart).padding(10.dp),
                )
            }
            Text(
                text = ref.name,
                color = Color.White,
                fontSize = 14.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 11.dp),
            )
        }
    }
}

@Composable
private fun DiscoverCoverTag(
    text: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(7.dp))
            .background(Color.Black.copy(alpha = 0.36f))
            .padding(horizontal = 7.dp, vertical = 3.dp),
    ) {
        Text(
            text = text,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Medium,
            color = Color.White,
            maxLines = 1,
        )
    }
}

@Composable
private fun DiscoverEmptyAction(
    text: String,
    actionText: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
    secondaryText: String? = null,
    onSecondary: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = text,
            fontSize = 13.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(
                text = actionText,
                onClick = onAction,
                minHeight = 34.dp,
                cornerRadius = 17.dp,
                insideMargin = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                colors = ButtonDefaults.textButtonColorsPrimary(),
            )
            if (secondaryText != null && onSecondary != null) {
                TextButton(
                    text = secondaryText,
                    onClick = onSecondary,
                    minHeight = 34.dp,
                    cornerRadius = 17.dp,
                    insideMargin = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                    colors = ButtonDefaults.textButtonColors(),
                )
            }
        }
    }
}
