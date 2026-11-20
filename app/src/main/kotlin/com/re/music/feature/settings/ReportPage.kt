package com.re.music.feature.settings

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.data.Track
import com.re.music.data.online.Source
import com.re.music.data.report.ReportChannels
import com.re.music.data.report.Scrobble
import com.re.music.data.report.ScrobbleReporter
import com.re.music.feature.eq.MiniSwitch
import com.re.music.ui.design.Insets
import com.re.music.ui.design.Radii
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Back
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 播放记录回传页（v0.15.76）。
 *
 * 这页的定位是「让你知道到底通没通」，不是「让你相信它通了」。
 * 所以五个平台各带一行可信度说明和一个诊断按钮，诊断结果原样显示服务端说了什么
 * （HTTP 码 + 返回体里那句人话），不做任何美化。
 *
 * 为什么默认关闭：这条链路是往用户自己的平台账号写数据，属于外部副作用。
 * 装了 App 就替用户往五个服务发请求是不对的，必须他自己打开。
 */
@Composable
fun ReportPage(
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    /** 待发送条数：每次调用现读队列，页面自己轮询。 */
    pendingCount: () -> Int,
    /** 最近一次结果文本；空串表示还没发过。 */
    lastResult: () -> String,
    /** 最近一次发送时间（毫秒）。 */
    lastAt: () -> Long,
    reporter: ScrobbleReporter,
    currentTrack: Track?,
    onBack: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val tertiary = colors.onBackgroundVariant.copy(alpha = 0.68f)
    val scope = rememberCoroutineScope()

    // 开关与两行统计都用本地状态驱动：`enabled` 来自 SharedPreferences，
    // 只在页面打开那一刻读一次，写进去之后不会自己触发重组（v0.15.78 修的就是这个）。
    var on by remember { mutableStateOf(enabled) }
    var pending by remember { mutableIntStateOf(pendingCount()) }
    var lastAtValue by remember { mutableLongStateOf(lastAt()) }
    var lastText by remember { mutableStateOf(lastResult()) }

    // 诊断结果按平台存，点一次只更新那一行
    var results by remember { mutableStateOf<Map<Source, String>>(emptyMap()) }
    var running by remember { mutableStateOf<Source?>(null) }

    // 队列是后台线程在发，这里每秒对齐一次，让「待发送 / 最近一次」跟着动
    LaunchedEffect(Unit) {
        while (true) {
            val p = pendingCount()
            if (p != pending) pending = p
            val at = lastAt()
            if (at != lastAtValue) {
                lastAtValue = at
                lastText = lastResult()
            }
            delay(1000)
        }
    }

    // 诊断优先用「当前正在播的那首」：真实曲目 id 才可能被平台认账
    val sample = remember(currentTrack) {
        currentTrack?.takeIf { it.onlineId.isNotBlank() && it.onlineSource.isNotBlank() }
            ?.let {
                Scrobble(
                    sourceName = it.onlineSource,
                    songId = it.onlineId,
                    title = it.title,
                    artist = it.artist,
                    album = it.album,
                    durationMs = it.durationMs,
                    playedMs = 30_000L,
                    startedAtMs = System.currentTimeMillis(),
                    completed = false,
                    extra = it.onlineExtra,
                )
            }
    }

    Column(Modifier.fillMaxSize().background(colors.background)) {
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
                    text = "播放记录回传",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.onBackground,
                )
                Text(
                    text = "把播放行为同步回各平台账号",
                    fontSize = 11.5.sp,
                    color = colors.onBackgroundVariant,
                )
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(bottom = 28.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "hint") {
                Text(
                    text = "只上报在线曲目，本地文件没有对应的平台账号。听满 30 秒（或整首过半）才记一次，"
                        + "拖动进度条跳过的部分不计入时长。",
                    fontSize = 12.sp,
                    color = tertiary,
                    modifier = Modifier.padding(horizontal = Insets.page, vertical = 6.dp),
                )
            }

            item(key = "switch") {
                ReportCard(
                    title = "同步播放记录",
                    subtitle = if (on) "已开启，播放后自动上报" else "默认关闭，开启后才会向上面的平台发请求",
                    trailing = {
                        MiniSwitch(
                            checked = on,
                            onCheckedChange = { next ->
                                on = next
                                onToggle(next)
                                // 写完立刻对齐一次，不必等下一次轮询
                                pending = pendingCount()
                                lastAtValue = lastAt()
                                lastText = lastResult()
                            },
                        )
                    },
                ) {
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("待发送", fontSize = 12.sp, color = colors.onBackgroundVariant)
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = if (pending == 0) "无" else "$pending 条",
                            fontSize = 12.sp,
                            color = if (pending > 0) colors.primary else tertiary,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("最近一次", fontSize = 12.sp, color = colors.onBackgroundVariant)
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = when {
                                lastAtValue <= 0L -> "还没发过"
                                lastText.isBlank() -> dateOf(lastAtValue)
                                else -> "${dateOf(lastAtValue)} · $lastText"
                            },
                            fontSize = 11.5.sp,
                            color = tertiary,
                        )
                    }
                }
            }

            item(key = "channels") {
                ReportCard(
                    title = "各平台通道",
                    subtitle = "点「诊断」发一条真实请求，回执原样展示",
                ) {
                    Spacer(Modifier.height(4.dp))
                    ReportChannels.all.forEach { channel ->
                        val src = channel.source
                        Column(Modifier.padding(top = 12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = src.label,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = colors.onBackground,
                                )
                                Spacer(Modifier.weight(1f))
                                val busy = running == src
                                Box(
                                    Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(colors.surfaceVariant)
                                        .clickable(enabled = !busy) {
                                            running = src
                                            scope.launch {
                                                val text = reporter.diagnose(src, sample)
                                                results = results + (src to text)
                                                running = null
                                            }
                                        }
                                        .padding(horizontal = 12.dp, vertical = 5.dp),
                                ) {
                                    Text(
                                        text = if (busy) "发送中…" else "诊断",
                                        fontSize = 11.5.sp,
                                        color = if (busy) tertiary else colors.primary,
                                    )
                                }
                            }
                            Spacer(Modifier.height(3.dp))
                            Text(text = channel.note, fontSize = 11.5.sp, color = tertiary)
                            results[src]?.let { line ->
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = line,
                                    fontSize = 11.5.sp,
                                    color = if (line.startsWith("通")) colors.primary else tertiary,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "咪咕暂不支持回传；其余平台要先登录对应账号，未登录时诊断会直接提示。",
                        fontSize = 11.sp,
                        color = tertiary,
                    )
                }
            }
        }
    }
}

private fun dateOf(ms: Long): String =
    android.text.format.DateFormat.format("MM-dd HH:mm", ms).toString()

/**
 * 卡片容器。
 *
 * 不复用 EqPage 的 `SectionCard`：同包的 `SettingsPage` 里也有一个同名 private 版本，
 * 在本文件里会优先解析到那个只有 `Section` 参数的，编译直接报「没有 title 参数」。
 */
@Composable
private fun ReportCard(
    title: String,
    subtitle: String,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val tertiary = colors.onBackgroundVariant.copy(alpha = 0.68f)
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Insets.page)
            .padding(top = 10.dp)
            .clip(RoundedCornerShape(Radii.lg))
            .background(colors.surface)
            .padding(start = 16.dp, top = 14.dp, end = 16.dp, bottom = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.onBackground,
                )
                Spacer(Modifier.height(2.dp))
                Text(text = subtitle, fontSize = 11.5.sp, color = tertiary)
            }
            if (trailing != null) trailing()
        }
        content()
    }
}
