package com.re.music.feature.plugin

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.data.plugin.PluginMarket
import com.re.music.data.plugin.ScriptEngine
import com.re.music.data.plugin.ScriptStore
import com.re.music.ui.design.ImmersiveSubPage
import com.re.music.ui.design.LocalSubPageTopInset
import com.re.music.ui.design.Insets
import com.re.music.ui.design.SoftButton
import com.re.music.ui.design.SubPageCard
import com.re.music.ui.design.SubPageEmpty
import kotlinx.coroutines.launch
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 脚本插件页（D3）。
 *
 * 三种安装方式：粘贴源码、市场索引（可刷新）、单个脚本 URL。
 * 市场的每一条都要过「https → sha256 → 静态扫描」三层校验，摘要摆在按钮边上，
 * 用户看完再点确认 —— 脚本是能联网的可执行代码，不能一按就装。
 *
 * v1.0.9 重排：顶栏换成 [ImmersiveSubPage]，三种安装方式从「一排同权重实心按钮」改成
 * 带选中态的胶囊（当前打开的那个才是实心），面板内容收进 [SubPageCard]，
 * 一屏里的视觉层级从「全是块」变成「卡片 + 一个主操作」。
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
    // v-1.0.56：三处输入改用 TextFieldState（value 版 Miuix TextField 已弃用）
    val codeField = rememberTextFieldState()
    val marketUrlField = rememberTextFieldState(store.marketUrl)
    var entries by remember { mutableStateOf<List<PluginMarket.Entry>>(emptyList()) }
    val singleUrlField = rememberTextFieldState()
    var pending by remember { mutableStateOf<Pending?>(null) }
    var message by remember { mutableStateOf("") }
    var pluginNotes by remember { mutableStateOf<Map<String, String>>(emptyMap()) }

    fun refresh() {
        plugins = store.list()
    }

    ImmersiveSubPage(
        title = "脚本插件",
        onBack = onBack,
        modifier = modifier,
        actions = {
            SoftButton(
                text = "恢复内置",
                onClick = {
                    store.restoreBuiltins()
                    message = "已恢复 ${ScriptStore.BUILTINS.size} 个内置源"
                    refresh()
                },
                small = true,
            )
        },
    ) {
        Spacer(Modifier.fillMaxWidth().height(LocalSubPageTopInset.current))

        // 三种安装方式：只有当前展开的那个是实心，其余退成淡主色
        LazyRow(
            contentPadding = PaddingValues(horizontal = Insets.page),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp, bottom = 4.dp),
        ) {
            item {
                SoftButton(
                    text = "粘贴源码",
                    onClick = { panel = if (panel == Panel.PASTE) Panel.NONE else Panel.PASTE },
                    filled = panel == Panel.PASTE,
                    small = true,
                )
            }
            item {
                SoftButton(
                    text = "市场",
                    onClick = {
                        panel = if (panel == Panel.MARKET) Panel.NONE else Panel.MARKET
                        if (marketUrlField.text.isBlank()) marketUrlField.setTextAndPlaceCursorAtEnd(store.marketUrl)
                    },
                    filled = panel == Panel.MARKET,
                    small = true,
                )
            }
            item {
                SoftButton(
                    text = "单个 URL",
                    onClick = { panel = if (panel == Panel.URL) Panel.NONE else Panel.URL },
                    filled = panel == Panel.URL,
                    small = true,
                )
            }
        }

        when (panel) {
            Panel.PASTE -> {
                SubPageCard(Modifier.padding(top = 6.dp)) {
                    Text(
                        text = "粘贴脚本源码",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onBackground,
                    )
                    Spacer(Modifier.height(8.dp))
                    TextField(
                        state = codeField,
                        label = "源码（头部需含 // @name）",
                        useLabelAsPlaceholder = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(150.dp),
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SoftButton(
                            text = "载入示例",
                            onClick = { codeField.setTextAndPlaceCursorAtEnd(ScriptStore.EXAMPLE) },
                            small = true,
                        )
                        SoftButton(
                            text = "导入",
                            onClick = {
                                try {
                                    val plugin = store.install(codeField.text.toString())
                                    message = "已导入「${plugin.name}」"
                                    panel = Panel.NONE
                                    codeField.setTextAndPlaceCursorAtEnd("")
                                    refresh()
                                } catch (e: Exception) {
                                    message = e.message ?: "导入失败"
                                }
                            },
                            filled = true,
                            small = true,
                        )
                    }
                }
            }

            Panel.MARKET -> {
                SubPageCard(Modifier.padding(top = 6.dp)) {
                    Text(
                        text = "市场索引",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onBackground,
                    )
                    Spacer(Modifier.height(8.dp))
                    TextField(
                        state = marketUrlField,
                        label = "https://…/index.json",
                        useLabelAsPlaceholder = true,
                        lineLimits = TextFieldLineLimits.SingleLine,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SoftButton(
                            text = "刷新索引",
                            onClick = {
                                store.marketUrl = marketUrlField.text.toString()
                                scope.launch {
                                    message = "正在拉取索引…"
                                    runCatching { PluginMarket.fetchIndex(marketUrlField.text.toString().trim()) }
                                        .onSuccess {
                                            entries = it
                                            message = "索引里 ${it.size} 个脚本"
                                        }
                                        .onFailure { message = "拉取失败：${it.message}" }
                                }
                            },
                            small = true,
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "格式：{\"scripts\":[{name,url,sha256,desc}]}",
                            fontSize = 10.5.sp,
                            color = colors.onBackgroundVariant,
                            maxLines = 2,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                if (entries.isNotEmpty()) {
                    LazyColumn(Modifier.height(240.dp)) {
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
                                            if (entry.version.isNotBlank()) {
                                                append("v").append(entry.version).append(" · ")
                                            }
                                            append(
                                                if (entry.sha256.isBlank()) "索引未给哈希"
                                                else "sha256 ${entry.sha256.take(8)}…",
                                            )
                                            if (entry.desc.isNotBlank()) append(" · ").append(entry.desc)
                                        },
                                        fontSize = 11.sp,
                                        color = colors.onBackgroundVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                SoftButton(
                                    text = "检查",
                                    onClick = {
                                        scope.launch {
                                            message = "正在校验…"
                                            runCatching { PluginMarket.downloadVerified(entry) }
                                                .onSuccess { (scriptCode, scan) ->
                                                    pending = Pending(entry, scriptCode, scan.summary)
                                                    message = ""
                                                }
                                                .onFailure { message = "校验未通过：${it.message}" }
                                        }
                                    },
                                    small = true,
                                )
                            }
                        }
                    }
                }
            }

            Panel.URL -> {
                SubPageCard(Modifier.padding(top = 6.dp)) {
                    Text(
                        text = "单个脚本直链",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onBackground,
                    )
                    Spacer(Modifier.height(8.dp))
                    TextField(
                        state = singleUrlField,
                        label = "https://…/x.js（可带 #sha256=…）",
                        useLabelAsPlaceholder = true,
                        lineLimits = TextFieldLineLimits.SingleLine,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        SoftButton(
                            text = "检查",
                            onClick = {
                                val raw = singleUrlField.text.toString().trim()
                                val hash = raw.substringAfter("#sha256=", "").lowercase()
                                val url = raw.substringBefore("#sha256=")
                                val entry = PluginMarket.Entry(
                                    url.hashCode().toString(), url, "", "", url, hash,
                                )
                                scope.launch {
                                    message = "正在校验…"
                                    runCatching { PluginMarket.downloadVerified(entry) }
                                        .onSuccess { (scriptCode, scan) ->
                                            pending = Pending(entry, scriptCode, scan.summary)
                                            message = ""
                                        }
                                        .onFailure { message = "校验未通过：${it.message}" }
                                }
                            },
                            filled = true,
                            small = true,
                        )
                    }
                }
            }

            Panel.NONE -> Unit
        }

        pending?.let { job ->
            SubPageCard(Modifier.padding(top = 6.dp)) {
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
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SoftButton(
                        text = "安装",
                        onClick = {
                            runCatching {
                                store.install(job.code, "m" + PluginMarket.sha256(job.code).take(10))
                            }.onSuccess {
                                message = "已安装「${it.name}」"
                                pending = null
                                singleUrlField.setTextAndPlaceCursorAtEnd("")
                                refresh()
                            }.onFailure { message = it.message ?: "安装失败" }
                        },
                        filled = true,
                        small = true,
                    )
                    SoftButton(text = "取消", onClick = { pending = null }, small = true)
                }
            }
        }

        if (message.isNotBlank()) {
            Text(
                text = message,
                fontSize = 12.5.sp,
                color = colors.onBackgroundVariant,
                modifier = Modifier.padding(horizontal = Insets.page, vertical = 6.dp),
            )
        }

        if (plugins.isEmpty()) {
            SubPageEmpty(text = "还没有脚本。\n内置源会在首次启动时自动落下，也可以从市场或 URL 装。")
            return@ImmersiveSubPage
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 2.dp, bottom = 28.dp),
        ) {
            items(plugins, key = { it.id }) { plugin ->
                SubPageCard(Modifier.padding(bottom = 8.dp)) {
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
                    val status = pluginNotes[plugin.id].orEmpty().ifBlank { ScriptEngine.lastError(plugin.id) }
                    if (status.isNotBlank()) {
                        Text(
                            text = status,
                            fontSize = 11.sp,
                            color = colors.onBackgroundVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        // 只有「启用」是实心的：停用态是用户需要主动点的那一下
                        SoftButton(
                            text = if (plugin.enabled) "停用" else "启用",
                            onClick = {
                                store.setEnabled(plugin.id, !plugin.enabled)
                                message = if (plugin.enabled) {
                                    "已停用「${plugin.name}」"
                                } else {
                                    "已启用「${plugin.name}」"
                                }
                                refresh()
                            },
                            filled = !plugin.enabled,
                            small = true,
                        )
                        SoftButton(
                            text = "测试",
                            onClick = {
                                pluginNotes = pluginNotes + (plugin.id to "测试中…")
                                scope.launch {
                                    val songs = runCatching { ScriptEngine.search(plugin, "晴天", 2) }
                                        .getOrDefault(emptyList())
                                    val note = if (songs.isEmpty()) {
                                        ScriptEngine.lastError(plugin.id).ifBlank { "搜索无结果" }
                                    } else {
                                        val song = songs.first()
                                        val json = JSONObject()
                                            .put("id", song.id.substringAfterLast('#'))
                                            .put("title", song.title)
                                            .put("artist", song.artist)
                                            .put("album", song.album)
                                            .put("duration", song.durationMs)
                                            .put("source", song.source.name)
                                            .toString()
                                        val url = runCatching { ScriptEngine.resolveUrl(plugin, json) }.getOrNull()
                                        if (!url.isNullOrBlank()) {
                                            "测试通过：搜到 ${songs.size} 条，直链正常"
                                        } else {
                                            ScriptEngine.lastError(plugin.id).ifBlank {
                                                "搜到 ${songs.size} 条，但取流为空"
                                            }
                                        }
                                    }
                                    pluginNotes = pluginNotes + (plugin.id to note)
                                    message = "「${plugin.name}」$note"
                                }
                            },
                            small = true,
                        )
                        SoftButton(
                            text = "删除",
                            onClick = {
                                store.remove(plugin.id)
                                pluginNotes = pluginNotes - plugin.id
                                message = "已删除「${plugin.name}」"
                                refresh()
                            },
                            small = true,
                        )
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
