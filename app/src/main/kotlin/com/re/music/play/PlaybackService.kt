package com.re.music.play

import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.re.music.R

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
 */
class PlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()

        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .build()

        mediaSession = MediaSession.Builder(this, player)
            .setBitmapLoader(RemusicBitmapLoader(this))
            .build()

        val provider = DefaultMediaNotificationProvider.Builder(this)
            .setChannelId(CHANNEL_ID)
            .setChannelName(R.string.notification_channel_playback)
            .build()
        // 不设的话是 media3 内置的白色音符，在浅色媒体卡片上等于隐形
        provider.setSmallIcon(R.drawable.ic_stat_music)
        setMediaNotificationProvider(provider)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    /** 从最近任务划掉后，如果没有在播就把服务收掉，不常驻后台。 */
    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }

    private companion object {
        /** 固定频道 id：换名字等于新建频道，用户之前设过的通知偏好会丢。 */
        const val CHANNEL_ID = "remusic_playback"
    }
}
