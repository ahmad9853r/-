package com.example.data.remote

import com.example.data.model.Candle
import com.example.data.model.MarketInfo
import com.example.data.model.Timeframe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

class HyperliquidApiException(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * Direct client for Hyperliquid's official public Info endpoint (https://api.hyperliquid.xyz/info).
 * Discovers the exact HIP-3 builder-deployed GOLD perpetual symbol dynamically via `perpDexs`
 * and `metaAndAssetCtxs`, without ever fabricating candles or mixing other assets into GOLD.
 */
class HyperliquidApiService(
    private val httpClient: OkHttpClient = defaultHttpClient(),
) {
    companion object {
        const val INFO_URL = "https://api.hyperliquid.xyz/info"
        const val WS_URL = "wss://api.hyperliquid.xyz/ws"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private const val PREFERRED_HIP3_DEX = "xyz"

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(12, TimeUnit.SECONDS)
            .pingInterval(25, TimeUnit.SECONDS)
            .build()
    }

    /**
     * Dynamically discovers the exact HIP-3 GOLD market on Hyperliquid.
     * Prioritizes `xyz` (trade.xyz) first, then checks all other DEXs returned by `perpDexs`.
     */
    suspend fun discoverGoldMarket(preferredSymbol: String? = null): MarketInfo =
        withContext(Dispatchers.IO) {
            val dexCandidates = mutableListOf<String>()

            // If we have a previously verified symbol like "xyz:GOLD", check its DEX first.
            preferredSymbol?.substringBefore(':', missingDelimiterValue = "")
                ?.takeIf { it.isNotBlank() }
                ?.let { dexCandidates.add(it) }

            if (PREFERRED_HIP3_DEX !in dexCandidates) {
                dexCandidates.add(PREFERRED_HIP3_DEX)
            }

            // Query official perpDexs list to discover all HIP-3 builder-deployed DEXs.
            runCatching { fetchPerpDexNames() }
                .getOrDefault(emptyList())
                .forEach { name ->
                    if (name.isNotBlank() && name !in dexCandidates) {
                        dexCandidates.add(name)
                    }
                }

            var lastError: Throwable? = null

            for (dex in dexCandidates) {
                try {
                    val info = findGoldInDex(dex)
                    if (info != null) {
                        return@withContext info
                    }
                } catch (e: Exception) {
                    lastError = e
                }
            }

            throw HyperliquidApiException(
                "نماد GOLD در بازار Hyperliquid HIP-3 یافت نشد. لطفاً اتصال اینترنت و وضعیت API را بررسی کنید.",
                lastError
            )
        }

    suspend fun fetchPerpDexNames(): List<String> = withContext(Dispatchers.IO) {
        val body = JSONObject().put("type", "perpDexs").toString()
        val response = postInfo(body)
        val array = JSONArray(response)
        val names = mutableListOf<String>()
        for (i in 0 until array.length()) {
            if (array.isNull(i)) continue
            val obj = array.optJSONObject(i) ?: continue
            val name = obj.optString("name", "").trim()
            if (name.isNotEmpty()) {
                names.add(name)
            }
        }
        names
    }

    suspend fun fetchMarketContext(dexName: String, exactSymbol: String): MarketInfo =
        withContext(Dispatchers.IO) {
            val info = findExactSymbolInDex(dexName, exactSymbol)
                ?: throw HyperliquidApiException("اطلاعات لحظه‌ای نماد $exactSymbol در پاسخ API موجود نبود.")
            info
        }

    /**
     * Fetches authentic historical OHLCV candles from Hyperliquid `candleSnapshot`.
     * Never returns synthetic or interpolated candles.
     */
    suspend fun fetchCandles(
        symbol: String,
        timeframe: Timeframe,
        startTimeMs: Long,
        endTimeMs: Long = System.currentTimeMillis(),
    ): List<Candle> = withContext(Dispatchers.IO) {
        val req = JSONObject()
            .put("coin", symbol)
            .put("interval", timeframe.apiValue)
            .put("startTime", startTimeMs)
            .put("endTime", endTimeMs)

        val payload = JSONObject()
            .put("type", "candleSnapshot")
            .put("req", req)
            .toString()

        val raw = postInfo(payload)
        parseCandleArray(raw)
    }

    /**
     * Lightweight read-only check against Hyperliquid's native perp meta endpoint
     * to determine whether Hyperliquid infrastructure itself is reachable and active
     * during GOLD weekend/holiday pauses. Never mixes external prices with GOLD.
     */
    suspend fun checkHyperliquidReachable(): Boolean = withContext(Dispatchers.IO) {
        try {
            val payload = JSONObject().put("type", "allMids").toString()
            val raw = postInfo(payload)
            raw.trim().startsWith("{") && raw.length > 5
        } catch (_: Exception) {
            false
        }
    }

    private fun findGoldInDex(dex: String): MarketInfo? {
        val payload = JSONObject()
            .put("type", "metaAndAssetCtxs")
            .put("dex", dex)
            .toString()
        val raw = postInfo(payload)
        return parseMetaAndAssetCtxsForGold(raw, dex)
    }

    private fun findExactSymbolInDex(dex: String, exactSymbol: String): MarketInfo? {
        val payload = JSONObject()
            .put("type", "metaAndAssetCtxs")
            .put("dex", dex)
            .toString()
        val raw = postInfo(payload)
        return parseMetaAndAssetCtxs(raw, dex) { name ->
            name.equals(exactSymbol, ignoreCase = true)
        }
    }

    private fun postInfo(jsonBody: String): String {
        val request = Request.Builder()
            .url(INFO_URL)
            .post(jsonBody.toRequestBody(JSON_MEDIA_TYPE))
            .header("Accept", "application/json")
            .build()

        httpClient.newCall(request).execute().use { response ->
            val bodyString = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw HyperliquidApiException(
                    "خطای سرور Hyperliquid (HTTP ${response.code})"
                )
            }
            if (bodyString.isBlank()) {
                throw HyperliquidApiException("پاسخ خالی از سرور Hyperliquid دریافت شد.")
            }
            return bodyString
        }
    }

    internal fun parseMetaAndAssetCtxsForGold(raw: String, dex: String): MarketInfo? {
        // Priority 1: exact "<dex>:GOLD" or "GOLD"
        parseMetaAndAssetCtxs(raw, dex) { name ->
            val clean = name.substringAfter(':', missingDelimiterValue = name)
            clean.equals("GOLD", ignoreCase = true)
        }?.let { return it }

        return null
    }

    internal fun parseMetaAndAssetCtxs(
        raw: String,
        dex: String,
        matcher: (String) -> Boolean,
    ): MarketInfo? {
        val root = JSONArray(raw)
        if (root.length() < 2) return null

        val meta = root.optJSONObject(0) ?: return null
        val universe = meta.optJSONArray("universe") ?: return null
        val assetCtxs = root.optJSONArray(1) ?: return null
        val now = System.currentTimeMillis()

        for (i in 0 until universe.length()) {
            val asset = universe.optJSONObject(i) ?: continue
            val name = asset.optString("name", "").trim()
            if (!matcher(name)) continue
            val ctx = assetCtxs.optJSONObject(i) ?: continue
            val markPx = ctx.optString("markPx", "").toDoubleOrNull()
                ?: ctx.optString("midPx", "").toDoubleOrNull()
                ?: continue

            val canonicalSymbol = if (':' in name) name else "$dex:$name"
            return MarketInfo(
                symbol = canonicalSymbol,
                dexName = dex,
                displayName = "GOLD",
                szDecimals = asset.optInt("szDecimals", 2),
                maxLeverage = asset.optInt("maxLeverage", 20),
                markPrice = markPx,
                midPrice = ctx.optString("midPx", "").toDoubleOrNull(),
                oraclePrice = ctx.optString("oraclePx", "").toDoubleOrNull(),
                prevDayPrice = ctx.optString("prevDayPx", "").toDoubleOrNull(),
                dayNotionalVolume = ctx.optString("dayNtlVlm", "").toDoubleOrNull(),
                openInterest = ctx.optString("openInterest", "").toDoubleOrNull(),
                fundingRate = ctx.optString("funding", "").toDoubleOrNull(),
                lastUpdatedMs = now,
            )
        }
        return null
    }

    internal fun parseCandleArray(raw: String): List<Candle> {
        val array = JSONArray(raw)
        val result = ArrayList<Candle>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val candle = parseSingleCandleJson(obj) ?: continue
            result.add(candle)
        }
        return result.sortedBy { it.openTimeMs }
    }
}

fun parseSingleCandleJson(obj: JSONObject): Candle? {
    val openTime = obj.optLong("t", -1L)
    val closeTime = obj.optLong("T", -1L)
    val open = obj.optString("o", "").toDoubleOrNull()
    val high = obj.optString("h", "").toDoubleOrNull()
    val low = obj.optString("l", "").toDoubleOrNull()
    val close = obj.optString("c", "").toDoubleOrNull()
    val volume = obj.optString("v", "").toDoubleOrNull() ?: 0.0
    val trades = obj.optInt("n", 0)
    if (openTime <= 0L || open == null || high == null || low == null || close == null) {
        return null
    }
    return Candle(
        openTimeMs = openTime,
        closeTimeMs = if (closeTime > 0L) closeTime else openTime,
        open = open,
        high = high,
        low = low,
        close = close,
        volume = volume,
        tradeCount = trades,
    )
}
