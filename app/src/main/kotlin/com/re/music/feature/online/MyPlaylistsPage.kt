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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.data.SettingsStore
import com.re.music.data.online.AccountStore
import com.re.music.data.online.MyPlaylistStore
import com.re.music.data.online.NeteaseApi
import com.re.music.data.online.PlaylistHub
import com.re.music.data.online.Source
import com.re.music.ui.design.ImmersiveSubPage
import com.re.music.ui.design.Insets
import com.re.music.ui.design.LocalSubPageTopInset
import com.re.music.ui.shell.rememberRemoteArt
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Playlist
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 我的歌单（v0.15.47；v1.0.64 增加 QQ 收藏歌单主动同步开关）。
 *
 * 数据来自 [MyPlaylistStore]（本地台账，存引用不存曲目）；每次进页面在后台
 * 对已登录的平台同步一轮，一个歌单都没拉到就不覆盖本地（多半是 Cookie 过期）。
 * QQ 音乐的「收藏歌单」默认不读取，必须用户在这里主动打开开关后才会请求。
 */
@Composable
fun MyPlaylistsPage(
    onBack: () -> Unit,
    onOpen: (Source, String) -> Unit,
    onOpenAccounts: () -> Unit,
    onOpenDiscover: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val context = LocalContext.current
    val settings = remember { SettingsStore(context) }
    val scope = rememberCoroutineScope()

    var entries by remember { mutableStateOf(MyPlaylistStore.all()) }
    var syncing by remember { mutableStateOf(true) }
    var note by remember { mutableStateOf("") }
    var qqFavSync by remember { mutableStateOf(settings.qqFavoritePlaylistSync) }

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

    val accountLists = entries.filter { it.origin == MyPlaylistStore.Origin.ACCOUNT }
    val favoriteLists = entries.filter { it.origin == MyPlaylistStore.Origin.FAVORITE }
    val importedLists = entries.filter { it.origin == MyPlaylistStore.Origin.IMPORTED }

    ImmersiveSubPage(
        title = "我的歌单",
        subtitle = when {
            syncing -> "正在同步账号歌单…"
            entries.isEmpty() -> "暂无歌单"
            else -> "${entries.size} 个歌单 · 账号同步与手动导入"
        },
        onBack = onBack,
        modifier = modifier,
    ) {
        Column(Modifier.fillMaxSize()) {
            QqFavoriteSyncRow(
                checked = qqFavSync,
                onCheckedChange = { on ->
                    qqFavSync = on
                    settings.qqFavoritePlaylistSync = on
                    if (!on) {
                        // 关闭后立刻清掉本地收藏歌单缓存，不保留用户未授权读取的数据
                        MyPlaylistStore.clearFavorites(Source.QQ)
                        entries = MyPlaylistStore.all()
                        note = "已关闭 QQ 收藏歌单同步"
                    } else {
                        scope.launch { doSync() }
                    }
                },
            )
            if (entries.isEmpty()) {
                EmptyState(
                    syncing = syncing,
                    note = note,
                    onOpenAccounts = onOpenAccounts,
                    onOpenDiscover = onOpenDiscover,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                )
                return@Column
            }

            LazyColumn(
                // 顶部留白走 contentPadding：列表全屏，内容才滚得进顶栏后面
                contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp),
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) {
                if (note.isNotBlank()) {
                    item(key = "note") {
                        Text(
                            text = note,
                            fontSize = 11.5.sp,
                            color = colors.onBackgroundVariant,
                            modifier = Modifier.padding(horizontal = Insets.page, vertical = 4.dp),
                        )
                    }
                }

                if (accountLists.isNotEmpty()) {
                    item(key = "h-account") { GroupTitle("账号歌单") }
                    items(accountLists, key = { "a-${it.key}-${it.origin.name}" }) { entry ->
                        PlaylistRow(entry = entry, onClick = { onOpen(entry.source, entry.id) })
                    }
                }

                if (favoriteLists.isNotEmpty()) {
                    item(key = "h-favorite") { GroupTitle("收藏歌单 · QQ 音乐") }
                    items(favoriteLists, key = { "f-${it.key}" }) { entry ->
                        PlaylistRow(entry = entry, onClick = { onOpen(entry.source, entry.id) })
                    }
                }

                if (importedLists.isNotEmpty()) {
                    item(key = "h-imported") { GroupTitle("导入的歌单") }
                    items(importedLists, key = { "i-${it.key}" }) { entry ->
                        PlaylistRow(
                            entry = entry,
                            onClick = { onOpen(entry.source, entry.id) },
                            onRemove = {
                                MyPlaylistStore.remove(entry.source, entry.id)
                                entries = MyPlaylistStore.all()
                            },
                        )
                    }
                }

                item(key = "more") {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = Insets.page)
                            .padding(top = 14.dp),
                    ) {
                        Text(
                            text = "粘链接导入新歌单，导入过的都会留在上面。",
                            fontSize = 12.sp,
                            color = colors.onBackgroundVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = onOpenDiscover) {
                            Text("去发现页导入", fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
}

/** QQ 收藏歌单同步开关：默认关闭，主动开启后才读取并显示收藏歌单。 */
@Composable
private fun QqFavoriteSyncRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Insets.page)
            .padding(top = LocalSubPageTopInset.current + 6.dp, bottom = 8.dp),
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
                text = if (checked) {
                    "已开启：同步时读取你的 QQ 收藏歌单并归类到「收藏歌单」"
                } else {
                    "默认关闭；只有主动开启后才会读取你的 QQ 收藏歌单"
                },
                fontSize = 11.5.sp,
                color = colors.onBackgroundVariant,
            )
        }
        Spacer(Modifier.width(10.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}

@Composable
private fun GroupTitle(text: String) {
    Text(
        text = text,
        fontSize = 12.5.sp,
        fontWeight = FontWeight.SemiBold,
        color = MiuixTheme.colorScheme.onBackgroundVariant,
        modifier = Modifier.padding(start = Insets.page, end = Insets.page, top = 12.dp, bottom = 4.dp),
    )
}

@Composable
private fun PlaylistRow(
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
            .padding(horizontal = Insets.page, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(52.dp)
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
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(
                        rememberSymbolPainter(MiuixIcons.Symbol.Playlist),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = colors.onBackgroundVariant.copy(alpha = 0.5f),
                    )
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = entry.name,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = buildString {
                    append(entry.source.label)
                    if (entry.count > 0) append(" · ${entry.count} 首")
                    append(" · ")
                    append(entry.origin.label)
                },
                fontSize = 11.5.sp,
                color = colors.onBackgroundVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (onRemove != null) {
            Text(
                text = "移除",
                fontSize = 12.sp,
                color = colors.onBackgroundVariant,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onRemove() }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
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
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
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
                    rememberSymbolPainter(MiuixIcons.Symbol.Playlist),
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
                text = "登录账号后，你创建的歌单会自动同步；QQ 收藏歌单需要主动打开上方开关才会读取。也可以在发现页粘链接导入。",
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
                Button(onClick = onOpenAccounts) { Text("登录账号", fontSize = 13.sp) }
                Button(onClick = onOpenDiscover) { Text("导入歌单", fontSize = 13.sp) }
            }
        }
    }
}