package com.example.domain

import com.example.data.model.Candle
import com.example.data.model.MarketStatus
import com.example.data.model.MarketStatusType
import com.example.data.model.Timeframe
import java.util.Calendar
import java.util.TimeZone

/**
 * Determines authentic market availability status without ever fabricating prices or mixing markets.
 * Uses UTC commodity market hours as supporting context alongside real Hyperliquid candle freshness.
 */
object MarketStatusEvaluator {

    fun evaluate(
        isOnline: Boolean,
        candles: List<Candle>,
        timeframe: Timeframe,
        lastPrice: Double?,
        lastUpdateMs: Long?,
        hyperliquidReachable: Boolean?,
        nowMs: Long = System.currentTimeMillis(),
    ): MarketStatus {
        val latestCandleTime = candles.lastOrNull()?.closeTimeMs ?: lastUpdateMs
        val effectivePrice = lastPrice ?: candles.lastOrNull()?.close

        if (!isOnline) {
            return MarketStatus(
                type = MarketStatusType.OFFLINE_CACHED,
                titleFa = "قطع اتصال اینترنت",
                detailFa = if (effectivePrice != null) {
                    "در حال نمایش آخرین داده‌های واقعی ذخیره‌شده. با اتصال مجدد، اطلاعات به‌صورت خودکار بازیابی می‌شود."
                } else {
                    "اتصال اینترنت در دسترس نیست. لطفاً شبکه را بررسی کنید."
                },
                lastPrice = effectivePrice,
                lastUpdateMs = latestCandleTime,
                relatedMarketActive = false,
            )
        }

        if (candles.isEmpty()) {
            return MarketStatus(
                type = MarketStatusType.LOADING,
                titleFa = "در حال دریافت داده‌های زنده",
                detailFa = "در حال همگام‌سازی کندل‌های واقعی از Hyperliquid HIP-3...",
                lastPrice = effectivePrice,
                lastUpdateMs = latestCandleTime,
                relatedMarketActive = hyperliquidReachable,
            )
        }

        val lastCandle = candles.last()
        val ageMs = (nowMs - maxOf(lastCandle.closeTimeMs, lastUpdateMs ?: 0L)).coerceAtLeast(0L)
        val staleThresholdMs = maxOf(timeframe.intervalMs * 3L, 5 * 60_000L)
        val isStale = ageMs > staleThresholdMs
        val isWeekend = isGlobalGoldWeekendWindow(nowMs)

        // Check if recent candles show zero trade activity
        val recentTradesZero = candles.takeLast(3).all { it.tradeCount == 0 }

        return when {
            isWeekend && (isStale || recentTradesZero) -> MarketStatus(
                type = MarketStatusType.WEEKEND_QUIET,
                titleFa = "تعطیلات / آخر هفته بازار جهانی طلا",
                detailFa = "بازار مرجع طلا در تعطیلات آخر هفته است. آخرین قیمت واقعی ثبت‌شده در Hyperliquid بدون هیچ داده ساختگی نمایش داده می‌شود." +
                    if (hyperliquidReachable == true) " (زیرساخت Hyperliquid فعال است)" else "",
                lastPrice = effectivePrice,
                lastUpdateMs = latestCandleTime,
                relatedMarketActive = hyperliquidReachable,
            )

            isStale -> MarketStatus(
                type = MarketStatusType.HALTED_OR_STALE,
                titleFa = "توقف موقت یا بدون معامله جدید",
                detailFa = "کندل جدیدی در بازه اخیر ثبت نشده است. آخرین قیمت و زمان دقیق آخرین معامله واقعی نمایش داده می‌شود." +
                    if (hyperliquidReachable == true) " (سرویس Hyperliquid در دسترس است)" else "",
                lastPrice = effectivePrice,
                lastUpdateMs = latestCandleTime,
                relatedMarketActive = hyperliquidReachable,
            )

            else -> MarketStatus(
                type = MarketStatusType.LIVE,
                titleFa = if (isWeekend) "فعال (نقدینگی آخر هفته)" else "بازار زنده",
                detailFa = "داده‌های واقعی به‌صورت زنده از Hyperliquid HIP-3 دریافت می‌شود.",
                lastPrice = effectivePrice,
                lastUpdateMs = nowMs,
                relatedMarketActive = true,
            )
        }
    }

    /**
     * Global spot gold reference markets typically close Friday ~22:00 UTC until Sunday ~22:00 UTC.
     * Note: Hyperliquid HIP-3 perps can still quote during weekends, so this is informational only
     * and never overrides active live trades.
     */
    fun isGlobalGoldWeekendWindow(timestampMs: Long): Boolean {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        cal.timeInMillis = timestampMs
        val day = cal.get(Calendar.DAY_OF_WEEK)
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        return when (day) {
            Calendar.SATURDAY -> true
            Calendar.FRIDAY -> hour >= 22
            Calendar.SUNDAY -> hour < 22
            else -> false
        }
    }
}
