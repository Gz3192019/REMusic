package com.re.music.feature.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.data.SettingsStore
import com.re.music.data.backup.BackupModel
import com.re.music.data.backup.BackupStoreBridge
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 设置与数据备份恢复弹层（v1.0.119）。
 *
 * - 导出走 SAF [ActivityResultContracts.CreateDocument]，用户自选保存位置（系统文件/网盘目录等）；
 * - 导入走 SAF [ActivityResultContracts.OpenDocument]，先纯内存解析校验并展示摘要，用户点「确认恢复」才落盘；
 * - 恢复采用合并写入，恢复完成后立即触发封面 revision、收藏缓存清理、主题重载、源优先级生效，
 *   并通过 [onAfterRestore] 通知 AppShell 刷新曲库叠加与开关状态。
 */
@Composable
fun BackupRestoreSheet(
    show: Boolean,
    onDismiss: () -> Unit,
    onAfterRestore: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val settings = remember(context) { SettingsStore(context) }

    var busy by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<Pair<String, BackupModel.Payload>?>(null) }

    LaunchedEffect(show) {
        if (show) {
            busy = false
            statusText = null
            pending = null
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null && !busy) {
            scope.launch {
                busy = true
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        val text = BackupStoreBridge.exportJson(context, settings)
                        val bytes = text.toByteArray(Charsets.UTF_8)
                        context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                            out.write(bytes)
                            out.flush()
                        } ?: error("无法打开所选位置写入")
                        bytes.size
                    }
                }
                busy = false
                statusText = result.fold(
                    onSuccess = { size -> "备份已导出（${size / 1024} KB），可保存到文件管理器或网盘。" },
                    onFailure = { "导出失败：${it.message ?: "写入异常"}" },
                )
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null && !busy) {
            scope.launch {
                busy = true
                pending = null
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                            ?: error("无法读取所选文件")
                        if (bytes.size > 80_000_000) error("备份文件过大（超过 80 MB）")
                        val text = bytes.toString(Charsets.UTF_8)
                        val payload = BackupModel.decode(text) ?: error("这不是有效的 REmusic 备份文件，或版本不兼容")
                        text to payload
                    }
                }
                busy = false
                result.fold(
                    onSuccess = { pair ->
                        pending = pair
                        statusText = null
                    },
                    onFailure = { statusText = "未做任何修改：${it.message ?: "文件读取失败"}" },
                )
            }
        }
    }

    OverlayBottomSheet(
        show = show,
        title = "备份与恢复",
        enableWindowDim = true,
        onDismissRequest = onDismiss,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(top = 2.dp, bottom = 24.dp),
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.defaultColors(
                    color = colors.surfaceContainerHigh.copy(alpha = 0.55f),
                ),
            ) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                    Text(
                        text = "包含内容",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.onBackground,
                    )
                    Text(
                        text = "应用设置与主题（含主页壁纸/开屏图文件）、本地与在线收藏、最近播放历史、歌曲名等元信息修改、自定义封面（含图片文件）、跨源源优先级顺序。",
                        fontSize = 12.sp,
                        color = colors.onBackgroundVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    Text(
                        text = "不包含：账号登录 Cookie、第三方脚本/插件文件、音频文件本体；下载目录的系统 SAF 授权绑定本机，也不随备份迁移（换机后需重选一次下载目录）。",
                        fontSize = 12.sp,
                        color = colors.onBackgroundVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = {
                        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
                        exportLauncher.launch("REmusic-backup-$stamp.json")
                    },
                    enabled = !busy,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = "导出备份", fontSize = 14.sp)
                }
                Button(
                    onClick = {
                        importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                    },
                    enabled = !busy,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = "选择备份恢复", fontSize = 14.sp)
                }
            }

            if (busy) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "正在读写数据，请稍候…",
                    fontSize = 12.sp,
                    color = colors.primary,
                )
            }

            statusText?.let { msg ->
                Spacer(Modifier.height(10.dp))
                Text(
                    text = msg,
                    fontSize = 12.sp,
                    color = colors.onBackground,
                )
            }

            val p = pending
            if (p != null) {
                val summary = remember(p.first) { BackupModel.summarize(p.second) }
                val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
                val timeText = remember(summary.exportedAt, locale) {
                    if (summary.exportedAt > 0L) {
                        SimpleDateFormat("yyyy-MM-dd HH:mm", locale).format(Date(summary.exportedAt))
                    } else {
                        "未知"
                    }
                }
                Spacer(Modifier.height(12.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.defaultColors(
                        color = colors.primary.copy(alpha = 0.10f),
                    ),
                    cornerRadius = 14.dp,
                ) {
                    Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                        Text(
                            text = "确认从该备份恢复？",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.onBackground,
                        )
                        Text(
                            text = buildString {
                                append("导出时间：$timeText\n")
                                append("设置项：${summary.prefCount} 项 · 本地收藏：${summary.localFavoriteCount} 首\n")
                                append("封面映射：${summary.coverCount} 条 · 内嵌本地图片：${summary.embeddedFileCount} 张\n")
                                append(if (summary.hasTrackOverrides) "包含歌曲元信息修改\n" else "不含歌曲元信息修改\n")
                                append("恢复方式为合并覆盖同名项：不会清除本机其它收藏或删除歌曲文件。")
                            },
                            fontSize = 12.sp,
                            color = colors.onBackgroundVariant,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            TextButton(
                                text = "取消",
                                onClick = { pending = null },
                                enabled = !busy,
                            )
                            Spacer(Modifier.width(10.dp))
                            TextButton(
                                text = "确认恢复",
                                onClick = {
                                    val payload = p.second
                                    scope.launch {
                                        busy = true
                                        val result = withContext(Dispatchers.IO) {
                                            runCatching {
                                                BackupStoreBridge.restore(context, settings, payload)
                                            }
                                        }
                                        busy = false
                                        result.fold(
                                            onSuccess = { r ->
                                                pending = null
                                                statusText = buildString {
                                                    append("恢复完成：设置 ${r.prefCount} 项、元信息 ${r.metaCount} 条、封面 ${r.coverCount} 条已生效，内嵌图片 ${r.migratedFiles} 张。")
                                                    if (r.missingWallpaperCount > 0) {
                                                        append("有 ${r.missingWallpaperCount} 张未随包携带的本地壁纸已重置为默认，可在个性化页重新选择。")
                                                    }
                                                    append("播放队列和个别临时页面如未刷新，重进页面或重启 App 即可。")
                                                }
                                                onAfterRestore()
                                            },
                                            onFailure = { err ->
                                                statusText = "恢复失败：${err.message ?: "数据处理异常"}"
                                            },
                                        )
                                    }
                                },
                                enabled = !busy,
                            )
                        }
                    }
                }
            }
        }
    }
}
