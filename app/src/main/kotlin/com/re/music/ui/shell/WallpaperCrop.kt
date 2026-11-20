package com.re.music.ui.shell

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.Text
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 壁纸裁切预览：选完图先在这里调构图，再决定用不用。
 *
 * 交互照系统那套：单指拖动、双指缩放（1x–3x），框就是整块屏幕（上下都铺满，
 * 顶栏底栏是毛玻璃，能透出图）。点「使用」时按当前变换把可视区裁出来、存成 JPEG，
 * 之后 HomeWallpaper 直接铺这张已裁好的图，不用再算位置。
 */
@Composable
fun WallpaperCropOverlay(
    uri: Uri,
    onCancel: () -> Unit,
    onDone: (String) -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    var image by remember(uri) { mutableStateOf<Bitmap?>(null) }
    var scale by remember(uri) { mutableStateOf(1f) }
    var offset by remember(uri) { mutableStateOf(Offset.Zero) }
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    var saving by remember(uri) { mutableStateOf(false) }

    LaunchedEffect(uri) {
        image = withContext(Dispatchers.IO) {
            runCatching {
                val width = 1600
                runCatching { decodeUri(context, uri, width) }.getOrNull()
            }.getOrNull()
        }
    }

    val bmp = image
    // 铺满屏的基准缩放：让图短边盖住屏幕
    val fit = if (bmp != null && viewport.width > 0) {
        max(
            viewport.width.toFloat() / bmp.width.toFloat(),
            viewport.height.toFloat() / bmp.height.toFloat(),
        )
    } else {
        1f
    }
    val total = fit * scale
    val dstW = if (bmp != null) bmp.width * total else 0f
    val dstH = if (bmp != null) bmp.height * total else 0f
    val left = if (bmp != null) (viewport.width - dstW) / 2f + offset.x else 0f
    val top = if (bmp != null) (viewport.height - dstH) / 2f + offset.y else 0f

    fun clampOffset(raw: Offset, s: Float): Offset {
        if (bmp == null || viewport.width == 0) return Offset.Zero
        val w = bmp.width * fit * s
        val h = bmp.height * fit * s
        val maxX = max(0f, (w - viewport.width) / 2f)
        val maxY = max(0f, (h - viewport.height) / 2f)
        return Offset(raw.x.coerceIn(-maxX, maxX), raw.y.coerceIn(-maxY, maxY))
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        Canvas(
            Modifier
                .fillMaxSize()
                .onSizeChanged {
                    viewport = it
                    offset = clampOffset(offset, scale)
                }
                .pointerInput(uri) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val next = (scale * zoom).coerceIn(1f, 3f)
                        scale = next
                        offset = clampOffset(offset + pan, next)
                    }
                },
        ) {
            val b = bmp ?: return@Canvas
            drawImage(
                image = b.asImageBitmap(),
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(b.width, b.height),
                dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
                dstSize = IntSize(dstW.roundToInt(), dstH.roundToInt()),
                filterQuality = FilterQuality.Medium,
            )
        }

        // 顶部提示
        Column(
            Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("裁切预览", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Text(
                text = "单指拖动 · 双指缩放，框内就是最终效果",
                fontSize = 12.sp,
                color = Color.White.copy(alpha = 0.72f),
            )
        }

        // 底部按钮
        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.16f))
                    .clickable(enabled = !saving) { onCancel() }
                    .padding(vertical = 13.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("取消", fontSize = 14.sp, color = Color.White)
            }
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White)
                    .clickable(enabled = !saving && bmp != null) {
                        val b = bmp ?: return@clickable
                        saving = true
                        // 按当前变换把可视区映射回原图坐标
                        val s = total.coerceAtLeast(1e-4f)
                        val srcX = (-left / s).roundToInt().coerceIn(0, b.width - 1)
                        val srcY = (-top / s).roundToInt().coerceIn(0, b.height - 1)
                        val srcW = (viewport.width / s).roundToInt().coerceIn(1, b.width - srcX)
                        val srcH = (viewport.height / s).roundToInt().coerceIn(1, b.height - srcY)
                        val path = saveCrop(context, b, srcX, srcY, srcW, srcH)
                        saving = false
                        if (path != null) onDone(path) else onCancel()
                    }
                    .padding(vertical = 13.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (saving) "保存中…" else "使用这张",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.Black,
                )
            }
        }

        // 预览框：1dp 白描边，告诉用户裁在哪里（四周留 0，就是整屏）
        Box(
            Modifier
                .fillMaxSize()
                .border(1.dp, Color.White.copy(alpha = 0.28f)),
        )
    }
}

/** 解码选中图：按目标宽度降采样，避免超大图直接 OOM。 */
private fun decodeUri(context: Context, uri: Uri, targetWidth: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, bounds)
    }
    if (bounds.outWidth <= 0) return null
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= targetWidth) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    return context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, opts)
    }
}

/** 裁出可视区并写进私有目录，返回落盘路径。输出宽上限 1080，够屏幕用又不占空间。 */
private fun saveCrop(
    context: Context,
    src: Bitmap,
    x: Int,
    y: Int,
    w: Int,
    h: Int,
): String? = runCatching {
    val dir = File(context.filesDir, "home_wallpaper").apply { mkdirs() }
    val crop = Bitmap.createBitmap(src, x, y, w, h)
    val outW = minOf(1080, w)
    val outH = (h.toFloat() / w.toFloat() * outW).roundToInt().coerceAtLeast(1)
    val scaled = if (outW != w) Bitmap.createScaledBitmap(crop, outW, outH, true) else crop
    val file = File(dir, "wall_${System.currentTimeMillis()}.jpg")
    FileOutputStream(file).use { out ->
        scaled.compress(Bitmap.CompressFormat.JPEG, 88, out)
    }
    if (scaled !== crop) scaled.recycle()
    crop.recycle()
    if (file.length() > 0L) file.absolutePath else null
}.getOrNull()
