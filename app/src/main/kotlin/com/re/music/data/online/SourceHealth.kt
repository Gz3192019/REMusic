package com.re.music.data.online

import org.json.JSONObject

/**
 * 内置音源健康度 / 自动熔断（v-1.0.19）。
 *
 * 背景：在线音源全是「说挂就挂」的非公开接口——域名失效、加签名、上风控，
 * 接口的结构还在、但再也拿不到直链。以前每次解析都照顺序把它们全试一遍，
 * 废源既拖慢解析（每个都要等超时），又在失败汇总里刷一堆噪音。
 *
 * 现在给每个源记一笔账：
 * - 成功取到直链 → [recordSuccess]，清空连续失败；
 * - 请求层真异常（超时 / 连接失败 / 解析崩）→ [recordHardFail]，连续 [FAIL_THRESHOLD] 次就熔断 [COOLDOWN_MS]；
 * - 业务性拒绝（VIP / 下架 / 版权）**不算源故障**，只记原因——那是这首歌的问题，不是源废了。
 *
 * 熔断期内 [isUsable] 返回 false，`searchAll` 与跨源兜底会跳过该源；到期自动半开，
 * 再失败就重新熔断，成功则彻底恢复。源中心的「自测」用 [recordTest] 直接判生死，
 * 用已知免费曲跑 search+resolve+probe，能出可播直链才算健康，避免误杀。
 *
 * 持久化走注入的 [Store]（UI 层用 SharedPreferences 实现），数据层不碰 Context，
 * 和 cookieProvider / scriptProvider 的接法保持一致。
 */
object SourceHealth {

    /** 一条源的健康快照。 [cooledUntil] 是熔断截止的系统时间戳，0 表示未熔断。 */
    data class Status(
        val source: Source,
        val failures: Int = 0,
        val successes: Int = 0,
        val total: Int = 0,
        val cooledUntil: Long = 0L,
        val lastReason: String = "",
        val lastTestMs: Long = 0L,
        val testOk: Boolean = false,
    ) {
        val cooling: Boolean get() = cooledUntil > System.currentTimeMillis()
        val coolRemainingMs: Long get() = (cooledUntil - System.currentTimeMillis()).coerceAtLeast(0L)
    }

    /** 持久化用的纯数据（不持有 Source 引用，存的是枚举名）。 */
    data class Record(
        val failures: Int = 0,
        val successes: Int = 0,
        val total: Int = 0,
        val cooledUntil: Long = 0L,
        val lastReason: String = "",
        val lastTestMs: Long = 0L,
        val testOk: Boolean = false,
    )

    interface Store {
        fun load(): Map<String, Record>
        fun save(records: Map<String, Record>)
    }

    @Volatile
    var store: Store? = null

    private val statuses = java.util.concurrent.ConcurrentHashMap<Source, Status>()

    /** 连续这么多次「请求层异常」就熔断。业务性拒绝不计入。 */
    const val FAIL_THRESHOLD = 3

    /** 熔断时长。10 分钟后半开，失败再熔断、成功即恢复。 */
    const val COOLDOWN_MS = 10 * 60 * 1000L

    /** 从持久化恢复。启动时调一次，读不到就保持全默认（都可用）。 */
    @Synchronized
    fun init() {
        val data = runCatching { store?.load() }.getOrNull() ?: return
        statuses.clear()
        data.forEach { (name, rec) ->
            Source.entries.firstOrNull { it.name == name }?.let { source ->
                statuses[source] = Status(
                    source = source,
                    failures = rec.failures,
                    successes = rec.successes,
                    total = rec.total,
                    cooledUntil = rec.cooledUntil,
                    lastReason = rec.lastReason,
                    lastTestMs = rec.lastTestMs,
                    testOk = rec.testOk,
                )
            }
        }
    }

    /** 该源此刻是否可用（熔断中返回 false；到期即视为可用，进入半开观察）。 */
    fun isUsable(source: Source): Boolean {
        val s = statuses[source] ?: return true
        return s.cooledUntil <= 0L || System.currentTimeMillis() >= s.cooledUntil
    }

    /** 过滤掉熔断中的源，保持传入顺序。 */
    fun usable(sources: List<Source>): List<Source> = sources.filter(::isUsable)

    @Synchronized
    fun recordSuccess(source: Source) {
        val s = statuses[source] ?: Status(source)
        statuses[source] = s.copy(
            failures = 0,
            successes = s.successes + 1,
            total = s.total + 1,
            cooledUntil = 0L,
        )
        persist()
    }

    /** 请求层真异常才调这里；VIP / 下架这类业务原因不要调。 */
    @Synchronized
    fun recordHardFail(source: Source, reason: String) {
        val s = statuses[source] ?: Status(source)
        val n = s.failures + 1
        val until = if (n >= FAIL_THRESHOLD) {
            System.currentTimeMillis() + COOLDOWN_MS
        } else {
            s.cooledUntil
        }
        statuses[source] = s.copy(
            failures = n,
            total = s.total + 1,
            cooledUntil = until,
            lastReason = reason.take(160),
        )
        persist()
    }

    /** 记一条业务性拒绝的原因（不熔断，只为了让失败汇总有解释力）。 */
    @Synchronized
    fun recordBusinessReason(source: Source, reason: String) {
        val s = statuses[source] ?: Status(source)
        statuses[source] = s.copy(lastReason = reason.take(160))
        persist()
    }

    /** 源中心自测结果：通过则清熔断，失败则直接熔断一轮。 */
    @Synchronized
    fun recordTest(source: Source, ok: Boolean, reason: String) {
        val s = statuses[source] ?: Status(source)
        val now = System.currentTimeMillis()
        val updated = if (ok) {
            s.copy(
                failures = 0,
                cooledUntil = 0L,
                testOk = true,
                lastTestMs = now,
                lastReason = "",
            )
        } else {
            s.copy(
                failures = FAIL_THRESHOLD,
                cooledUntil = now + COOLDOWN_MS,
                testOk = false,
                lastTestMs = now,
                lastReason = reason.take(160),
            )
        }
        statuses[source] = updated
        persist()
    }

    /** 手动恢复单个源（清熔断与失败计数）。 */
    @Synchronized
    fun reset(source: Source) {
        statuses[source] = Status(source)
        persist()
    }

    @Synchronized
    fun resetAll() {
        statuses.clear()
        persist()
    }

    @Synchronized
    fun status(source: Source): Status = statuses[source] ?: Status(source)

    @Synchronized
    fun snapshot(): List<Status> = Source.entries.map { statuses[it] ?: Status(it) }

    private fun persist() {
        val records = statuses.map { (source, s) ->
            source.name to Record(
                failures = s.failures,
                successes = s.successes,
                total = s.total,
                cooledUntil = s.cooledUntil,
                lastReason = s.lastReason,
                lastTestMs = s.lastTestMs,
                testOk = s.testOk,
            )
        }.toMap()
        runCatching { store?.save(records) }.getOrNull()
    }

    /** 给 SharedPreferences 适配器用的 JSON 编解码，避免数据层到处拼字符串。 */
    object Codec {
        fun encode(records: Map<String, Record>): String {
            val root = JSONObject()
            records.forEach { (name, r) ->
                root.put(
                    name,
                    JSONObject()
                        .put("failures", r.failures)
                        .put("successes", r.successes)
                        .put("total", r.total)
                        .put("cooledUntil", r.cooledUntil)
                        .put("lastReason", r.lastReason)
                        .put("lastTestMs", r.lastTestMs)
                        .put("testOk", r.testOk),
                )
            }
            return root.toString()
        }

        fun decode(raw: String?): Map<String, Record> {
            if (raw.isNullOrBlank()) return emptyMap()
            val root = runCatching { JSONObject(raw) }.getOrNull() ?: return emptyMap()
            val out = HashMap<String, Record>()
            root.keys().forEach { name ->
                val o = root.optJSONObject(name) ?: return@forEach
                out[name] = Record(
                    failures = o.optInt("failures"),
                    successes = o.optInt("successes"),
                    total = o.optInt("total"),
                    cooledUntil = o.optLong("cooledUntil"),
                    lastReason = o.optString("lastReason"),
                    lastTestMs = o.optLong("lastTestMs"),
                    testOk = o.optBoolean("testOk"),
                )
            }
            return out
        }
    }
}
