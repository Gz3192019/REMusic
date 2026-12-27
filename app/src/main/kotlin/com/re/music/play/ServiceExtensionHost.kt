package com.re.music.play

import androidx.core.content.edit
import android.content.Context
import android.os.SystemClock
import androidx.media3.common.Player
import com.re.music.data.SettingsStore
import com.re.music.data.lastfm.LastFmClient
import com.re.music.data.lastfm.LastFmModel
import com.re.music.play.web.WebRemoteModel
import com.re.music.play.web.WebRemoteServer
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * 挂在 [PlaybackService] 生命周期内的扩展后台宿主（第 10 口）：
 * 把 Last.fm 计时上报与局域网网页遥控从 UI 生命周期解耦——即使 App 界面被划掉，只要后台播放还在继续，
 * Last.fm 仍会正常记录；网页遥控也能在纯听歌时供局域网设备使用。
 */
class ServiceExtensionHost(
    private val service: PlaybackService,
    private val scope: CoroutineScope,
    private val playerProvider: () -> Player?,
) {
    private var lastFmJob: Job? = null
    private var webRemote: WebRemoteServer? = null
    private val lastFmClient by lazy { LastFmClient(service) }
    private val lastFmAcc = LastFmModel.ScrobbleAccumulator()
    private var tickCount = 0

    fun start() {
        com.re.music.data.musicfree.MfRuntime.attachAppContext(service)
        startLastFmLoop()
        syncWebRemote()
    }

    fun stop() {
        lastFmJob?.cancel()
        lastFmJob = null
        runCatching { webRemote?.stop() }
        webRemote = null
    }

    private fun startLastFmLoop() {
        if (lastFmJob != null) return
        lastFmJob = scope.launch(Dispatchers.Main) {
            while (isActive) {
                runCatching { sampleLastFmOnce() }
                tickCount++
                if (tickCount % 6 == 0 && lastFmClient.enabled && lastFmClient.isReady) {
                    scope.launch(Dispatchers.IO) { runCatching { lastFmClient.retryPending(8) } }
                }
                delay(5_000L)
            }
        }
    }

    private fun sampleLastFmOnce() {
        if (!lastFmClient.enabled || !lastFmClient.isReady) return
        val p = playerProvider() ?: return
        val mi = p.currentMediaItem ?: return
        val snap = TrackSnapshot.decode(mi.mediaMetadata.extras?.getString(PlaybackService.KEY_TRACK_JSON))
        val title = snap?.title ?: mi.mediaMetadata.title?.toString().orEmpty()
        val artist = snap?.artist ?: mi.mediaMetadata.artist?.toString().orEmpty()
        val album = snap?.album ?: mi.mediaMetadata.albumTitle?.toString().orEmpty()
        val format = snap?.format ?: ""
        if (title.isBlank() || format == "RADIO" || artist.isBlank()) return
        val durMs = (p.duration.takeIf { it > 0L } ?: (snap?.durationMs ?: 0L))
        val key = "${snap?.id ?: mi.mediaId}|$title|$artist"
        val sig = lastFmAcc.sample(
            key, p.isPlaying, durMs,
            SystemClock.elapsedRealtime(), System.currentTimeMillis(),
        ) ?: return
        scope.launch(Dispatchers.IO) {
            when (sig) {
                is LastFmModel.Signal.NowPlaying -> lastFmClient.reportNowPlaying(title, artist, album)
                is LastFmModel.Signal.Scrobble -> lastFmClient.reportScrobble(title, artist, album, sig.timestampSec)
            }
        }
    }

    fun webRemoteToken(): String {
        val prefs = service.getSharedPreferences("web_remote_prefs", Context.MODE_PRIVATE)
        var token = prefs.getString("token", "") ?: ""
        if (token.isBlank()) {
            token = UUID.randomUUID().toString().replace("-", "").take(12)
            prefs.edit { putString("token", token) }
        }
        return token
    }

    fun syncWebRemote() {
        val enabled = SettingsStore(service).webRemoteEnabled
        if (!enabled) {
            runCatching { webRemote?.stop() }
            webRemote = null
            activeWebUrl.value = null
            return
        }
        val existing = webRemote
        if (existing != null && existing.isRunning) {
            activeWebUrl.value = buildAccessUrl(existing.boundPort)
            return
        }
        runCatching { existing?.stop() }
        val token = webRemoteToken()
        val server = WebRemoteServer(
            service = service,
            token = token,
            onCommand = { cmd, value -> handleWebCommand(cmd, value) },
            stateProvider = { buildWebState() },
        )
        val started = server.start(WebRemoteModel.DEFAULT_PORT)
        if (started) {
            webRemote = server
            activeWebUrl.value = buildAccessUrl(server.boundPort)
        } else {
            runCatching { server.stop() }
            activeWebUrl.value = null
        }
    }

    private fun buildAccessUrl(port: Int): String? {
        val ips = WebRemoteServer.localIpv4Addresses()
        val ip = ips.firstOrNull() ?: return null
        return "http://$ip:$port/?token=${webRemoteToken()}"
    }

    private fun handleWebCommand(cmd: String, value: Long) {
        val p = playerProvider() ?: return
        when (cmd) {
            "toggle" -> if (p.isPlaying) p.pause() else p.play()
            "play" -> p.play()
            "pause" -> p.pause()
            "next" -> p.seekToNextMediaItem()
            "prev" -> p.seekToPreviousMediaItem()
            "seek" -> p.seekTo(value.coerceAtLeast(0L))
            "jump" -> if (p.mediaItemCount > 0) {
                val idx = value.toInt().coerceIn(0, p.mediaItemCount - 1)
                p.seekToDefaultPosition(idx)
            }
        }
    }

    private fun buildWebState(): String {
        val p = playerProvider()
        if (p == null || p.mediaItemCount == 0 || p.currentMediaItem == null) {
            return WebRemoteModel.stateJson(false, "", "", false, 0L, 0L, emptyList(), -1)
        }
        val mi = p.currentMediaItem
        val snap = TrackSnapshot.decode(mi?.mediaMetadata?.extras?.getString(PlaybackService.KEY_TRACK_JSON))
        val title = snap?.title ?: mi?.mediaMetadata?.title?.toString().orEmpty()
        val artist = snap?.artist ?: mi?.mediaMetadata?.artist?.toString().orEmpty()
        val dur = (p.duration.takeIf { it > 0L } ?: (snap?.durationMs ?: 0L)).coerceAtLeast(0L)
        val pos = p.currentPosition.coerceAtLeast(0L)
        val limit = p.mediaItemCount.coerceAtMost(200)
        val queue = ArrayList<String>(limit)
        for (i in 0 until limit) {
            val item = p.getMediaItemAt(i)
            val t = item.mediaMetadata.title?.toString().orEmpty()
            queue.add(t.ifBlank { item.mediaId })
        }
        return WebRemoteModel.stateJson(true, title, artist, p.isPlaying, pos, dur, queue, p.currentMediaItemIndex)
    }

    companion object {
        /** 当前服务正在监听的完整访问 URL（含 token），供扩展页展示与生成二维码；未监听为 null。 */
        val activeWebUrl = androidx.compose.runtime.mutableStateOf<String?>(null)
    }
}
