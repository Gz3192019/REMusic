package com.re.music.feature.library

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.data.Track
import com.re.music.data.track.TrackMetaModel
import com.re.music.data.online.OnlineSearch
import com.re.music.data.online.OnlineSong
import com.re.music.data.track.CoverOverrideStore
import com.re.music.data.track.TrackOverrideStore
import com.re.music.data.track.dedupeCoverUrls
import com.re.music.data.track.importCoverFromUri
import com.re.music.data.track.saveCoverToGallery
import com.re.music.ui.shell.rememberAlbumArt
import com.re.music.ui.shell.rememberRemoteArt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TextFieldColors
import top.yukonga.miuix.kmp.basic.TextFieldDefaults
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Clear
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.icon.symbol.Photos
import top.yukonga.miuix.kmp.icon.symbol.Playlist
import top.yukonga.miuix.kmp.icon.symbol.Undo
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.ui.semantics.Role
import top.yukonga.miuix.kmp.basic.SmallTitle

private enum class EditMetaPage { Main, CoverPicker }

/**
 * 对标 Halcyon `SongMetadataEditorSheet` 的元信息编辑面板。
 *
 * - 顶栏：左 X 关闭/返回，中标题，右 ✓ 主题色保存（与 Halcyon startAction/endAction 一致）；
 * - 分组（v1.0.167 解挤优化）：封面卡首行 64dp 圆角封面 + 整宽歌名/歌手信息，下方独立整宽双按钮行
 *   （weight(1f) 等宽 + 12dp 间距 + maxLines=1 强制单行，杜绝「选择封/面」折字与按钮贴死）；基础信息卡
 *   （各字段均支持「撤销 / 重做」与清空，输入框用 miuix 原生 TextField 自带标题）；
 * - 封面选择收进本面板内的子页面切换，**不叠开第二层 BottomSheet**（避免抢返回键）；
 * - 只改 App 内覆盖显示，绝不改动原音频文件标签；未真实支持的字段不放空壳。
 */
@Composable
internal fun MetadataEditPanel(
    track: Track,
    persistent: Boolean,
    /** 第二个参数为新的自定义歌词覆盖文本；null 表示歌词覆盖未被修改。 */
    onSave: (TrackMetaModel.Fields, String?) -> Unit,
    onRestore: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val fieldColors = editorFieldColors()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var page by remember(track.id) { mutableStateOf(EditMetaPage.Main) }

    val initialTitle = remember(track.id) { track.title }
    val initialArtist = remember(track.id) { track.artist }
    val initialAlbum = remember(track.id) { track.album }
    val initialAlbumArtist = remember(track.id) { track.albumArtist }
    val initialGenre = remember(track.id) { track.genre }
    val initialYear = remember(track.id) { track.year }
    val initialTrackNumber = remember(track.id) { track.trackNumber }

    val titleState = rememberTextFieldState(track.title)
    val artistState = rememberTextFieldState(track.artist)
    val albumState = rememberTextFieldState(track.album)
    val albumArtistState = rememberTextFieldState(track.albumArtist)
    val genreState = rememberTextFieldState(track.genre)
    val yearState = rememberTextFieldState(track.year)
    val trackNumberState = rememberTextFieldState(track.trackNumber)
    val initialComposer = remember(track.id) { track.composer }
    val initialLyricist = remember(track.id) { track.lyricist }
    val composerState = rememberTextFieldState(track.composer)
    val lyricistState = rememberTextFieldState(track.lyricist)
    var ratingValue by remember(track.id) { mutableIntStateOf(track.rating.coerceIn(0, 5)) }
    val initialLyricText = remember(track.id) { TrackOverrideStore.lyricFor(context, track.id) }
    val lyricState = rememberTextFieldState(initialLyricText)

    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(bottom = 20.dp),
    ) {
        // 顶栏：左 X / 标题 / 右 ✓（Halcyon 布局）
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            IconButton(
                onClick = {
                    if (page == EditMetaPage.CoverPicker) page = EditMetaPage.Main else onDismiss()
                },
                modifier = Modifier.align(Alignment.CenterStart),
            ) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Clear),
                    contentDescription = if (page == EditMetaPage.CoverPicker) "返回" else "关闭",
                    tint = colors.onBackground,
                    modifier = Modifier.size(22.dp),
                )
            }
            Text(
                text = if (page == EditMetaPage.CoverPicker) "更换封面" else "编辑歌曲信息",
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 56.dp),
            )
            if (page == EditMetaPage.Main) {
                IconButton(
                    onClick = {
                        val rawYear = yearState.text.toString()
                        val rawTrackNo = trackNumberState.text.toString()
                        if (TrackMetaModel.sanitizeYear(rawYear) == null) {
                            Toast.makeText(context, "年份需为 4 位数字（1000~2999）或留空", Toast.LENGTH_SHORT).show()
                            return@IconButton
                        }
                        if (TrackMetaModel.sanitizeTrackNumber(rawTrackNo) == null) {
                            Toast.makeText(context, "音轨号请填数字（如 3 或 3/12）或留空", Toast.LENGTH_SHORT).show()
                            return@IconButton
                        }
                        onSave(
                            TrackMetaModel.Fields(
                                title = titleState.text.toString(),
                                artist = artistState.text.toString(),
                                album = albumState.text.toString(),
                                albumArtist = albumArtistState.text.toString(),
                                genre = genreState.text.toString(),
                                year = rawYear,
                                trackNumber = rawTrackNo,
                                composer = composerState.text.toString(),
                                lyricist = lyricistState.text.toString(),
                                rating = ratingValue,
                            ),
                            lyricState.text.toString().let { if (it == initialLyricText) null else it },
                        )
                    },
                    modifier = Modifier.align(Alignment.CenterEnd),
                ) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Ok),
                        contentDescription = "保存",
                        tint = colors.primary,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }

        if (page == EditMetaPage.CoverPicker) {
            CoverPickerInlineContent(
                track = track,
                onPicked = { page = EditMetaPage.Main },
            )
        } else {
            // ① 封面分组（首行 64dp 封面 + 歌曲信息，次行整宽双按钮不折行，保持基础信息在首屏露出）
            SectionHeader(text = "封面")
            EditGroupCard {
                val overrideCover = CoverOverrideStore.overrideOf(track)
                val art = rememberAlbumArt(
                    track.albumId,
                    track.path,
                    track.coverUrl,
                    track.matchedCoverUrl,
                    overrideCover = overrideCover,
                )
                val subInfo = listOf(track.artist, track.album).filter { it.isNotBlank() }.joinToString(" · ")
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .size(64.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.surfaceVariant),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (art != null) {
                                Image(
                                    bitmap = art,
                                    contentDescription = track.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                Icon(
                                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Playlist),
                                    contentDescription = null,
                                    tint = colors.onBackgroundVariant,
                                    modifier = Modifier.size(28.dp),
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = track.title,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = subInfo.ifBlank { track.format },
                                fontSize = 12.sp,
                                color = colors.onBackgroundVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Button(
                            onClick = { page = EditMetaPage.CoverPicker },
                            modifier = Modifier.weight(1f),
                            minHeight = 44.dp,
                            colors = ButtonDefaults.buttonColorsPrimary(),
                            insideMargin = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = "选择封面",
                                fontSize = 14.sp,
                                color = colors.onPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Button(
                            onClick = {
                                scope.launch {
                                    val ok = saveCoverToGallery(context, art, track.title)
                                    Toast.makeText(
                                        context,
                                        if (ok) "已保存封面到相册" else "保存失败：暂无可用封面",
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            },
                            modifier = Modifier.weight(1f),
                            minHeight = 44.dp,
                            colors = ButtonDefaults.buttonColors(),
                            insideMargin = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = "保存封面",
                                fontSize = 14.sp,
                                color = colors.onSecondaryVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (overrideCover.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Row(
                            Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(role = Role.Button) {
                                    CoverOverrideStore.remove(context, track)
                                    Toast.makeText(context, "已还原默认封面", Toast.LENGTH_SHORT).show()
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Undo),
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(text = "还原默认封面", fontSize = 13.sp, color = colors.primary, maxLines = 1)
                        }
                    }
                }
            }

            // ② 基础信息分组（每个字段带撤销/重做与清空）
            SectionHeader(text = "基础信息")
            EditGroupCard {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    MetadataUndoField(
                        label = "歌曲名",
                        initial = initialTitle,
                        state = titleState,
                        fieldColors = fieldColors,
                    )
                    Spacer(Modifier.height(8.dp))
                    MetadataUndoField(
                        label = "歌手",
                        initial = initialArtist,
                        state = artistState,
                        fieldColors = fieldColors,
                    )
                    Spacer(Modifier.height(8.dp))
                    MetadataUndoField(
                        label = "专辑",
                        initial = initialAlbum,
                        state = albumState,
                        fieldColors = fieldColors,
                    )
                    Spacer(Modifier.height(8.dp))
                    MetadataUndoField(
                        label = "专辑艺术家",
                        initial = initialAlbumArtist,
                        state = albumArtistState,
                        fieldColors = fieldColors,
                    )
                    Spacer(Modifier.height(8.dp))
                    MetadataUndoField(
                        label = "流派",
                        initial = initialGenre,
                        state = genreState,
                        fieldColors = fieldColors,
                    )
                    Spacer(Modifier.height(8.dp))
                    MetadataUndoField(
                        label = "年份",
                        initial = initialYear,
                        state = yearState,
                        fieldColors = fieldColors,
                    )
                    Spacer(Modifier.height(8.dp))
                    MetadataUndoField(
                        label = "音轨号",
                        initial = initialTrackNumber,
                        state = trackNumberState,
                        fieldColors = fieldColors,
                    )
                }
            }

            // ②-b 创作与星级（第 8 口扩展字段，App 内覆盖层持久保存）
            SectionHeader(text = "创作与评分")
            EditGroupCard {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    MetadataUndoField(
                        label = "作曲",
                        initial = initialComposer,
                        state = composerState,
                        fieldColors = fieldColors,
                    )
                    Spacer(Modifier.height(8.dp))
                    MetadataUndoField(
                        label = "作词",
                        initial = initialLyricist,
                        state = lyricistState,
                        fieldColors = fieldColors,
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(text = "星级评分", fontSize = 13.sp, color = colors.onBackgroundVariant)
                    Row(
                        Modifier.fillMaxWidth().padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        (1..5).forEach { star ->
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .sizeIn(minWidth = 44.dp, minHeight = 48.dp)
                                    .clip(CircleShape)
                                    .clickable(role = Role.Button) { ratingValue = star },
                            ) {
                                Text(
                                    text = if (star <= ratingValue) "★" else "☆",
                                    fontSize = 26.sp,
                                    color = if (star <= ratingValue) colors.primary else colors.onBackgroundVariant,
                                )
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        TextButton(text = "清除", onClick = { ratingValue = 0 })
                    }
                }
            }

            // ②-c 自定义歌词覆盖（LRC 文本粘贴，优先于文件内嵌与在线歌词）
            SectionHeader(text = "自定义歌词覆盖")
            EditGroupCard {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(
                        text = "支持粘贴标准 LRC 时间轴歌词；留空保存则恢复使用文件或在线歌词。",
                        fontSize = 12.sp,
                        color = colors.onBackgroundVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    TextField(
                        state = lyricState,
                        label = "自定义歌词（LRC）",
                        useLabelAsPlaceholder = false,
                        colors = fieldColors,
                        lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 4, maxHeightInLines = 8),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            // ③ 恢复原标签行 + 说明
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Edit),
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(8.dp))
                Column(
                    Modifier
                        .weight(1f)
                        .clickable(role = Role.Button) { onRestore() }
                        .padding(vertical = 6.dp),
                ) {
                    Text(text = "恢复原标签", fontSize = 14.sp, color = colors.primary)
                    Text(
                        text = if (persistent) {
                            "清除全部自定义修改，还原首次编辑前的信息"
                        } else {
                            "清除本次会话内修改，还原当前在线信息"
                        },
                        fontSize = 12.sp,
                        color = colors.onBackgroundVariant,
                    )
                }
            }
            Text(
                text = if (persistent) {
                    "只改 App 内显示，不改动原音频文件；留空沿用原标签"
                } else {
                    "在线歌曲仅本次显示生效；留空沿用原信息"
                },
                fontSize = 12.sp,
                color = colors.onBackgroundVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    // 对齐下方卡片行首：卡片外边距 16.dp（CoverPicker 外层另有 16.dp）+ 卡内行首 16.dp = 相对当前父容器 32.dp
    SmallTitle(
        text = text,
        insideMargin = PaddingValues(start = 32.dp, end = 32.dp, top = 8.dp, bottom = 8.dp),
    )
}

@Composable
private fun EditGroupCard(content: @Composable () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        cornerRadius = 20.dp,
        insideMargin = PaddingValues(0.dp),
    ) {
        content()
    }
}

@Composable
private fun editorFieldColors(): TextFieldColors {
    val cardBg = MiuixTheme.colorScheme.surfaceContainer
    val fieldBg = if (cardBg.luminance() > 0.5f) {
        lerp(cardBg, Color.Black, 0.08f)
    } else {
        lerp(cardBg, Color.White, 0.1f)
    }
    return TextFieldDefaults.textFieldColors(backgroundColor = fieldBg)
}

/**
 * 对标 Halcyon `MetadataField`：使用 miuix 官方 `TextField` 自带 `label`（空值显示标题、非空上浮为浮动标题）
 * 与官方 `trailingIcon` 槽位放置「撤销/重做」和清空按钮，不再在输入框外叠盖手写按钮；
 * `fieldColors` 提供与卡片底色拉开的对比底色，保证浅色、深色与染色主题下输入框轮廓清晰可见。
 */
@Composable
private fun MetadataUndoField(
    label: String,
    initial: String,
    state: TextFieldState,
    fieldColors: TextFieldColors,
) {
    val colors = MiuixTheme.colorScheme
    val current = state.text.toString()
    var redoValue by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(state, initial) {
        snapshotFlow { state.text.toString() }
            .distinctUntilChanged()
            .collect { text ->
                if (text != initial && text != redoValue) redoValue = null
            }
    }

    val model = FieldUndoRedo(value = current, initial = initial, redoValue = redoValue)
    TextField(
        state = state,
        label = label,
        useLabelAsPlaceholder = false,
        colors = fieldColors,
        insideMargin = DpSize(14.dp, 10.dp),
        lineLimits = TextFieldLineLimits.SingleLine,
        modifier = Modifier.fillMaxWidth(),
        trailingIcon = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(end = 6.dp),
            ) {
                when {
                    model.canUndo -> TextButton(
                        text = "撤销",
                        onClick = {
                            val next = model.undo()
                            state.setTextAndPlaceCursorAtEnd(next.value)
                            redoValue = next.redoValue
                        },
                        modifier = Modifier.heightIn(min = 28.dp),
                    )
                    model.canRedo -> TextButton(
                        text = "重做",
                        onClick = {
                            val next = model.redo()
                            state.setTextAndPlaceCursorAtEnd(next.value)
                            redoValue = next.redoValue
                        },
                        modifier = Modifier.heightIn(min = 28.dp),
                    )
                }
                if (current.isNotEmpty()) {
                    IconButton(
                        onClick = { state.setTextAndPlaceCursorAtEnd("") },
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Clear),
                            contentDescription = "清空",
                            tint = colors.onBackgroundVariant,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                }
            }
        },
    )
}

/** 面板内嵌的封面选择内容（替代原先叠开的 CoverPickerSheet）。 */
@Composable
private fun CoverPickerInlineContent(
    track: Track,
    onPicked: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var onlineSongs by remember(track.id) { mutableStateOf<List<OnlineSong>>(emptyList()) }
    var loading by remember(track.id) { mutableStateOf(true) }

    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val ok = importCoverFromUri(context, uri, track)
                Toast.makeText(
                    context,
                    if (ok) "封面已更新" else "图片读取失败，请换一张试试",
                    Toast.LENGTH_SHORT,
                ).show()
                if (ok) onPicked()
            }
        }
    }

    LaunchedEffect(track.id) {
        loading = true
        val found = runCatching {
            withContext(Dispatchers.IO) {
                OnlineSearch.searchAll("${track.title} ${track.artist}", limitPerSource = 5)
            }
        }.getOrDefault(emptyList()).filter { it.coverUrl.isNotBlank() }
        val orderedUrls = dedupeCoverUrls(found.map { it.coverUrl }, limit = 24)
        val byUrl = found.associateBy { it.coverUrl.trim() }
        onlineSongs = orderedUrls.mapNotNull { byUrl[it] }
        loading = false
    }

    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(colors.surfaceVariant)
                .clickable(role = Role.Button) { pickImage.launch(arrayOf("image/*")) }
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Photos),
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(24.dp),
            )
            Spacer(Modifier.width(14.dp))
            Column {
                Text(text = "从相册选择图片", fontSize = 15.sp, color = colors.onBackground)
                Text(text = "选择一张本地图片作为这首歌曲的封面", fontSize = 12.sp, color = colors.onBackgroundVariant)
            }
        }

        SectionHeader(text = "在线候选封面")
        EditGroupCard {
            when {
                loading -> Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(12.dp))
                    Text("正在搜索匹配封面…", fontSize = 13.sp, color = colors.onBackgroundVariant)
                }
                onlineSongs.isEmpty() -> Text(
                    "没找到匹配封面，可以用上方相册图片",
                    fontSize = 13.sp,
                    color = colors.onBackgroundVariant,
                    modifier = Modifier.padding(16.dp),
                )
                else -> Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                    onlineSongs.forEach { song ->
                        InlineOnlineCoverRow(
                            song = song,
                            onClick = {
                                CoverOverrideStore.put(context, track, song.coverUrl.trim())
                                Toast.makeText(context, "封面已更新", Toast.LENGTH_SHORT).show()
                                onPicked()
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InlineOnlineCoverRow(song: OnlineSong, onClick: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    val art = rememberRemoteArt(song.coverUrl)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick, role = Role.Button)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(colors.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (art != null) {
                Image(
                    bitmap = art,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(46.dp).clip(RoundedCornerShape(10.dp)),
                )
            } else {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Playlist),
                    contentDescription = null,
                    tint = colors.onBackgroundVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = song.title.ifBlank { trackFallbackTitle(song) },
                fontSize = 14.sp,
                color = colors.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = listOf(song.artist, song.album).filter { it.isNotBlank() }.joinToString(" · "),
                fontSize = 12.sp,
                color = colors.onBackgroundVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun trackFallbackTitle(song: OnlineSong): String = song.album.ifBlank { "在线封面" }
