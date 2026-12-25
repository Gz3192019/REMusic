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
import com.re.music.play.dsp.SoundProfile
import com.re.music.quietly

/**
 * 播放常驻服务：ExoPlayer 活在 Service 里，UI 只是遥控器。
 *
 * 这么放的好处是切后台、锁屏、下拉通知栏都不断声；
 * media3 的 MediaSessionService 自带默认通知（专辑信息 + 上一首/播放/下一首）。
 *
 * 通知栏的两处 DIY（v0.15.49）：
 * - **小图标**：media3 默认用自带的白色音符 `media3_notification_small_icon`，
 *   在 MIUI 浅色媒体卡片上跟背景糊在一起，看着就是「右下角什么都没有」。
 *   换成 App 自己的图标（[R.drawable.ic_stat_music]，带 alpha 的多密度 PNG）。
 * - **封面**：交给 [RemusicBitmapLoader] 取图，能读本地内嵌图、复用已有磁盘缓存。
 *
 * 音效（v0.15.57）：自定义 [DefaultRenderersFactory] 把 [DspAudioProcessor] 塞进
 * [DefaultAudioSink] 的处理链 —— 解码出 PCM 之后、写 AudioTrack 之前，
 * 这是唯一能在 App 内做逐样本处理的位置。放在 Service 里的好处是后台/锁屏播放同样带音效。
 */
class PlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null

    /** 睡眠定时到点暂停（v1.0.64）：倒计时放在 Service 里，Activity 重建/退出也不丢。 */
    private val sleepHandler = Handler(Looper.getMainLooper())
    private var sleepRunnable: Runnable? = null

    // ---------- 本地听歌统计（v1.0.67） ----------
    // 放在 Service 的真实播放器侧统计：App 被划掉、锁屏后台播放也能记入。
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
    override fun onCreate() {
        super.onCreate()

        // 音效参数存在 SharedPreferences，Service 可能是被系统先拉起来的，
        // 这里自己恢复一次，避免「冷启动头几秒没音效、开了 App 才有」。
        quietly {
            val settings = SettingsStore(this)
            if (settings.soundStyleId == SoundProfile.CUSTOM_ID) {
                if (!SoundProfile.restoreTuning(settings.soundTuning)) SoundProfile.disable()
            } else {
                SoundProfile.restore(settings.soundStyleId)
            }
            if (settings.paramEqJson.isNotBlank()) {
                com.re.music.play.dsp.ParametricEqJson.decode(settings.paramEqJson)?.let { saved ->
                    SoundProfile.setParamEq(saved, smooth = false)
                }
            }
        }

        // 高解析直通（v-1.0.30）。
        //
        // 这个开关只影响「解码器交出高解析 PCM 之后」的走向，不改变解码器本身：
        // media3 的 DefaultRenderersFactory 只把 enableFloatOutput 传给 buildAudioSink，
        // 不传给 MediaCodecAudioRenderer（见 1.7.1 createRenderers / buildAudioRenderers）。
        // 所以 16 位源照旧交 16 位，`shouldUseFloatOutput` 为 false，走整数路径、音效正常；
        // 只有 24/32 位源才会进浮点路径（位深保真，但这首歌上不加载自定义处理器）。
        //
        // 关掉它就是「一律 16 位、音效优先」，适合更在意音效而不是位深的场景。
        val hiresPassthrough = SettingsStore(this).hiresPassthrough
        // 同一个 DSP 实例同时交给 AudioProcessor 链（处理 16 位）和 AudioSink 包装层
        // （处理浮点/24 位直通）。两条路互斥地生效，状态也就不会互相踩。
        val dsp = DspAudioProcessor()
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
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .build(),
                dsp,
                // 把「走没走浮点路径」一起带进去：sink 层只在浮点路径上补音效，
                // 否则直通关掉时 24 位源会被 DSP 处理两遍（EQ/限幅各两次）。
                floatOutputEnabled = enableFloatOutput,
            )
        }

        ListeningStatsStore.init(this)
        val player = ExoPlayer.Builder(this, renderers)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .build()

        // 跳过静音（v1.0.57）：Player 接口没暴露这个开关，只能建好 ExoPlayer 后设；
        // 之后用户在设置里切换时由下方 onCustomCommand 实时改写。
        player.skipSilenceEnabled = SettingsStore(this).skipSilence

        // ReplayGain 响度均衡（v1.0.58）：每条 MediaItem 的 extras 里带着扫库时读到的
        // 曲目/专辑增益（dB），切歌时取出来写进 SoundProfile；开关关闭或没有标签就是 0。
        var replayGainOn = SettingsStore(this).replayGain
        var trackGainDb = 0f
        fun syncReplayGain() {
            SoundProfile.setReplayGain(if (replayGainOn) trackGainDb else 0f)
        }
        trackGainDb = player.currentMediaItem?.mediaMetadata?.extras
            ?.getFloat(KEY_REPLAY_GAIN_DB, 0f) ?: 0f
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    startListenTick()
                } else {
                    sampleListen()
                    stopListenTick()
                    ListeningStatsStore.maybeSave(force = true)
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) {
                    sampleListen()
                    finishListenSession()
                    ListeningStatsStore.maybeSave(force = true)
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                finishListenSession()
                trackGainDb = mediaItem?.mediaMetadata?.extras
                    ?.getFloat(KEY_REPLAY_GAIN_DB, 0f) ?: 0f
                syncReplayGain()
                beginListenSession()
            }
        })
        syncReplayGain()
        beginListenSession()

        val callback = object : MediaSession.Callback {
            override fun onCustomCommand(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
                customCommand: SessionCommand,
                args: Bundle,
            ): com.google.common.util.concurrent.ListenableFuture<SessionResult> {
                if (customCommand.customAction == ACTION_SET_SKIP_SILENCE) {
                    player.skipSilenceEnabled = args.getBoolean(KEY_SKIP_SILENCE, false)
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
                if (customCommand.customAction == ACTION_SET_REPLAY_GAIN) {
                    replayGainOn = args.getBoolean(KEY_REPLAY_GAIN_ENABLED, false)
                    syncReplayGain()
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
                if (customCommand.customAction == ACTION_SET_SLEEP_TIMER) {
                    scheduleSleep(args.getLong(KEY_SLEEP_DEADLINE, 0L))
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
                return super.onCustomCommand(session, controller, customCommand, args)
            }
        }

        mediaSession = MediaSession.Builder(this, player)
            .setCallback(callback)
            .setBitmapLoader(RemusicBitmapLoader(this))
            // 点通知栏的封面/标题 → 回到 App 并直接进播放页。
            // 不设的话 media3 用的是启动意图，只会把 App 拉到前台，
            // 用户停在哪个页面就还是哪个页面（多半是曲库），点了像没反应。
            .setSessionActivity(openPlayerIntent())
            .build()

        val provider = DefaultMediaNotificationProvider.Builder(this)
            .setChannelId(CHANNEL_ID)
            .setChannelName(R.string.notification_channel_playback)
            .build()
        // 不设的话是 media3 内置的白色音符，在浅色媒体卡片上等于隐形
        provider.setSmallIcon(R.drawable.ic_stat_music)
        setMediaNotificationProvider(provider)
        // 服务被系统重建时恢复未到期的睡眠定时
        scheduleSleep(SettingsStore(this).sleepDeadlineMs)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    /**
     * 通知栏的内容意图：拉起 MainActivity，并带「直接看播放页」的标记。
     *
     * SINGLE_TOP + CLEAR_TOP：App 已在后台时复用现有实例（走 onNewIntent），
     * 不叠出第二个 MainActivity；进程被杀掉了就正常冷启动，onCreate 里同样会消费这个标记。
     * 固定 requestCode 0 + FLAG_UPDATE_CURRENT，重复创建只更新，不会攒一堆 PendingIntent。
     */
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
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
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
        private const val LISTEN_TICK_MS = 5_000L
        /** 固定频道 id：换名字等于新建频道，用户之前设过的通知偏好会丢。 */
        const val CHANNEL_ID = "remusic_playback"

        /** 设置页切换「跳过静音」时发给 Session 的自定义命令。 */
        const val ACTION_SET_SKIP_SILENCE = "com.re.music.SET_SKIP_SILENCE"
        const val KEY_SKIP_SILENCE = "enabled"

        /** 设置页切换 ReplayGain 响度均衡时发给 Session 的自定义命令。 */
        const val ACTION_SET_REPLAY_GAIN = "com.re.music.SET_REPLAY_GAIN"
        const val KEY_REPLAY_GAIN_ENABLED = "enabled"

        /** 睡眠定时（v1.0.64）：UI 下发截止时间戳，Service 负责到点暂停并清状态。 */
        const val ACTION_SET_SLEEP_TIMER = "com.re.music.SET_SLEEP_TIMER"
        const val KEY_SLEEP_DEADLINE = "deadline_ms"

        /** MediaItem extras 里携带的曲目 ReplayGain 增益（dB）。 */
        const val KEY_REPLAY_GAIN_DB = "com.re.music.RG_DB"
        /** MediaMetadata extras 里的 Track 快照（Activity/进程重建后恢复队列与在线曲目信息）。 */
        const val KEY_TRACK_JSON = "com.re.music.TRACK_JSON"
    }
}
