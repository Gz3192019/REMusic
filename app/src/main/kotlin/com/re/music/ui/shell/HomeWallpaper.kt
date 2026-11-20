package com.re.music.ui.shell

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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.re.music.ui.ThemePrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 主页壁纸：曲库 / 文件夹 / 设置三页共用一张用户自选图。
 *
 * 模糊这里**不用** Modifier.blur（RenderEffect）：那条路径在壁纸层上会让某些机型直接崩，
 * 改成「按模糊档位降采样解码，再让 ContentScale.Crop 把它放大」——图本身就不够清晰，
 * 放大后自然柔和，纯 CPU 行为，不依赖任何渲染特效，老系统也照常有效。
 *
 * 遮罩照旧：亮色压白、暗色压黑，保证正文可读。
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
    }.toInt().coerceIn(320, 2160)

    // 模糊越大，解码出来的宽度越小，放大后越糊；0dp 时按 1:1 屏幕宽解码。
    val targetWidth = (screenWidthPx / (1f + blurDp.coerceIn(0f, 40f) / 10f))
        .toInt()
        .coerceAtLeast(48)

    var bitmap by remember(path, targetWidth) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(path, targetWidth) {
        bitmap = withContext(Dispatchers.IO) {
            runCatching { decodeSampled(path, targetWidth)?.asImageBitmap() }.getOrNull()
        }
    }

    Box(modifier.fillMaxSize()) {
        bitmap?.let { bmp ->
            Image(
                bitmap = bmp,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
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

/** 按目标宽度降采样解码；ARGB_8888 保证任何机型都能走硬件纹理。 */
private fun decodeSampled(path: String, targetWidth: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= targetWidth) sample *= 2
    // 长截图 / 全景当壁纸时，只按宽度降采样仍可能几十 MB，补一条总像素上限（约 12MB）
    while ((bounds.outWidth / sample).toLong() * (bounds.outHeight / sample).toLong() > 3_000_000L) {
        sample *= 2
    }
    val opts = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    return BitmapFactory.decodeFile(path, opts)
}

/**
 * 选壁纸：选图后不直接落盘，先交给裁切预览页（[WallpaperCropOverlay]）调构图，
 * 用户点「使用这张」才把裁好的图存进私有目录并写 ThemePrefs。
 */
@Composable
fun rememberHomeWallpaperPicker(onPicked: (Uri) -> Unit): () -> Unit {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) onPicked(uri)
    }
    return { picker.launch("image/*") }
}

/** 清壁纸：删文件并把偏好置空。 */
fun clearHomeWallpaper() {
    val old = ThemePrefs.wallpaperPathValue
    ThemePrefs.setWallpaper("")
    if (old.isNotBlank()) runCatching { File(old).delete() }
}
