package com.example

import com.example.data.model.Candle
import com.example.data.model.Timeframe
import com.example.ui.components.ChartAxisMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChartAxisMathTest {

    @Test
    fun computeNicePriceScale_goldHalfDollarTicks() {
        val scale = ChartAxisMath.computeNicePriceScale(
            minPrice = 3635.5,
            maxPrice = 3648.5,
            availableHeightPx = 780f,
            targetSpacingPx = 30f,
        )
        assertEquals(0.5, scale.step, 1e-6)
        assertEquals(1, scale.decimals)
        assertEquals("3,648.5", ChartAxisMath.formatAxisPrice(3648.5, scale.decimals))
        assertEquals("3,642.0", ChartAxisMath.formatAxisPrice(3642.0, scale.decimals))
        assertTrue(scale.ticks.contains(3648.5))
        assertTrue(scale.ticks.contains(3642.0))
        assertTrue(scale.ticks.contains(3635.5))

        val wideScale = ChartAxisMath.computeNicePriceScale(
            minPrice = 3600.0,
            maxPrice = 3700.0,
            availableHeightPx = 600f,
            targetSpacingPx = 30f,
        )
        assertEquals(5.0, wideScale.step, 1e-6)
        assertEquals(1, wideScale.decimals)
        assertEquals("3,650.0", ChartAxisMath.formatAxisPrice(3650.0, wideScale.decimals))
    }

    @Test
    fun remainingCandleSeconds_handles1m3m15mCorrectly() {
        val base15m = 1_766_700_000_000L // arbitrary epoch
        val aligned15m = base15m - (base15m % Timeframe.M15.intervalMs)
        val openCandle15m = Candle(
            openTimeMs = aligned15m,
            closeTimeMs = aligned15m + Timeframe.M15.intervalMs - 1L,
            open = 3642.0,
            high = 3643.0,
            low = 3641.5,
            close = 3642.2,
            volume = 10.0,
            tradeCount = 5,
        )
        // 11m48s elapsed -> 03:12 remaining (matches screenshot!)
        val now15m = aligned15m + (11 * 60 + 48) * 1000L
        val rem15m = ChartAxisMath.remainingCandleSeconds(Timeframe.M15, now15m, openCandle15m)
        assertEquals(192L, rem15m)
        assertEquals("03:12", ChartAxisMath.formatCountdown(rem15m))

        // 3m candle: 15s elapsed -> 02:45 remaining
        val aligned3m = base15m - (base15m % Timeframe.M3.intervalMs)
        val rem3m = ChartAxisMath.remainingCandleSeconds(Timeframe.M3, aligned3m + 15_000L, null)
        assertEquals(165L, rem3m)
        assertEquals("02:45", ChartAxisMath.formatCountdown(rem3m))

        // 1m candle: 42s elapsed -> 00:18 remaining
        val aligned1m = base15m - (base15m % Timeframe.M1.intervalMs)
        val rem1m = ChartAxisMath.remainingCandleSeconds(Timeframe.M1, aligned1m + 42_000L, null)
        assertEquals(18L, rem1m)
        assertEquals("00:18", ChartAxisMath.formatCountdown(rem1m))
    }

    @Test
    fun pickTimeAxisStepMs_returnsAlignedIntervals() {
        val m1Step = ChartAxisMath.pickTimeAxisStepMs(Timeframe.M1, 45 * 60_000L, 5)
        assertEquals(10 * 60_000L, m1Step)

        val m3Step = ChartAxisMath.pickTimeAxisStepMs(Timeframe.M3, 120 * 60_000L, 4)
        assertEquals(30 * 60_000L, m3Step)

        val m15Step = ChartAxisMath.pickTimeAxisStepMs(Timeframe.M15, 12 * 60 * 60_000L, 4)
        assertEquals(180 * 60_000L, m15Step)
    }
}
