package com.example.util

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

object Formatters {

    /**
     * Permanent Iran Standard Time (IRST, UTC+03:30).
     * Iran permanently abolished DST in September 2022; using explicit GMT+03:30 avoids
     * stale tzdata DST offsets on older Android devices/emulators (API 24-32).
     */
    const val IRAN_OFFSET_MS: Long = (3L * 60L + 30L) * 60_000L
    val IRAN_TIME_ZONE: TimeZone = TimeZone.getTimeZone("GMT+03:30")

    fun formatPrice(price: Double?): String {
        if (price == null || price.isNaN() || price.isInfinite()) return "—"
        return String.format(Locale.US, "$%,.2f", price)
    }

    fun formatPriceCompact(price: Double): String {
        return String.format(Locale.US, "%,.2f", price)
    }

    fun formatSignedPercent(percent: Double?): String {
        if (percent == null || percent.isNaN() || percent.isInfinite()) return "—"
        val sign = if (percent >= 0) "+" else ""
        return String.format(Locale.US, "%s%.2f%%", sign, percent)
    }

    fun formatVolume(volume: Double?): String {
        if (volume == null || volume.isNaN() || volume.isInfinite()) return "—"
        val absVal = abs(volume)
        return when {
            absVal >= 1_000_000_000 -> String.format(Locale.US, "$%.2fB", volume / 1_000_000_000.0)
            absVal >= 1_000_000 -> String.format(Locale.US, "$%.2fM", volume / 1_000_000.0)
            absVal >= 1_000 -> String.format(Locale.US, "$%.1fK", volume / 1_000.0)
            else -> String.format(Locale.US, "$%.0f", volume)
        }
    }

    fun formatBaseVolume(volume: Double): String {
        val absVal = abs(volume)
        return when {
            absVal >= 1_000_000 -> String.format(Locale.US, "%.2fM", volume / 1_000_000.0)
            absVal >= 1_000 -> String.format(Locale.US, "%.2fK", volume / 1_000.0)
            absVal >= 1 -> String.format(Locale.US, "%.2f", volume)
            else -> String.format(Locale.US, "%.4f", volume)
        }
    }

    fun formatTimeHm(timestampMs: Long?): String {
        if (timestampMs == null || timestampMs <= 0L) return "—"
        val sdf = SimpleDateFormat("HH:mm", Locale.US).apply {
            timeZone = IRAN_TIME_ZONE
        }
        return sdf.format(Date(timestampMs))
    }

    fun formatTimeHms(timestampMs: Long?): String {
        if (timestampMs == null || timestampMs <= 0L) return "—"
        val sdf = SimpleDateFormat("HH:mm:ss", Locale.US).apply {
            timeZone = IRAN_TIME_ZONE
        }
        return sdf.format(Date(timestampMs))
    }

    fun formatJalaliDate(timestampMs: Long?): String {
        if (timestampMs == null || timestampMs <= 0L) return "—"
        val (jy, jm, jd) = toJalaliInIran(timestampMs)
        return String.format(Locale.US, "%04d/%02d/%02d", jy, jm, jd)
    }

    fun formatJalaliDateShort(timestampMs: Long?): String {
        if (timestampMs == null || timestampMs <= 0L) return "—"
        val (_, jm, jd) = toJalaliInIran(timestampMs)
        return String.format(Locale.US, "%02d/%02d", jm, jd)
    }

    fun formatDateTime(timestampMs: Long?): String {
        if (timestampMs == null || timestampMs <= 0L) return "—"
        return "${formatJalaliDate(timestampMs)}  ${formatTimeHm(timestampMs)}"
    }

    fun formatDateTimeHmsIran(timestampMs: Long?): String {
        if (timestampMs == null || timestampMs <= 0L) return "—"
        return "${formatJalaliDate(timestampMs)}  ${formatTimeHms(timestampMs)}"
    }

    fun formatCrosshairAxisTimeIran(timestampMs: Long): String {
        return "${formatJalaliDateShort(timestampMs)} ${formatTimeHm(timestampMs)}"
    }

    fun isIranMidnight(timestampMs: Long): Boolean {
        val localMs = timestampMs + IRAN_OFFSET_MS
        val dayMs = 86_400_000L
        val mod = ((localMs % dayMs) + dayMs) % dayMs
        return mod == 0L
    }

    fun formatAxisTickIran(timestampMs: Long): String {
        return if (isIranMidnight(timestampMs)) {
            formatJalaliDateShort(timestampMs)
        } else {
            formatTimeHm(timestampMs)
        }
    }

    fun toJalaliInIran(timestampMs: Long): Triple<Int, Int, Int> {
        val cal = Calendar.getInstance(IRAN_TIME_ZONE).apply {
            timeInMillis = timestampMs
        }
        val gy = cal.get(Calendar.YEAR)
        val gm = cal.get(Calendar.MONTH) + 1
        val gd = cal.get(Calendar.DAY_OF_MONTH)
        return gregorianToJalali(gy, gm, gd)
    }

    /**
     * Standard Gregorian to Jalali (Shamsi) conversion algorithm.
     */
    fun gregorianToJalali(gy: Int, gm: Int, gd: Int): Triple<Int, Int, Int> {
        val gDaysInMonth = intArrayOf(0, 31, 59, 90, 120, 151, 181, 212, 243, 273, 304, 334)
        val gy2 = if (gm > 2) gy + 1 else gy
        var days = 355666 + (365 * gy) + ((gy2 + 3) / 4) - ((gy2 + 99) / 100) + ((gy2 + 399) / 400) +
            gd + gDaysInMonth[gm - 1]
        var jy = -1595 + (33 * (days / 12053))
        days %= 12053
        jy += 4 * (days / 1461)
        days %= 1461
        if (days > 365) {
            jy += (days - 1) / 365
            days = (days - 1) % 365
        }
        val jm: Int
        val jd: Int
        if (days < 186) {
            jm = 1 + (days / 31)
            jd = 1 + (days % 31)
        } else {
            jm = 7 + ((days - 186) / 30)
            jd = 1 + ((days - 186) % 30)
        }
        return Triple(jy, jm, jd)
    }

    fun formatRelativeAgeFa(timestampMs: Long?, nowMs: Long = System.currentTimeMillis()): String {
        if (timestampMs == null || timestampMs <= 0L) return "نامشخص"
        val diffSec = ((nowMs - timestampMs) / 1000L).coerceAtLeast(0L)
        return when {
            diffSec < 10 -> "همین الان"
            diffSec < 60 -> "$diffSec ثانیه پیش"
            diffSec < 3600 -> "${diffSec / 60} دقیقه پیش"
            diffSec < 86400 -> "${diffSec / 3600} ساعت پیش"
            else -> "${diffSec / 86400} روز پیش"
        }
    }
}
