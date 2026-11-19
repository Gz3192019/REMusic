package com.re.music.data.unlock

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.re.music.data.Track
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

    data class Candidate(
        val uri: Uri,
        val name: String,
        val size: Long,
        /** 末尾扩展名，用于展示和兜底。 */
        val extension: String,
    )

    sealed interface Outcome {
        data class Ok(val track: Track, val format: String, val log: String) : Outcome
        data class Failed(val message: String) : Outcome
        /** 没有内嵌密钥，需要用户手动补 EKey —— 不是错误，是"这个文件解不了"。 */
        data class NeedKey(val message: String) : Outcome
    }

    fun cacheDir(context: Context): File = File(context.filesDir, CACHE_DIR)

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
     */
    private fun encryptedToken(name: String): String? {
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

    /** 解密单个文件并落盘，返回可播放的 Track。 */
    suspend fun unlock(context: Context, candidate: Candidate): Outcome = withContext(Dispatchers.IO) {
        try {
            val bytes = context.contentResolver.openInputStream(candidate.uri)?.use { it.readBytes() }
                ?: return@withContext Outcome.Failed("读不到文件：${candidate.name}")

            val result = MediaUnlocker.decrypt(bytes, extHint = candidate.extension)
            if (result.extension == "bin") {
                return@withContext Outcome.Failed("解出来不是音频（可能文件不完整或格式不支持）")
            }

            val dir = cacheDir(context).apply { if (!exists()) mkdirs() }
            val stem = candidate.name.substringBeforeLast('.')
            val target = File(dir, "$stem.${result.extension}")
            target.writeBytes(result.bytes)

            val track = trackOf(target) ?: return@withContext Outcome.Failed("解密成功但读不到元数据")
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

    /** 应用启动时把上次解出来的文件重新变成 Track，不用再扫一遍。 */
    suspend fun listUnlocked(context: Context): List<Track> = withContext(Dispatchers.IO) {
        val dir = cacheDir(context)
        if (!dir.isDirectory) return@withContext emptyList()
        dir.listFiles()
            ?.filter { it.isFile && it.length() > 0 }
            ?.mapNotNull { trackOf(it) }
            ?.sortedBy { it.title.lowercase() }
            ?: emptyList()
    }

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
