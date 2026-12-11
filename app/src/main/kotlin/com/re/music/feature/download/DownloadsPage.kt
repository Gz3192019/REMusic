package com.re.music.feature.download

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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

/**
 * 下载队列页。
 *
 * 只展示内存里的任务（App 杀掉即清空），每首一条：来源、状态、进度条。
 * 下完的文件进 `Music/Remusic`，曲库会自己扫到，不需要在这里再列一遍。
 *
 * v1.0.9 起用 [SubPageHeader] / [SubPageCard]：原来的「清理已完成」是裸 `Button`，
 * 跟页面里其它方块撞成一片；现在降级成小号淡主色胶囊，一屏里只有进度条用强调色。
 */
@Composable
fun DownloadsPage(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val jobs = DownloadManager.jobs
    val running = jobs.count { it.state == DownloadManager.State.RUNNING }

    ImmersiveSubPage(
        title = "下载",
        subtitle = if (jobs.isEmpty()) {
            "下完存到 Music/Remusic，曲库会自己扫到"
        } else {
            "$running 个进行中 · 共 ${jobs.size} 个任务"
        },
        onBack = onBack,
        modifier = modifier,
        actions = {
            if (jobs.any { it.state != DownloadManager.State.QUEUED && it.state != DownloadManager.State.RUNNING }) {
                SoftButton(
                    text = "清理已完成",
                    onClick = { DownloadManager.clearFinished() },
                    small = true,
                )
            }
        },
    ) {
        if (jobs.isEmpty()) {
            SubPageEmpty(text = "还没有下载任务。\n在搜索页的在线结果右侧点下载图标即可。")
            return@ImmersiveSubPage
        }

        LazyColumn(
            contentPadding = PaddingValues(top = LocalSubPageTopInset.current + 6.dp, bottom = 108.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(jobs, key = { it.id }) { job ->
                SubPageCard(Modifier.padding(bottom = 8.dp)) {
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
                            Text(
                                text = buildString {
                                    append(job.artist).append(" · ").append(job.source)
                                    when (job.state) {
                                        DownloadManager.State.QUEUED -> append(" · 等待中")
                                        DownloadManager.State.RUNNING ->
                                            append(" · ").append((job.progress * 100).toInt()).append("%")
                                        DownloadManager.State.DONE -> append(" · 已完成")
                                        DownloadManager.State.FAILED ->
                                            append(" · 失败：").append(job.detail)
                                        DownloadManager.State.CANCELED -> append(" · 已取消")
                                    }
                                },
                                fontSize = 11.5.sp,
                                color = colors.onBackgroundVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (job.state == DownloadManager.State.DONE) {
                            Text(
                                text = "已保存",
                                fontSize = 11.sp,
                                color = colors.primary.copy(alpha = 0.85f),
                            )
                        } else if (job.state == DownloadManager.State.QUEUED ||
                            job.state == DownloadManager.State.RUNNING
                        ) {
                            // 排队中的也要能撤：点了几个大文件才发现选错，以前只能等它下完
                            Text(
                                text = "取消",
                                fontSize = 11.sp,
                                color = colors.onBackgroundVariant,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable { DownloadManager.cancel(job.id) }
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            )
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
                                    .fillMaxWidth(job.progress)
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
