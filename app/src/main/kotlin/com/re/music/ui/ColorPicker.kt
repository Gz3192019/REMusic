package com.re.music.ui

import android.app.WallpaperManager
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.re.music.ui.design.Accent
import com.re.music.ui.shell.AlbumArtCache
import com.re.music.ui.shell.RemoteArtCache

/**
 * 主题取色的三个入口，集中放这里避免 AppShell 膨胀。
 * 全部是「异步取色 → 写 ThemePrefs 种子 → Compose State 触发换主题」，不阻塞 UI。
 */

/** 图片取色：SAF 选一张图，跑 dominantColor 主色算法，写进 ThemePrefs（来源自动切到「图片」）。 */
@Composable
fun rememberImageColorPicker(): () -> Unit {
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val argb = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        val bmp = BitmapFactory.decodeStream(stream)
                        bmp?.let { Accent.dominantColor(it)?.toArgb() }
                    }
                }.getOrNull()
            }
            if (argb != null) ThemePrefs.setImageSeed(argb)
        }
    }
    return { picker.launch("image/*") }
}

/** 系统壁纸取色：读 WallpaperColors 主色（Android 8.1+），写进 ThemePrefs（来源切到「壁纸」）。 */
@Composable
fun rememberWallpaperColorPicker(): () -> Unit {
    val context = androidx.compose.ui.platform.LocalContext.current
    return remember(context) {
        {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                runCatching {
                    val colors = WallpaperManager.getInstance(context).getWallpaperColors(
                        WallpaperManager.FLAG_SYSTEM,
                    )
                    colors?.primaryColor?.toArgb()?.let { ThemePrefs.setImageSeed(it, asWallpaper = true) }
                }
                Unit
            } else {
                // 8.1 以下没有 WallpaperColors API，静默不动——设置页副标题已注明版本要求。
                Unit
            }
        }
    }
}

/**
 * 封面取色：当前曲目换了就异步重取封面主色，写进 ThemePrefs（来源为「跟随封面」时才生效）。
 * 在线曲目走 coverUrl，本地走 albumId / 内嵌图，都复用现有封面缓存，不额外下载。
 */
suspend fun coverSeedFor(context: Context, albumId: Long, path: String, coverUrl: String): Int? =
    withContext(Dispatchers.IO) {
        runCatching {
            val bmp = when {
                coverUrl.isNotBlank() -> RemoteArtCache.load(coverUrl)
                albumId > 0L -> AlbumArtCache.load(context, albumId)
                else -> AlbumArtCache.loadEmbedded(context, path)
            }
            bmp?.let { Accent.dominantColor(it)?.toArgb() }
        }.getOrNull()
    }
