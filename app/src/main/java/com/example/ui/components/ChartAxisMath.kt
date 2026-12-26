package com.example.ui.components

import com.example.data.model.Candle
import com.example.data.model.Timeframe
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow

data class PriceScaleTicks(
    val step: Double,
    val decimals: Int,
    val ticks: List<Double>,
)

/**
 * Pure math helpers for TradingView-style Y-axis price scaling,
 * adaptive decimal precision, X-axis time spacing, and exact 1m/3m/15m candle close countdowns.
 */
object ChartAxisMath {

    private val NICE_MULTIPLIERS = doubleArrayOf(1.0, 2.0, 2.5, 5.0, 10.0)

    /**
     * Generates clean evenly-spaced price ticks (e.g. 3,648.5, 3,648.0, 3,647.5)
     * adapting automatically to vertical height and zoom scale.
     */
    fun computeNicePriceScale(
        minPrice: Double,
        maxPrice: Double,
        availableHeightPx: Float,
        targetSpacingPx: Float,
    ): PriceScaleTicks {
        val range = max(maxPrice - minPrice, max(abs(maxPrice) * 1e-6, 1e-4))
        val targetCount = if (targetSpacingPx <= 0f) {
            8
        } else {
            (availableHeightPx / targetSpacingPx).toInt().coerceIn(4, 30)
        }

        val roughStep = range / targetCount
        val magnitude = 10.0.pow(floor(log10(roughStep)))
        var niceStep = 10.0 * magnitude
        for (m in NICE_MULTIPLIERS) {
            val candidate = m * magnitude
            if (candidate >= roughStep - 1e-12) {
                niceStep = candidate
                break
            }
        }

        val decimals = decimalsForStep(niceStep)
        val firstTick = ceil((minPrice - niceStep * 1e-9) / niceStep) * niceStep
        val ticks = ArrayList<Double>(targetCount + 4)
        var current = firstTick
        var guard = 0
        while (current <= maxPrice + niceStep * 1e-9 && guard < 40) {
            // Avoid "-0.0"
            ticks.add(if (abs(current) < 1e-9) 0.0 else current)
            current += niceStep
            guard++
        }

        return PriceScaleTicks(
            step = niceStep,
            decimals = decimals,
            ticks = ticks,
        )
    }

    /**
     * Matches TradingView-style GOLD precision: 1 decimal for steps >= 0.5 (e.g. 3,642.2 / 3,648.5),
     * 2 decimals for finer zooms, 3-4 only for ultra-small spans.
     */
    fun decimalsForStep(step: Double): Int {
        return when {
            step >= 10.0 -> 1
            step >= 0.5 -> 1
            step >= 0.05 -> 2
            step >= 0.005 -> 3
            else -> 4
        }
    }

    fun formatAxisPrice(price: Double, decimals: Int): String {
        val safeDecimals = decimals.coerceIn(0, 4)
        val value = if (abs(price) < 1e-9) 0.0 else price
        return String.format(Locale.US, "%,.${safeDecimals}f", value)
    }

    /**
     * Returns exact remaining seconds until the currently active candle closes for 1m, 3m, or 15m.
     * Aligns with the latest candle's real Hyperliquid openTimeMs when open, or UTC interval boundary when live.
     */
    fun remainingCandleSeconds(
        timeframe: Timeframe,
        nowMs: Long,
        latestCandle: Candle?,
    ): Long {
        val intervalMs = timeframe.intervalMs
        val remainingMs = if (
            latestCandle != null &&
            nowMs >= latestCandle.openTimeMs &&
            nowMs < latestCandle.openTimeMs + intervalMs
        ) {
            (latestCandle.openTimeMs + intervalMs) - nowMs
        } else {
            val mod = ((nowMs % intervalMs) + intervalMs) % intervalMs
            intervalMs - mod
        }
        val maxSec = (intervalMs / 1000L) - 1L
        return (remainingMs / 1000L).coerceIn(0L, max(0L, maxSec))
    }

    fun formatCountdown(totalSeconds: Long): String {
        val safe = totalSeconds.coerceAtLeast(0L)
        val mins = safe / 60L
        val secs = safe % 60L
        return String.format(Locale.US, "%02d:%02d", mins, secs)
    }

    /**
     * Returns an aligned interval in milliseconds for clean bottom X-axis timestamps.
     */
    fun pickTimeAxisStepMs(
        timeframe: Timeframe,
        visibleSpanMs: Long,
        maxLabels: Int,
    ): Long {
        val safeMax = max(2, maxLabels)
        val minStepMs = visibleSpanMs / safeMax
        val candidatesMin = when (timeframe) {
            Timeframe.M1 -> longArrayOf(1, 2, 5, 10, 15, 30, 60, 120, 180, 240, 360)
            Timeframe.M3 -> longArrayOf(3, 6, 15, 30, 60, 120, 180, 240, 360, 720)
            Timeframe.M15 -> longArrayOf(15, 30, 60, 120, 180, 240, 360, 720, 1440)
        }
        for (minutes in candidatesMin) {
            val stepMs = minutes * 60_000L
            if (stepMs >= minStepMs) return stepMs
        }
        return 1440L * 60_000L
    }
}
