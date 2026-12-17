package com.re.music.data.online

import com.re.music.data.net.Http
import com.re.music.quietly
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.HttpURLConnection

/**
 * 统一取流入口（v0.15.7 → v0.15.50 重做 → v0.15.52 换序）。
 *
 * 顺序：**洛雪源 → 本平台内置解析 → 跨平台同名搜索**。
 *
 * v0.15.52 把洛雪提到最前：社区源自带服务端密钥，VIP / 付费曲的成功率明显高于官方接口，
 * 而官方接口在没会员时是注定失败的——以前把它放第 2 层，等于每次先花一次往返去撞墙。
 * 洛雪同时**参与跨平台搜索后的取流**：搜到别的平台的同名曲后先交给脚本源解，
 * 解不出才用内置解析（`LxRuntime` 只实现 `musicUrl`，没有搜索能力，这是能力边界）。
 *
 * 每一层拿到地址后都要过一道 [probe]：各平台现在普遍用「302 到 404 页」来表达
 * 「这首歌不可播」，光看接口返回非空是不够的 —— 直接把 html 地址丢给 ExoPlayer，
 * 用户看到的就是点了没反应。探测只是 `Range: bytes=0-2047` 的极小请求，
 * 正常 CDN 都在 200ms 内回 206。
 *
 * 注入点在 `AppShell`，避免数据层直接依赖 UI 持有的 store。
 */
object Resolve {

    /** 洛雪源兜底；没装源时为 null。 */
    var lxProvider: (suspend (OnlineSong) -> String?)? = null

    /** 是否装了至少一个启用的洛雪源：只在失败汇总时用来提示「去装源」，不影响取流。 */
    var lxAvailable: () -> Boolean = { false }

    /** 上一次 [url] 失败的原因（多句用「；」连接），供界面展示。 */
    @Volatile
    var lastReason: String = ""
        private set

    /** 一次解析的结果：成功时 [url] 非空，失败时 [reason] 说明为什么。 */
    data class Outcome(val url: String?, val reason: String)

    /**
     * 洛雪脚本的独立调度域。
     *
     * `async` 默认是当前协程的子任务，而 `withContext` 返回前会等全部子任务跑完 ——
     * 脚本把线程堵在 `HttpURLConnection` 里时，`cancel()` 只是「请求取消」，
     * 不打断阻塞调用，于是短窗口超时形同虚设，一次点击还是得等脚本自己超时。
     * 放到独立域里之后，超出窗口的脚本调用**不再拖住调用方**；
     * 配套的 `CallGuard` 会在 `cancel()` 时直接 disconnect，把后台那条也尽快收掉。
     */
    private val lxScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    suspend fun url(song: OnlineSong): String? {
        val outcome = attempt(song)
        lastReason = outcome.reason
        return outcome.url
    }

    /**
     * 带原因返回的解析（v0.15.56）。
     *
     * 与 [url] 的区别只有一点：**不碰全局 [lastReason]**。
     * 预取协程里几十首歌并行解析，如果都往 `lastReason` 写，界面读到的会是
     * 别的歌的原因——用户看到的就是「明明能播的歌也标红了」。
     */
    suspend fun attempt(song: OnlineSong): Outcome = withContext(Dispatchers.IO) {
        val reasons = ArrayList<String>(4)
        val lxOn = runCatching { lxAvailable() }.getOrDefault(false)
        val provider = lxProvider
        var lxAnswered = false

        // 洛雪脚本常把 HTTP 阻塞在 10s 超时里，不能让它把本平台解析一起拖住：
        // 两条路并行，先给洛雪一个短窗口抢优先，拿不到就立刻吃本平台的结果。
        val lxJob = if (provider != null && lxOn) {
            lxScope.async { runCatching { provider(song) }.getOrNull() }
        } else null
        val directJob = async { runCatching { OnlineSearch.resolve(song) }.getOrNull() }

        try {
            // 1) 洛雪源优先窗口
            val lxFast = lxJob?.let { withTimeoutOrNull(LX_PRIORITY_MS) { it.await() } }
            if (!lxFast.isNullOrBlank() && lxFast.startsWith("http", ignoreCase = true)) {
                lxAnswered = true
                pickPlayable(lxFast)?.let { directJob.cancel(); return@withContext Outcome(it, "") }
                reasons += "洛雪源：返回的地址打不开"
            } else if (lxFast != null) {
                lxAnswered = true
            } else if (provider != null && lxOn) {
                // 窗口内没回来，先不判死；本平台失败后再给它剩余时间
            } else if (lxOn) {
                reasons += "洛雪源：已启用但没有接到解析器"
            }

            // 2) 本平台自己解析（带账号 Cookie）
            val direct = directJob.await()
            pickPlayable(direct?.url)?.let { return@withContext Outcome(it, "") }
            direct?.reason?.takeIf { it.isNotBlank() }?.let(reasons::add)

            // 2b) 同平台换个版本再试。点中的那条常常是「无版权」版本，同一平台往往还有
            // 一条能播的同名曲（实测咪咕《Dawn of us》两条：69990400006 回 440000 无版权，
            // 13251401371 出整曲直链）。以前只认点中的那一条，等于自己把活路堵了。
            for (sibling in sameSourceCandidates(song)) {
                val attempt = runCatching { OnlineSearch.resolve(sibling) }.getOrNull()
                pickPlayable(attempt?.url)?.let { return@withContext Outcome(it, "") }
            }

            // 2c) 本平台也没结果：把洛雪剩下的时间等完（总上限 2s + 3s）
            if (lxJob != null && !lxAnswered) {
                val late = withTimeoutOrNull(LX_REMAINING_MS) { lxJob.await() }
                if (late != null) {
                    lxAnswered = true
                    if (!late.isNullOrBlank() && late.startsWith("http", ignoreCase = true)) {
                        pickPlayable(late)?.let { return@withContext Outcome(it, "") }
                        reasons += "洛雪源：返回的地址打不开"
                    }
                }
            }

            // 3) 跨平台找同名曲，候选同样先过洛雪
            val cross = crossSourceUrl(song)
            cross.url?.let { return@withContext Outcome(it, "") }
            // 把各平台「为什么拿不到」也摊出来：酷狗对《Dawn of us》直接回「需要付费」，
            // 这种信息对用户是有解释力的，比笼统一句「没找到」有用得多。
            cross.reasons.forEach { if (it !in reasons) reasons += it }

            if (lxOn && !lxAnswered) {
                reasons += "洛雪源：已启用，但没有返回可播地址（可能不支持这个平台，或脚本已失效）"
            }
            if (reasons.isEmpty()) {
                if (runCatching { lxAvailable() }.getOrDefault(false).not()) {
                    reasons += "洛雪源：没有启用（可去 设置 → 源中心 安装）"
                }
                reasons += "其他平台没找到同一歌手的可播版本（同名翻唱会被跳过）"
            }

            Outcome(null, reasons.distinct().joinToString("；"))
        } finally {
            lxJob?.cancel()
        }
    }

    /** 单候选取流探测的结果：把「平台业务拒绝」和「链路故障」分开。 */
    sealed interface ProbeOutcome {
        data class Playable(val url: String) : ProbeOutcome
        /** 平台明确答复这首歌不可播（VIP / 付费 / 版权 / 下架 / 需登录）：源本身是通的。 */
        data class Rejected(val reason: String) : ProbeOutcome
        /** 请求 / 解析 / 地址探测失败：这条取流链路可能有问题。 */
        data class Broken(val reason: String) : ProbeOutcome
    }

    /**
     * 只要某个源自己的解析结果（源中心自测用），同样过探测。
     *
     * 与返回 String? 的区别：业务拒绝单独标记成 [ProbeOutcome.Rejected]，
     * 自测据此知道「样本曲是 VIP / 版权曲，不能据此判源死」。
     */
    suspend fun urlFrom(song: OnlineSong): ProbeOutcome = withContext(Dispatchers.IO) {
        val attempt = runCatching { OnlineSearch.resolve(song) }.getOrElse { t ->
            return@withContext ProbeOutcome.Broken(t.message?.ifBlank { null } ?: t.javaClass.simpleName)
        }
        if (!attempt.url.isNullOrBlank()) {
            val url = pickPlayable(attempt.url)
            return@withContext if (url != null) {
                ProbeOutcome.Playable(url)
            } else {
                ProbeOutcome.Broken("返回的地址打不开（探测失败）")
            }
        }
        val reason = attempt.reason.ifBlank { "没有返回播放地址" }
        if (attempt.business) ProbeOutcome.Rejected(reason) else ProbeOutcome.Broken(reason)
    }

    // ---------------- 内部 ----------------

    /**
     * 挑一个真的要得动的地址：优先 https（更安全，也少一条限制），
     * https 探不通再退原地址。返回 null 表示这个候选作废。
     */
    private fun pickPlayable(raw: String?): String? {
        if (raw.isNullOrBlank() || !raw.startsWith("http", ignoreCase = true)) return null
        if (raw.startsWith("https://", ignoreCase = true)) return raw.takeIf(::probe)
        val https = "https://" + raw.substringAfter("://")
        if (probe(https)) return https
        return raw.takeIf(::probe)
    }

    /** 轻量探测：只读前 2KB，2xx 且不是 html / json 就认为可播。 */
    private fun probe(url: String): Boolean {
        var opened: HttpURLConnection? = null
        return try {
            val connection = Http.open(
                url = url,
                tier = Http.Tier.PROBE,
                headers = mapOf("Range" to "bytes=0-2047"),
            )
            opened = connection
            val code = connection.responseCode
            val type = connection.contentType.orEmpty().lowercase()
            quietly {
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                stream?.use { it.read(ByteArray(512)) }
            }
            code in 200..299 && !type.contains("text/html") && !type.contains("application/json")
        } catch (t: Throwable) {
            false
        } finally {
            // 探测连接不复用：半截读完的 socket 回连接池会污染后续请求
            quietly { opened?.disconnect() }
        }
    }

    /**
     * 兜底顺序：酷我、酷狗的免费面最大，QQ / 咪咕其次；脚本源不参与跨源搜索。
     * 熔断中的源在这里被剔除——跨源兜底也别再撞已经确认废掉的接口。
     */
    private fun fallbackOrder(exclude: Source): List<Source> =
        SourceHealth.usable(listOf(Source.KUWO, Source.KUGOU, Source.NETEASE, Source.QQ, Source.MIGU))
            .filter { it != exclude }

    /** 每个平台最多试几条同名候选。3 条足够覆盖「原版 / 重制 / 现场」这类多发行。 */
    private const val MAX_CANDIDATES = 3

    /**
     * 洛雪源的优先窗口与剩余窗口。
     *
     * 脚本里的 HTTP 是阻塞的（`LxRuntime.request` 默认 10s 超时），而一次点击最多会顺序试
     * 几十个启用源；真机上表现就是「点歌没反应」。本平台解析并行起步，最多等洛雪 2.5s；
     * 本平台失败后再补 5.5s，总计 8s 上限，剩下的交给跨平台兜底。
     *
     * v1.0.35：原来 2s + 3s 太紧。社区源普遍要串 2~3 次请求（查信息 → 换音质 → 取直链），
     * 2s 常常刚好卡在第二次请求上，看起来就是「洛雪源全部失败」。上限抬到 8s，
     * 与 `LxRuntime` 单次解析的上限对齐；拿不到也会被 CallGuard 立刻断开，不会拖满。
     */
    private const val LX_PRIORITY_MS = 2_500L
    private const val LX_REMAINING_MS = 5_500L

    /** 跨源兜底里「单个候选交给脚本」的上限：候选多，不能每条都等它 10s。 */
    private const val LX_CANDIDATE_MS = 3_500L

    /**
     * 并行把其他四个源都试一遍，按优先级取第一个能播的。
     *
     * 串行等待的话，一首 VIP 曲要 4 个搜索 + 4 次探测才能报失败，用户得干等七八秒；
     * 并行发起后总耗时约等于最慢的那一路。
     *
     * v0.15.52：每个候选先交给洛雪源解（洛雪对别的平台的 VIP 曲也常有解），
     * 解不出再走内置解析——这就是「洛雪参与搜索」落地的地方。
     */
    private suspend fun crossSourceUrl(song: OnlineSong): Cross = coroutineScope {
        val lx = lxProvider
        val notes = java.util.Collections.synchronizedList(ArrayList<String>())

        // 两轮：先只认「歌名完全一致」，全平台都试过之后才放宽到「互相包含」。
        // 原因：放宽匹配很容易命中别的版本——实测酷狗把《Dawn of us》的「网友改编」
        // 当成命中，而咪咕有原版能播，一轮到底就会为了"能播"播出改编版。
        for (loose in listOf(false, true)) {
            val jobs = fallbackOrder(song.source).map { source ->
                async {
                    // 第一轮每个平台最多 3 条同名；第二轮只留 1 条，别把网络打满
                    val limit = if (loose) 1 else MAX_CANDIDATES
                    for (hit in searchCandidates(song, source, loose, limit)) {
                        resolveCandidate(hit, lx, notes)?.let { return@async it }
                    }
                    null
                }
            }
            var found: String? = null
            for (job in jobs) {
                val url = runCatching { job.await() }.getOrNull()
                if (url != null) {
                    found = url
                    break
                }
            }
            jobs.forEach { it.cancel() }
            if (found != null) return@coroutineScope Cross(found, notes.toList())
        }
        Cross(null, notes.toList())
    }

    /** 单条候选：先交给洛雪源解，解不出再走内置解析。两条路都失败时把原因记进 [notes]。 */
    private suspend fun resolveCandidate(
        hit: OnlineSong,
        lx: (suspend (OnlineSong) -> String?)?,
        notes: MutableList<String>,
    ): String? {
        if (lx != null) {
            // 跨源兜底最多试十几个候选，每一条都等脚本走完自己的 10s 超时就是几分钟。
            // 单条给 2s；超时的这一条照样 cancel 掉（call guard 会断开它正在等的连接）。
            val job = lxScope.async { runCatching { lx(hit) }.getOrNull() }
            val quick = try {
                withTimeoutOrNull(LX_CANDIDATE_MS) { job.await() }
            } finally {
                job.cancel()
            }
            quick?.let { pickPlayable(it) }?.let { return it }
        }
        val attempt = runCatching { OnlineSearch.resolve(hit) }.getOrNull()
        pickPlayable(attempt?.url)?.let { return it }
        attempt?.reason?.takeIf { it.isNotBlank() }?.let(notes::add)
        return null
    }

    /** 同平台的其它版本（排除点中那条本身）：先找完全同名，没有才放宽到包含匹配。 */
    private suspend fun sameSourceCandidates(song: OnlineSong): List<OnlineSong> {
        val exact = searchCandidates(song, song.source).filter { it.id != song.id }
        if (exact.isNotEmpty()) return exact
        return searchCandidates(song, song.source, loose = true, limit = 1).filter { it.id != song.id }
    }

    /** 跨源结果：拿到了地址就返回 [url]，拿不到时 [reasons] 里是各平台的解释。 */
    private data class Cross(val url: String?, val reasons: List<String>)

    /**
     * 按「歌名 + 歌手」在某个平台找同名曲，返回**所有**匹配的候选（最多 [limit] 条）。
     *
     * v0.15.56：以前每种平台只取第一条，而各平台同一首歌常有多条发行版本，
     * 其中一条无版权、另一条可播。实测《Dawn of us》在咪咕就是这情况——
     * 只试第一条会得出「这首歌播不了」的错误结论。
     *
     * [loose] = false 时只认归一化后完全一致；true 时允许「互相包含且长度差不超过 4 个字」，
     * 用来兜住「原版下架、只剩重制/现场版」的情况。调用方必须先用严格轮，
     * 否则会为了能播而播出别的版本。
     *
     * 带歌手的完整关键词不是每个平台都吃得下——实测 QQ 搜「Dawn of us 王嘉尔」
     * 直接返回空，只搜「Dawn of us」才有结果。所以第一次没命中就用纯歌名再来一次。
     */
    private suspend fun searchCandidates(
        song: OnlineSong,
        source: Source,
        loose: Boolean = false,
        limit: Int = MAX_CANDIDATES,
    ): List<OnlineSong> {
        val title = song.title.trim()
        if (title.isBlank()) return emptyList()
        val seen = HashSet<String>()
        val out = ArrayList<OnlineSong>(limit)
        val keywords = listOf("$title ${song.artist}".trim(), title).distinct()
        for (keyword in keywords) {
            val hits = runCatching { OnlineSearch.search(source, keyword, 8) }.getOrDefault(emptyList())
            for (hit in hits) {
                val match = if (loose) sameTitle(hit.title, title) else exactTitle(hit.title, title)
                if (!match) continue
                // 标题一样不代表是同一首歌：搜「晴天」能捞出一堆翻唱和现场版，平台不会替你筛。
                // 这是「点的是这首、播出来是另一首」的主因——只比标题时，跨源兜底很容易
                // 拿到一个同名翻唱就拿去播了。原曲歌手已知时必须对得上，对不上宁可判失败。
                if (!artistsOverlap(hit.artist, song.artist)) continue
                // 第二道：时长差太多说明不是同一个录音。同名翻唱经常差几十秒，
                // 而同一首歌跨平台的差异一般在几秒内，20 秒的余量足够宽松。
                if (song.durationMs > 0 && hit.durationMs > 0 &&
                    kotlin.math.abs(song.durationMs - hit.durationMs) > 20_000
                ) {
                    continue
                }
                if (!seen.add(hit.source.name + "#" + hit.id)) continue
                out += hit
                if (out.size >= limit) return out
            }
        }
        return out
    }

    /**
     * 演唱者是否对得上：两边都拆成作者列表，任意一位相同就算同一批人。
     *
     * 为什么必须查这一步：跨源兜底拿的是「搜同名曲」的结果，翻唱、改编、他人翻录都会
     * 以完全相同的标题出现。只校验标题就会出现「点周杰伦的《晴天》，播出来是别人的翻唱」。
     * 原曲歌手本身是「未知歌手」时无从比对，退回只看标题（否则这类歌一首也解析不出来）。
     */
    private fun artistsOverlap(candidate: String, target: String): Boolean {
        val want = splitArtists(target)
        if (want.isEmpty()) return true
        val got = splitArtists(candidate)
        if (got.isEmpty()) return false
        return got.any { g -> want.any { w -> sameArtist(g, w) } }
    }

    private fun sameArtist(a: String, b: String): Boolean {
        if (a == b) return true
        // 只有两个字以上的名字才做包含判断：「周杰伦」vs「周杰伦 / 费玉清」是同一批人，
        // 而单字/缩写互相包含会把不相干的歌手认成同一个
        if (minOf(a.length, b.length) < 2) return false
        return a.contains(b) || b.contains(a)
    }

    private fun splitArtists(raw: String): List<String> =
        raw.split('/', '&', ',', '，', '、', ';', '；', '·')
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() && !it.contains("未知") && !it.contains("unknown") }
            .distinct()

    /** 归一化后完全一致——用来区分「原版」和「网友改编 / Live / 重制」。 */
    private fun exactTitle(a: String, b: String): Boolean {
        val x = normalizeTitle(a)
        val y = normalizeTitle(b)
        return x.isNotEmpty() && x == y
    }

    private fun sameTitle(a: String, b: String): Boolean {
        val x = normalizeTitle(a)
        val y = normalizeTitle(b)
        if (x.isEmpty() || y.isEmpty()) return false
        if (x == y) return true
        // 短歌名不做「包含」判定：实测《你的》会把《在你的身边》认成同一首，
        // 宁可报「没找到」也不要播错歌
        if (minOf(x.length, y.length) < 4) return false
        if (kotlin.math.abs(x.length - y.length) > 4) return false
        return x.contains(y) || y.contains(x)
    }

    private fun normalizeTitle(raw: String): String = raw.lowercase().replace(TITLE_NOISE, "")

    private val TITLE_NOISE = Regex("""[\s\-—_·・,，.。()（）\[\]【】/\\|"“”‘’]+""")
}
