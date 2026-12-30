package com.re.music.play

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import com.re.music.data.SettingsStore
import com.re.music.data.online.OnlineSearch
import com.re.music.data.online.Source
import com.re.music.data.share.IslandShareModel
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 包装现有媒体通知 Provider：在原通知基础上附加超级岛拖拽分享参数 `miui.focus.param.media`，
 * 不改变原有布局 / 按钮 / 封面 / 进度条，也不触碰超级岛歌词使用的 `miui.focus.param`。
 */
@OptIn(UnstableApi::class)
class IslandShareNotificationProvider(
    private val appContext: Context,
    private val delegate: DefaultMediaNotificationProvider,
    private val scope: CoroutineScope,
    private val playerProvider: () -> Player?,
) : MediaNotification.Provider {

    @Volatile
    private var lastNotification: MediaNotification? = null

    /** 匹配到的网易云兜底链接缓存（key = 曲目标识，value = 链接或 "" 表示匹配不到避免反复搜）。 */
    private val linkCache = ConcurrentHashMap<String, String>()
    private val searching = ConcurrentHashMap.newKeySet<String>()

    override fun createNotification(
        mediaSession: MediaSession,
        customLayout: ImmutableList<CommandButton>,
        actionFactory: MediaNotification.ActionFactory,
        onNotificationChangedCallback: MediaNotification.Provider.Callback,
    ): MediaNotification {
        val created = delegate.createNotification(
            mediaSession,
            customLayout,
            actionFactory,
            onNotificationChangedCallback,
        )
        decorate(created.notification)
        lastNotification = created
        return created
    }

    private fun decorate(notification: Notification) {
        runCatching {
            if (!SettingsStore(appContext).islandShareEnabled) {
                notification.extras.remove(IslandShareModel.EXTRA_ISLAND_MEDIA)
                return
            }
            val extras = playerProvider()?.currentMediaItem?.mediaMetadata?.extras
            val track = TrackSnapshot.decode(extras?.getString(PlaybackService.KEY_TRACK_JSON))
            val title = track?.title ?: playerProvider()?.currentMediaItem?.mediaMetadata?.title?.toString().orEmpty()
            val artist = track?.artist ?: playerProvider()?.currentMediaItem?.mediaMetadata?.artist?.toString().orEmpty()
            if (title.isBlank() || track?.format == "RADIO") {
                notification.extras.remove(IslandShareModel.EXTRA_ISLAND_MEDIA)
                return
            }

            val direct = track?.let { IslandShareModel.directLink(it.onlineId, it.onlineSource, it.onlineMediaMid) }
            if (!direct.isNullOrBlank()) {
                notification.extras.putString(
                    IslandShareModel.EXTRA_ISLAND_MEDIA,
                    IslandShareModel.buildIslandParam(title, artist, direct),
                )
                return
            }

            val cacheKey = "${track?.onlineSource ?: "local"}|${track?.onlineId.orEmpty()}|$title|$artist"
            val cached = linkCache[cacheKey]
            if (cached != null) {
                if (cached.isNotBlank()) {
                    notification.extras.putString(
                        IslandShareModel.EXTRA_ISLAND_MEDIA,
                        IslandShareModel.buildIslandParam(title, artist, cached),
                    )
                } else {
                    notification.extras.remove(IslandShareModel.EXTRA_ISLAND_MEDIA)
                }
                return
            }

            // 本地歌或其它平台：先不挂拖拽分享数据，后台去网易云匹配，命中后再原地静默刷新媒体通知
            notification.extras.remove(IslandShareModel.EXTRA_ISLAND_MEDIA)
            if (searching.add(cacheKey)) {
                scope.launch(Dispatchers.IO) {
                    val link = runCatching {
                        val results = OnlineSearch.search(Source.NETEASE, "$title $artist", limit = 5)
                        IslandShareModel.pickNeteaseMatch(
                            title, artist,
                            results.map { Triple(it.id, it.title, it.artist) },
                        )
                    }.getOrNull().orEmpty()
                    if (linkCache.size > 512) linkCache.clear()
                    linkCache[cacheKey] = link
                    searching.remove(cacheKey)
                    val latest = lastNotification
                    if (latest != null && link.isNotBlank()) {
                        withContext(Dispatchers.Main) {
                            runCatching {
                                // 确保仍在展示当前曲目对应通知才更新，避免跨曲覆盖错卡片
                                val nowTitle = playerProvider()?.currentMediaItem?.mediaMetadata?.title?.toString().orEmpty()
                                if (nowTitle == title) {
                                    decorate(latest.notification)
                                    appContext.getSystemService(NotificationManager::class.java)
                                        ?.notify(latest.notificationId, latest.notification)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun handleCustomCommand(
        mediaSession: MediaSession,
        action: String,
        extras: Bundle,
    ): Boolean = delegate.handleCustomCommand(mediaSession, action, extras)

    /** Media3 1.10+ 在 MediaNotification.Provider 上新增的通知渠道信息查询，直接委托给默认 Provider。 */
    override fun getNotificationChannelInfo(): MediaNotification.Provider.NotificationChannelInfo =
        delegate.getNotificationChannelInfo()

}
