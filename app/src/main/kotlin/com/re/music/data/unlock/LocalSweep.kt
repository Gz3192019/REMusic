package com.re.music.data.unlock

import android.os.Environment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 整机扫描：拿到「所有文件访问权限」后，用 `java.io.File` 直接走一遍外部存储，
 * 把加密音频挑出来。和 [UnlockRepository.scanTree] 的区别是它不需要用户先点目录。
 *
 * 遍历策略（真机上几十万文件，不能无脑递归）：
 * - 深度上限 [MAX_DEPTH]：加密音频都在音乐 App 的两三层目录里，再深基本是缓存；
 * - 跳过名单 [SKIP_DIRS]：`Android`（11+ 连 MANAGE 也读不到 data/obb，进去只会白跑）、
 *   `LOST.DIR`、回收站一类；隐藏目录（`.` 开头）也一律跳过；
 * - 条目上限 [MAX_ENTRIES]：防止某个目录爆炸把扫描拖成几分钟；
 * - 只认体积 > [MIN_BYTES] 的普通文件，再按扩展名判定。
 *
 * 扫的是「可能放歌的地方」在根上的全集，所以 QQ 音乐的 `qqmusic/song`、
 * 网易云的 `netease/cloudmusic/Music`、酷狗的 `kgmusic/download` 都能覆盖到，
 * 不写死具体厂商目录 —— 老版本装在不同路径下也能扫到。
 */
object LocalSweep {

    private const val MAX_DEPTH = 7
    private const val MAX_ENTRIES = 240_000
    private const val MIN_BYTES = 1024L

    /** 明确无用的目录名（小写比较）。 */
    private val SKIP_DIRS = setOf(
        "android",
        "lost.dir",
        ".trash",
        ".thumbnails",
        "miui",
        "backups",
        "cache",
        "caches",
        ".cache",
        "tmp",
        "temp",
    )

    data class Progress(
        val scannedDirs: Int = 0,
        val scannedFiles: Int = 0,
        val found: Int = 0,
        val currentDir: String = "",
    )

    /** 外部存储根；拿不到就返回 null（模拟器/异常机型）。 */
    fun root(): File? = runCatching { Environment.getExternalStorageDirectory() }
        .getOrNull()
        ?.takeIf { it.isDirectory }

    /**
     * 扫整机。逐目录回调 [onProgress]（在 IO 线程），每扫 400 个文件报一次，
     * UI 侧只想看进度的话直接拿来显示就好。
     */
    suspend fun scan(
        onProgress: (Progress) -> Unit = {},
    ): List<UnlockRepository.Candidate> = withContext(Dispatchers.IO) {
        val root = root() ?: return@withContext emptyList()
        val out = mutableListOf<UnlockRepository.Candidate>()
        var dirs = 0
        var files = 0
        var lastReport = 0

        suspend fun walk(dir: File, depth: Int) {
            currentCoroutineContext().ensureActive()
            if (depth > MAX_DEPTH) return
            val children = runCatching { dir.listFiles() }.getOrNull() ?: return
            dirs++
            for (child in children) {
                if (files >= MAX_ENTRIES) return
                val name = child.name
                if (child.isDirectory) {
                    if (name.startsWith('.')) continue
                    if (name.lowercase() in SKIP_DIRS) continue
                    walk(child, depth + 1)
                    continue
                }
                if (!child.isFile) continue
                files++
                if (files - lastReport >= 400) {
                    lastReport = files
                    onProgress(Progress(dirs, files, out.size, dir.absolutePath))
                }
                if (child.length() < MIN_BYTES) continue
                val token = UnlockRepository.encryptedTokenOf(name) ?: continue
                out.add(
                    UnlockRepository.Candidate(
                        uri = android.net.Uri.fromFile(child),
                        name = name,
                        size = child.length(),
                        extension = token,
                        path = child.absolutePath,
                    ),
                )
                onProgress(Progress(dirs, files, out.size, dir.absolutePath))
            }
        }

        walk(root, 0)
        onProgress(Progress(dirs, files, out.size, ""))
        out.sortedBy { it.name.lowercase() }
    }
}
