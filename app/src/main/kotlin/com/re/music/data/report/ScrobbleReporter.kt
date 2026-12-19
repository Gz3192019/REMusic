package com.re.music.data.report

import android.content.Context
import com.re.music.data.SettingsStore
import com.re.music.data.Track
import com.re.music.data.online.AccountStore
import com.re.music.data.online.Source
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 播放回传的总调度。
 *
 * 整条链路只做三件事，且都不阻塞播放：
 * 1. 播放器采样 → 够格的事件先落盘（[ReportQueue]）；
 * 2. 后台线程按平台分组发送，成功删、失败累加次数；
 * 3. 把最近一次结果写进设置，界面上能看见到底通没通。
 *
 * 三个刻意的克制：
 * - **本地曲目不上报**：`onlineSource` 为空的没有平台账号可同步，硬报就是往
 *   平台上灌一条不属于任何账号的假播放。
 * - **没登录的平台不排队**：没 Cookie 一定发不出去，留在队列里只会占空间。
 * - **失败三次丢弃**：下架/无版权的曲子平台永远拒，不能让它堵住队头。
 */
class ScrobbleReporter(
    context: Context,
    private val accounts: AccountStore,
    private val settings: SettingsStore,
) {

    private val queue = ReportQueue(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val busy = AtomicBoolean(false)

    fun pendingCount(): Int = queue.size()

    /**
     * 播放器每首曲子的「够格」快照。
     *
     * [startedAtMs] 由调用方在起播时定下来，同一首的多次快照必须传同一个值，
     * 队列靠它去重（阈值那次 + 播完那次合成一条）。
     */
    fun record(track: Track, playedMs: Long, completed: Boolean, startedAtMs: Long) {
        if (!settings.reportEnabled) return
        val source = runCatching { Source.valueOf(track.onlineSource) }.getOrNull() ?: return
        if (source == Source.PLUGIN || source == Source.GD) return
        if (track.onlineId.isBlank()) return
        if (accounts.cookie(source).isNullOrBlank()) return
        val item = Scrobble(
            sourceName = source.name,
            songId = track.onlineId,
            title = track.title,
            artist = track.artist,
            album = track.album,
            durationMs = track.durationMs,
            playedMs = playedMs,
            startedAtMs = startedAtMs,
            completed = completed,
            extra = track.onlineExtra,
        )
        if (!item.qualifies) return
        queue.push(item)
        flush()
    }

    /** 把队列里的待发内容推出去；已经在跑就直接返回，不叠加并发。 */
    fun flush() {
        if (!settings.reportEnabled) return
        if (queue.size() == 0) return
        if (!busy.compareAndSet(false, true)) return
        scope.launch {
            try {
                var rounds = 0
                while (rounds++ < MAX_ROUNDS) {
                    val batch = queue.peek()
                    if (batch.isEmpty()) break
                    var delivered = 0
                    // 逐平台结果先攒起来，一轮结束统一写一次；逐个覆盖只会剩最后一个平台（v0.15.78 修）
                    val notes = mutableListOf<String>()
                    batch.groupBy { it.source }.forEach { (source, items) ->
                        if (source == null) {
                            // 平台名解析不出来：没有任何通道能接，留着只会一直堵队头
                            queue.ack(items)
                            return@forEach
                        }
                        val channel = ReportChannels.of(source)
                        val cookie = accounts.cookie(source)
                        if (channel == null || cookie.isNullOrBlank()) {
                            // 通道没有（咪咕/脚本）或账号已退：直接丢掉，别占队头
                            queue.ack(items)
                            notes += "${source.label} 跳过"
                            return@forEach
                        }
                        val result = runCatching { channel.submit(cookie, items) }.getOrElse {
                            ChannelResult(false, it.message ?: "发送异常")
                        }
                        if (result.ok) {
                            queue.ack(items)
                            delivered += items.size
                            notes += "${source.label} 通"
                        } else {
                            queue.retryFailed(items)
                            val code = if (result.httpCode > 0) "（HTTP ${result.httpCode}）" else ""
                            notes += "${source.label} 不通$code"
                        }
                    }
                    if (notes.isNotEmpty()) {
                        settings.reportLastResult = notes.joinToString(" · ")
                        settings.reportLastAt = System.currentTimeMillis()
                    }
                    if (delivered == 0) break
                }
            } finally {
                busy.set(false)
            }
        }
    }

    /**
     * 诊断：拿真实 Cookie 发一条真实事件，把服务端原话带回来。
     *
     * [sample] 用当前正在播的那首（最真实）；没有就构造一条只用于探路的。
     * 返回的字符串直接显示给用户，不做美化。
     */
    suspend fun diagnose(source: Source, sample: Scrobble?): String = withContext(Dispatchers.IO) {
        val channel = ReportChannels.of(source) ?: return@withContext "该平台没有回传通道"
        val cookie = accounts.cookie(source)
        if (cookie.isNullOrBlank()) return@withContext "未登录 ${source.label}，先登录再诊断"
        val probe = sample?.takeIf { it.sourceName == source.name && it.songId.isNotBlank() }
            ?: Scrobble(
                sourceName = source.name,
                songId = PLACEHOLDER_ID,
                title = "连接诊断",
                artist = "",
                album = "",
                durationMs = 180_000,
                playedMs = 30_000,
                startedAtMs = System.currentTimeMillis(),
                completed = false,
            )
        val result = runCatching { channel.submit(cookie, listOf(probe)) }
            .getOrElse { ChannelResult(false, it.message ?: "发送异常") }
        val verdict = if (result.ok) "通" else "不通"
        val used = if (probe.songId == PLACEHOLDER_ID) "示例曲目（当前没有在播放）" else "《${probe.title}》"
        "$verdict｜HTTP ${result.httpCode}｜${result.detail}｜$used"
    }

    /** 界面上要展示的通道可信度。 */
    fun noteOf(source: Source): String = ReportChannels.of(source)?.note.orEmpty()

    private companion object {
        const val MAX_ROUNDS = 5

        /** 诊断用的兜底 id：只有平台完全不在意曲目时才可能成功，真实性如实告知用户。 */
        const val PLACEHOLDER_ID = "0"
    }
}
