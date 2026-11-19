package com.re.music.data.unlock

import android.content.Context
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.re.music.data.Track
import com.re.music.data.online.QqEkey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 加密音乐的落地：扫描目录 → 解密 → 写进应用私有缓存 → 变成可播放的 Track。
 *
 * 为什么写到 `filesDir/unlocked` 而不是用户目录：
 * 1. Android 11+ 分区存储下，往公共目录写文件要额外权限，且用户会更难清理；
 * 2. 解密产物是「派生文件」，原文件不动，符合"先备份/不破坏"的原则；
 * 3. 卸载 App 时这些临时明文一起消失，不会在手机里留一堆无主音频。
 */
object UnlockRepository {

    private const val CACHE_DIR = "unlocked"
    private const val BACKUP_DIR = "unlock_backup"

    /** 单个文件的处理上限：解密要整块进内存，超过这个体积宁可跳过。 */
    private const val MAX_INLINE_BYTES = 256L * 1024 * 1024

    data class Candidate(
        val uri: Uri,
        val name: String,
        val size: Long,
        /** 末尾扩展名，用于展示和兜底。 */
        val extension: String,
        /** 文件系统绝对路径；整机扫描（[LocalSweep]）填，SAF 选的目录为 null。 */
        val path: String? = null,
    )

    sealed interface Outcome {
        data class Ok(val track: Track, val format: String, val log: String) : Outcome
        data class Failed(val message: String) : Outcome
        /** 没有内嵌密钥，需要用户手动补 EKey —— 不是错误，是"这个文件解不了"。 */
        data class NeedKey(val message: String) : Outcome
    }

    fun cacheDir(context: Context): File = File(context.filesDir, CACHE_DIR)

    /**
     * 带密钥兜底的解密。
     *
     * STag（`.mflac0 / .mgg1`）这一代文件里没有 ekey，先按常规解，
     * 报"缺内嵌密钥"时依次尝试：本机缓存的 ekey → 用已登录 QQ 音乐 cookie 在线换 ekey
     * → 用户手填的 ekey。拿到密钥后再解一次，并用音频头校验，避免把错钥解出的噪声当真。
     */
    private suspend fun decryptWithKey(
        context: Context,
        bytes: ByteArray,
        extHint: String?,
    ): MediaUnlocker.Result {
        try {
            return MediaUnlocker.decrypt(bytes, extHint = extHint)
        } catch (e: QmcDecryptor.QmcException) {
            if (e.code != QmcDecryptor.ERR_NO_EMBEDDED_KEY) throw e
            val ekey = resolveEkey(context, bytes) ?: throw QmcDecryptor.QmcException(
                buildString {
                    append(e.message ?: "需要 EKey")
                    append("\n\n已尝试：本机缓存 → QQ 音乐在线换钥 → 手填 EKey，都没拿到可用密钥。")
                    QqEkey.lastTrace().takeLast(6).forEach { line ->
                        append("\n· ")
                        append(line)
                    }
                    append("\n\n可用的三条路：① 解锁页「填写」里粘 EKey；② 「我的 → 账号」登录 QQ 音乐后再试；")
                    append("③ 换一份带内嵌密钥的旧版文件（QTag / PC V1）。")
                },
                QmcDecryptor.ERR_NO_EMBEDDED_KEY,
            )
            val retried = MediaUnlocker.decrypt(bytes, ekey = ekey, extHint = extHint)
            // 密钥不对时会退化成"按扩展名兜底"的乱码，这里按音频头判一次死
            val head = retried.bytes.copyOfRange(0, minOf(retried.bytes.size, 0x1000))
            if (AudioType.detectExtension(head) == "bin") {
                throw QmcDecryptor.QmcException(
                    "EKey 与这个文件不匹配，解出来不是音频。\n" +
                        "请确认填的是这首歌的 ekey，或换一份带内嵌密钥的文件。",
                    QmcDecryptor.ERR_NO_EMBEDDED_KEY,
                )
            }
            return retried
        }
    }

    /**
     * 找一个能用的 EKey：缓存 → 在线换钥 → 手动兜底。
     *
     * 在线换钥需要 QQ 音乐登录态，换到的密钥会按 media_mid 缓存，
     * 同一首歌之后再解就不用联网。
     */
    internal suspend fun resolveEkey(context: Context, bytes: ByteArray): String? {
        val tail = if (bytes.size > 1024) bytes.copyOfRange(bytes.size - 1024, bytes.size) else bytes.copyOf()
        val footer = runCatching { QmcFooter.parse(tail) }.getOrNull()
        val mediaMid = footer?.mediaMid

        EkeyStore.byMediaMid(context, mediaMid)?.let { return it }

        val cookie = QqEkey.cookieOf(context)
        if (!mediaMid.isNullOrBlank() && !cookie.isNullOrBlank()) {
            runCatching { QqEkey.fetch(cookie, mediaMid) }.getOrNull()?.let { result ->
                EkeyStore.put(context, mediaMid, result.ekey)
                return result.ekey
            }
        }

        return EkeyStore.manual(context)
    }

    /** 递归扫一个 SAF 目录，挑出所有能解的加密文件。 */
    suspend fun scanTree(context: Context, treeUri: Uri): List<Candidate> = withContext(Dispatchers.IO) {
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: return@withContext emptyList()
        val out = mutableListOf<Candidate>()
        walk(root, out, 0)
        out.sortedBy { it.name.lowercase() }
    }

    private fun walk(dir: DocumentFile, out: MutableList<Candidate>, depth: Int) {
        if (depth > 8) return
        val children = runCatching { dir.listFiles() }.getOrNull() ?: return
        for (child in children) {
            if (child.isDirectory) {
                walk(child, out, depth + 1)
                continue
            }
            if (!child.isFile) continue
            val name = child.name ?: continue
            val ext = name.substringAfterLast('.', "").lowercase()
            // 复合扩展名（`xxx.mflac0.flac`）取倒数第二段才认得出
            val token = encryptedToken(name) ?: continue
            if (token !in MediaUnlocker.SUPPORTED_EXTENSIONS && ext !in MediaUnlocker.SUPPORTED_EXTENSIONS) {
                continue
            }
            out.add(Candidate(child.uri, name, child.length(), token))
        }
    }

    /**
     * 与 Flutter 版一致的扩展名判定：支持的只有末尾是普通音频容器时才认复合扩展名，
     * 否则 `sample.mflac.expected` 这类派生文件会被误收。
     *
     * `internal` 是因为整机扫描（[LocalSweep]）也要用同一套判定，判定口径只能有一份。
     */
    internal fun encryptedTokenOf(name: String): String? {
        val parts = name.lowercase().split('.')
        if (parts.size < 2) return null
        val audioTail = setOf("flac", "ogg", "mp3", "m4a", "wav", "ape", "mp4", "m4b", "aac", "wma", "dff")
        val tailIsAudio = parts.last() in audioTail
        for (i in parts.size - 1 downTo 1) {
            val part = parts[i]
            if (part !in MediaUnlocker.SUPPORTED_EXTENSIONS) continue
            if (i == parts.size - 1 || tailIsAudio) return part
        }
        return null
    }

    /** 兼容旧名字：类内还留着一处调用。 */
    private fun encryptedToken(name: String): String? = encryptedTokenOf(name)

    /** 解密单个文件并落盘，返回可播放的 Track。 */
    suspend fun unlock(context: Context, candidate: Candidate): Outcome = withContext(Dispatchers.IO) {
        try {
            val bytes = context.contentResolver.openInputStream(candidate.uri)?.use { it.readBytes() }
                ?: return@withContext Outcome.Failed("读不到文件：${candidate.name}")

            val result = decryptWithKey(context, bytes, candidate.extension)
            if (result.extension == "bin") {
                return@withContext Outcome.Failed("解出来不是音频（可能文件不完整或格式不支持）")
            }

            val dir = cacheDir(context).apply { if (!exists()) mkdirs() }
            val stem = candidate.name.substringBeforeLast('.')
            val target = File(dir, "$stem.${result.extension}")
            target.writeBytes(result.bytes)

            val track = trackOf(target) ?: return@withContext Outcome.Failed("解密成功但读不到元数据")
            UnlockRecords.add(
                context,
                UnlockRecord(
                    outputPath = target.absolutePath,
                    outputName = target.name,
                    format = result.extension,
                    bytes = target.length(),
                    sourceName = candidate.name,
                    sourcePath = candidate.path,
                    replaced = false,
                    timestampMs = System.currentTimeMillis(),
                ),
            )
            Outcome.Ok(track, result.format.label, result.log.joinToString(" · "))
        } catch (e: QmcDecryptor.QmcException) {
            if (e.code == QmcDecryptor.ERR_NO_EMBEDDED_KEY) {
                Outcome.NeedKey(e.message ?: "需要 EKey")
            } else {
                Outcome.Failed(e.message ?: "解密失败")
            }
        } catch (e: Exception) {
            Outcome.Failed(e.message ?: "解密失败")
        }
    }

    // ---------------------------------------------------------------- 原地替换

    /** 原地替换的结果。与 [Outcome] 分开：这里的语义是「源文件去哪了」。 */
    sealed interface Replace {
        /** 已在同目录生成明文；[backedUp] 表示原件已复制进私有备份目录。 */
        data class Done(
            val target: File,
            val format: String,
            val written: Long,
            val backedUp: Boolean,
            /** 非空表示有值得提一句的异常情况（比如原件删不掉）。 */
            val note: String = "",
        ) : Replace

        /** 同目录已经有同名明文，什么都没动。 */
        data class Skipped(val message: String) : Replace

        data class Failed(val message: String) : Replace

        data class NeedKey(val message: String) : Replace
    }

    /** 备份目录：原件在删除前复制到这里，可一键回滚/清空。 */
    fun backupDir(context: Context): File = File(context.filesDir, BACKUP_DIR)

    fun backupSize(context: Context): Long {
        val dir = backupDir(context)
        if (!dir.isDirectory) return 0L
        return dir.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L
    }

    /** 清空备份；返回释放的字节数。 */
    suspend fun clearBackups(context: Context): Long = withContext(Dispatchers.IO) {
        val dir = backupDir(context)
        var freed = 0L
        dir.listFiles()?.forEach { file ->
            freed += file.length()
            runCatching { file.delete() }
        }
        freed
    }

    /**
     * 原地替换：解密 → 同目录写 `去掉加密后缀的明文` → 备份原件 → 删掉原加密文件。
     *
     * 顺序是刻意这样排的：
     * 1. 先写 `.remusic-tmp` 再 rename，中途断电也不会在用户目录里留半个文件；
     * 2. 目标文件名已存在就整条跳过 —— 宁可什么都不做，也不覆盖用户自己的文件；
     * 3. 只有备份成功（或用户主动关掉备份）后才删原件，删不掉就保留并如实回报。
     *
     * 因为要写回外部存储的任意目录，这条路径**必须**先拿到全部文件访问权限，
     * 没拿到时抛出的 EACCES 会被捕获成 [Replace.Failed]，UI 侧提示去授权。
     */
    suspend fun replace(
        context: Context,
        candidate: Candidate,
        keepOriginal: Boolean,
        keepBackup: Boolean,
    ): Replace = withContext(Dispatchers.IO) {
        val path = candidate.path
            ?: return@withContext Replace.Failed("这个文件没有文件系统路径，只能用解密进缓存的方式")
        val source = File(path)
        if (!source.isFile) return@withContext Replace.Failed("文件不在了：${candidate.name}")
        if (source.length() < 512) return@withContext Replace.Failed("文件太小，不像加密音频")
        // 解密是全量读进内存做的（QMC 的掩码需要随机访问），超大文件直接拒，
        // 免得在一个 1GB 的文件上把 App 拖进 OOM。
        if (source.length() > MAX_INLINE_BYTES) {
            return@withContext Replace.Failed("文件超过 ${MAX_INLINE_BYTES / 1024 / 1024}MB，暂不处理")
        }
        // 目标名：把加密后缀那一段去掉，后面的真扩展名保留（xxx.mflac0.flac → xxx.flac）
        val stem = stripToken(candidate.name, candidate.extension)
        val parent = source.parentFile ?: return@withContext Replace.Failed("读不到所在目录")

        var written = 0L
        var target: File? = null
        try {
            val bytes = source.readBytes()
            val result = decryptWithKey(context, bytes, candidate.extension)
            if (result.extension == "bin") {
                return@withContext Replace.Failed("解出来不是音频（文件可能不完整）")
            }
            val dst = File(parent, "$stem.${result.extension}")
            if (dst.exists() && dst.length() > 0) {
                return@withContext Replace.Skipped("同目录已有 ${dst.name}，跳过（源文件未动）")
            }
            if (dst.exists()) runCatching { dst.delete() }

            val tmp = File(parent, "${dst.name}.remusic-tmp")
            runCatching { tmp.delete() }
            tmp.outputStream().use { out ->
                out.write(result.bytes)
                out.flush()
                runCatching { out.fd.sync() }
            }
            if (!tmp.renameTo(dst)) {
                // 个别 FUSE 实现上 rename 可能失败，退化成复制再删
                tmp.copyTo(dst, overwrite = true)
                runCatching { tmp.delete() }
            }
            written = result.bytes.size.toLong()
            target = dst
            // 新文件的明文落在用户目录，要让系统媒体库知道，
            // 否则下次曲库增量扫描按 MediaStore 走会看不见它。
            runCatching {
                MediaScannerConnection.scanFile(context, arrayOf(dst.absolutePath), null, null)
            }

            if (keepOriginal) {
                UnlockRecords.add(
                    context,
                    UnlockRecord(
                        outputPath = dst.absolutePath,
                        outputName = dst.name,
                        format = result.extension,
                        bytes = dst.length(),
                        sourceName = candidate.name,
                        sourcePath = candidate.path,
                        replaced = true,
                        timestampMs = System.currentTimeMillis(),
                    ),
                )
                return@withContext Replace.Done(dst, result.format.label, written, backedUp = false, note = "已保留原文件")
            }

            var backedUp = false
            if (keepBackup) {
                val dir = backupDir(context).apply { if (!exists()) mkdirs() }
                val backup = File(dir, "${System.currentTimeMillis()}-${source.name}")
                backedUp = runCatching {
                    source.copyTo(backup, overwrite = true)
                    backup.length() == source.length()
                }.getOrDefault(false)
                if (!backedUp) {
                    return@withContext Replace.Done(
                        dst, result.format.label, written, backedUp = false,
                        note = "备份失败，原文件已保留",
                    )
                }
            }
            val removed = runCatching { source.delete() }.getOrDefault(false)
            UnlockRecords.add(
                context,
                UnlockRecord(
                    outputPath = dst.absolutePath,
                    outputName = dst.name,
                    format = result.extension,
                    bytes = dst.length(),
                    sourceName = candidate.name,
                    sourcePath = candidate.path,
                    replaced = true,
                    timestampMs = System.currentTimeMillis(),
                ),
            )
            Replace.Done(
                target = dst,
                format = result.format.label,
                written = written,
                backedUp = backedUp,
                note = if (removed) "" else "原文件删不掉（权限或占用），已保留",
            )
        } catch (e: QmcDecryptor.QmcException) {
            runCatching { target?.let { t -> if (t.length() != written) t.delete() } }
            if (e.code == QmcDecryptor.ERR_NO_EMBEDDED_KEY) {
                Replace.NeedKey(e.message ?: "需要 EKey")
            } else {
                Replace.Failed(e.message ?: "解密失败")
            }
        } catch (e: Exception) {
            Replace.Failed(e.message ?: "解密失败")
        }
    }

    /** 去掉名字里的加密后缀那一段：`A.mflac0.flac` → `A.flac`，`B.qmc0` → `B`。 */
    private fun stripToken(name: String, token: String): String {
        val lower = name.lowercase()
        val idx = lower.lastIndexOf(".$token")
        if (idx <= 0) return name.substringBeforeLast('.')
        return name.removeRange(idx, idx + token.length + 1)
    }

    /** 应用启动时把上次解出来的文件重新变成 Track，不用再扫一遍。 */    suspend fun listUnlocked(context: Context): List<Track> = withContext(Dispatchers.IO) {
        val dir = cacheDir(context)
        if (!dir.isDirectory) return@withContext emptyList()
        dir.listFiles()
            ?.filter { it.isFile && it.length() > 0 }
            ?.mapNotNull { trackOf(it) }
            ?.sortedBy { it.title.lowercase() }
            ?: emptyList()
    }

    /** 把一个普通音频文件读成 Track；原地替换成功后用它立刻并入曲库。 */
    fun trackOfFile(file: File): Track? = trackOf(file)

    private fun trackOf(file: File): Track? {
        if (!file.isFile) return null
        val format = file.extension.lowercase()
        val retriever = MediaMetadataRetriever()
        var title: String? = null
        var artist: String? = null
        var album: String? = null
        var duration = 0L
        try {
            retriever.setDataSource(file.absolutePath)
            title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
            artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
            album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
            duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            // 读不到元数据不算失败，按文件名兜底
        } finally {
            runCatching { retriever.release() }
        }

        return Track(
            // 负 id：和 MediaStore 的正数 id 区分开，避免队列里撞号
            id = -(kotlin.math.abs(file.absolutePath.hashCode().toLong()) + 1L),
            title = title?.takeIf { it.isNotBlank() } ?: file.nameWithoutExtension,
            artist = artist?.takeIf { it.isNotBlank() } ?: "已解锁",
            album = album?.takeIf { it.isNotBlank() } ?: "本地解锁",
            durationMs = duration,
            format = if (format.isBlank()) "AUDIO" else format.uppercase(),
            albumId = 0L,
            uri = Uri.fromFile(file).toString(),
            path = file.absolutePath,
        )
    }

    fun humanSize(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return "%.1f KB".format(kb)
        val mb = kb / 1024.0
        return if (mb < 1024) "%.1f MB".format(mb) else "%.2f GB".format(mb / 1024.0)
    }
}

