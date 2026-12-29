package com.re.music.feature.settings

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.data.SettingsStore
import com.re.music.data.download.DownloadManager
import com.re.music.data.download.DownloadNameModel
import com.re.music.quietly
import com.re.music.ui.design.ImmersiveSubPage
import com.re.music.ui.design.LocalSubPageTopInset
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Download
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.icon.symbol.Folder
import top.yukonga.miuix.kmp.icon.symbol.Layers
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 下载与备份（v1.0.147 从设置主页面拆出）。
 *
 * 把原先散在「音乐库」分组里的下载目录、命名模板、默认目录恢复和备份恢复收进同一页，
 * 主设置页只留一个入口。
 */
@Composable
fun DownloadBackupPage(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onAfterDataRestored: () -> Unit = {},
) {
    val context = LocalContext.current
    val settings = remember(context) { SettingsStore(context) }
    var showDownloadName by remember { mutableStateOf(false) }
    var downloadNameTick by remember { mutableIntStateOf(0) }
    var showBackupRestore by remember { mutableStateOf(false) }

    var dirTick by remember { mutableIntStateOf(0) }
    val dirUri = remember(dirTick) { settings.downloadDirUri }
    val dirLabel = remember(dirTick) {
        if (settings.downloadDirUri.isNotBlank()) {
            settings.downloadDirLabel.ifBlank { "自定义目录" }
        } else {
            DownloadManager.DEFAULT_DIR_LABEL
        }
    }
    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri: Uri? ->
        if (uri != null) {
            quietly {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            val tree = androidx.documentfile.provider.DocumentFile.fromTreeUri(context, uri)
            val derived = tree?.name?.takeIf { it.isNotBlank() }
            val label = when {
                derived == null -> "自定义目录"
                else -> "自定义/$derived"
            }
            settings.downloadDirUri = uri.toString()
            settings.downloadDirLabel = label
            dirTick++
        }
    }

    if (showDownloadName) {
        DownloadNameDialog(
            initialTemplate = settings.downloadNameTemplate,
            onSave = { tpl ->
                settings.downloadNameTemplate = tpl
                downloadNameTick++
                showDownloadName = false
                Toast.makeText(context, "下载命名已保存，对之后新下载的歌曲生效", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { showDownloadName = false },
        )
    }
    BackupRestoreSheet(
        show = showBackupRestore,
        onDismiss = { showBackupRestore = false },
        onAfterRestore = onAfterDataRestored,
    )

    val sections = listOf(
        SettingsSectionData("下载", buildList {
            add(SettingsRowData(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Edit),
                title = "下载命名模板",
                subtitle = run {
                    downloadNameTick // 订阅保存后的刷新计数
                    val tpl = settings.downloadNameTemplate.trim()
                    if (tpl.isEmpty()) "默认：${DownloadNameModel.DEFAULT_TEMPLATE} · 点击自定义"
                    else "当前：$tpl · 点击修改"
                },
                expandable = true,
                onClick = { showDownloadName = true },
            ))
            add(SettingsRowData(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Download),
                title = "下载目录",
                subtitle = if (dirUri.isNotBlank()) {
                    "当前：$dirLabel · 点击更改"
                } else {
                    "当前：默认 ${DownloadManager.DEFAULT_DIR_LABEL} · 点击更改"
                },
                trailingText = "更改",
                onClick = { folderPicker.launch(null) },
            ))
            if (dirUri.isNotBlank()) {
                add(SettingsRowData(
                    icon = rememberSymbolPainter(MiuixIcons.Symbol.Folder),
                    title = "恢复默认下载目录",
                    subtitle = "改回 ${DownloadManager.DEFAULT_DIR_LABEL}",
                    showChevron = false,
                    onClick = {
                        settings.downloadDirUri = ""
                        settings.downloadDirLabel = ""
                        dirTick++
                    },
                ))
            }
        }),
        SettingsSectionData("数据", listOf(
            SettingsRowData(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Layers),
                title = "备份与恢复",
                subtitle = "导出/导入设置、收藏、封面与元信息修改（不含账号）",
                expandable = true,
                onClick = { showBackupRestore = true },
            ),
        )),
    )

    ImmersiveSubPage(
        title = "下载与备份",
        onBack = onBack,
        modifier = modifier,
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = LocalSubPageTopInset.current + 4.dp,
                bottom = 32.dp,
            ),
        ) {
            items(sections, key = { it.title }) { section ->
                SettingsGroupCard(section)
                Spacer(Modifier.height(10.dp))
            }
            item { Spacer(Modifier.height(20.dp)) }
        }
    }
}

/** 下载文件命名模板弹窗：实时示例预览、点选占位符插入、恢复默认。只改后续新下载文件名，不动已下载文件。 */
@Composable
private fun DownloadNameDialog(
    initialTemplate: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val tertiary = colors.onBackgroundVariant.copy(alpha = 0.68f)
    val fieldState = rememberTextFieldState(initialTemplate)
    val current = fieldState.text.toString()
    var visible by remember { mutableStateOf(true) }
    var pending by remember { mutableStateOf<String?>(null) }

    OverlayDialog(
        show = visible,
        title = "下载命名模板",
        summary = "只影响之后新下载的文件，已下载的歌不改名；留空保存即恢复默认。",
        onDismissRequest = { visible = false },
        onDismissFinished = {
            val v = pending
            if (v != null) onSave(v) else onDismiss()
        },
    ) {
        Column(Modifier.fillMaxWidth()) {
            TextField(
                state = fieldState,
                label = "命名模板",
                useLabelAsPlaceholder = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))

            // 示例实时预览
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surfaceVariant.copy(alpha = 0.6f))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Text("示例预览（晴天 / 周杰伦）", fontSize = 10.5.sp, color = tertiary)
                Text(
                    text = DownloadNameModel.previewFileName(current),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.height(10.dp))
            Text("点一下把占位符加到末尾：", fontSize = 11.sp, color = tertiary)
            Spacer(Modifier.height(6.dp))
            DownloadNameModel.PLACEHOLDERS.chunked(3).forEach { rowItems ->
                Row(Modifier.fillMaxWidth()) {
                    rowItems.forEachIndexed { idx, (token, label) ->
                        if (idx > 0) Spacer(Modifier.width(6.dp))
                        Box(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.surfaceVariant)
                                .clickable { fieldState.setTextAndPlaceCursorAtEnd(current + token) }
                                .padding(vertical = 7.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("$label $token", fontSize = 11.sp, color = colors.onBackground)
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
            }

            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    text = "恢复默认",
                    onClick = { fieldState.setTextAndPlaceCursorAtEnd("") },
                    minWidth = 0.dp,
                    insideMargin = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                )
                Spacer(Modifier.weight(1f))
                TextButton(
                    text = "取消",
                    onClick = { visible = false },
                    minWidth = 0.dp,
                    insideMargin = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                )
                TextButton(
                    text = "保存",
                    onClick = {
                        pending = current.trim()
                        visible = false
                    },
                    minWidth = 0.dp,
                    insideMargin = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
    }
}