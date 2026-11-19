package com.re.music.data

import android.content.ContentUris
import android.content.Context
import android.os.Build
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 本地曲库扫描：走 MediaStore 的 Audio 表，不自己遍历目录。
 *
 * 好处是系统已经把音频索引好了（包括下载目录、各播放器缓存目录），
 * 也不必处理隐藏文件、权限绕过这些事；代价是非媒体文件里的音频要靠 MediaScanner 收进去。
 */
object MediaStoreScanner {

    /**
     * 扫描规则：设置页「扫描规则」里的两项。
     *
     * 只做「收窄」不做「扩张」——MediaStore 里本来就没有的曲目，规则也变不出来。
     */
    data class Rules(
        /** 短于该时长（毫秒）的音频直接跳过；0 = 不过滤。 */
        val minDurationMs: Long = 0L,
        /** 排除的目录完整路径。命中规则：路径 == 目录，或路径以「目录 + /」开头。 */
        val excludedFolders: Set<String> = emptySet(),
    ) {
        val isEmpty: Boolean get() = minDurationMs <= 0L && excludedFolders.isEmpty()

        fun allows(track: Track): Boolean {
            if (minDurationMs > 0L && track.durationMs in 1 until minDurationMs) return false
            return allowsPath(track.path)
        }

        fun allowsPath(path: String): Boolean {
            if (path.isBlank() || excludedFolders.isEmpty()) return true
            return excludedFolders.none { dir -> path == dir || path.startsWith("$dir/") }
        }
    }

    /**
     * 曲库缓存：冷启动先读上次的扫描结果上屏，再后台重扫替换。
     * 大曲库（几千首）时 MediaStore 查询要几秒，这段时间不该是一片空白。
     *
     * 缓存是「上次规则下的结果」，读回来要按当前规则再筛一遍，
     * 否则用户刚把某目录排除掉，冷启动那一瞬间它又会冒出来。
     */
    suspend fun loadCache(context: Context, rules: Rules = Rules()): List<Track> = withContext(Dispatchers.IO) {
        val file = File(context.filesDir, CACHE_FILE)
        if (!file.isFile) return@withContext emptyList()
        runCatching {
            val arr = JSONArray(file.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        Track(
                            id = o.optLong("id"),
                            title = o.optString("title"),
                            artist = o.optString("artist"),
                            album = o.optString("album"),
                            durationMs = o.optLong("duration"),
                            format = o.optString("format"),
                            albumId = o.optLong("albumId"),
                            uri = o.optString("uri"),
                            path = o.optString("path"),
                            coverUrl = o.optString("coverUrl"),
                            onlineId = o.optString("onlineId"),
                            onlineSource = o.optString("onlineSource"),
                            onlineExtra = o.optString("onlineExtra"),
                            matchedCoverUrl = o.optString("matchedCoverUrl"),
                            metaMatched = o.optBoolean("metaMatched"),
                        ),
                    )
                }
            }.filter(rules::allows)
        }.getOrDefault(emptyList())
    }

    suspend fun saveCache(context: Context, tracks: List<Track>) = withContext(Dispatchers.IO) {
        runCatching {
            val arr = JSONArray()
            tracks.forEach { t ->
                arr.put(
                    JSONObject()
                        .put("id", t.id)
                        .put("title", t.title)
                        .put("artist", t.artist)
                        .put("album", t.album)
                        .put("duration", t.durationMs)
                        .put("format", t.format)
                        .put("albumId", t.albumId)
                        .put("uri", t.uri)
                        .put("path", t.path)
                        .put("coverUrl", t.coverUrl)
                        .put("onlineId", t.onlineId)
                        .put("onlineSource", t.onlineSource)
                        .put("onlineExtra", t.onlineExtra)
                        .put("matchedCoverUrl", t.matchedCoverUrl)
                        .put("metaMatched", t.metaMatched),
                )
            }
            File(context.filesDir, CACHE_FILE).let { AtomicWrite.text(it, arr.toString()) }
        }
    }

    private const val CACHE_FILE = "library_cache.json"

    suspend fun scan(context: Context, rules: Rules = Rules()): List<Track> = withContext(Dispatchers.IO) {
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }

        val projection = buildList {
            add(MediaStore.Audio.Media._ID)
            add(MediaStore.Audio.Media.TITLE)
            add(MediaStore.Audio.Media.ARTIST)
            add(MediaStore.Audio.Media.ALBUM)
            add(MediaStore.Audio.Media.ALBUM_ID)
            add(MediaStore.Audio.Media.DURATION)
            add(MediaStore.Audio.Media.DISPLAY_NAME)
            add(MediaStore.Audio.Media.MIME_TYPE)
            // DATA 在 Q 起标 deprecated，但读路径仍可用；RELATIVE_PATH 拿不到完整绝对路径
            add(MediaStore.Audio.Media.DATA)
        }.toTypedArray()

        // 时长条件直接压进 SQL：几千首的库能少返一半行，比全查回来再丢快得多。
        // 目录没法压 SQL（DATA 列在部分 ROM 上是空的），留到内存里筛。
        val selection = if (rules.minDurationMs > 0L) {
            "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= ${rules.minDurationMs}"
        } else {
            "${MediaStore.Audio.Media.IS_MUSIC} != 0"
        }

        val result = ArrayList<Track>(512)
        context.contentResolver.query(
            collection,
            projection,
            selection,
            null,
            "${MediaStore.Audio.Media.TITLE} ASC",
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
            val dataCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                val displayName = cursor.getString(nameCol).orEmpty()
                val mime = cursor.getString(mimeCol).orEmpty()

                val title = cursor.getString(titleCol)?.takeIf { it.isNotBlank() }
                    ?: displayName.substringBeforeLast('.')
                val artist = cursor.getString(artistCol)?.let(::cleanUnknown) ?: "未知艺术家"
                val album = cursor.getString(albumCol)?.let(::cleanUnknown) ?: "未知专辑"
                val path = cursor.getString(dataCol).orEmpty()

                // 排除目录在这里生效：规则里存的是完整目录路径
                if (!rules.allowsPath(path)) continue

                result += Track(
                    id = id,
                    title = title,
                    artist = artist,
                    album = album,
                    durationMs = cursor.getLong(durationCol),
                    format = formatOf(displayName, mime),
                    albumId = cursor.getLong(albumIdCol),
                    uri = ContentUris.withAppendedId(collection, id).toString(),
                    path = path,
                )
            }
        }
        result
    }

    /**
     * 按父目录聚合出文件夹列表。
     *
     * MediaStore 没有目录表，只能从每个文件的绝对路径里切出来；顺带按曲目数倒序，
     * 让「曲多的目录」排在前面，符合本地播放器的直觉。
     */
    fun foldersOf(tracks: List<Track>): List<MusicFolder> =
        tracks.asSequence()
            .mapNotNull { it.path.takeIf(String::isNotBlank)?.substringBeforeLast('/') }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .map { (path, count) -> MusicFolder(path = path, trackCount = count) }

    /** MediaStore 里没打标签的曲目会返回字面量 `<unknown>`。 */
    private fun cleanUnknown(raw: String): String =
        if (raw == MediaStore.UNKNOWN_STRING || raw.isBlank()) "未知" else raw

    /** 格式标签：优先扩展名（FLAC/APE/M4A 比 mime 更直观），没有扩展名再退回 mime。 */
    private fun formatOf(displayName: String, mime: String): String {
        val ext = displayName.substringAfterLast('.', "")
        if (ext.isNotBlank() && ext.length <= 5) return ext.uppercase()
        val sub = mime.substringAfter('/', "")
        return if (sub.isBlank()) "AUDIO" else sub.uppercase()
    }
}
