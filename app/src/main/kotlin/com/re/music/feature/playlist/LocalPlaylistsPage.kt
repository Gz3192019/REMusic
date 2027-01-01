package com.re.music.feature.playlist

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.re.music.data.Track
import com.re.music.data.online.OnlineTracks
import com.re.music.data.online.Resolve
import com.re.music.data.playlist.LocalPlaylist
import com.re.music.data.playlist.LocalPlaylistItem
import com.re.music.data.playlist.LocalPlaylistModel
import com.re.music.data.playlist.LocalPlaylistStore
import com.re.music.ui.design.ImmersiveSubPage
import com.re.music.ui.design.Insets
import com.re.music.ui.design.LocalPushLayerActive
import com.re.music.ui.design.LocalSubPageTopInset
import com.re.music.ui.design.computeDragEdgeScrollVelocity
import com.re.music.ui.design.dragEdgeFrameDelta
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Playlist
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos

/**
 * 本地自建歌单页（第 8 口，v1.0.130）：与云端引用歌单 [com.re.music.data.online.MyPlaylistStore] 完全分开。
 *
 * 支持：新建 / 重命名 / 删除、本地与在线歌曲混排快照、长按拖拽排序、JSON 与 m3u8 导入导出。
 * 播放时本地曲目优先匹配当前 MediaStore 曲库最新记录，在线曲目逐个走 [Resolve.attempt] 解析后再播。
 */
@Composable
fun LocalPlaylistsPage(
    localTracks: List<Track>,
    onBack: () -> Unit,
    onPlayTracks: (List<Track>, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = MiuixTheme.colorScheme
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    var playlists by remember { mutableStateOf(LocalPlaylistStore.all(context)) }
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    val openPlaylist = openId?.let { id -> playlists.firstOrNull { it.id == id } }

    fun reload() {
        playlists = LocalPlaylistStore.all(context)
    }

    val layerActive = LocalPushLayerActive.current
    BackHandler(enabled = openId != null && layerActive) { openId = null }

    var showNewInput by remember { mutableStateOf(false) }
    val newNameState = rememberTextFieldState("")
    var renaming by remember { mutableStateOf(false) }
    val renameState = rememberTextFieldState("")
    var confirmDelete by remember { mutableStateOf(false) }

    // SAF 导入（JSON 或 m3u/m3u8，*/* 保证小众扩展名也能被选中）
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val ok = runCatching {
                val raw = context.contentResolver.openInputStream(uri)?.use {
                    it.readBytes().toString(Charsets.UTF_8)
                }.orEmpty()
                val trimmed = raw.trimStart()
                if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
                    val list = LocalPlaylistModel.importJson(raw)
                    LocalPlaylistStore.importNew(context, list)
                } else {
                    val items = LocalPlaylistModel.parseM3u8(raw)
                    if (items.isEmpty()) 0 else LocalPlaylistStore.importNew(
                        context, listOf(LocalPlaylist(id = "tmp", name = "导入的歌单", items = items)),
                    )
                }
            }.getOrDefault(0)
            reload()
            Toast.makeText(
                context,
                if (ok > 0) "成功导入 $ok 个本地歌单" else "未能从该文件解析出歌单（支持 JSON / m3u8）",
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    // SAF 导出（UTF-8 文本）
    var pendingExport by remember { mutableStateOf<Pair<LocalPlaylist, Boolean>?>(null) } // second: true = m3u8
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val job = pendingExport
        pendingExport = null
        if (uri != null && job != null) {
            val (pl, isM3u) = job
            val text = if (isM3u) LocalPlaylistModel.exportM3u8(pl) else LocalPlaylistModel.exportJson(listOf(pl))
            val ok = runCatching {
                context.contentResolver.openOutputStream(uri, "wt")?.use {
                    it.write(text.toByteArray(Charsets.UTF_8))
                } ?: throw java.io.IOException("无法写入目标文件")
                true
            }.getOrDefault(false)
            Toast.makeText(context, if (ok) "已导出：${pl.name}" else "导出失败", Toast.LENGTH_SHORT).show()
        }
    }

    var resolving by remember { mutableStateOf(false) }

    fun playPlaylist(items: List<LocalPlaylistItem>, startIndex: Int) {
        if (items.isEmpty() || resolving) return
        // 若全部曲目本地可直接秒播
        val pureLocal = items.none { it.isOnline }
        if (pureLocal) {
            val tracks = items.map { item -> item.toTrack(localTracks.firstOrNull { t -> t.id == item.localTrackId }) }
                .filter { it.uri.isNotBlank() }
            if (tracks.isNotEmpty()) {
                val start = (startIndex.coerceIn(0, items.lastIndex)).coerceAtMost(tracks.lastIndex)
                onPlayTracks(tracks, start)
            } else {
                Toast.makeText(context, "找不到这些本地音频文件", Toast.LENGTH_SHORT).show()
            }
            return
        }
        resolving = true
        scope.launch {
            val tracks = ArrayList<Track>()
            var firstPlayablePos = -1
            for ((idx, item) in items.withIndex()) {
                if (item.isOnline) {
                    val song = item.toOnlineSong()
                    if (song != null) {
                        val outcome = runCatching { Resolve.attempt(song) }.getOrNull()
                        val url = outcome?.url
                        if (!url.isNullOrBlank()) {
                            if (idx >= startIndex && firstPlayablePos < 0) firstPlayablePos = tracks.size
                            tracks.add(OnlineTracks.of(song, url, outcome.actualSource))
                        }
                    }
                } else {
                    val t = item.toTrack(localTracks.firstOrNull { tr -> tr.id == item.localTrackId })
                    if (t.uri.isNotBlank()) {
                        if (idx >= startIndex && firstPlayablePos < 0) firstPlayablePos = tracks.size
                        tracks.add(t)
                    }
                }
            }
            resolving = false
            if (tracks.isEmpty()) {
                Toast.makeText(context, "歌单内曲目暂时都无法解析出播放地址", Toast.LENGTH_LONG).show()
            } else {
                val start = when {
                    startIndex == 0 -> 0
                    firstPlayablePos >= 0 -> firstPlayablePos
                    else -> 0
                }
                onPlayTracks(tracks, start)
            }
        }
    }

    ImmersiveSubPage(
        title = if (openPlaylist != null) openPlaylist.name else "本地歌单",
        onBack = { if (openId != null) openId = null else onBack() },
        modifier = modifier,
    ) {
        if (openPlaylist == null) {
            // ---------------- 歌单列表视图 ----------------
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    top = LocalSubPageTopInset.current + 4.dp,
                    bottom = bottomInset + 32.dp,
                ),
            ) {
                item(key = "lp-toolbar") {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = Insets.page, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Button(
                            onClick = { showNewInput = !showNewInput },
                            modifier = Modifier.weight(1f),
                            minHeight = 38.dp,
                        ) {
                            Text(text = "+ 新建歌单", fontSize = 13.sp)
                        }
                        Button(
                            onClick = { importLauncher.launch("*/*") },
                            modifier = Modifier.weight(1f),
                            minHeight = 38.dp,
                        ) {
                            Text(text = "导入 JSON / m3u8", fontSize = 13.sp)
                        }
                    }
                }
                if (showNewInput) {
                    item(key = "lp-new-input") {
                        Column(Modifier.padding(horizontal = Insets.page, vertical = 4.dp)) {
                            TextField(
                                state = newNameState,
                                label = "",
                                useLabelAsPlaceholder = false,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                TextButton(text = "取消", onClick = { showNewInput = false })
                                TextButton(
                                    text = "创建",
                                    onClick = {
                                        val created = LocalPlaylistStore.create(context, newNameState.text.toString())
                                        showNewInput = false
                                        reload()
                                        openId = created.id
                                    },
                                )
                            }
                        }
                    }
                }
                if (playlists.isEmpty()) {
                    item(key = "lp-empty") {
                        Text(
                            text = "还没有本地歌单。\n在任意歌曲的「更多」菜单点「加入本地歌单」即可收录；本地歌单独立于云端账号歌单，支持自由拖拽排序与备份导出。",
                            fontSize = 13.sp,
                            color = colors.onBackgroundVariant,
                            modifier = Modifier.padding(horizontal = Insets.page, vertical = 24.dp),
                        )
                    }
                } else {
                    items(playlists, key = { it.id }) { p ->
                        val onlineCount = p.items.count { it.isOnline }
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = Insets.page, vertical = 4.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(colors.surfaceVariant)
                                .clickable(role = Role.Button) { openId = p.id }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Playlist),
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.size(26.dp),
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(text = p.name, fontSize = 15.sp, color = colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    text = "${p.items.size} 首" + if (onlineCount > 0) "（含 $onlineCount 首在线曲目）" else " · 全本地",
                                    fontSize = 12.sp,
                                    color = colors.onBackgroundVariant,
                                )
                            }
                            Text(text = "进入 ›", fontSize = 12.sp, color = colors.primary)
                        }
                    }
                }
            }
        } else {
            // ---------------- 歌单详情视图（独立 LazyColumn 供拖拽步进交换） ----------------
            val items = openPlaylist.items
            var localItems by remember(openPlaylist.id, items) { mutableStateOf(items) }
            var draggingKey by remember { mutableStateOf<String?>(null) }
            var dragOffsetY by remember { mutableFloatStateOf(0f) }
            val rowHeightDp = 68.dp
            val density = LocalDensity.current
            val rowHeightPx = with(density) { rowHeightDp.toPx() }
            val detailListState = rememberLazyListState()
            var pointerViewportY by remember { mutableFloatStateOf(0f) }
            val dragEdgeZonePx = with(density) { 72.dp.toPx() }
            val dragMaxEdgeSpeedPx = with(density) { 420.dp.toPx() }
            val topContentPadPx = with(density) { (LocalSubPageTopInset.current + 4.dp).toPx() }
            val bottomContentPadPx = with(density) { (bottomInset + 32.dp).toPx() }

            // 与 onDrag 完全同一段换位步进：自动滚动位移也走这里，同步抵消 translationY 保持跟手不跳
            fun applyPlaylistDragDelta(deltaY: Float) {
                val activeKey = draggingKey ?: return
                dragOffsetY += deltaY
                var guard = 0
                while (guard++ < 64) {
                    val curIdx = localItems.indexOfFirst { it.key == activeKey }
                    if (curIdx < 0) break
                    val (nextIdx, rem) = LocalPlaylistModel.dragStep(curIdx, dragOffsetY, rowHeightPx, localItems.size)
                    if (nextIdx == curIdx) break
                    localItems = LocalPlaylistModel.move(localItems, curIdx, nextIdx)
                    dragOffsetY = rem
                }
            }

            // 长按拖拽边缘自动滚动：上下热区避开顶栏与底部导航栏 contentPadding 遮挡区，
            // 手指离开热区、松手或滚到列表尽头（dispatchRawDelta 返回 0）即停且不堆积残余偏移
            LaunchedEffect(draggingKey) {
                var lastFrameNs: Long? = null
                while (draggingKey != null) {
                    val frameNs = withFrameNanos { it }
                    val dtNs = lastFrameNs?.let { frameNs - it } ?: 0L
                    lastFrameNs = frameNs
                    val info = detailListState.layoutInfo
                    val vpEnd = (info.viewportSize.height.toFloat() - bottomContentPadPx).coerceAtLeast(topContentPadPx + 1f)
                    val speed = computeDragEdgeScrollVelocity(
                        pointerYInViewport = pointerViewportY,
                        viewportStartPx = topContentPadPx,
                        viewportEndPx = vpEnd,
                        edgeZonePx = dragEdgeZonePx,
                        maxSpeedPxPerSec = dragMaxEdgeSpeedPx,
                    )
                    val step = dragEdgeFrameDelta(speed, dtNs)
                    if (step != 0f) {
                        val consumed = detailListState.dispatchRawDelta(step)
                        if (consumed != 0f) applyPlaylistDragDelta(consumed)
                    }
                }
            }

            LazyColumn(
                state = detailListState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    top = LocalSubPageTopInset.current + 4.dp,
                    bottom = bottomInset + 32.dp,
                ),
                userScrollEnabled = draggingKey == null,
            ) {
                item(key = "lpd-actions-1") {
                    Column(Modifier.padding(horizontal = Insets.page, vertical = 4.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Button(
                                onClick = { playPlaylist(localItems, 0) },
                                enabled = localItems.isNotEmpty() && !resolving,
                                modifier = Modifier.weight(1f),
                                minHeight = 38.dp,
                            ) {
                                Text(text = if (resolving) "解析中…" else "播放全部", fontSize = 13.sp)
                            }
                            Button(
                                onClick = {
                                    renaming = !renaming
                                    renameState.setTextAndPlaceCursorAtEnd(openPlaylist.name)
                                },
                                modifier = Modifier.weight(1f),
                                minHeight = 38.dp,
                            ) {
                                Text(text = "重命名", fontSize = 13.sp)
                            }
                            Button(
                                onClick = { confirmDelete = !confirmDelete },
                                modifier = Modifier.weight(1f),
                                minHeight = 38.dp,
                            ) {
                                Text(text = if (confirmDelete) "确认删除" else "删除", fontSize = 13.sp)
                            }
                        }
                        if (confirmDelete) {
                            Row(
                                Modifier.fillMaxWidth().padding(top = 4.dp),
                                horizontalArrangement = Arrangement.End,
                            ) {
                                TextButton(text = "取消删除", onClick = { confirmDelete = false })
                                Spacer(Modifier.width(12.dp))
                                TextButton(
                                    text = "确认删除此歌单",
                                    onClick = {
                                        LocalPlaylistStore.delete(context, openPlaylist.id)
                                        confirmDelete = false
                                        reload()
                                        openId = null
                                    },
                                )
                            }
                        }
                        if (renaming) {
                            Spacer(Modifier.height(8.dp))
                            TextField(
                                state = renameState,
                                label = "",
                                useLabelAsPlaceholder = false,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                TextButton(
                                    text = "保存名称",
                                    onClick = {
                                        LocalPlaylistStore.rename(context, openPlaylist.id, renameState.text.toString())
                                        renaming = false
                                        reload()
                                    },
                                )
                            }
                        }
                    }
                }
                item(key = "lpd-export-row") {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = Insets.page, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row {
                            TextButton(
                                text = "导出 JSON",
                                onClick = {
                                    pendingExport = openPlaylist to false
                                    exportLauncher.launch("${openPlaylist.name}.json")
                                },
                            )
                            TextButton(
                                text = "导出 m3u8",
                                onClick = {
                                    pendingExport = openPlaylist to true
                                    exportLauncher.launch("${openPlaylist.name}.m3u8")
                                },
                            )
                        }
                    }
                    Text(
                        text = if (localItems.isEmpty()) "歌单暂无曲目" else "共 ${localItems.size} 首 · 长按任意行上下拖动排序",
                        fontSize = 12.sp,
                        color = colors.onBackgroundVariant,
                        modifier = Modifier.padding(horizontal = Insets.page, vertical = 4.dp),
                    )
                }
                itemsIndexed(localItems, key = { _, item -> item.key }) { index, item ->
                    val dragging = draggingKey == item.key
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(rowHeightDp)
                            .padding(horizontal = Insets.page, vertical = 2.dp)
                            .zIndex(if (dragging) 1f else 0f)
                            .graphicsLayer { translationY = if (dragging) dragOffsetY else 0f }
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (dragging) colors.surfaceVariant else colors.background)
                            .pointerInput(item.key) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = { localOffset ->
                                        draggingKey = item.key
                                        dragOffsetY = 0f
                                        pointerViewportY = (detailListState.layoutInfo.visibleItemsInfo
                                            .firstOrNull { it.key == item.key }?.offset ?: 0).toFloat() + localOffset.y
                                    },
                                    onDragCancel = {
                                        if (draggingKey != null) {
                                            LocalPlaylistStore.replaceItems(context, openPlaylist.id, localItems)
                                            reload()
                                        }
                                        draggingKey = null
                                        dragOffsetY = 0f
                                        pointerViewportY = 0f
                                    },
                                    onDragEnd = {
                                        LocalPlaylistStore.replaceItems(context, openPlaylist.id, localItems)
                                        draggingKey = null
                                        dragOffsetY = 0f
                                        pointerViewportY = 0f
                                        reload()
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        pointerViewportY += dragAmount.y
                                        applyPlaylistDragDelta(dragAmount.y)
                                    },
                                )
                            }
                            .clickable(role = Role.Button) { playPlaylist(localItems, index) }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (dragging) "≡" else "${index + 1}",
                            fontSize = 14.sp,
                            color = colors.onBackgroundVariant,
                            modifier = Modifier.width(28.dp),
                        )
                        Column(Modifier.weight(1f)) {
                            Text(text = item.title, fontSize = 15.sp, color = colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = "${item.artist}" + if (item.isOnline) " · 在线" else " · 本地",
                                fontSize = 12.sp,
                                color = colors.onBackgroundVariant,
                                maxLines = 1,
                            )
                        }
                        TextButton(
                            text = "移除",
                            onClick = {
                                LocalPlaylistStore.removeItem(context, openPlaylist.id, item.key)
                                reload()
                            },
                        )
                    }
                }
            }
        }
    }
}
