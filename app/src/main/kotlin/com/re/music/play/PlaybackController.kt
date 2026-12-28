package com.re.music.play

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.re.music.data.SettingsStore
import com.re.music.data.Track
import com.re.music.data.online.OnlineSong
import com.re.music.data.online.Resolve
import com.re.music.data.online.Source
import com.re.music.data.report.Scrobble
import com.re.music.data.report.ScrobbleReporter
import com.re.music.data.stat.ListeningStatsStore
import com.re.music.data.util.DiagLog
import com.re.music.quietly
import java.util.concurrent.Executor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * UI 侧遥控器：连 [PlaybackService] 里的 MediaSession，把播放状态翻成 Compose State。
 *
 * 只做客户端，不带播放器本体 —— 这样锁屏、通知栏、切后台和 UI 看的是同一个播放器。
 */
class PlaybackController(private val context: Context) {

    private var controller: MediaController? = null
    // 连接中途标志：buildAsync 还没回来时又调 connect() 会建出第二个 MediaController，
    // 那个没人持有、service 也没注册，release 时 unbindService 直接抛
    // "Service not registered: ...SessionServiceConnection" 把主进程带走。
    private var connecting = false
    private val tracksById = HashMap<String, Track>()

    /**
     * 连接还没建立就收到播放/恢复请求，先存下来，连上后按原意图补做。
     * 必须区分「用户点播放」与「冷启动恢复」：前者要 play()，后者只 prepare()，
     * 否则冷启动时扫描出曲目早于控制器连接完成，就会误把恢复当成用户点播而自动外放。
     */
    private data class PendingAction(
        val tracks: List<Track>,
        val index: Int,
        val positionMs: Long = 0L,
        val autoPlay: Boolean = true,
    )
    private var pending: PendingAction? = null

    var connected by mutableStateOf(false)
        private set

    /** 音调，1.0 为原调；0.5..2.0。与倍速一起写进 PlaybackParameters。 */
    var pitch by mutableStateOf(1.0f)
        private set

    /** 淡入淡出开关：播放淡入、暂停淡出。 */
    var fadeEnabled by mutableStateOf(false)
        private set

    /** 淡入淡出时长（毫秒），四档 100/200/400/800。 */
    var fadeDurationMs by mutableStateOf(200)
        private set

    /** 切歌交叉淡入淡出开关（由 Service 双播放器实现，与起播/暂停 fade 互不冲突）。 */
    var crossfadeEnabled by mutableStateOf(SettingsStore(context).crossfadeEnabled)
        private set

    /** 交叉淡化时长（毫秒），1..8 秒，默认 3 秒。 */
    var crossfadeDurationMs by mutableStateOf(SettingsStore(context).crossfadeDurationMs)
        private set

    /** 播放器音量基准（0..1），淡入淡出围绕它渐变。 */
    private var playerVolume = 1f
    private val fadeHandler = Handler(Looper.getMainLooper())
    private var fadeRunnable: Runnable? = null

    // ---------- 播放回传采样（v0.15.76） ----------

    /** 由 AppShell 注入；为 null 等于这个功能不存在（不登录、或用户没开开关）。 */
    var reporter: ScrobbleReporter? = null

    /** 正在统计的曲目：切歌时靠它把上一首结掉，因为 listener 回调里拿不到"旧 item"。 */
    private var statTrack: Track? = null
    private var statStartedAt = 0L
    private var statPlayedMs = 0L
    private var statLastPos = 0L
    private var statReported = false

    // 本地听歌统计（v1.0.67）改由 PlaybackService 在真实播放器侧统计，
// 这样 App 被划掉/后台待机时也能记入；这里只保留报状态回传。
    private val reportHandler = Handler(Looper.getMainLooper())
    private val reportTick = object : Runnable {
        override fun run() {
            sampleReport()
            reportHandler.postDelayed(this, REPORT_INTERVAL_MS)
        }
    }

    var isPlaying by mutableStateOf(false)
        private set

    var current by mutableStateOf<Track?>(null)
        private set

    var positionMs by mutableStateOf(0L)
        private set

    var durationMs by mutableStateOf(0L)
        private set

    var hasNext by mutableStateOf(false)
        private set

    var hasPrevious by mutableStateOf(false)
        private set

    /** 当前队列（整张列表即队列），队列页与播放页的"接下来播放"都读它。 */
    var queue by mutableStateOf<List<Track>>(emptyList())
        private set

    var currentIndex by mutableStateOf(0)
        private set

    /** 随机播放开关（与循环互斥：开随机就把循环关掉，和播放引擎一致）。 */
    var shuffle by mutableStateOf(false)
        private set

    /** 0 = 关，1 = 列表循环，2 = 单曲循环。 */
    var repeatMode by mutableStateOf(0)
        private set

    /**
     * 最近一次播放器级错误（v1.0.11-lab51）。
     *
     * 以前只监听状态，ExoPlayer 打不开直链（403 / 证书 / 超时）时一声不吭：
     * 界面看着像「点了没反应」。现在把错误摊给 UI 弹一次，至少能知道是播放失败、
     * 还是解析阶段就没拿到地址。
     */
    var lastError by mutableStateOf<String?>(null)
        private set

    fun clearError() {
        lastError = null
    }

    private val mainExecutor = Executor { runnable -> Handler(Looper.getMainLooper()).post(runnable) }

    /** 播放失败自动重解析/跳过的工作协程（v1.0.64）。 */
    private val recoveryScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    /** 每首在线曲目的连续重解析次数；成功切换曲目后清零。 */
    private val retryCounts = HashMap<Long, Int>()
    /** 连续自动跳过的次数：防止整张歌单都失效时无限跳。 */
    private var consecutiveFailureSkips = 0
    private var recoveringTrackId: Long = -1L

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlayingNow: Boolean) {
            isPlaying = isPlayingNow
            if (isPlayingNow) {
                // 从通知栏 / 锁屏 / 蓝牙恢复播放时，音量可能还停在淡出的 0
                restoreVolumeIfSilent()
                startReportTick()
                // 正常出声了，重置连续失败跳过计数
                consecutiveFailureSkips = 0
            } else {
                stopReportTick()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            durationMs = controller?.duration?.coerceAtLeast(0L) ?: 0L
            // 自然播到结尾：补一条"完整播放"，平台侧才认作听完
            if (playbackState == Player.STATE_ENDED) {
                finishStat(completed = true)
            }
            refreshBorders()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            // 顺序不能反：先把上一首结掉再切状态，否则进度会记到新曲目头上
            finishStat(completed = false)
            current = mediaItem?.mediaId?.let { tracksById[it] }
            currentIndex = controller?.currentMediaItemIndex ?: 0
            positionMs = 0
            durationMs = controller?.duration?.coerceAtLeast(0L) ?: 0L
            // 重试计数只对「当前这首」有意义：切了歌就清零，否则长会话里这张表只增不减
            // （handlePlaybackFailure 的注释本来就约定「成功切换曲目后清零」，此前只在 playAll 清）
            retryCounts.clear()
            beginStat()
            refreshBorders()
        }

        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
            val detail = error.cause?.localizedMessage?.ifBlank { null }
                ?: error.localizedMessage?.ifBlank { null }
                ?: error.errorCodeName
            lastError = detail
            android.util.Log.e("REmusicPlayer", "onPlayerError: $detail", error)
            // 诊断日志：把错误码、原因类型、当前曲目一起记下来。
            // 光看 Toast 那句「Unexpected runtime error」分不出是 AudioTrack 被抢占
            // 还是直链打不开，这几项才够定位。
            com.re.music.data.util.DiagLog.event(
                "player",
                "onPlayerError code=${error.errorCodeName} detail=$detail " +
                    "cause=${error.cause?.javaClass?.simpleName ?: "null"} " +
                    "track=${current?.title ?: "-"} src=${current?.onlineSource?.ifBlank { "本地" } ?: "-"}",
            )
            handlePlaybackFailure(detail)
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            // Crossfade promote 时 MediaSession.setPlayer 切绑新播放器，不保证补发 onMediaItemTransition，
            // 原地 seek 触发 discontinuity 后在这里幂等对账；正常切歌若紧随 onMediaItemTransition，
            // 其内部 finishStat 因 statPlayedMs 已清零不会重复上报。
            val c = controller
            val item = c?.currentMediaItem
            if (c != null && item != null) {
                val idx = c.currentMediaItemIndex
                if (current?.id?.toString() != item.mediaId || idx != currentIndex) {
                    finishStat(completed = false)
                    current = tracksById[item.mediaId] ?: queue.getOrNull(idx) ?: current
                    currentIndex = idx
                    positionMs = c.currentPosition.coerceAtLeast(0L)
                    durationMs = c.duration.coerceAtLeast(0L)
                    beginStat()
                }
            }
            refreshBorders()
        }
    }

    fun connect() {
        if (controller != null || connecting) return
        connecting = true
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener(
            {
                connecting = false
                val connectedController = runCatching { future.get() }.getOrNull() ?: return@addListener
                controller = connectedController
                connectedController.addListener(listener)
                connected = true
                isPlaying = connectedController.isPlaying
                durationMs = connectedController.duration.coerceAtLeast(0L)
                restoreFromController(connectedController)
                current = connectedController.currentMediaItem?.mediaId?.let { tracksById[it] }
                if (current == null && connectedController.mediaItemCount > 0) {
                    // 控制器里已经有内容、本地却查不到 Track：快照也缺字段时的最后兜底诊断
                    com.re.music.data.util.DiagLog.event(
                        "player",
                        "连上控制器时当前曲目查不到（count=${connectedController.mediaItemCount}）",
                    )
                }
                refreshBorders()
                connectedController.playbackParameters = PlaybackParameters(speed, pitch)
                shuffle = connectedController.shuffleModeEnabled
                repeatMode = connectedController.repeatMode
                pending?.let { p ->
                    pending = null
                    // 按原始意图补做：恢复只 prepare 不播，用户点播才 play()
                    if (p.autoPlay) playAll(p.tracks, p.index)
                    else restore(p.tracks, p.index, p.positionMs)
                }
            },
            mainExecutor,
        )
    }

    /**
     * 连上已有播放服务的 MediaController 时，用 MediaItem extras 里的 Track 快照重建
     * `tracksById / queue / currentIndex`，避免 Activity 重建后界面显示「未播放」且在线曲目丢信息。
     */
    private fun restoreFromController(connectedController: MediaController) {
        if (tracksById.isNotEmpty() || connectedController.mediaItemCount <= 0) return
        val restored = ArrayList<Track>(connectedController.mediaItemCount)
        for (i in 0 until connectedController.mediaItemCount) {
            val item = runCatching { connectedController.getMediaItemAt(i) }.getOrNull() ?: continue
            val raw = item.mediaMetadata.extras?.getString(PlaybackService.KEY_TRACK_JSON)
            val track = TrackSnapshot.decode(raw) ?: item.toFallbackTrack() ?: continue
            restored += track
            tracksById[track.id.toString()] = track
        }
        if (restored.isEmpty()) return
        queue = restored
        currentIndex = connectedController.currentMediaItemIndex.coerceIn(0, restored.lastIndex)
    }

    /** 没有快照（旧版本留下的 MediaItem）时，至少用标题/歌手/uri 拼出可显示的曲目。 */
    private fun MediaItem.toFallbackTrack(): Track? {
        val trackId = mediaId.toLongOrNull() ?: return null
        val meta = mediaMetadata
        return Track(
            id = trackId,
            title = meta.title?.toString().orEmpty().ifBlank { "未知曲目" },
            artist = meta.artist?.toString().orEmpty().ifBlank { "未知歌手" },
            album = meta.albumTitle?.toString().orEmpty().ifBlank { "未知专辑" },
            durationMs = 0L,
            format = "",
            uri = localConfiguration?.uri?.toString().orEmpty(),
        )
    }

    /** 以整张列表为队列并从 [index] 起播，之前的曲目也能靠上一首回去。 */
    fun playAll(tracks: List<Track>, index: Int) {
        if (tracks.isEmpty()) return
        tracksById.clear()
        tracks.forEach { tracksById[it.id.toString()] = it }
        retryCounts.clear()
        consecutiveFailureSkips = 0
        recoveringTrackId = -1L

        val active = controller
        if (active == null) {
            pending = PendingAction(tracks, index)
            connect()
            return
        }

        val items = tracks.map(::mediaItemOf)
        active.setMediaItems(items, index.coerceIn(0, items.lastIndex), 0L)
        active.prepare()
        active.play()
        // 新队列会重置倍速与音调，这里补回来，保证"设置一次全程有效"
        active.playbackParameters = PlaybackParameters(speed, pitch)
        queue = tracks
        currentIndex = index.coerceIn(0, items.lastIndex)
    }

    /** 播放倍速，跨曲目保持。 */
    var speed: Float = 1.0f
        private set

    /** 跳过静音：通过 Session 自定义命令实时改写服务里的 ExoPlayer（Player 接口没暴露该开关）。 */
    fun setSkipSilence(enabled: Boolean) {
        val c = controller ?: return
        quietly {
            c.sendCustomCommand(
                SessionCommand(PlaybackService.ACTION_SET_SKIP_SILENCE, Bundle.EMPTY),
                Bundle().apply { putBoolean(PlaybackService.KEY_SKIP_SILENCE, enabled) },
            )
        }
    }

    /** ReplayGain 响度均衡开关：通过 Session 自定义命令实时启用/停用服务里的 DSP 增益。 */
    fun setReplayGain(enabled: Boolean) {
        val c = controller ?: return
        quietly {
            c.sendCustomCommand(
                SessionCommand(PlaybackService.ACTION_SET_REPLAY_GAIN, Bundle.EMPTY),
                Bundle().apply { putBoolean(PlaybackService.KEY_REPLAY_GAIN_ENABLED, enabled) },
            )
        }
    }

    /** 切歌交叉淡入淡出开关与时长：持久化到 SettingsStore 并实时下发给运行中的 PlaybackService。 */
    fun updateCrossfade(enabled: Boolean, durationMs: Int) {
        val duration = durationMs.coerceIn(1_000, 8_000)
        crossfadeEnabled = enabled
        crossfadeDurationMs = duration
        val store = SettingsStore(context)
        store.crossfadeEnabled = enabled
        store.crossfadeDurationMs = duration
        sendCrossfadeCommand(enabled, duration)
    }

    /** 从持久化重新对齐（例如恢复备份后再次进入音效页），若值不同则同步给服务。 */
    fun syncCrossfadeFromStore() {
        val store = SettingsStore(context)
        val enabled = store.crossfadeEnabled
        val duration = store.crossfadeDurationMs
        val changed = enabled != crossfadeEnabled || duration != crossfadeDurationMs
        crossfadeEnabled = enabled
        crossfadeDurationMs = duration
        if (changed) sendCrossfadeCommand(enabled, duration)
    }

    private fun sendCrossfadeCommand(enabled: Boolean, durationMs: Int) {
        val c = controller ?: return
        quietly {
            c.sendCustomCommand(
                SessionCommand(PlaybackService.ACTION_SET_CROSSFADE, Bundle.EMPTY),
                Bundle().apply {
                    putBoolean(PlaybackService.KEY_CROSSFADE_ENABLED, enabled)
                    putLong(PlaybackService.KEY_CROSSFADE_DURATION_MS, durationMs.toLong())
                },
            )
        }
    }

    /** 睡眠定时：传入绝对截止时间戳（0 = 关闭），由 Service 到点暂停。 */
    fun setSleepTimer(deadlineMs: Long) {
        val c = controller ?: return
        quietly {
            c.sendCustomCommand(
                SessionCommand(PlaybackService.ACTION_SET_SLEEP_TIMER, Bundle.EMPTY),
                Bundle().apply { putLong(PlaybackService.KEY_SLEEP_DEADLINE, deadlineMs) },
            )
        }
    }

    fun setSpeed(value: Float) {
        speed = value
        // setPlaybackSpeed 会把 pitch 重置成 1，所以倍速与音调必须一起写。
        controller?.playbackParameters = PlaybackParameters(speed, pitch)
    }

    /**
     * 用联网匹配得到的元数据刷新某首曲目的显示字段（封面 URL / 在线 id）。
     * 只替换 Track 副本，不碰 MediaItem、不 seek、不改变播放态——纯展示层更新。
     */
    fun applyTrackMeta(updated: Track) {
        tracksById[updated.id.toString()] = updated
        if (current?.id == updated.id) current = updated
        if (queue.any { it.id == updated.id && it != updated }) {
            queue = queue.map { if (it.id == updated.id) updated else it }
        }
        // 同步已入 MediaController 的 MediaItem 元数据：否则改了歌名/歌手后通知栏与锁屏仍显示旧名字。
        // 只改 metadata 的 replaceMediaItem 不会打断播放进度与播放状态。
        val c = controller
        if (c != null) {
            try {
                val targetId = updated.id.toString()
                for (i in 0 until c.mediaItemCount) {
                    if (c.getMediaItemAt(i).mediaId == targetId) {
                        c.replaceMediaItem(i, mediaItemOf(updated))
                    }
                }
            } catch (_: Throwable) {
            }
        }
    }

    /** 音调 0.5..2.0，1.0 还原；保留当前倍速。 */
    fun updatePitch(value: Float) {
        pitch = value.coerceIn(0.5f, 2.0f)
        controller?.playbackParameters = PlaybackParameters(speed, pitch)
    }

    /**
     * 注意淡入淡出对音量的占用：淡出结束时音量停在 0，必须有人把它还回去。
     *
     * 只靠 [togglePlay] 里的 fadeTo 是不够的 —— 用户在通知栏 / 锁屏 / 蓝牙耳机上按播放时
     * 走的是 media3 的直接 resume，不经过这里，音量就还是 0，听起来就是「按了播放但没声音」。
     * 所以真正的恢复点放在 [listener] 的 onIsPlayingChanged：只要开始播且当前不在淡入淡出中，
     * 就把音量拉回基准值。
     */
    private fun restoreVolumeIfSilent() {
        val active = controller ?: return
        if (!fadeEnabled) return
        if (fadeRunnable != null) return
        if (playerVolume > 0.001f) return
        playerVolume = 1f
        active.setVolume(1f)
    }

    fun updateFadeEnabled(on: Boolean) {
        fadeEnabled = on
        if (!on) {
            cancelFade()
            playerVolume = 1f
            controller?.setVolume(1f)
        }
    }

    fun setFadeDuration(ms: Int) {
        fadeDurationMs = ms.coerceIn(100, 800)
    }

    private fun cancelFade() {
        fadeRunnable?.let { fadeHandler.removeCallbacks(it) }
        fadeRunnable = null
    }

    /**
     * 把播放器音量在 [durationMs] 内线性拉到 [target]，[onEnd] 在到位后执行。
     * 淡出到 0 后才真正 pause，避免先停声再渐弱。
     */
    private fun fadeTo(target: Float, durationMs: Int, onEnd: (() -> Unit)? = null) {
        cancelFade()
        val start = playerVolume
        if (!fadeEnabled || durationMs <= 0 || kotlin.math.abs(start - target) < 0.001f) {
            playerVolume = target
            controller?.setVolume(target)
            onEnd?.invoke()
            return
        }
        val startTime = System.currentTimeMillis()
        val step = object : Runnable {
            override fun run() {
                val elapsed = System.currentTimeMillis() - startTime
                val frac = (elapsed.toFloat() / durationMs).coerceIn(0f, 1f)
                playerVolume = start + (target - start) * frac
                controller?.setVolume(playerVolume)
                if (frac < 1f) {
                    fadeHandler.postDelayed(this, 16L)
                } else {
                    fadeRunnable = null
                    onEnd?.invoke()
                }
            }
        }
        fadeRunnable = step
        fadeHandler.post(step)
    }

    /** 队列页点某一首：直接跳过去，不重建队列。 */
    fun jumpTo(index: Int) {
        val active = controller ?: return
        if (index !in queue.indices) return
        active.seekTo(index, 0L)
        currentIndex = index
    }

    /** 队列页移除一首；移除的是当前这首时，播放器会自己落到下一首。 */
    fun removeAt(index: Int) {
        val active = controller ?: return
        if (index !in queue.indices) return
        active.removeMediaItem(index)
        queue = queue.filterIndexed { i, _ -> i != index }
        // 下标必须回读，不能原样留着。
        //
        // 删的是「当前这首之前」的项时 media3 不会发 onMediaItemTransition，
        // 只是把 currentMediaItemIndex 左移一位；本地 currentIndex 不动的话，
        // 队列页的高亮、"N / M"、上移/下移的目标格会整体错一行。
        currentIndex = (controller?.currentMediaItemIndex ?: currentIndex)
            .coerceIn(0, queue.lastIndex.coerceAtLeast(0))
        refreshBorders()
    }

    /**
     * 队列内换位（lab32，队列页拖拽排序用）。
     * 先改本地 `queue` 让列表立刻跟手，再交给 media3 的 `moveMediaItem`；
     * 当前播放下标跟着换位走，避免拖完「正在播放」错行。
     */
    fun moveInQueue(from: Int, to: Int) {
        if (from == to) return
        if (from !in queue.indices || to !in queue.indices) return
        val list = queue.toMutableList()
        val item = list.removeAt(from)
        list.add(to, item)
        queue = list
        currentIndex = when {
            currentIndex == from -> to
            from < currentIndex && to >= currentIndex -> currentIndex - 1
            from > currentIndex && to <= currentIndex -> currentIndex + 1
            else -> currentIndex
        }
        quietly { controller?.moveMediaItem(from, to) }
    }

    fun togglePlay() {
        val active = controller ?: return
        if (active.isPlaying) {
            if (fadeEnabled) fadeTo(0f, fadeDurationMs) { active.pause() }
            else active.pause()
        } else {
            active.play()
            if (fadeEnabled) {
                playerVolume = 0f
                active.setVolume(0f)
                fadeTo(1f, fadeDurationMs)
            } else {
                playerVolume = 1f
                active.setVolume(1f)
            }
        }
    }

    /** 睡眠定时到点用这个停，不用切播放态（避免"定时到了又自己播起来"）。 */
    fun pause() {
        controller?.pause()
    }

    /** 随机 / 循环互斥：开随机就把循环关掉，和老版播放器的口径一致。 */
    fun toggleShuffle() {
        val next = !shuffle
        shuffle = next
        if (next) repeatMode = Player.REPEAT_MODE_OFF
        controller?.let {
            it.shuffleModeEnabled = next
            if (next) it.repeatMode = Player.REPEAT_MODE_OFF
        }
    }

    /** 单键三态：顺序(关) → 单曲循环 → 随机 → 顺序。播放页只留这一颗，随机/循环不再分开放。 */
    fun cyclePlayMode() {
        when {
            // 随机 → 顺序
            shuffle -> {
                shuffle = false
                controller?.shuffleModeEnabled = false
                repeatMode = Player.REPEAT_MODE_OFF
                controller?.repeatMode = Player.REPEAT_MODE_OFF
            }
            // 单曲循环 → 随机
            repeatMode == Player.REPEAT_MODE_ONE -> {
                repeatMode = Player.REPEAT_MODE_OFF
                controller?.repeatMode = Player.REPEAT_MODE_OFF
                shuffle = true
                controller?.shuffleModeEnabled = true
            }
            // 顺序 / 列表循环 → 单曲循环
            else -> {
                shuffle = false
                controller?.shuffleModeEnabled = false
                repeatMode = Player.REPEAT_MODE_ONE
                controller?.repeatMode = Player.REPEAT_MODE_ONE
            }
        }
    }

    /** 冷启动恢复上次进度：只准备不自动播，避免一进 App 就外放。 */
    fun restore(tracks: List<Track>, index: Int, positionMs: Long) {
        if (tracks.isEmpty()) return
        // 已经在播或队列已就位时绝不重建：setMediaItems + prepare 会把 playWhenReady 打回 false，
        // 表现就是"正听着突然自己暂停"。恢复只在"还没内容"的冷启动场景做一次。
        if (queue.isNotEmpty()) return
        if (controller?.playWhenReady == true) return
        tracksById.clear()
        tracks.forEach { tracksById[it.id.toString()] = it }
        val active = controller ?: run {
            // 冷启动恢复：明确标记不自动播，并带上原进度
            pending = PendingAction(tracks, index, positionMs, autoPlay = false)
            connect()
            return
        }
        val items = tracks.map(::mediaItemOf)
        val safeIndex = index.coerceIn(0, items.lastIndex)
        active.setMediaItems(items, safeIndex, positionMs.coerceAtLeast(0L))
        active.prepare()
        current = tracks[safeIndex]
        queue = tracks
        currentIndex = safeIndex
        this.positionMs = positionMs.coerceAtLeast(0L)
        refreshBorders()
    }

    fun next() {
        controller?.takeIf { it.hasNextMediaItem() }?.seekToNextMediaItem()
    }

    /**
     * 插到当前曲目后面播放（长按菜单 → 「下一首播放」，v0.15.48）。
     *
     * 之前这一项只关菜单、什么都不做。这里同时改两处：ExoPlayer 的媒体项队列
     * （插在当前 index + 1）和 UI 侧的 [queue] 列表 —— 后者是队列页/播放页读的整张列表，
     * 不同步的话界面上的"接下来播放"就少一首。
     *
     * 还没建立队列（没播过任何歌）时没有"下一首"可言，直接当一首开播。
     */
    fun playNext(track: Track) {
        val active = controller
        if (active == null || active.mediaItemCount == 0) {
            playAll(listOf(track), 0)
            return
        }
        tracksById[track.id.toString()] = track
        val itemAt = (active.currentMediaItemIndex + 1).coerceIn(0, active.mediaItemCount)
        active.addMediaItem(itemAt, mediaItemOf(track))

        val listAt = (currentIndex + 1).coerceIn(0, queue.size)
        queue = queue.toMutableList().also { it.add(listAt, track) }
        refreshBorders()
    }

    /**
     * 往队列尾部追加曲目（v0.15.50）。
     *
     * 在线歌单不能一次性把整单解析完再播（一张 200 首的歌单要等十几秒），
     * 所以先播点中的那首，剩下的解析出一首追加一首，「下一首」按钮立刻就能用。
     *
     * 已经在队列里的 id 直接跳过，避免用户来回点同一首把队列撑出一堆重复项。
     */
    fun appendToQueue(tracks: List<Track>) {
        val active = controller
        if (active == null) {
            // 控制器还没连上（刚冷启动就点歌单）：挂到 pending 上，连上后一起进队列，
            // 否则这批预热就白解析了，「下一首」又没有
            pending = pending?.let { p -> p.copy(tracks = p.tracks + tracks) }
            return
        }
        val existing = queue.mapTo(HashSet()) { it.id }
        val fresh = tracks.filter { it.id !in existing }
        if (fresh.isEmpty()) return
        fresh.forEach { tracksById[it.id.toString()] = it }
        active.addMediaItems(fresh.map(::mediaItemOf))
        queue = queue + fresh
        refreshBorders()
    }

    /**
     * 把曲目插到队列**最前面**（在线列表的「上一首」预取，v0.15.55）。
     *
     * 语义是「插队首」而不是「插到当前曲目前一位」：调用方按 index-1、index-2 … 的顺序
     * 逐条调用，每次插到 0 号位，最终队列才和列表顺序一致。若插「当前前一位」，
     * 第二次插进来的会跑到第一次前面，顺序就反了。
     *
     * 插在当前位置之前，ExoPlayer 会顺带把 currentMediaItemIndex 往后挪，所以要回读一次。
     */
    fun prependToQueue(track: Track) {
        val active = controller
        if (active == null) {
            // 控制器还没连上：并进 pending。
            // 以前这里直接 playAll(listOf(track))，会把「用户点的那首」的整条队列
            // 换成这条预取来的上一首 —— 冷启动进在线歌单点歌时，队列会莫名只剩一首。
            pending = pending?.let { p ->
                if (p.tracks.any { it.id == track.id }) {
                    p
                } else {
                    // 插到队首，被播的那首下标跟着 +1
                    p.copy(tracks = listOf(track) + p.tracks, index = p.index + 1)
                }
            }
            return
        }
        if (active.mediaItemCount == 0) {
            playAll(listOf(track), 0)
            return
        }
        if (queue.any { it.id == track.id }) return
        tracksById[track.id.toString()] = track
        active.addMediaItem(0, mediaItemOf(track))
        queue = listOf(track) + queue
        currentIndex = active.currentMediaItemIndex
        refreshBorders()
    }

    fun previous() {
        controller?.takeIf { it.hasPreviousMediaItem() }?.seekToPreviousMediaItem()
    }

    fun seekTo(ms: Long) {
        controller?.seekTo(ms)
        positionMs = ms
    }

    /** UI 每 500ms 回填一次进度。 */
    fun syncProgress() {
        positionMs = controller?.currentPosition?.coerceAtLeast(0L) ?: 0L
        if (durationMs <= 0L) {
            durationMs = controller?.duration?.coerceAtLeast(0L) ?: 0L
        }
    }

    fun release() {
        cancelFade()
        recoveryScope.cancel()
        finishStat(completed = false)
        stopReportTick()
        connecting = false
        controller?.removeListener(listener)
        // MediaController.release() 是异步的：service 连接已经被系统回收时，
        // 它内部的 unbindService 会抛 IllegalArgumentException，且抛在主线程 Handler 上，
        // 应用层 try/catch 直接失效。这里包一层，不让它把进程带走。
        quietly { controller?.release() }
        controller = null
        connected = false
    }

    // ---------- 播放回传采样 ----------

    private fun beginStat() {
        statTrack = current
        statStartedAt = System.currentTimeMillis()
        statPlayedMs = 0L
        statLastPos = controller?.currentPosition?.coerceAtLeast(0L) ?: 0L
        statReported = false
    }

    /**
     * 结束当前这首的统计并交给上报器。
     *
     * 未达阈值的事件由 [ScrobbleReporter.record] 内部丢掉，这里不做二次判断——
     * 判定规则只写一处，避免两边口径漂移。
     */
    private fun finishStat(completed: Boolean) {
        val track = statTrack ?: return
        statTrack = null
        if (statPlayedMs > 0L) {
            reporter?.record(track, statPlayedMs, completed, statStartedAt)
        }
        statPlayedMs = 0L
        statReported = false
    }

    /**
     * 每 5 秒采一次进度。
     *
     * `playedMs` 用采样差累加而不是直接读 position：拖动进度条产生的跳变会伪造出
     * 几十秒"听歌时长"，那既污染平台统计，也不是用户真实做过的事。
     * 只接受 1..4×采样间隔 的正向增量（2 倍速时最大约 2×，留一倍余量）。
     */
    private fun sampleReport() {
        val track = current
        if (track == null || track.onlineId.isBlank()) {
            statTrack = null
            return
        }
        if (statTrack?.id != track.id) {
            // 恢复播放等路径可能没走到 transition，这里补一次开场
            finishStat(completed = false)
            beginStat()
        }
        val pos = controller?.currentPosition ?: return
        val delta = pos - statLastPos
        if (delta in 1..(REPORT_INTERVAL_MS * 4)) statPlayedMs += delta
        statLastPos = pos

        if (statReported) return
        val enough = statPlayedMs >= Scrobble.MIN_PLAY_MS ||
            (track.durationMs > 0 && statPlayedMs * 2 >= track.durationMs)
        if (enough) {
            statReported = true
            reporter?.record(track, statPlayedMs, false, statStartedAt)
        }
    }

    private fun startReportTick() {
        if (reporter == null) return
        reportHandler.removeCallbacks(reportTick)
        reportHandler.postDelayed(reportTick, REPORT_INTERVAL_MS)
    }

    private fun stopReportTick() {
        reportHandler.removeCallbacks(reportTick)
    }

    private fun refreshBorders() {
        hasNext = controller?.hasNextMediaItem() ?: false
        hasPrevious = controller?.hasPreviousMediaItem() ?: false
    }

    /**
     * 播放器出错后的自愈（v1.0.64）：
     * - 在线曲目：最多重新解析直链 2 次，替换当前 MediaItem 并从断点继续；
     * - 仍失败或本地曲目：还有下一首就自动跳过，连续跳 3 首后停下把原因交给 UI。
     */
    private fun handlePlaybackFailure(detail: String) {
        val track = current ?: return
        if (track.onlineId.isBlank()) return
        if (recoveringTrackId == track.id) return
        val tries = retryCounts[track.id] ?: 0
        if (tries >= MAX_RECONNECT_ATTEMPTS) {
            skipAfterFailure(detail)
            return
        }
        retryCounts[track.id] = tries + 1
        recoveringTrackId = track.id
        val index = currentIndex
        val resumePos = controller?.currentPosition?.coerceAtLeast(0L) ?: positionMs
        recoveryScope.launch {
            val song = songOf(track)
            val outcome = withContext(Dispatchers.IO) {
                // v1.0.89：播放失败说明旧直链可能过期，强制绕过并失效缓存重新解析
                runCatching { Resolve.attempt(song, force = true) }.getOrNull()
            }
            recoveringTrackId = -1L
            if (current?.id != track.id) return@launch
            val url = outcome?.url
            if (!url.isNullOrBlank()) {
                // v1.0.98：跨源换源成功后同步更新 format 里的来源标签，信息面板/动作面板立即反映真实来源
                val updated = track.copy(
                    uri = url,
                    format = outcome.actualSource?.let { "在线 · ${it.label}" } ?: track.format,
                )
                tracksById[updated.id.toString()] = updated
                queue = queue.toMutableList().also { list ->
                    val at = list.indexOfFirst { it.id == updated.id }
                    if (at >= 0) list[at] = updated
                }
                current = updated
                val c = controller
                if (c != null && index == c.currentMediaItemIndex) {
                    val at = if (resumePos > 0L) resumePos else c.currentPosition.coerceAtLeast(0L)
                    runCatching {
                        c.replaceMediaItem(index, mediaItemOf(updated))
                        c.seekTo(index, at)
                        c.prepare()
                        c.play()
                    }.onFailure {
                        lastError = detail
                    }
                }
            } else {
                skipAfterFailure(detail)
            }
        }
    }

    private fun skipAfterFailure(detail: String) {
        val c = controller ?: return
        if (consecutiveFailureSkips >= MAX_FAILURE_SKIPS || !c.hasNextMediaItem()) {
            lastError = detail
            return
        }
        consecutiveFailureSkips++
        lastError = "播放失败，已自动跳到下一首"
        runCatching {
                    c.seekToNextMediaItem()
                    c.prepare()
                    c.play()
                }.onFailure { lastError = detail }
    }

    private fun songOf(track: Track): OnlineSong = OnlineSong(
        source = runCatching { Source.valueOf(track.onlineSource) }.getOrDefault(Source.NETEASE),
        id = track.onlineId,
        title = track.title,
        artist = track.artist,
        album = track.album,
        durationMs = track.durationMs,
        extra = track.onlineExtra,
        coverUrl = track.coverUrl,
        mediaMid = track.onlineMediaMid,
    )

    private fun mediaItemOf(track: Track): MediaItem =
        MediaItem.Builder()
            .setMediaId(track.id.toString())
            .setUri(track.uri)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(track.title)
                    .setArtist(track.artist)
                    .setAlbumTitle(track.album)
                    // 通知栏/锁屏封面：不带这个字段，media3 就画一块白底
                    .setArtworkUri(NotificationArtwork.uriOf(track))
                    // ReplayGain：曲目增益随 MediaItem 带到 PlaybackService，切歌时直接生效
                    .setExtras(
                        Bundle().apply {
                            val db = if (track.replayGainDb.isFinite()) track.replayGainDb else 0f
                            putFloat(PlaybackService.KEY_REPLAY_GAIN_DB, db)
                            putString(PlaybackService.KEY_TRACK_JSON, TrackSnapshot.encode(track))
                        },
                    )
                    .build(),
            )
            .build()

    private companion object {
        /** 回传采样间隔：5 秒足够算准听歌时长，又不至于让主线程 Handler 太吵。 */
        const val REPORT_INTERVAL_MS = 5_000L

        /** 在线曲目播放失败后最多重新解析直链的次数。 */
        const val MAX_RECONNECT_ATTEMPTS = 2

        /** 连续自动跳过最多几首，防止整张歌单失效时一直跳。 */
        const val MAX_FAILURE_SKIPS = 3
    }
}

/**
 * 批量「下一首播放 / 插到队首」：把整批按逆序逐个 [PlaybackController.prependToQueue]，
 * 保证最终播放顺序与传入列表顺序一致（替代各页面重复写的 `list.asReversed().forEach(...)`）。
 */
fun PlaybackController.prependAll(tracks: List<Track>) {
    tracks.asReversed().forEach { prependToQueue(it) }
}
