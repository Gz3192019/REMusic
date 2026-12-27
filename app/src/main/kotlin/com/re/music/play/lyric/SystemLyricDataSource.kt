package com.re.music.play.lyric

import android.content.Context
import android.graphics.Bitmap
import androidx.core.graphics.createBitmap
import androidx.core.graphics.get
import androidx.core.graphics.scale
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Shader
import com.re.music.data.Track
import com.re.music.data.lyrics.LyricLine
import com.re.music.data.lyrics.LyricsLoader
import com.re.music.data.online.OnlineSearch
import com.re.music.data.online.OnlineSong
import com.re.music.data.online.Source
import com.re.music.play.NotificationArtwork
import com.re.music.play.RemusicBitmapLoader
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 超级岛 / 状态栏歌词的后台数据读取层。
 *
 * 兼容性原则：
 * 1. **只读共享缓存，不抢 UI 歌词来源状态**：AppShell 加载过的歌词会写入 [OnlineSearch] 的 v2 磁盘/内存缓存，
 *    这里用与 AppShell 完全相同的缓存 key 读取，UI 已加载的歌词（含跨源逐字补齐）后台 0 网络直接命中；
 *    不调用 `LyricOriginTracker.publish`，避免后台刷新覆盖歌词页正在展示的来源标签。
 * 2. **本地歌曲**先读缓存、再读旁挂 `.lrc/.krc/.qrc/.ttml` 与内嵌标签（[LyricsLoader]）；
 *    在线歌曲缓存未命中时再走 [OnlineSearch.lyrics]（自带 12 小时缓存、跨源兜底与负缓存）。
 * 3. **封面**复用 [RemusicBitmapLoader]（MediaStore 专辑封面 → 文件内嵌图 → 在线封面三级缓存），
 *    不新开图片下载栈，避免与通知栏封面抢连接。
 */
class SystemLyricDataSource(context: Context) {

    private val appContext = context.applicationContext
    private val bitmapLoader by lazy { RemusicBitmapLoader(appContext) }

    private val lock = Any()
    private val lyricMemory = object : LinkedHashMap<String, List<LyricLine>>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<LyricLine>>?): Boolean =
            size > MAX_MEMORY_LYRICS
    }

    private var coverKey: String? = null
    private var coverBitmap: Bitmap? = null

    init {
        OnlineSearch.initLyricsCache(appContext)
    }

    fun memoryCachedLyrics(track: Track): List<LyricLine>? = synchronized(lock) {
        lyricMemory[lyricCacheKey(track)]
    }

    suspend fun loadLyrics(track: Track): List<LyricLine> {
        val overrideText = com.re.music.data.track.TrackOverrideStore.lyricFor(appContext, track.id)
        if (overrideText.isNotBlank()) {
            val custom = LyricsLoader.parseText(overrideText)
            if (custom.isNotEmpty()) return custom
        }
        val memKey = lyricCacheKey(track)
        memoryCachedLyrics(track)?.let { return it }

        val cacheSong = lyricCacheSong(track)
        // 1. v2 统一歌词缓存（含 App 内手动换源、跨源逐字补齐结果）
        val cached = runCatching { OnlineSearch.cachedLyricEntry(cacheSong) }.getOrNull()
        if (cached != null && cached.lines.isNotEmpty()) {
            putMemory(memKey, cached.lines)
            return cached.lines
        }

        // 2. 本地旁挂与内嵌歌词（纯本地 IO，不耗流量）
        if (track.onlineId.isBlank() && track.path.isNotBlank()) {
            val local = runCatching {
                LyricsLoader.load(appContext, track.path, track.title, track.artist)
            }.getOrDefault(emptyList())
            if (local.isNotEmpty()) {
                putMemory(memKey, local)
                return local
            }
        }

        // 3. 在线曲目本源 + 跨源兜底（OnlineSearch 自带负缓存防无词歌曲反复请求）
        if (track.onlineId.isNotBlank()) {
            val remote = runCatching { OnlineSearch.lyrics(cacheSong) }.getOrDefault(emptyList())
            if (remote.isNotEmpty()) {
                putMemory(memKey, remote)
                return remote
            }
        }
        return emptyList()
    }

    private fun putMemory(key: String, lines: List<LyricLine>) {
        synchronized(lock) {
            lyricMemory[key] = lines
        }
    }

    private fun lyricCacheKey(track: Track): String =
        "${track.id}|${track.onlineSource}|${track.onlineId}|${track.durationMs}"

    /** 与 AppShell 的 `onlineSongOf` / `localWordCacheSong` 缓存键保持一致。 */
    private fun lyricCacheSong(track: Track): OnlineSong {
        if (track.onlineId.isNotBlank()) {
            val source = runCatching { Source.valueOf(track.onlineSource) }.getOrDefault(Source.NETEASE)
            return OnlineSong(
                source = source,
                id = track.onlineId,
                title = track.title,
                artist = track.artist,
                album = track.album,
                durationMs = track.durationMs,
                extra = track.onlineExtra,
                coverUrl = track.coverUrl,
                mediaMid = track.onlineMediaMid,
            )
        }
        return OnlineSong(
            source = Source.KUGOU,
            id = "local_word_v1_${track.id}",
            title = track.title,
            artist = track.artist,
            album = track.album,
            durationMs = track.durationMs,
        )
    }

    suspend fun loadCover(track: Track): Bitmap? {
        val key = "${track.coverUrl}|${track.matchedCoverUrl}|${track.albumId}|${track.path}"
        synchronized(lock) {
            if (coverKey == key) return coverBitmap
        }
        val uri = NotificationArtwork.uriOf(track) ?: return null
        val future = bitmapLoader.loadBitmap(uri)
        val bitmap = withContext(Dispatchers.IO) {
            runCatching { future.get(8, TimeUnit.SECONDS) }.getOrNull()
        }
        synchronized(lock) {
            coverKey = key
            coverBitmap = bitmap
        }
        return bitmap
    }

    companion object {
        private const val MAX_MEMORY_LYRICS = 24
        const val DEFAULT_ACCENT_COLOR = 0xFF3482FF.toInt()

        /**
         * 与 App 内 `ArtworkColor.extractArtworkColor` 同思路的封面取色：
         * 32×32 网格采样，跳过过暗/过亮像素并按饱和度加权，灰底不压鲜艳主色。
         */
        fun extractAccentColor(bitmap: Bitmap?): Int {
            if (bitmap == null || bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
                return DEFAULT_ACCENT_COLOR
            }
            return runCatching {
                val width = bitmap.width
                val height = bitmap.height
                val stepX = (width / 32).coerceAtLeast(1)
                val stepY = (height / 32).coerceAtLeast(1)
                var rSum = 0.0
                var gSum = 0.0
                var bSum = 0.0
                var wSum = 0.0
                var fallbackR = 0.0
                var fallbackG = 0.0
                var fallbackB = 0.0
                var fallbackCount = 0

                var y = stepY / 2
                while (y < height) {
                    var x = stepX / 2
                    while (x < width) {
                        val pixel = bitmap[x, y]
                        val alpha = (pixel ushr 24) and 0xFF
                        if (alpha >= 128) {
                            val r = (pixel shr 16) and 0xFF
                            val g = (pixel shr 8) and 0xFF
                            val b = pixel and 0xFF
                            fallbackR += r
                            fallbackG += g
                            fallbackB += b
                            fallbackCount++
                            val rf = r / 255f
                            val gf = g / 255f
                            val bf = b / 255f
                            val maxC = maxOf(rf, gf, bf)
                            val minC = minOf(rf, gf, bf)
                            val lum = 0.2126f * rf + 0.7152f * gf + 0.0722f * bf
                            if (lum in 0.05f..0.95f) {
                                val sat = if (maxC == 0f) 0f else (maxC - minC) / maxC
                                val w = 0.25 + sat * 1.75
                                rSum += r * w
                                gSum += g * w
                                bSum += b * w
                                wSum += w
                            }
                        }
                        x += stepX
                    }
                    y += stepY
                }
                if (wSum > 0.0) {
                    val color = (0xFF shl 24) or
                        ((rSum / wSum).toInt().coerceIn(0, 255) shl 16) or
                        ((gSum / wSum).toInt().coerceIn(0, 255) shl 8) or
                        (bSum / wSum).toInt().coerceIn(0, 255)
                    color
                } else if (fallbackCount > 0) {
                    (0xFF shl 24) or
                        ((fallbackR / fallbackCount).toInt().coerceIn(0, 255) shl 16) or
                        ((fallbackG / fallbackCount).toInt().coerceIn(0, 255) shl 8) or
                        (fallbackB / fallbackCount).toInt().coerceIn(0, 255)
                } else {
                    DEFAULT_ACCENT_COLOR
                }
            }.getOrDefault(DEFAULT_ACCENT_COLOR)
        }

        /** 生成指定尺寸圆角 Bitmap（超级岛大岛头像/通知封面复用，防止 SystemUI 拉伸变形）。 */
        fun roundedBitmap(source: Bitmap?, sizePx: Int, radiusPx: Float): Bitmap? {
            if (source == null || source.isRecycled) return null
            return runCatching {
                val scaled = if (source.width == sizePx && source.height == sizePx) {
                    source
                } else {
                    source.scale(sizePx, sizePx)
                }
                val output = createBitmap(sizePx, sizePx)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = BitmapShader(scaled, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                }
                Canvas(output).drawRoundRect(
                    0f, 0f, sizePx.toFloat(), sizePx.toFloat(), radiusPx, radiusPx, paint,
                )
                output
            }.getOrNull()
        }
    }
}
