package com.re.music.data.download

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.re.music.data.DiagLog
import com.re.music.data.net.Http
import com.re.music.quietly
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job as CoroutineJob
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.net.HttpURLConnection
import java.util.concurrent.ConcurrentHashMap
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
 *
 * 并发上限 [MAX_PARALLEL] 个：以前一个 `enqueue` 一个协程，连点十几个下载就是十几个
 * 线程同时啃 CDN，蜂窝网下互相抢带宽、每个都慢得像卡住，也更容易被源站限速。
 * 限流之后剩下的在 [State.QUEUED] 里排队，进度条能看出先后。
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
        /** 直链；同一个地址不会重复排队。 */
        val url: String = "",
    )

    enum class State { QUEUED, RUNNING, DONE, FAILED, CANCELED }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val nextId = AtomicLong(1)

    /** 同时下载的条数上限。 */
    private const val MAX_PARALLEL = 2

    /** 进度落 UI 的最小步长：1% 一跳，别每 64KB 就重建一次任务列表。 */
    private const val PROGRESS_STEP = 0.01f

    private val gate = Semaphore(MAX_PARALLEL)

    /** 任务 id → 协程句柄，取消时用。完成即移除，避免长会话里越攒越多。 */
    private val handles = ConcurrentHashMap<Long, CoroutineJob>()

    var jobs by mutableStateOf<List<Job>>(emptyList())
        private set

    /** 下完几首，UI 拿它来触发重新扫库。 */
    var completedCount by mutableStateOf(0)
        private set

    fun enqueue(context: Context, url: String, title: String, artist: String, source: String) {
        if (url.isBlank()) return
        // 同一个直链已经在排队/在跑就别再插一条：一首歌点两次下载会得到两个同名任务，
        // 下完在曲库里是两条同名记录。
        if (jobs.any { it.url == url && (it.state == State.QUEUED || it.state == State.RUNNING) }) return
        val id = nextId.getAndIncrement()
        jobs = jobs + Job(id, title, artist, source, State.QUEUED, url = url)
        val handle = scope.launch {
            gate.withPermit { run(context.applicationContext, id, url, title, artist) }
        }
        handles[id] = handle
        handle.invokeOnCompletion { handles.remove(id) }
    }

    /** 取消一条排队中/进行中的任务；已经完成的不动。 */
    fun cancel(id: Long) {
        val handle = handles.remove(id) ?: return
        // 还在等闸门（没真正开始）的，协程体根本不会跑，状态得在这里落；
        // 已经在跑的交给 run() 的 CancellationException 分支去标。
        update(id) { if (it.state == State.QUEUED) it.copy(state = State.CANCELED, detail = "已取消") else it }
        handle.cancel()
    }

    fun clearFinished() {
        jobs = jobs.filter { it.state == State.QUEUED || it.state == State.RUNNING }
    }

    private fun update(id: Long, block: (Job) -> Job) {
        jobs = jobs.map { if (it.id == id) block(it) else it }
    }

    private suspend fun run(context: Context, id: Long, url: String, title: String, artist: String) {
        // 从队列里出来时可能已经被 cancel() 标成取消了（一两毫秒的窗口），再守一次
        if (jobs.firstOrNull { it.id == id }?.state == State.CANCELED) return
        update(id) { it.copy(state = State.RUNNING) }
        // 文件名必须用歌手 - 歌名，而不是 URL 最后一段。
        //
        // CDN 直链的文件名基本是哈希（网易云是 `C40000xxxx.m4a`，酷狗是 `xxx.kgm`），
        // 以前直接用 URL 取名，下载完在系统音乐库里显示的就是这串乱码，
        // 歌手/歌名全丢 —— 而 enqueue 本来就收了 title/artist，只是没用上。
        val ext = extensionOf(url)
        val name = sanitize(if (title.isBlank()) deriveName(url) else "$artist - $title.$ext")
        try {
            download(context, id, url, name)
            completedCount++
            update(id) { it.copy(state = State.DONE, progress = 1f, detail = name) }
        } catch (c: CancellationException) {
            update(id) { it.copy(state = State.CANCELED, detail = "已取消") }
            throw c
        } catch (e: Exception) {
            // detail 只给用户看一句原因；完整异常（含类名）留给诊断日志，
            // 否则「下载失败」到底是 HTTP 403、写入被拒还是磁盘满，永远查不出来。
            DiagLog.event("download", "下载失败（$name）：${e.javaClass.simpleName}: ${e.message ?: "无消息"}")
            update(id) { it.copy(state = State.FAILED, detail = e.message ?: "下载失败") }
        }
    }

    private suspend fun download(context: Context, id: Long, url: String, name: String) {
        // 走 open 不走 execute：整首下载要边读边写、还要按 1% 一跳报进度，不能先读进内存。
        val connection = Http.open(url, tier = Http.Tier.DOWNLOAD, ua = Http.UA_WINDOWS)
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
                // 取消也走这里：半成品必须删掉，否则取消一次就在曲库里留一条 0 秒的空记录
                quietly { resolver.delete(uri, null, null) }
                throw e
            }
        } else {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "Remusic")
            dir.mkdirs()
            val file = File(dir, name)
            try {
                file.outputStream().use { output -> copyWithProgress(connection, id, output) }
            } catch (e: Exception) {
                quietly { file.delete() }
                throw e
            }
            MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), null, null)
        }
    }

    private suspend fun copyWithProgress(connection: HttpURLConnection, id: Long, output: java.io.OutputStream) {
        val total = connection.contentLengthLong.takeIf { it > 0 } ?: -1L
        var written = 0L
        var lastShown = 0f
        connection.inputStream.use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                // 每个 buffer 之间检查一次取消：HttpURLConnection 的读是阻塞的，
                // 取消只能在读完之后生效，所以这里必须主动抛，不然要等这一块读完
                currentCoroutineContext().ensureActive()
                val read = input.read(buffer)
                if (read <= 0) break
                output.write(buffer, 0, read)
                written += read
                if (total > 0) {
                    val p = (written.toFloat() / total).coerceIn(0f, 1f)
                    // 1% 一跳：以前每个 64KB 都 update 一次，一首 10MB 的歌要重建 160 次任务列表，
                    // 而这个列表是全量 map 拷贝 + Compose 快照写入，下载页会跟着抖
                    if (p - lastShown >= PROGRESS_STEP || p >= 1f) {
                        lastShown = p
                        update(id) { it.copy(progress = p) }
                    }
                }
            }
        }
        if (total > 0 && lastShown < 1f) update(id) { it.copy(progress = 1f) }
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
