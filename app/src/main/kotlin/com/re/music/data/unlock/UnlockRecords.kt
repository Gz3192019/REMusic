package com.re.music.data.unlock

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * 已解锁记录。
 *
 * 为什么不直接扫 `filesDir/unlocked`：原地替换成功的产物落在用户自己的目录里，
 * 扫私有缓存根本看不到；而且记录要保留"原文件叫什么、在哪儿、什么时候解的"，
 * 这些只有解密那一刻才知道，事后无法复原。
 *
 * 存储用 SharedPreferences 里的一段 JSON，最多留 [MAX_RECORDS] 条（新的在前）。
 */
data class UnlockRecord(
    /** 解密产物路径（缓存目录或用户目录）。 */
    val outputPath: String,
    val outputName: String,
    /** 真实容器：flac / mp3 / m4a … */
    val format: String,
    val bytes: Long,
    /** 原加密文件名。 */
    val sourceName: String,
    /** 原加密文件路径；SAF 选的文件没有路径时为 null。 */
    val sourcePath: String?,
    /** 是否原地替换（false = 只进私有缓存）。 */
    val replaced: Boolean,
    val timestampMs: Long,
)

object UnlockRecords {

    private const val PREFS = "remusic_unlock_records"
    private const val KEY = "records"
    private const val MAX_RECORDS = 60

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun list(context: Context): List<UnlockRecord> {
        val raw = prefs(context).getString(KEY, null) ?: return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                add(
                    UnlockRecord(
                        outputPath = obj.optString("outputPath"),
                        outputName = obj.optString("outputName"),
                        format = obj.optString("format"),
                        bytes = obj.optLong("bytes"),
                        sourceName = obj.optString("sourceName"),
                        sourcePath = obj.optString("sourcePath").takeIf { it.isNotBlank() },
                        replaced = obj.optBoolean("replaced"),
                        timestampMs = obj.optLong("timestampMs"),
                    ),
                )
            }
        }
    }

    /** 记一条；同一个产物路径只保留最新一条，避免重解时刷屏。 */
    fun add(context: Context, record: UnlockRecord) {
        if (record.outputPath.isBlank()) return
        val existing = list(context).filterNot { it.outputPath == record.outputPath }
        val merged = (listOf(record) + existing).take(MAX_RECORDS)
        val array = JSONArray()
        merged.forEach { item ->
            array.put(
                JSONObject().apply {
                    put("outputPath", item.outputPath)
                    put("outputName", item.outputName)
                    put("format", item.format)
                    put("bytes", item.bytes)
                    put("sourceName", item.sourceName)
                    put("sourcePath", item.sourcePath ?: "")
                    put("replaced", item.replaced)
                    put("timestampMs", item.timestampMs)
                },
            )
        }
        prefs(context).edit().putString(KEY, array.toString()).apply()
    }

    fun clear(context: Context) {
        prefs(context).edit().remove(KEY).apply()
    }

    /** 记录里指向的文件还在不在（用户可能自己删了）。 */
    fun exists(record: UnlockRecord): Boolean =
        record.outputPath.isNotBlank() && java.io.File(record.outputPath).isFile
}
