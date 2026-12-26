package com.re.music.play.lyric

import android.app.Notification
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import com.re.music.R
import com.re.music.quietly

/**
 * 承载 HyperOS 超级岛 Focus 通知的独立 `specialUse` 前台服务。
 *
 * 为什么要单独一个服务：在 HyperOS 上，把 `miui.focus.param` 焦点通知挂在普通播放会话通知上
 * 或直接从进程里 `notify`，常会被系统判定为非焦点载体而只显示普通卡片、不上超级岛。
 * 独立 `specialUse` FGS 直接以该 Focus 通知进入前台，符合超级岛渲染器预期的宿主生命周期。
 *
 * 兼容降级：
 * - 若 ROM 拒绝把 Focus 通知作为 `startForeground` 的初始通知，回退为普通空暖场通知进前台再 `notify`；
 * - 若系统限制启动前台服务（如后台限制），降级直接 `notificationManager.notify`；
 * - Notification 本体在同进程内通过静态引用传递，避免封面 Bitmap 撑爆 Intent/Binder 事务上限。
 */
class SuperIslandLyricService : Service() {

    companion object {
        private const val ACTION_PUBLISH = "com.re.music.action.PUBLISH_SUPER_ISLAND"
        private const val ACTION_STOP = "com.re.music.action.STOP_SUPER_ISLAND"

        @Volatile
        private var pendingNotification: Notification? = null

        @Volatile
        private var serviceRunning = false

        fun publish(context: Context, notification: Notification) {
            pendingNotification = notification
            val intent = Intent(context.applicationContext, SuperIslandLyricService::class.java)
                .setAction(ACTION_PUBLISH)
            val started = runCatching {
                if (serviceRunning) {
                    context.applicationContext.startService(intent)
                    true
                } else {
                    ContextCompat.startForegroundService(context.applicationContext, intent)
                    true
                }
            }.getOrDefault(false)
            if (!started) {
                // 兜底直发通知（部分 ROM 不要求独立 FGS 也能渲染上岛）
                serviceRunning = false
                (context.applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
                    .notify(SuperIslandFocusBuilder.NOTIFICATION_ID, notification)
            }
        }

        fun stop(context: Context) {
            pendingNotification = null
            serviceRunning = false
            val appContext = context.applicationContext
            runCatching {
                appContext.startService(
                    Intent(appContext, SuperIslandLyricService::class.java).setAction(ACTION_STOP),
                )
            }
            quietly {
                (appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
                    .cancel(SuperIslandFocusBuilder.NOTIFICATION_ID)
            }
        }
    }

    private val notificationManager by lazy {
        getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    }
    private var foregroundStarted = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PUBLISH -> pendingNotification?.let(::publishInternal)
            ACTION_STOP -> stopLyricForeground()
            else -> Unit
        }
        return START_NOT_STICKY
    }

    private fun publishInternal(notification: Notification) {
        if (!foregroundStarted) {
            val directStarted = runCatching {
                startForegroundTyped(notification)
                foregroundStarted = true
            }.isSuccess
            if (!directStarted) {
                val warmStarted = runCatching {
                    startForegroundTyped(buildWarmNotification())
                    foregroundStarted = true
                }.isSuccess
                if (!warmStarted) {
                    foregroundStarted = false
                    serviceRunning = false
                    notificationManager.notify(SuperIslandFocusBuilder.NOTIFICATION_ID, notification)
                    stopSelf()
                    return
                }
            }
        }
        notificationManager.notify(SuperIslandFocusBuilder.NOTIFICATION_ID, notification)
    }

    private fun startForegroundTyped(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                SuperIslandFocusBuilder.NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(SuperIslandFocusBuilder.NOTIFICATION_ID, notification)
        }
    }

    private fun buildWarmNotification(): Notification = (
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            Notification.Builder(this, SuperIslandFocusBuilder.CHANNEL_ID)
        } else {
            Notification.Builder(this)
        }
        )
            .setSmallIcon(R.drawable.ic_stat_music)
            .setContentTitle(getString(R.string.app_name))
            .setContentText("")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
                }
            }
            .build()

    private fun stopLyricForeground() {
        foregroundStarted = false
        serviceRunning = false
        pendingNotification = null
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        quietly { notificationManager.cancel(SuperIslandFocusBuilder.NOTIFICATION_ID) }
        stopSelf()
    }

    override fun onDestroy() {
        foregroundStarted = false
        serviceRunning = false
        quietly { stopForeground(STOP_FOREGROUND_REMOVE) }
        quietly { notificationManager.cancel(SuperIslandFocusBuilder.NOTIFICATION_ID) }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
