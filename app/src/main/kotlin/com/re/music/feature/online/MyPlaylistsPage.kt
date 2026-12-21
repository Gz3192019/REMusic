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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.re.music.data.SettingsStore
import com.re.music.data.online.AccountStore
import com.re.music.data.online.MyPlaylistStore
import com.re.music.data.online.NeteaseApi
import com.re.music.data.online.PlaylistHub
import com.re.music.data.online.Source
import com.re.music.ui.design.ImmersiveSubPage
import com.re.music.ui.design.Insets
import com.re.music.ui.design.LocalSubPageTopInset
import com.re.music.ui.design.SoftButton
import com.re.music.ui.shell.rememberRemoteArt
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.icon.symbol.Playlist
import top.yukonga.miuix.kmp.icon.symbol.Tune
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 我的歌单完整页（v1.0.69：单 LazyColumn 滚动，修复固定页头遮挡内容）。
 *
 * 顶部「自建歌单 N / 收藏歌单 M」页签 + 右侧「导入 / 同步设置」；
 * 列表为 QQ 音乐风格：方形圆角封面（带播放角标）+ 标题 + 副标题（曲目数 · 来源）。
 * 数据来自 [MyPlaylistStore]；进页面后台同步已登录平台，一个歌单都没拉到就不覆盖本地。
 * QQ 音乐「收藏歌单」默认不读取，必须用户在同步设置里主动打开开关后才会请求并展示。
 */
@Composable
fun MyPlaylistsPage(
    onBack: () -> Unit,
    onOpen: (Source, String) -> Unit,
    onOpenAccounts: () -> Unit,
    onOpenDiscover: () -> Unit,
    modifier: Modifier = Modifier,
    initialTab: Int = 0,
) {
    val colors = MiuixTheme.colorScheme
    val context = LocalContext.current
    val settings = remember { SettingsStore(context) }
    val scope = rememberCoroutineScope()

    var entries by remember { mutableStateOf(MyPlaylistStore.all()) }
    var syncing by remember { mutableStateOf(true) }
    var note by remember { mutableStateOf("") }
    var qqFavSync by remember { mutableStateOf(settings.qqFavoritePlaylistSync) }
    var tab by rememberSaveable(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 1)) }
    var showSyncDialog by remember { mutableStateOf(false) }

    suspend fun doSync() {
        syncing = true
        // 账号歌单同步：只有真有 cookie 才去问，失败不清本地
        val store = AccountStore(context)
        val notes = mutableListOf<String>()
        if (runCatching { store.has(Source.NETEASE) }.getOrDefault(false)) {
            val me = runCatching { NeteaseApi.account() }.getOrNull()
            if (me != null) {
                val lists = runCatching { NeteaseApi.myPlaylists(me.uid) }.getOrDefault(emptyList())
                if (lists.isNotEmpty()) {
                    MyPlaylistStore.replaceAccount(
                        Source.NETEASE,
                        lists.map {
                            MyPlaylistStore.Entry(
                                source = Source.NETEASE,
                                id = it.id,
                                name = it.name,
                                cover = it.coverUrl,
                                count = it.trackCount,
                                origin = MyPlaylistStore.Origin.ACCOUNT,
                            )
                        },
                    )
                    notes += "${me.nickname} · ${lists.size} 个歌单"
                } else {
                    notes += "网易云没拉到歌单，Cookie 可能已过期"
                }
            } else {
                notes += "网易云登录态失效了，去账号页重新登录一次"
            }
        }
        if (runCatching { store.has(Source.QQ) }.getOrDefault(false)) {
            val lists = runCatching { PlaylistHub.mineQq() }
            val got = lists.getOrNull().orEmpty()
            if (got.isNotEmpty()) {
                MyPlaylistStore.replaceAccount(
                    Source.QQ,
                    got.map {
                        MyPlaylistStore.Entry(
                            source = Source.QQ,
                            id = it.id,
                            name = it.name,
                            cover = it.cover,
                            count = it.count,
                            origin = MyPlaylistStore.Origin.ACCOUNT,
                        )
                    },
                )
                notes += "QQ 音乐 · ${got.size} 个自建歌单"
            } else {
                val err = lists.exceptionOrNull()?.message
                notes += "QQ 音乐：" + (err ?: "账号下没有自建歌单")
            }
            // QQ 收藏歌单（v1.0.64）：默认关闭；只有用户主动打开才请求与渲染
            if (settings.qqFavoritePlaylistSync) {
                val favResult = runCatching { PlaylistHub.favoriteQq() }
                if (favResult.isSuccess) {
                    val favs = favResult.getOrThrow()
                    MyPlaylistStore.replaceFavorites(
                        Source.QQ,
                        favs.map {
                            MyPlaylistStore.Entry(
                                source = Source.QQ,
                                id = it.id,
                                name = it.name,
                                cover = it.cover,
                                count = it.count,
                                origin = MyPlaylistStore.Origin.FAVORITE,
                            )
                        },
                    )
                    notes += if (favs.isEmpty()) "QQ 收藏歌单：暂无" else "QQ 收藏 ${favs.size} 个"
                } else {
                    notes += "QQ 收藏歌单：" + (favResult.exceptionOrNull()?.message ?: "同步失败")
                }
            }
        }
        // 如果用户关闭了开关，清掉历史缓存，避免继续显示/读取收藏歌单
        if (!settings.qqFavoritePlaylistSync) {
            val stale = MyPlaylistStore.all().any {
                it.source == Source.QQ && it.origin == MyPlaylistStore.Origin.FAVORITE
            }
            if (stale) MyPlaylistStore.clearFavorites(Source.QQ)
        }
        note = notes.joinToString(" · ")
        entries = MyPlaylistStore.all()
        syncing = false
    }

    LaunchedEffect(Unit) {
        doSync()
    }

    val selfLists = entries.filter { it.origin != MyPlaylistStore.Origin.FAVORITE }
    val favoriteLists = entries.filter { it.origin == MyPlaylistStore.Origin.FAVORITE }
    val currentList = if (tab == 0) selfLists else favoriteLists
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    ImmersiveSubPage(
        title = "我的歌单",
        subtitle = when {
            syncing -> "正在同步账号歌单…"
            entries.isEmpty() -> "暂无歌单"
            else -> "自建 ${selfLists.size} · 收藏 ${favoriteLists.size}"
        },
        onBack = onBack,
        modifier = modifier,
    ) {
        // 整页单 LazyColumn：页头也作为列表项，滚动时自然进顶栏后面，
        // 不再用固定 Column 页头叠在列表上遮住内容。
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = LocalSubPageTopInset.current + 4.dp,
                bottom = bottomInset + 32.dp,
            ),
        ) {
            item(key = "playlist-tabs") {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Insets.page),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PlaylistTab(
                        label = "自建歌单",
                        count = selfLists.size,
                        selected = tab == 0,
                        onClick = { tab = 0 },
                    )
                    Spacer(Modifier.width(14.dp))
                    PlaylistTab(
                        label = "收藏歌单",
                        count = favoriteLists.size,
                        selected = tab == 1,
                        onClick = { tab = 1 },
                    )
                    Spacer(Modifier.weight(1f))
                    Box(
                        Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onOpenDiscover() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "＋",
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Light,
                            color = colors.onBackground,
                        )
                    }
                    IconButton(
                        onClick = { showSyncDialog = true },
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Tune),
                            contentDescription = "同步设置",
                            modifier = Modifier.size(21.dp),
                            tint = colors.onBackground,
                        )
                    }
                }
            }

            if (note.isNotBlank()) {
                item(key = "playlist-note") {
                    Text(
                        text = note,
                        fontSize = 11.5.sp,
                        color = colors.onBackgroundVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = Insets.page, vertical = 6.dp),
                    )
                }
            }

            if (currentList.isEmpty()) {
                item(key = "playlist-empty-$tab") {
                    if (tab == 1) {
                        FavoriteEmptyState(
                            syncing = syncing,
                            note = note,
                            onOpenSyncSettings = { showSyncDialog = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 64.dp),
                        )
                    } else {
                        EmptyState(
                            syncing = syncing,
                            note = note,
                            onOpenAccounts = onOpenAccounts,
                            onOpenDiscover = onOpenDiscover,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 64.dp),
                        )
                    }
                }
            } else {
                items(
                    currentList,
                    key = { "${it.origin.name}-${it.key}" },
                ) { entry ->
                    QqPlaylistRow(
                        entry = entry,
                        onClick = { onOpen(entry.source, entry.id) },
                        onRemove = if (entry.origin == MyPlaylistStore.Origin.IMPORTED) {
                            {
                                MyPlaylistStore.remove(entry.source, entry.id)
                                entries = MyPlaylistStore.all()
                            }
                        } else {
                            null
                        },
                    )
                }
            }
        }
    }

    if (showSyncDialog) {
        Dialog(onDismissRequest = { showSyncDialog = false }) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(colors.surface)
                    .padding(20.dp),
            ) {
                Text(
                    text = "歌单同步",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onBackground,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "登录账号后自动同步自建歌单。QQ 音乐收藏歌单默认不读取，只有在这里开启后才会请求并显示。",
                    fontSize = 12.5.sp,
                    color = colors.onBackgroundVariant,
                )
                Spacer(Modifier.height(16.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "同步 QQ 音乐收藏歌单",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.onBackground,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = if (qqFavSync) {
                                "已开启：同步时读取并归类到「收藏歌单」"
                            } else {
                                "默认关闭；关闭后立即清掉本地收藏歌单缓存"
                            },
                            fontSize = 11.5.sp,
                            color = colors.onBackgroundVariant,
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Switch(
                        checked = qqFavSync,
                        onCheckedChange = { on ->
                            qqFavSync = on
                            settings.qqFavoritePlaylistSync = on
                            if (!on) {
                                MyPlaylistStore.clearFavorites(Source.QQ)
                                entries = MyPlaylistStore.all()
                                note = "已关闭 QQ 收藏歌单同步"
                            } else {
                                scope.launch { doSync() }
                            }
                        },
                    )
                }
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SoftButton(
                        text = "登录账号",
                        onClick = {
                            showSyncDialog = false
                            onOpenAccounts()
                        },
                        modifier = Modifier.weight(1f),
                    )
                    SoftButton(
                        text = "完成",
                        onClick = { showSyncDialog = false },
                        modifier = Modifier.weight(1f),
                        filled = true,
                    )
                }
            }
        }
    }
}

@Composable
private fun PlaylistTab(
    label: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Row(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Text(
            text = label,
            fontSize = if (selected) 19.sp else 16.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = if (selected) colors.onBackground else colors.onBackgroundVariant.copy(alpha = 0.8f),
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = count.toString(),
            fontSize = if (selected) 13.5.sp else 12.5.sp,
            color = if (selected) colors.onBackground.copy(alpha = 0.6f)
            else colors.onBackgroundVariant.copy(alpha = 0.65f),
            modifier = Modifier.padding(bottom = 2.dp),
        )
    }
}

/** QQ 音乐风格歌单行（「我的」页半展开与完整歌单页共用）。 */
@Composable
internal fun QqPlaylistRow(
    entry: MyPlaylistStore.Entry,
    onClick: () -> Unit,
    onRemove: (() -> Unit)? = null,
) {
    val colors = MiuixTheme.colorScheme
    val art = rememberRemoteArt(entry.cover)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = Insets.page, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(76.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(colors.surfaceVariant),
        ) {
            if (art != null) {
                Image(
                    bitmap = art,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Playlist),
                        contentDescription = null,
                        modifier = Modifier.size(28.dp),
                        tint = colors.onBackgroundVariant.copy(alpha = 0.45f),
                    )
                }
            }
            // QQ 音乐歌单封面右下角的播放角标
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(7.dp)
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.32f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Play),
                    contentDescription = null,
                    modifier = Modifier.size(13.dp),
                    tint = Color.White,
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = entry.name.ifBlank { "未命名歌单" },
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 21.sp,
            )
            Spacer(Modifier.height(5.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (entry.origin == MyPlaylistStore.Origin.ACCOUNT) {
                    Box(
                        Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFFF3B30)),
                    )
                    Spacer(Modifier.width(5.dp))
                }
                Text(
                    text = playlistSubtitle(entry),
                    fontSize = 12.5.sp,
                    color = colors.onBackgroundVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (onRemove != null) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = "移除",
                fontSize = 12.sp,
                color = colors.onBackgroundVariant,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onRemove() }
                    .padding(horizontal = 8.dp, vertical = 5.dp),
            )
        }
    }
}

private fun playlistSubtitle(entry: MyPlaylistStore.Entry): String {
    val countText = if (entry.count > 0) "${entry.count} 首" else "曲目数待同步"
    val from = when (entry.origin) {
        MyPlaylistStore.Origin.ACCOUNT -> "来自 ${entry.source.label}"
        MyPlaylistStore.Origin.FAVORITE -> "${entry.source.label} 收藏"
        MyPlaylistStore.Origin.IMPORTED -> "手动导入"
    }
    return "$countText · $from"
}

@Composable
private fun FavoriteEmptyState(
    syncing: Boolean,
    note: String,
    onOpenSyncSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    Box(modifier, contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 36.dp),
        ) {
            Box(
                Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(colors.surface),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Playlist),
                    contentDescription = null,
                    modifier = Modifier.size(28.dp),
                    tint = colors.onBackgroundVariant.copy(alpha = 0.6f),
                )
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = if (syncing) "正在同步…" else "还没有收藏歌单",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onBackground,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "QQ 音乐收藏歌单默认不读取，需要你在同步设置里主动开启；开启后同步时才会拉取并显示在这里。",
                fontSize = 12.5.sp,
                color = colors.onBackgroundVariant,
                textAlign = TextAlign.Center,
            )
            if (note.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = note,
                    fontSize = 11.5.sp,
                    color = colors.onBackgroundVariant,
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(Modifier.height(16.dp))
            SoftButton(
                text = "开启同步设置",
                onClick = onOpenSyncSettings,
                filled = true,
                small = true,
            )
        }
    }
}

@Composable
private fun EmptyState(
    syncing: Boolean,
    note: String,
    onOpenAccounts: () -> Unit,
    onOpenDiscover: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    Box(modifier, contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 36.dp),
        ) {
            Box(
                Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(colors.surface),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Playlist),
                    contentDescription = null,
                    modifier = Modifier.size(28.dp),
                    tint = colors.onBackgroundVariant.copy(alpha = 0.6f),
                )
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = if (syncing) "正在同步…" else "还没有歌单",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onBackground,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "登录账号后，你创建的歌单会自动同步；也可以从发现页粘链接导入。QQ 收藏歌单请点右上角同步设置主动开启。",
                fontSize = 12.5.sp,
                color = colors.onBackgroundVariant,
                textAlign = TextAlign.Center,
            )
            if (note.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = note,
                    fontSize = 11.5.sp,
                    color = colors.onBackgroundVariant,
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SoftButton(text = "登录账号", onClick = onOpenAccounts, filled = true, small = true)
                SoftButton(text = "导入歌单", onClick = onOpenDiscover, small = true)
            }
        }
    }
}