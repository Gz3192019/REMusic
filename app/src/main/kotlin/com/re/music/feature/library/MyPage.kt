package com.re.music.feature.library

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.ui.design.Insets
import com.re.music.ui.design.UiStylePrefs
import com.re.music.ui.shell.rememberRemoteArt
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Download
import top.yukonga.miuix.kmp.icon.symbol.Favorites
import top.yukonga.miuix.kmp.icon.symbol.Folder
import top.yukonga.miuix.kmp.icon.symbol.Music1
import top.yukonga.miuix.kmp.icon.symbol.NotesFill
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 「我的」页（v1.0.67 重排）。
 *
 * 顶部账号卡片（登录入口从设置迁来），核心入口「全部音乐」，下方四宫格收纳
 * 文件夹 / 我的歌单 / 收藏 / 下载；设置改为右上角齿轮进入的二级页。
 */
@Composable
fun MyPage(
    listState: LazyListState,
    contentPadding: PaddingValues,
    trackCount: Int,
    totalDurationMs: Long,
    accountSummary: String,
    accountAvatarUrl: String? = null,
    folderCount: Int,
    playlistCount: Int,
    localFavoriteCount: Int,
    onlineFavoriteCount: Int,
    downloadActive: Int,
    downloadDone: Int,
    onOpenAccounts: () -> Unit,
    onOpenAllMusic: () -> Unit,
    onOpenFolders: () -> Unit,
    onOpenMyPlaylists: () -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenDownloads: () -> Unit,
    onPlayAll: () -> Unit = {},
    onShuffleAll: () -> Unit = {},
) {
    LazyColumn(
        state = listState,
        contentPadding = contentPadding,
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "my-account") {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Insets.page)
                    .padding(top = 8.dp),
            ) {
                MyAccountCard(accountSummary, accountAvatarUrl, onOpenAccounts)
                Spacer(Modifier.height(12.dp))
                AllMusicCard(
                    trackCount = trackCount,
                    totalDurationMs = totalDurationMs,
                    onOpen = onOpenAllMusic,
                    onPlayAll = onPlayAll,
                    onShuffleAll = onShuffleAll,
                )
            }
        }
        item(key = "my-grid") {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Insets.page)
                    .padding(top = 12.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    MyGridCard(
                        title = "文件夹",
                        subtitle = if (folderCount > 0) "$folderCount 个目录" else "按目录浏览",
                        icon = rememberSymbolPainter(MiuixIcons.Symbol.Folder),
                        modifier = Modifier.weight(1f),
                        onClick = onOpenFolders,
                    )
                    MyGridCard(
                        title = "我的歌单",
                        subtitle = if (playlistCount > 0) "$playlistCount 个歌单" else "导入或创建",
                        icon = rememberSymbolPainter(MiuixIcons.Symbol.NotesFill),
                        modifier = Modifier.weight(1f),
                        onClick = onOpenMyPlaylists,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    MyGridCard(
                        title = "收藏",
                        subtitle = "本地 $localFavoriteCount · 网络 $onlineFavoriteCount",
                        icon = rememberSymbolPainter(MiuixIcons.Symbol.Favorites),
                        modifier = Modifier.weight(1f),
                        onClick = onOpenFavorites,
                    )
                    MyGridCard(
                        title = "下载",
                        subtitle = if (downloadActive > 0) "$downloadActive 个进行中 · $downloadDone 首已下载"
                        else "$downloadDone 首已下载",
                        icon = rememberSymbolPainter(MiuixIcons.Symbol.Download),
                        modifier = Modifier.weight(1f),
                        onClick = onOpenDownloads,
                    )
                }
            }
        }
    }
}

@Composable
private fun MyAccountCard(summary: String, avatarUrl: String?, onClick: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    val avatar = rememberRemoteArt(avatarUrl.orEmpty())
    MyCardSurface(onClick = onClick, cornerRadius = 20.dp) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(colors.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                if (avatar != null) {
                    Image(
                        bitmap = avatar,
                        contentDescription = "QQ 头像",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Text(
                        text = "♪",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.primary,
                    )
                }
            }
            Spacer(Modifier.width(13.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = "账号登录",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = summary,
                    fontSize = 12.sp,
                    color = colors.onBackgroundVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = "管理 ›",
                fontSize = 12.5.sp,
                color = colors.primary,
            )
        }
    }
}

@Composable
private fun AllMusicCard(
    trackCount: Int,
    totalDurationMs: Long,
    onOpen: () -> Unit,
    onPlayAll: () -> Unit,
    onShuffleAll: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    MyCardSurface(onClick = onOpen, cornerRadius = 22.dp) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 15.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.primary.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Music1),
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                        tint = colors.primary,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "全部音乐",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onBackground,
                        maxLines = 1,
                    )
                    Text(
                        text = "$trackCount 首 · ${formatTotalDuration(totalDurationMs)}",
                        fontSize = 12.sp,
                        color = colors.onBackgroundVariant,
                        maxLines = 1,
                    )
                }
                Text(
                    text = "›",
                    fontSize = 24.sp,
                    color = colors.onBackgroundVariant,
                )
            }
            if (trackCount > 0) {
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MyActionChip("播放全部", Modifier.weight(1f), onPlayAll)
                    MyActionChip("随机播放", Modifier.weight(1f), onShuffleAll)
                }
            }
        }
    }
}

@Composable
private fun MyActionChip(text: String, modifier: Modifier, onClick: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    Box(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(colors.primary.copy(alpha = 0.12f))
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = colors.primary,
        )
    }
}

@Composable
private fun MyGridCard(
    title: String,
    subtitle: String,
    icon: Painter,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    MyCardSurface(onClick = onClick, cornerRadius = 18.dp, modifier = modifier) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 13.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(colors.primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = icon,
                    contentDescription = null,
                    modifier = Modifier.size(19.dp),
                    tint = colors.primary,
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    fontSize = 11.sp,
                    color = colors.onBackgroundVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun MyCardSurface(
    onClick: () -> Unit,
    cornerRadius: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    if (UiStylePrefs.isMiuix()) {
        Card(
            modifier = modifier.fillMaxWidth(),
            cornerRadius = cornerRadius,
            insideMargin = PaddingValues(0.dp),
            onClick = onClick,
        ) {
            content()
        }
    } else {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(cornerRadius))
                .background(colors.surface)
                .clickable(onClick = onClick),
        ) {
            content()
        }
    }
}

private fun formatTotalDuration(ms: Long): String {
    if (ms <= 0L) return "暂无时长"
    val totalMinutes = ms / 60_000L
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return if (hours > 0) "${hours}小时${minutes}分" else "${minutes}分钟"
}