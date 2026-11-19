package com.re.music.feature.plugin

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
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
import com.re.music.data.plugin.PluginMarket
import com.re.music.data.plugin.ScriptStore
import com.re.music.ui.design.Insets
import com.re.music.ui.design.Radii
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Back
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 脚本插件页（D3）。
 *
 * 三种安装方式：粘贴源码、市场索引（可刷新）、单个脚本 URL。
 * 市场的每一条都要过「https → sha256 → 静态扫描」三层校验，摘要摆在按钮边上，
 * 用户看完再点确认 —— 脚本是能联网的可执行代码，不能一按就装。
 */
@Composable
fun PluginsPage(
    store: ScriptStore,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val scope = rememberCoroutineScope()

    var plugins by remember { mutableStateOf(store.list()) }
    var panel by remember { mutableStateOf(Panel.NONE) }
    var code by remember { mutableStateOf("") }
    var marketUrl by remember { mutableStateOf(store.marketUrl) }
    var entries by remember { mutableStateOf<List<PluginMarket.Entry>>(emptyList()) }
    var singleUrl by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf<Pending?>(null) }
    var message by remember { mutableStateOf("") }

    fun refresh() {
        plugins = store.list()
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
                Text("脚本插件", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = colors.onBackground)
                Text(
                    "QuickJS 沙箱 · 只有 http 桥能上网",
                    fontSize = 11.5.sp,
                    color = colors.onBackgroundVariant,
                )
            }
            Button(onClick = {
                store.restoreBuiltins()
                message = "已恢复 ${ScriptStore.BUILTINS.size} 个内置源"
                refresh()
            }) {
                Text("恢复内置", fontSize = 12.5.sp)
            }
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = Insets.page),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            item {
                Button(onClick = { panel = if (panel == Panel.PASTE) Panel.NONE else Panel.PASTE }) {
                    Text("粘贴源码", fontSize = 12.5.sp)
                }
            }
            item {
                Button(onClick = {
                    panel = if (panel == Panel.MARKET) Panel.NONE else Panel.MARKET
                    if (marketUrl.isBlank()) marketUrl = store.marketUrl
                }) {
                    Text("市场", fontSize = 12.5.sp)
                }
            }
            item {
                Button(onClick = { panel = if (panel == Panel.URL) Panel.NONE else Panel.URL }) {
                    Text("单个 URL", fontSize = 12.5.sp)
                }
            }
        }

        when (panel) {
            Panel.PASTE -> {
                Column(Modifier.padding(horizontal = Insets.page, vertical = 8.dp)) {
                    TextField(
                        value = code,
                        onValueChange = { code = it },
                        label = "粘贴脚本源码（头部需含 // @name）",
                        useLabelAsPlaceholder = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(150.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { code = ScriptStore.EXAMPLE }) { Text("载入示例", fontSize = 12.5.sp) }
                        Button(onClick = {
                            try {
                                val plugin = store.install(code)
                                message = "已导入「${plugin.name}」"
                                panel = Panel.NONE
                                code = ""
                                refresh()
                            } catch (e: Exception) {
                                message = e.message ?: "导入失败"
                            }
                        }) { Text("导入", fontSize = 12.5.sp) }
                    }
                }
            }

            Panel.MARKET -> {
                Column(Modifier.padding(horizontal = Insets.page, vertical = 8.dp)) {
                    TextField(
                        value = marketUrl,
                        onValueChange = { marketUrl = it },
                        label = "市场索引地址（https://…/index.json）",
                        useLabelAsPlaceholder = true,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            store.marketUrl = marketUrl
                            scope.launch {
                                message = "正在拉取索引…"
                                runCatching { PluginMarket.fetchIndex(marketUrl.trim()) }
                                    .onSuccess {
                                        entries = it
                                        message = "索引里 ${it.size} 个脚本"
                                    }
                                    .onFailure { message = "拉取失败：${it.message}" }
                            }
                        }) { Text("刷新", fontSize = 12.5.sp) }
                        Text(
                            text = "索引格式：{\"scripts\":[{name,url,sha256,desc}]}",
                            fontSize = 11.sp,
                            color = colors.onBackgroundVariant,
                            modifier = Modifier.align(Alignment.CenterVertically),
                        )
                    }
                }
                LazyColumn(Modifier.height(220.dp)) {
                    items(entries, key = { it.id }) { entry ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = Insets.page, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = entry.name,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = colors.onBackground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = buildString {
                                        if (entry.version.isNotBlank()) append("v").append(entry.version).append(" · ")
                                        append(if (entry.sha256.isBlank()) "索引未给哈希" else "sha256 ${entry.sha256.take(8)}…")
                                        if (entry.desc.isNotBlank()) append(" · ").append(entry.desc)
                                    },
                                    fontSize = 11.sp,
                                    color = colors.onBackgroundVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Button(onClick = {
                                scope.launch {
                                    message = "正在校验…"
                                    runCatching { PluginMarket.downloadVerified(entry) }
                                        .onSuccess { (scriptCode, scan) ->
                                            pending = Pending(entry, scriptCode, scan.summary)
                                            message = ""
                                        }
                                        .onFailure { message = "校验未通过：${it.message}" }
                                }
                            }) { Text("检查", fontSize = 12.sp) }
                        }
                    }
                }
            }

            Panel.URL -> {
                Column(Modifier.padding(horizontal = Insets.page, vertical = 8.dp)) {
                    TextField(
                        value = singleUrl,
                        onValueChange = { singleUrl = it },
                        label = "脚本直链（https://…/x.js，可带 #sha256=…）",
                        useLabelAsPlaceholder = true,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = {
                        val raw = singleUrl.trim()
                        val hash = raw.substringAfter("#sha256=", "").lowercase()
                        val url = raw.substringBefore("#sha256=")
                        val entry = PluginMarket.Entry(url.hashCode().toString(), url, "", "", url, hash)
                        scope.launch {
                            message = "正在校验…"
                            runCatching { PluginMarket.downloadVerified(entry) }
                                .onSuccess { (scriptCode, scan) ->
                                    pending = Pending(entry, scriptCode, scan.summary)
                                    message = ""
                                }
                                .onFailure { message = "校验未通过：${it.message}" }
                        }
                    }) { Text("检查", fontSize = 12.5.sp) }
                }
            }

            Panel.NONE -> Unit
        }

        pending?.let { job ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Insets.page)
                    .padding(vertical = 6.dp)
                    .clip(RoundedCornerShape(Radii.md))
                    .background(colors.surface)
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "校验通过：${job.entry.name}",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onBackground,
                    )
                    Text(
                        text = job.summary,
                        fontSize = 11.5.sp,
                        color = colors.onBackgroundVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.size(8.dp))
                Button(onClick = {
                    runCatching {
                        store.install(job.code, "m" + PluginMarket.sha256(job.code).take(10))
                    }.onSuccess {
                        message = "已安装「${it.name}」"
                        pending = null
                        singleUrl = ""
                        refresh()
                    }.onFailure { message = it.message ?: "安装失败" }
                }) { Text("安装", fontSize = 12.5.sp) }
                Spacer(Modifier.size(6.dp))
                Button(onClick = { pending = null }) { Text("取消", fontSize = 12.5.sp) }
            }
        }

        if (message.isNotBlank()) {
            Text(
                text = message,
                fontSize = 12.5.sp,
                color = colors.onBackgroundVariant,
                modifier = Modifier.padding(horizontal = Insets.page, vertical = 4.dp),
            )
        }

        if (plugins.isEmpty()) {
            Text(
                text = "还没有脚本。内置源会在首次启动时自动落下；也可以从市场或 URL 装。",
                fontSize = 13.sp,
                color = colors.onBackgroundVariant,
                modifier = Modifier.padding(horizontal = Insets.page, vertical = 16.dp),
            )
            return@Column
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 28.dp),
        ) {
            items(plugins, key = { it.id }) { plugin ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Insets.page)
                        .padding(vertical = 8.dp)
                        .clip(RoundedCornerShape(Radii.md))
                        .background(colors.surface)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Text(
                        text = plugin.name,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = buildString {
                            if (plugin.builtin) append("内置 · ")
                            if (plugin.version.isNotBlank()) append("v").append(plugin.version).append(" · ")
                            append(if (plugin.enabled) "已启用" else "已停用")
                            if (plugin.desc.isNotBlank()) append(" · ").append(plugin.desc)
                        },
                        fontSize = 11.5.sp,
                        color = colors.onBackgroundVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            store.setEnabled(plugin.id, !plugin.enabled)
                            message = if (plugin.enabled) "已停用「${plugin.name}」" else "已启用「${plugin.name}」"
                            refresh()
                        }) { Text(if (plugin.enabled) "停用" else "启用", fontSize = 12.5.sp) }
                        Button(onClick = {
                            store.remove(plugin.id)
                            message = "已删除「${plugin.name}」"
                            refresh()
                        }) { Text("删除", fontSize = 12.5.sp) }
                    }
                }
            }
        }
    }
}

private enum class Panel { NONE, PASTE, MARKET, URL }

private data class Pending(
    val entry: PluginMarket.Entry,
    val code: String,
    val summary: String,
)
