package com.re.music.feature.library

import com.re.music.data.Track
import com.re.music.data.stat.ListeningStatsStore
import java.util.Calendar
import kotlin.math.min
import kotlin.random.Random

/**
 * 首页「为你推荐」的本地混合推荐（v1.0.91，参考 YumaPlayer）。
 *
 * 三桶混合：遗忘收藏（30 天没播的收藏）→ 近 14 天常听（避开全时最热前 5）→ 探索
 * （避开全时最热前 20）；全局去重，同一轮不重复。无收藏、无播放统计时退回纯随机。
 *
 * 纯函数，不碰 Android / Compose；首页在 Dispatchers.Default 调用它。
 */
object HomeRecommendations {

    const val DEFAULT_LIMIT = 12
    private const val FORGOTTEN_MAX = 4
    private const val RECENT_MAX = 4
    private const val ALL_TIME_RECENT_EXCLUDE = 5
    private const val ALL_TIME_EXPLORE_EXCLUDE = 20
    private const val FORGOTTEN_DAYS = 30
    private const val RECENT_POOL = 12

    data class Result(
        val tracks: List<Track>,
        val personalized: Boolean,
    )

    /** 无历史 / 新用户兜底：保持原首页纯随机逻辑。 */
    fun fallback(tracks: List<Track>, seed: Int, limit: Int = DEFAULT_LIMIT): List<Track> {
        if (tracks.isEmpty() || limit <= 0) return emptyList()
        return tracks.shuffled(Random(seed)).take(min(limit, tracks.size))
    }

    fun recommend(
        tracks: List<Track>,
        favoriteIds: Set<Long>,
        recentLocalIds: List<Long>,
        recentTopTracks: List<ListeningStatsStore.TrackStat>,
        allTimeTopTracks: List<ListeningStatsStore.TrackStat>,
        lastPlayedDays: Map<String, Int>,
        nowMillis: Long,
        seed: Int,
        previousIds: Set<Long> = emptySet(),
        limit: Int = DEFAULT_LIMIT,
    ): Result {
        if (tracks.isEmpty() || limit <= 0) return Result(emptyList(), false)
        val target = min(limit, tracks.size)
        val hasHistory = favoriteIds.isNotEmpty() ||
            recentLocalIds.isNotEmpty() ||
            recentTopTracks.isNotEmpty() ||
            allTimeTopTracks.isNotEmpty() ||
            lastPlayedDays.isNotEmpty()
        if (!hasHistory) {
            return Result(fallback(tracks, seed, target), personalized = false)
        }

        val rng = Random(seed)
        val byId = HashMap<Long, Track>(tracks.size)
        val byName = HashMap<String, Track>(tracks.size)
        tracks.forEach {
            byId[it.id] = it
            if (it.title.isNotBlank()) byName["${it.title}|${it.artist}"] = it
        }
        val picked = LinkedHashSet<Long>()
        val out = ArrayList<Track>(target)

        fun addBucket(candidates: List<Track>, maxCount: Int) {
            if (maxCount <= 0 || out.size >= target) return
            val ordered = preferFresh(
                candidates.distinctBy { it.id }.filter { it.id !in picked },
                previousIds,
                rng,
            )
            var added = 0
            for (track in ordered) {
                if (added >= maxCount || out.size >= target) break
                if (picked.add(track.id)) {
                    out += track
                    added++
                }
            }
        }

        val cutoffDay = dayKeyAtOffset(nowMillis, -FORGOTTEN_DAYS)
        val recentLocalSet = recentLocalIds.toHashSet()

        // ① 遗忘收藏：收藏里超过 30 天没播过，或从未播过
        val forgotten = tracks.filter { track ->
            track.id in favoriteIds &&
                track.id !in recentLocalSet &&
                isForgotten(lastPlayedDays["local:${track.id}"], cutoffDay)
        }
        addBucket(forgotten, FORGOTTEN_MAX)

        // ② 近两周常听：按播放次数排序取候选池，跳过全时最热前 5
        val allTimeIds = allTimeTopTracks
            .mapNotNull { resolveStat(it, byId, byName)?.id }
            .distinct()
        val top5 = allTimeIds.take(ALL_TIME_RECENT_EXCLUDE).toHashSet()
        val top20 = allTimeIds.take(ALL_TIME_EXPLORE_EXCLUDE).toHashSet()
        val recentCandidates = recentTopTracks
            .sortedWith(compareByDescending<ListeningStatsStore.TrackStat> { it.plays }.thenByDescending { it.listenMs })
            .mapNotNull { resolveStat(it, byId, byName) }
            .filter { it.id !in top5 }
            .distinctBy { it.id }
            .take(RECENT_POOL)
        addBucket(recentCandidates, RECENT_MAX)

        // ③ 探索：不在全时最热前 20、也不在已选里的随机曲目
        val explore = tracks.filter { it.id !in top20 }
        addBucket(explore, target - out.size)

        // 曲库太小 / 排除后不够时，用剩余曲目补齐，仍保证全局去重
        if (out.size < target) addBucket(tracks, target - out.size)

        return Result(out, personalized = true)
    }

    private fun resolveStat(
        stat: ListeningStatsStore.TrackStat,
        byId: Map<Long, Track>,
        byName: Map<String, Track>,
    ): Track? {
        if (stat.localTrackId != 0L) byId[stat.localTrackId]?.let { return it }
        return byName["${stat.title}|${stat.artist}"]
    }

    private fun isForgotten(lastDay: Int?, cutoffDay: Int): Boolean =
        lastDay == null || lastDay <= cutoffDay

    /** 「换一批」优先抽没在上一批出现过的歌，池子不够才回填旧歌。 */
    private fun preferFresh(
        candidates: List<Track>,
        previousIds: Set<Long>,
        rng: Random,
    ): List<Track> {
        if (previousIds.isEmpty()) return candidates.shuffled(rng)
        val fresh = ArrayList<Track>(candidates.size)
        val old = ArrayList<Track>()
        candidates.forEach { if (it.id in previousIds) old += it else fresh += it }
        return fresh.shuffled(rng) + old.shuffled(rng)
    }

    private fun dayKeyAtOffset(nowMillis: Long, dayOffset: Int): Int {
        val cal = Calendar.getInstance()
        cal.timeInMillis = nowMillis
        cal.add(Calendar.DAY_OF_YEAR, dayOffset)
        return cal.get(Calendar.YEAR) * 10000 +
            (cal.get(Calendar.MONTH) + 1) * 100 +
            cal.get(Calendar.DAY_OF_MONTH)
    }
}
