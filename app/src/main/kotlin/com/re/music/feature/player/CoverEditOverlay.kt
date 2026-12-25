package com.re.music.feature.player

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.data.Track
import com.re.music.data.online.OnlineSearch
import com.re.music.data.online.OnlineSong
import com.re.music.data.track.dedupeCoverUrls
import com.re.music.ui.shell.rememberRemoteArt
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.FileDownloads
import top.yukonga.miuix.kmp.icon.symbol.Music2
import top.yukonga.miuix.kmp.icon.symbol.Photos
import top.yukonga.miuix.kmp.icon.symbol.Undo
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 长按封面浮层与封面切换的回调聚合，避免竖屏/宽屏两个容器各传一长串函数参数。 */
internal class CoverActionHandlers(
    val visible: Boolean,
    val hasOverride: Boolean,
    val onToggle: (Boolean) -> Unit,
    val onSave: () -> Unit,
    val onPick: () -> Unit,
    val onRestore: () -> Unit,
)

/**
 * 长按封面的编辑动作层（借鉴 Megurine `CoverActionOverlay` 思路独立实现）：
 * 黑色半透明遮罩 + 圆形按钮排按 240ms `FastOutSlowInEasing` 从 0.86 倍缩放到 1 并淡入；
 * 遮罩点击或点「完成」收起，退出动画跑完才卸载内容。
 */
@Composable
internal fun CoverActionOverlay(
    handlers: CoverActionHandlers,
    onDismiss: () -> Unit,
    visibilityFraction: () -> Float,
    modifier: Modifier = Modifier,
) {
    val visible = handlers.visible
    val transition = updateTransition(targetState = visible, label = "coverActions")
    val progress = transition.animateFloat(
        transitionSpec = { tween(240, easing = FastOutSlowInEasing) },
        label = "coverActionsProgress",
    ) { if (it) 1f else 0f }
    if (!transition.currentState && !transition.targetState) return

    val colors = MiuixTheme.colorScheme
    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayerAlpha { (0.42f * progress.value * visibilityFraction()).coerceIn(0f, 1f) }
                .background(Color.Black)
                .clickable(
                    enabled = visible,
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
        )
        Row(
            modifier = Modifier
                .align(Alignment.Center)
                .graphicsLayerAlphaAndScale {
                    val p = progress.value
                    val s = 0.86f + 0.14f * p
                    Triple(p, s, visibilityFraction())
                },
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CoverRoundActionButton(
                icon = MiuixIcons.Symbol.FileDownloads,
                description = "保存封面",
                onClick = { if (visible) onDismiss(); handlers.onSave() },
            )
            CoverRoundActionButton(
                icon = MiuixIcons.Symbol.Photos,
                description = "更换封面",
                onClick = { if (visible) onDismiss(); handlers.onPick() },
            )
            if (handlers.hasOverride) {
                CoverRoundActionButton(
                    icon = MiuixIcons.Symbol.Undo,
                    description = "还原封面",
                    onClick = { if (visible) onDismiss(); handlers.onRestore() },
                )
            }
        }
    }
}

/** 独立 draw 阶段 alpha 修饰器，避免把浮层进度读进组合期造成按钮文字每帧重组。 */
private fun Modifier.graphicsLayerAlpha(alpha: () -> Float): Modifier =
    graphicsLayer { this.alpha = alpha() }

private fun Modifier.graphicsLayerAlphaAndScale(values: () -> Triple<Float, Float, Float>): Modifier =
    graphicsLayer {
        val (p, s, vf) = values()
        alpha = (p * vf).coerceIn(0f, 1f)
        scaleX = s
        scaleY = s
    }

@Composable
private fun CoverRoundActionButton(
    icon: VariableSymbol,
    description: String,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Box(
        modifier = Modifier
            .size(56.dp)
            .clip(CircleShape)
            .background(colors.surfaceContainerHigh, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = rememberSymbolPainter(icon),
            contentDescription = description,
            modifier = Modifier.size(25.dp),
            tint = colors.onBackground,
        )
    }
}

/**
 * 更换封面贴底抽屉：本地相册选图（复制到应用私有目录、不动原音频文件）+ 在线候选封面 + 还原默认封面。
 */
@Composable
internal fun CoverPickerSheet(
    show: Boolean,
    track: Track,
    hasOverride: Boolean,
    onPickLocalUri: (android.net.Uri) -> Unit,
    onPickOnlineUrl: (String) -> Unit,
    onRestore: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onPickLocalUri(uri)
    }

    var onlineSongs by remember(track.id, show) { mutableStateOf<List<OnlineSong>>(emptyList()) }
    var loading by remember(track.id, show) { mutableStateOf(false) }

    LaunchedEffect(track.id, show) {
        if (!show) return@LaunchedEffect
        loading = true
        val found = runCatching {
            OnlineSearch.searchAll("${track.title} ${track.artist}", limitPerSource = 5)
        }.getOrDefault(emptyList()).filter { it.coverUrl.isNotBlank() }
        // 只保留去重后的 URL 顺序，对应回第一条曲目信息用于展示标题/歌手
        val orderedUrls = dedupeCoverUrls(found.map { it.coverUrl }, limit = 24)
        val byUrl = found.associateBy { it.coverUrl.trim() }
        onlineSongs = orderedUrls.mapNotNull { byUrl[it] }
        loading = false
    }

    OverlayBottomSheet(
        show = show,
        title = "更换封面",
        enableWindowDim = true,
        onDismissRequest = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(top = 4.dp, bottom = 24.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surfaceContainerHigh)
                    .clickable { galleryLauncher.launch(arrayOf("image/*")) }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Photos),
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                    tint = colors.primary,
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "从相册选择图片",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.onBackground,
                )
            }

            if (hasOverride) {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onRestore)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Undo),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = colors.primary,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "还原默认封面",
                        fontSize = 14.sp,
                        color = colors.primary,
                    )
                }
            }

            Spacer(Modifier.height(14.dp))
            Text(
                text = when {
                    loading -> "正在搜索同名封面…"
                    onlineSongs.isEmpty() -> "暂无在线候选封面，可直接从相册选择"
                    else -> "在线候选封面（点选立即应用并翻转到新封面）"
                },
                fontSize = 12.sp,
                color = colors.onBackgroundVariant,
            )
            Spacer(Modifier.height(6.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                onlineSongs.forEach { song ->
                    OnlineCoverRow(
                        song = song,
                        onClick = { onPickOnlineUrl(song.coverUrl.trim()) },
                    )
                }
            }
        }
    }
}

@Composable
private fun OnlineCoverRow(song: OnlineSong, onClick: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    val thumb = rememberRemoteArt(song.coverUrl)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(colors.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            if (thumb != null) {
                Image(
                    bitmap = thumb,
                    contentDescription = null,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Music2),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = colors.onBackgroundVariant,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = song.title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = colors.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${song.artist} - ${song.album}".trim(' ', '-'),
                fontSize = 12.sp,
                color = colors.onBackgroundVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = song.source.label,
            fontSize = 11.sp,
            color = colors.onBackgroundVariant,
        )
    }
}
