package com.re.music.data.plugin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

class PluginDatesTest {

    private val dayMs = 24L * 60 * 60 * 1000L

    private fun isoUtc(epochMs: Long): String {
        return SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(epochMs)
    }

    @Test
    fun activeSinceDateProducesYyyyMmDdForRequestedCalendarDays() {
        // 2026-06-15T12:00:00Z（全球常见时区均为 6 月 15 日或次日凌晨前无歧义窗口，用区间断言免疫时区差）
        val nowMs = 1_781_524_800_000L
        val since = PluginDates.activeSinceDate(180, nowMs)
        assertTrue(Regex("""^\d{4}-\d{2}-\d{2}$""").matches(since))
        val parsed = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(since)!!.time
        val diff = nowMs - parsed
        assertTrue("diff=$diff 应在 (179d, 181d] 内", diff > 179 * dayMs && diff <= 181 * dayMs)
    }

    @Test
    fun isRecentPushMatchesDayTruncationSemantics() {
        val nowMs = 1_781_524_800_000L
        assertTrue(PluginDates.isRecentPush(isoUtc(nowMs - 10 * dayMs - 3600_000L), 180, nowMs))
        // 180 天 + 2 小时：Duration.toDays() 截断为 180 仍算活跃
        assertTrue(PluginDates.isRecentPush(isoUtc(nowMs - 180 * dayMs - 2 * 3600_000L), 180, nowMs))
        // 181 天整：超过 180 不再活跃
        assertFalse(PluginDates.isRecentPush(isoUtc(nowMs - 181 * dayMs), 180, nowMs))
        // 未来时间视为活跃
        assertTrue(PluginDates.isRecentPush(isoUtc(nowMs + 2 * dayMs), 180, nowMs))
    }

    @Test
    fun isRecentPushHandlesMillisAndInvalidStrings() {
        val nowMs = 1_781_524_800_000L
        assertTrue(PluginDates.isRecentPush("2026-06-10T08:30:15.123Z", 180, nowMs))
        assertTrue(PluginDates.isRecentPush("not-a-date", 180, nowMs))
        assertTrue(PluginDates.isRecentPush("", 180, nowMs))
        assertEquals(true, PluginDates.isRecentPush("  ", 180, nowMs))
    }
}
