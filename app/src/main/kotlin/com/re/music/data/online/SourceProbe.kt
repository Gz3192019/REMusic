package com.re.music.data.online

import com.re.music.data.util.runCancellableCatching
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 内置音源自测（v-1.0.19 → v-1.0.46）。
 *
 * 判定「这个源还活着」用三连：拿一首**已知免费**的样本歌 → 用它自己的接口搜索 →
 * 对搜到的候选取直链 → 走 [Resolve.urlFrom] 做轻量探测（302 到 404 页不算数）。
 *
 * 关键一点：**平台业务拒绝不等于源坏了**。实测酷狗对《晴天》《起风了》的 top2 候选
 * 全回「需要付费」（纯版权/会员限制），只有《孤勇者》的第二首改编版能过；
 * 若把业务拒绝一律判死，健康源会被误熔断 10 分钟。所以：
 * - 拿到可播直链 → 健康；
 * - 请求/解析/探测层失败（[Resolve.ProbeOutcome.Broken]）→ 判不可用并熔断；
 * - 样本全搜不到 → 搜索接口可能改版/要登录，判不可用；
 * - 只剩业务拒绝（[Resolve.ProbeOutcome.Rejected]，可混有搜不到）→ 无法判定，
 *   不改动 [SourceHealth]（不误杀也不假装健康）。
 */
object SourceProbe {

    data class Result(
        val ok: Boolean,
        val detail: String,
        val searched: Int,
        val hasUrl: Boolean,
        /**
         * 样本曲全被平台判为不可播（VIP / 版权 / 下架），证据不足以判源死活。
         * 为 true 时没有调用 [SourceHealth.recordTest]，原有健康状态保持不变。
         */
        val inconclusive: Boolean = false,
    )

    /** 单个样本的归类，给纯函数 [verdict] 做汇总（不依赖网络，单测直接注入）。 */
    internal sealed interface SampleOutcome {
        data object Playable : SampleOutcome
        data object NoHits : SampleOutcome
        data class Rejected(val reason: String) : SampleOutcome
        data class Broken(val reason: String) : SampleOutcome
    }

    internal enum class Verdict { HEALTHY, CONDEMNED, INCONCLUSIVE }

    /**
     * 汇总各样本结果：任一可播→健康；任一链路故障→判不可用；
     * 连一次业务拒绝都没有（全搜不到）→判不可用；只剩业务拒绝→无法判定。
     */
    internal fun verdict(outcomes: List<SampleOutcome>): Verdict = when {
        outcomes.any { it is SampleOutcome.Playable } -> Verdict.HEALTHY
        outcomes.any { it is SampleOutcome.Broken } -> Verdict.CONDEMNED
        outcomes.none { it is SampleOutcome.Rejected } -> Verdict.CONDEMNED
        else -> Verdict.INCONCLUSIVE
    }

    /** 几个跨平台的免费样本，任一能跑通就算这个源可用。 */
    private val SAMPLES = listOf(
        "晴天" to "周杰伦",
        "孤勇者" to "陈奕迅",
        "起风了" to "买辣椒也用券",
    )

    suspend fun probe(source: Source): Result = withContext(Dispatchers.IO) {
        val reasons = ArrayList<String>()
        val outcomes = ArrayList<SampleOutcome>(SAMPLES.size)
        var searched = 0
        for ((title, artist) in SAMPLES) {
            var business: String? = null
            suspend fun fetch(keyword: String): List<OnlineSong> = try {
                OnlineSearch.search(source, keyword, 3)
            } catch (t: kotlinx.coroutines.CancellationException) {
                throw t
            } catch (t: Throwable) {
                // 429 限流 / 签名失效这类 BusinessReject 不代表源已经死，判「无法判定」而不是熔断
                if (t is OnlineSearch.BusinessReject) business = t.message?.ifBlank { "接口暂时拒绝" }
                emptyList()
            }
            var hits = fetch("$title $artist")
            if (hits.isEmpty() && business == null) hits = fetch(title)
            if (hits.isEmpty()) {
                val why = business
                if (why != null) {
                    reasons += "「$title」暂时不可用：$why"
                    outcomes += SampleOutcome.Rejected(why)
                } else {
                    reasons += "「$title」搜不到"
                    outcomes += SampleOutcome.NoHits
                }
                continue
            }
            searched += hits.size
            // 一次取流即过探测；Resolve.urlFrom 内部会判 302→404 / html 页并区分业务拒绝与链路故障
            var rejected: String? = null
            var broken: String? = null
            for (hit in hits.take(2)) {
                when (val r = runCancellableCatching { Resolve.urlFrom(hit) }.getOrElse { t ->
                    Resolve.ProbeOutcome.Broken(t.message?.ifBlank { null } ?: t.javaClass.simpleName)
                }) {
                    is Resolve.ProbeOutcome.Playable -> {
                        val res = Result(true, "「${hit.title}」可播直链正常", searched, true)
                        SourceHealth.recordTest(source, true, res.detail)
                        return@withContext res
                    }
                    is Resolve.ProbeOutcome.Rejected -> if (rejected == null) rejected = r.reason
                    is Resolve.ProbeOutcome.Broken -> if (broken == null) broken = r.reason
                }
            }
            if (broken != null) {
                reasons += "「$title」取流链路失败：$broken"
                outcomes += SampleOutcome.Broken(broken)
            } else {
                val why = rejected ?: "没有返回可播直链"
                reasons += "「$title」平台判为不可播：$why"
                outcomes += SampleOutcome.Rejected(why)
            }
        }

        when (verdict(outcomes)) {
            Verdict.HEALTHY -> {
                // 正常路径已在循环里提前返回，这里只做兜底
                val res = Result(true, reasons.joinToString("；"), searched, true)
                SourceHealth.recordTest(source, true, res.detail)
                res
            }
            Verdict.CONDEMNED -> {
                val detail = if (searched == 0) {
                    "样本歌全部搜不到（接口可能已改版或需要登录）"
                } else {
                    reasons.joinToString("；")
                }
                val res = Result(false, detail, searched, false)
                SourceHealth.recordTest(source, false, detail)
                res
            }
            Verdict.INCONCLUSIVE -> {
                // 只遇到业务拒绝：不改健康状态，不熔断
                Result(false, reasons.joinToString("；"), searched, false, inconclusive = true)
            }
        }
    }
}
