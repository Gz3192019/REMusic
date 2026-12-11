package com.re.music

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 崩溃日志的读取 / 清除 / 导出。
 *
 * 文件由 [installCrashCatcher] 在崩溃瞬间写入：主进程私有目录一份、外部私有目录一份。
 * 崩溃当下会立刻弹 `CrashActivity` 显示堆栈；如果用户直接关了、或者系统把那个页面也收掉，
 * 下次正常启动时读这一份，弹一屏可复制的记录——不用连电脑也能把栈发出来。
 * 读走即删（[clearCrashLog]），避免每次启动都弹同一个旧崩溃。
 */
fun crashLogFile(context: Context): File = File(context.filesDir, "crash_last.txt")

fun readCrashLog(context: Context): String? = runCatching {
    val f = crashLogFile(context)
    if (!f.exists() || f.length() <= 0L) null else f.readText().trim().ifBlank { null }
}.getOrNull()

fun clearCrashLog(context: Context) {
    runCatching { crashLogFile(context).delete() }
    runCatching { context.getExternalFilesDir(null)?.let { File(it, CRASH_FILE_NAME).delete() } }
}

/**
 * 另存一份能被文件管理看到的副本。
 *
 * Android 10+ 走 MediaStore 直接落 `Download/REmusic/`（不需要任何存储权限，文件管理里
 * 一眼能看到，能用微信/QQ 直接发出去）；更老的系统退回应用外部私有目录，
 * 至少保证文件确实写出来了，返回值就是给用户看的路径。
 */
fun exportCrashLog(context: Context, text: String): String? {
    val name = "REmusic-crash-${SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())}.txt"
    return exportTextFile(context, name, text)
}

/**
 * 把一段文本写成用户能拿到的文件，返回给用户看的路径（失败为 null）。
 *
 * 崩溃日志和诊断日志都走这里：Android 10+ 落 `Download/REmusic/`，
 * 更低版本退回应用外部私有目录。抽出来是为了两处写文件的路径与失败处理只有一份。
 */
fun exportTextFile(context: Context, name: String, text: String): String? {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/REmusic")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = runCatching {
            context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        }.getOrNull() ?: return null
        val written = runCatching {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(text.toByteArray(Charsets.UTF_8))
                out.flush()
            } != null
        }.getOrDefault(false)
        if (!written) {
            runCatching { context.contentResolver.delete(uri, null, null) }
            return null
        }
        runCatching {
            val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            context.contentResolver.update(uri, done, null, null)
        }
        return "Download/REmusic/$name"
    }
    val dir = context.getExternalFilesDir(null) ?: return null
    val file = File(dir, name)
    return runCatching {
        file.writeText(text)
        file.absolutePath
    }.getOrNull()
}

/** 从日志里取第一行 `time = …`；老日志没有这一行就不显示时间。 */
fun crashLogTime(text: String): String? =
    text.lineSequence().firstOrNull { it.startsWith("time = ") }?.removePrefix("time = ")?.trim()

internal const val CRASH_FILE_NAME = "crash_last.txt"
