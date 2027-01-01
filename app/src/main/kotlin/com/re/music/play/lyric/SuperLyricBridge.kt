package com.re.music.play.lyric

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.media3.common.Player
import com.hchen.superlyricapi.SuperLyric
import com.re.music.data.SettingsStore
import com.re.music.data.Track
import com.re.music.data.lyrics.LyricLine
import com.re.music.data.lyrics.LyricsLoader
import com.re.music.data.track.TrackOverrideStore
import com.re.music.play.PlaybackService
import com.re.music.play.TrackSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 把 REmusic 自带歌词作为原生词源推给 SuperLyric（HChenX SuperLyricX / 旧版 SuperLyric）的发布端桥接器。
 *
 * 挂载在 [PlaybackService] 上，挂在独立协程中运行（**不依赖**「超级岛歌词 / 状态栏歌词 / 桌面歌词」三个开关）：
 * - 用户开关默认关闭，存于 [SettingsStore.superLyricPushEnabled]；
 * - **一首歌只推一次整首 [com.hchen.superlyricapi.model.Lyric]**，播放进度 / 暂停 / 倍速由 SuperLyric 从 MediaSession 自行采集，
 *   不需要 250ms 轮询发帧；接收端（HyperCeiler 超级岛、状态栏歌词等）自行用时间轴外推逐字；
 * - 只通过 [com.hchen.superlyricapi.Publisher.publish] 推词，不干扰 REmusic 自带的超级岛/悬浮歌词；
 * - 切歌先清远端上一首再推新歌，无歌词 / 停止 / 关闭开关 / 服务销毁时按需 `clear()`；
 * - SuperLyric `Publisher` 接口标注 `@WorkerThread`，所有 SDK 调用一律在 `Dispatchers.IO` 执行。
 */
class SuperLyricBridge(
    context: Context,
    private val scope: CoroutineScope,
    private val playerProvider: () -> Player?,
) {

    private val appContext = context.applicationContext
    private val settings = SettingsStore(appContext)
    private val dataSource = SystemLyricDataSource(appContext)
    private val trigger = Channel<Unit>(Channel.CONFLATED)

    @Volatile
    private var started = false

    private var loopJob: Job? = null
    private var lyricJob: Job? = null

    // 跨协程共享（loopJob 与 lyricJob），统一用 lock 保护
    private val lock = Any()
    private var activeTrackKey: String? = null
    private var loadedTrackKey: String? = null
    private var loadedLines: List<LyricLine>? = null

    // 仅 loopJob 读写
    private var lastSentSignature: String? = null
    private var lastDroppedSignature: String? = null
    private var remoteLyricActive = false
    private var serviceWasAvailable = false

    private data class MainSnapshot(
        val enabled: Boolean,
        val track: Track?,
        val trackKey: String?,
        val title: String,
        val durationMs: Long,
        val playbackState: Int,
    )

    fun start() {
        if (started) return
        started = true
        loopJob = scope.launch(Dispatchers.IO) {
            while (isActive) {
                runCatching { pumpOnce() }.onFailure {
                    Log.w(TAG, "SuperLyric pump failed: ${it.message}")
                }
                withTimeoutOrNull(TICK_INTERVAL_MS) {
                    runCatching { trigger.receive() }
                }
            }
        }
    }

    /** 设置变更、外部切歌或播放器状态变化时触发立即对齐（合并重复触发）。 */
    fun refreshNow() {
        if (!started) return
        trigger.trySend(Unit)
    }

    fun stop() {
        if (!started) return
        started = false
        loopJob?.cancel()
        loopJob = null
        lyricJob?.cancel()
        lyricJob = null
        synchronized(lock) {
            activeTrackKey = null
            loadedTrackKey = null
            loadedLines = null
        }
        val shouldClear = remoteLyricActive
        remoteLyricActive = false
        if (shouldClear && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            // 独立一次性协程，避免 PlaybackService.onDestroy 紧接着 cancel serviceScope 把清理取消掉
            CoroutineScope(Dispatchers.IO + SupervisorJob()).launch {
                withTimeoutOrNull(CLEAR_TIMEOUT_MS) {
                    clearRemoteBlocking()
                }
            }
        }
    }

    private suspend fun pumpOnce() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val snap = withContext(Dispatchers.Main.immediate) { readMainSnapshot() }

        if (!snap.enabled) {
            clearTrackCache()
            if (remoteLyricActive) {
                clearRemoteBlocking()
                remoteLyricActive = false
            }
            lastSentSignature = null
            lastDroppedSignature = null
            return
        }

        val track = snap.track
        val trackKey = snap.trackKey
        val inactiveSession = snap.playbackState == Player.STATE_IDLE || snap.playbackState == Player.STATE_ENDED
        if (track == null || trackKey == null || snap.title.isBlank() || inactiveSession) {
            clearTrackCache()
            if (remoteLyricActive) {
                clearRemoteBlocking()
                remoteLyricActive = false
            }
            lastSentSignature = null
            return
        }

        val keyChanged = isTrackKeyChanged(trackKey)
        ensureLyricsJob(track, trackKey, force = keyChanged)

        // 切歌时先把上一首推过的歌词从外部撤下，避免新歌加载歌词期间外部仍显示旧词
        if (keyChanged) {
            lastSentSignature = null
            lastDroppedSignature = null
            if (remoteLyricActive) {
                clearRemoteBlocking()
                remoteLyricActive = false
            }
        }

        val lines = synchronized(lock) {
            if (loadedTrackKey == trackKey) loadedLines else null
        } ?: return // 歌词仍在后台加载

        if (lines.isEmpty()) {
            if (remoteLyricActive) {
                clearRemoteBlocking()
                remoteLyricActive = false
            }
            return
        }

        publishLines(track, trackKey, lines)
    }

    private suspend fun publishLines(track: Track, trackKey: String, lines: List<LyricLine>) {
        val available = runCatching { SuperLyric.isAvailable() }.getOrDefault(false)
        val recovered = available && !serviceWasAvailable
        serviceWasAvailable = available
        if (recovered) {
            // 服务从无到有时强制补推一次当前曲
            lastSentSignature = null
        }
        if (!available) return

        var attempt = 0
        while (attempt < MAX_PUBLISH_ATTEMPTS) {
            val current = withContext(Dispatchers.Main.immediate) {
                val p = playerProvider() ?: return@withContext null
                val t = currentTrackOf(p) ?: return@withContext null
                val tk = trackKeyOf(t)
                if (!settings.superLyricPushEnabled || tk != trackKey) return@withContext null
                val title = p.mediaMetadata.title?.toString()?.trim().orEmpty().ifBlank { t.title }
                val duration = p.duration.takeIf { it > 0L } ?: t.durationMs.takeIf { it > 0L } ?: 0L
                Triple(title, duration, p.playbackState)
            } ?: return

            val (title, durationMs, playbackState) = current
            if (title.isBlank() || playbackState == Player.STATE_IDLE || playbackState == Player.STATE_ENDED) return

            // 前两次尝试用真实时长；若遇到跨进程 MediaSession duration 偏差导致 TRACK_MISMATCH，第三次传 0 由服务端补齐
            val docDuration = if (attempt < MAX_PUBLISH_ATTEMPTS - 1) durationMs else 0L
            val lyric = SuperLyricMapper.toSuperLyric(
                id = lyricIdOf(track),
                title = title,
                artist = track.artist,
                album = track.album,
                durationMs = docDuration,
                lines = lines,
            ) ?: return

            val signature = SuperLyricMapper.dedupSignature(trackKey, lyric, docDuration)
            if (signature == lastSentSignature || signature == lastDroppedSignature) return

            val result = runCatching {
                SuperLyric.publisher().publish(lyric)
            }.onFailure {
                Log.w(TAG, "SuperLyric publish exception: ${it.message}")
            }.getOrNull()

            when {
                result == null -> attempt += 1
                else -> when (SuperLyricMapper.actionFor(result)) {
                    SuperLyricMapper.PublishAction.DONE -> {
                        lastSentSignature = signature
                        lastDroppedSignature = null
                        remoteLyricActive = true
                        return
                    }

                    SuperLyricMapper.PublishAction.DROP -> {
                        lastDroppedSignature = signature
                        Log.w(TAG, "SuperLyric publish rejected: $result")
                        return
                    }

                    SuperLyricMapper.PublishAction.RETRY -> attempt += 1
                }
            }

            if (attempt < MAX_PUBLISH_ATTEMPTS) {
                delay(SuperLyricMapper.retryDelayMs(attempt - 1))
            }
        }
    }

    private suspend fun clearRemoteBlocking() {
        runCatching {
            if (SuperLyric.isAvailable()) {
                val clearResult = SuperLyric.publisher().clear()
                Log.d(TAG, "clear remote result: $clearResult")
            }
        }.onFailure {
            Log.w(TAG, "SuperLyric clear failed: ${it.message}")
        }
        lastSentSignature = null
    }

    private fun isTrackKeyChanged(trackKey: String): Boolean = synchronized(lock) {
        activeTrackKey != trackKey
    }

    private fun clearTrackCache() {
        lyricJob?.cancel()
        lyricJob = null
        synchronized(lock) {
            activeTrackKey = null
            loadedTrackKey = null
            loadedLines = null
        }
    }

    private fun ensureLyricsJob(track: Track, trackKey: String, force: Boolean) {
        val needStart: Boolean
        synchronized(lock) {
            val changed = activeTrackKey != trackKey
            if (changed) {
                activeTrackKey = trackKey
                loadedTrackKey = null
                loadedLines = null
            }
            val stillMissing = loadedTrackKey != trackKey
            needStart = changed || force || (stillMissing && lyricJob?.isActive != true)
            if (needStart) {
                lyricJob?.cancel()
                loadedTrackKey = null
                loadedLines = null
            }
        }
        if (!needStart) return

        lyricJob = scope.launch(Dispatchers.IO) {
            val loaded = runCatching { loadFreshLyrics(track) }.getOrDefault(emptyList())
            synchronized(lock) {
                if (started && activeTrackKey == trackKey) {
                    loadedTrackKey = trackKey
                    loadedLines = loaded
                }
            }
            trigger.trySend(Unit)
        }
    }

    /** 用户自定义歌词覆盖优先；每次 track 变化重读，避免后台实例内存缓存挡住刚改过的覆盖词。 */
    private suspend fun loadFreshLyrics(track: Track): List<LyricLine> {
        val overrideText = TrackOverrideStore.lyricFor(appContext, track.id)
        if (overrideText.isNotBlank()) {
            val custom = LyricsLoader.parseText(overrideText)
            if (custom.isNotEmpty()) return custom
        }
        return dataSource.loadLyrics(track)
    }

    private fun readMainSnapshot(): MainSnapshot {
        val enabled = settings.superLyricPushEnabled
        if (!enabled) return MainSnapshot(false, null, null, "", 0L, Player.STATE_IDLE)
        val player = playerProvider() ?: return MainSnapshot(true, null, null, "", 0L, Player.STATE_IDLE)
        val track = currentTrackOf(player)
        val trackKey = track?.let(::trackKeyOf)
        val title = player.mediaMetadata.title?.toString()?.trim().orEmpty().ifBlank { track?.title.orEmpty() }
        val duration = player.duration.takeIf { it > 0L } ?: track?.durationMs?.takeIf { it > 0L } ?: 0L
        return MainSnapshot(true, track, trackKey, title, duration, player.playbackState)
    }

    private fun currentTrackOf(player: Player): Track? {
        val item = player.currentMediaItem ?: return null
        val raw = item.mediaMetadata.extras?.getString(PlaybackService.KEY_TRACK_JSON)
        return TrackSnapshot.decode(raw) ?: run {
            val md = item.mediaMetadata
            val title = md.title?.toString()?.takeIf { it.isNotBlank() } ?: return null
            Track(
                id = item.mediaId.toLongOrNull() ?: 0L,
                title = title,
                artist = md.artist?.toString().orEmpty(),
                album = md.albumTitle?.toString().orEmpty(),
                durationMs = player.duration.takeIf { it > 0L } ?: 0L,
                format = "",
                uri = item.localConfiguration?.uri?.toString().orEmpty(),
            )
        }
    }

    companion object {
        private const val TAG = "SuperLyricBridge"
        private const val TICK_INTERVAL_MS = 1_000L
        private const val CLEAR_TIMEOUT_MS = 1_200L
        private const val MAX_PUBLISH_ATTEMPTS = 3

        private fun trackKeyOf(track: Track): String =
            "${track.id}|${track.onlineId}|${track.path}"

        private fun lyricIdOf(track: Track): String =
            "remusic:${track.onlineSource}:${track.onlineId.ifBlank { track.id.toString() }}:${track.path.hashCode()}"

        /** 设置页展示用连接状态文本，内部已切后台线程与超时保护，可在 Composable 协程里直接调用。 */
        suspend fun queryStatusText(): String = withContext(Dispatchers.IO) {
            withTimeoutOrNull(1_500L) {
                runCatching { statusTextBlocking() }.getOrDefault("未检测到服务")
            } ?: "未检测到服务"
        }

        private fun statusTextBlocking(): String {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return "需 Android 8.0+"
            if (!SuperLyric.isAvailable()) {
                return "未检测到 SuperLyric"
            }
            return when (SuperLyric.status()) {
                SuperLyric.ServiceStatus.UNAVAILABLE -> "未检测到 SuperLyric"
                SuperLyric.ServiceStatus.DENIED -> "未获服务授权"
                SuperLyric.ServiceStatus.LEGACY -> "已连接 3.x 服务"
                SuperLyric.ServiceStatus.V4 -> "已连接 (API ${SuperLyric.serverApiVersion()})"
                SuperLyric.ServiceStatus.V5 -> "已连接 (API ${SuperLyric.serverApiVersion()})"
            }
        }

        /** 歌词模块推送的前置可用性检测结果。 */
        data class SuperLyricAvailability(
            val ready: Boolean,
            val statusText: String,
            val reason: String,
        )

        /**
         * 开启「推送到歌词模块」前的门禁检测（内部在 IO 线程、带超时，绝不卡主线程）。
         *
         * 前置条件：Android 8.0+ 且外部 SuperLyric 歌词服务在线（如已激活的 SuperLyricX 模块）并允许本应用接入。
         * 本桥接本身不需要 REmusic 拥有 Root 或 Shizuku 权限。
         */
        suspend fun checkAvailability(): SuperLyricAvailability = withContext(Dispatchers.IO) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
                return@withContext SuperLyricAvailability(
                    false,
                    "需 Android 8.0+",
                    "SuperLyric 协议要求 Android 8.0（API 26）及以上系统，当前系统版本过低。",
                )
            }
            val st = withTimeoutOrNull(1_800L) {
                runCatching {
                    if (!SuperLyric.isAvailable()) {
                        SuperLyric.ServiceStatus.UNAVAILABLE
                    } else {
                        SuperLyric.status()
                    }
                }.getOrDefault(SuperLyric.ServiceStatus.UNAVAILABLE)
            } ?: SuperLyric.ServiceStatus.UNAVAILABLE

            val statusText = when (st) {
                SuperLyric.ServiceStatus.UNAVAILABLE -> "未检测到 SuperLyric"
                SuperLyric.ServiceStatus.DENIED -> "未获服务授权"
                SuperLyric.ServiceStatus.LEGACY -> "已连接 3.x 服务"
                SuperLyric.ServiceStatus.V4 -> "已连接 (API ${runCatching { SuperLyric.serverApiVersion() }.getOrDefault(4)})"
                SuperLyric.ServiceStatus.V5 -> "已连接 (API ${runCatching { SuperLyric.serverApiVersion() }.getOrDefault(5)})"
            }
            val ready = st == SuperLyric.ServiceStatus.LEGACY ||
                st == SuperLyric.ServiceStatus.V4 ||
                st == SuperLyric.ServiceStatus.V5
            val reason = when {
                ready -> ""
                st == SuperLyric.ServiceStatus.DENIED ->
                    "SuperLyric 服务拒绝了本应用的歌词推送（未授权）。请在歌词模块侧将 REmusic 加入允许列表后点击「重新检测」。"
                else ->
                    "未检测到运行中的 SuperLyric 歌词服务。本功能是把歌词推送给外部歌词模块显示，需要设备已安装并激活支持 SuperLyric 的歌词模块（例如 LSPosed/Xposed 模块 SuperLyricX，或兼容 SuperLyric 服务的歌词应用），并确保该模块服务正在运行。功能本身不要求本机 Root / Shizuku 授权。"
            }
            SuperLyricAvailability(ready, statusText, reason)
        }
    }
}
