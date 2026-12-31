package com.re.music.data

import java.util.Calendar
import java.util.GregorianCalendar
import java.util.TimeZone

/**
 * 春节限定图标日期窗口（纯 JVM 实现，minSdk 24 可用，不依赖 java.time，方便 JUnit 直跑）。
 *
 * 窗口定义：每年正月初一前一日（除夕）00:00 起，到正月十五（初一 + 14 天）24:00 前，按设备本地时区判断。
 * 其余日期一律返回 false（普通图标为常态）。
 * 正月初一公历日期表来自香港天文台历法对照表（2024..2040）及通行农历对照（2041..2045）。
 */
object SpringFestivalDates {

    /** year -> [month(1..12), day]（正月初一公历日期）。 */
    private val CNY_DAY_ONE: Map<Int, IntArray> = mapOf(
        2024 to intArrayOf(2, 10),
        2025 to intArrayOf(1, 29),
        2026 to intArrayOf(2, 17),
        2027 to intArrayOf(2, 6),
        2028 to intArrayOf(1, 26),
        2029 to intArrayOf(2, 13),
        2030 to intArrayOf(2, 3),
        2031 to intArrayOf(1, 23),
        2032 to intArrayOf(2, 11),
        2033 to intArrayOf(1, 31),
        2034 to intArrayOf(2, 19),
        2035 to intArrayOf(2, 8),
        2036 to intArrayOf(1, 28),
        2037 to intArrayOf(2, 15),
        2038 to intArrayOf(2, 4),
        2039 to intArrayOf(1, 24),
        2040 to intArrayOf(2, 12),
        2041 to intArrayOf(2, 1),
        2042 to intArrayOf(1, 22),
        2043 to intArrayOf(2, 10),
        2044 to intArrayOf(1, 30),
        2045 to intArrayOf(2, 17),
    )

    /** [nowMs] 指定时刻是否落在春节窗口（除夕至正月十五，含首尾）内。 */
    fun isSpringFestival(
        nowMs: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault(),
    ): Boolean {
        val local = Calendar.getInstance(timeZone).apply { timeInMillis = nowMs }
        val year = local.get(Calendar.YEAR)
        // 正月初一只在 1/2 月，除夕最早为 1 月 20 日，不会跨公历年，查本年即可。
        val pair = CNY_DAY_ONE[year] ?: return false
        val dayOne = midnight(year, pair[0], pair[1], timeZone)
        val start = (dayOne.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, -1) }.timeInMillis
        // 正月十五的次日零点作为排他上界，避免边界毫秒误差。
        val endExclusive = (dayOne.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, 15) }.timeInMillis
        return nowMs in start until endExclusive
    }

    private fun midnight(year: Int, month: Int, day: Int, timeZone: TimeZone): Calendar =
        GregorianCalendar(timeZone).apply {
            clear()
            set(year, month - 1, day, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
}
