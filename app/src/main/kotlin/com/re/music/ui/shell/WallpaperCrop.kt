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
import androidx.compose.runtime.rememberCoroutineScope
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
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text
import androidx.compose.ui.semantics.Role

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
    dirName: String = "home_wallpaper",
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    var image by remember(uri) { mutableStateOf<Bitmap?>(null) }
    var scale by remember(uri) { mutableStateOf(1f) }
    var offset by remember(uri) { mutableStateOf(Offset.Zero) }
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    var saving by remember(uri) { mutableStateOf(false) }
    var error by remember(uri) { mutableStateOf<String?>(null) }

    LaunchedEffect(uri) {
        image = withContext(Dispatchers.IO) {
            runCatching { decodeUri(context, uri, 1600) }.getOrNull()
        }
        if (image == null) error = "这张图读不出来，换一张试试"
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

        // 底部按钮（失败时先在上面挂一行提示，别让用户以为按钮没反应）
        error?.let { msg ->
            Text(
                text = msg,
                fontSize = 12.sp,
                color = Color(0xFFFFB4AB),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 86.dp, start = 24.dp, end = 24.dp),
            )
        }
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
                    .clickable(enabled = !saving, role = Role.Button) { onCancel() }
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
                    .clickable(enabled = !saving && bmp != null, role = Role.Button) {
                        val b = bmp ?: return@clickable
                        if (b.isRecycled) {
                            error = "这张图已失效，换一张试试"
                            return@clickable
                        }
                        // 按当前变换把可视区映射回原图坐标
                        val s = total.coerceAtLeast(1e-4f)
                        val srcX = (-left / s).roundToInt().coerceIn(0, b.width - 1)
                        val srcY = (-top / s).roundToInt().coerceIn(0, b.height - 1)
                        val srcW = (viewport.width / s).roundToInt().coerceIn(1, b.width - srcX)
                        val srcH = (viewport.height / s).roundToInt().coerceIn(1, b.height - srcY)
                        saving = true
                        error = null
                        // 裁切 + 缩图 + 压 JPEG 都是重活（一张 4K 图能占十几 MB 峰值），
                        // 必须挪到 IO 线程：之前在主线程同步跑，轻则卡住「使用这张」，
                        // 重则被系统按 ANR/kill 收掉，表现就是「点了就闪退」。
                        scope.launch {
                            val path = withContext(Dispatchers.IO) {
                                saveCrop(context, b, srcX, srcY, srcW, srcH, dirName)
                            }
                            saving = false
                            if (path != null) {
                                onDone(path)
                            } else {
                                error = "保存失败，可能是这张图太大，换个图源或先截小一点再试"
                            }
                        }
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
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= targetWidth) sample *= 2
    // 超长竖图光按宽度降采样仍可能有几十 MB（1600×20000 就是 128MB），再压一条总像素上限
    while ((bounds.outWidth / sample).toLong() * (bounds.outHeight / sample).toLong() > 6_000_000L) {
        sample *= 2
    }
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    return context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, opts)
    }
}

/**
 * 裁出可视区并写进私有目录，返回落盘路径。输出宽上限 1080，够屏幕用又不占空间。
 *
 * 回收规则务必守住：`Bitmap.createBitmap(src, x, y, w, h)` 在「裁切区正好等于整张图」时
 * **会直接把 src 返回**，原代码无条件 `crop.recycle()` 就会回收掉正在预览的那张 Bitmap，
 * 下一帧 Canvas 一画就是 `Canvas: trying to use a recycled bitmap`，表现正是「点使用就闪退」。
 */
private fun saveCrop(
    context: Context,
    src: Bitmap,
    x: Int,
    y: Int,
    w: Int,
    h: Int,
    dirName: String,
): String? = runCatching {
    val dir = File(context.filesDir, dirName).apply { mkdirs() }
    val crop = Bitmap.createBitmap(src, x, y, w, h)
    var outW = minOf(1080, w)
    var outH = (h.toFloat() / w.toFloat() * outW).roundToInt().coerceAtLeast(1)
    // 超高比例（长截图/全景）也压到 2400 高以内，别让 1080×20000 这种尺寸占几百 MB
    if (outH > 2400) {
        outH = 2400
        outW = (w.toFloat() / h.toFloat() * outH).roundToInt().coerceAtLeast(1)
    }
    val scaled = if (outW != crop.width || outH != crop.height) {
        Bitmap.createScaledBitmap(crop, outW, outH, true)
    } else {
        crop
    }
    val file = File(dir, "img_${System.currentTimeMillis()}.jpg")
    FileOutputStream(file).use { out ->
        if (!scaled.compress(Bitmap.CompressFormat.JPEG, 88, out)) error("compress failed")
    }
    if (scaled !== crop && scaled !== src) scaled.recycle()
    if (crop !== src) crop.recycle()
    if (file.length() > 0L) file.absolutePath else null
}.getOrNull()
