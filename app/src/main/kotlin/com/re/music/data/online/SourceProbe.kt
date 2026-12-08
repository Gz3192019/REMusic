package com.re.music.data.online

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 内置音源自测（v-1.0.19）。
 *
 * 判定「这个源还活着」用三连：拿一首**已知免费**的样本歌 → 用它自己的接口搜索 →
 * 对搜到的第一条取直链 → 走 [Resolve.urlFrom] 做轻量探测（302 到 404 页不算数）。
 * 三步都过才算健康，结果写进 [SourceHealth]，熔断中的源会被搜索和兜底跳过。
 *
 * 样本选「晴天 / 周杰伦」这类各平台都有的免费曲；对某源搜不到不算它废（版权差异），
 * 但只要搜到了却取不到可播直链，就说明这个源的取流链断了。
 */
object SourceProbe {

    data class Result(
        val ok: Boolean,
        val detail: String,
        val searched: Int,
        val hasUrl: Boolean,
    )

    /** 几个跨平台的免费样本，任一能跑通就算这个源可用。 */
    private val SAMPLES = listOf(
        "晴天" to "周杰伦",
        "孤勇者" to "陈奕迅",
        "起风了" to "买辣椒也用券",
    )

    suspend fun probe(source: Source): Result = withContext(Dispatchers.IO) {
        val reasons = ArrayList<String>()
        var anyHit = false
        for ((title, artist) in SAMPLES) {
            val hits = runCatching { OnlineSearch.search(source, "$title $artist", 3) }
                .getOrDefault(emptyList())
                .ifEmpty { runCatching { OnlineSearch.search(source, title, 3) }.getOrDefault(emptyList()) }
            if (hits.isEmpty()) {
                reasons += "「$title」搜不到"
                continue
            }
            anyHit = true
            // 一次取流即过探测；Resolve.urlFrom 内部会判 302→404 / html 页
            for (hit in hits.take(2)) {
                val url = runCatching { Resolve.urlFrom(hit) }.getOrNull()
                if (!url.isNullOrBlank()) {
                    val r = Result(true, "「${hit.title}」可播直链正常", hits.size, true)
                    SourceHealth.recordTest(source, true, r.detail)
                    return@withContext r
                }
            }
            reasons += "「$title」搜到 ${hits.size} 条但取不到可播直链"
        }
        val detail = if (anyHit) {
            reasons.joinToString("；")
        } else {
            "样本歌全部搜不到（接口可能已改版或需要登录）"
        }
        val r = Result(false, detail, 0, false)
        SourceHealth.recordTest(source, false, detail)
        r
    }
}
