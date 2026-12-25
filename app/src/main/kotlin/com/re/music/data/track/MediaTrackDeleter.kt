package com.re.music.data.track

import android.content.ContentUris
import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.net.toUri
import com.re.music.data.Track
import com.re.music.data.library.isLocalMediaFileTrack
import com.re.music.data.util.DiagLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 本地音频删除授权封装：
 * - Android 11（R，API 30）及以上：走 `MediaStore.createDeleteRequest`，由系统在弹窗里让用户确认后才真正删文件，
 *   应用自身绝不绕过系统确认静默删除用户音频。
 * - Android 10 及以下：尝试直接 `contentResolver.delete`（应用自建下载文件通常可直删；被系统拒绝的条目计入失败并在提示中说明）。
 */
object MediaTrackDeleter {

    fun isDeletableLocalTrack(t: Track): Boolean = isLocalMediaFileTrack(t)

    fun mediaUriOf(t: Track): Uri =
        if (t.uri.startsWith("content://media")) {
            t.uri.toUri()
        } else {
            ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, t.id)
        }

    /** R（API 30）+ 生成系统删除确认弹窗的 IntentSender；低版本或请求失败返回 null。 */
    fun createSystemDeleteSender(context: Context, tracks: List<Track>): IntentSender? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val uris = tracks.filter(::isDeletableLocalTrack).map(::mediaUriOf).distinct()
        if (uris.isEmpty()) return null
        return try {
            MediaStore.createDeleteRequest(context.contentResolver, uris).intentSender
        } catch (e: Exception) {
            DiagLog.event("scan", "createDeleteRequest 失败：${e.javaClass.simpleName}: ${e.message}")
            null
        }
    }

    /** 仅 API 29 及以下直接删除（API 29 非本应用创建的音频可能被系统权限拦截）；返回成功删除的 MediaStore id 集合。 */
    suspend fun directDeleteLegacy(context: Context, tracks: List<Track>): Set<Long> = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) return@withContext emptySet()
        val okIds = LinkedHashSet<Long>()
        for (t in tracks.filter(::isDeletableLocalTrack)) {
            try {
                val n = context.contentResolver.delete(mediaUriOf(t), null, null)
                if (n > 0) okIds.add(t.id)
            } catch (e: Exception) {
                DiagLog.event("scan", "删除失败（${t.title}）：${e.javaClass.simpleName}: ${e.message}")
            }
        }
        okIds
    }
}
