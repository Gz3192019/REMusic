package com.re.music.data.library
import com.re.music.data.Track

/**
 * 第 6.1 口「曲库工程化」纯 JVM 扫描模型：
 * - 增量指纹判定（dateModified + size 双指纹）；
 * - 两阶段分工（Stage 1 只查 MediaStore 列，Stage 2 只对需要项做文件头/ReplayGain 富化）；
 * - 批量合并、联网匹配触发节流、缓存落盘节流。
 * 不依赖 Android 类，便于纯 JUnit 覆盖。
 */
data class AudioFingerprint(
    val dateModified: Long,
    val size: Long,
)

data class LibraryDelta(
    val addedCount: Int,
    val modifiedCount: Int,
    val deletedCount: Int,
    val unchangedCount: Int,
)

data class TwoStageScanResult(
    val tracks: List<Track>,
    val delta: LibraryDelta,
    val quickMs: Long,
    val enrichMs: Long,
    val reusedCount: Int,
    val enrichedCount: Int,
)

enum class TrackReusePlan {
    /** 指纹未变且 ReplayGain 已读过、规则仍允许 → 整条复用，Stage 2 也不用碰文件。 */
    REUSE,

    /** 新增 / 指纹变化 / 旧缓存字段不全 / 强制全量 → 查 MediaStore 轻列并进 Stage 2。 */
    QUERY,

    /** 规则已排除（排除目录 / 最短时长）→ 直接丢弃，也不用重查。 */
    DROP,
}

/** 两个指纹是否代表同一个未改动的文件；size 任一为 0 时退化只比 dateModified。 */
fun sameAudioFile(a: AudioFingerprint, b: AudioFingerprint): Boolean {
    if (a.dateModified == 0L || b.dateModified == 0L) return false
    if (a.dateModified != b.dateModified) return false
    return a.size <= 0L || b.size <= 0L || a.size == b.size
}

fun planTrackReuse(
    prev: Track?,
    curModified: Long,
    curSize: Long,
    rulesAllow: Boolean,
    forceFull: Boolean,
): TrackReusePlan {
    if (!rulesAllow) return TrackReusePlan.DROP
    if (forceFull || prev == null) return TrackReusePlan.QUERY
    val same = sameAudioFile(
        AudioFingerprint(prev.dateModified, prev.fileSize),
        AudioFingerprint(curModified, curSize),
    )
    val complete = prev.replayGainScanned && prev.addedAt != 0L
    return if (same && complete) TrackReusePlan.REUSE else TrackReusePlan.QUERY
}

/** 统计两轮曲库的新增 / 修改 / 删除 / 未变数量（只看 MediaStore 正 id 曲目）。 */
fun computeLibraryDelta(
    current: Map<Long, AudioFingerprint>,
    previous: Map<Long, AudioFingerprint>,
): LibraryDelta {
    var added = 0
    var modified = 0
    var unchanged = 0
    for ((id, fp) in current) {
        val p = previous[id]
        when {
            p == null -> added++
            sameAudioFile(p, fp) -> unchanged++
            else -> modified++
        }
    }
    val deleted = previous.keys.count { it !in current }
    return LibraryDelta(added, modified, deleted, unchanged)
}

/** 仅在首轮扫描或确有新增/修改曲目时才触发联网封面/歌词匹配，纯删除不打扰网络。 */
fun shouldRunMetaMatchAfterScan(delta: LibraryDelta, isInitialScan: Boolean): Boolean =
    isInitialScan || delta.addedCount > 0 || delta.modifiedCount > 0

/** 未改动文件在重查轻列或强制全量后，把联网匹配结果迁移到新 Track 上，避免重匹配。 */
fun migrateMetaFields(prev: Track?, fresh: Track): Track {
    if (prev == null) return fresh
    val unchanged = sameAudioFile(
        AudioFingerprint(prev.dateModified, prev.fileSize),
        AudioFingerprint(fresh.dateModified, fresh.fileSize),
    )
    if (!unchanged) return fresh
    return fresh.copy(
        onlineId = prev.onlineId,
        onlineSource = prev.onlineSource,
        onlineExtra = prev.onlineExtra,
        onlineMediaMid = prev.onlineMediaMid,
        matchedCoverUrl = prev.matchedCoverUrl,
        matchedAlbum = prev.matchedAlbum,
        metaMatched = prev.metaMatched,
        replayGainDb = if (prev.replayGainScanned) prev.replayGainDb else fresh.replayGainDb,
        replayGainScanned = prev.replayGainScanned || fresh.replayGainScanned,
    )
}

/**
 * 批量合并到现有列表：替换已有 id（保持原位不动排序）、剔除 removedIds、新 id 追加到末尾。
 * 列表顺序完全不变且内容无变化时返回原列表引用，减少无意义重组。
 */
fun mergeTrackBatch(
    base: List<Track>,
    updates: List<Track>,
    removedIds: Set<Long> = emptySet(),
): List<Track> {
    if (updates.isEmpty() && removedIds.isEmpty()) return base
    val updateMap = HashMap<Long, Track>(updates.size * 2)
    for (u in updates) updateMap[u.id] = u
    val presentIds = HashSet<Long>(base.size * 2)
    val out = ArrayList<Track>(base.size + updates.size)
    var changed = false
    for (t in base) {
        presentIds.add(t.id)
        if (t.id in removedIds) {
            changed = true
            continue
        }
        val replacement = updateMap[t.id]
        if (replacement != null) {
            if (replacement != t) changed = true
            out.add(replacement)
            updateMap.remove(t.id)
        } else {
            out.add(t)
        }
    }
    for (u in updates) {
        if (u.id !in presentIds && u.id in updateMap) {
            out.add(u)
            updateMap.remove(u.id)
            changed = true
        }
    }
    return if (changed) out else base
}

/** 富化阶段节流落缓存：强制保存，或脏条目达到阈值，或距上次落盘超时（需有脏条目）。 */
fun shouldFlushScanCache(
    dirtyCount: Int,
    elapsedSinceFlushMs: Long,
    force: Boolean,
    batchThreshold: Int = 256,
    timeThresholdMs: Long = 8_000L,
): Boolean {
    if (force) return true
    if (dirtyCount <= 0) return false
    return dirtyCount >= batchThreshold || elapsedSinceFlushMs >= timeThresholdMs
}
