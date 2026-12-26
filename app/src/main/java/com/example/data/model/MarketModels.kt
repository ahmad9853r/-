package com.example.data.model

enum class Timeframe(
    val apiValue: String,
    val labelFa: String,
    val intervalMs: Long,
    val lookbackCandles: Int,
) {
    M1("1m", "۱ دقیقه", 60_000L, 180),
    M3("3m", "۳ دقیقه", 180_000L, 180),
    M15("15m", "۱۵ دقیقه", 900_000L, 180);

    companion object {
        fun fromApi(value: String): Timeframe =
            entries.firstOrNull { it.apiValue == value } ?: M15
    }
}

data class Candle(
    val openTimeMs: Long,
    val closeTimeMs: Long,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val volume: Double,
    val tradeCount: Int,
) {
    val isBullish: Boolean get() = close >= open
}

data class MarketInfo(
    val symbol: String,
    val dexName: String,
    val displayName: String,
    val szDecimals: Int,
    val maxLeverage: Int,
    val markPrice: Double,
    val midPrice: Double?,
    val oraclePrice: Double?,
    val prevDayPrice: Double?,
    val dayNotionalVolume: Double?,
    val openInterest: Double?,
    val fundingRate: Double?,
    val lastUpdatedMs: Long,
) {
    val change24hPercent: Double?
        get() {
            val prev = prevDayPrice ?: return null
            if (prev <= 0.0) return null
            return ((markPrice - prev) / prev) * 100.0
        }

    val change24hAbsolute: Double?
        get() {
            val prev = prevDayPrice ?: return null
            if (prev <= 0.0) return null
            return markPrice - prev
        }
}

enum class MarketStatusType {
    LOADING,
    LIVE,
    WEEKEND_QUIET,
    HALTED_OR_STALE,
    OFFLINE_CACHED,
    ERROR,
}

data class MarketStatus(
    val type: MarketStatusType,
    val titleFa: String,
    val detailFa: String,
    val lastPrice: Double? = null,
    val lastUpdateMs: Long? = null,
    val relatedMarketActive: Boolean? = null,
)

enum class WsConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    RECONNECTING,
}
