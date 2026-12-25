package com.re.music.feature.library

import android.content.ClipData
import androidx.compose.ui.graphics.painter.Painter
import android.content.Context
import android.media.MediaMetadataRetriever
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.data.Track
import com.re.music.data.online.Source
import com.re.music.quietly
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.icon.symbol.Download
import top.yukonga.miuix.kmp.icon.symbol.Favorites
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.icon.symbol.Playlist
import top.yukonga.miuix.kmp.icon.symbol.Share
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.io.File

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
private enum class SheetPanel { Actions, Info, LyricSource, EditMeta }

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
    onEditMetadata: ((String, String, String, String) -> Unit)? = null,
    /** 本地曲目为 true（跨重启持久生效），在线曲目为 false（仅本次运行显示生效）。 */
    editMetaPersistent: Boolean = true,
    /** 本地音频文件删除（经系统确认授权）；为 null 时不显示该项。 */
    onDeleteFile: (() -> Unit)? = null,
    /** 分享歌曲（本地分享音频文件或歌曲信息链接）；为 null 时不显示该项。 */
    onShare: (() -> Unit)? = null,
) {
    // 面板内切换「动作列表 / 文件信息 / 歌词换源 / 编辑信息」，不另开第二个 sheet（叠两层 overlay 会抢返回键）
    var panel by remember(track.id) { mutableStateOf(SheetPanel.Actions) }

    when (panel) {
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
            onBack = { panel = SheetPanel.Actions },
            onSave = { title, artist, album, albumArtist ->
                onEditMetadata?.invoke(title, artist, album, albumArtist)
                onDismiss()
            },
            onRestore = {
                onEditMetadata?.invoke("", "", "", "")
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
    canEditMeta: Boolean,
    onShare: (() -> Unit)?,
    onDeleteFile: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme

    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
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
            icon = rememberSymbolPainter(MiuixIcons.Symbol.Playlist),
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
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Playlist),
                onClick = onRefreshLyrics,
            )
            SheetAction(
                label = "歌词换源",
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Playlist),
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
                .clickable(onClick = onDismiss)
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
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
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
            Text(
                text = "返回",
                fontSize = 13.5.sp,
                color = colors.primary,
                modifier = Modifier
                    .clickable { onBack() }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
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
                .clickable(onClick = onDismiss)
                .padding(horizontal = 24.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("取消", fontSize = 15.5.sp, color = colors.onBackgroundVariant)
        }
    }
}

@Composable
private fun MetadataEditPanel(
    track: Track,
    persistent: Boolean,
    onBack: () -> Unit,
    onSave: (String, String, String, String) -> Unit,
    onRestore: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    var title by remember(track.id) { mutableStateOf(track.title) }
    var artist by remember(track.id) { mutableStateOf(track.artist) }
    var album by remember(track.id) { mutableStateOf(track.album) }
    var albumArtist by remember(track.id) { mutableStateOf(track.albumArtist) }
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 8.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 12.dp, top = 8.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "编辑歌曲信息",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onBackground,
                )
                Text(
                    text = if (persistent) "只改 App 内显示，不改动原音频文件；留空沿用原标签" else "在线歌曲仅本次显示生效；留空沿用原信息",
                    fontSize = 12.sp,
                    color = colors.onBackgroundVariant,
                )
            }
            Text(
                text = "返回",
                fontSize = 13.5.sp,
                color = colors.primary,
                modifier = Modifier
                    .clickable { onBack() }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            )
        }
        HorizontalDivider()
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(top = 14.dp),
        ) {
            EditField(label = "歌曲名", value = title, onValueChange = { title = it })
            Spacer(Modifier.height(12.dp))
            EditField(label = "歌手", value = artist, onValueChange = { artist = it })
            Spacer(Modifier.height(12.dp))
            EditField(label = "专辑", value = album, onValueChange = { album = it })
            Spacer(Modifier.height(12.dp))
            EditField(label = "专辑艺术家（留空同原标签）", value = albumArtist, onValueChange = { albumArtist = it })
        }
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(top = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "恢复原标签",
                fontSize = 13.5.sp,
                color = colors.primary,
                modifier = Modifier
                    .clickable { onRestore() }
                    .padding(vertical = 8.dp, horizontal = 4.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "清除修改并还原首次编辑前的信息",
                fontSize = 12.sp,
                color = colors.onBackgroundVariant,
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
        ) {
            Row(
                Modifier
                    .weight(1f)
                    .clickable { onDismiss() }
                    .padding(vertical = 12.dp),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
            ) {
                Text("取消", fontSize = 15.sp, color = colors.onBackgroundVariant)
            }
            Row(
                Modifier
                    .weight(1f)
                    .clickable { onSave(title, artist, album, albumArtist) }
                    .padding(vertical = 12.dp),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
            ) {
                Text(
                    "保存",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.primary,
                )
            }
        }
    }
}

@Suppress("DEPRECATION")
@Composable
private fun EditField(label: String, value: String, onValueChange: (String) -> Unit) {
    val colors = MiuixTheme.colorScheme
    Column(Modifier.fillMaxWidth()) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = colors.onBackgroundVariant,
            modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
        )
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(color = colors.onBackground, fontSize = 15.sp),
            cursorBrush = SolidColor(colors.primary),
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surfaceVariant, RoundedCornerShape(12.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp),
        )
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

    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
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
            Text(
                text = "返回",
                fontSize = 13.5.sp,
                color = colors.primary,
                modifier = Modifier
                    .clickable { onBack() }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            )
        }

        HorizontalDivider()

        InfoRow("歌曲", track.title)
        InfoRow("歌手", track.artist.ifBlank { "未知艺术家" })
        InfoRow("专辑", track.album.ifBlank { "未知专辑" })
        InfoRow("格式", track.format.ifBlank { info?.mime?.substringAfter('/')?.uppercase() ?: "—" })
        InfoRow("时长", mmss(track.durationMs))
        if (track.onlineSource.isNotBlank()) {
            InfoRow("来源", track.onlineSource)
        }
        info?.let { p ->
            if (p.sizeBytes > 0L) InfoRow("大小", formatSize(p.sizeBytes))
            if (p.bitrate > 0) InfoRow("比特率", "${p.bitrate / 1000} kbps")
            if (p.year.isNotBlank() && p.year != "0") InfoRow("年份", p.year)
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
                    Text(
                        text = if (copied) "已复制" else "复制",
                        fontSize = 12.sp,
                        color = colors.primary,
                        modifier = Modifier
                            .clickable {
                                copyToClipboard(context, location)
                                copied = true
                            }
                            .padding(horizontal = 6.dp, vertical = 4.dp),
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
                .clickable(onClick = onDismiss)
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
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = icon,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = colors.primary,
        )
        Spacer(Modifier.height(0.dp))
        Text(
            text = label,
            fontSize = 15.5.sp,
            color = colors.onBackground,
            modifier = Modifier.padding(start = 14.dp),
        )
    }
}
