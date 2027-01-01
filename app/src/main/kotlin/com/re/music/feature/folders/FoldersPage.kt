package com.re.music.feature.folders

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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.data.MusicFolder
import com.re.music.ui.design.ImmersiveSubPage
import com.re.music.ui.design.Insets
import com.re.music.ui.design.LocalSubPageTopInset
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Folder
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.ui.semantics.Role

/** 文件夹列表二级页：从「我的」进入，带返回顶栏。 */
@Composable
fun FoldersListPage(
    folders: List<MusicFolder>,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onOpen: (MusicFolder) -> Unit = {},
    onOpenSearch: (Rect) -> Unit = {},
) {
    val listState = rememberLazyListState()
    ImmersiveSubPage(
        title = "文件夹",
        onBack = onBack,
        modifier = modifier,
    ) {
        val topInset = LocalSubPageTopInset.current
        FoldersContent(
            folders = folders,
            listState = listState,
            contentPadding = PaddingValues(top = topInset + 4.dp, bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 16.dp),
            onOpen = onOpen,
            onOpenSearch = onOpenSearch,
        )
    }
}

@Composable
private fun FoldersContent(
    folders: List<MusicFolder>,
    listState: LazyListState,
    contentPadding: PaddingValues,
    onOpen: (MusicFolder) -> Unit,
    onOpenSearch: (Rect) -> Unit,
) {
    LazyColumn(
        state = listState,
        contentPadding = contentPadding,
        modifier = Modifier.fillMaxSize(),
    ) {
        if (folders.isEmpty()) {
            item(key = "folders-empty") {
                FolderEmptyCard(onOpenSearch = onOpenSearch)
            }
            return@LazyColumn
        }
        items(folders, key = { it.path }) { folder ->
            FolderRow(folder, onClick = { onOpen(folder) })
        }
    }
}

/** 没有本地目录时不留白页：说明情况并给一条去「在线搜索」的路。 */
@Composable
private fun FolderEmptyCard(onOpenSearch: (Rect) -> Unit) {
    val colors = MiuixTheme.colorScheme
    var cardRect by remember { mutableStateOf(Rect.Zero) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Insets.page)
            .padding(top = 12.dp)
            .onGloballyPositioned { cardRect = it.boundsInRoot() }
            .clip(RoundedCornerShape(20.dp))
            .background(colors.surface)
            .padding(horizontal = 16.dp, vertical = 16.dp),
    ) {
        Text(
            text = "还没有本地目录",
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.onBackground,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "本地还没扫到带音乐的文件夹。可以先扫描本地音乐，或者直接去在线搜索找歌——在线部分不依赖本地曲库。",
            fontSize = 12.sp,
            color = colors.onBackgroundVariant,
        )
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(22.dp))
                .background(colors.primary.copy(alpha = 0.10f))
                .clickable(role = Role.Button) { onOpenSearch(cardRect) }
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "在线搜索",
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = colors.primary,
            )
        }
    }
}

@Composable
private fun FolderRow(folder: MusicFolder, onClick: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    val name = folder.path.substringAfterLast('/').ifBlank { folder.path }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button) { onClick() }
            .padding(horizontal = Insets.page)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(colors.primary.copy(alpha = 0.10f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Folder),
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                tint = colors.primary,
            )
        }

        Spacer(Modifier.width(12.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = name,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(1.dp))
            Text(
                text = folder.path,
                fontSize = 12.sp,
                color = colors.onBackgroundVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(Modifier.width(12.dp))

        Text(
            text = "${folder.trackCount}",
            fontSize = 12.5.sp,
            color = colors.onBackgroundVariant,
        )
    }
}
