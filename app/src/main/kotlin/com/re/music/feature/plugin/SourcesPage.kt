package com.re.music.feature.plugin

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.data.online.OnlineSearch
import com.re.music.data.online.OnlineSong
import com.re.music.data.online.Source
import com.re.music.data.plugin.LxCatalog
import com.re.music.data.plugin.LxDiscovery
import com.re.music.data.plugin.LxProbe
import com.re.music.data.plugin.LxSourceStore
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

/**
 * 源中心（v0.15.7）：洛雪社区源的一键检测与安装。
 *
 * 判定分三档，界面必须如实区分：
 * - **可解析**：脚本能加载 + 用样本歌解出了 http 直链
 * - **可初始化**：脚本活着、声明了平台，但样本直链没拿到（多半是服务端要 key）
 * - **不可用**：下载失败 / 脚本报错 / 没发 inited
 */
@Composable
fun SourcesPage(
    store: LxSourceStore,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val scope = rememberCoroutineScope()

    var results by remember { mutableStateOf<Map<String, LxProbe.Result>>(emptyMap()) }
    var entries by remember { mutableStateOf(LxCatalog.entries) }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var installed by remember { mutableStateOf(store.list()) }
    var sample by remember { mutableStateOf<OnlineSong?>(null) }

    LaunchedEffect(Unit) {
        sample = runCatching { OnlineSearch.search(Source.NETEASE, "晴天", 1).firstOrNull() }.getOrNull()
    }

    fun install(candidate: com.re.music.data.plugin.LxCandidate, code: String) {
        if (code.isBlank()) {
            message = "「${candidate.name}」脚本没下载到，先点检测再装"
            return
        }
        runCatching { store.install(candidate, code) }
            .onSuccess {
                installed = store.list()
                message = "已安装「${candidate.name}」"
            }
            .onFailure { message = "安装失败：${it.message}" }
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
                Text("源中心", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = colors.onBackground)
                Text(
                    text = "洛雪源只解析直链；检测用一首网易云样本实解",
                    fontSize = 11.5.sp,
                    color = colors.onBackgroundVariant,
                )
            }
        }

        Column(Modifier.padding(horizontal = Insets.page)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    enabled = !busy,
                    onClick = {
                        scope.launch {
                            busy = true
                            message = ""
                            results = emptyMap()
                            entries.forEachIndexed { index, candidate ->
                                progress = "检测 ${index + 1}/${entries.size}：${candidate.name}"
                                val result = LxProbe.probe(candidate, sample)
                                results = results + (candidate.id to result)
                            }
                            progress = ""
                            busy = false
                        }
                    },
                ) { Text(if (busy) "检测中…" else "全部检测", fontSize = 13.sp) }

                Button(
                    enabled = !busy,
                    onClick = {
                        val passed = entries.filter { entry ->
                            val r = results[entry.id]
                            r != null && r.level != LxProbe.Level.BAD
                        }
                        if (passed.isEmpty()) {
                            message = "先点「全部检测」，没有检测通过的源"
                        } else {
                            scope.launch {
                                var ok = 0
                                passed.forEach { entry ->
                                    val r = results[entry.id] ?: return@forEach
                                    val code = r.code.ifBlank {
                                        runCatching { LxCatalog.download(entry.url) }.getOrDefault("")
                                    }
                                    if (code.isNotBlank()) {
                                        runCatching { store.install(entry, code) }.onSuccess { ok++ }
                                    }
                                }
                                installed = store.list()
                                message = "已安装 $ok 个检测通过的源"
                            }
                        }
                    },
                ) { Text("一键安装通过的", fontSize = 13.sp) }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    enabled = !busy,
                    onClick = {
                        scope.launch {
                            busy = true
                            progress = "搜索 GitHub…"
                            val more = runCatching { LxDiscovery.find() }.getOrDefault(emptyList())
                            val merged = (entries + more).distinctBy { it.id }
                            val added = merged.size - entries.size
                            entries = merged
                            progress = ""
                            busy = false
                            message = if (added > 0) "新发现 $added 个源（共 ${merged.size} 条）" else "没搜到新源（匿名接口有频率限制）"
                        }
                    },
                ) { Text("GitHub 搜源", fontSize = 13.sp) }

                Button(
                    enabled = !busy,
                    onClick = {
                        entries = LxCatalog.entries
                        results = emptyMap()
                        message = "已回到内置目录"
                    },
                ) { Text("内置目录", fontSize = 13.sp) }
            }

            if (progress.isNotBlank()) {
                Text(
                    text = progress,
                    fontSize = 12.sp,
                    color = colors.onBackgroundVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            if (message.isNotBlank()) {
                Text(
                    text = message,
                    fontSize = 12.5.sp,
                    color = colors.onBackgroundVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            Spacer(Modifier.height(10.dp))
        }

        LazyColumn(
            contentPadding = PaddingValues(bottom = 28.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item {
                Text(
                    text = "社区源（内置目录 + GitHub 搜索结果）",
                    fontSize = 12.5.sp,
                    color = colors.onBackgroundVariant,
                    modifier = Modifier.padding(horizontal = Insets.page, vertical = 6.dp),
                )
            }
            items(entries, key = { it.id }) { candidate ->
                val result = results[candidate.id]
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Insets.page)
                        .padding(vertical = 8.dp)
                        .clip(RoundedCornerShape(Radii.md))
                        .background(colors.surface)
                        .padding(12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = candidate.name,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onBackground,
                            )
                            Text(
                                text = when (result?.level) {
                                    LxProbe.Level.OK -> "可解析 · ${result.sources.joinToString("/")}"
                                    LxProbe.Level.INIT -> "可初始化 · ${result.sources.joinToString("/")}"
                                    LxProbe.Level.BAD -> "不可用"
                                    null -> "未检测"
                                },
                                fontSize = 11.5.sp,
                                color = if (result?.level == LxProbe.Level.BAD) {
                                    colors.onBackgroundVariant
                                } else {
                                    colors.primary
                                },
                            )
                        }
                        Button(
                            enabled = !busy,
                            onClick = {
                                scope.launch {
                                    busy = true
                                    progress = "检测：${candidate.name}"
                                    val r = LxProbe.probe(candidate, sample)
                                    results = results + (candidate.id to r)
                                    progress = ""
                                    busy = false
                                }
                            },
                        ) { Text("检测", fontSize = 12.sp) }
                        Spacer(Modifier.size(6.dp))
                        Button(
                            enabled = !busy,
                            onClick = { install(candidate, result?.code.orEmpty()) },
                        ) { Text("安装", fontSize = 12.sp) }
                    }
                    result?.detail?.let { detail ->
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = detail,
                            fontSize = 11.5.sp,
                            color = colors.onBackgroundVariant,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (installed.isNotEmpty()) {
                item {
                    Text(
                        text = "已安装 ${installed.size} 个（播放时作为兜底解析）",
                        fontSize = 12.5.sp,
                        color = colors.onBackgroundVariant,
                        modifier = Modifier.padding(horizontal = Insets.page, vertical = 8.dp),
                    )
                }
                items(installed, key = { "lx-${it.id}" }) { source ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { store.setEnabled(source.id, !source.enabled); installed = store.list() }
                            .padding(horizontal = Insets.page, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = source.name,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.onBackground,
                            )
                            Text(
                                text = (source.version.ifBlank { "未知版本" }) + if (source.enabled) " · 启用中" else " · 已停用",
                                fontSize = 11.5.sp,
                                color = colors.onBackgroundVariant,
                            )
                        }
                        Text(
                            text = if (source.enabled) "停用" else "启用",
                            fontSize = 12.5.sp,
                            color = colors.primary,
                        )
                    }
                }
            }
        }
    }
}
