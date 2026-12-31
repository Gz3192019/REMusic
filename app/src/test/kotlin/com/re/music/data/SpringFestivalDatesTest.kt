package com.re.music.data

import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpringFestivalDatesTest {

    private val tz: TimeZone = TimeZone.getTimeZone("Asia/Shanghai")

    private fun ms(text: String): Long =
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).apply { timeZone = tz }.parse(text)!!.time

    @Test
    fun spring2027WindowStartsOnNewYearsEveAndEndsOnLanternNight() {
        // 2027 正月初一为 2 月 6 日：除夕 2 月 5 日 00:00 起，正月十五 2 月 20 日 23:59 止
        assertFalse(SpringFestivalDates.isSpringFestival(ms("2027-02-04 23:59"), tz))
        assertTrue(SpringFestivalDates.isSpringFestival(ms("2027-02-05 00:00"), tz))
        assertTrue(SpringFestivalDates.isSpringFestival(ms("2027-02-06 12:00"), tz))
        assertTrue(SpringFestivalDates.isSpringFestival(ms("2027-02-20 23:59"), tz))
        assertFalse(SpringFestivalDates.isSpringFestival(ms("2027-02-21 00:00"), tz))
    }

    @Test
    fun januaryCnyCrossesNewYearEveWithoutCrossingGregorianYear() {
        // 2028 正月初一为 1 月 26 日：除夕为 1 月 25 日，元宵节为 2 月 9 日
        assertFalse(SpringFestivalDates.isSpringFestival(ms("2028-01-24 23:59"), tz))
        assertTrue(SpringFestivalDates.isSpringFestival(ms("2028-01-25 00:00"), tz))
        assertTrue(SpringFestivalDates.isSpringFestival(ms("2028-02-09 23:59"), tz))
        assertFalse(SpringFestivalDates.isSpringFestival(ms("2028-02-10 00:00"), tz))
    }

    @Test
    fun ordinaryDatesAndNewYearsDayStayOnDefaultIcon() {
        assertFalse(SpringFestivalDates.isSpringFestival(ms("2027-01-01 00:00"), tz))
        assertFalse(SpringFestivalDates.isSpringFestival(ms("2027-06-01 12:00"), tz))
        assertFalse(SpringFestivalDates.isSpringFestival(ms("2027-12-31 23:59"), tz))
        assertFalse(SpringFestivalDates.isSpringFestival(ms("2023-01-21 12:00"), tz)) // 表外年份回退普通图标
    }
}
