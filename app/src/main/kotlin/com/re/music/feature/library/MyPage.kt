package com.re.music.feature.library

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.ui.design.Insets
import com.re.music.ui.design.UiStylePrefs
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Favorites
import top.yukonga.miuix.kmp.icon.symbol.Folder
import top.yukonga.miuix.kmp.icon.symbol.NotesFill
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 「我的」页：收纳文件夹、我的歌单、收藏三个入口。
 *
 * 原来底栏第二项直接是文件夹列表；现在改成「我的」聚合页，收藏再在二级页里分本地 / 网络两页签。
 */
@Composable
fun MyPage(
    listState: LazyListState,
    contentPadding: PaddingValues,
    folderCount: Int,
    playlistCount: Int,
    localFavoriteCount: Int,
    onlineFavoriteCount: Int,
    onOpenFolders: () -> Unit,
    onOpenMyPlaylists: () -> Unit,
    onOpenFavorites: () -> Unit,
) {
    LazyColumn(
        state = listState,
        contentPadding = contentPadding,
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "my-entries") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Insets.page)
                    .padding(top = 10.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MyEntryCard(
                    title = "文件夹",
                    subtitle = if (folderCount > 0) "已扫描 $folderCount 个目录" else "按目录浏览本地音乐",
                    icon = rememberSymbolPainter(MiuixIcons.Symbol.Folder),
                    onClick = onOpenFolders,
                )
                MyEntryCard(
                    title = "我的歌单",
                    subtitle = if (playlistCount > 0) "$playlistCount 个歌单" else "导入或创建歌单",
                    icon = rememberSymbolPainter(MiuixIcons.Symbol.NotesFill),
                    onClick = onOpenMyPlaylists,
                )
                MyEntryCard(
                    title = "收藏",
                    subtitle = "本地 $localFavoriteCount 首 · 网络 $onlineFavoriteCount 首",
                    icon = rememberSymbolPainter(MiuixIcons.Symbol.Favorites),
                    onClick = onOpenFavorites,
                )
            }
        }
    }
}

@Composable
private fun MyEntryCard(
    title: String,
    subtitle: String,
    icon: Painter,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val body: @Composable () -> Unit = {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(colors.primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = icon,
                    contentDescription = null,
                    modifier = Modifier.size(21.dp),
                    tint = colors.primary,
                )
            }
            Spacer(Modifier.width(13.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = colors.onBackgroundVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = "›",
                fontSize = 22.sp,
                color = colors.onBackgroundVariant,
            )
        }
    }
    if (UiStylePrefs.isMiuix()) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 18.dp,
            insideMargin = PaddingValues(0.dp),
            onClick = onClick,
        ) {
            body()
        }
        return
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(colors.surface)
            .clickable(onClick = onClick),
    ) {
        body()
    }
}