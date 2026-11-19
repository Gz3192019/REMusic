package com.re.music.feature.unlock

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.data.Track
import com.re.music.data.unlock.UnlockRepository
import com.re.music.ui.design.Insets
import com.re.music.ui.design.Radii
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Back
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 单条候选状态，直接映射到行尾的说明文字。 */
private sealed interface ItemStatus {
    data object Pending : ItemStatus
    data object Running : ItemStatus
    data class Done(val format: String) : ItemStatus
    data class Failed(val message: String) : ItemStatus
    data class NeedKey(val message: String) : ItemStatus

    val label: String
        get() = when (this) {
            Pending -> "待解锁"
            Running -> "解密中…"
            is Done -> "已解锁 · $format"
            is Failed -> "失败：$message"
            is NeedKey -> "缺密钥"
        }
}

/**
 * 解锁加密音乐（push 页）：选一个 SAF 目录 → 递归找加密文件 → 逐个解密进缓存 → 交还曲目列表。
 *
 * 解密本身在 IO 线程跑，界面只更新状态；原文件全程只读，不会改动。
 */
@Composable
fun UnlockPage(
    onBack: () -> Unit,
    onUnlocked: (List<Track>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val colors = MiuixTheme.colorScheme
    val scope = rememberCoroutineScope()

    var candidates by remember { mutableStateOf<List<UnlockRepository.Candidate>>(emptyList()) }
    var statuses by remember { mutableStateOf<Map<Uri, ItemStatus>>(emptyMap()) }
    var folderLabel by remember { mutableStateOf("") }
    var scanning by remember { mutableStateOf(false) }
    var running by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var summary by remember { mutableStateOf("") }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
        scanning = true
        summary = ""
        statuses = emptyMap()
        progress = 0f
        folderLabel = uri.lastPathSegment?.substringAfterLast(':') ?: "已选目录"
        scope.launch {
            candidates = UnlockRepository.scanTree(context, uri)
            scanning = false
        }
    }

    Column(
        modifier
            .fillMaxSize()
            .background(colors.background),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(52.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(MiuixIcons.Back, contentDescription = "返回", modifier = Modifier.size(24.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = "解锁加密音乐",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.onBackground,
                )
                Text(
                    text = "本地解密，原文件不动，产物存应用私有目录",
                    fontSize = 11.5.sp,
                    color = colors.onBackgroundVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Spacer(Modifier.height(6.dp))

        Column(
            Modifier
                .padding(horizontal = Insets.page)
                .fillMaxWidth()
                .clip(RoundedCornerShape(Radii.md))
                .background(colors.surface)
                .padding(14.dp),
        ) {
            Text(
                text = "支持网易云 .ncm、酷狗 .kgm / .kgma / .vpr、喜马拉雅 .xm，以及 QQ 音乐 .mflac / .mflac0 / .mgg / .qmc0 等。",
                fontSize = 12.5.sp,
                color = colors.onBackground,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "QQ 音乐里没有内嵌密钥的文件（STag / MusicEx）会标红：那种文件需要在客户端侧导出密钥，本机无法凭空解开。",
                fontSize = 11.5.sp,
                color = colors.onBackgroundVariant,
            )
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = {
                        runCatching {
                            picker.launch(null)
                        }
                    },
                    enabled = !running && !scanning,
                ) {
                    Text(if (folderLabel.isBlank()) "选择文件夹" else "重选文件夹", fontSize = 14.sp)
                }
                Spacer(Modifier.width(12.dp))
                if (folderLabel.isNotBlank()) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = folderLabel,
                            fontSize = 12.5.sp,
                            color = colors.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = when {
                                scanning -> "正在扫描…"
                                else -> "找到 ${candidates.size} 个加密文件"
                            },
                            fontSize = 11.5.sp,
                            color = colors.onBackgroundVariant,
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Insets.page),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = summary.ifBlank {
                    if (candidates.isEmpty() && folderLabel.isNotBlank() && !scanning) "这个目录里没有可解锁的文件" else ""
                },
                fontSize = 12.sp,
                color = colors.onBackgroundVariant,
                modifier = Modifier.weight(1f),
            )
            if (candidates.isNotEmpty() && !running) {
                Button(
                    onClick = {
                        running = true
                        summary = ""
                        val total = candidates.size
                        scope.launch {
                            val unlocked = mutableListOf<Track>()
                            var failed = 0
                            var needKey = 0
                            candidates.forEachIndexed { index, candidate ->
                                statuses = statuses + (candidate.uri to ItemStatus.Running)
                                progress = index.toFloat() / total
                                when (val outcome = UnlockRepository.unlock(context, candidate)) {
                                    is UnlockRepository.Outcome.Ok -> {
                                        unlocked.add(outcome.track)
                                        statuses = statuses + (candidate.uri to ItemStatus.Done(outcome.format))
                                    }
                                    is UnlockRepository.Outcome.Failed -> {
                                        failed++
                                        statuses = statuses + (candidate.uri to ItemStatus.Failed(outcome.message))
                                    }
                                    is UnlockRepository.Outcome.NeedKey -> {
                                        needKey++
                                        statuses = statuses + (candidate.uri to ItemStatus.NeedKey(outcome.message))
                                    }
                                }
                            }
                            progress = 1f
                            running = false
                            summary = buildString {
                                append("完成 ${unlocked.size} 首")
                                if (needKey > 0) append(" · 缺密钥 $needKey")
                                if (failed > 0) append(" · 失败 $failed")
                            }
                            if (unlocked.isNotEmpty()) onUnlocked(unlocked)
                        }
                    },
                    enabled = !scanning,
                ) {
                    Text("全部解锁", fontSize = 14.sp)
                }
            }
        }

        if (running || progress > 0f) {
            Spacer(Modifier.height(8.dp))
            Box(
                Modifier
                    .padding(horizontal = Insets.page)
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(colors.onBackgroundVariant.copy(alpha = 0.25f)),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(progress.coerceIn(0f, 1f))
                        .height(3.dp)
                        .background(colors.primary),
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        LazyColumn(
            contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(candidates, key = { it.uri.toString() }) { candidate ->
                val status = statuses[candidate.uri] ?: ItemStatus.Pending
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Insets.page)
                        .padding(vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = candidate.name,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = when (status) {
                                is ItemStatus.Pending ->
                                    "${UnlockRepository.humanSize(candidate.size)} · 待解锁"
                                else -> status.label
                            },
                            fontSize = 11.5.sp,
                            color = when (status) {
                                is ItemStatus.Failed, is ItemStatus.NeedKey -> colors.primary
                                is ItemStatus.Done -> colors.onBackgroundVariant
                                else -> colors.onBackgroundVariant
                            },
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
