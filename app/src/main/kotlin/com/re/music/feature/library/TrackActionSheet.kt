package com.re.music.feature.library

import android.content.ClipData
import android.content.Context
import android.media.MediaMetadataRetriever
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.re.music.data.Track
import com.re.music.data.online.Source
import com.re.music.quietly
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Cycle
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Download
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.icon.symbol.Favorites
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.icon.symbol.Next
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.icon.symbol.Playlist
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Share
import top.yukonga.miuix.kmp.icon.symbol.Undo
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.TextButton

/**
 * 曲目操作表。
 *
 * 结构照澎湃OS 的长按菜单：顶部一行"这是什么"，下面一串单行动作，
 * 最后单独隔一条"取消"。动作带图标，取消不带 —— 两者语义不同，
 * 混在同一种行里会让人分不清哪个是破坏性操作。
 *
 * v0.15.48：之前「下一首播放」「查看文件信息」「下载到本地」三项都只关菜单、
 * 什么都不做（点了必然"没反应"）。现在下一首真插队、文件信息在同一个面板里展开、
 * 下载交给 [com.re.music.data.download.DownloadManager]。
 */
private enum class SheetPanel { Actions, Info, LyricSource, EditMeta, AddPlaylist }

@Composable
fun TrackActionSheet(
    track: Track,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    favorite: Boolean = false,
    onToggleFavorite: () -> Unit = {},
    onPlayNext: () -> Unit = {},
    /** 只有在线曲目才给「下载」；为 null 时不显示这一行。 */
    onDownload: (() -> Unit)? = null,
    /** v1.0.80：重新获取歌词（清歌词缓存后重取）。 */
    onRefreshLyrics: (() -> Unit)? = null,
    /** v1.0.80：按指定平台换歌词源。 */
    onPickLyricSource: ((Source) -> Unit)? = null,
    /** 编辑曲目元数据（歌曲名 / 歌手 / 专辑 / 专辑艺术家）；本地持久覆盖，在线会话内生效。 */
    onEditMetadata: ((com.re.music.data.track.TrackMetaModel.Fields) -> Unit)? = null,
    /** 本地曲目为 true（跨重启持久生效），在线曲目为 false（仅本次运行显示生效）。 */
    editMetaPersistent: Boolean = true,
    /** 本地音频文件删除（经系统确认授权）；为 null 时不显示该项。 */
    onDeleteFile: (() -> Unit)? = null,
    /** 分享歌曲（本地分享音频文件或歌曲信息链接）；为 null 时不显示该项。 */
    onShare: (() -> Unit)? = null,
    /** 自定义歌词覆盖被保存或清空后回调（供 AppShell 刷新正在显示的歌词）。 */
    onLyricOverrideSaved: (() -> Unit)? = null,
) {
    // 面板内切换「动作列表 / 文件信息 / 歌词换源 / 编辑信息」，不另开第二个 sheet（叠两层 overlay 会抢返回键）
    var panel by remember(track.id) { mutableStateOf(SheetPanel.Actions) }
    // 子面板先退动作列表、不直接关底表（02）：content() 在底表自身 handler 之后组合，
    // 同优先级 overlayHandlers 采用 LIFO，本 handler 在 panel != Actions 时优先消费返回；回 Actions 后自动放行给底表关闭。
    NavigationBackHandler(
        state = rememberNavigationEventState(currentInfo = NavigationEventInfo.None),
        isBackEnabled = panel != SheetPanel.Actions,
        onBackCancelled = {},
        onBackCompleted = { panel = SheetPanel.Actions },
    )
    val localCtx = LocalContext.current

    when (panel) {
        SheetPanel.AddPlaylist -> AddToLocalPlaylistPanel(
            track = track,
            onBack = { panel = SheetPanel.Actions },
            onDismiss = onDismiss,
        )
        SheetPanel.Info -> TrackInfoPanel(
            track = track,
            onBack = { panel = SheetPanel.Actions },
            onDismiss = onDismiss,
        )
        SheetPanel.LyricSource -> LyricSourcePanel(
            track = track,
            onBack = { panel = SheetPanel.Actions },
            onPick = { source ->
                onPickLyricSource?.invoke(source)
                onDismiss()
            },
            onDismiss = onDismiss,
        )
        SheetPanel.EditMeta -> MetadataEditPanel(
            track = track,
            persistent = editMetaPersistent,
            onSave = { fields, newLyric ->
                onEditMetadata?.invoke(fields)
                if (newLyric != null) {
                    com.re.music.data.track.TrackOverrideStore.saveLyric(localCtx, track.id, newLyric)
                    onLyricOverrideSaved?.invoke()
                }
                onDismiss()
            },
            onRestore = {
                // 全空 Fields 走 resolve 全空分支清除全部覆盖恢复原标签（含新扩展字段与歌词覆盖）
                onEditMetadata?.invoke(com.re.music.data.track.TrackMetaModel.Fields())
                com.re.music.data.track.TrackOverrideStore.saveLyric(localCtx, track.id, "")
                onLyricOverrideSaved?.invoke()
                onDismiss()
            },
            onDismiss = onDismiss,
        )
        SheetPanel.Actions -> ActionList(
            track = track,
            favorite = favorite,
            onPlay = onPlay,
            onPlayNext = onPlayNext,
            onToggleFavorite = onToggleFavorite,
            onDownload = onDownload,
            onShowInfo = { panel = SheetPanel.Info },
            hasLyricActions = onRefreshLyrics != null || onPickLyricSource != null,
            onRefreshLyrics = {
                onRefreshLyrics?.invoke()
                onDismiss()
            },
            onShowLyricSource = { panel = SheetPanel.LyricSource },
            onShowEditMeta = { panel = SheetPanel.EditMeta },
            onShowAddPlaylist = { panel = SheetPanel.AddPlaylist },
            canEditMeta = onEditMetadata != null,
            onShare = onShare,
            onDeleteFile = onDeleteFile,
            onDismiss = onDismiss,
        )
    }
}

@Composable
private fun ActionList(
    track: Track,
    favorite: Boolean,
    onPlay: () -> Unit,
    onPlayNext: () -> Unit,
    onToggleFavorite: () -> Unit,
    onDownload: (() -> Unit)?,
    onShowInfo: () -> Unit,
    hasLyricActions: Boolean,
    onRefreshLyrics: () -> Unit,
    onShowLyricSource: () -> Unit,
    onShowEditMeta: () -> Unit,
    onShowAddPlaylist: () -> Unit,
    canEditMeta: Boolean,
    onShare: (() -> Unit)?,
    onDeleteFile: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme

    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 8.dp)) {
        // 头部：标题 + 副信息，不做成可点项
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(top = 8.dp, bottom = 14.dp),
        ) {
            Text(
                text = track.title,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "${track.artist} · ${track.album} · ${track.format}",
                fontSize = 12.5.sp,
                color = colors.onBackgroundVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        HorizontalDivider()

        SheetAction(
            label = "立即播放",
            icon = rememberSymbolPainter(MiuixIcons.Symbol.Play),
            onClick = {
                onPlay()
                onDismiss()
            },
        )
        SheetAction(
            label = "下一首播放",
            icon = rememberSymbolPainter(MiuixIcons.Symbol.Next),
            onClick = {
                onPlayNext()
                onDismiss()
            },
        )
        SheetAction(
            label = if (favorite) "取消收藏" else "加入收藏",
            icon = rememberSymbolPainter(MiuixIcons.Symbol.Favorites),
            onClick = {
                onToggleFavorite()
                onDismiss()
            },
        )
        SheetAction(
            label = "加入本地歌单",
            icon = rememberSymbolPainter(MiuixIcons.Symbol.Playlist),
            onClick = onShowAddPlaylist,
        )
        // 只有在线曲目才给「下载」——本地曲目已经在磁盘上，摆一个点了没用的键是噪音
        if (track.id < 0L && onDownload != null) {
            SheetAction(
                label = "下载到本地",
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Download),
                onClick = {
                    onDownload()
                    onDismiss()
                },
            )
        }
        if (onShare != null) {
            SheetAction(
                label = "分享歌曲",
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Share),
                onClick = {
                    onShare()
                    onDismiss()
                },
            )
        }
        if (hasLyricActions) {
            SheetAction(
                label = "重新获取歌词",
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Refresh),
                onClick = onRefreshLyrics,
            )
            SheetAction(
                label = "歌词换源",
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Cycle),
                onClick = onShowLyricSource,
            )
        }
        if (canEditMeta) {
            SheetAction(
                label = "编辑歌曲信息",
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Edit),
                onClick = onShowEditMeta,
            )
        }
        SheetAction(label = "查看文件信息", icon = rememberSymbolPainter(MiuixIcons.Symbol.Info), onClick = onShowInfo)
        if (onDeleteFile != null) {
            SheetAction(
                label = "删除本地文件…",
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Delete),
                onClick = {
                    onDeleteFile()
                    onDismiss()
                },
            )
        }

        Spacer(Modifier.height(8.dp))
        HorizontalDivider()

        // 取消：无图标、居中感更强，和上面的动作明确分区
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onDismiss, role = Role.Button)
                .heightIn(min = 48.dp)
                .padding(horizontal = 24.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "取消",
                fontSize = 15.5.sp,
                color = colors.onBackgroundVariant,
            )
        }
    }
}

/** 可选歌词源：只列公开歌词接口稳定的五个平台。 */
private val LYRIC_SOURCES = listOf(
    Source.NETEASE,
    Source.QQ,
    Source.KUGOU,
    Source.KUWO,
    Source.MIGU,
)

@Composable
private fun LyricSourcePanel(
    track: Track,
    onBack: () -> Unit,
    onPick: (Source) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 8.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 12.dp, top = 8.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "歌词换源",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onBackground,
                )
                Text(
                    text = "${track.title} · 选择一个平台重新搜词",
                    fontSize = 12.5.sp,
                    color = colors.onBackgroundVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TextButton(
                text = "返回",
                onClick = onBack,
                minWidth = 0.dp,
                minHeight = 48.dp,
                insideMargin = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                colors = ButtonDefaults.textButtonColorsPrimary(),
                textStyle = TextStyle(fontSize = 13.5.sp),
            )
        }
        HorizontalDivider()
        LYRIC_SOURCES.forEach { source ->
            SheetAction(
                label = source.label,
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Playlist),
                onClick = { onPick(source) },
            )
        }
        Spacer(Modifier.height(8.dp))
        HorizontalDivider()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onDismiss, role = Role.Button)
                .heightIn(min = 48.dp)
                .padding(horizontal = 24.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("取消", fontSize = 15.5.sp, color = colors.onBackgroundVariant)
        }
    }
}

/** 探测到的文件属性；本地文件才有比特率/年份，在线曲目只剩元信息。 */
private data class ProbeInfo(
    val fileName: String = "",
    val sizeBytes: Long = 0L,
    val bitrate: Int = 0,
    val mime: String = "",
    val year: String = "",
)

private fun probe(track: Track): ProbeInfo {
    val path = track.path
    val file = if (path.isNotBlank()) File(path) else null
    val exists = file != null && file.exists()
    val size = if (exists) runCatching { file.length() }.getOrDefault(0L) else 0L
    val name = when {
        exists -> file.name
        path.isNotBlank() -> path.substringAfterLast('/')
        else -> track.uri.substringAfterLast('/').substringBefore('?')
    }
    if (!exists) return ProbeInfo(fileName = name)

    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(path)
        ProbeInfo(
            fileName = name,
            sizeBytes = size,
            bitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                ?.toIntOrNull() ?: 0,
            mime = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE).orEmpty(),
            year = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR).orEmpty(),
        )
    } catch (_: Throwable) {
        ProbeInfo(fileName = name, sizeBytes = size)
    } finally {
        quietly { retriever.release() }
    }
}

/**
 * 文件信息面板：动作表里点「查看文件信息」后原地展开。
 *
 * 读文件属性（大小/比特率）要碰磁盘和解码器，放到 IO 线程；读不到就少显示几行，
 * 不阻塞、不报错。路径一行可点复制——排查"这首歌怎么放不出来"时最常用。
 */
@Composable
private fun TrackInfoPanel(
    track: Track,
    onBack: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val context = LocalContext.current

    val info by produceState(initialValue = null as ProbeInfo?, track.id, track.path, track.uri) {
        value = withContext(Dispatchers.IO) { probe(track) }
    }

    var copied by remember(track.id) { mutableStateOf(false) }

    val location = track.path.ifBlank { track.uri }

    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 8.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 12.dp, top = 8.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "文件信息",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onBackground,
                )
                Text(
                    text = track.title,
                    fontSize = 12.5.sp,
                    color = colors.onBackgroundVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TextButton(
                text = "返回",
                onClick = onBack,
                minWidth = 0.dp,
                minHeight = 48.dp,
                insideMargin = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                colors = ButtonDefaults.textButtonColorsPrimary(),
                textStyle = TextStyle(fontSize = 13.5.sp),
            )
        }

        HorizontalDivider()

        InfoRow("歌曲", track.title)
        InfoRow("歌手", track.artist.ifBlank { "未知艺术家" })
        InfoRow("专辑", track.album.ifBlank { "未知专辑" })
        if (track.albumArtist.isNotBlank()) InfoRow("专辑艺术家", track.albumArtist)
        if (track.genre.isNotBlank()) InfoRow("流派", track.genre)
        if (track.trackNumber.isNotBlank()) InfoRow("音轨号", track.trackNumber)
        InfoRow("格式", track.format.ifBlank { info?.mime?.substringAfter('/')?.uppercase() ?: "—" })
        InfoRow("时长", mmss(track.durationMs))
        if (track.onlineSource.isNotBlank()) {
            InfoRow("来源", track.onlineSource)
        }
        val displayYear = track.year.ifBlank { info?.year.orEmpty() }
        if (displayYear.isNotBlank() && displayYear != "0") InfoRow("年份", displayYear)
        info?.let { p ->
            if (p.sizeBytes > 0L) InfoRow("大小", formatSize(p.sizeBytes))
            if (p.bitrate > 0) InfoRow("比特率", "${p.bitrate / 1000} kbps")
        }

        if (location.isNotBlank()) {
            HorizontalDivider(Modifier.padding(top = 4.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(top = 10.dp, bottom = 4.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (track.path.isNotBlank()) "文件路径" else "在线地址",
                        fontSize = 12.sp,
                        color = colors.onBackgroundVariant,
                    )
                    Spacer(Modifier.width(8.dp))
                    TextButton(
                        text = if (copied) "已复制" else "复制",
                        onClick = {
                            copyToClipboard(context, location)
                            copied = true
                        },
                        minWidth = 0.dp,
                        minHeight = 40.dp,
                        insideMargin = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        textStyle = TextStyle(fontSize = 12.sp),
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = location,
                    fontSize = 11.5.sp,
                    color = colors.onBackgroundVariant,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Spacer(Modifier.height(8.dp))
        HorizontalDivider()

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onDismiss, role = Role.Button)
                .heightIn(min = 48.dp)
                .padding(horizontal = 24.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "关闭",
                fontSize = 15.5.sp,
                color = colors.onBackgroundVariant,
            )
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    val colors = MiuixTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            color = colors.onBackgroundVariant,
            modifier = Modifier.width(68.dp),
        )
        Text(
            text = value,
            fontSize = 13.5.sp,
            color = colors.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun copyToClipboard(context: Context, text: String) {
    quietly {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("remusic", text))
    }
}

private fun formatSize(bytes: Long): String = when {
    bytes >= 1024L * 1024 * 1024 -> "%.2f GB".format(bytes / 1024.0 / 1024 / 1024)
    bytes >= 1024L * 1024 -> "%.1f MB".format(bytes / 1024.0 / 1024)
    bytes >= 1024L -> "%.0f KB".format(bytes / 1024.0)
    else -> "$bytes B"
}

private fun mmss(ms: Long): String {
    if (ms <= 0L) return "—"
    val total = ms / 1000
    return "%d:%02d".format(total / 60, total % 60)
}

@Composable
private fun SheetAction(
    label: String,
    icon: Painter,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick, role = Role.Button)
            .padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = icon,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = colors.primary,
        )
        Text(
            text = label,
            fontSize = 15.5.sp,
            color = colors.onBackground,
            modifier = Modifier.padding(start = 14.dp),
        )
    }
}

/** 「加入本地歌单」面板（第 8 口）：直接读写 LocalPlaylistStore，选择已有歌单或现场新建。 */
@Composable
private fun AddToLocalPlaylistPanel(
    track: Track,
    onBack: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val context = LocalContext.current
    var playlists by remember { mutableStateOf(com.re.music.data.playlist.LocalPlaylistStore.all(context)) }
    var creatingNew by remember { mutableStateOf(false) }
    val nameState = rememberTextFieldState("")

    fun addTo(playlistId: String, playlistName: String) {
        val added = com.re.music.data.playlist.LocalPlaylistStore.addTracks(context, playlistId, listOf(track))
        val msg = if (added > 0) "已加入「$playlistName」" else "「$playlistName」里已有这首歌"
        android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
        onDismiss()
    }

    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 20.dp)) {
        Box(
            Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            IconButton(onClick = onBack, modifier = Modifier.align(Alignment.CenterStart)) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Undo),
                    contentDescription = "返回",
                    tint = colors.onBackground,
                    modifier = Modifier.size(22.dp),
                )
            }
            Text(text = "加入本地歌单", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = colors.onBackground)
        }

        if (creatingNew) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                top.yukonga.miuix.kmp.basic.TextField(
                    state = nameState,
                    label = "",
                    useLabelAsPlaceholder = false,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth()) {
                    top.yukonga.miuix.kmp.basic.TextButton(
                        text = "取消",
                        onClick = { creatingNew = false },
                        modifier = Modifier.weight(1f),
                    )
                    top.yukonga.miuix.kmp.basic.TextButton(
                        text = "创建并加入",
                        onClick = {
                            val created = com.re.music.data.playlist.LocalPlaylistStore.create(
                                context, nameState.text.toString(),
                            )
                            addTo(created.id, created.name)
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        } else {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(role = Role.Button) { creatingNew = true }
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = "+ 新建本地歌单", fontSize = 15.sp, color = colors.primary, fontWeight = FontWeight.Medium)
            }
            if (playlists.isEmpty()) {
                Text(
                    text = "还没有本地歌单，点上方新建一个（可离线保存、拖拽排序、导入导出）",
                    fontSize = 12.sp,
                    color = colors.onBackgroundVariant,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                )
            } else {
                playlists.forEach { p ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(role = Role.Button) { addTo(p.id, p.name) }
                            .padding(horizontal = 24.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(text = p.name, fontSize = 15.sp, color = colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(text = "${p.items.size} 首 · 本地快照", fontSize = 12.sp, color = colors.onBackgroundVariant)
                        }
                        Text(text = "加入", fontSize = 12.sp, color = colors.primary)
                    }
                }
            }
        }
    }
}
