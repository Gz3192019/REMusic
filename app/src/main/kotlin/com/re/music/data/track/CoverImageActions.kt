package com.re.music.data.track

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import com.re.music.data.Track
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 自定义封面图片 IO（本地选图复制到私有目录 / 保存当前封面到系统相册）。
 * 全部为纯 IO 协程函数，不修改任何用户音频文件。
 */
private const val COVER_OVERRIDE_DIR = "cover_override"
private const val IMPORT_TARGET_PX = 1024

suspend fun importCoverFromUri(context: Context, uri: Uri, track: Track): Boolean =
    withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { stream -> BitmapFactory.decodeStream(stream, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching false

            val sample = computeCoverSampleSize(bounds.outWidth, bounds.outHeight, IMPORT_TARGET_PX)
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            val decoded = resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, opts)
            } ?: return@runCatching false

            val dir = File(context.filesDir, COVER_OVERRIDE_DIR).apply { mkdirs() }
            val keyMd5 = md5Hex(CoverOverrideStore.trackKey(track))
            val target = File(dir, "c_$keyMd5.jpg")
            val tmp = File(dir, "c_$keyMd5.tmp")
            val ok = FileOutputStream(tmp).use { out ->
                decoded.compress(Bitmap.CompressFormat.JPEG, 90, out)
            }
            decoded.recycle()
            if (!ok) {
                tmp.delete()
                return@runCatching false
            }
            if (!tmp.renameTo(target)) {
                target.delete()
                if (!tmp.renameTo(target)) {
                    tmp.delete()
                    return@runCatching false
                }
            }
            CoverOverrideStore.put(context, track, target.absolutePath)
            true
        }.getOrDefault(false)
    }

/**
 * 保存当前封面到相册：API 29+ 走 MediaStore `Pictures/REmusic`（IS_PENDING 两步提交），
 * 更低版本写入应用专属外部 Pictures 目录并触发媒体扫描（均无需额外存储权限）。
 */
suspend fun saveCoverToGallery(context: Context, art: ImageBitmap?, title: String): Boolean =
    withContext(Dispatchers.IO) {
        if (art == null) return@withContext false
        runCatching {
            val src = art.asAndroidBitmap()
            val isHardware = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && src.config == Bitmap.Config.HARDWARE
            val bmp = if (isHardware || src.config == null) {
                src.copy(Bitmap.Config.ARGB_8888, false) ?: src
            } else {
                src
            }
            val safeTitle = title.ifBlank { "cover" }.replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_").take(40)
            val fileName = "REmusic_${safeTitle}_${System.currentTimeMillis()}.jpg"
            val resolver = context.contentResolver

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(
                        MediaStore.Images.Media.RELATIVE_PATH,
                        Environment.DIRECTORY_PICTURES + "/REmusic",
                    )
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                val uri = resolver.insert(collection, values) ?: return@runCatching false
                val written = runCatching {
                    resolver.openOutputStream(uri)?.use { out ->
                        bmp.compress(Bitmap.CompressFormat.JPEG, 95, out)
                    } ?: false
                }.getOrDefault(false)
                if (!written) {
                    resolver.delete(uri, null, null)
                    return@runCatching false
                }
                val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
                true
            } else {
                val baseDir = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: context.filesDir
                val file = File(baseDir, fileName)
                FileOutputStream(file).use { out -> bmp.compress(Bitmap.CompressFormat.JPEG, 95, out) }
                MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), arrayOf("image/jpeg"), null)
                true
            }
        }.getOrDefault(false)
    }

private fun md5Hex(raw: String): String =
    MessageDigest.getInstance("MD5").digest(raw.toByteArray()).joinToString("") { "%02x".format(it) }
