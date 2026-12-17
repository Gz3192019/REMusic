package com.re.music.play

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.media3.common.util.BitmapLoader
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.re.music.data.Track
import com.re.music.ui.shell.RemoteArtCache
import com.re.music.quietly
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.Executors

/**
 * 通知栏 / 锁屏封面。
 *
 * 之前 [MediaMetadata] 里只有标题、歌手、专辑，**没有任何 artwork 字段** ——
 * media3 的 `DefaultMediaNotificationProvider` 拿不到图，只能画一张空白色块，
 * 于是通知栏和锁屏的封面始终是白的。系统媒体控件（Android 13+ 那条卡片）同样空白。
 *
 * 这里补两件事：
 * 1. [uriOf] 给每首歌算出一个「能取到图」的 URI；
 * 2. [RemusicBitmapLoader] 接管 media3 取图，**复用 App 内已有的三级缓存**
 *    （[RemoteArtCache] 的磁盘/内存、MediaStore、文件内嵌图），
 *    而不是让 media3 拿默认 loader 重新下一次网络。
 *
 * media3 取到 Bitmap 后会塞进 framework 的 `MediaMetadataCompat.ALBUM_ART` 跨进程送给
 * SystemUI，所以本地文件、内嵌图这些「别的进程读不到」的图也能正常显示。
 */
object NotificationArtwork {

    /** 内嵌封面用的私有 scheme，只在本进程内被 [RemusicBitmapLoader] 解析。 */
    private const val SCHEME_LOCAL = "remusic-local"

    /** 通知/锁屏封面边长上限，太大会拖慢通知更新的首帧。 */
    const val TARGET_PX = 1024

    /**
     * 给一条曲目挑封面源。优先级：
     * 1. 在线曲目自带的封面 URL；
     * 2. 本地曲目联网匹配来的封面 URL；
     * 3. 本地曲目 —— 统一走 [SCHEME_LOCAL]，由 loader 先试 MediaStore 专辑封面表，
     *    取不到再读文件内嵌图。
     *
     * 第 3 条为什么不用 `content://media/external/audio/albumart/<id>` 直接给 media3：
     * 不少 ROM 上这张专辑封面表是空的（尤其 Android 10+ 与解锁产物），
     * 一旦取不到就再没有第二次机会，通知只能白着。打包成一个私有 URI 才能"失败往后走"。
     */
    fun uriOf(track: Track): Uri? {
        val remote = track.coverUrl.ifBlank { track.matchedCoverUrl }
        if (remote.isNotBlank()) return runCatching { Uri.parse(remote) }.getOrNull()

        if (track.albumId > 0L || track.path.isNotBlank()) {
            return Uri.Builder()
                .scheme(SCHEME_LOCAL)
                .authority("art")
                .appendQueryParameter("albumId", track.albumId.toString())
                .appendQueryParameter("path", track.path)
                .build()
        }
        return null
    }

    internal fun isLocal(uri: Uri): Boolean = uri.scheme == SCHEME_LOCAL

    internal fun embeddedPath(uri: Uri): String = uri.getQueryParameter("path").orEmpty()

    internal fun albumIdOf(uri: Uri): Long = uri.getQueryParameter("albumId")?.toLongOrNull() ?: 0L

    /** 按最长边采样，避免把 4000px 的专辑图整张读进内存。 */
    internal fun decodeSampled(bytes: ByteArray, targetPx: Int = TARGET_PX): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= targetPx) sample *= 2
        return BitmapFactory.decodeByteArray(
            bytes,
            0,
            bytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample },
        )
    }
}

/**
 * 交给 media3 的取图器。
 *
 * **必须异步**：media3 会在主线程发起 `loadBitmap*`，如果这里同步做网络/解码，
 * 换歌那一下就会卡住 UI 甚至 ANR。
 */
class RemusicBitmapLoader(context: Context) : BitmapLoader {

    private val appContext = context.applicationContext

    /** 通知封面最多同时两张在解，串行池足够，也不跟 UI 抢线程。 */
    private val executor = Executors.newFixedThreadPool(2) { r ->
        Thread(r, "notif-art").apply { isDaemon = true }
    }

    /**
     * 网络封面专用的协程域。
     *
     * 缓存未命中时 [RemoteArtCache.load] 要真下载，不能让它占住上面那两条线程——
     * 原来是在池里 `runBlocking` 同步等，连续换歌时两条线程都被等网络的调用占满，
     * 通知栏封面就一直刷不出来。
     */
    private val artScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        // 服务可能比 UI 先起来（后台恢复播放），这里补一次初始化：
        // 没 init 过的话 RemoteArtCache 下完图不落盘，每次换歌都要重下
        RemoteArtCache.init(appContext)
    }

    override fun supportsMimeType(mimeType: String): Boolean =
        mimeType.startsWith("image/")

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> =
        enqueue {
            NotificationArtwork.decodeSampled(data)
                ?: throw IllegalArgumentException("无法解码封面")
        }

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> {
        if (uri.scheme == "http" || uri.scheme == "https") {
            // 走 App 内的三级缓存：已经显示过的封面直接命中磁盘，不重复下载。
            // 等下载这件事放在 [artScope] 上，不占 notif-art 那两条线程。
            val future = SettableFuture.create<Bitmap>()
            artScope.launch {
                val bitmap = runCatching { RemoteArtCache.load(uri.toString()) }.getOrNull()
                if (bitmap != null) {
                    future.set(bitmap)
                } else {
                    future.setException(IllegalStateException("取不到封面: $uri"))
                }
            }
            return future
        }
        return enqueue {
            val bitmap = when {
                NotificationArtwork.isLocal(uri) -> loadLocal(
                    albumId = NotificationArtwork.albumIdOf(uri),
                    path = NotificationArtwork.embeddedPath(uri),
                )

                else -> loadFromResolver(uri)
            }
            bitmap ?: throw IllegalStateException("取不到封面: $uri")
        }
    }

    /**
     * 本地曲目：专辑封面表 → 文件内嵌图。
     *
     * 两步都要试：albumart 表在部分 ROM 上为空（尤其中文曲库常见的整轨 FLAC 与解锁产物），
     * 而内嵌图在整轨文件里几乎都有。
     */
    private fun loadLocal(albumId: Long, path: String): Bitmap? {
        if (albumId > 0L) {
            val fromStore = loadFromResolver(
                Uri.parse("content://media/external/audio/albumart/$albumId"),
            )
            if (fromStore != null) return fromStore
        }
        return loadFromFile(path)
    }

    private fun loadFromResolver(uri: Uri): Bitmap? = runCatching {
        // 先用 albumart 表；有的 ROM 上这张表是空的，再看文件内嵌图
        val bytes = appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        if (bytes != null && bytes.isNotEmpty()) return@runCatching NotificationArtwork.decodeSampled(bytes)
        null
    }.getOrNull()

    private fun loadFromFile(path: String): Bitmap? {
        if (path.isBlank()) return null
        val retriever = MediaMetadataRetriever()
        var raw: ByteArray? = null
        try {
            retriever.setDataSource(path)
            raw = retriever.embeddedPicture
        } catch (t: Throwable) {
            raw = null
        } finally {
            quietly { retriever.release() }
        }
        if (raw == null || raw.isEmpty()) return null
        return NotificationArtwork.decodeSampled(raw)
    }

    /**
     * 结果放到后台线程算，返回一个「立刻就有、稍后完成」的 future。
     * 失败一律 setException —— media3 那边认异常（返回 null 会走到 NPE）。
     */
    private fun enqueue(block: () -> Bitmap): ListenableFuture<Bitmap> {
        val future = SettableFuture.create<Bitmap>()
        try {
            executor.execute {
                try {
                    future.set(block())
                } catch (t: Throwable) {
                    future.setException(t)
                }
            }
        } catch (t: Throwable) {
            // 线程池已关闭（服务销毁中）：直接给出失败，别把异常吞掉
            future.setException(t)
        }
        return future
    }
}
