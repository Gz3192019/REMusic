package com.re.music.data.online

import com.re.music.data.net.Http
import com.re.music.quietly
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicBoolean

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

    /**
     * 洛雪源熔断（v1.0.63）：脚本拿不到服务端信息时每次点击都要白等 2.5s 优先窗口。
     * 连续 [LxFuse.failThreshold] 次失败/超时后冷却 60s，冷却期内直接跳过洛雪，
     * 本平台解析立即返回；冷却结束自动半开重试，成功一次就清零恢复。
     */
    internal val lxFuse = LxFuse()

    internal fun resetLxFuse() = lxFuse.reset()

    /** 失败分类（v1.0.89）：空结果 / 接口报错 / 超时或预算耗尽 / 成功。 */
    enum class FailureKind { NONE, EMPTY, ERROR, TIMEOUT }

    /** 上一次 [url] 失败的原因（多句用「；」连接），供界面展示。 */
    @Volatile
    var lastReason: String = ""
        private set

    /** 一次解析的结果：成功时 [url] 非空，失败时 [reason] 说明为什么。 */
    data class Outcome(
        val url: String?,
        val reason: String,
        val failureKind: FailureKind = FailureKind.NONE,
    )

    /** 解析结果内存缓存（v1.0.89）：TTL + LRU，进程重启自然清空。 */
    internal val urlCache = SourceUrlCache()

    private val resolveScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** 同一首歌的并发解析单飞：预取与点击共享同一次真实解析。 */
    private val singleFlight = SourceSingleFlight<Outcome>(resolveScope)

    /** 清空全部直链缓存与在途映射（退出登录/手动换源等）。 */
    fun clearCache() {
        urlCache.clear()
        singleFlight.clear()
    }

    /** 某个平台的账号态变化（登录/切号/退出）后，清掉这个平台的直链缓存。 */
    fun invalidateSource(source: Source) {
        urlCache.invalidateSource(source)
        singleFlight.forgetSource(source)
    }

    /** 某首歌的直链失效（例如手动换源前）。 */
    fun invalidate(song: OnlineSong) {
        val key = SourceUrlCache.keyOf(song)
        urlCache.invalidate(key)
        singleFlight.forget(key)
    }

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
    /**
     * v1.0.89：外层 TTL 缓存 + 并发单飞。
     *
     * - 正常调用先查内存缓存，未命中再共享同 key 的在途解析；
     * - [force] = true（播放失败重解析、手动换源）跳过并失效旧缓存，结果不写回缓存；
     * - 真正的多层解析逻辑在 [resolveUncached] 里，保持原有源顺序、熔断和健康度探测不变。
     */
    suspend fun attempt(song: OnlineSong, force: Boolean = false): Outcome {
        val key = SourceUrlCache.keyOf(song)
        if (force) {
            urlCache.invalidate(key)
            singleFlight.forget(key)
        } else {
            urlCache.get(key)?.let { return Outcome(it, "", FailureKind.NONE) }
        }
        return singleFlight.run(key) {
            withContext(Dispatchers.IO) {
                if (!force) {
                    urlCache.get(key)?.let { return@withContext Outcome(it, "", FailureKind.NONE) }
                }
                val versionBefore = urlCache.version()
                val outcome = resolveUncached(song)
                val url = outcome.url
                if (!force && !url.isNullOrBlank() && urlCache.version() == versionBefore) {
                    urlCache.put(
                        key = key,
                        url = url,
                        platformTtlMs = urlExpiryTtlMs(url, System.currentTimeMillis()),
                    )
                }
                outcome
            }
        }
    }

    /**
     * 带原因返回的解析（v0.15.56）。
     *
     * 与 [url] 的区别只有一点：**不碰全局 [lastReason]**。
     * 预取协程里几十首歌并行解析，如果都往 `lastReason` 写，界面读到的会是
     * 别的歌的原因——用户看到的就是「明明能播的歌也标红了」。
     */
    private suspend fun resolveUncached(song: OnlineSong): Outcome = withContext(Dispatchers.IO) {
        val deadline = System.currentTimeMillis() + RESOLVE_BUDGET_MS
        val reasons = ArrayList<String>(4)
        var sawTimeout = false
        var sawError = false
        fun record(kind: FailureKind) {
            when (kind) {
                FailureKind.TIMEOUT -> sawTimeout = true
                FailureKind.ERROR -> sawError = true
                else -> {}
            }
        }
        val lxOn = runCatching { lxAvailable() }.getOrDefault(false)
        val provider = lxProvider
        // GD 系与脚本源没有洛雪映射（musicInfoFor 直接返回 null），不要为它们启动洛雪、
        // 更不要把这种「不支持」记成洛雪失败，否则听几首 GD 就会误触熔断。
        val lxApplicable = provider != null && lxOn && song.source in LX_NATIVE_SOURCES
        val lxSuppressed = lxApplicable && lxFuse.shouldSkip()
        var lxAnswered = false
        var lxFailureRecorded = false

        // 洛雪脚本常把 HTTP 阻塞在 10s 超时里，不能让它把本平台解析一起拖住：
        // 两条路并行，先给洛雪一个短窗口抢优先，拿不到就立刻吃本平台的结果。
        // 熔断冷却期内根本不发 lxJob，本平台解析立即出结果，不再白等 2.5s。
        val lxJob = if (lxApplicable && !lxSuppressed) {
            lxScope.async { runCatching { provider(song) }.getOrNull() }
        } else null
        val directJob = async { resolveDirectWithRetry(song, deadline) }

        try {
            // 1) 洛雪源优先窗口
            val lxFast = lxJob?.let { withTimeoutOrNull(LX_PRIORITY_MS) { it.await() } }
            if (lxJob != null && lxFast == null) {
                // 窗口内没回来（或脚本回了空）：先记一次失败，本平台失败后再给剩余时间；
                // 若后面拿到可播地址会 recordSuccess 清零，不影响半开恢复。
                lxFuse.recordFailure()
                lxFailureRecorded = true
            } else if (lxFast != null) {
                lxAnswered = true
                val playable = if (lxFast.startsWith("http", ignoreCase = true)) pickPlayable(lxFast) else null
                if (playable != null) {
                    lxFuse.recordSuccess()
                    directJob.cancel()
                    return@withContext Outcome(playable, "", FailureKind.NONE)
                }
                if (!lxFast.isNullOrBlank() && lxFast.startsWith("http", ignoreCase = true)) {
                    reasons += "洛雪源：返回的地址打不开"
                    sawError = true
                }
                lxFuse.recordFailure()
                lxFailureRecorded = true
            } else if (song.source in LX_NATIVE_SOURCES && lxOn && provider == null) {
                reasons += "洛雪源：已启用但没有接到解析器"
            }

            // 2) 本平台自己解析（带账号 Cookie）；接口报错在剩余预算内最多重试一次，超时/空结果不重试
            val direct = directJob.await()
            val directAttempt = direct.attempt
            pickPlayable(directAttempt?.url)?.let {
                return@withContext Outcome(it, "", FailureKind.NONE)
            }
            if (directAttempt != null && !directAttempt.url.isNullOrBlank()) {
                reasons += directAttempt.reason.ifBlank { "${song.source.label}：返回的地址打不开" }
                sawError = true
            } else {
                directAttempt?.reason?.takeIf { it.isNotBlank() }?.let(reasons::add)
                record(direct.kind)
            }

            // 2b) 同平台换个版本再试。点中的那条常常是「无版权」版本，同一平台往往还有
            // 一条能播的同名曲（实测咪咕《Dawn of us》两条：69990400006 回 440000 无版权，
            // 13251401371 出整曲直链）。以前只认点中的那一条，等于自己把活路堵了。
            for (sibling in sameSourceCandidates(song)) {
                val siblingResult = resolveDirectWithRetry(sibling, deadline, retryOnError = false)
                pickPlayable(siblingResult.attempt?.url)?.let {
                    return@withContext Outcome(it, "", FailureKind.NONE)
                }
                if (!siblingResult.attempt?.url.isNullOrBlank()) sawError = true
                else record(siblingResult.kind)
            }

            // 2c) 本平台也没结果：把洛雪剩下的时间等完
            if (lxJob != null && !lxAnswered) {
                val late = withTimeoutOrNull(LX_REMAINING_MS) { lxJob.await() }
                if (late != null) {
                    lxAnswered = true
                    val playable = if (late.startsWith("http", ignoreCase = true)) pickPlayable(late) else null
                    if (playable != null) {
                        lxFuse.recordSuccess()
                        return@withContext Outcome(playable, "", FailureKind.NONE)
                    }
                    if (!late.isNullOrBlank() && late.startsWith("http", ignoreCase = true)) {
                        reasons += "洛雪源：返回的地址打不开"
                        sawError = true
                    }
                    if (!lxFailureRecorded) lxFuse.recordFailure()
                } else {
                    sawTimeout = true
                    if (!lxFailureRecorded) lxFuse.recordFailure()
                }
            }

            // 3) 跨平台找同名曲，候选同样先过洛雪
            val cross = crossSourceUrl(song, deadline)
            cross.url?.let { return@withContext Outcome(it, "", FailureKind.NONE) }
            // 把各平台「为什么拿不到」也摊出来：酷狗对《Dawn of us》直接回「需要付费」，
            // 这种信息对用户是有解释力的，比笼统一句「没找到」有用得多。
            cross.reasons.forEach { if (it !in reasons) reasons += it }
            record(cross.kind)

            if (lxApplicable && lxSuppressed) {
                reasons += "洛雪源：近期多次失败，已暂时跳过（稍后自动重试）"
            } else if (lxApplicable && !lxAnswered) {
                reasons += "洛雪源：已启用，但没有返回可播地址（可能不支持这个平台，或脚本已失效）"
            }
            if (reasons.isEmpty()) {
                if (runCatching { lxAvailable() }.getOrDefault(false).not()) {
                    reasons += "洛雪源：没有启用（可去 设置 → 源中心 安装）"
                }
                reasons += "其他平台没找到同一歌手的可播版本（同名翻唱会被跳过）"
            }

            val finalKind = when {
                System.currentTimeMillis() >= deadline || sawTimeout -> FailureKind.TIMEOUT
                sawError -> FailureKind.ERROR
                else -> FailureKind.EMPTY
            }
            Outcome(null, reasons.distinct().joinToString("；"), finalKind)
        } finally {
            lxJob?.cancel()
        }
    }

    /** 单次 直连解析 的结果包装：保留原始 Attempt 以便取原因/业务标记。 */
    internal data class DirectResult(
        val attempt: OnlineSearch.Attempt?,
        val kind: FailureKind,
        val attempts: Int,
    )

    /**
     * 本平台解析 + 「接口报错最多重试一次」。
     *
     * 与 MusicFree 的 getMediaSource 思路一致：插件/接口抛错只重试一次；
     * 超时不再重试（后端已经卡住，再试只会耗光预算）；空结果不重试直接回去试别的版本。
     * 总预算由 [deadline] 控制，不额外拉长现有超时体系。
     */
    internal suspend fun resolveDirectWithRetry(
        song: OnlineSong,
        deadline: Long,
        retryOnError: Boolean = true,
        now: () -> Long = System::currentTimeMillis,
        resolver: suspend (OnlineSong) -> OnlineSearch.Attempt = { OnlineSearch.resolve(it) },
    ): DirectResult {
        var attempts = 0
        var lastResult: DirectResult? = null
        var budgetCut = false
        while (attempts < 2) {
            if (attempts == 1) {
                if (!retryOnError) break
                if (deadline - now() <= ERROR_RETRY_DELAY_MS) {
                    budgetCut = true
                    break
                }
                delay(ERROR_RETRY_DELAY_MS)
            }
            attempts += 1
            var thrown: Throwable? = null
            val attempt = try {
                resolver(song)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                thrown = t
                null
            }
            val kind = when {
                !attempt?.url.isNullOrBlank() -> FailureKind.NONE
                attempt?.timedOut == true || looksLikeTimeout(thrown) -> FailureKind.TIMEOUT
                attempt == null -> FailureKind.ERROR
                attempt.empty || attempt.business -> FailureKind.EMPTY
                else -> FailureKind.ERROR
            }
            val result = DirectResult(attempt, kind, attempts)
            if (kind == FailureKind.NONE || kind != FailureKind.ERROR) return result
            lastResult = result
            if (!retryOnError || attempts >= 2) return result
        }
        val last = lastResult ?: DirectResult(null, FailureKind.ERROR, attempts)
        return if (budgetCut && last.kind == FailureKind.ERROR) {
            last.copy(kind = FailureKind.TIMEOUT)
        } else {
            last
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

    /**
     * v1.0.63：原生五源全部失败后的第二阶段兜底——GD 稳定子源。
     *
     * 只放实测搜索 + 取流都稳定的 JOOX / TIDAL；Apple（中文标题英文化）、B站（营销标题）、
     * Embeat 等不参与，避免把「同名但不同歌」塞进兜底链。当前源是 GD 聚合时跳过（聚合本身已含
     * JOOX/TIDAL），当前源是某个 GD 子源时排除它自己。
     */
    private fun gdFallbackOrder(exclude: Source): List<Source> {
        if (exclude == Source.GD) return emptyList()
        return SourceHealth.usable(GD_FALLBACK_SOURCES).filter { it != exclude }
    }

    private val GD_FALLBACK_SOURCES = listOf(Source.GD_JOOX, Source.GD_TIDAL)

    /** 洛雪 musicInfoFor 目前能映射的原生平台；其余来源不启动洛雪、不计入熔断。 */
    private val LX_NATIVE_SOURCES = setOf(
        Source.NETEASE, Source.KUGOU, Source.KUWO, Source.QQ, Source.MIGU,
    )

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

    /** 一次解析的总预算（v1.0.89）：只用于控制报错重试与失败归类，不额外拉长现有超时。 */
    private const val RESOLVE_BUDGET_MS = 20_000L

    /** 接口报错后重试前的短暂退避，对齐 MusicFree 的 RETRY_DELAY。 */
    private const val ERROR_RETRY_DELAY_MS = 150L

    /**
     * 并行把其他四个源都试一遍，按优先级取第一个能播的。
     *
     * 串行等待的话，一首 VIP 曲要 4 个搜索 + 4 次探测才能报失败，用户得干等七八秒；
     * 并行发起后总耗时约等于最慢的那一路。
     *
     * v0.15.52：每个候选先交给洛雪源解（洛雪对别的平台的 VIP 曲也常有解），
     * 解不出再走内置解析——这就是「洛雪参与搜索」落地的地方。
     */
    private suspend fun crossSourceUrl(song: OnlineSong, deadline: Long): Cross = coroutineScope {
        val lx = lxProvider?.takeIf { runCatching { lxAvailable() }.getOrDefault(false) }
        val notes = java.util.Collections.synchronizedList(ArrayList<String>())
        val sawTimeout = AtomicBoolean(false)
        val sawError = AtomicBoolean(false)
        fun note(kind: FailureKind) {
            when (kind) {
                FailureKind.TIMEOUT -> sawTimeout.set(true)
                FailureKind.ERROR -> sawError.set(true)
                else -> {}
            }
        }

        // 两轮：先只认「歌名完全一致」，全平台都试过之后才放宽到「互相包含」。
        // 原因：放宽匹配很容易命中别的版本——实测酷狗把《Dawn of us》的「网友改编」
        // 当成命中，而咪咕有原版能播，一轮到底就会为了"能播"播出改编版。
        // v1.0.63：原生五源两轮都失败后，再按同样严格度走第二阶段 GD 子源兜底。
        // v1.0.65（O-09）：同一轮内各源并行，谁先返回可播地址就立刻采用并取消其余任务，
        // 不再按源顺序等待，避免前面的慢源拖住已经成功的快速源。
        val groups = listOf(fallbackOrder(song.source), gdFallbackOrder(song.source))
            .filter { it.isNotEmpty() }
        for (sources in groups) {
            for (loose in listOf(false, true)) {
                val tasks: List<suspend () -> Candidate?> = sources.map { source ->
                    {
                        // 第一轮每个平台最多 3 条同名；第二轮只留 1 条，别把网络打满
                        val limit = if (loose) 1 else MAX_CANDIDATES
                        var foundHere: Candidate? = null
                        var localKind = FailureKind.EMPTY
                        for (hit in searchCandidates(song, source, loose, limit)) {
                            val candidate = resolveCandidate(hit, lx, notes, deadline)
                            if (candidate.url != null) {
                                foundHere = candidate
                                break
                            }
                            localKind = mergeFailureKind(localKind, candidate.kind)
                        }
                        if (foundHere == null) note(localKind)
                        foundHere
                    }
                }
                val found = firstWinning(tasks)
                if (found?.url != null) return@coroutineScope Cross(found.url, notes.toList(), FailureKind.NONE)
            }
        }
        val kind = when {
            sawTimeout.get() -> FailureKind.TIMEOUT
            sawError.get() -> FailureKind.ERROR
            else -> FailureKind.EMPTY
        }
        Cross(null, notes.toList(), kind)
    }

    /**
     * O-09：并发执行 [tasks]，取最先返回的非空对象；拿到第一个就取消其余任务。
     * 全部失败或任务抛异常时返回 null；不保证结果优先级，只保证最快可用。
     */
    internal suspend fun <T : Any> firstWinning(tasks: List<suspend () -> T?>): T? = coroutineScope {
        if (tasks.isEmpty()) return@coroutineScope null
        val results = Channel<T?>(Channel.UNLIMITED)
        val jobs = tasks.map { task ->
            launch {
                val value = try {
                    task()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    null
                }
                results.trySend(value)
            }
        }
        var winner: T? = null
        for (i in jobs.indices) {
            val value = results.receive()
            if (value != null) {
                winner = value
                break
            }
        }
        jobs.forEach { it.cancel() }
        winner
    }

    internal suspend fun firstWinningUrl(tasks: List<suspend () -> String?>): String? =
        firstWinning(tasks.map { task -> suspend { task()?.takeIf { it.isNotBlank() } } })

    /** 单条候选：先交给洛雪源解，解不出再走内置解析。两条路都失败时把原因记进 [notes]。 */
    private suspend fun resolveCandidate(
        hit: OnlineSong,
        lx: (suspend (OnlineSong) -> String?)?,
        notes: MutableList<String>,
        deadline: Long,
    ): Candidate {
        var lxTimedOut = false
        var lxError = false
        if (lx != null && hit.source in LX_NATIVE_SOURCES && !lxFuse.shouldSkip()) {
            // 跨源兜底最多试十几个候选，每一条都等脚本走完自己的 10s 超时就是几分钟。
            // 单条给 3.5s；超时的这一条照样 cancel 掉（call guard 会断开它正在等的连接）。
            // 熔断冷却期内直接跳过，不再为每个候选白等。
            val job = lxScope.async { runCatching { lx(hit) }.getOrNull() }
            val quick = try {
                withTimeoutOrNull(LX_CANDIDATE_MS) { job.await() }
            } finally {
                job.cancel()
            }
            val playable = quick?.let { pickPlayable(it) }
            if (playable != null) {
                lxFuse.recordSuccess()
                return Candidate(playable, FailureKind.NONE)
            }
            lxFuse.recordFailure()
            if (quick == null) lxTimedOut = true else lxError = true
        }
        val direct = resolveDirectWithRetry(hit, deadline, retryOnError = false)
        pickPlayable(direct.attempt?.url)?.let { return Candidate(it, FailureKind.NONE) }
        if (!direct.attempt?.url.isNullOrBlank()) {
            notes += "${hit.source.label}：返回的地址打不开"
            return Candidate(null, FailureKind.ERROR)
        }
        direct.attempt?.reason?.takeIf { it.isNotBlank() }?.let(notes::add)
        val kind = when {
            direct.kind == FailureKind.ERROR -> FailureKind.ERROR
            direct.kind == FailureKind.TIMEOUT -> FailureKind.TIMEOUT
            lxTimedOut -> FailureKind.TIMEOUT
            lxError -> FailureKind.ERROR
            else -> FailureKind.EMPTY
        }
        return Candidate(null, kind)
    }

    /** 同平台的其它版本（排除点中那条本身）：先找完全同名，没有才放宽到包含匹配。 */
    private suspend fun sameSourceCandidates(song: OnlineSong): List<OnlineSong> {
        val exact = searchCandidates(song, song.source).filter { it.id != song.id }
        if (exact.isNotEmpty()) return exact
        return searchCandidates(song, song.source, loose = true, limit = 1).filter { it.id != song.id }
    }

    /** 跨源结果：拿到了地址就返回 [url]，拿不到时 [reasons] 里是各平台的解释，[kind] 是失败分类。 */
    private data class Cross(val url: String?, val reasons: List<String>, val kind: FailureKind)

    /** 单条跨源候选的解析结果。 */
    private data class Candidate(val url: String?, val kind: FailureKind)

    private fun mergeFailureKind(a: FailureKind, b: FailureKind): FailureKind = when {
        a == FailureKind.TIMEOUT || b == FailureKind.TIMEOUT -> FailureKind.TIMEOUT
        a == FailureKind.ERROR || b == FailureKind.ERROR -> FailureKind.ERROR
        a == FailureKind.EMPTY || b == FailureKind.EMPTY -> FailureKind.EMPTY
        else -> FailureKind.NONE
    }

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
            .map { foldHan(it.trim().lowercase()) }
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

    private fun normalizeTitle(raw: String): String = foldHan(raw.lowercase()).replace(TITLE_NOISE, "")

    /**
     * 繁简折叠：JOOX 等港台源常把「周杰伦」返回成「周杰倫」、歌名返回繁体，
     * 不做这一层时跨源兜底会因歌手对不上而把真正可播的同名原版筛掉。
     * 只收常用歌手/歌名里的繁→简异体字，不引第三方转码库。
     */
    private fun foldHan(s: String): String {
        if (s.none { it in HAN_VARIANTS }) return s
        return buildString(s.length) {
            for (ch in s) append(HAN_VARIANTS[ch] ?: ch)
        }
    }

    private val HAN_VARIANTS: Map<Char, Char> = mapOf(
        '倫' to '伦', '傑' to '杰', '陳' to '陈', '張' to '张', '劉' to '刘', '楊' to '杨',
        '華' to '华', '鄧' to '邓', '榮' to '荣', '學' to '学', '國' to '国', '樂' to '乐',
        '隊' to '队', '團' to '团', '麗' to '丽', '馮' to '冯', '趙' to '赵', '孫' to '孙',
        '馬' to '马', '龍' to '龙', '鳳' to '凤', '飛' to '飞', '雲' to '云', '夢' to '梦',
        '靜' to '静', '蕭' to '萧', '費' to '费', '齊' to '齐', '許' to '许', '謙' to '谦',
        '譚' to '谭', '詠' to '咏', '蘇' to '苏', '漢' to '汉', '語' to '语', '愛' to '爱',
        '聲' to '声', '線' to '线', '東' to '东', '車' to '车', '門' to '门', '陽' to '阳',
        '風' to '风', '這' to '这', '個' to '个', '們' to '们', '時' to '时', '間' to '间',
        '會' to '会', '過' to '过', '說' to '说', '對' to '对', '無' to '无', '與' to '与',
        '為' to '为', '從' to '从', '來' to '来', '後' to '后', '裡' to '里', '還' to '还',
        '開' to '开', '關' to '关', '實' to '实', '點' to '点', '電' to '电', '聽' to '听',
        '見' to '见', '樣' to '样', '讓' to '让', '進' to '进',
    )

    private val TITLE_NOISE = Regex("""[\s\-—_·・,，.。()（）\[\]【】/\\|"“”‘’]+""")
}

/** 任意异常/错误消息是否看起来像超时（Http 层通常抛 SocketTimeoutException）。 */
internal fun looksLikeTimeout(t: Throwable?): Boolean {
    if (t == null) return false
    if (t is SocketTimeoutException) return true
    if (t is kotlinx.coroutines.TimeoutCancellationException) return true
    val msg = t.message.orEmpty()
    return msg.contains("timeout", ignoreCase = true) ||
        msg.contains("timed out", ignoreCase = true) ||
        msg.contains("超时")
}

/**
 * 洛雪失败熔断器：纯计数 + 冷却时钟，独立成类方便单测注入假时间。
 * 连续 [failThreshold] 次失败后进入 [cooldownMs] 冷却；冷却结束自动允许一次重试，
 * 失败立刻重新冷却，成功则完全清零。
 */
internal class LxFuse(
    private val failThreshold: Int = 2,
    private val cooldownMs: Long = 60_000L,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private var failures = 0
    private var coolUntil = 0L

    @Synchronized
    fun shouldSkip(): Boolean = now() < coolUntil

    @Synchronized
    fun recordSuccess() {
        failures = 0
        coolUntil = 0L
    }

    @Synchronized
    fun recordFailure() {
        failures += 1
        if (failures >= failThreshold) {
            coolUntil = now() + cooldownMs
        }
    }

    @Synchronized
    fun reset() {
        failures = 0
        coolUntil = 0L
    }
}
