package com.re.music.play.lyric

import android.app.Notification
import androidx.core.graphics.scale
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import com.re.music.MainActivity
import com.re.music.R
import com.re.music.data.Track
import org.json.JSONObject

/**
 * 小米 HyperOS 超级岛 / 焦点歌词通知构建器（纯 Android 原生 Bundle + JSON 构造，不引第三方库）。
 *
 * Bundle 结构（与 HyperOS Focus V3 规范一致）：
 * - `miui.focus.param`：JSON 字符串，根对象含 `param_v2`（承载 ticker/chatInfo/progressInfo/island 等）；
 * - `miui.focus.pics`：子 Bundle，key 为 JSON 中引用的图片名（如 `miui.focus.pic_island`），值为 [Icon]。
 *
 * 兼容性细节：
 * - 必须使用 `IMPORTANCE_HIGH` 的**全新通道 ID**（小米焦点通知不认 LOW 通道）；
 * - `enableFloat = false`、`islandFirstFloat = false`，歌词更新只静默刷新超级岛，绝不弹浮窗打扰操作；
 * - 点击通知直达播放页（复用 MainActivity.EXTRA_OPEN_PLAYER），不携带任何自动播放指令。
 */
object SuperIslandFocusBuilder {

    const val CHANNEL_ID = "remusic_super_island_lyric_v2"
    const val NOTIFICATION_ID = 0x52494C49

    private const val BUSINESS_LYRIC = "lyric_display"

    private const val KEY_PIC_NOTIFICATION_COVER = "miui.focus.pic_notification_cover"
    private const val KEY_PIC_AVATAR = "miui.focus.pic_avatar"
    private const val KEY_PIC_ISLAND = "miui.focus.pic_island"
    private const val KEY_PIC_SMALL_ISLAND = "miui.land.pic_island"
    private const val KEY_PIC_APP = "miui.focus.pic_app"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "超级岛歌词", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "在小米 HyperOS 超级岛/灵动岛展示当前播放歌词与进度"
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },
        )
    }

    fun build(
        context: Context,
        track: Track,
        fullLyric: String,
        leftText: String,
        rightText: String,
        progressPercent: Int,
        accentColor: Int,
        showThemeColor: Boolean,
        showLeftCover: Boolean,
        coverBitmap: Bitmap?,
    ): Notification {
        ensureChannel(context)
        val appContext = context.applicationContext
        val hexColor = SystemLyricModel.hexColor(accentColor)
        val highlightColor = if (showThemeColor) hexColor else "#757575"
        val progressColor = if (showThemeColor) hexColor else "#757575"
        val subText = if (track.artist.isNotBlank()) "${track.title} - ${track.artist}" else track.title
        val displayFull = fullLyric.ifBlank { track.title }

        // 图片 Icon 表（尺寸精简，避免单次 Binder 传输过大）
        val cover192 = SystemLyricDataSource.roundedBitmap(coverBitmap, 192, 30f)
        val avatarIcon = coverBitmap?.let { Icon.createWithBitmap(it.scaledCopy(480)) }
        val islandIcon = coverBitmap?.let { Icon.createWithBitmap(it.scaledCopy(120)) }
        val smallIslandIcon = coverBitmap?.let { Icon.createWithBitmap(it.scaledCopy(88)) }
        val appIcon = Icon.createWithResource(appContext, appIconRes(appContext))

        val picsBundle = Bundle()
        val avatarKey = avatarIcon?.let { KEY_PIC_AVATAR.also { k -> picsBundle.putParcelable(k, avatarIcon) } }
        val islandPicKey = islandIcon?.let { KEY_PIC_ISLAND.also { k -> picsBundle.putParcelable(k, islandIcon) } }
        val smallIslandPicKey = smallIslandIcon?.let { KEY_PIC_SMALL_ISLAND.also { k -> picsBundle.putParcelable(k, smallIslandIcon) } }
        val notificationCoverKey = cover192?.let {
            KEY_PIC_NOTIFICATION_COVER.also { k -> picsBundle.putParcelable(k, Icon.createWithBitmap(it)) }
        } ?: KEY_PIC_APP.also { picsBundle.putParcelable(it, appIcon) }
        if (avatarIcon != null) picsBundle.putParcelable(KEY_PIC_APP, appIcon)

        // 大岛左栏：可选封面 + 左段文本；右栏：右段文本
        val leftTextInfo = JSONObject()
            .put("title", leftText.ifBlank { "♪" })
            .put("showHighlightColor", showThemeColor)
            .put("narrowFont", false)
        val imageTextLeft = JSONObject()
            .put("type", 1)
            .put("textInfo", leftTextInfo)
        if (showLeftCover && islandPicKey != null) {
            imageTextLeft.put("picInfo", JSONObject().put("type", 1).put("pic", islandPicKey))
        }

        val bigIslandArea = JSONObject()
            .put("imageTextInfoLeft", imageTextLeft)
            .put(
                "textInfo",
                JSONObject()
                    .put("title", rightText.ifBlank { "♪" })
                    .put("showHighlightColor", showThemeColor)
                    .put("narrowFont", false),
            )

        val combinePicInfo = JSONObject()
            .put(
                "progressInfo",
                JSONObject()
                    .put("progress", progressPercent)
                    .put("colorReach", highlightColor)
                    .put("colorUnReach", "#333333"),
            )
        if (smallIslandPicKey != null) {
            combinePicInfo.put("picInfo", JSONObject().put("type", 1).put("pic", smallIslandPicKey))
        }

        val islandJson = JSONObject()
            .put("islandProperty", 1)
            .put("bigIslandArea", bigIslandArea)
            .put("smallIslandArea", JSONObject().put("combinePicInfo", combinePicInfo))
        if (showThemeColor) {
            islandJson.put("highlightColor", hexColor)
        }

        val chatInfo = JSONObject()
            .put("title", displayFull)
            .put("content", subText)
            .put("appIconPkg", appContext.packageName)
        if (avatarKey != null) chatInfo.put("picProfile", avatarKey)

        val paramV2 = JSONObject()
            .put("ticker", displayFull)
            .put("tickerPic", notificationCoverKey)
            .put("updatable", true)
            .put("enableFloat", false)
            .put("islandFirstFloat", false)
            .put("isShowNotification", true)
            .put("business", BUSINESS_LYRIC)
            .put("aodTitle", displayFull.take(20).ifBlank { "♪" })
            .put("chatInfo", chatInfo)
            .put(
                "progressInfo",
                JSONObject()
                    .put("progress", progressPercent)
                    .put("colorProgress", progressColor)
                    .put("colorProgressEnd", progressColor),
            )
            .put("island", islandJson)

        val focusExtras = Bundle().apply {
            putString("miui.focus.param", JSONObject().put("param_v2", paramV2).toString())
            putBundle("miui.focus.pics", picsBundle)
        }

        val builder = (
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Notification.Builder(appContext, CHANNEL_ID)
            } else {
                Notification.Builder(appContext)
            }
            )
            .setSmallIcon(R.drawable.ic_stat_music)
            .setLargeIcon(cover192)
            .setContentTitle(displayFull)
            .setContentText(subText)
            .setSubText(appContext.packageName)
            .setContentIntent(openPlayerPendingIntent(appContext))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setAutoCancel(false)
            .setLocalOnly(true)
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setColor(accentColor)
            .addExtras(focusExtras)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        }
        return builder.build()
    }

    private fun openPlayerPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_MAIN
            addCategory(Intent.CATEGORY_LAUNCHER)
            putExtra(MainActivity.EXTRA_OPEN_PLAYER, true)
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        return PendingIntent.getActivity(
            context,
            0xA51D,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private fun appIconRes(context: Context): Int =
        context.applicationInfo.icon.takeIf { it != 0 } ?: R.mipmap.ic_launcher

    private fun Bitmap.scaledCopy(sizePx: Int): Bitmap =
        if (width == sizePx && height == sizePx) this else this.scale(sizePx, sizePx)
}
