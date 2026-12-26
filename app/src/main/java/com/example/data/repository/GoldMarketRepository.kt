package com.example.data.repository

import android.content.Context
import com.example.data.local.CandleEntity
import com.example.data.local.GoldAiDatabase
import com.example.data.local.PreferencesStore
import com.example.data.model.Candle
import com.example.data.model.MarketInfo
import com.example.data.model.Timeframe
import com.example.data.model.WsConnectionState
import com.example.data.remote.AssetContextTick
import com.example.data.remote.ConnectivityMonitor
import com.example.data.remote.HyperliquidApiService
import com.example.data.remote.HyperliquidWebSocketClient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

class GoldMarketRepository(
    context: Context,
    val apiService: HyperliquidApiService = HyperliquidApiService(),
    val wsClient: HyperliquidWebSocketClient = HyperliquidWebSocketClient(),
    val database: GoldAiDatabase = GoldAiDatabase.getInstance(context),
    val preferencesStore: PreferencesStore = PreferencesStore(context),
    val connectivityMonitor: ConnectivityMonitor = ConnectivityMonitor(context),
) {
    val wsConnectionState: StateFlow<WsConnectionState> = wsClient.connectionState
    val wsCandleUpdates: SharedFlow<Pair<Timeframe, Candle>> = wsClient.candleUpdates
    val wsContextUpdates: SharedFlow<AssetContextTick> = wsClient.contextUpdates
    val isOnlineFlow: Flow<Boolean> = connectivityMonitor.isOnline

    fun isOnlineNow(): Boolean = connectivityMonitor.isCurrentlyOnline()

    suspend fun discoverAndCacheGoldMarket(): MarketInfo {
        val cached = preferencesStore.getCachedSymbol()
        val info = apiService.discoverGoldMarket(preferredSymbol = cached?.first)
        preferencesStore.saveVerifiedSymbol(info.symbol, info.dexName)
        preferencesStore.saveLastKnownPrice(info.markPrice, info.lastUpdatedMs)
        return info
    }

    suspend fun getCachedSymbol(): Pair<String, String>? = preferencesStore.getCachedSymbol()

    suspend fun getLastKnownPrice(): Pair<Double, Long>? = preferencesStore.getLastKnownPrice()

    suspend fun refreshMarketContext(dexName: String, symbol: String): MarketInfo {
        val info = apiService.fetchMarketContext(dexName, symbol)
        preferencesStore.saveLastKnownPrice(info.markPrice, info.lastUpdatedMs)
        return info
    }

    suspend fun fetchAndCacheCandles(symbol: String, timeframe: Timeframe): List<Candle> {
        val now = System.currentTimeMillis()
        // Fetch generous window (3x lookback) to cover weekends/holidays without gaps returning empty
        val start = now - (timeframe.intervalMs * timeframe.lookbackCandles * 3L)
        val fetched = apiService.fetchCandles(
            symbol = symbol,
            timeframe = timeframe,
            startTimeMs = start,
            endTimeMs = now,
        )
        if (fetched.isNotEmpty()) {
            val entities = fetched.map { CandleEntity.fromDomain(symbol, timeframe.apiValue, it) }
            database.candleDao().upsertCandles(entities)
            database.candleDao().trimCandles(symbol, timeframe.apiValue, keepLimit = 350)
            val last = fetched.last()
            preferencesStore.saveLastKnownPrice(last.close, last.closeTimeMs)
        }
        return fetched
    }

    suspend fun loadCachedCandles(symbol: String, timeframe: Timeframe): List<Candle> {
        return database.candleDao().getCandles(symbol, timeframe.apiValue).map { it.toDomain() }
    }

    suspend fun persistSingleCandle(symbol: String, timeframe: Timeframe, candle: Candle) {
        database.candleDao().upsertCandles(
            listOf(CandleEntity.fromDomain(symbol, timeframe.apiValue, candle))
        )
    }

    suspend fun checkHyperliquidInfrastructure(): Boolean = apiService.checkHyperliquidReachable()

    fun subscribeLive(symbol: String, timeframe: Timeframe) {
        wsClient.connectAndSubscribe(symbol, timeframe)
    }

    fun disconnectLive() {
        wsClient.disconnect()
    }

    fun reconnectLive() {
        wsClient.forceReconnect()
    }
}
