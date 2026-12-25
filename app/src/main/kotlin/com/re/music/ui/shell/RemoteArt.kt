package com.re.music.ui.shell

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import com.re.music.data.net.Http
import com.re.music.quietly
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * 在线封面加载（三级缓存，零第三方依赖）。
 *
 * 之前只有一层「按条数算的 LruCache(12)」：列表滚过 12 个卡片，前面的封面就被淘汰，
 * 往回滑又得重新下载；冷启动、切页、换 tab 全部重下。表现就是「封面加载很慢、有些出不来」。
 *
 * 现在的取图顺序：
 * 1. 内存 [cache] —— 按 **字节** 计（默认上限 maxMemory/8），而不是按张数；
 * 2. 磁盘 [diskDir] —— 下载过就落盘，冷启动直接读，不再走网络；
 * 3. 网络 —— 下载后按 [TARGET_PX] 采样解码（原图常是 1000px+，整张进内存又慢又占地方）。
 *
 * 另外三道闸：
 * - [gate] 限制同时下载数（列表一屏 20 个卡片同时发请求会互相拖慢）；
 * - [inflight] 同一个 URL 的并发请求合并成一次；
 * - [failedAt] 失败负缓存，短时间内不反复重试。
 *
 * v0.15.42 修的两个真问题：
 * 1. **取消被当成失败**。原实现里下载跑在调用方的协程里，列表一滚（LaunchedEffect 取消）
 *    就被当成"这张图加载失败"，写进 [failedAt] 负缓存 5 分钟 —— 于是滚回来的封面全白。
 *    现在下载跑在独立的 [ioScope] 上：调用方取消只是不再等，后台照样下完、落盘、进内存。
 * 2. **磁盘缓存放在 cacheDir**，系统清缓存或空间紧张就被整目录删掉。改放 `filesDir`，
 *    并兼容读取旧 `cacheDir` 里的图（老用户不用重下）。
 */
object RemoteArtCache {

    /** 解码目标边长：列表/胶囊/播放页最大显示约 300dp，512 够用且省内存。 */
    private const val TARGET_PX = 512

    /** 同时下载数上限。 */
    private const val MAX_PARALLEL = 5

    /** 失败后多久允许重试（原 5 分钟太长：一次弱网抖动就白一片）。 */
    private const val FAIL_TTL_MS = 90_000L

    /** 磁盘缓存上限，超了按修改时间清最旧的。 */
    private const val DISK_LIMIT_BYTES = 120L * 1024 * 1024
    private const val TRIM_TRIGGER_BYTES = 8L * 1024 * 1024
    private const val TRIM_MIN_INTERVAL_MS = 5L * 60L * 1000L

    private var appContext: Context? = null

    /** 独立作用域：下载不随调用的 Composable 一起被取消。 */
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val cache = object : LruCache<String, Bitmap>(memoryBudget()) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    private val failedAt = ConcurrentHashMap<String, Long>()
    private val inflight = ConcurrentHashMap<String, Deferred<Bitmap?>>()
    private val gate = Semaphore(MAX_PARALLEL)
    /** 新落盘字节累计与上次裁剪时间：避免只在冷启动裁一次、长会话把磁盘撑过上限 */
    private val bytesSinceTrim = AtomicLong(0)
    private val lastTrimAt = AtomicLong(0)

    /** 必须在任何 load 之前调一次；重复调用无副作用。 */
    fun init(context: Context) {
        val app = context.applicationContext
        if (appContext === app) return
        appContext = app
        // 首次初始化顺手清一次磁盘超额（后台，不挡 UI）
        ioScope.launch {
            quietly { trimDisk(File(app.filesDir, DISK_DIR)) }
        }
    }

    fun cached(url: String): Bitmap? = if (url.isBlank()) null else cache.get(url)

    suspend fun load(url: String): Bitmap? {
        if (url.isBlank()) return null
        cached(url)?.let { return it }
        // 刚失败过的直接放过：列表重组时每帧都会问一次，不挡会刷满空请求
        val failed = failedAt[url]
        if (failed != null && System.currentTimeMillis() - failed < FAIL_TTL_MS) return null

        // 同 URL 只下一份：并发来的都等同一个 Deferred。
        // 注意这里跑在 ioScope 上 —— 调用方取消只是不再等，下载本身继续。
        val job = inflight.computeIfAbsent(url) { u -> ioScope.async { fetch(u) } }
        return try {
            job.await()
        } catch (c: kotlinx.coroutines.CancellationException) {
            throw c
        } catch (t: Throwable) {
            null
        }
    }


    // ---------- 磁盘层 ----------











    private const val DISK_DIR = "artcache"

    private fun memoryBudget(): Int =
        (Runtime.getRuntime().maxMemory() / 8L).coerceIn(8L * 1024 * 1024, 24L * 1024 * 1024).toInt()


    /** 真正的取图：读盘 → 下载；只有真失败才写负缓存。 */
    private suspend fun fetch(url: String): Bitmap? {
        var result: Bitmap? = null
        try {
            result = gate.withPermit {
                withContext(Dispatchers.IO) { loadFromDisk(url) ?: download(url) }
            }
        } catch (t: Throwable) {
            result = null
        }
        if (result != null) {
            cache.put(url, result)
            failedAt.remove(url)
        } else {
            failedAt[url] = System.currentTimeMillis()
        }
        inflight.remove(url)
        return result
    }

    /** 写盘位置固定在新目录（filesDir）；读的时候再兼容旧的 cacheDir。 */
    private fun writeFile(url: String): File? = appContext?.let { ctx ->
        File(ctx.filesDir, DISK_DIR).apply { mkdirs() }.let { dir -> File(dir, md5(url) + ".img") }
    }

    private fun readFile(url: String): File? {
        val ctx = appContext ?: return null
        val name = md5(url) + ".img"
        val current = File(File(ctx.filesDir, DISK_DIR), name)
        if (current.isFile && current.length() > 0) return current
        // 兼容上一版放在 cacheDir 的图
        val legacy = File(File(ctx.cacheDir, DISK_DIR), name)
        if (legacy.isFile && legacy.length() > 0) return legacy
        return null
    }

    private fun loadFromDisk(url: String): Bitmap? = runCatching {
        val file = readFile(url) ?: return null
        val path = file.absolutePath
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, opts)
        if (opts.outWidth <= 0) {
            file.delete()
            return null
        }
        BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sampleFor(opts) })
    }.getOrNull()

    private fun download(url: String): Bitmap? {
        // 数据源大多已把 http 换成 https，个别平台仍给明文；明文被系统拦掉时自动升一次协议
        var raw = readBytes(url)
        if (raw == null && url.startsWith("http://")) {
            raw = readBytes("https://" + url.removePrefix("http://"))
        }
        val bytes = raw ?: return null

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val bitmap = BitmapFactory.decodeByteArray(
            bytes,
            0,
            bytes.size,
            BitmapFactory.Options().apply { inSampleSize = sampleFor(bounds) },
        ) ?: return null

        // 落盘（写 tmp 再 rename，避免半截文件）
        quietly {
            val target = writeFile(url) ?: return@quietly
            val tmp = File(target.parentFile, "${target.name}.tmp")
            tmp.outputStream().use { out -> out.write(bytes) }
            val written = !tmp.renameTo(target).also {
                if (!it) {
                    target.delete()
                    tmp.renameTo(target)
                }
            }
            if (tmp.exists()) tmp.delete()
            if (written) maybeTrimAfterWrite(target.parentFile, bytes.size.toLong())
        }
        return bitmap
    }

    private fun readBytes(url: String): ByteArray? = runCatching {
        // 一次请求拿到全部字节，再本地采样两次解码；比「读 bounds + 二次下载」省一半时间。
        // disconnect=true：图片是「拿完就不再用」的一次性请求，不占连接池。
        val resp = Http.execute(
            url = url,
            tier = Http.Tier.COVER,
            ua = Http.UA_WINDOWS,
            headers = mapOf("Referer" to refererFor(url)),
            disconnect = true,
        )
        if (!resp.ok) return@runCatching null
        resp.bytes
    }.getOrNull()?.takeIf { it.isNotEmpty() }

    private fun sampleFor(opts: BitmapFactory.Options): Int {
        var sample = 1
        while (opts.outWidth / (sample * 2) >= TARGET_PX) sample *= 2
        return sample
    }

    /** 长会话里新图片累计到 8MB 且距上次裁剪超过 5 分钟，再跑一次磁盘裁剪。 */
    private fun maybeTrimAfterWrite(dir: File?, writtenBytes: Long) {
        if (dir == null) return
        val pending = bytesSinceTrim.addAndGet(writtenBytes)
        if (pending < TRIM_TRIGGER_BYTES) return
        val now = System.currentTimeMillis()
        val last = lastTrimAt.get()
        if (now - last < TRIM_MIN_INTERVAL_MS) return
        if (!lastTrimAt.compareAndSet(last, now)) return
        bytesSinceTrim.set(0)
        trimDisk(dir)
    }

    /** 磁盘超额清理：按最后修改时间从旧到新删，直到降到 80% 上限。 */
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

    /** 网易云和 QQ 的图床都会校验 Referer，缺了容易 403。 */
    private fun refererFor(url: String): String = when {
        url.contains("music.126.net") || url.contains("music.163.com") -> "https://music.163.com/"
        url.contains("gtimg.cn") -> "https://y.qq.com/"
        url.contains("kugou.com") || url.contains("kglh.com") -> "https://www.kugou.com/"
        url.contains("kuwo.cn") -> "https://www.kuwo.cn/"
        url.contains("migu.cn") || url.contains("music.migu.cn") -> "https://music.migu.cn/"
        else -> "https://music.163.com/"
    }
}

/** 给一行封面用：先给缓存，再异步补，拿不到就返回 null 交给调用方画占位。 */
@Composable
fun rememberRemoteArt(url: String): ImageBitmap? {
    val context = LocalContext.current
    remember(context) {
        RemoteArtCache.init(context)
        true
    }
    // 内存里已经有的直接同步上屏，避免先画一帧占位再闪成图片
    var bitmap by remember(url) { mutableStateOf(RemoteArtCache.cached(url)?.asImageBitmap()) }
    LaunchedEffect(url) {
        if (url.isBlank()) return@LaunchedEffect
        if (bitmap == null) {
            RemoteArtCache.load(url)?.let { bitmap = it.asImageBitmap() }
        }
    }
    return bitmap
}
