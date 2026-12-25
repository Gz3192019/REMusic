package com.re.music.data.lyrics

import com.re.music.data.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * 播放队列歌词预取（v1.0.87，参考 YumaPlayer 的 `LyricsPreloadManager` 思路）。
 *
 * - 当前曲变化时，只预取队列后面的 [preloadCount] 首；
 * - 新切歌先取消上一次预取，避免旧曲结果回写；
 * - 内部最多 [maxConcurrency] 路并发，结果放内存 LRU，不落盘；
 * - 预取失败静默忽略，用户真正播到那首时再走正常加载。
 */
class LyricsPreloadManager(
    private val scope: CoroutineScope,
    private val loader: suspend (Track) -> List<LyricLine>,
    private val preloadCount: Int = DEFAULT_PRELOAD_COUNT,
    private val maxConcurrency: Int = DEFAULT_MAX_CONCURRENCY,
    private val cacheCapacity: Int = DEFAULT_CACHE_CAPACITY,
) {
    private val lock = Any()

    private val cache = object : LinkedHashMap<Long, List<LyricLine>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, List<LyricLine>>?): Boolean =
            size > cacheCapacity
    }

    private var job: Job? = null

    fun cached(trackId: Long): List<LyricLine>? = synchronized(lock) { cache[trackId] }

    fun put(trackId: Long, lines: List<LyricLine>) {
        if (trackId == -1L || lines.isEmpty()) return
        synchronized(lock) { cache[trackId] = lines }
    }

    fun remove(trackId: Long) {
        synchronized(lock) { cache.remove(trackId) }
    }

    fun clear() {
        synchronized(lock) { cache.clear() }
    }

    /**
     * 队列/当前曲变化时调用。只预取后面几首；同一首已在缓存或正在当前播放位则跳过。
     * 当前曲本身由播放页的加载流程负责，避免重复请求。
     */
    fun onCurrentChanged(queue: List<Track>, currentIndex: Int) {
        job?.cancel()
        if (preloadCount <= 0 || currentIndex < 0 || currentIndex >= queue.lastIndex) {
            job = null
            return
        }
        val pending = queue.subList(currentIndex + 1, queue.size)
            .take(preloadCount)
            .filter { cached(it.id) == null }
        if (pending.isEmpty()) {
            job = null
            return
        }
        job = scope.launch(Dispatchers.IO) {
            val gate = Semaphore(maxConcurrency.coerceAtLeast(1))
            coroutineScope {
                pending.forEach { track ->
                    launch {
                        gate.withPermit {
                            val lines = try {
                                loader(track)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Throwable) {
                                emptyList()
                            }
                            if (lines.isNotEmpty() && isActive) put(track.id, lines)
                        }
                    }
                }
            }
        }
    }

    fun cancel() {
        job?.cancel()
        job = null
    }

    companion object {
        const val DEFAULT_PRELOAD_COUNT = 3
        const val DEFAULT_MAX_CONCURRENCY = 2
        const val DEFAULT_CACHE_CAPACITY = 12
    }
}
