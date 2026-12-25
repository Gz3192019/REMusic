package com.re.music.data.stat

import android.content.Context
import com.re.music.data.Track
import com.re.music.data.util.AtomicWrite
import com.re.music.data.util.DiagLog
import com.re.music.quietly
import java.io.File
import java.util.Calendar
import java.util.TimeZone
import org.json.JSONArray
import org.json.JSONObject

/**
 * 本地听歌统计（v1.0.67）：播过哪些歌、听了多久、哪天听得多。
 *
 * 只落盘到应用私有目录 `listening_stats.json`，不上传、不参与播放回传。
 * 按自然日分桶（本地时区 yyyyMMdd），每桶保存总时长、播放次数与逐曲明细；
 * 排行榜由桶内明细求和得到，单日/周/月切换只筛桶，不再重扫曲库。
 */
object ListeningStatsStore {

    data class TrackStat(
        val key: String,
        val title: String,
        val artist: String,
        val album: String,
        val coverUrl: String = "",
        val localTrackId: Long = 0L,
        val listenMs: Long = 0L,
        val plays: Int = 0,
    )

    data class NamedStat(val name: String, val listenMs: Long, val plays: Int)

    data class PeriodStats(
        val listenMs: Long = 0L,
        val plays: Int = 0,
        val activeDays: Int = 0,
        val topTracks: List<TrackStat> = emptyList(),
        val topArtists: List<NamedStat> = emptyList(),
        val topAlbums: List<NamedStat> = emptyList(),
        /** 每个自然日的听歌时长（ms），按日升序；画柱状图用。 */
        val daily: List<Pair<Int, Long>> = emptyList(),
        /** 每个自然日的播放次数，与 [daily] 同序；按次数看图表时用。 */
        val dailyPlays: List<Pair<Int, Int>> = emptyList(),
    )

    private const val FILE_NAME = "listening_stats.json"

    private const val MIN_PLAY_MS = 3_000L

    private const val KEEP_DAYS = 180

    private class DayBucket(
        val day: Int,
        var listenMs: Long = 0L,
        var plays: Int = 0,
        val tracks: MutableMap<String, TrackStat> = LinkedHashMap(),
    )

    private val days = HashMap<Int, DayBucket>()

    private var loaded = false

    private var appContext: Context? = null

    private var dirty = false

    private var lastSaveAt = 0L

    @Volatile
    var revision: Int = 0
        private set

    @Synchronized
    fun init(context: Context) {
        appContext = context.applicationContext
        if (loaded) return
        loaded = true
        val file = File(context.filesDir, FILE_NAME)
        if (!file.isFile) return
        runCatching {
            val root = JSONObject(file.readText())
            val arr = root.optJSONArray("days") ?: return@runCatching
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val day = o.optInt("day")
                if (day <= 0) continue
                val bucket = DayBucket(
                    day = day,
                    listenMs = o.optLong("listenMs"),
                    plays = o.optInt("plays"),
                )
                val tracks = o.optJSONArray("tracks")
                if (tracks != null) {
                    for (j in 0 until tracks.length()) {
                        val t = tracks.optJSONObject(j) ?: continue
                        val stat = TrackStat(
                            key = t.optString("key"),
                            title = t.optString("title"),
                            artist = t.optString("artist"),
                            album = t.optString("album"),
                            coverUrl = t.optString("coverUrl"),
                            localTrackId = t.optLong("localTrackId"),
                            listenMs = t.optLong("listenMs"),
                            plays = t.optInt("plays"),
                        )
                        if (stat.key.isNotBlank()) bucket.tracks[stat.key] = stat
                    }
                }
                days[day] = bucket
            }
            pruneLocked()
        }.onFailure {
            DiagLog.event("stats", "听歌统计读取失败：${it.javaClass.simpleName}: ${it.message ?: "无消息"}")
        }
    }

    fun recordListen(track: Track, deltaMs: Long) {
        if (deltaMs <= 0L) return
        synchronized(this) {
            val bucket = bucketOf(dayKey(System.currentTimeMillis()))
            bucket.listenMs += deltaMs
            val key = trackKey(track)
            val old = bucket.tracks[key]
            bucket.tracks[key] = TrackStat(
                key = key,
                title = track.title,
                artist = track.artist,
                album = track.album,
                coverUrl = track.coverUrl.ifBlank { track.matchedCoverUrl },
                localTrackId = if (track.id > 0L) track.id else 0L,
                listenMs = (old?.listenMs ?: 0L) + deltaMs,
                plays = old?.plays ?: 0,
            )
            touchLocked()
        }
    }

    /** 实际播放超过 [MIN_PLAY_MS] 后为这一轮会话记一次播放。 */
    fun recordPlay(track: Track) {
        synchronized(this) {
            val bucket = bucketOf(dayKey(System.currentTimeMillis()))
            bucket.plays++
            val key = trackKey(track)
            val old = bucket.tracks[key]
            bucket.tracks[key] = TrackStat(
                key = key,
                title = track.title,
                artist = track.artist,
                album = track.album,
                coverUrl = track.coverUrl.ifBlank { track.matchedCoverUrl },
                localTrackId = if (track.id > 0L) track.id else 0L,
                listenMs = old?.listenMs ?: 0L,
                plays = (old?.plays ?: 0) + 1,
            )
            touchLocked()
        }
    }

    fun maybeSave(force: Boolean = false) {
        val ctx = appContext ?: return
        val now = System.currentTimeMillis()
        var json: String? = null
        synchronized(this) {
            if (!dirty) return
            if (!force && now - lastSaveAt < 30_000L) return
            dirty = false
            lastSaveAt = now
            json = snapshotJsonLocked().json
        }
        val payload = json ?: return
        Thread {
            runCatching { AtomicWrite.text(File(ctx.filesDir, FILE_NAME), payload) }
                .onFailure { DiagLog.event("stats", "听歌统计写入失败：${it.javaClass.simpleName}") }
        }.start()
    }

    fun clear(context: Context) {
        synchronized(this) {
            days.clear()
            dirty = true
            revision++
        }
        quietly { File(context.filesDir, FILE_NAME).delete() }
    }

    /** 统计某一组自然日（yyyyMMdd key）。 */
    fun aggregate(dayKeys: Collection<Int>): PeriodStats {
        synchronized(this) {
            val buckets = if (dayKeys.isEmpty()) days.values.toList() else dayKeys.mapNotNull { days[it] }
            if (buckets.isEmpty()) return PeriodStats()
            var listen = 0L
            var plays = 0
            var activeDays = 0
            val tracks = HashMap<String, TrackStat>()
            buckets.forEach { b ->
                if (b.listenMs > 0L || b.plays > 0) activeDays++
                listen += b.listenMs
                plays += b.plays
                b.tracks.values.forEach { t ->
                    val old = tracks[t.key]
                    tracks[t.key] = if (old == null) t else t.copy(
                        listenMs = old.listenMs + t.listenMs,
                        plays = old.plays + t.plays,
                    )
                }
            }
            val topTracks = tracks.values
                .sortedWith(compareByDescending<TrackStat> { it.listenMs }.thenByDescending { it.plays }.thenBy { it.title })
                .take(50)
            val artists = aggregateBy(tracks.values) { it.artist }
            val albums = aggregateBy(tracks.values) { it.album }
            val daily = buckets.sortedBy { it.day }.map { it.day to it.listenMs }
                .let { list ->
                    // 传入的周期里没听歌的日子补 0，柱状图 X 轴才连续
                    if (dayKeys.isEmpty()) list else {
                        val byDay = list.toMap()
                        dayKeys.sorted().map { it to (byDay[it] ?: 0L) }
                    }
                }
            val playsByDay = buckets.associate { it.day to it.plays }
            val dailyPlays = daily.map { (day, _) -> day to (playsByDay[day] ?: 0) }
            return PeriodStats(
                listenMs = listen,
                plays = plays,
                activeDays = activeDays,
                topTracks = topTracks,
                topArtists = artists,
                topAlbums = albums,
                daily = daily,
                dailyPlays = dailyPlays,
            )
        }
    }

    /** 全量听得最多（曲库首页用，不含未来/过期桶）。 */
    fun allTimeTopTracks(limit: Int = 10): List<TrackStat> {
        synchronized(this) {
            val tracks = HashMap<String, TrackStat>()
            days.values.forEach { b ->
                b.tracks.values.forEach { t ->
                    val old = tracks[t.key]
                    tracks[t.key] = if (old == null) t else t.copy(
                        listenMs = old.listenMs + t.listenMs,
                        plays = old.plays + t.plays,
                    )
                }
            }
            return tracks.values
                .sortedWith(compareByDescending<TrackStat> { it.plays }.thenByDescending { it.listenMs }.thenBy { it.title })
                .take(limit)
        }
    }

    /** 最近 [dayCount] 个自然日（含今天）的常听曲目，按播放次数优先排序（首页推荐用）。 */
    fun recentTopTracks(dayCount: Int, nowMillis: Long, limit: Int = 50): List<TrackStat> {
        if (dayCount <= 0 || limit <= 0) return emptyList()
        synchronized(this) {
            val keys = recentDayKeys(nowMillis, dayCount).toHashSet()
            val tracks = HashMap<String, TrackStat>()
            days.forEach { (day, bucket) ->
                if (day !in keys) return@forEach
                bucket.tracks.values.forEach { t ->
                    val old = tracks[t.key]
                    tracks[t.key] = if (old == null) t else t.copy(
                        listenMs = old.listenMs + t.listenMs,
                        plays = old.plays + t.plays,
                    )
                }
            }
            return tracks.values
                .filter { it.plays > 0 || it.listenMs > 0L }
                .sortedWith(
                    compareByDescending<TrackStat> { it.plays }
                        .thenByDescending { it.listenMs }
                        .thenBy { it.title },
                )
                .take(limit)
        }
    }

    /** 每首歌最后一次有播放/收听记录的本地自然日 key（yyyyMMdd）；没有记录的曲目不在表里。 */
    fun lastPlayedDays(): Map<String, Int> {
        synchronized(this) {
            val out = HashMap<String, Int>()
            days.forEach { (day, bucket) ->
                bucket.tracks.forEach { (key, t) ->
                    if (t.plays <= 0 && t.listenMs <= 0L) return@forEach
                    val old = out[key]
                    if (old == null || day > old) out[key] = day
                }
            }
            return out.toMap()
        }
    }

    /** 从 [nowMillis] 往前数 [days] 个自然日（含今天）的 dayKey。 */
    fun recentDayKeys(nowMillis: Long, days: Int): List<Int> {
        if (days <= 0) return emptyList()
        val cal = Calendar.getInstance()
        cal.timeInMillis = nowMillis
        cal.set(Calendar.HOUR_OF_DAY, 12)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return (0 until days).map {
            val key = dayKey(cal.timeInMillis)
            cal.add(Calendar.DAY_OF_YEAR, -1)
            key
        }
    }

    fun hasData(): Boolean = synchronized(this) { days.values.any { it.listenMs > 0L || it.plays > 0 } }

    private data class JsonSnapshot(val json: String)

    /** 本地自然日 key：yyyyMMdd。 */
    fun dayKey(millis: Long): Int {
        val cal = Calendar.getInstance()
        cal.timeInMillis = millis
        return cal.get(Calendar.YEAR) * 10000 +
            (cal.get(Calendar.MONTH) + 1) * 100 +
            cal.get(Calendar.DAY_OF_MONTH)
    }

    /** 以周一为一周起点，返回某天所在周的 7 个 dayKey。 */
    fun weekKeys(millis: Long): List<Int> = weekKeysAt(millis, 0)

    /** 以周一为一周起点，返回相对 [millis] 所在周偏移 [weekOffset] 周的 7 个 dayKey（0=本周，-1=上周）。 */
    fun weekKeysAt(millis: Long, weekOffset: Int): List<Int> {
        val cal = Calendar.getInstance()
        cal.timeInMillis = millis
        cal.set(Calendar.HOUR_OF_DAY, 12)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        val shift = (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7 // Monday=0
        cal.add(Calendar.DAY_OF_YEAR, -shift)
        cal.add(Calendar.WEEK_OF_YEAR, weekOffset)
        return (0..6).map {
            val key = dayKey(cal.timeInMillis)
            cal.add(Calendar.DAY_OF_YEAR, 1)
            key
        }
    }

    fun monthKeys(millis: Long): List<Int> = monthKeysAt(millis, 0)

    /** 返回相对 [millis] 所在月偏移 [monthOffset] 月的全部 dayKey（0=本月，-1=上月）。 */
    fun monthKeysAt(millis: Long, monthOffset: Int): List<Int> {
        val cal = Calendar.getInstance()
        cal.timeInMillis = millis
        cal.set(Calendar.DAY_OF_MONTH, 1)
        cal.set(Calendar.HOUR_OF_DAY, 12)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        cal.add(Calendar.MONTH, monthOffset)
        val out = ArrayList<Int>()
        val month = cal.get(Calendar.MONTH)
        while (cal.get(Calendar.MONTH) == month) {
            out += dayKey(cal.timeInMillis)
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        return out
    }

    /** 周期类型：0=周，1=月，2=全部（全部返回空列表，由 aggregate 汇总所有桶）。 */
    fun periodKeys(period: Int, nowMillis: Long, offset: Int): List<Int> = when (period) {
        0 -> weekKeysAt(nowMillis, offset)
        1 -> monthKeysAt(nowMillis, offset)
        else -> emptyList()
    }

    /** 同类型的上一个周期（用于环比）：周取上一周，月取上一个月，全部返回空列表。 */
    fun previousPeriodKeys(period: Int, nowMillis: Long, offset: Int): List<Int> = when (period) {
        0 -> weekKeysAt(nowMillis, offset - 1)
        1 -> monthKeysAt(nowMillis, offset - 1)
        else -> emptyList()
    }

    /** 把 dayKey（yyyyMMdd）转成当地中午的毫秒时间戳，供 UI 格式化日期/星期。 */
    fun dayMillis(dayKey: Int): Long {
        val cal = Calendar.getInstance()
        cal.clear()
        cal.set(
            dayKey / 10000,
            (dayKey / 100) % 100 - 1,
            dayKey % 100,
            12,
            0,
            0,
        )
        return cal.timeInMillis
    }

    fun trackKey(track: Track): String = when {
        track.onlineId.isNotBlank() -> "online:${track.onlineSource}:${track.onlineId}"
        track.id != 0L -> "local:${track.id}"
        else -> "path:${track.path.ifBlank { track.title + "|" + track.artist }}"
    }

    /** 给同一首歌的会话计时用：3 秒以上才算一次播放。 */
    fun playThresholdMs(): Long = MIN_PLAY_MS

    /** 本地时区今天的 dayKey（测试与 UI 共用）。 */
    fun todayKey(): Int = dayKey(System.currentTimeMillis())

    fun localTimeZone(): TimeZone = TimeZone.getDefault()

    private fun aggregateBy(tracks: Collection<TrackStat>, key: (TrackStat) -> String): List<NamedStat> {
        val map = HashMap<String, Pair<Long, Int>>()
        tracks.forEach { t ->
            val name = key(t).ifBlank { "未知" }
            val old = map[name] ?: (0L to 0)
            map[name] = (old.first + t.listenMs) to (old.second + t.plays)
        }
        return map.map { (name, v) -> NamedStat(name, v.first, v.second) }
            .sortedWith(compareByDescending<NamedStat> { it.listenMs }.thenByDescending { it.plays })
            .take(5)
    }

    private fun bucketOf(day: Int): DayBucket =
        days.getOrPut(day) { DayBucket(day) }

    private fun touchLocked() {
        dirty = true
        revision++
    }

    private fun pruneLocked() {
        if (days.size <= KEEP_DAYS) return
        val keepFrom = days.keys.sorted().takeLast(KEEP_DAYS).firstOrNull() ?: return
        days.keys.filter { it < keepFrom }.forEach(days::remove)
    }

    private fun snapshotJsonLocked(): JsonSnapshot {
        val arr = JSONArray()
        days.values.sortedBy { it.day }.forEach { b ->
            val tracks = JSONArray()
            b.tracks.values.forEach { t ->
                tracks.put(
                    JSONObject()
                        .put("key", t.key)
                        .put("title", t.title)
                        .put("artist", t.artist)
                        .put("album", t.album)
                        .put("coverUrl", t.coverUrl)
                        .put("localTrackId", t.localTrackId)
                        .put("listenMs", t.listenMs)
                        .put("plays", t.plays),
                )
            }
            arr.put(
                JSONObject()
                    .put("day", b.day)
                    .put("listenMs", b.listenMs)
                    .put("plays", b.plays)
                    .put("tracks", tracks),
            )
        }
        return JsonSnapshot(JSONObject().put("version", 1).put("days", arr).toString())
    }
}
