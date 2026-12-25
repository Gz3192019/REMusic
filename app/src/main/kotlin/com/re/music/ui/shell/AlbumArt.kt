package com.re.music.ui.shell

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import com.re.music.data.track.CoverOverrideStore
import com.re.music.quietly
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 专辑封面加载。
 *
 * 不引 Coil：现在只需要「按 albumId 取一张小图」，自己开 ContentResolver 更省依赖。
 * 图源是 MediaStore 的 albumart 表，取不到就给内嵌图兜底，再取不到返回 null 由调用方画字母占位。
 *
 * 三级（v0.15.42 加的后两级）：
 * 1. 内存 [cache] / [embeddedCache] —— 按 **字节** 计（原来按条数，一张 512px 约 1MB，滚两屏就被淘汰）；
 * 2. **磁盘** —— 采样后的图压成 JPEG/PNG 存 `filesDir/albumart`，冷启动不再走 MediaStore；
 *    大曲库（500+ 首）时 MediaStore 查询本身就慢，这一层直接把首屏拉起来；
 * 3. MediaStore / 文件内嵌图 —— 真正的数据源。
 *
 * 另外和 [RemoteArtCache] 一样修了「取消被当成失败」：读图跑在独立 [ioScope] 上，
 * 列表滚动导致 LaunchedEffect 取消时，读图仍然继续并把结果落盘。
 */
object AlbumArtCache {

    /** 缩略图尺寸上限，列表/播放页都用这一档，避免把大图整张读进内存。 */
    private const val TARGET_PX = 512

    private const val DISK_DIR = "albumart"
    private const val DISK_LIMIT_BYTES = 80L * 1024 * 1024

    private var appContext: Context? = null

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** 同一个专辑/文件的并发请求合并，避免列表里多个位置同时读同一个封面。 */
    private val inflight = ConcurrentHashMap<String, Deferred<Bitmap?>>()

    /**
     * 内存缓存按 **字节** 计。原来按条数（24 条），一张 512px 封面约 1MB，
     * 滚两屏就被淘汰，往回滑又得重新解码，体感就是封面一阵一阵地慢。
     */
    private val cache = object : LruCache<Long, Bitmap>(memoryBudget()) {
        override fun sizeOf(key: Long, value: Bitmap): Int = value.byteCount
    }

    /** 内嵌封面缓存：解锁出来的文件、以及 MediaStore 没建专辑的散文件都靠它兜底。 */
    private val embeddedCache = object : LruCache<String, Bitmap>(memoryBudget() / 2) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun init(context: Context) {
        val app = context.applicationContext
        if (appContext === app) return
        appContext = app
        ioScope.launch { quietly { trimDisk(File(app.filesDir, DISK_DIR)) } }
    }

    fun cached(albumId: Long): Bitmap? = cache.get(albumId)

    suspend fun load(context: Context, albumId: Long): Bitmap? {
        if (albumId <= 0L) return null
        cached(albumId)?.let { return it }
        val app = appContext ?: context.applicationContext.also { appContext = it }
        val key = "a_$albumId"
        val job = inflight.computeIfAbsent(key) {
            ioScope.async {
                try {
                    readDisk(app, key) ?: loadFromStore(app, albumId)?.also { writeDisk(app, key, it) }
                } finally {
                    inflight.remove(key)
                }
            }
        }
        val bitmap = try {
            job.await()
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            null
        }
        bitmap?.let { cache.put(albumId, it) }
        return bitmap
    }

    /**
     * 从音频文件里取内嵌封面（FLAC 的 PICTURE 块、MP3 的 ID3 APIC、OGG 的 METADATA_BLOCK_PICTURE）。
     *
     * `getEmbeddedPicture` 在 API 29 起标了 deprecated，但只是"建议用别的取图方式"，
     * 实际各机型都还能用；取不到的（老 MP3 无图）返回 null，交给字母占位。
     */
    suspend fun loadEmbedded(context: Context, path: String): Bitmap? {
        if (path.isBlank()) return null
        embeddedCache.get(path)?.let { return it }
        val app = appContext ?: context.applicationContext.also { appContext = it }
        val key = "e_" + md5(path)
        val job = inflight.computeIfAbsent(key) {
            ioScope.async {
                try {
                    readDisk(app, key) ?: loadFromFile(path)?.also { writeDisk(app, key, it) }
                } finally {
                    inflight.remove(key)
                }
            }
        }
        val bitmap = try {
            job.await()
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            null
        }
        bitmap?.let { embeddedCache.put(path, it) }
        return bitmap
    }

    // ---------- 数据源 ----------




    // ---------- 磁盘层 ----------

    private fun memoryBudget(): Int =
        (Runtime.getRuntime().maxMemory() / 12L).coerceIn(4L * 1024 * 1024, 12L * 1024 * 1024).toInt()


    private fun loadFromStore(context: Context, albumId: Long): Bitmap? = runCatching {
        val uri: Uri = ContentUris.withAppendedId(
            Uri.parse("content://media/external/audio/albumart"),
            albumId,
        )
        // 一次读出字节再本地采样：openInputStream 开两次要读两遍 provider
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        if (bytes == null || bytes.isEmpty()) return null
        decodeSampled(bytes)
    }.getOrNull()

    private fun loadFromFile(path: String): Bitmap? = runCatching {
        val retriever = android.media.MediaMetadataRetriever()
        val raw: ByteArray?
        try {
            retriever.setDataSource(path)
            raw = retriever.embeddedPicture
        } finally {
            quietly { retriever.release() }
        }
        if (raw == null || raw.isEmpty()) return null
        decodeSampled(raw)
    }.getOrNull()

    private fun decodeSampled(bytes: ByteArray): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        if (opts.outWidth <= 0) return null
        var sample = 1
        while (opts.outWidth / (sample * 2) >= TARGET_PX) sample *= 2
        return BitmapFactory.decodeByteArray(
            bytes,
            0,
            bytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample },
        )
    }

    private fun diskDir(context: Context): File = File(context.filesDir, DISK_DIR).apply { mkdirs() }

    private fun readDisk(context: Context, name: String): Bitmap? = runCatching {
        val file = File(diskDir(context), "$name.img")
        if (!file.isFile || file.length() == 0L) return null
        // 存的就是采样后的尺寸，直接解
        BitmapFactory.decodeFile(file.absolutePath)
    }.getOrNull()?.takeIf { it.width > 0 }

    private fun writeDisk(context: Context, name: String, bitmap: Bitmap) {
        quietly {
            val dir = diskDir(context)
            val target = File(dir, "$name.img")
            val tmp = File(dir, "$name.img.tmp")
            // 有透明通道的存 PNG（JPEG 会把透明压成黑底），否则 JPEG 更省
            val format = if (bitmap.hasAlpha()) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
            FileOutputStream(tmp).use { out -> bitmap.compress(format, 88, out) }
            if (!tmp.renameTo(target)) {
                target.delete()
                if (!tmp.renameTo(target)) tmp.delete()
            }
        }
    }

    private fun trimDisk(dir: File) {
        val files = dir.listFiles()?.filter { it.isFile } ?: return
        var total = files.sumOf { it.length() }
        if (total <= DISK_LIMIT_BYTES) return
        files.sortedBy { it.lastModified() }.forEach { f ->
            if (total <= DISK_LIMIT_BYTES * 8 / 10) return
            val len = f.length()
            if (f.delete()) total -= len
        }
    }

    private fun md5(raw: String): String =
        MessageDigest.getInstance("MD5")
            .digest(raw.toByteArray())
            .joinToString("") { "%02x".format(it) }
}

/**
 * 组合内一行拿到封面：先给缓存值，再异步补。
 *
 * 顺序是「在线封面 URL → 专辑图 → 文件内嵌图 → 联网匹配封面」：在线曲目只有 URL，
 * 本地曲目走 albumart 表最快；解锁产物（albumId = 0）和没建专辑的散文件，
 * 退回读文件里的内嵌图；都没有时用 LocalMatcher 联网匹配来的 URL（本地曲目的兜底）。
 */
private val localOverrideCache = object : LruCache<String, Bitmap>(16) {}

@Composable
fun rememberAlbumArt(
    albumId: Long,
    path: String = "",
    coverUrl: String = "",
    matchedCoverUrl: String = "",
    overrideCover: String = "",
): ImageBitmap? {
    val context = LocalContext.current
    remember(context) {
        AlbumArtCache.init(context)
        RemoteArtCache.init(context)
        CoverOverrideStore.init(context)
        true
    }
    val isHttpOverride = overrideCover.startsWith("http://", ignoreCase = true) ||
        overrideCover.startsWith("https://", ignoreCase = true)
    val remoteTarget = when {
        isHttpOverride -> overrideCover
        overrideCover.isBlank() -> coverUrl
        else -> ""
    }
    val remoteArt = rememberRemoteArt(remoteTarget)
    var localOverrideArt by remember(overrideCover) {
        mutableStateOf(
            if (overrideCover.isNotBlank() && !isHttpOverride) {
                localOverrideCache.get(overrideCover)?.asImageBitmap()
            } else {
                null
            },
        )
    }
    LaunchedEffect(overrideCover) {
        if (overrideCover.isBlank() || isHttpOverride) {
            localOverrideArt = null
            return@LaunchedEffect
        }
        if (localOverrideArt != null) return@LaunchedEffect
        val loaded = withContext(Dispatchers.IO) {
            runCatching { BitmapFactory.decodeFile(overrideCover) }.getOrNull()
        }
        if (loaded != null) {
            localOverrideCache.put(overrideCover, loaded)
            localOverrideArt = loaded.asImageBitmap()
        }
    }
    var bitmap by remember(albumId, path, matchedCoverUrl) {
        mutableStateOf(AlbumArtCache.cached(albumId)?.asImageBitmap())
    }
    LaunchedEffect(albumId, path, matchedCoverUrl) {
        if (bitmap != null) return@LaunchedEffect
        val fromStore = if (albumId > 0L) AlbumArtCache.load(context, albumId) else null
        val embedded = if (fromStore == null) AlbumArtCache.loadEmbedded(context, path) else null
        val pick = fromStore ?: embedded
        if (pick != null) {
            bitmap = pick.asImageBitmap()
        } else if (matchedCoverUrl.isNotBlank()) {
            RemoteArtCache.load(matchedCoverUrl)?.let { bitmap = it.asImageBitmap() }
        }
    }
    if (overrideCover.isNotBlank()) {
        return (if (isHttpOverride) remoteArt else localOverrideArt) ?: bitmap ?: remoteArt
    }
    return if (coverUrl.isNotBlank()) remoteArt else bitmap
}
