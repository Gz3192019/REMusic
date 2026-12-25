package com.re.music.data.online

import java.util.LinkedHashMap
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async

/**
 * 在线直链内存缓存（v1.0.89，借鉴 MusicFree `sourceCache.ts` 的 TTL + LRU 思路）。
 *
 * - 键：`source + id`，并预留 `quality` 位，后续接音质时不用改接口；
 * - 值：可播直链 + 过期时间；默认 20 分钟（v1.0.98 对齐智能换源规格），平台 URL 自带更短有效期时取更短值；
 * - 只存在内存，不写磁盘；列表达到上限时先清过期，再从最久未用的开始淘汰；
 * - 失败、空结果、手动强制重试的结果都不写入正缓存（失败负缓存放 StreamNegativeCache）。
 */
internal class SourceUrlCache(
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
    private val defaultTtlMs: Long = DEFAULT_TTL_MS,
    private val now: () -> Long = System::currentTimeMillis,
) {
    data class Key(val source: Source, val id: String, val quality: String = "")

    private data class Entry(val url: String, val expiresAt: Long)

    private val lock = Any()
    private val entries = LinkedHashMap<Key, Entry>(16, 0.75f, true)

    /** 清空/按源失效时递增，防止失效前发出的在途解析完成后又把旧结果写回来。 */
    private var generation: Long = 0L

    fun version(): Long = synchronized(lock) { generation }

    fun get(key: Key): String? = synchronized(lock) {
        val entry = entries[key] ?: return null
        if (now() >= entry.expiresAt) {
            entries.remove(key)
            return null
        }
        entry.url
    }

    fun put(key: Key, url: String, platformTtlMs: Long? = null) {
        if (url.isBlank()) return
        val ttl = when {
            platformTtlMs == null -> defaultTtlMs
            platformTtlMs <= 0L -> return // 平台已声明过期，不缓存
            else -> minOf(defaultTtlMs, platformTtlMs)
        }
        if (ttl <= 0L) return
        synchronized(lock) {
            entries.remove(key)
            entries[key] = Entry(url, now() + ttl)
            evictLocked()
        }
    }

    fun invalidate(key: Key) {
        synchronized(lock) {
            entries.remove(key)
            // 失效前已经在途的旧解析完成后不得再写回
            generation += 1
        }
    }

    fun invalidateSource(source: Source) {
        synchronized(lock) {
            generation += 1
            val it = entries.entries.iterator()
            while (it.hasNext()) {
                if (it.next().key.source == source) it.remove()
            }
        }
    }

    fun clear() {
        synchronized(lock) {
            generation += 1
            entries.clear()
        }
    }

    fun size(): Int = synchronized(lock) {
        pruneExpiredLocked()
        entries.size
    }

    private fun evictLocked() {
        val nowMs = now()
        val it = entries.entries.iterator()
        while (it.hasNext()) {
            if (it.next().value.expiresAt <= nowMs) it.remove()
        }
        while (entries.size > maxEntries) {
            val oldest = entries.keys.firstOrNull() ?: break
            entries.remove(oldest)
        }
    }

    private fun pruneExpiredLocked() {
        val nowMs = now()
        val it = entries.entries.iterator()
        while (it.hasNext()) {
            if (it.next().value.expiresAt <= nowMs) it.remove()
        }
    }

    companion object {
        const val DEFAULT_MAX_ENTRIES = 384
        const val DEFAULT_TTL_MS = 20L * 60L * 1000L

        fun keyOf(song: OnlineSong, quality: String = ""): Key =
            Key(source = song.source, id = song.id, quality = quality)
    }
}

/**
 * 从 URL 里显式声明的过期参数换算剩余 TTL（毫秒）。
 *
 * 只认 `expire / expires / expiry / expiration / deadline / valid_until` 这类明确字段，
 * 且值必须是 10 位以上秒级或毫秒级时间戳，避免把签名参数里的 `t=` 误当有效期。
 * 返回 null 表示平台没有声明，沿用默认 TTL；返回 <= 0 表示已经过期。
 */
internal fun urlExpiryTtlMs(url: String, nowMs: Long): Long? {
    val query = url.substringAfter('?', "").substringBefore('#')
    if (query.isEmpty()) return null
    for (part in query.split('&')) {
        val eq = part.indexOf('=')
        if (eq <= 0) continue
        val name = part.substring(0, eq).lowercase()
        if (name !in URL_EXPIRY_KEYS) continue
        val digits = part.substring(eq + 1).trim().takeWhile { it.isDigit() }
        if (digits.length < 10) continue
        val value = digits.toLongOrNull() ?: continue
        val expiresAt = when {
            value >= 1_000_000_000_000L -> value
            value >= 1_000_000_000L -> value * 1000L
            else -> continue
        }
        return expiresAt - nowMs
    }
    return null
}

private val URL_EXPIRY_KEYS = setOf(
    "expire", "expires", "expiry", "expiration", "deadline", "valid_until", "validuntil",
)

/**
 * 并发单飞（v1.0.89）：同一 key 同时只跑一次真实解析，多个调用方共享同一个结果。
 *
 * 任务放在独立的 [scope] 里执行，所以某个调用方取消只会取消自己的等待，
 * 不会把别的调用方正在等的解析一起取消。任务结束（无论成败）立即从表里移除。
 */
internal class SourceSingleFlight<T : Any>(
    private val scope: CoroutineScope,
) {
    private val inFlight = ConcurrentHashMap<SourceUrlCache.Key, Deferred<T>>()

    suspend fun run(key: SourceUrlCache.Key, block: suspend () -> T): T {
        while (true) {
            val existing = inFlight[key]
            if (existing != null) return existing.await()

            val created = scope.async(start = CoroutineStart.LAZY) { block() }
            val previous = inFlight.putIfAbsent(key, created)
            if (previous != null) {
                created.cancel()
                return previous.await()
            }
            created.invokeOnCompletion { inFlight.remove(key, created) }
            created.start()
            return created.await()
        }
    }

    /** 强制重试前忘掉映射：旧任务仍可服务已在等待的调用方，但新调用会另起一次解析。 */
    fun forget(key: SourceUrlCache.Key) {
        inFlight.remove(key)
    }

    /** 某个平台账号态变化后，忘掉该平台的在途映射（旧任务结果由 generation 拦截不写缓存）。 */
    fun forgetSource(source: Source) {
        val it = inFlight.keys.iterator()
        while (it.hasNext()) {
            if (it.next().source == source) it.remove()
        }
    }

    /** 退出登录/切账号时清掉所有在途映射（旧任务即使结束也不会写回缓存，由 generation 兜底）。 */
    fun clear() {
        inFlight.clear()
    }

    fun size(): Int = inFlight.size
}
