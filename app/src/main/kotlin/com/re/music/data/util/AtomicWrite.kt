package com.re.music.data.util

import java.io.File
import java.io.IOException

/**
 * 文本文件的原子写：先写同目录的 `.tmp`，再 rename 覆盖目标。
 *
 * 直接 `File.writeText()` 的隐患是写入过程被打断（进程被杀、存储满、断电）会留下
 * 半截 JSON；读取方用 runCatching 兜底就变成"静默返回空列表"——用户体感是曲库突然全没了。
 * 同目录 rename 在同一文件系统上是原子的，最差也是旧文件完整保留。
 *
 * 注意：不做 fsync。真正掉电时仍可能丢最后一次写入，但不会产生损坏文件。
 */
object AtomicWrite {

    @Throws(IOException::class)
    fun text(target: File, content: String) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, target.name + ".tmp")
        tmp.writeText(content)
        // POSIX 上 renameTo 会覆盖已存在的目标；个别实现会失败，兜底删一次再试
        if (!tmp.renameTo(target)) {
            target.delete()
            if (!tmp.renameTo(target)) {
                tmp.delete()
                throw IOException("atomic rename failed: ${target.name}")
            }
        }
    }
}
