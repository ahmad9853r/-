package com.example

import com.example.data.model.Candle
import com.example.data.model.MarketStatusType
import com.example.data.model.Timeframe
import com.example.data.remote.HyperliquidApiService
import com.example.domain.MarketStatusEvaluator
import com.example.ui.viewmodel.mergeLiveCandle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MarketAnalyzerAndParserTest {

    private val apiService = HyperliquidApiService()

    @Test
    fun `parseMetaAndAssetCtxsForGold finds exact xyz GOLD symbol`() {
        val sampleJson = """
            [
              {
                "universe": [
                  {"name": "xyz:XYZ100", "szDecimals": 2, "maxLeverage": 20},
                  {"name": "xyz:GOLD", "szDecimals": 3, "maxLeverage": 25}
                ]
              },
              [
                {"markPx": "21000.5", "prevDayPx": "20800.0", "dayNtlVlm": "1200000.0"},
                {"markPx": "3342.85", "midPx": "3342.80", "oraclePx": "3342.50", "prevDayPx": "3310.00", "dayNtlVlm": "9450123.5", "openInterest": "1240.2", "funding": "0.000012"}
              ]
            ]
        """.trimIndent()

        val info = apiService.parseMetaAndAssetCtxsForGold(sampleJson, dex = "xyz")
        assertNotNull(info)
        assertEquals("xyz:GOLD", info!!.symbol)
        assertEquals("xyz", info.dexName)
        assertEquals(3342.85, info.markPrice, 0.001)
        assertEquals(25, info.maxLeverage)
        assertNotNull(info.change24hPercent)
        assertTrue(info.change24hPercent!! > 0.9)
    }

    @Test
    fun `parseMetaAndAssetCtxsForGold does not mix unrelated assets`() {
        val noGoldJson = """
            [
              {"universe": [{"name": "xyz:BTC"}, {"name": "xyz:SILVER"}]},
              [{"markPx": "95000.0"}, {"markPx": "34.5"}]
            ]
        """.trimIndent()
        val info = apiService.parseMetaAndAssetCtxsForGold(noGoldJson, dex = "xyz")
        assertNull(info)
    }

    @Test
    fun `parseCandleArray parses and sorts Hyperliquid candleSnapshot payload`() {
        val raw = """
            [
              {"t": 1735689660000, "T": 1735689719999, "s": "xyz:GOLD", "i": "1m", "o": "3341.0", "c": "3343.2", "h": "3344.0", "l": "3340.5", "v": "18.5", "n": 14},
              {"t": 1735689600000, "T": 1735689659999, "s": "xyz:GOLD", "i": "1m", "o": "3340.0", "c": "3341.0", "h": "3341.5", "l": "3339.2", "v": "12.0", "n": 9}
            ]
        """.trimIndent()

        val candles = apiService.parseCandleArray(raw)
        assertEquals(2, candles.size)
        assertEquals(1735689600000L, candles[0].openTimeMs)
        assertEquals(3343.2, candles[1].close, 0.001)
        assertEquals(14, candles[1].tradeCount)
    }

    @Test
    fun `market status evaluator detects offline, weekend quiet, and live states accurately`() {
        val satCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            set(2026, Calendar.DECEMBER, 26, 12, 0, 0)
        }
        val satMs = satCal.timeInMillis
        val staleCandle = Candle(
            openTimeMs = satMs - 6 * 3600_000L,
            closeTimeMs = satMs - 5 * 3600_000L,
            open = 3300.0,
            high = 3305.0,
            low = 3298.0,
            close = 3302.0,
            volume = 10.0,
            tradeCount = 0,
        )

        val offlineStatus = MarketStatusEvaluator.evaluate(
            isOnline = false,
            candles = listOf(staleCandle),
            timeframe = Timeframe.M15,
            lastPrice = 3302.0,
            lastUpdateMs = staleCandle.closeTimeMs,
            hyperliquidReachable = false,
            nowMs = satMs,
        )
        assertEquals(MarketStatusType.OFFLINE_CACHED, offlineStatus.type)

        val weekendStatus = MarketStatusEvaluator.evaluate(
            isOnline = true,
            candles = listOf(staleCandle),
            timeframe = Timeframe.M15,
            lastPrice = 3302.0,
            lastUpdateMs = staleCandle.closeTimeMs,
            hyperliquidReachable = true,
            nowMs = satMs,
        )
        assertEquals(MarketStatusType.WEEKEND_QUIET, weekendStatus.type)

        val freshCandle = staleCandle.copy(
            openTimeMs = satMs - 60_000L,
            closeTimeMs = satMs - 1_000L,
            tradeCount = 5,
        )
        val liveStatus = MarketStatusEvaluator.evaluate(
            isOnline = true,
            candles = listOf(freshCandle),
            timeframe = Timeframe.M1,
            lastPrice = 3302.0,
            lastUpdateMs = satMs - 1_000L,
            hyperliquidReachable = true,
            nowMs = satMs,
        )
        assertEquals(MarketStatusType.LIVE, liveStatus.type)
    }

    @Test
    fun `mergeLiveCandle updates existing open candle and appends new candle`() {
        val c1 = Candle(1000L, 1999L, 3300.0, 3302.0, 3299.0, 3301.0, 10.0, 2)
        val c1Updated = Candle(1000L, 1999L, 3300.0, 3305.0, 3299.0, 3304.0, 25.0, 8)
        val c2 = Candle(2000L, 2999L, 3304.0, 3306.0, 3303.0, 3305.0, 5.0, 3)

        val afterUpdate = mergeLiveCandle(listOf(c1), c1Updated)
        assertEquals(1, afterUpdate.size)
        assertEquals(3304.0, afterUpdate[0].close, 0.001)

        val afterAppend = mergeLiveCandle(afterUpdate, c2)
        assertEquals(2, afterAppend.size)
        assertEquals(3305.0, afterAppend[1].close, 0.001)
    }
}
