package com.re.music.data.plugin

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * 源市场活跃仓库筛选用的纯 JVM 日期计算（替代需 API 26 的 java.time，minSdk 24 直接可用）。
 * 不依赖 Android 类、不引用 LxCatalog 单例，便于在 JVM 单测直接调用。
 */
internal object PluginDates {

    private const val DAY_MS = 24L * 60L * 60L * 1000L

    /** 近 [activeDays] 天的起始日期字符串（yyyy-MM-dd，设备本地时区日历日，等价 LocalDate.now().minusDays(n)）。 */
    fun activeSinceDate(activeDays: Int, nowMs: Long = System.currentTimeMillis()): String {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
        cal.add(Calendar.DAY_OF_YEAR, -activeDays)
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
    }

    /**
     * `pushed_at`（ISO-8601 UTC，如 2026-12-20T10:15:30Z）是否在近 [activeDays] 天内；
     * 与原 Duration.toDays() 一样按整天数向零截断比较；解析失败返回 true（不误杀）。
     */
    fun isRecentPush(pushedAt: String, activeDays: Int, nowMs: Long = System.currentTimeMillis()): Boolean {
        val atMs = parseIsoUtcMs(pushedAt) ?: return true
        return (nowMs - atMs) / DAY_MS <= activeDays
    }

    private fun parseIsoUtcMs(text: String): Long? {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return null
        val patterns = listOf("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", "yyyy-MM-dd'T'HH:mm:ss'Z'")
        for (p in patterns) {
            try {
                val fmt = SimpleDateFormat(p, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                    isLenient = false
                }
                val d: Date = fmt.parse(trimmed) ?: continue
                return d.time
            } catch (_: java.text.ParseException) {
                // 换下一个精度模式继续尝试
            }
        }
        return null
    }
}
