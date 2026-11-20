package com.re.music.ui.shell

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.re.music.ui.ThemePrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 主页壁纸：曲库 / 文件夹 / 设置三页共用一张用户自选图。
 *
 * 图先按屏幕宽度降采样解码（不超过 ~1440px 宽），再把模糊和遮罩叠上去；
 * 模糊依赖 RenderEffect（Android 12+），低版本自动退化成「不模糊 + 遮罩」。
 */
@Composable
fun HomeWallpaper(
    path: String,
    blurDp: Float,
    scrim: Float,
    dark: Boolean,
    modifier: Modifier = Modifier,
) {
    if (path.isBlank()) return
    val density = LocalDensity.current
    val screenWidthPx = with(density) {
        LocalConfiguration.current.screenWidthDp.dp.toPx()
    }.toInt().coerceAtLeast(720)

    val bitmap: ImageBitmap? by produceState<ImageBitmap?>(null, path, screenWidthPx) {
        value = withContext(Dispatchers.IO) {
            runCatching { decodeSampled(path, screenWidthPx)?.asImageBitmap() }.getOrNull()
        }
    }

    Box(modifier.fillMaxSize()) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    // 放大一点点，模糊后边缘不会露出底色
                    .graphicsLayer {
                        scaleX = 1.06f
                        scaleY = 1.06f
                    }
                    .blur(blurDp.dp),
            )
        }
        // 遮罩：亮色模式压白、暗色模式压黑，保证正文可读
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    if (dark) Color.Black.copy(alpha = scrim) else Color.White.copy(alpha = scrim),
                ),
        )
    }
}

/** 按目标宽度降采样解码，RGB_565 省一半内存（壁纸当背景，色阶损失看不出来）。 */
private fun decodeSampled(path: String, targetWidth: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= targetWidth) sample *= 2
    val opts = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.RGB_565
    }
    return BitmapFactory.decodeFile(path, opts)
}

/**
 * 选壁纸：SAF 选图 → 复制进应用私有目录（SAF 的 URI 权限会过期，复制一份才稳）→ 写 ThemePrefs。
 * 换图时顺手删掉上一张，避免私有目录越堆越大。
 */
@Composable
fun rememberHomeWallpaperPicker(): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val saved = withContext(Dispatchers.IO) { copyIntoPrivate(context, uri) }
            if (saved != null) {
                val old = ThemePrefs.wallpaperPathValue
                ThemePrefs.setWallpaper(saved)
                if (old.isNotBlank() && old != saved) runCatching { File(old).delete() }
            }
        }
    }
    return { picker.launch("image/*") }
}

private fun copyIntoPrivate(context: Context, uri: Uri): String? = runCatching {
    val dir = File(context.filesDir, "home_wallpaper").apply { mkdirs() }
    val name = "home_${System.currentTimeMillis()}.img"
    val out = File(dir, name)
    context.contentResolver.openInputStream(uri)?.use { input ->
        out.outputStream().use { output -> input.copyTo(output) }
    }
    // 空文件或读失败就当没选
    if (out.length() <= 0L) {
        out.delete()
        null
    } else {
        out.absolutePath
    }
}.getOrNull()

/** 清壁纸：删文件并把偏好置空。 */
fun clearHomeWallpaper() {
    val old = ThemePrefs.wallpaperPathValue
    ThemePrefs.setWallpaper("")
    if (old.isNotBlank()) runCatching { File(old).delete() }
}
