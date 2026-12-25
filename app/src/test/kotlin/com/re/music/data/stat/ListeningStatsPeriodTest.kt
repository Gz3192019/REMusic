package com.re.music.data.stat

import java.util.Calendar
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ListeningStatsPeriodTest {

    private val oldZone: TimeZone = TimeZone.getDefault()

    private fun withShanghai(block: () -> Unit) {
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Shanghai"))
            block()
        } finally {
            TimeZone.setDefault(oldZone)
        }
    }

    private fun millisOf(y: Int, month: Int, day: Int): Long {
        val cal = Calendar.getInstance()
        cal.clear()
        cal.set(y, month, day, 10, 0, 0)
        return cal.timeInMillis
    }

    @Test
    fun weekKeysStartsMondayAndSupportsOffset() = withShanghai {
        val now = millisOf(2026, Calendar.DECEMBER, 21) // Monday
        val week = ListeningStatsStore.weekKeys(now)
        assertEquals(7, week.size)
        assertEquals(20261221, week.first())
        assertEquals(20261227, week.last())

        val prev = ListeningStatsStore.weekKeysAt(now, -1)
        assertEquals(20261214, prev.first())
        assertEquals(20261220, prev.last())

        val next = ListeningStatsStore.weekKeysAt(now, 1)
        assertEquals(20261228, next.first())
        assertEquals(20270103, next.last())
    }

    @Test
    fun monthKeysCoversLeapAndNormalMonthsWithOffset() = withShanghai {
        val now = millisOf(2026, Calendar.DECEMBER, 21)
        val dec = ListeningStatsStore.monthKeys(now)
        assertEquals(31, dec.size)
        assertEquals(20261201, dec.first())
        assertEquals(20261231, dec.last())

        val nov = ListeningStatsStore.monthKeysAt(now, -1)
        assertEquals(30, nov.size)
        assertEquals(20261101, nov.first())
        assertEquals(20261130, nov.last())
    }

    @Test
    fun periodAndPreviousPeriodKeysMatchPeriodType() = withShanghai {
        val now = millisOf(2026, Calendar.DECEMBER, 21)
        val week = ListeningStatsStore.weekKeys(now)
        val prevWeek = ListeningStatsStore.weekKeysAt(now, -1)
        val prevMonth = ListeningStatsStore.monthKeysAt(now, -1)

        assertEquals(week, ListeningStatsStore.periodKeys(0, now, 0))
        assertEquals(prevWeek, ListeningStatsStore.previousPeriodKeys(0, now, 0))
        assertTrue(ListeningStatsStore.periodKeys(2, now, 0).isEmpty())
        assertTrue(ListeningStatsStore.previousPeriodKeys(2, now, 0).isEmpty())
        assertEquals(prevMonth, ListeningStatsStore.previousPeriodKeys(1, now, 0))
    }

    @Test
    fun dayMillisRoundTripsDayKey() = withShanghai {
        val millis = ListeningStatsStore.dayMillis(20261221)
        val cal = Calendar.getInstance().apply { timeInMillis = millis }
        assertEquals(2026, cal.get(Calendar.YEAR))
        assertEquals(Calendar.DECEMBER, cal.get(Calendar.MONTH))
        assertEquals(21, cal.get(Calendar.DAY_OF_MONTH))
        assertEquals(20261221, ListeningStatsStore.dayKey(millis))
    }
}
