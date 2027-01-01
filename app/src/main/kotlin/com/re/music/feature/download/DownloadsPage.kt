package com.re.music.feature.download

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.re.music.data.download.DownloadManager
import com.re.music.ui.design.ImmersiveSubPage
import com.re.music.ui.design.LocalSubPageTopInset
import com.re.music.ui.design.SoftButton
import com.re.music.ui.design.SubPageCard
import com.re.music.ui.design.SubPageEmpty
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.ui.semantics.Role

/**
 * 下载管理页（v1.0.64 重做）。
 *
 * 任务表来自 [DownloadManager]（已持久化），页面分两个操作页签：
 * - 「正在下载」：排队/进行中可取消，失败/已取消可重试或移除；
 * - 「已下载」：列出已保存到 Music/Remusic 的曲目，可删除文件与记录。
 * 下载完成仍通过 completedCount 触发曲库重新扫描。
 */
@Composable
fun DownloadsPage(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val context = LocalContext.current
    val dirLabel = DownloadManager.dirLabel(context)
    val jobs = DownloadManager.jobs
    val activeJobs = remember(jobs) {
        jobs.filter {
            it.state == DownloadManager.State.QUEUED ||
                it.state == DownloadManager.State.RUNNING ||
                it.state == DownloadManager.State.FAILED ||
                it.state == DownloadManager.State.CANCELED
        }.sortedByDescending { it.createdAt }
    }
    val doneJobs = remember(jobs) {
        jobs.filter { it.state == DownloadManager.State.DONE }
            .sortedByDescending { it.finishedAt }
    }
    val running = jobs.count { it.state == DownloadManager.State.RUNNING }
    var tab by remember { mutableIntStateOf(0) }

    ImmersiveSubPage(
        title = "下载",
        onBack = onBack,
        modifier = modifier,
        actions = {
            if (tab == 0 && jobs.any {
                    it.state == DownloadManager.State.FAILED || it.state == DownloadManager.State.CANCELED
                }
            ) {
                SoftButton(
                    text = "清理失败记录",
                    onClick = { DownloadManager.clearInactive() },
                    small = true,
                )
            }
        },
    ) {
        val shown = if (tab == 0) activeJobs else doneJobs
        LazyColumn(
            contentPadding = PaddingValues(top = LocalSubPageTopInset.current + 6.dp, bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 16.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "tabs") {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DownloadTab(
                        text = "正在下载 ${activeJobs.size}",
                        selected = tab == 0,
                        onClick = { tab = 0 },
                        modifier = Modifier.weight(1f),
                    )
                    DownloadTab(
                        text = "已下载 ${doneJobs.size}",
                        selected = tab == 1,
                        onClick = { tab = 1 },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            if (shown.isEmpty()) {
                item(key = "empty") {
                    SubPageEmpty(
                        text = if (tab == 0) {
                            "没有正在下载或失败的任务。\n在搜索页的在线结果右侧点下载图标即可。"
                        } else {
                            "还没有下载完成的曲目。\n下载完成后会保留在这里，方便回看和删除。"
                        },
                        modifier = Modifier.padding(top = 48.dp),
                    )
                }
            }
            items(shown, key = { it.id }) { job ->
                SubPageCard(Modifier.padding(vertical = 4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = job.title,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = buildString {
                                    append(job.artist).append(" · ").append(job.source)
                                    when (job.state) {
                                        DownloadManager.State.QUEUED -> append(" · 等待中")
                                        DownloadManager.State.RUNNING ->
                                            append(" · ").append((job.progress * 100).toInt()).append("%")
                                        DownloadManager.State.DONE -> append(" · 已保存")
                                        DownloadManager.State.FAILED ->
                                            append(" · 失败：").append(job.detail)
                                        DownloadManager.State.CANCELED -> append(" · 已取消")
                                    }
                                },
                                fontSize = 11.5.sp,
                                color = colors.onBackgroundVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (job.state == DownloadManager.State.DONE && job.fileName.isNotBlank()) {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "${job.dirLabel.ifBlank { dirLabel }}/${job.fileName}",
                                    fontSize = 11.sp,
                                    color = colors.onBackgroundVariant.copy(alpha = 0.75f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        when (job.state) {
                            DownloadManager.State.QUEUED, DownloadManager.State.RUNNING -> {
                                JobAction("取消") { DownloadManager.cancel(job.id) }
                            }
                            DownloadManager.State.FAILED, DownloadManager.State.CANCELED -> {
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    JobAction("重试", accent = true) {
                                        DownloadManager.retry(context, job.id)
                                    }
                                    JobAction("移除") {
                                        DownloadManager.removeRecord(job.id)
                                    }
                                }
                            }
                            DownloadManager.State.DONE -> {
                                JobAction("删除") {
                                    DownloadManager.deleteDownloaded(context, job.id)
                                }
                            }
                        }
                    }
                    if (job.state == DownloadManager.State.RUNNING) {
                        Spacer(Modifier.height(8.dp))
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(RoundedCornerShape(50))
                                .background(colors.onBackgroundVariant.copy(alpha = 0.2f)),
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth(job.progress.coerceIn(0f, 1f))
                                    .height(3.dp)
                                    .background(colors.primary),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DownloadTab(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    Box(
        modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) colors.primary.copy(alpha = 0.14f) else colors.surfaceVariant.copy(alpha = 0.55f))
            .clickable(role = Role.Button) { onClick() }
            .padding(vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) colors.primary else colors.onBackgroundVariant,
        )
    }
}

@Composable
private fun JobAction(text: String, accent: Boolean = false, onClick: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    Text(
        text = text,
        fontSize = 11.5.sp,
        color = if (accent) colors.primary else colors.onBackgroundVariant,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .clickable(role = Role.Button) { onClick() }
            .padding(horizontal = 8.dp, vertical = 5.dp),
    )
}
