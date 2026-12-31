package com.re.music.play

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.re.music.MainActivity
import com.re.music.R
import com.re.music.data.SettingsStore
import com.re.music.data.Track
import com.re.music.data.stat.ListeningStatsStore
import com.re.music.play.dsp.DspAudioProcessor
import com.re.music.play.lyric.SuperLyricBridge
import com.re.music.play.lyric.SystemLyricSyncEngine
import com.re.music.play.dsp.SoundProfile
import com.re.music.quietly
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import java.util.IdentityHashMap

/**
 * 播放常驻服务：ExoPlayer 活在 Service 里，UI 只是遥控器。
 *
 * 这么放的好处是切后台、锁屏、下拉通知栏都不断声；
 * media3 的 MediaSessionService 自带默认通知（专辑信息 + 上一首/播放/下一首）。
 *
 * 通知栏的两处 DIY（v0.15.49）：
 * - **小图标**：换成 App 自己的图标（[R.drawable.ic_stat_music]，带 alpha 的多密度 PNG）。
 * - **封面**：交给 [RemusicBitmapLoader] 取图，能读本地内嵌图、复用已有磁盘缓存。
 *
 * 音效（v0.15.57）：自定义 [DefaultRenderersFactory] 把 [DspAudioProcessor] 塞进
 * [DefaultAudioSink] 的处理链，并在高解析直通路径由 [RemusicAudioSink] 原地补处理。
 *
 * 交叉淡入淡出（v1.0.122）：主备两台 ExoPlayer 各自持有**独立的 [DspAudioProcessor] 与 [CrossfadeGain]**
 * （DSP 内部滤波/延迟线状态绝不能跨流共享），交叉淡化由 [CrossfadeCoordinator] 驱动；
 * 过渡完成 promote 时通过 [MediaSession.setPlayer] 把会话切到新播放器并交接音频焦点、统计与 ReplayGain。
 */
class PlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    /** 当前绑定到 MediaSession 的活动播放器引用：Media3 1.11 起 MediaSession.getPlayer() 非主线程调用会抛异常，外部直读该引用。 */
    @Volatile private var currentActivePlayer: ExoPlayer? = null

    /** Service 主协程：供 CrossfadeCoordinator 跑轮询与延迟清场。 */
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val crossfadeGains = IdentityHashMap<ExoPlayer, CrossfadeGain>()
    private val allPlayers = LinkedHashSet<ExoPlayer>()
    private lateinit var crossfadeCoordinator: CrossfadeCoordinator
    private var systemLyricEngine: SystemLyricSyncEngine? = null
    private var superLyricBridge: SuperLyricBridge? = null
    private val extensionHost: ServiceExtensionHost by lazy { ServiceExtensionHost(this, serviceScope) { currentActivePlayer } }

    private val mediaAudioAttributes: AudioAttributes by lazy {
        AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
    }

    private var currentSkipSilence: Boolean = false
    private var replayGainOn: Boolean = false
    private var trackGainDb: Float = 0f

    /** 睡眠定时到点暂停（v1.0.64）：倒计时放在 Service 里，Activity 重建/退出也不丢。 */
    private val sleepHandler = Handler(Looper.getMainLooper())
    private var sleepRunnable: Runnable? = null

    // ---------- 本地听歌统计（v1.0.67） ----------
    // 挂在当前 MediaSession 绑定的 active 播放器上；promote 时迁移到新 active 并结算衔接。
    private val listenHandler = Handler(Looper.getMainLooper())
    private var listenTrack: Track? = null
    private var listenLastPos = 0L
    private var listenAccumMs = 0L
    private var listenCounted = false
    private val listenTick = object : Runnable {
        override fun run() {
            sampleListen()
            listenHandler.postDelayed(this, LISTEN_TICK_MS)
        }
    }

    @OptIn(UnstableApi::class)
    private val activePlayerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                startListenTick()
            } else {
                sampleListen()
                stopListenTick()
                ListeningStatsStore.maybeSave(force = true)
            }
            superLyricBridge?.refreshNow()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) {
                sampleListen()
                finishListenSession()
                ListeningStatsStore.maybeSave(force = true)
            }
            superLyricBridge?.refreshNow()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            finishListenSession()
            trackGainDb = mediaItem?.mediaMetadata?.extras
                ?.getFloat(KEY_REPLAY_GAIN_DB, 0f) ?: 0f
            syncReplayGain()
            beginListenSession()
            superLyricBridge?.refreshNow()
        }
    }

    private fun cancelSleepRunnable() {
        sleepRunnable?.let { sleepHandler.removeCallbacks(it) }
        sleepRunnable = null
    }

    private fun scheduleSleep(deadlineMs: Long) {
        cancelSleepRunnable()
        if (deadlineMs <= 0L) return
        val now = System.currentTimeMillis()
        if (deadlineMs <= now) {
            mediaSession?.player?.pause()
            val settings = SettingsStore(this)
            settings.sleepDeadlineMs = 0L
            settings.sleepPresetMinutes = 0
            return
        }
        val runnable = object : Runnable {
            override fun run() {
                sleepRunnable = null
                val latest = SettingsStore(this@PlaybackService).sleepDeadlineMs
                val t = System.currentTimeMillis()
                when {
                    latest <= 0L -> Unit
                    t >= latest -> {
                        mediaSession?.player?.pause()
                        val settings = SettingsStore(this@PlaybackService)
                        settings.sleepDeadlineMs = 0L
                        settings.sleepPresetMinutes = 0
                    }
                    else -> scheduleSleep(latest)
                }
            }
        }
        sleepRunnable = runnable
        sleepHandler.postDelayed(runnable, (deadlineMs - now).coerceAtLeast(0L))
    }

    @OptIn(UnstableApi::class)
    private fun buildExoPlayer(handleAudioFocus: Boolean, becomingNoisy: Boolean): ExoPlayer {
        val hiresPassthrough = SettingsStore(this).hiresPassthrough
        // 每个 ExoPlayer 独立的 DSP 与 CrossfadeGain：滤波/延迟线/包络状态不跨流共享
        val dsp = DspAudioProcessor()
        val gain = CrossfadeGain()
        val renderers = object : DefaultRenderersFactory(this) {
            init {
                setEnableAudioFloatOutput(hiresPassthrough)
            }

            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ): AudioSink = RemusicAudioSink(
                DefaultAudioSink.Builder(context)
                    .setAudioProcessors(arrayOf(dsp))
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioOutputPlaybackParameters(enableAudioTrackPlaybackParams)
                    .build(),
                dsp,
                floatOutputEnabled = enableFloatOutput,
                crossfadeGain = gain,
            )
        }
        val player = ExoPlayer.Builder(this, renderers)
            .setAudioAttributes(mediaAudioAttributes, handleAudioFocus)
            .setHandleAudioBecomingNoisy(becomingNoisy)
            // Media3 1.9+ 默认开启「10s 无进度播放卡死检测」（超时抛 StuckPlayerException 并触发 onPlayerError 自动重解析/跳歌）。
            // 弱网下在线流 seek 重连、本地代理拉流或交叉淡化预缓冲很容易短暂超 10s，此处调到 Int.MAX_VALUE 等效关闭，保持 1.7.1 行为；
            // 缓冲阶段卡死（默认 10 分钟）检测保留不变。注意 Builder 的 setStuck* 参数要求 > 0，不能传 0。
            .setStuckPlayingDetectionTimeoutMs(Int.MAX_VALUE)
            .setStuckPlayingNotEndingTimeoutMs(Int.MAX_VALUE)
            .build()
        player.skipSilenceEnabled = currentSkipSilence
        crossfadeGains[player] = gain
        allPlayers.add(player)
        return player
    }

    private fun syncReplayGain() {
        SoundProfile.setReplayGain(if (replayGainOn) trackGainDb else 0f)
    }

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()

        val initialSettings = SettingsStore(this)
        currentSkipSilence = initialSettings.skipSilence
        replayGainOn = initialSettings.replayGain

        // 音效参数存在 SharedPreferences，Service 可能是被系统先拉起来的，
        // 这里自己恢复一次，避免「冷启动头几秒没音效、开了 App 才有」。
        quietly {
            if (initialSettings.soundStyleId == SoundProfile.CUSTOM_ID) {
                if (!SoundProfile.restoreTuning(initialSettings.soundTuning)) SoundProfile.disable()
            } else {
                SoundProfile.restore(initialSettings.soundStyleId)
            }
            if (initialSettings.paramEqJson.isNotBlank()) {
                com.re.music.play.dsp.ParametricEqJson.decode(initialSettings.paramEqJson)?.let { saved ->
                    SoundProfile.setParamEq(saved, smooth = false)
                }
            }
        }

        ListeningStatsStore.init(this)
        val initialPlayer = buildExoPlayer(handleAudioFocus = true, becomingNoisy = true)
        currentActivePlayer = initialPlayer
        trackGainDb = initialPlayer.currentMediaItem?.mediaMetadata?.extras
            ?.getFloat(KEY_REPLAY_GAIN_DB, 0f) ?: 0f
        initialPlayer.addListener(activePlayerListener)
        syncReplayGain()
        beginListenSession()

        // 交叉淡化协调器：备播放器懒创建（handleAudioFocus=false 防止预播抢焦点挤停主播放器）
        crossfadeCoordinator = CrossfadeCoordinator(
            scope = serviceScope,
            initialPlayer = initialPlayer,
            audioAttributes = mediaAudioAttributes,
            standbyFactory = { buildExoPlayer(handleAudioFocus = false, becomingNoisy = false) },
            gainForPlayer = { crossfadeGains[it] ?: CrossfadeGain() },
            onPromote = { oldPlayer, newPlayer -> promoteSessionPlayer(oldPlayer, newPlayer) },
        )
        crossfadeCoordinator.updateSettings(
            enabled = initialSettings.crossfadeEnabled,
            fadeDurationMs = initialSettings.crossfadeDurationMs.toLong(),
        )
        crossfadeCoordinator.start()

        val callback = object : MediaSession.Callback {
            override fun onCustomCommand(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
                customCommand: SessionCommand,
                args: Bundle,
            ): com.google.common.util.concurrent.ListenableFuture<SessionResult> {
                if (customCommand.customAction == ACTION_SET_SKIP_SILENCE) {
                    currentSkipSilence = args.getBoolean(KEY_SKIP_SILENCE, false)
                    allPlayers.forEach { it.skipSilenceEnabled = currentSkipSilence }
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
                if (customCommand.customAction == ACTION_SET_REPLAY_GAIN) {
                    replayGainOn = args.getBoolean(KEY_REPLAY_GAIN_ENABLED, false)
                    syncReplayGain()
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
                if (customCommand.customAction == ACTION_SET_CROSSFADE) {
                    crossfadeCoordinator.updateSettings(
                        enabled = args.getBoolean(KEY_CROSSFADE_ENABLED, false),
                        fadeDurationMs = args.getLong(KEY_CROSSFADE_DURATION_MS, 3_000L),
                    )
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
                if (customCommand.customAction == ACTION_SET_SLEEP_TIMER) {
                    scheduleSleep(args.getLong(KEY_SLEEP_DEADLINE, 0L))
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
                return super.onCustomCommand(session, controller, customCommand, args)
            }
        }

        mediaSession = MediaSession.Builder(this, initialPlayer)
            .setCallback(callback)
            .setBitmapLoader(RemusicBitmapLoader(this))
            .setSessionActivity(openPlayerIntent())
            .build()

        val provider = DefaultMediaNotificationProvider.Builder(this)
            .setChannelId(CHANNEL_ID)
            .setChannelName(R.string.notification_channel_playback)
            .build()
        provider.setSmallIcon(R.drawable.ic_stat_music)
        setMediaNotificationProvider(IslandShareNotificationProvider(this, provider, serviceScope) { currentActivePlayer })
        scheduleSleep(SettingsStore(this).sleepDeadlineMs)
        systemLyricEngine = SystemLyricSyncEngine(this, serviceScope) { currentActivePlayer }.also { it.start() }
        superLyricBridge = SuperLyricBridge(this, serviceScope) { currentActivePlayer }.also { it.start() }
        activeInstance = this
        runCatching { extensionHost.start() }
        runCatching {
            androidx.core.content.ContextCompat.registerReceiver(
                this,
                systemLyricLocalReceiver,
                android.content.IntentFilter(ACTION_SYNC_SYSTEM_LYRIC_LOCAL),
                androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        }
    }

    /**
     * Crossfade 完成后的会话与焦点交接（必须在主线程执行）：
     * 1. 先用旧 active 位置结算旧曲统计；
     * 2. 焦点与耳机拔出响应从旧 active 交接到新 active；
     * 3. MediaSession.setPlayer 切到新播放器并迁移统计/RG 监听；
     * 4. 原地 seek 当前毫秒位置触发 discontinuity，促使 MediaSession 立即向所有 MediaController 与通知栏推送新歌 PlayerInfo。
     */
    @OptIn(UnstableApi::class)
    private fun promoteSessionPlayer(oldPlayer: ExoPlayer, newPlayer: ExoPlayer) {
        if (oldPlayer === newPlayer) return
        sampleListen()
        finishListenSession()
        oldPlayer.removeListener(activePlayerListener)
        oldPlayer.setAudioAttributes(mediaAudioAttributes, false)
        oldPlayer.setHandleAudioBecomingNoisy(false)

        mediaSession?.setPlayer(newPlayer)
        currentActivePlayer = newPlayer
        newPlayer.setAudioAttributes(mediaAudioAttributes, true)
        newPlayer.setHandleAudioBecomingNoisy(true)
        newPlayer.skipSilenceEnabled = currentSkipSilence
        newPlayer.addListener(activePlayerListener)

        trackGainDb = newPlayer.currentMediaItem?.mediaMetadata?.extras
            ?.getFloat(KEY_REPLAY_GAIN_DB, 0f) ?: 0f
        syncReplayGain()
        beginListenSession()
        startListenTickIfPlaying(newPlayer)

        quietly {
            val index = newPlayer.currentMediaItemIndex.coerceAtLeast(0)
            newPlayer.seekTo(index, newPlayer.currentPosition.coerceAtLeast(0L))
        }
    }

    private fun startListenTickIfPlaying(player: Player) {
        if (player.isPlaying) startListenTick()
    }

    private val systemLyricLocalReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context?, intent: Intent?) {
            if (intent?.action == ACTION_SYNC_SYSTEM_LYRIC_LOCAL) {
                systemLyricEngine?.refreshNow()
                superLyricBridge?.refreshNow()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_SYNC_SYSTEM_LYRIC) {
            systemLyricEngine?.refreshNow()
            superLyricBridge?.refreshNow()
        }
        return super.onStartCommand(intent, flags, startId)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    private fun openPlayerIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            action = Intent.ACTION_MAIN
            addCategory(Intent.CATEGORY_LAUNCHER)
            putExtra(MainActivity.EXTRA_OPEN_PLAYER, true)
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        return PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    /** 从最近任务划掉后，如果没有在播就把服务收掉，不常驻后台。 */
    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        sampleListen()
        finishListenSession()
        stopListenTick()
        ListeningStatsStore.maybeSave(force = true)
        cancelSleepRunnable()
        runCatching { unregisterReceiver(systemLyricLocalReceiver) }
        superLyricBridge?.stop()
        superLyricBridge = null
        systemLyricEngine?.stop()
        systemLyricEngine = null
        runCatching { extensionHost.stop() }
        if (activeInstance === this) activeInstance = null
        crossfadeCoordinator.release()
        serviceScope.cancel()
        mediaSession?.release()
        mediaSession = null
        currentActivePlayer = null
        allPlayers.forEach { runCatching { it.release() } }
        allPlayers.clear()
        crossfadeGains.clear()
        super.onDestroy()
    }

    // ---------- 本地听歌统计 ----------

    private fun beginListenSession() {
        val p = mediaSession?.player
        val item = p?.currentMediaItem
        val id = item?.mediaId?.toLongOrNull()
        val md = item?.mediaMetadata
        listenTrack = if (id != null && md != null) {
            Track(
                id = id,
                title = md.title?.toString() ?: "",
                artist = md.artist?.toString() ?: "",
                album = md.albumTitle?.toString() ?: "",
                durationMs = 0L,
                format = "",
                uri = item.localConfiguration?.uri?.toString() ?: "",
            )
        } else {
            null
        }
        listenLastPos = p?.currentPosition?.coerceAtLeast(0L) ?: 0L
        listenAccumMs = 0L
        listenCounted = false
    }

    private fun finishListenSession() {
        if (listenTrack != null) sampleListen()
        listenTrack = null
        listenLastPos = 0L
        listenAccumMs = 0L
        listenCounted = false
    }

    private fun sampleListen() {
        val track = listenTrack ?: return
        val p = mediaSession?.player ?: return
        val pos = p.currentPosition.coerceAtLeast(0L)
        val delta = pos - listenLastPos
        listenLastPos = pos
        if (delta !in 1L..(LISTEN_TICK_MS * 4)) return
        listenAccumMs += delta
        ListeningStatsStore.recordListen(track, delta)
        if (!listenCounted && listenAccumMs >= ListeningStatsStore.playThresholdMs()) {
            listenCounted = true
            ListeningStatsStore.recordPlay(track)
        }
        ListeningStatsStore.maybeSave(false)
    }

    private fun startListenTick() {
        listenHandler.removeCallbacks(listenTick)
        listenHandler.postDelayed(listenTick, LISTEN_TICK_MS)
    }

    private fun stopListenTick() {
        listenHandler.removeCallbacks(listenTick)
    }

    companion object {
        @Volatile
        internal var activeInstance: PlaybackService? = null

        /** 扩展页修改网页遥控开关后调用，立即同步监听服务生命周期。 */
        fun notifyWebRemoteChanged() {
            activeInstance?.extensionHost?.syncWebRemote()
        }

        private const val LISTEN_TICK_MS = 5_000L
        const val CHANNEL_ID = "remusic_playback"

        /** 设置页切换「跳过静音」时发给 Session 的自定义命令。 */
        const val ACTION_SET_SKIP_SILENCE = "com.re.music.SET_SKIP_SILENCE"
        const val KEY_SKIP_SILENCE = "enabled"

        /** 设置页切换 ReplayGain 响度均衡时发给 Session 的自定义命令。 */
        const val ACTION_SET_REPLAY_GAIN = "com.re.music.SET_REPLAY_GAIN"
        const val KEY_REPLAY_GAIN_ENABLED = "enabled"

        /** 交叉淡入淡出开关与时长实时下发给正在运行的播放服务。 */
        const val ACTION_SET_CROSSFADE = "com.re.music.SET_CROSSFADE"

        /** 设置页修改超级岛/状态栏歌词配置后下发，触发同步引擎立即按最新 SettingsStore 刷新。 */
        const val ACTION_SYNC_SYSTEM_LYRIC = "com.re.music.SYNC_SYSTEM_LYRIC"
        const val ACTION_SYNC_SYSTEM_LYRIC_LOCAL = "com.re.music.SYNC_SYSTEM_LYRIC_LOCAL"
        const val KEY_CROSSFADE_ENABLED = "crossfade_enabled"
        const val KEY_CROSSFADE_DURATION_MS = "crossfade_duration_ms"

        /** 睡眠定时（v1.0.64）：UI 下发截止时间戳，Service 负责到点暂停并清状态。 */
        const val ACTION_SET_SLEEP_TIMER = "com.re.music.SET_SLEEP_TIMER"
        const val KEY_SLEEP_DEADLINE = "deadline_ms"

        const val KEY_REPLAY_GAIN_DB = "com.re.music.RG_DB"
        const val KEY_TRACK_JSON = "com.re.music.TRACK_JSON"
    }
}
