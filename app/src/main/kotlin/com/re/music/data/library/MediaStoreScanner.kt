package com.re.music.data.library

import android.content.ContentUris
import android.content.Context
import android.os.Build
import android.provider.MediaStore
import androidx.core.net.toUri
import com.re.music.data.MusicFolder
import com.re.music.data.Track
import com.re.music.data.util.AtomicWrite
import com.re.music.data.util.DiagLog
import java.io.File
import java.io.InputStream
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * 本地曲库扫描：走 MediaStore 的 Audio 表，不自己遍历目录。
 *
 * 好处是系统已经把音频索引好了（包括下载目录、各播放器缓存目录），
 * 也不必处理隐藏文件、权限绕过这些事；代价是非媒体文件里的音频要靠 MediaScanner 收进去。
 */
object MediaStoreScanner {

    /** 上次扫描从曲库里剔掉的「未解密加密文件」数量；设置页拿它显示引导。 */
    @Volatile
    var lastSkippedEncrypted: Int = 0
        private set

    /**
     * 复合命名里的加密段，例如 `xxx.mflac0.flac` 的 `mflac0`。
     * 与解锁层的 `SUPPORTED_EXTENSIONS` 同口径；这里只做「需不需要读头确认」的粗筛。
     */
    private val ENCRYPT_TOKENS = setOf(
        "mgg", "mgg0", "mggl", "mgg1", "mflac", "mflac0", "mmp4",
        "qmcflac", "qmcogg", "qmc0", "qmc2", "qmc3", "qmc4", "qmc6", "qmc8",
        "ncm", "kgm", "kgma", "vpr", "xm", "kgg", "tkm",
    )

    /** 文件名里是否带加密段。复合尾是真音频后缀（flac/mp3/...）时才认。 */
    private fun encryptedTokenOf(name: String): String? {
        val parts = name.lowercase().split('.')
        if (parts.size < 2) return null
        val audioTail = setOf("flac", "ogg", "mp3", "m4a", "wav", "ape", "mp4", "m4b", "aac", "wma", "dff")
        val tailIsAudio = parts.last() in audioTail
        for (i in parts.size - 1 downTo 1) {
            val p = parts[i]
            if (p !in ENCRYPT_TOKENS) continue
            if (i == parts.size - 1 || tailIsAudio) return p
        }
        return null
    }

    /**
     * 判断带加密段的文件是不是仍是密文。
     *
     * 关键：不能只看名字。`xxx.mflac0.flac` 有可能是解锁后保留了原名的明文，
     * 也可能是没解开的密文——MediaStore 只看扩展名，两者都会进 Audio 表。
     * 所以读前 4 字节，认得音频 magic 就是明文，认不得就是密文。
     */
    private fun isStillEncrypted(resolver: android.content.ContentResolver, uri: android.net.Uri): Boolean {
        val head = ByteArray(4)
        val read: Int = try {
            resolver.openInputStream(uri)?.use { input: InputStream -> input.read(head) } ?: return true
        } catch (e: Exception) {
            // 读不到就没法证明是明文；带加密段又读不出头，按密文处理，避免点了播不了。
            // 这条会被当成「密文」从曲库里剔掉，用户看到的是「歌不见了」，必须留痕。
            DiagLog.event("scan", "读文件头失败（$uri）：${e.javaClass.simpleName}: ${e.message ?: "无消息"}")
            return true
        }
        if (read < 4) return true
        val s = String(head, Charsets.US_ASCII)
        if (s == "fLaC" || s == "OggS" || s == "RIFF" || s == "MAC " || s == "FRM8") return false
        // ID3v2（mp3）与 MPEG 帧同步
        if (head[0] == 0x49.toByte() && head[1] == 0x44.toByte() && head[2] == 0x33.toByte()) return false
        if (head[0] == 0xFF.toByte() && (head[1].toInt() and 0xE0) == 0xE0) return false
        return true
    }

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
            val text = file.readText()
            // 新格式是 {"version":N,"tracks":[...]}；旧格式是裸数组。
            // 旧缓存一律按「匹配结果不可信」处理（见 trackFromCache 的 legacy 分支）。
            val tracksArr = runCatching { JSONObject(text) }.getOrNull()?.optJSONArray("tracks")
            val legacy = tracksArr == null
            val arr = tracksArr ?: JSONArray(text)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(trackFromCache(o, legacy))
                }
            }.filter(rules::allows)
        }.getOrElse {
            // 缓存读失败的表现是「曲库空了」，用户只会说「歌不见了」；
            // 不留痕的话只能靠猜是文件损坏、JSON 结构变了还是权限问题。
            DiagLog.event("scan", "曲库缓存读取失败：${it.javaClass.simpleName}: ${it.message ?: "无消息"}")
            emptyList()
        }
    }

    suspend fun saveCache(context: Context, tracks: List<Track>) = withContext(Dispatchers.IO) {
        runCatching {
            val arr = JSONArray()
            tracks.forEach { arr.put(trackToCache(it)) }
            val root = JSONObject()
                .put("version", CACHE_VERSION)
                .put("tracks", arr)
            File(context.filesDir, CACHE_FILE).let { AtomicWrite.text(it, root.toString()) }
        }.onFailure {
            DiagLog.event("scan", "曲库缓存写入失败：${it.javaClass.simpleName}: ${it.message ?: "无消息"}")
        }
    }

    /**
     * 缓存字段映射：读写共用同一处，字段只在这里加。
     *
     * 之前 `saveCache` / `loadCache` 各手写一份 15 字段列表，`Track` 后来加的
     * `matchedAlbum` 两边都没跟上——冷启动走缓存时它被丢掉，而 `metaMatched`
     * 还在、又阻止重新联网匹配，于是写坏的 ID3 专辑标签永久留在界面上。
     */
    internal fun trackToCache(t: Track): JSONObject = JSONObject()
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
        .put("matchedAlbum", t.matchedAlbum)
        .put("metaMatched", t.metaMatched)
        .put("addedAt", t.addedAt)
        .put("dateModified", t.dateModified)
        .put("fileSize", t.fileSize)
        .put("albumArtist", t.albumArtist)
        .put("replayGainDb", t.replayGainDb.toDouble())
        .put("replayGainScanned", t.replayGainScanned)

    /**
     * @param legacy 旧格式（裸数组、无 matchedAlbum）。这类缓存里的 `metaMatched`
     *   不能当真：它为 true 会挡住重新匹配，而 `matchedAlbum` 恰好是缺的，
     *   所以一律降级成 false，让这批曲目重新匹配一次（一次性代价）。
     */
    internal fun trackFromCache(o: JSONObject, legacy: Boolean = false): Track = Track(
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
        matchedAlbum = o.optString("matchedAlbum"),
        metaMatched = if (legacy) false else o.optBoolean("metaMatched"),
        addedAt = o.optLong("addedAt"),
        dateModified = o.optLong("dateModified"),
        fileSize = o.optLong("fileSize", 0L),
        albumArtist = o.optString("albumArtist", ""),
        replayGainDb = o.optDouble("replayGainDb", 0.0).toFloat().takeIf { it.isFinite() } ?: 0f,
        replayGainScanned = if (legacy) false else o.optBoolean("replayGainScanned", false),
    )

    private const val CACHE_FILE = "library_cache.json"

    /** 缓存结构版本：字段有增删时 +1，旧文件按 legacy 路径读。 */
    private const val CACHE_VERSION = 7

    /**
     * 扫描曲库。
     *
     * @param previous 上一轮的结果。给了就走**增量**：只查 `DATE_MODIFIED` 变化的行，
     *   没变的整条 Track 直接复用 —— 省掉的是「每首重查 9 列 + 加密后缀文件重读 4 字节头」。
     *   不给（或增量中途任何一步出错）就退回全量，行为与以前完全一致。
     *
     * 增量为什么安全：MediaStore 是系统维护的索引，文件改了 `DATE_MODIFIED` 一定变，
     * 文件删了行就没了。所以「id 还在 + 时间没变」= 这条记录一个字节都没动过。
     * 唯一不能省的是**规则**：`minDurationMs` / `excludedFolders` 变了要整库重判，
     * 所以规则与上次不同时直接走全量（见 [Rules]）。
     */
    suspend fun scan(
        context: Context,
        rules: Rules = Rules(),
        previous: List<Track> = emptyList(),
    ): List<Track> = withContext(Dispatchers.IO) {
        if (previous.isEmpty()) return@withContext scanFull(context, rules)
        runCatching { scanIncremental(context, rules, previous) }
            .getOrElse {
                // 增量路径任何异常都退回全量：宁可多花几百毫秒，也不能让曲库缺一块。
                DiagLog.event("scan", "增量扫描失败，退回全量：${it.javaClass.simpleName}: ${it.message ?: "无消息"}")
                scanFull(context, rules)
            }
    }

    private fun collection(): android.net.Uri =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }

    private fun selectionOf(rules: Rules): String =
        // 时长条件直接压进 SQL：几千首的库能少返一半行，比全查回来再丢快得多。
        // 目录没法压 SQL（DATA 列在部分 ROM 上是空的），留到内存里筛。
        if (rules.minDurationMs > 0L) {
            "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= ${rules.minDurationMs}"
        } else {
            "${MediaStore.Audio.Media.IS_MUSIC} != 0"
        }

    private val PROJECTION = arrayOf(
        MediaStore.Audio.Media._ID,
        MediaStore.Audio.Media.TITLE,
        MediaStore.Audio.Media.ARTIST,
        MediaStore.Audio.Media.ALBUM,
        MediaStore.Audio.Media.ALBUM_ID,
        MediaStore.Audio.Media.DURATION,
        MediaStore.Audio.Media.DISPLAY_NAME,
        MediaStore.Audio.Media.MIME_TYPE,
        // DATA 在 Q 起标 deprecated，但读路径仍可用；RELATIVE_PATH 拿不到完整绝对路径
        MediaStore.Audio.Media.DATA,
        MediaStore.Audio.Media.DATE_MODIFIED,
        MediaStore.Audio.Media.DATE_ADDED,
        MediaStore.Audio.Media.SIZE,
        "album_artist", // AudioColumns 无公开常量名，用列名并通过 getColumnIndex 判空兼容 ROM
    )

    /**
     * 从游标当前行读一条 Track；返回 null 表示这条要剔掉（目录被排除 / 仍是密文）。
     *
     * @param skipped 长度为 1 的计数器，`[0]` 累加「仍是密文」的条数。
     *   刻意不用对象级字段：扫描跑在 IO 协程上，两次扫描并发时共享字段会串数。
     */
    private fun readRow(
        cursor: android.database.Cursor,
        cols: Cols,
        rules: Rules,
        resolver: android.content.ContentResolver,
        collection: android.net.Uri,
        skipped: IntArray,
    ): Track? {
        val id = cursor.getLong(cols.id)
        val displayName = cursor.getString(cols.name).orEmpty()
        val path = cursor.getString(cols.data).orEmpty()

        // 排除目录在这里生效：规则里存的是完整目录路径
        if (!rules.allowsPath(path)) return null

        // 未解密的加密文件（如 xxx.mflac0.flac）文件名以 .flac 结尾，
        // MediaStore 只看扩展名就把它收进 Audio 表并给个假时长，
        // 但内容是密文、播放器打不开（时长 0:00）。这里读头确认后剔掉，
        // 让它们只出现在「解锁加密音乐」页，不再污染正常曲库。
        if (encryptedTokenOf(displayName) != null) {
            val uri = ContentUris.withAppendedId(collection, id)
            if (isStillEncrypted(resolver, uri)) {
                skipped[0]++
                return null
            }
        }

        val title = cursor.getString(cols.title)?.takeIf { it.isNotBlank() }
            ?: displayName.substringBeforeLast('.')
        val track = Track(
            id = id,
            title = title,
            artist = cursor.getString(cols.artist)?.let(::cleanUnknown) ?: "未知艺术家",
            album = cursor.getString(cols.album)?.let(::cleanUnknown) ?: "未知专辑",
            durationMs = cursor.getLong(cols.duration),
            format = formatOf(displayName, cursor.getString(cols.mime).orEmpty()),
            albumId = cursor.getLong(cols.albumId),
            uri = ContentUris.withAppendedId(collection, id).toString(),
            path = path,
            addedAt = cursor.getLong(cols.dateAdded),
            dateModified = cursor.getLong(cols.dateModified),
            fileSize = cursor.getLong(cols.size),
            albumArtist = albumArtistCell(cursor, cols.albumArtist),
        )
        // ReplayGain 标签只在（重）查这一行时读一次：有真实路径才读，读不到/无标签都记成 0，
        // 并把 scanned 标上，之后增量扫描靠 dateModified 复用，不会每次开机重读几千个文件。
        val gainDb = if (path.isNotBlank()) readReplayGainDb(path) else 0f
        return track.copy(replayGainDb = gainDb, replayGainScanned = true)
    }

    /** 读文件的 ReplayGain 增益（dB）；限幅到 [-24, +24] 防止标签写坏把音量推飞。 */
    private fun readReplayGainDb(path: String): Float = try {
        ReplayGainTags.read(File(path))?.preferredDb?.let { db ->
            if (db.isFinite()) db.coerceIn(-24f, 24f) else 0f
        } ?: 0f
    } catch (_: Exception) {
        // 扫描期间文件被外部删除/移动或损坏：单条失败绝不能取消整个两阶段扫描
        0f
    }

    /** 列下标缓存：每条查询取一次，不在行循环里反复 `getColumnIndexOrThrow`。 */
    private class Cols(cursor: android.database.Cursor) {
        val id = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
        val title = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
        val artist = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
        val album = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
        val albumId = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
        val duration = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
        val name = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
        val mime = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
        val data = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)
        val dateModified = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_MODIFIED)
        val size = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
        val albumArtist = cursor.getColumnIndex("album_artist")
        val dateAdded = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
    }

    private fun scanFull(context: Context, rules: Rules): List<Track> {
        val collection = collection()
        val result = ArrayList<Track>(512)
        val skipped = intArrayOf(0)
        val resolver = context.contentResolver
        resolver.query(
            collection,
            PROJECTION,
            selectionOf(rules),
            null,
            "${MediaStore.Audio.Media.TITLE} ASC",
        )?.use { cursor ->
            val cols = Cols(cursor)
            while (cursor.moveToNext()) {
                readRow(cursor, cols, rules, resolver, collection, skipped)?.let { result += it }
            }
        }
        lastSkippedEncrypted = skipped[0]
        return result
    }

    /**
     * 增量扫描里一行「上一轮的结果」该怎么处理。
     *
     * 抽成纯函数是因为这是整个增量路径唯一有判断力的地方，其余都是查询与搬运。
     * 三种结果：
     * - [KEEP] 文件没动过、规则也还允许 → 整条复用，不重查；
     * - [DROP] 文件没动过，但新规则把它排除了 → 直接不要，也不重查；
     * - [REQUERY] 新文件 / 文件动过 / 上一轮记录不可信 → 进第二趟查全列。
     *
     * `prev.dateModified == 0` 一律 REQUERY：老缓存（v2 之前）没有这个字段，
     * 拿 0 去比会误判成「没动过」，把过期数据当成新鲜数据一直用下去。
     */
    internal enum class Reuse { KEEP, DROP, REQUERY }

    internal fun reuseVerdict(prev: Track?, currentModified: Long, rules: Rules): Reuse = when {
        prev == null -> Reuse.REQUERY
        prev.dateModified == 0L -> Reuse.REQUERY
        prev.dateModified != currentModified -> Reuse.REQUERY
        // 老缓存（v4 及之前）没有 addedAt：补查一次「最近添加」时间
        prev.addedAt == 0L -> Reuse.REQUERY
        // 文件没动过，但规则可能刚改（排除目录 / 最短时长），必须重判
        !rules.allows(prev) -> Reuse.DROP
        // 旧缓存（CACHE_VERSION < 4）没有 ReplayGain 字段：补读一次标签，之后走正常复用
        !prev.replayGainScanned -> Reuse.REQUERY
        else -> Reuse.KEEP
    }

    /**
     * 增量：先只查 `(id, dateModified)` 两列定出「哪些变了」，再只对变化的那批查全列。
     *
     * 两趟查询的收益在于第一趟极轻（两列、无字符串处理、不读文件头），
     * 而绝大多数行在第二趟里根本不出现。5000 首的库日常重扫只动几行。
     */
    private fun scanIncremental(context: Context, rules: Rules, previous: List<Track>): List<Track> {
        val collection = collection()
        val resolver = context.contentResolver
        val selection = selectionOf(rules)

        // 第一趟：现在的 (id → dateModified) 全貌。
        val current = HashMap<Long, Long>(previous.size * 2)
        resolver.query(
            collection,
            arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.DATE_MODIFIED),
            selection,
            null,
            null,
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val modCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_MODIFIED)
            while (cursor.moveToNext()) current[cursor.getLong(idCol)] = cursor.getLong(modCol)
        }

        // 上一轮按 id 索引。`dateModified` 为 0 的老记录一律当「变了」，让它们重查一次。
        val old = HashMap<Long, Track>(previous.size * 2)
        for (t in previous) old[t.id] = t

        val stale = ArrayList<Long>()
        val result = ArrayList<Track>(current.size)
        for ((id, modified) in current) {
            val prev = old[id]
            val verdict = reuseVerdict(prev, modified, rules)
            when (verdict) {
                Reuse.KEEP -> result += prev!!
                Reuse.DROP -> Unit // 文件没动但被新规则排除了：直接不要，也不用重查
                Reuse.REQUERY -> stale += id
            }
        }

        // 第二趟：只查变化的那批。分片是因为 SQLite 的绑定参数有上限（999）。
        val skipped = intArrayOf(0)
        if (stale.isNotEmpty()) {
            for (chunk in stale.chunked(500)) {
                val placeholders = chunk.joinToString(",") { "?" }
                resolver.query(
                    collection,
                    PROJECTION,
                    "${MediaStore.Audio.Media._ID} IN ($placeholders)",
                    chunk.map(Long::toString).toTypedArray(),
                    null,
                )?.use { cursor ->
                    val cols = Cols(cursor)
                    while (cursor.moveToNext()) {
                        readRow(cursor, cols, rules, resolver, collection, skipped)?.let { result += it }
                    }
                }
            }
        }
        lastSkippedEncrypted = skipped[0]

        // 排序：全量路径靠 SQL 的 TITLE ASC，增量路径两趟分开查所以得自己排。
        return result.sortedBy { it.title }
    }

    private fun albumArtistCell(cursor: android.database.Cursor, index: Int): String {
        if (index < 0) return ""
        val s = cursor.getString(index)?.trim().orEmpty()
        return if (s.equals("<unknown>", ignoreCase = true)) "" else s
    }

    private fun lightTrackOf(
        cursor: android.database.Cursor,
        cols: Cols,
        collection: android.net.Uri,
    ): Pair<Track, String> {
        val id = cursor.getLong(cols.id)
        val displayName = cursor.getString(cols.name).orEmpty()
        val title = cursor.getString(cols.title)?.takeIf { it.isNotBlank() }
            ?: displayName.substringBeforeLast('.')
        val track = Track(
            id = id,
            title = title,
            artist = cursor.getString(cols.artist)?.let(::cleanUnknown) ?: "未知艺术家",
            album = cursor.getString(cols.album)?.let(::cleanUnknown) ?: "未知专辑",
            durationMs = cursor.getLong(cols.duration),
            format = formatOf(displayName, cursor.getString(cols.mime).orEmpty()),
            albumId = cursor.getLong(cols.albumId),
            uri = ContentUris.withAppendedId(collection, id).toString(),
            path = cursor.getString(cols.data).orEmpty(),
            addedAt = cursor.getLong(cols.dateAdded),
            dateModified = cursor.getLong(cols.dateModified),
            fileSize = cursor.getLong(cols.size),
            albumArtist = albumArtistCell(cursor, cols.albumArtist),
            replayGainScanned = false,
        )
        return track to displayName
    }

    /**
     * 第 6.1 口两阶段扫描（独立实现，思路参考 Halcyon TwoStageScanCoordinator）：
     * - Stage 1：只查 MediaStore 轻列，零文件 IO。指纹未变且已富化过的 REUSE 行整条复用直接上屏；
     *   新增/修改的明文行先带轻列上屏；加密后缀行暂放待验证队列，避免密文闪进曲库。
     *   快扫完立即回调 onQuickList 并落一份缓存（带新 dateModified/size 指纹，中途退出下次仍能增量收敛）。
     * - Stage 2：只对「待富化 ReplayGain」与「待验证加密头」条目，Semaphore(3) 并发、64 条一批处理；
     *   每批通过 onEnrichBatch 回调增量合并，脏条目达阈值或超时再节流写缓存，最后全量排序输出。
     *   全程响应协程取消（批次边界 ensureActive）。
     */
    suspend fun scanTwoStage(
        context: Context,
        rules: Rules = Rules(),
        previous: List<Track> = emptyList(),
        forceFull: Boolean = false,
        onQuickList: suspend (List<Track>) -> Unit,
        onEnrichBatch: suspend (List<Track>) -> Unit,
    ): TwoStageScanResult = withContext(Dispatchers.IO) {
        val startMs = System.currentTimeMillis()
        val collection = collection()
        val resolver = context.contentResolver
        val selection = selectionOf(rules)
        val prevById = HashMap<Long, Track>()
        val prevFp = HashMap<Long, AudioFingerprint>()
        for (p in previous) {
            if (p.id <= 0L) continue
            prevById[p.id] = p
            prevFp[p.id] = AudioFingerprint(p.dateModified, p.fileSize)
        }

        val curFp = HashMap<Long, AudioFingerprint>()
        val quickTracks = ArrayList<Track>(prevById.size)
        val pendingEncrypted = ArrayList<Track>()
        val enrichQueue = ArrayList<Pair<Track, Boolean>>() // track to needsHeaderCheck
        var reusedCount = 0

        resolver.query(collection, PROJECTION, selection, null, null)?.use { cursor ->
            val cols = Cols(cursor)
            while (cursor.moveToNext()) {
                coroutineContext.ensureActive()
                val (raw, displayName) = lightTrackOf(cursor, cols, collection)
                val allowed = rules.allows(raw)
                if (allowed) curFp[raw.id] = AudioFingerprint(raw.dateModified, raw.fileSize)
                when (planTrackReuse(prevById[raw.id], raw.dateModified, raw.fileSize, allowed, forceFull)) {
                    TrackReusePlan.REUSE -> {
                        val p = prevById.getValue(raw.id)
                        quickTracks.add(p)
                        reusedCount++
                    }
                    TrackReusePlan.DROP -> Unit
                    TrackReusePlan.QUERY -> {
                        val migrated = migrateMetaFields(prevById[raw.id], raw)
                        if (encryptedTokenOf(displayName) != null) {
                            pendingEncrypted.add(migrated)
                        } else {
                            quickTracks.add(migrated)
                            if (!migrated.replayGainScanned || forceFull) enrichQueue.add(migrated to false)
                        }
                    }
                }
            }
        }

        val quickSorted = quickTracks.sortedBy { it.title }
        val delta = computeLibraryDelta(curFp, prevFp)
        val quickMs = System.currentTimeMillis() - startMs
        onQuickList(quickSorted)
        saveCache(context, quickSorted)
        val enrichStartMs = System.currentTimeMillis()

        for (t in pendingEncrypted) enrichQueue.add(t to true)

        val master = LinkedHashMap<Long, Track>(quickSorted.size * 2 + pendingEncrypted.size)
        for (t in quickSorted) master[t.id] = t
        if (enrichQueue.isEmpty()) {
            lastSkippedEncrypted = 0
            return@withContext TwoStageScanResult(
                tracks = quickSorted,
                delta = delta,
                quickMs = quickMs,
                enrichMs = 0L,
                reusedCount = reusedCount,
                enrichedCount = 0,
            )
        }

        var skippedCount = 0
        var dirty = 0
        var enrichedTotal = 0
        var lastFlushMs = System.currentTimeMillis()
        val semaphore = Semaphore(3)

        for (chunk in enrichQueue.chunked(64)) {
            coroutineContext.ensureActive()
            val batchResults = coroutineScope {
                chunk.map { (t, headerCheck) ->
                    async(Dispatchers.IO) {
                        semaphore.withPermit {
                            coroutineContext.ensureActive()
                            if (headerCheck && isStillEncrypted(resolver, t.uri.toUri())) {
                                return@withPermit null
                            }
                            val db = if (t.path.isNotBlank()) readReplayGainDb(t.path) else 0f
                            t.copy(replayGainDb = db, replayGainScanned = true)
                        }
                    }
                }.awaitAll()
            }
            val batchOk = ArrayList<Track>(batchResults.size)
            for (r in batchResults) {
                if (r == null) {
                    skippedCount++
                } else {
                    master[r.id] = r
                    batchOk.add(r)
                    dirty++
                    enrichedTotal++
                }
            }
            if (batchOk.isNotEmpty()) onEnrichBatch(batchOk)
            val now = System.currentTimeMillis()
            if (shouldFlushScanCache(dirty, now - lastFlushMs, force = false)) {
                saveCache(context, master.values.toList())
                dirty = 0
                lastFlushMs = now
            }
        }

        coroutineContext.ensureActive()
        val finalSorted = master.values.sortedBy { it.title }
        lastSkippedEncrypted = skippedCount
        saveCache(context, finalSorted)
        TwoStageScanResult(
            tracks = finalSorted,
            delta = delta,
            quickMs = quickMs,
            enrichMs = System.currentTimeMillis() - enrichStartMs,
            reusedCount = reusedCount,
            enrichedCount = enrichedTotal,
        )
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
