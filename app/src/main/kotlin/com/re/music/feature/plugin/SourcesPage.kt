package com.re.music.feature.plugin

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.data.online.OnlineSearch
import com.re.music.data.online.OnlineSong
import com.re.music.data.online.Source
import com.re.music.data.online.SourceHealth
import com.re.music.data.online.SourceProbe
import com.re.music.data.plugin.LxCandidate
import com.re.music.data.plugin.LxCatalog
import com.re.music.data.plugin.LxDiscovery
import com.re.music.data.plugin.LxGroup
import com.re.music.data.plugin.LxProbe
import com.re.music.data.plugin.LxRuntime
import com.re.music.data.plugin.LxSource
import com.re.music.data.plugin.LxSourceStore
import com.re.music.feature.eq.MiniSwitch
import com.re.music.ui.design.ImmersiveSubPage
import com.re.music.ui.design.Insets
import com.re.music.ui.design.LocalSubPageTopInset
import com.re.music.ui.design.Radii
import com.re.music.ui.design.SegmentedTabs
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 源中心（v1.0.19 重做）。
 *
 * 之前把两套完全不同的东西塞在同一列里，才显得乱：
 * - **内置音源**：App 自带的 5 个平台（网易 / QQ / 酷狗 / 酷我 / 咪咕），关心的是「接口还活着吗」；
 * - **脚本源**：用户从洛雪社区装的 .js 源，关心的是「能不能装、能不能解析」。
 *
 * 两者的统计口径、操作、失败原因都不是一回事，混排时概览卡的数字对不上下面的列表。
 * 现在用顶部 [SegmentedTabs] 分成两页，每页只讲一件事：
 * - 「内置音源」：可用数 + 一键自测/恢复 + 每个源一张状态卡（圆点 + 原因 + 测试/恢复）。
 * - 「脚本源」：概览卡（可装/已装/可解析/未通过）+ 检测与安装 + 分组列表 + 已安装。
 */
@Composable
fun SourcesPage(
    store: LxSourceStore,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val scope = rememberCoroutineScope()

    var tab by remember { mutableIntStateOf(0) }

    // 脚本源
    var results by remember { mutableStateOf<Map<String, LxProbe.Result>>(emptyMap()) }
    /** 本次会话里下载过的脚本正文：重复检测/安装时直接复用，不再拉一遍。 */
    var codes by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    val entries = remember { LxCatalog.entries }
    var repoEntries by remember { mutableStateOf(emptyList<LxCandidate>()) }
    /** 批量操作（全部检测 / 安装通过的）在跑；此时锁住所有按钮。 */
    var busy by remember { mutableStateOf(false) }
    /** 单条操作在跑（检测某一条 / 安装某一条 / 检测某个已装源）：只锁这一条。 */
    var busyId by remember { mutableStateOf<String?>(null) }
    var installed by remember { mutableStateOf(store.list()) }
    /** 已装源的实测结果：url 非空 = 能解出直链。 */
    var installedProbe by remember { mutableStateOf<Map<String, LxRuntime.Resolved>>(emptyMap()) }
    var sample by remember { mutableStateOf<OnlineSong?>(null) }
    var sampleError by remember { mutableStateOf("") }

    // 内置音源健康度
    var health by remember { mutableStateOf(SourceHealth.snapshot()) }
    var healthBusy by remember { mutableStateOf(false) }

    // 两页共用一条状态行（进度 / 结果），避免各自再摆一遍
    var progress by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        runCatching { OnlineSearch.search(Source.NETEASE, "晴天", 1).firstOrNull() }
            .onSuccess { sample = it }
            .onFailure { sampleError = it.message ?: "样本曲搜索失败" }
        repoEntries = runCatching { LxCatalog.repoEntries() }.getOrDefault(emptyList())
    }

    // 切到「脚本源」时重读已装列表：安装/删除可能发生在别的页面或上一次会话
    LaunchedEffect(tab) {
        if (tab == 1) installed = store.list()
    }

    val all = remember(entries, repoEntries) { (entries + repoEntries).distinctBy { it.id } }
    val okCount = results.values.count { it.level == LxProbe.Level.OK }
    val initCount = results.values.count { it.level == LxProbe.Level.INIT }
    val badCount = results.values.count { it.level == LxProbe.Level.BAD }

    fun install(candidate: LxCandidate, code: String) {
        if (busy || busyId != null) return
        scope.launch {
            busyId = candidate.id
            message = ""
            progress = "安装：${candidate.name}"
            val body = code.ifBlank {
                runCatching { LxCatalog.download(candidate.url) }.getOrDefault("")
            }
            if (body.isBlank()) {
                message = "「${candidate.name}」脚本没下载到（raw 与镜像都没拿到）"
            } else {
                codes = codes + (candidate.id to body)
                runCatching { store.install(candidate, body) }
                    .onSuccess {
                        installed = store.list()
                        message = "已安装「${candidate.name}」，播放时参与兜底解析"
                    }
                    .onFailure { message = "安装失败：${it.message}" }
            }
            progress = ""
            busyId = null
        }
    }

    /** 检测一条候选：本轮下载过的脚本直接复用，不重复拉。 */
    fun probeOne(candidate: LxCandidate) {
        if (busy || busyId != null) return
        scope.launch {
            busyId = candidate.id
            progress = "检测：${candidate.name}"
            val r = runCatching { LxProbe.probe(candidate, sample, codes[candidate.id].orEmpty()) }
                .getOrNull()
            if (r != null) {
                results = results + (candidate.id to r)
                if (r.code.isNotBlank()) codes = codes + (candidate.id to r.code)
            }
            progress = ""
            busyId = null
            if (r != null && r.level != LxProbe.Level.OK) message = "「${candidate.name}」：${r.detail}"
        }
    }

    /**
     * 全部检测：最多 3 条并行。
     *
     * 之前是一条一条串行跑完 17 个源、每个源都要下载 + init + 解析（脚本里还是阻塞 HTTP），
     * 十几分钟都跑不完，中途还没有任何反馈。现在并起来、每完成一条就刷新那一条的状态。
     */
    fun probeAll() {
        if (busy) return
        scope.launch {
            busy = true
            message = ""
            results = emptyMap()
            val total = all.size
            var done = 0
            val sem = Semaphore(3)
            val jobs = all.map { candidate ->
                launch {
                    sem.withPermit {
                        val r = runCatching {
                            LxProbe.probe(candidate, sample, codes[candidate.id].orEmpty())
                        }.getOrNull()
                        if (r != null) {
                            results = results + (candidate.id to r)
                            if (r.code.isNotBlank()) codes = codes + (candidate.id to r.code)
                        }
                        done += 1
                        progress = "检测中 $done/$total：${candidate.name}"
                    }
                }
            }
            jobs.forEach { it.join() }
            progress = ""
            busy = false
            val ok = results.values.count { it.level == LxProbe.Level.OK }
            val initOnly = results.values.count { it.level == LxProbe.Level.INIT }
            message = if (sample == null) {
                "样本曲没取到（${sampleError.ifBlank { "网易云搜索失败" }}），只能验证脚本能否加载"
            } else {
                "检测完成：可解析 $ok / $total，可加载但直链失败 $initOnly"
            }
        }
    }

    /** 测一个已装源：直接跑它自己的解析，把脚本抛出的原因原样显示。 */
    fun probeInstalled(source: LxSource) {
        if (busy || busyId != null) return
        val song = sample
        if (song == null) {
            message = "样本曲没取到（${sampleError.ifBlank { "网易云搜索失败" }}），暂时不能测已装源"
            return
        }
        scope.launch {
            busyId = source.id
            progress = "检测：${source.name}"
            val r = runCatching { store.probeOne(source, song) }
                .getOrElse { LxRuntime.Resolved(null, it.message ?: "检测异常") }
            installedProbe = installedProbe + (source.id to r)
            progress = ""
            busyId = null
            message = if (r.url != null) "「${source.name}」能解出直链" else "「${source.name}」失败：${r.error}"
        }
    }

    fun runHealthProbe(source: Source) {
        if (healthBusy) return
        scope.launch {
            healthBusy = true
            message = "自测：${source.label}…"
            SourceProbe.probe(source)
            health = SourceHealth.snapshot()
            healthBusy = false
            val st = SourceHealth.status(source)
            message = if (st.testOk) {
                "「${source.label}」可播，已恢复"
            } else {
                "「${source.label}」不可用，已暂停 ${SourceHealth.COOLDOWN_MS / 60_000} 分钟"
            }
        }
    }

    fun runHealthProbeAll() {
        if (healthBusy) return
        scope.launch {
            healthBusy = true
            val builtins = listOf(Source.KUWO, Source.KUGOU, Source.NETEASE, Source.QQ, Source.MIGU)
            var done = 0
            // 五个源串行跑 = 一路失败时前面几个都要等满超时；并行两路足够，也不至于把网络打满
            val sem = Semaphore(2)
            builtins.map { source ->
                launch {
                    sem.withPermit {
                        message = "自测内置源 ${done + 1}/${builtins.size}：${source.label}"
                        runCatching { SourceProbe.probe(source) }
                        health = SourceHealth.snapshot()
                        done += 1
                    }
                }
            }.forEach { it.join() }
            healthBusy = false
            val ok = health.count { it.testOk }
            message = "自测完成：可用 $ok / ${builtins.size}（不可用的已自动暂停取流）"
        }
    }

    ImmersiveSubPage(
        title = "源中心",
        subtitle = "内置音源自测 · 洛雪脚本源解析直链",
        onBack = onBack,
        modifier = modifier,
    ) {
        Spacer(Modifier.fillMaxWidth().height(LocalSubPageTopInset.current))

        // 顶部固定：分段 + 状态行
        Column(Modifier.fillMaxWidth().padding(horizontal = Insets.page)) {
            SegmentedTabs(
                items = listOf("内置音源", "脚本源"),
                selectedIndex = tab,
                onSelect = {
                    // 两页共用一条状态行：不切回去就会带着上一页的「检测完成：可解析 3/17」
                    if (it != tab) {
                        message = ""
                        progress = ""
                    }
                    tab = it
                },
            )
            if (progress.isNotBlank() || message.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = progress.ifBlank { message },
                    fontSize = 11.5.sp,
                    color = colors.onBackgroundVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(10.dp))
        }

        if (tab == 0) {
            // ---------------- 内置音源 ----------------
            val usable = health.count { it.testOk }
            val cooling = health.count { it.cooling }
            LazyColumn(
                contentPadding = PaddingValues(bottom = 28.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                item(key = "builtin-head") {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = Insets.page)
                            .clip(RoundedCornerShape(Radii.md))
                            .background(colors.surface)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            StatBlock("可用", if (health.none { it.lastTestMs > 0 }) "—" else "$usable", colors.primary, Modifier.weight(1f))
                            StatBlock("已暂停", if (cooling == 0) "0" else "$cooling", colors.onBackground, Modifier.weight(1f))
                            StatBlock("共", "${health.size}", colors.onBackground, Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PillAction(
                                text = if (healthBusy) "自测中…" else "测试全部",
                                enabled = !healthBusy,
                                filled = true,
                                modifier = Modifier.weight(1f),
                                onClick = { runHealthProbeAll() },
                            )
                            PillAction(
                                text = "恢复全部",
                                enabled = !healthBusy && cooling > 0,
                                filled = false,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    SourceHealth.resetAll()
                                    health = SourceHealth.snapshot()
                                    message = "已恢复所有内置源"
                                },
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "用免费样本曲自测；取不到可播直链的源会自动暂停，不再拖慢搜索与兜底",
                            fontSize = 10.5.sp,
                            color = colors.onBackgroundVariant,
                            maxLines = 2,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                }
                items(health, key = { "health-${it.source.name}" }) { st ->
                    BuiltinSourceCard(
                        status = st,
                        busy = healthBusy,
                        onProbe = { runHealthProbe(st.source) },
                        onReset = {
                            SourceHealth.reset(st.source)
                            health = SourceHealth.snapshot()
                            message = "已恢复「${st.source.label}」"
                        },
                    )
                }
            }
        } else {
            // ---------------- 脚本源 ----------------
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Insets.page)
                    .clip(RoundedCornerShape(Radii.md))
                    .background(colors.surface)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatBlock("可装", "${all.size}", colors.primary, Modifier.weight(1f))
                    StatBlock("已安装", "${installed.size}", colors.onBackground, Modifier.weight(1f))
                    StatBlock("可解析", if (results.isEmpty()) "—" else "$okCount", colors.onBackground, Modifier.weight(1f))
                    StatBlock(
                        "未通过",
                        if (results.isEmpty()) "—" else "${initCount + badCount}",
                        colors.onBackground,
                        Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillAction(
                        text = if (busy) "检测中…" else "全部检测",
                        enabled = !busy,
                        filled = true,
                        modifier = Modifier.weight(1f),
                        onClick = { probeAll() },
                    )
                    PillAction(
                        text = "安装通过的",
                        enabled = !busy,
                        filled = false,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            val passed = all.filter { c ->
                                results[c.id]?.level == LxProbe.Level.OK && installed.none { it.id == c.id }
                            }
                            if (passed.isEmpty()) {
                                message = if (installed.isNotEmpty() && results.values.any { it.level == LxProbe.Level.OK }) {
                                    "可解析的都已经装过了"
                                } else {
                                    "先点「全部检测」；一条「可解析」都没有时不建议装"
                                }
                            } else {
                                scope.launch {
                                    busy = true
                                    var ok = 0
                                    passed.forEachIndexed { index, candidate ->
                                        progress = "安装 ${index + 1}/${passed.size}：${candidate.name}"
                                        val code = codes[candidate.id].orEmpty()
                                        val body = code.ifBlank {
                                            runCatching { LxCatalog.download(candidate.url) }.getOrDefault("")
                                        }
                                        if (body.isNotBlank() && runCatching { store.install(candidate, body) }.isSuccess) ok++
                                    }
                                    installed = store.list()
                                    progress = ""
                                    busy = false
                                    message = "已安装 $ok 个可解析的源"
                                }
                            }
                        },
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillAction(
                        text = "同步社区仓库",
                        enabled = !busy,
                        filled = false,
                        small = true,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            scope.launch {
                                busy = true
                                progress = "同步 shellsec/lx-music-source…"
                                val got = runCatching { LxCatalog.repoEntries() }.getOrDefault(emptyList())
                                repoEntries = got
                                progress = ""
                                busy = false
                                message = if (got.isEmpty()) "社区仓库清单没拉到（可能被限流）" else "社区仓库：${got.size} 个源"
                            }
                        },
                    )
                    PillAction(
                        text = "GitHub 搜源",
                        enabled = !busy,
                        filled = false,
                        small = true,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            scope.launch {
                                busy = true
                                progress = "搜索 GitHub（近 ${LxCatalog.ACTIVE_DAYS} 天内活跃）…"
                                val more = runCatching { LxDiscovery.find() }.getOrDefault(emptyList())
                                val merged = (repoEntries + more).distinctBy { it.id }
                                val added = merged.size - repoEntries.size
                                repoEntries = merged
                                progress = ""
                                busy = false
                                message = if (added > 0) {
                                    "新发现 $added 个源（共 ${merged.size} 条）"
                                } else {
                                    "没搜到新源（匿名接口有频率限制，或近期活跃仓库就这几家）"
                                }
                            }
                        },
                    )
                }
            }

            LazyColumn(
                contentPadding = PaddingValues(top = 2.dp, bottom = 28.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                LxGroup.entries.forEach { group ->
                    val groupItems = all.filter { it.group == group }
                    if (groupItems.isEmpty()) return@forEach
                    item(key = "group-${group.name}") {
                        GroupHeader(
                            title = group.label,
                            trailing = when (group) {
                                LxGroup.BUILTIN -> "${groupItems.size} 个 · pdone"
                                LxGroup.REPO -> "${groupItems.size} 个 · shellsec"
                                LxGroup.DISCOVERED -> "${groupItems.size} 个 · 搜索发现"
                            },
                        )
                    }
                    items(groupItems, key = { it.id }) { candidate ->
                        val result = results[candidate.id]
                        val isInstalled = installed.any { it.id == candidate.id }
                        SourceCard(
                            candidate = candidate,
                            result = result,
                            installed = isInstalled,
                            busy = busy,
                            busyHere = busyId == candidate.id,
                            onProbe = { probeOne(candidate) },
                            onInstall = { install(candidate, codes[candidate.id].orEmpty()) },
                        )
                    }
                }

                if (installed.isNotEmpty()) {
                    item(key = "installed-header") {
                        GroupHeader(title = "已安装", trailing = "${installed.size} 个 · 播放时兜底解析")
                    }
                    items(installed, key = { "installed-${it.id}" }) { source ->
                        InstalledRow(
                            name = source.name,
                            version = source.version,
                            enabled = source.enabled,
                            probe = installedProbe[source.id],
                            busy = busy || busyId != null,
                            onToggle = { on ->
                                store.setEnabled(source.id, on)
                                installed = store.list()
                            },
                            onProbe = { probeInstalled(source) },
                            onRemove = {
                                store.remove(source.id)
                                installed = store.list()
                                installedProbe = installedProbe - source.id
                                message = "已删除「${source.name}」"
                            },
                        )
                    }
                }
            }
        }
    }
}

/** 概览卡里的一格：数字大、标题小，几个并排。 */
@Composable
private fun StatBlock(label: String, value: String, valueColor: Color, modifier: Modifier) {
    val colors = MiuixTheme.colorScheme
    Column(modifier) {
        Text(
            text = value,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            color = valueColor,
            maxLines = 1,
        )
        Text(
            text = label,
            fontSize = 10.5.sp,
            color = colors.onBackgroundVariant,
            maxLines = 1,
        )
    }
}

/** 胶囊按钮：主操作用实心主色，其余用淡主色底。 */
@Composable
private fun PillAction(
    text: String,
    enabled: Boolean,
    filled: Boolean,
    modifier: Modifier = Modifier,
    small: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val bg = when {
        !enabled -> colors.primary.copy(alpha = 0.10f)
        filled -> colors.primary
        else -> colors.primary.copy(alpha = 0.12f)
    }
    val fg = when {
        !enabled -> colors.primary.copy(alpha = 0.45f)
        filled -> Color.White
        else -> colors.primary
    }
    Box(
        modifier
            .height(if (small) 32.dp else 40.dp)
            .clip(RoundedCornerShape(if (small) 16.dp else 20.dp))
            .background(bg)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = if (small) 16.dp else 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = if (small) 12.sp else 13.sp,
            fontWeight = if (filled) FontWeight.Medium else FontWeight.Normal,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun GroupHeader(title: String, trailing: String) {
    val colors = MiuixTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Insets.page)
            .padding(top = 14.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = colors.onBackground)
        Spacer(Modifier.size(8.dp))
        Text(
            text = trailing,
            fontSize = 10.5.sp,
            color = colors.onBackgroundVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 一条脚本源：上排名字 + 状态，中排仓库与日期，下排两个操作胶囊。 */
@Composable
private fun SourceCard(
    candidate: LxCandidate,
    result: LxProbe.Result?,
    installed: Boolean,
    busy: Boolean,
    busyHere: Boolean,
    onProbe: () -> Unit,
    onInstall: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val statusText = when {
        busyHere -> "处理中…"
        result?.level == LxProbe.Level.OK ->
            "可解析" + result.sources.takeIf { it.isNotEmpty() }?.joinToString("/", prefix = " · ") { it }.orEmpty()
        result?.level == LxProbe.Level.INIT ->
            "可加载" + result.sources.takeIf { it.isNotEmpty() }?.joinToString("/", prefix = " · ") { it }.orEmpty()
        result?.level == LxProbe.Level.BAD -> "不可用"
        installed -> "已安装 · 未检测"
        else -> "未检测"
    }
    val statusColor = when {
        busyHere -> colors.primary
        result?.level == LxProbe.Level.OK -> colors.primary
        result?.level == LxProbe.Level.INIT -> colors.primary.copy(alpha = 0.75f)
        else -> colors.onBackgroundVariant
    }

    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Insets.page)
            .padding(bottom = 8.dp)
            .clip(RoundedCornerShape(Radii.md))
            .background(colors.surface)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = candidate.name,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onBackground,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (installed) {
                Badge("已装", colors.primary)
            }
        }
        Spacer(Modifier.height(3.dp))
        Text(
            text = buildString {
                append(candidate.repo)
                if (candidate.updated.isNotBlank()) append(" · ").append(candidate.updated)
                if (candidate.stars > 0) append(" · ★").append(formatStars(candidate.stars))
            },
            fontSize = 10.5.sp,
            color = colors.onBackgroundVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = statusText,
            fontSize = 11.5.sp,
            color = statusColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        result?.detail?.takeIf { it.isNotBlank() && result.level != LxProbe.Level.OK }?.let { detail ->
            Spacer(Modifier.height(2.dp))
            Text(
                text = detail,
                fontSize = 10.5.sp,
                color = colors.onBackgroundVariant.copy(alpha = 0.8f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillAction(
                text = if (busyHere) "检测中…" else "检测",
                enabled = !busy && !busyHere,
                filled = false,
                small = true,
                onClick = onProbe,
            )
            PillAction(
                text = if (installed) "重新安装" else "安装",
                enabled = !busy && !busyHere,
                filled = true,
                small = true,
                onClick = onInstall,
            )
        }
    }
}

@Composable
private fun Badge(text: String, color: Color) {
    Box(
        Modifier
            .clip(RoundedCornerShape(9.dp))
            .background(color.copy(alpha = 0.12f))
            .padding(horizontal = 7.dp, vertical = 2.dp),
    ) {
        Text(text, fontSize = 10.sp, color = color)
    }
}

@Composable
private fun InstalledRow(
    name: String,
    version: String,
    enabled: Boolean,
    probe: LxRuntime.Resolved?,
    busy: Boolean,
    onToggle: (Boolean) -> Unit,
    onProbe: () -> Unit,
    onRemove: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val statusText = when {
        probe == null -> if (enabled) "启用中 · 未检测" else "已停用"
        probe.url != null -> "可解析直链 · 启用中参与兜底"
        else -> "直链失败：${probe.error}"
    }
    val statusColor = when {
        probe?.url != null -> colors.primary
        probe != null -> colors.onBackgroundVariant
        enabled -> colors.onBackgroundVariant
        else -> colors.onBackgroundVariant.copy(alpha = 0.7f)
    }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Insets.page)
            .padding(bottom = 6.dp)
            .clip(RoundedCornerShape(Radii.md))
            .background(colors.surface)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = name,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (enabled) colors.onBackground else colors.onBackgroundVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = version.ifBlank { "未知版本" },
                    fontSize = 10.5.sp,
                    color = colors.onBackgroundVariant,
                    maxLines = 1,
                )
            }
            // 开关就是开关：原来整行可点、右侧挂一个写着「停用」的角标，
            // 看着像按钮却表示状态，点一下还整行都变——用户没法判断到底开没开
            MiniSwitch(checked = enabled, onCheckedChange = onToggle)
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = statusText,
            fontSize = 11.sp,
            color = statusColor,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillAction(
                text = "检测",
                enabled = !busy,
                filled = false,
                small = true,
                onClick = onProbe,
            )
            PillAction(
                text = "删除",
                enabled = !busy,
                filled = false,
                small = true,
                onClick = onRemove,
            )
        }
    }
}

private fun formatStars(stars: Int): String = when {
    stars >= 10_000 -> "%.1fk".format(stars / 1000.0)
    stars >= 1_000 -> "%.1fk".format(stars / 1000.0)
    else -> stars.toString()
}

/**
 * 内置源状态卡：左侧状态圆点 + 名字 + 状态/原因，右侧「测试 / 恢复」。
 *
 * 圆点用颜色一眼分档：可播=主色、已暂停=灰、不可用=灰（但状态文字写清原因），
 * 未测试=更淡。原因只在非可播时出现，避免可播卡上堆一堆没用的字。
 */
@Composable
private fun BuiltinSourceCard(
    status: SourceHealth.Status,
    busy: Boolean,
    onProbe: () -> Unit,
    onReset: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val coolMin = status.coolRemainingMs / 60_000 + 1
    val stateText = when {
        status.cooling -> "已暂停 · ${coolMin} 分钟后可重试"
        status.testOk -> "可播"
        status.lastTestMs > 0L -> "不可用"
        else -> "未测试"
    }
    val dotColor = when {
        status.cooling -> colors.onBackgroundVariant.copy(alpha = 0.45f)
        status.testOk -> colors.primary
        status.lastTestMs > 0L -> colors.onBackgroundVariant
        else -> colors.onBackgroundVariant.copy(alpha = 0.35f)
    }
    val stateColor = when {
        status.cooling -> colors.onBackgroundVariant
        status.testOk -> colors.primary
        else -> colors.onBackgroundVariant
    }
    val showReason = !status.testOk && status.lastReason.isNotBlank()

    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Insets.page)
            .padding(bottom = 6.dp)
            .clip(RoundedCornerShape(Radii.md))
            .background(colors.surface)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Spacer(Modifier.size(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = status.source.label,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = if (status.cooling) colors.onBackgroundVariant else colors.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stateText,
                fontSize = 10.5.sp,
                color = stateColor,
                maxLines = 1,
            )
            if (showReason) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = status.lastReason,
                    fontSize = 10.sp,
                    color = colors.onBackgroundVariant.copy(alpha = 0.8f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.size(8.dp))
        if (status.cooling) {
            PillAction(text = "恢复", enabled = !busy, filled = false, small = true, onClick = onReset)
        } else {
            PillAction(text = "测试", enabled = !busy, filled = false, small = true, onClick = onProbe)
        }
    }
}
