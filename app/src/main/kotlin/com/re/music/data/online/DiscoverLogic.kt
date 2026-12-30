package com.re.music.data.online

/**
 * 「发现」主页纯逻辑（v1.0.152）。
 * 只放不依赖 Android / Compose / PlaylistHub 单例的纯函数，保证 JVM 单测直接运行。
 */
object DiscoverLogic {
    /** 推荐歌单支持的平台顺序（与 PlaylistHub.recommend 实际支持的平台对齐）。 */
    val recommendSources: List<Source> = listOf(Source.NETEASE, Source.KUGOU, Source.QQ)

    /** 「换一批」分页窗口循环数：最多保留 5 个窗口，避免缓存 key 随点击次数无限增长。 */
    const val RECOMMEND_PAGE_CYCLE = 5

    /** 分段栏短标签（避免「QQ 音乐」中间空格撑宽胶囊）。 */
    fun sourceTabLabel(source: Source): String = when (source) {
        Source.NETEASE -> "网易云"
        Source.KUGOU -> "酷狗"
        Source.QQ -> "QQ音乐"
        else -> source.label
    }

    /** 把页码归一化到 0 until [RECOMMEND_PAGE_CYCLE]。 */
    fun normalizeRecommendPage(page: Int): Int =
        ((page % RECOMMEND_PAGE_CYCLE) + RECOMMEND_PAGE_CYCLE) % RECOMMEND_PAGE_CYCLE

    /** 第 [page] 页相对第 0 页的数据偏移量；page<=0 或 limit<=0 时返回 0。 */
    fun recommendPageOffset(page: Int, limit: Int): Int {
        if (page <= 0 || limit <= 0) return 0
        return normalizeRecommendPage(page) * limit
    }

    /**
     * 循环窗口切片：从 [offset] 起最多取 [limit] 条，环绕补齐但绝不重复（返回条数不超过 items.size）。
     */
    fun <T> rotateWindow(items: List<T>, offset: Int, limit: Int): List<T> {
        if (items.isEmpty() || limit <= 0) return emptyList()
        val count = minOf(limit, items.size)
        val start = ((offset % items.size) + items.size) % items.size
        return List(count) { i -> items[(start + i) % items.size] }
    }

    /** 「128.5 万播放」→「128.5万」，「1.0 亿播放」→「1.0亿」；「0 播放」与空串统一回落为空。 */
    fun compactPlayCountLabel(subtitle: String): String {
        val s = subtitle.trim().removeSuffix("播放").replace(" ", "").trim()
        if (s.isEmpty() || s == "0" || s == "0.0") return ""
        return s
    }

    /** 曲目时长 m:ss；<=0（未知时长）返回空串，不显示误导性的「0:00」。 */
    fun formatTrackDuration(durationMs: Long): String {
        if (durationMs <= 0L) return ""
        val totalSeconds = durationMs / 1000
        val minutes = totalSeconds / 60
        val seconds = (totalSeconds % 60).toString().padStart(2, '0')
        return "$minutes:$seconds"
    }

    /** 在线曲目是否正在播放：onlineId + onlineSource 双匹配（与 OnlinePlaylistPage 一致），空 id 不算。 */
    fun isSongPlaying(nowPlayingOnlineId: String?, nowPlayingOnlineSource: String?, song: OnlineSong): Boolean =
        !nowPlayingOnlineId.isNullOrEmpty() &&
            !nowPlayingOnlineSource.isNullOrEmpty() &&
            nowPlayingOnlineId == song.id &&
            nowPlayingOnlineSource == song.source.name

    /** 初始默认源：preferred 有数据优先，否则取 [sources] 里第一个有数据的源，全空回落 preferred。 */
    fun <K> preferredNonEmptySource(sources: List<K>, itemsBySource: Map<K, List<*>>, preferred: K): K {
        if (itemsBySource[preferred]?.isNotEmpty() == true) return preferred
        return sources.firstOrNull { itemsBySource[it]?.isNotEmpty() == true } ?: preferred
    }

    /** 日推空态一句短提示（不写大段解释小字）。 */
    fun dailyEmptyHint(loginHint: Boolean, sourceLabel: String): String =
        if (loginHint) "登录${sourceLabel}后同步每日推荐" else "暂时没拉到日推，点重试或下拉刷新"
}
