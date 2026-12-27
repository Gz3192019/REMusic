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
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import com.re.music.data.SettingsStore
import com.re.music.data.net.Http
import com.re.music.data.online.OnlineSong
import com.re.music.data.online.Resolve
import com.re.music.data.online.Source
import com.re.music.data.util.AtomicWrite
import com.re.music.data.util.DiagLog
import com.re.music.quietly
import java.io.File
import java.net.HttpURLConnection
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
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
import org.json.JSONArray
import org.json.JSONObject

/**
 * 在线曲目下载（下载到系统音乐库，不是应用私有目录）。
 *
 * 走 MediaStore 的 `IS_PENDING` 流程：先插一条占位记录再写入，写完把 pending 清掉，
 * 这样下载中途不会以"半个文件"出现在别的播放器里。
 * API < 29 没有 RELATIVE_PATH，退回公共 Music 目录 + 手动触发媒体扫描。
 *
 * v1.0.64：任务表落盘到 `filesDir/download_jobs.json`（AtomicWrite 原子写），
 * 重开 App 后仍能区分「正在下载 / 失败可重试」与「已下载」；下载页拆成两个操作页签。
 * 上次进程被杀时还没完成的任务会标成「上次下载中断」，由用户点重试重新解析直链。
 *
 * 并发上限 [MAX_PARALLEL] 个：连点十几个下载时不会十几个线程一起抢带宽，
 * 剩下的在 [State.QUEUED] 里排队。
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
        // ---- 在线曲目身份（重试时重新解析直链；也用于同一首歌去重）----
        val album: String = "",
        val coverUrl: String = "",
        val durationMs: Long = 0L,
        val onlineSource: String = "",
        val onlineId: String = "",
        val onlineExtra: String = "",
        val onlineMediaMid: String = "",
        // ---- 下载完成后的落盘位置 ----
        val fileName: String = "",
        val fileUri: String = "",
        val filePath: String = "",
        /** 保存目录的展示名，例如 Music/Remusic 或用户选的目录。 */
        val dirLabel: String = "",
        val createdAt: Long = 0L,
        val finishedAt: Long = 0L,
    ) {
        /** 同一首歌的身份：在线曲目按 源+id，其它退回直链。 */
        val identity: String
            get() = if (onlineId.isNotBlank()) "$onlineSource:$onlineId" else url
    }

    enum class State { QUEUED, RUNNING, DONE, FAILED, CANCELED }

    const val DEFAULT_DIR_LABEL = "Music/Remusic"

    /** 当前设置里的下载目录展示名；没设自定义目录就是默认 Music/Remusic。 */
    fun dirLabel(context: Context): String {
        val custom = SettingsStore(context).downloadDirLabel
        return custom.ifBlank { DEFAULT_DIR_LABEL }
    }

    fun isUsingCustomDir(context: Context): Boolean =
        SettingsStore(context).downloadDirUri.isNotBlank()

    private const val JOBS_FILE = "download_jobs.json"
    private const val MAX_PARALLEL = 2
    private const val PROGRESS_STEP = 0.01f
    private const val PROGRESS_SAVE_STEP = 0.10f

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val saveScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private val nextId = AtomicLong(1)
    private val gate = Semaphore(MAX_PARALLEL)
    private val handles = ConcurrentHashMap<Long, CoroutineJob>()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var loaded = false

    var jobs by mutableStateOf<List<Job>>(emptyList())
        private set

    /** 下完/删除几首，UI 拿它来触发重新扫库。 */
    var completedCount by mutableStateOf(0)
        private set

    /** 启动时读一次任务表；重复调用安全。 */
    @Synchronized
    fun init(context: Context) {
        val app = context.applicationContext
        appContext = app
        if (loaded) return
        loaded = true
        val saved = runCatching { readJobs(app) }.getOrDefault(emptyList())
        if (saved.isNotEmpty()) {
            val maxId = saved.maxOfOrNull { it.id } ?: 0L
            if (maxId >= nextId.get()) nextId.set(maxId + 1)
            var changed = false
            jobs = saved.map { job ->
                if (job.state == State.QUEUED || job.state == State.RUNNING) {
                    changed = true
                    job.copy(
                        state = State.FAILED,
                        progress = 0f,
                        detail = "上次下载中断，点「重试」继续",
                    )
                } else {
                    job
                }
            }
            if (changed) persistNow()
        }
    }

    /**
     * 加入下载队列。
     * @param song 在线曲目快照（可选）；带它就支持失败重试时重新解析直链，也按歌曲身份去重。
     */
    fun enqueue(
        context: Context,
        url: String,
        title: String,
        artist: String,
        source: String,
        song: OnlineSong? = null,
    ) {
        if (url.isBlank()) return
        init(context)
        val identity = song?.let { "${it.source.name}:${it.id}" }.orEmpty()
        // 同一首歌（或同一个直链）已经在排队/在跑/已下好就不再重复插
        val dup = jobs.any { job ->
            val sameSong = if (identity.isNotBlank()) {
                job.identity == identity &&
                    (job.state == State.QUEUED || job.state == State.RUNNING || job.state == State.DONE)
            } else {
                job.url == url && job.state != State.FAILED && job.state != State.CANCELED
            }
            sameSong
        }
        if (dup) return
        val id = nextId.getAndIncrement()
        val job = Job(
            id = id,
            title = title,
            artist = artist,
            source = source,
            state = State.QUEUED,
            url = url,
            album = song?.album.orEmpty(),
            coverUrl = song?.coverUrl.orEmpty(),
            durationMs = song?.durationMs ?: 0L,
            onlineSource = song?.source?.name.orEmpty(),
            onlineId = song?.id.orEmpty(),
            onlineExtra = song?.extra.orEmpty(),
            onlineMediaMid = song?.mediaMid.orEmpty(),
            createdAt = System.currentTimeMillis(),
        )
        jobs = jobs + job
        persistNow()
        launchDownload(context.applicationContext, id)
    }

    /** 重试一条失败/取消的任务；在线曲目会先重新解析直链，避免旧直链过期。 */
    fun retry(context: Context, id: Long) {
        init(context)
        val current = jobs.firstOrNull { it.id == id } ?: return
        if (current.state == State.QUEUED || current.state == State.RUNNING || current.state == State.DONE) return
        val app = context.applicationContext
        update(id, persist = true) {
            it.copy(state = State.QUEUED, progress = 0f, detail = "", finishedAt = 0L)
        }
        val handle = scope.launch {
            gate.withPermit {
                var job = jobs.firstOrNull { it.id == id } ?: return@withPermit
                if (job.state == State.CANCELED) return@withPermit
                var url = job.url
                if (job.onlineId.isNotBlank()) {
                    val outcome = runCatching { Resolve.attempt(songOf(job), force = true) }.getOrNull()
                    val fresh = outcome?.url
                    if (!fresh.isNullOrBlank()) {
                        url = fresh
                        update(id) { it.copy(url = fresh) }
                        job = job.copy(url = fresh)
                    } else if (url.isBlank()) {
                        update(id, persist = true) {
                            it.copy(
                                state = State.FAILED,
                                detail = outcome?.reason?.ifBlank { null } ?: "重新解析直链失败",
                            )
                        }
                        return@withPermit
                    }
                }
                if (url.isBlank()) {
                    update(id, persist = true) { it.copy(state = State.FAILED, detail = "没有可用下载地址") }
                    return@withPermit
                }
                run(app, id, url, job.title, job.artist)
            }
        }
        handles[id] = handle
        handle.invokeOnCompletion { handles.remove(id) }
    }

    /** 取消一条排队中/进行中的任务；已经完成的不动。 */
    fun cancel(id: Long) {
        val current = jobs.firstOrNull { it.id == id } ?: return
        if (current.state != State.QUEUED && current.state != State.RUNNING) return
        val handle = handles.remove(id)
        // 还在等闸门（没真正开始）的，协程体根本不会跑，状态得在这里落；
        // 已经在跑的交给 run() 的 CancellationException 分支去标。
        update(id, persist = true) {
            if (it.state == State.QUEUED) it.copy(state = State.CANCELED, detail = "已取消") else it
        }
        handle?.cancel()
    }

    /** 清理失败/取消的任务记录（保留已下载列表）。 */
    fun clearInactive() {
        jobs = jobs.filter { it.state == State.QUEUED || it.state == State.RUNNING || it.state == State.DONE }
        persistNow()
    }

    /** 删除一条失败/取消记录（不碰文件）。 */
    fun removeRecord(id: Long) {
        val job = jobs.firstOrNull { it.id == id } ?: return
        if (job.state == State.QUEUED || job.state == State.RUNNING) return
        jobs = jobs.filterNot { it.id == id }
        persistNow()
    }

    /** 删除一首已下载的曲目：同时删掉媒体库文件与任务记录。 */
    @Suppress("UseKtx")
    fun deleteDownloaded(context: Context, id: Long) {
        val job = jobs.firstOrNull { it.id == id } ?: return
        if (job.state != State.DONE) return
        val app = context.applicationContext
        if (job.fileUri.isNotBlank()) {
            quietly { app.contentResolver.delete(job.fileUri.toUri(), null, null) }
        } else if (job.filePath.isNotBlank()) {
            val file = File(job.filePath)
            quietly {
                if (file.delete()) {
                    MediaScannerConnection.scanFile(app, arrayOf(file.absolutePath), null, null)
                }
            }
        }
        jobs = jobs.filterNot { it.id == id }
        persistNow()
        completedCount++
    }

    private fun launchDownload(app: Context, id: Long) {
        val job = jobs.firstOrNull { it.id == id } ?: return
        val handle = scope.launch {
            gate.withPermit { run(app, id, job.url, job.title, job.artist) }
        }
        handles[id] = handle
        handle.invokeOnCompletion { handles.remove(id) }
    }

    private fun update(id: Long, persist: Boolean = false, block: (Job) -> Job) {
        jobs = jobs.map { if (it.id == id) block(it) else it }
        if (persist) persistNow()
    }

    private suspend fun run(context: Context, id: Long, url: String, title: String, artist: String) {
        // 从队列里出来时可能已经被 cancel() 标成取消了（一两毫秒的窗口），再守一次
        val state = jobs.firstOrNull { it.id == id }?.state
        if (state == State.CANCELED || state == null) return
        update(id, persist = true) { it.copy(state = State.RUNNING, progress = 0f, detail = "") }
        val ext = extensionOf(url)
        val job = jobs.firstOrNull { it.id == id }
        val rawSource = job?.onlineSource.orEmpty().ifBlank { job?.source.orEmpty() }
        val sourceLabel = Source.entries.firstOrNull { it.name.equals(rawSource, ignoreCase = true) || it.label == rawSource }?.label
            ?: rawSource.ifBlank { "在线" }
        val name = DownloadNameModel.buildFileName(
            template = SettingsStore(context).downloadNameTemplate,
            title = title.ifBlank { deriveName(url).substringBeforeLast('.') },
            artist = artist,
            album = job?.album.orEmpty(),
            sourceLabel = sourceLabel,
            ext = ext,
            fallbackName = sanitize(deriveName(url)),
        )
        try {
            val saved = download(context, id, url, name)
            completedCount++
            update(id, persist = true) {
                it.copy(
                    state = State.DONE,
                    progress = 1f,
                    detail = "已保存到 ${saved.dirLabel}",
                    fileName = saved.fileName,
                    fileUri = saved.fileUri,
                    filePath = saved.filePath,
                    dirLabel = saved.dirLabel,
                    finishedAt = System.currentTimeMillis(),
                )
            }
        } catch (c: CancellationException) {
            update(id, persist = true) { it.copy(state = State.CANCELED, progress = 0f, detail = "已取消") }
            throw c
        } catch (e: Exception) {
            DiagLog.event("download", "下载失败（$name）：${e.javaClass.simpleName}: ${e.message ?: "无消息"}")
            update(id, persist = true) {
                it.copy(state = State.FAILED, progress = 0f, detail = e.message ?: "下载失败")
            }
        }
    }

    private data class SavedFile(
        val fileName: String,
        val fileUri: String,
        val filePath: String,
        val dirLabel: String,
    )

    private suspend fun download(context: Context, id: Long, url: String, name: String): SavedFile {
        val connection = Http.open(url, tier = Http.Tier.DOWNLOAD, ua = Http.UA_WINDOWS)
        require(connection.responseCode in 200..299) { "HTTP ${connection.responseCode}" }

        // 用户选了自定义目录（SAF）：优先写这里；目录被删除/权限被回收就退回默认目录。
        val prefs = SettingsStore(context)
        val customUri = prefs.downloadDirUri
        val customLabel = prefs.downloadDirLabel
        if (customUri.isNotBlank()) {
            val tree = runCatching { DocumentFile.fromTreeUri(context, customUri.toUri()) }.getOrNull()
            if (tree != null && tree.exists() && tree.isDirectory && tree.canWrite()) {
                val doc = runCatching { tree.createFile(mimeOf(name), name) }.getOrNull()
                if (doc != null) {
                    try {
                        val output = context.contentResolver.openOutputStream(doc.uri, "w")
                            ?: throw IllegalStateException("打不开输出流")
                        output.use { copyWithProgress(connection, id, it) }
                        val finalName = doc.name ?: name
                        quietly {
                            MediaScannerConnection.scanFile(context, arrayOf(doc.uri.toString()), null, null)
                        }
                        return SavedFile(
                            fileName = finalName,
                            fileUri = doc.uri.toString(),
                            filePath = "",
                            dirLabel = customLabel.ifBlank { DEFAULT_DIR_LABEL },
                        )
                    } catch (e: Exception) {
                        quietly { doc.delete() }
                        throw e
                    }
                }
            }
            // 权限失效时清掉自定义目录，避免每次都失败一次再回退
            if (tree == null || !tree.exists() || !tree.canWrite()) {
                prefs.downloadDirUri = ""
                prefs.downloadDirLabel = ""
            }
        }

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
            return SavedFile(name, uri.toString(), "", DEFAULT_DIR_LABEL)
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
            return SavedFile(name, "", file.absolutePath, DEFAULT_DIR_LABEL)
        }
    }

    private suspend fun copyWithProgress(connection: HttpURLConnection, id: Long, output: java.io.OutputStream) {
        val total = connection.contentLengthLong.takeIf { it > 0 } ?: -1L
        var written = 0L
        var lastShown = 0f
        var lastSaved = 0f
        connection.inputStream.use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                // 每个 buffer 之间检查一次取消：HttpURLConnection 的读是阻塞的
                currentCoroutineContext().ensureActive()
                val read = input.read(buffer)
                if (read <= 0) break
                output.write(buffer, 0, read)
                written += read
                if (total > 0) {
                    val p = (written.toFloat() / total).coerceIn(0f, 1f)
                    if (p - lastShown >= PROGRESS_STEP || p >= 1f) {
                        lastShown = p
                        // 每 10% 才落一次盘，避免高频写 JSON
                        val save = p - lastSaved >= PROGRESS_SAVE_STEP || p >= 1f
                        if (save) lastSaved = p
                        update(id, persist = save) { it.copy(progress = p) }
                    }
                }
            }
        }
        if (total > 0 && lastShown < 1f) update(id) { it.copy(progress = 1f) }
    }

    private fun songOf(job: Job): OnlineSong = OnlineSong(
        source = runCatching { Source.valueOf(job.onlineSource) }.getOrDefault(Source.NETEASE),
        id = job.onlineId,
        title = job.title,
        artist = job.artist,
        album = job.album,
        durationMs = job.durationMs,
        extra = job.onlineExtra,
        coverUrl = job.coverUrl,
        mediaMid = job.onlineMediaMid,
    )

    // ---------- 任务表持久化 ----------

    private fun persistNow() {
        val app = appContext ?: return
        val snapshot = jobs
        saveScope.launch {
            runCatching { writeToDisk(app, snapshot) }
                .onFailure { DiagLog.event("download", "任务表写入失败：${it.javaClass.simpleName}: ${it.message ?: "无消息"}") }
        }
    }

    private fun writeToDisk(context: Context, list: List<Job>) {
        val arr = JSONArray()
        list.forEach { job ->
            arr.put(
                JSONObject()
                    .put("id", job.id)
                    .put("title", job.title)
                    .put("artist", job.artist)
                    .put("source", job.source)
                    .put("state", job.state.name)
                    .put("progress", job.progress.toDouble())
                    .put("detail", job.detail)
                    .put("url", job.url)
                    .put("album", job.album)
                    .put("coverUrl", job.coverUrl)
                    .put("durationMs", job.durationMs)
                    .put("onlineSource", job.onlineSource)
                    .put("onlineId", job.onlineId)
                    .put("onlineExtra", job.onlineExtra)
                    .put("onlineMediaMid", job.onlineMediaMid)
                    .put("fileName", job.fileName)
                    .put("fileUri", job.fileUri)
                    .put("filePath", job.filePath)
                    .put("dirLabel", job.dirLabel)
                    .put("createdAt", job.createdAt)
                    .put("finishedAt", job.finishedAt),
            )
        }
        AtomicWrite.text(File(context.filesDir, JOBS_FILE), arr.toString())
    }

    private fun readJobs(context: Context): List<Job> {
        val file = File(context.filesDir, JOBS_FILE)
        if (!file.isFile) return emptyList()
        val arr = JSONArray(file.readText())
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optLong("id", 0L)
                if (id <= 0L) continue
                val state = runCatching { State.valueOf(o.optString("state")) }.getOrDefault(State.FAILED)
                add(
                    Job(
                        id = id,
                        title = o.optString("title"),
                        artist = o.optString("artist"),
                        source = o.optString("source"),
                        state = state,
                        progress = o.optDouble("progress", 0.0).toFloat().coerceIn(0f, 1f),
                        detail = o.optString("detail"),
                        url = o.optString("url"),
                        album = o.optString("album"),
                        coverUrl = o.optString("coverUrl"),
                        durationMs = o.optLong("durationMs"),
                        onlineSource = o.optString("onlineSource"),
                        onlineId = o.optString("onlineId"),
                        onlineExtra = o.optString("onlineExtra"),
                        onlineMediaMid = o.optString("onlineMediaMid"),
                        fileName = o.optString("fileName"),
                        fileUri = o.optString("fileUri"),
                        filePath = o.optString("filePath"),
                        dirLabel = o.optString("dirLabel").ifBlank { DEFAULT_DIR_LABEL },
                        createdAt = o.optLong("createdAt"),
                        finishedAt = o.optLong("finishedAt"),
                    ),
                )
            }
        }
    }

    private fun deriveName(url: String): String {
        val path = url.substringBefore('?').substringAfterLast('/')
        val base = if (path.isBlank() || !path.contains('.')) "remusic_${System.currentTimeMillis()}" else path
        return if (base.contains('.')) base else "$base.mp3"
    }

    private fun extensionOf(url: String): String {
        val lower = url.lowercase()
        val pathExt = lower.substringBefore('?').substringAfterLast('/', "")
            .substringAfterLast('.', "")
        val known = setOf("mp3", "flac", "m4a", "aac", "wav", "ogg", "opus", "wma", "ape")
        if (pathExt in known) return pathExt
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

    private fun sanitize(name: String): String =
        name.replace(Regex("""[\\/:*?"<>|\u0000-\u001F]"""), "_").take(120)
}
