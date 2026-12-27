package com.re.music.data.share

import org.json.JSONObject

/**
 * 第 9 口（v1.0.130）：超级岛媒体卡片「长按拖拽分享」纯 JVM 协议模型。
 *
 * 机制（参考 Megurine IslandShare / 小米澎湃岛开放协议，独立实现）：
 * 在媒体播放通知的 extras 写入 key `miui.focus.param.media`，值是
 * `{"param_v2":{"param_island":{"shareData":{"title":...,"content":...,"shareContent":...}}}}`。
 * 系统超级岛读到后会为媒体卡片附加拖拽分享能力；它独立于 `miui.focus.param`（超级岛歌词键），互不覆盖。
 */
object IslandShareModel {

    const val EXTRA_ISLAND_MEDIA: String = "miui.focus.param.media"

    /** 可直拼官方网页链接的平台直接拼；其余平台返回 null 交由网易云搜索匹配兜底。 */
    fun directLink(onlineId: String, onlineSource: String, mediaMid: String = ""): String? {
        val id = onlineId.trim()
        return when (onlineSource) {
            "NETEASE" -> id.takeIf { it.isNotEmpty() && it.all(Char::isDigit) }
                ?.let { "https://music.163.com/song?id=$it" }
            "QQ" -> {
                val mid = mediaMid.trim().ifBlank { id }.removePrefix("qq_")
                mid.takeIf { it.isNotEmpty() && it.all(Char::isLetterOrDigit) }
                    ?.let { "https://y.qq.com/n/ryqq/songDetail/$it" }
            }
            "KUWO" -> id.takeIf { it.isNotEmpty() && it.all(Char::isDigit) }
                ?.let { "https://www.kuwo.cn/play_detail/$it" }
            else -> null
        }
    }

    fun buildIslandParam(title: String, artist: String, link: String): String {
        val shareData = JSONObject()
            .put("title", title)
            .put("content", artist)
            .put("shareContent", link)
        return JSONObject()
            .put("param_v2", JSONObject().put("param_island", JSONObject().put("shareData", shareData)))
            .toString()
    }

    /** 标题归一化：去括号内注释、去多余空白并小写，方便跨源搜索命中同曲。 */
    fun normalizeTitle(raw: String): String =
        raw.replace(Regex("[(（【\\[][^)）】\\]]*[)）】\\]]"), "")
            .replace(Regex("\\s+"), "")
            .lowercase()

    fun normalizeArtist(raw: String): Set<String> =
        raw.split(Regex("[/、,，;；&及]+"))
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .toSet()

    /**
     * 从网易云候选结果里挑出与本地歌曲最吻合的一首链接。
     * @param candidates List<Triple<onlineId, title, artist>>
     */
    fun pickNeteaseMatch(title: String, artist: String, candidates: List<Triple<String, String, String>>): String? {
        val nt = normalizeTitle(title)
        if (nt.isEmpty()) return null
        val na = normalizeArtist(artist)
        for ((id, t, ar) in candidates) {
            if (id.isBlank() || !id.all(Char::isDigit)) continue
            val ct = normalizeTitle(t)
            if (ct != nt) continue
            val ca = normalizeArtist(ar)
            val artistOk = na.isEmpty() || ca.isEmpty() || na.any { a -> ca.any { b -> b.contains(a) || a.contains(b) } }
            if (artistOk) return "https://music.163.com/song?id=$id"
        }
        return null
    }
}
