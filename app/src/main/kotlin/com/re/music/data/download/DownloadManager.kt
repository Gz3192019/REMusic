package com.re.music.data.download

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicLong

/**
 * 在线曲目下载（下载到系统音乐库，不是应用私有目录）。
 *
 * 走 MediaStore 的 `IS_PENDING` 流程：先插一条占位记录再写入，写完把 pending 清掉，
 * 这样下载中途不会以"半个文件"出现在别的播放器里。
 * API < 29 没有 RELATIVE_PATH，退回公共 Music 目录 + 手动触发媒体扫描。
 *
 * 队列只活在内存里：App 被杀掉就断，重进重新下 —— 比写一堆断点续传状态简单，
 * 也避免用户看到"上次没下完"的幽灵任务。
 */
object DownloadManager {

    data class Job(
        val id: Long,
        val title: String,
        val artist: String,
        val source: String,
        val state: State,
        val progress: Float = 0f,
        val detail: String = "",
    )

    enum class State { QUEUED, RUNNING, DONE, FAILED }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val nextId = AtomicLong(1)

    var jobs by mutableStateOf<List<Job>>(emptyList())
        private set

    /** 下完几首，UI 拿它来触发重新扫库。 */
    var completedCount by mutableStateOf(0)
        private set

    fun enqueue(context: Context, url: String, title: String, artist: String, source: String) {
        val id = nextId.getAndIncrement()
        jobs = jobs + Job(id, title, artist, source, State.QUEUED)
        scope.launch { run(context.applicationContext, id, url, title, artist) }
    }

    fun clearFinished() {
        jobs = jobs.filter { it.state == State.QUEUED || it.state == State.RUNNING }
    }

    private fun update(id: Long, block: (Job) -> Job) {
        jobs = jobs.map { if (it.id == id) block(it) else it }
    }

    private fun run(context: Context, id: Long, url: String, title: String, artist: String) {
        update(id) { it.copy(state = State.RUNNING) }
        // 文件名必须用歌手 - 歌名，而不是 URL 最后一段。
        //
        // CDN 直链的文件名基本是哈希（网易云是 `C40000xxxx.m4a`，酷狗是 `xxx.kgm`），
        // 以前直接用 URL 取名，下载完在系统音乐库里显示的就是这串乱码，
        // 歌手/歌名全丢 —— 而 enqueue 本来就收了 title/artist，只是没用上。
        val ext = extensionOf(url)
        val name = sanitize(if (title.isBlank()) deriveName(url) else "$artist - $title.$ext")
        runCatching { download(context, id, url, name) }
            .onSuccess {
                completedCount++
                update(id) { it.copy(state = State.DONE, progress = 1f, detail = name) }
            }
            .onFailure { e ->
                update(id) {
                    it.copy(state = State.FAILED, detail = e.message ?: "下载失败")
                }
            }
    }

    private fun download(context: Context, id: Long, url: String, name: String) {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 20_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
        }
        require(connection.responseCode in 200..299) { "HTTP ${connection.responseCode}" }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, name)
                put(MediaStore.Audio.Media.MIME_TYPE, mimeOf(name))
                put(MediaStore.Audio.Media.RELATIVE_PATH, "Music/Remusic")
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("MediaStore 拒绝创建文件")
            try {
                resolver.openOutputStream(uri)?.use { output ->
                    copyWithProgress(connection, id, output)
                } ?: throw IllegalStateException("打不开输出流")
                resolver.update(
                    uri,
                    ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) },
                    null,
                    null,
                )
            } catch (e: Exception) {
                runCatching { resolver.delete(uri, null, null) }
                throw e
            }
        } else {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "Remusic")
            dir.mkdirs()
            val file = File(dir, name)
            file.outputStream().use { output -> copyWithProgress(connection, id, output) }
            MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), null, null)
        }
    }

    private fun copyWithProgress(connection: HttpURLConnection, id: Long, output: java.io.OutputStream) {
        val total = connection.contentLengthLong.takeIf { it > 0 } ?: -1L
        var written = 0L
        connection.inputStream.use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                output.write(buffer, 0, read)
                written += read
                if (total > 0) {
                    update(id) { it.copy(progress = (written.toFloat() / total).coerceIn(0f, 1f)) }
                }
            }
        }
    }

    private fun deriveName(url: String): String {
        val path = url.substringBefore('?').substringAfterLast('/')
        val base = if (path.isBlank() || !path.contains('.')) "remusic_${System.currentTimeMillis()}" else path
        return if (base.contains('.')) base else "$base.mp3"
    }

    /**
     * 从直链里认扩展名；认不出来按 mp3。
     *
     * 常见直链：网易云 `.../xxx.mp3?auth...`、QQ `.../F0M0xxxx.mflac?guid=...`、
     * 酷狗 `.../xxx.flac`（带时间戳查询串）。先看路径后缀，再看查询串里的 `format`。
     */
    private fun extensionOf(url: String): String {
        val lower = url.lowercase()
        val pathExt = lower.substringBefore('?').substringAfterLast('/', "")
            .substringAfterLast('.', "")
        val known = setOf("mp3", "flac", "m4a", "aac", "wav", "ogg", "opus", "wma", "ape")
        if (pathExt in known) return pathExt
        // mflac / mgg 之类是加密容器，下载下来也无法直接播，统一按 flac 命名便于识别
        if (pathExt.startsWith("mflac")) return "flac"
        for (k in known) {
            if (lower.contains("format=$k") || lower.contains("type=$k")) return k
        }
        return "mp3"
    }

    private fun mimeOf(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "flac" -> "audio/flac"
        "m4a" -> "audio/mp4"
        "wav" -> "audio/wav"
        "ogg" -> "audio/ogg"
        else -> "audio/mpeg"
    }

    /** 文件名里不能有路径分隔符，顺手把控制字符也清掉。 */
    private fun sanitize(name: String): String =
        name.replace(Regex("""[\\/:*?"<>|\u0000-\u001F]"""), "_").take(120)
}
