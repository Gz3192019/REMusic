package com.re.music.feature.download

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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.data.download.DownloadManager
import com.re.music.ui.design.Insets
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Back
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 下载队列页。
 *
 * 只展示内存里的任务（App 杀掉即清空），每首一条：来源、状态、进度条。
 * 下完的文件进 `Music/Remusic`，曲库会自己扫到，不需要在这里再列一遍。
 */
@Composable
fun DownloadsPage(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val jobs = DownloadManager.jobs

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
                Text("下载", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = colors.onBackground)
                Text(
                    text = "${jobs.count { it.state == DownloadManager.State.RUNNING }} 个进行中 · 存到 Music/Remusic",
                    fontSize = 11.5.sp,
                    color = colors.onBackgroundVariant,
                )
            }
            Button(onClick = { DownloadManager.clearFinished() }) {
                Text("清理已完成", fontSize = 12.5.sp)
            }
        }

        if (jobs.isEmpty()) {
            Text(
                text = "还没有下载任务。在搜索页的在线结果右侧点下载图标即可。",
                fontSize = 13.sp,
                color = colors.onBackgroundVariant,
                modifier = Modifier.padding(horizontal = Insets.page, vertical = 18.dp),
            )
            return@Column
        }

        LazyColumn(
            contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(jobs, key = { it.id }) { job ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Insets.page)
                        .padding(vertical = 6.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.surface)
                        .padding(14.dp),
                ) {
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
                                    }
                                },
                                fontSize = 11.5.sp,
                                color = colors.onBackgroundVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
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
