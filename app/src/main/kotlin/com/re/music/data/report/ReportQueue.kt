package com.re.music.data.report

import android.content.Context
import com.re.music.data.util.AtomicWrite
import com.re.music.quietly
import java.io.File
import org.json.JSONArray

/**
 * 上报队列的磁盘持久化。
 *
 * 为什么不在内存里排队就发：手机频繁进出地铁、电梯，一次发送失败如果直接丢，
 * 用户「听了一整张专辑，年度报告里一条都没有」。所以先落盘，发成功再删。
 *
 * 容量上限 [CAPACITY]：长期离线也不会把队列撑成几十兆；超出时丢**最旧**的，
 * 因为近期播放对推荐/时长的意义远大于两个月前那一条。
 * 同一首歌在同一分钟内重复入队会合并（单曲循环、拖动进度条后重播都属同一行为）。
 */
class ReportQueue(context: Context) {

    private val file = File(context.applicationContext.filesDir, FILE_NAME)

    private val lock = Any()

    fun size(): Int = synchronized(lock) { load().size }

    fun push(item: Scrobble) {
        if (!item.qualifies) return
        synchronized(lock) {
            val list = load().toMutableList()
            val dup = list.indexOfFirst {
                it.songId == item.songId &&
                    it.sourceName == item.sourceName &&
                    kotlin.math.abs(it.startedAtMs - item.startedAtMs) < DEDUPE_WINDOW_MS
            }
            if (dup >= 0) {
                // 同一次播放的两次快照（阈值一次、结束一次）保留进度更完整的那条
                val old = list[dup]
                list[dup] = if (item.playedMs >= old.playedMs) item else old
            } else {
                list += item
            }
            save(list.takeLast(CAPACITY))
        }
    }

    /** 取前 [limit] 条待发（旧的在前面，先发旧的保证顺序）。 */
    fun peek(limit: Int = BATCH): List<Scrobble> = synchronized(lock) { load().take(limit) }

    /** 发送成功后按 id 移除。 */
    fun ack(done: List<Scrobble>) {
        if (done.isEmpty()) return
        val keys = done.map { it.sourceName + "|" + it.songId + "|" + it.startedAtMs }.toSet()
        synchronized(lock) {
            save(load().filterNot { it.sourceName + "|" + it.songId + "|" + it.startedAtMs in keys })
        }
    }

    /**
     * 发送失败：把尝试次数写回去。
     * 超过 [MAX_ATTEMPTS] 的直接丢弃——有些曲目平台侧永远拒（下架/无版权），
     * 留在队头只会让后面几百条一起堵死。
     */
    fun retryFailed(failed: List<Scrobble>) {
        if (failed.isEmpty()) return
        val bump = failed.associateBy { it.sourceName + "|" + it.songId + "|" + it.startedAtMs }
        synchronized(lock) {
            save(
                load().mapNotNull { item ->
                    val hit = bump[item.sourceName + "|" + item.songId + "|" + item.startedAtMs]
                    if (hit == null) item else item.withAttempt().takeIf { it.attempts <= MAX_ATTEMPTS }
                },
            )
        }
    }

    fun clear() {
        synchronized(lock) { quietly { file.delete() } }
    }

    private companion object {
        const val FILE_NAME = "report_queue.json"
        const val CAPACITY = 300
        const val BATCH = 20
        const val MAX_ATTEMPTS = 3
        const val DEDUPE_WINDOW_MS = 60_000L
    }

    private fun load(): List<Scrobble> {
        if (!file.exists()) return emptyList()
        val raw = runCatching { file.readText() }.getOrNull() ?: return emptyList()
        if (raw.isBlank()) return emptyList()
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { Scrobble.fromJson(it) }?.let { add(it) }
            }
        }
    }

    private fun save(list: List<Scrobble>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        quietly { AtomicWrite.text(file, arr.toString()) }
    }
}
