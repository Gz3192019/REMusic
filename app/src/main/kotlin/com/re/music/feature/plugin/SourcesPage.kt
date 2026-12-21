package com.re.music.feature.plugin

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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
import com.re.music.ui.design.LocalSubPageBackdrop
import com.re.music.ui.design.LocalSubPageTopInset
import com.re.music.ui.design.Radii
import com.re.music.ui.design.TopBarMetrics
import com.re.music.ui.shell.FloatingNavBar
import com.re.music.ui.shell.NavItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import top.yukonga.miuix.kmp.anim.folmeSpring
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Download
import top.yukonga.miuix.kmp.icon.symbol.Layers
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.Widget
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 源中心（v1.0.19 重做）。
 *
 * 之前把两套完全不同的东西塞在同一列里，才显得乱：
 * - **内置音源**：App 自带的平台（网易 / QQ / 酷狗 / 酷我 / 咪咕 / GD 音乐台及 JOOX / TIDAL / 网易云 / 酷我 / Embeat / Apple / B站 子源），关心的是「接口还活着吗」；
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

    /**
     * 「正在检测」的条目 id —— 批量检测与单条检测共用这一份。
     *
     * v1.0.36 之前是一个全局 `busy`：点「全部检测」后整列卡片上的按钮同时变灰，
     * 真正的进度只有顶上一行小字，列表里看不出哪条在跑、哪条还没轮到，看着就是「全部不可点」。
     * 现在每张卡用自己的状态（排队 / 检测中 / 已完成）自己画，别的条目在检测不影响它自己的按钮。
     */
    var runningIds by remember { mutableStateOf(emptySet<String>()) }
    /** 本次「全部检测」里还没轮到、也没被单条插队跑掉的条目。 */
    var queuedIds by remember { mutableStateOf(emptySet<String>()) }
    var batchDone by remember { mutableIntStateOf(0) }
    var batchTotal by remember { mutableIntStateOf(0) }
    var batchJob by remember { mutableStateOf<Job?>(null) }
    var batchActive by remember { mutableStateOf(false) }
    /** 正在安装的单条（下载 + 落盘）；同一时刻只允许一条。 */
    var installingId by remember { mutableStateOf<String?>(null) }
    var installingMany by remember { mutableStateOf(false) }
    var discovering by remember { mutableStateOf(false) }
    var installed by remember { mutableStateOf(store.list()) }
    /** 已装源的实测结果：url 非空 = 能解出直链。 */
    var installedProbe by remember { mutableStateOf<Map<String, LxRuntime.Resolved>>(emptyMap()) }
    /** 已装源里正在检测的 id。 */
    var installedRunning by remember { mutableStateOf(emptySet<String>()) }
    /** v1.0.72（O-19）：网易云/QQ/酷狗/酷我/咪咕各取一首样本，按脚本声明平台匹配探测 */
    var samples by remember { mutableStateOf<List<OnlineSong>>(emptyList()) }
    var sampleError by remember { mutableStateOf("") }

    // 内置音源健康度
    var health by remember { mutableStateOf(SourceHealth.snapshot()) }
    /** 正在自测的内置源；空 = 没在跑。不再用一个全局布尔把 5 个「测试」按钮一起变灰。 */
    var healthRunning by remember { mutableStateOf(emptySet<Source>()) }
    var healthJob by remember { mutableStateOf<Job?>(null) }
    val healthBusy = healthRunning.isNotEmpty()

    // 两页共用一条状态行（进度 / 结果），避免各自再摆一遍
    var progress by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }

    // 脚本源统计卡折叠（v1.0.50）：记录列表滚动状态与统计卡实测高度，
    // 滚过卡片高度后 collapse 到 1，顶栏下沿浮出紧凑统计条（数字 + 两个次要操作）。
    val scriptListState = rememberLazyListState()
    var scriptHeaderPx by remember { mutableIntStateOf(0) }
    val scriptCollapse = remember(scriptListState, scriptHeaderPx) {
        derivedStateOf {
            if (scriptHeaderPx <= 0) {
                0f
            } else {
                val offset = if (scriptListState.firstVisibleItemIndex > 0) {
                    scriptHeaderPx
                } else {
                    scriptListState.firstVisibleItemScrollOffset
                }
                (offset.toFloat() / scriptHeaderPx).coerceIn(0f, 1f)
            }
        }
    }
    val compactVisible by remember(scriptCollapse) {
        derivedStateOf { scriptCollapse.value > 0.6f }
    }

    LaunchedEffect(Unit) {
        val probeSources = listOf(Source.NETEASE, Source.QQ, Source.KUGOU, Source.KUWO, Source.MIGU)
        val loaded = coroutineScope {
            probeSources.map { src ->
                async {
                    runCatching {
                        withTimeoutOrNull(5_000L) {
                            OnlineSearch.search(src, "晴天", 1).firstOrNull()
                        }
                    }.getOrNull()
                }
            }.awaitAll().filterNotNull()
        }
        samples = loaded
        if (loaded.isEmpty()) sampleError = "网易云/QQ/酷狗/酷我/咪咕样本曲搜索均失败"
        repoEntries = runCatching { LxCatalog.repoEntries() }.getOrDefault(emptyList())
    }

    // 切到「脚本源」时重读已装列表：安装/删除可能发生在别的页面或上一次会话
    LaunchedEffect(tab) {
        if (tab == 1) installed = store.list()
    }

    val all = remember(entries, repoEntries) { (entries + repoEntries).distinctBy { it.id } }
    // 分组只切一次：原来在 LazyColumn scope 里每个 group 都全量 filter 一遍 all，
    // 4 组 × 每次重组。这里 groupBy 的结果与 all 同生命周期。
    val groupedCandidates = remember(all) { all.groupBy { it.group } }
    val okCount = results.values.count { it.level == LxProbe.Level.OK }
    val initCount = results.values.count { it.level == LxProbe.Level.INIT }
    val badCount = results.values.count { it.level == LxProbe.Level.BAD }

    /** 「安装通过的」：统计卡与折叠条共用，避免两处各写一遍逻辑。 */
    fun installPassed() {
        val passed = all.filter { c ->
            results[c.id]?.level == LxProbe.Level.OK && installed.none { it.id == c.id }
        }
        if (passed.isEmpty()) {
            message = if (installed.isNotEmpty() && results.values.any { it.level == LxProbe.Level.OK }) {
                "可解析的都已经装过了"
            } else {
                "先在右上角点「检测」；一条「可解析」都没有时不建议装"
            }
        } else {
            scope.launch {
                installingMany = true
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
                installingMany = false
                message = "已安装 $ok 个可解析的源"
            }
        }
    }

    /** 「GitHub 搜源」：统计卡与折叠条共用。 */
    fun searchGitHub() {
        scope.launch {
            discovering = true
            progress = "搜索 GitHub（近 ${LxCatalog.ACTIVE_DAYS} 天内活跃）…"
            val more = runCatching { LxDiscovery.find() }.getOrDefault(emptyList())
            val merged = (repoEntries + more).distinctBy { it.id }
            val added = merged.size - repoEntries.size
            repoEntries = merged
            progress = ""
            discovering = false
            message = if (added > 0) {
                "新发现 $added 个源（共 ${merged.size} 条）"
            } else {
                "没搜到新源（匿名接口有频率限制，或近期活跃仓库就这几家）"
            }
        }
    }

    fun install(candidate: LxCandidate, code: String) {
        if (installingId != null || installingMany) return
        scope.launch {
            installingId = candidate.id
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
            installingId = null
        }
    }

    /**
     * 检测一条候选：本轮下载过的脚本直接复用，不重复拉。
     *
     * 批量检测跑到一半时点某条的「检测」= 插队 —— 把它从 [queuedIds] 里摘掉，
     * 批量的那个协程拿到许可后发现它不在队列里就直接跳过，不会跑两遍。
     */
    fun probeOne(candidate: LxCandidate) {
        if (runningIds.contains(candidate.id)) return
        scope.launch {
            queuedIds = queuedIds - candidate.id
            runningIds = runningIds + candidate.id
            message = ""
            progress = "检测：${candidate.name}"
            val r = probeCatching { LxProbe.probe(candidate, samples, codes[candidate.id].orEmpty()) }
            if (r != null) {
                results = results + (candidate.id to r)
                if (r.code.isNotBlank()) codes = codes + (candidate.id to r.code)
            }
            progress = ""
            runningIds = runningIds - candidate.id
            if (r != null && r.level != LxProbe.Level.OK) message = "「${candidate.name}」：${r.detail}"
        }
    }

    /**
     * 全部检测：最多 3 条并行，跑的过程中再点一次 = 停止。
     *
     * 之前是一条一条串行跑完 17 个源、每个源都要下载 + init + 解析（脚本里还是阻塞 HTTP），
     * 十几分钟都跑不完，中途还没有任何反馈。现在并起来、每完成一条就刷新那一条的状态，
     * 每张卡片自己显示「排队中 / 检测中 / 结果」，顶上是可数的进度条。
     */
    fun probeAll() {
        if (batchActive) {
            batchJob?.cancel()
            return
        }
        batchJob = scope.launch {
            batchActive = true
            message = ""
            results = emptyMap()
            val targets = all
            batchTotal = targets.size
            batchDone = 0
            queuedIds = targets.map { it.id }.toSet()
            val sem = Semaphore(3)
            try {
                coroutineScope {
                    targets.forEach { candidate ->
                        launch {
                            sem.withPermit {
                                // 已经被单条「插队」跑过 / 已被取消：直接放手
                                if (candidate.id !in queuedIds) return@withPermit
                                queuedIds = queuedIds - candidate.id
                                runningIds = runningIds + candidate.id
                                val r = probeCatching {
                                    LxProbe.probe(candidate, samples, codes[candidate.id].orEmpty())
                                }
                                if (r != null) {
                                    results = results + (candidate.id to r)
                                    if (r.code.isNotBlank()) codes = codes + (candidate.id to r.code)
                                }
                                runningIds = runningIds - candidate.id
                                batchDone += 1
                            }
                        }
                    }
                }
                val ok = results.values.count { it.level == LxProbe.Level.OK }
                val initOnly = results.values.count { it.level == LxProbe.Level.INIT }
                message = if (samples.isEmpty()) {
                    "样本曲没取到（${sampleError.ifBlank { "各平台搜索均失败" }}），只能验证脚本能否加载"
                } else {
                    "检测完成：可解析 $ok / $batchTotal，可加载但直链失败 $initOnly"
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                message = "已停止：完成 $batchDone / $batchTotal，未跑的不再检测"
                throw e
            } finally {
                queuedIds = emptySet()
                runningIds = emptySet()
                batchActive = false
                batchJob = null
            }
        }
    }

    /** 测一个已装源：直接跑它自己的解析，把脚本抛出的原因原样显示。 */
    fun probeInstalled(source: LxSource) {
        if (installedRunning.contains(source.id)) return
        val pool = samples
        if (pool.isEmpty()) {
            message = "样本曲没取到（${sampleError.ifBlank { "各平台搜索均失败" }}），暂时不能测已装源"
            return
        }
        scope.launch {
            installedRunning = installedRunning + source.id
            progress = "检测：${source.name}"
            val r = runCatching { store.probeOne(source, pool) }
                .getOrElse { LxRuntime.Resolved(null, it.message ?: "检测异常") }
            installedProbe = installedProbe + (source.id to r)
            progress = ""
            installedRunning = installedRunning - source.id
            message = if (r.url != null) "「${source.name}」能解出直链" else "「${source.name}」失败：${r.error}"
        }
    }

    fun runHealthProbe(source: Source) {
        if (healthRunning.contains(source)) return
        scope.launch {
            healthRunning = healthRunning + source
            message = "自测：${source.label}…"
            val r = probeCatching { SourceProbe.probe(source) }
            health = SourceHealth.snapshot()
            healthRunning = healthRunning - source
            message = when {
                r?.ok == true -> "「${source.label}」可播，已恢复"
                r?.inconclusive == true ->
                    "「${source.label}」样本均为 VIP/版权曲，无法判定，未改动状态"
                r == null -> "「${source.label}」自测异常，未改动状态"
                else -> "「${source.label}」不可用，已暂停 ${SourceHealth.COOLDOWN_MS / 60_000} 分钟"
            }
        }
    }

    fun runHealthProbeAll() {
        if (healthBusy) {
            healthJob?.cancel()
            return
        }
        healthJob = scope.launch {
            // 所有内置源（含 GD 音乐台及 7 个独立子源）并行两路：不把网络打满，也不串行等满所有超时
            val builtins = Source.entries.filter { it != Source.PLUGIN }
            var done = 0
            var inconclusive = 0
            val sem = Semaphore(2)
            try {
                coroutineScope {
                    builtins.forEach { source ->
                        launch {
                            sem.withPermit {
                                healthRunning = healthRunning + source
                                message = "自测内置源 ${done + 1}/${builtins.size}：${source.label}"
                                val r = probeCatching { SourceProbe.probe(source) }
                                if (r?.inconclusive == true) inconclusive += 1
                                health = SourceHealth.snapshot()
                                healthRunning = healthRunning - source
                                done += 1
                            }
                        }
                    }
                }
                val ok = SourceHealth.snapshot().count { it.testOk }
                message = if (inconclusive > 0) {
                    "自测完成：可用 $ok / ${builtins.size}（$inconclusive 个样本均为 VIP/版权曲，未判定、未改动状态）"
                } else {
                    "自测完成：可用 $ok / ${builtins.size}（不可用的已自动暂停取流）"
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                message = "已停止自测（已完成 $done / ${builtins.size}）"
                throw e
            } finally {
                healthRunning = emptySet()
                healthJob = null
            }
        }
    }

    ImmersiveSubPage(
        title = "源中心",
        onBack = onBack,
        modifier = modifier,
        actions = {
            // 右上角主操作：直接挂在沉浸顶栏上，随顶栏一起折叠（折叠后仍在这一行，
            // 不会因为列表滚动就找不到）。跑的时候变「停止」，这一颗按钮同时是进度入口。
            TopProbeAction(
                running = if (tab == 0) healthBusy else batchActive,
                label = when {
                    tab == 0 && healthBusy -> "停止"
                    tab == 0 -> "自测"
                    batchActive -> "停止"
                    else -> "检测"
                },
                onClick = { if (tab == 0) runHealthProbeAll() else probeAll() },
            )
        },
        bottomBar = {
            // 两页的切换从页内分段挪到底部悬浮导航：拇指区好够，列表也少一条固定占位。
            // 材质直接用本页采样层做真玻璃（与主页 GlassNavBar 同一套），
            // 内容从条后面滚过时会被模糊，而不是被实色胶囊硬切。
            FloatingNavBar(
                items = listOf(
                    NavItem("内置音源", MiuixIcons.Symbol.Widget),
                    NavItem("脚本源", MiuixIcons.Symbol.Layers),
                ),
                selectedIndex = tab,
                onSelect = {
                    // 两页共用一条状态行：不切回去就会带着上一页的「检测完成：可解析 3/27」
                    if (it != tab) {
                        message = ""
                        progress = ""
                    }
                    tab = it
                },
                backdrop = LocalSubPageBackdrop.current,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 12.dp),
            )
        },
    ) {
        // 悬浮导航在列表之上，最后一项要能整个露出来：54 高的条 + 底距 12 + 条上留 12 + 系统导航栏
        val navReserve = 78.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val topInset = LocalSubPageTopInset.current

        // 状态 / 进度条只做「浮层」，不再占据列表上方的布局空间。
        //
        // 之前这里是一根 Spacer(topInset) + 一个状态 Column，LazyColumn 被挤到它们下面。
        // LazyColumn 会裁在自己的边界内，顶部一旦被挤出屏幕，卡片就永远滚不到顶栏后面 ——
        // 顶栏那块采样层里只剩空白底色，糊出来是一条纯色带，看起来就是「顶栏没做透明模糊」。
        // 现在列表从屏幕顶（y=0）开始，顶部留白只走 contentPadding；浮层自己测出高度，
        // 再由 contentPadding 预留同样多，第一项不会被压住。
        val stripRunning = (tab == 0 && healthBusy) || (tab == 1 && batchActive)
        val showStrip = progress.isNotBlank() || message.isNotBlank() || stripRunning
        var stripPx by remember { mutableIntStateOf(0) }
        val density = LocalDensity.current
        val stripReserve by animateDpAsState(
            targetValue = if (showStrip) with(density) { stripPx.toDp() } else 0.dp,
            animationSpec = folmeSpring(1f, 0.3f),
            label = "stripReserve",
        )
        val listTop = topInset + stripReserve

        // 两页各自的列表都要铺满整屏（含顶栏那块），滚动时内容才能从顶栏后面经过。
        Box(Modifier.fillMaxSize()) {
            if (tab == 0) {
                // ---------------- 内置音源 ----------------
                val usable = health.count { it.testOk }
                val cooling = health.count { it.cooling }
                LazyColumn(
                    contentPadding = PaddingValues(top = listTop + 2.dp, bottom = navReserve),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item(key = "builtin-head") {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = Insets.page)
                                .clip(RoundedCornerShape(Radii.md))
                                .background(colors.surface)
                                .padding(horizontal = 14.dp, vertical = 13.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                StatBlock("可用", if (health.none { it.lastTestMs > 0 }) "—" else "$usable", colors.primary, Modifier.weight(1f))
                                StatBlock("已暂停", "$cooling", colors.onBackground, Modifier.weight(1f))
                                StatBlock("共", "${health.size}", colors.onBackground, Modifier.weight(1f))
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "用免费样本曲自测；取不到可播直链的源会自动暂停，不再拖慢搜索与兜底",
                                    fontSize = 10.5.sp,
                                    color = colors.onBackgroundVariant,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (cooling > 0) {
                                    Spacer(Modifier.width(10.dp))
                                    PillAction(
                                        text = "恢复全部",
                                        enabled = true,
                                        filled = false,
                                        small = true,
                                        onClick = {
                                            SourceHealth.resetAll()
                                            health = SourceHealth.snapshot()
                                            message = "已恢复所有内置源"
                                        },
                                    )
                                }
                            }
                            if (healthBusy) {
                                Spacer(Modifier.height(7.dp))
                                Text(
                                    text = "自测中：${healthRunning.joinToString("、") { it.label }}",
                                    fontSize = 10.5.sp,
                                    color = colors.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                    }
                    items(health, key = { "health-${it.source.name}" }) { st ->
                        BuiltinSourceCard(
                            status = st,
                            running = healthRunning.contains(st.source),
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
                LazyColumn(
                    state = scriptListState,
                    contentPadding = PaddingValues(top = listTop + 2.dp, bottom = navReserve),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item(key = "script-head") {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .onSizeChanged { scriptHeaderPx = it.height }
                                .padding(horizontal = Insets.page)
                                .clip(RoundedCornerShape(Radii.md))
                                .background(colors.surface)
                                .padding(horizontal = 14.dp, vertical = 13.dp),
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
                            // 次要操作留在卡里：主操作（检测全部）已经搬到顶栏右上角
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PillAction(
                                    text = "安装通过的",
                                    enabled = !installingMany,
                                    filled = false,
                                    small = true,
                                    modifier = Modifier.weight(1f),
                                    onClick = { installPassed() },
                                )
                                PillAction(
                                    text = if (discovering) "搜索中…" else "GitHub 搜源",
                                    enabled = !discovering,
                                    filled = false,
                                    small = true,
                                    modifier = Modifier.weight(1f),
                                    onClick = { searchGitHub() },
                                )
                            }
                            if (results.isEmpty()) {
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = "检测会把每条脚本下载下来跑一遍：能出直链=可解析，只能加载=可加载，脚本自己报错会附在卡下面",
                                    fontSize = 10.5.sp,
                                    color = colors.onBackgroundVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                    }

                    LxGroup.entries.forEach { group ->
                        val groupItems = groupedCandidates[group].orEmpty()
                        if (groupItems.isEmpty()) return@forEach
                        val groupOk = groupItems.count { results[it.id]?.level == LxProbe.Level.OK }
                        item(key = "group-${group.name}") {
                            GroupHeader(
                                title = group.label,
                                trailing = buildString {
                                    append(groupItems.size).append(" 个")
                                    when (group) {
                                        LxGroup.BUILTIN -> append(" · pdone")
                                        LxGroup.REPO -> append(" · 社区")
                                        LxGroup.DISCOVERED -> append(" · 搜索发现")
                                    }
                                    if (groupOk > 0) append(" · 可解析 ").append(groupOk)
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
                                running = runningIds.contains(candidate.id),
                                queued = queuedIds.contains(candidate.id),
                                installing = installingId == candidate.id,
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
                                running = installedRunning.contains(source.id),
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

            // 脚本源统计卡折叠：向上滑过统计卡后，顶栏正下方浮出一条紧凑统计条，
            // 四项数字 + 两个次要操作压到一行；透明度/位移都在 layer 阶段读折叠进度，不逐帧重组。
            if (tab == 1 && compactVisible) {
                val barTop = topInset - TopBarMetrics.largeTitleArea - 8.dp
                Row(
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .padding(horizontal = Insets.page)
                        .padding(top = barTop)
                        .graphicsLayer {
                            val p = ((scriptCollapse.value - 0.6f) / 0.4f).coerceIn(0f, 1f)
                            alpha = p
                            translationY = (1f - p) * -10.dp.toPx()
                        }
                        .height(38.dp)
                        .clip(RoundedCornerShape(19.dp))
                        .background(colors.surface.copy(alpha = 0.92f))
                        .border(0.5.dp, colors.onBackground.copy(alpha = 0.08f), RoundedCornerShape(19.dp))
                        .padding(start = 12.dp, end = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CompactStat("可装", "${all.size}", colors.primary)
                    Spacer(Modifier.width(9.dp))
                    CompactStat("已装", "${installed.size}", colors.onBackground)
                    Spacer(Modifier.width(9.dp))
                    CompactStat("可解析", if (results.isEmpty()) "—" else "$okCount", colors.onBackground)
                    Spacer(Modifier.width(9.dp))
                    CompactStat("未过", if (results.isEmpty()) "—" else "${initCount + badCount}", colors.onBackground)
                    Spacer(Modifier.weight(1f))
                    CompactAction(
                        icon = MiuixIcons.Symbol.Download,
                        label = "安装通过的",
                        enabled = !installingMany,
                        onClick = { installPassed() },
                    )
                    Spacer(Modifier.width(2.dp))
                    CompactAction(
                        icon = MiuixIcons.Symbol.Search,
                        label = "GitHub 搜源",
                        enabled = !discovering,
                        onClick = { searchGitHub() },
                    )
                }
            }

            // 状态 / 进度浮层：画在列表之后，压在顶栏正下方。列表已按它测出的高度预留，不遮挡第一项。
            if (showStrip) {
                Column(
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .padding(top = topInset)
                        .onSizeChanged { stripPx = it.height }
                        .padding(horizontal = Insets.page)
                        .padding(bottom = 6.dp),
                ) {
                    if (progress.isNotBlank() || message.isNotBlank()) {
                        Text(
                            text = progress.ifBlank { message },
                            fontSize = 11.5.sp,
                            color = colors.onBackgroundVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (stripRunning) {
                        Spacer(Modifier.height(7.dp))
                        if (tab == 0) {
                            ProbeBar(
                                fraction = (health.size - healthRunning.size).toFloat() / health.size.coerceAtLeast(1),
                                label = "自测中 · ${healthRunning.size} 路并行",
                            )
                        } else {
                            ProbeBar(
                                fraction = batchDone.toFloat() / batchTotal.coerceAtLeast(1),
                                label = "已完成 $batchDone / $batchTotal" +
                                    " · 检测中 ${runningIds.size} · 排队 ${queuedIds.size}",
                            )
                        }
                    }
                }
            }
        }
    }
}
