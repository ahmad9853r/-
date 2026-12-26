package com.example

import com.example.util.Formatters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class IranTimeFormatterTest {

    @Test
    fun gregorianToJalali_nowruzAndDecember() {
        assertEquals(Triple(1405, 1, 1), Formatters.gregorianToJalali(2026, 3, 21))
        assertEquals(Triple(1405, 10, 5), Formatters.gregorianToJalali(2026, 12, 26))
        assertEquals(Triple(1404, 1, 1), Formatters.gregorianToJalali(2025, 3, 21))
    }

    @Test
    fun formatters_usePermanentIranUtcPlus330() {
        val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(2026, Calendar.DECEMBER, 26, 7, 9, 15)
        }
        val ts = utcCal.timeInMillis
        assertEquals("10:39", Formatters.formatTimeHm(ts))
        assertEquals("10:39:15", Formatters.formatTimeHms(ts))
        assertEquals("1405/10/05", Formatters.formatJalaliDate(ts))
        assertEquals("1405/10/05  10:39", Formatters.formatDateTime(ts))
        assertEquals("1405/10/05  10:39:15", Formatters.formatDateTimeHmsIran(ts))
        assertEquals("10/05 10:39", Formatters.formatCrosshairAxisTimeIran(ts))
    }

    @Test
    fun formatAxisTickIran_showsShortJalaliDateAtIranMidnight() {
        // 2026-12-25 20:30:00 UTC == 2026-12-26 00:00:00 IRST == 1405/10/05 00:00
        val utcMidnightIran = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(2026, Calendar.DECEMBER, 25, 20, 30, 0)
        }.timeInMillis

        assertTrue(Formatters.isIranMidnight(utcMidnightIran))
        assertEquals("10/05", Formatters.formatAxisTickIran(utcMidnightIran))
        assertEquals("00:15", Formatters.formatAxisTickIran(utcMidnightIran + 15 * 60_000L))
    }
}
