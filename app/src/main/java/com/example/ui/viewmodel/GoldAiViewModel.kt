package com.example.ui.viewmodel

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.Candle
import com.example.data.model.MarketInfo
import com.example.data.model.MarketStatus
import com.example.data.model.MarketStatusType
import com.example.data.model.Timeframe
import com.example.data.model.WsConnectionState
import com.example.data.repository.GoldMarketRepository
import com.example.domain.MarketStatusEvaluator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private const val TAG = "GoldAiViewModel"

data class GoldAiUiState(
    val selectedTimeframe: Timeframe = Timeframe.M15,
    val marketInfo: MarketInfo? = null,
    val verifiedSymbol: String? = null,
    val candles: List<Candle> = emptyList(),
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val isOnline: Boolean = true,
    val wsState: WsConnectionState = WsConnectionState.DISCONNECTED,
    val marketStatus: MarketStatus = MarketStatus(
        type = MarketStatusType.LOADING,
        titleFa = "در حال شناسایی نماد GOLD",
        detailFa = "در حال اتصال به API رسمی Hyperliquid HIP-3...",
    ),
    val errorMessageFa: String? = null,
    val lastSyncMs: Long? = null,
    val hyperliquidReachable: Boolean? = null,
) {
    val sessionHigh: Double?
        get() = candles.takeLast(96).maxOfOrNull { it.high }

    val sessionLow: Double?
        get() = candles.takeLast(96).minOfOrNull { it.low }

    val sessionVolume: Double?
        get() = if (candles.isEmpty()) null else candles.takeLast(96).sumOf { it.volume }

    val currentDisplayPrice: Double?
        get() = marketInfo?.markPrice ?: candles.lastOrNull()?.close ?: marketStatus.lastPrice
}

class GoldAiViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = GoldMarketRepository(application)

    private val _uiState = MutableStateFlow(GoldAiUiState())
    val uiState: StateFlow<GoldAiUiState> = _uiState.asStateFlow()

    private var refreshJob: Job? = null
    private var periodicContextJob: Job? = null
    private var isInForeground = false
    private var wasOffline = false

    init {
        observeConnectivity()
        observeWebSocket()
        bootstrap()
    }

    private fun bootstrap() {
        viewModelScope.launch {
            val savedTf = repository.preferencesStore.getSelectedTimeframe()
            val cachedSymbol = repository.getCachedSymbol()
            val lastKnown = repository.getLastKnownPrice()

            _uiState.update { state ->
                state.copy(
                    selectedTimeframe = savedTf,
                    verifiedSymbol = cachedSymbol?.first,
                    marketStatus = state.marketStatus.copy(
                        lastPrice = lastKnown?.first,
                        lastUpdateMs = lastKnown?.second,
                    ),
                )
            }

            if (cachedSymbol != null) {
                val cachedCandles = repository.loadCachedCandles(cachedSymbol.first, savedTf)
                if (cachedCandles.isNotEmpty()) {
                    applyCandles(
                        candles = cachedCandles,
                        timeframe = savedTf,
                        markPrice = lastKnown?.first ?: cachedCandles.last().close,
                        lastUpdateMs = cachedCandles.last().closeTimeMs,
                    )
                }
            }

            loadFullMarketData(timeframe = savedTf, showFullLoader = _uiState.value.candles.isEmpty())
        }
    }

    private fun observeConnectivity() {
        viewModelScope.launch {
            repository.isOnlineFlow.collect { online ->
                _uiState.update { it.copy(isOnline = online) }
                if (!online) {
                    wasOffline = true
                    updateMarketStatus()
                } else if (wasOffline) {
                    wasOffline = false
                    refreshAll()
                    val sym = _uiState.value.verifiedSymbol
                    if (isInForeground && sym != null) {
                        repository.subscribeLive(sym, _uiState.value.selectedTimeframe)
                        repository.reconnectLive()
                    }
                }
            }
        }
    }

    private fun observeWebSocket() {
        viewModelScope.launch {
            repository.wsConnectionState.collect { ws ->
                _uiState.update { it.copy(wsState = ws) }
            }
        }

        viewModelScope.launch {
            repository.wsCandleUpdates.collect { (tf, liveCandle) ->
                val state = _uiState.value
                if (tf != state.selectedTimeframe) return@collect
                val symbol = state.verifiedSymbol ?: return@collect

                val merged = mergeLiveCandle(state.candles, liveCandle)
                val updatedMarket = state.marketInfo?.copy(
                    markPrice = liveCandle.close,
                    lastUpdatedMs = System.currentTimeMillis(),
                )
                val status = MarketStatusEvaluator.evaluate(
                    isOnline = state.isOnline,
                    candles = merged,
                    timeframe = tf,
                    lastPrice = updatedMarket?.markPrice ?: liveCandle.close,
                    lastUpdateMs = System.currentTimeMillis(),
                    hyperliquidReachable = true,
                )

                _uiState.update { current ->
                    current.copy(
                        candles = merged,
                        marketInfo = updatedMarket ?: current.marketInfo,
                        marketStatus = status,
                        lastSyncMs = System.currentTimeMillis(),
                        errorMessageFa = null,
                    )
                }

                launch {
                    runCatching { repository.persistSingleCandle(symbol, tf, liveCandle) }
                }
            }
        }

        viewModelScope.launch {
            repository.wsContextUpdates.collect { tick ->
                val current = _uiState.value
                val base = current.marketInfo ?: return@collect
                val updated = base.copy(
                    markPrice = tick.markPrice,
                    midPrice = tick.midPrice ?: base.midPrice,
                    oraclePrice = tick.oraclePrice ?: base.oraclePrice,
                    prevDayPrice = tick.prevDayPrice ?: base.prevDayPrice,
                    dayNotionalVolume = tick.dayNotionalVolume ?: base.dayNotionalVolume,
                    openInterest = tick.openInterest ?: base.openInterest,
                    fundingRate = tick.fundingRate ?: base.fundingRate,
                    lastUpdatedMs = tick.receivedAtMs,
                )
                _uiState.update { state ->
                    state.copy(
                        marketInfo = updated,
                        lastSyncMs = tick.receivedAtMs,
                    )
                }
            }
        }
    }

    fun onStart() {
        isInForeground = true
        val symbol = _uiState.value.verifiedSymbol
        if (symbol != null && _uiState.value.isOnline) {
            repository.subscribeLive(symbol, _uiState.value.selectedTimeframe)
        }
        startPeriodicContextRefresh()
    }

    fun onStop() {
        isInForeground = false
        periodicContextJob?.cancel()
        periodicContextJob = null
        repository.disconnectLive()
    }

    private fun startPeriodicContextRefresh() {
        periodicContextJob?.cancel()
        periodicContextJob = viewModelScope.launch {
            while (isActive) {
                delay(45_000L)
                val info = _uiState.value.marketInfo ?: continue
                if (!_uiState.value.isOnline) continue
                runCatching {
                    val refreshed = repository.refreshMarketContext(info.dexName, info.symbol)
                    _uiState.update { it.copy(marketInfo = refreshed) }
                }
                updateMarketStatus()
            }
        }
    }

    fun selectTimeframe(timeframe: Timeframe) {
        if (_uiState.value.selectedTimeframe == timeframe && _uiState.value.candles.isNotEmpty()) return
        viewModelScope.launch {
            repository.preferencesStore.setSelectedTimeframe(timeframe)
            val symbol = _uiState.value.verifiedSymbol
            _uiState.update { it.copy(selectedTimeframe = timeframe, errorMessageFa = null) }

            if (symbol != null) {
                val cached = repository.loadCachedCandles(symbol, timeframe)
                if (cached.isNotEmpty()) {
                    applyCandles(
                        candles = cached,
                        timeframe = timeframe,
                        markPrice = _uiState.value.marketInfo?.markPrice ?: cached.last().close,
                        lastUpdateMs = cached.last().closeTimeMs,
                    )
                } else {
                    _uiState.update {
                        it.copy(
                            candles = emptyList(),
                            isLoading = true,
                        )
                    }
                }
            }
            loadFullMarketData(timeframe = timeframe, showFullLoader = _uiState.value.candles.isEmpty())
        }
    }

    fun refreshAll() {
        loadFullMarketData(
            timeframe = _uiState.value.selectedTimeframe,
            showFullLoader = _uiState.value.candles.isEmpty(),
        )
    }

    private fun loadFullMarketData(timeframe: Timeframe, showFullLoader: Boolean) {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            val online = repository.isOnlineNow()
            _uiState.update {
                it.copy(
                    isOnline = online,
                    isLoading = showFullLoader && it.candles.isEmpty(),
                    isRefreshing = true,
                    errorMessageFa = null,
                )
            }

            if (!online) {
                val cachedPair = repository.getCachedSymbol()
                if (cachedPair != null) {
                    val cachedCandles = repository.loadCachedCandles(cachedPair.first, timeframe)
                    val lastKnown = repository.getLastKnownPrice()
                    applyCandles(
                        candles = cachedCandles,
                        timeframe = timeframe,
                        markPrice = lastKnown?.first ?: cachedCandles.lastOrNull()?.close,
                        lastUpdateMs = cachedCandles.lastOrNull()?.closeTimeMs ?: lastKnown?.second,
                    )
                }
                _uiState.update { it.copy(isLoading = false, isRefreshing = false) }
                updateMarketStatus()
                return@launch
            }

            try {
                val marketInfo = repository.discoverAndCacheGoldMarket()
                _uiState.update {
                    it.copy(
                        marketInfo = marketInfo,
                        verifiedSymbol = marketInfo.symbol,
                    )
                }

                val candles = repository.fetchAndCacheCandles(marketInfo.symbol, timeframe)
                val reachable = if (candles.isEmpty() || isCandleStale(candles, timeframe)) {
                    repository.checkHyperliquidInfrastructure()
                } else {
                    true
                }

                val status = MarketStatusEvaluator.evaluate(
                    isOnline = true,
                    candles = candles,
                    timeframe = timeframe,
                    lastPrice = marketInfo.markPrice,
                    lastUpdateMs = candles.lastOrNull()?.closeTimeMs ?: marketInfo.lastUpdatedMs,
                    hyperliquidReachable = reachable,
                )

                _uiState.update { state ->
                    state.copy(
                        candles = candles,
                        marketStatus = status,
                        hyperliquidReachable = reachable,
                        isLoading = false,
                        isRefreshing = false,
                        lastSyncMs = System.currentTimeMillis(),
                        errorMessageFa = if (candles.isEmpty()) {
                            "کندل جدیدی برای نماد ${marketInfo.symbol} از API دریافت نشد."
                        } else {
                            null
                        },
                    )
                }

                if (isInForeground) {
                    repository.subscribeLive(marketInfo.symbol, timeframe)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load market data", e)
                val reachable = runCatching { repository.checkHyperliquidInfrastructure() }.getOrDefault(false)
                val cachedPair = repository.getCachedSymbol()
                if (cachedPair != null && _uiState.value.candles.isEmpty()) {
                    val cachedCandles = repository.loadCachedCandles(cachedPair.first, timeframe)
                    if (cachedCandles.isNotEmpty()) {
                        applyCandles(
                            candles = cachedCandles,
                            timeframe = timeframe,
                            markPrice = cachedCandles.last().close,
                            lastUpdateMs = cachedCandles.last().closeTimeMs,
                        )
                    }
                }
                _uiState.update { state ->
                    state.copy(
                        isLoading = false,
                        isRefreshing = false,
                        hyperliquidReachable = reachable,
                        errorMessageFa = e.message ?: "خطا در دریافت اطلاعات زنده از Hyperliquid.",
                    )
                }
                updateMarketStatus()
            }
        }
    }

    private fun applyCandles(
        candles: List<Candle>,
        timeframe: Timeframe,
        markPrice: Double?,
        lastUpdateMs: Long?,
    ) {
        val status = MarketStatusEvaluator.evaluate(
            isOnline = _uiState.value.isOnline,
            candles = candles,
            timeframe = timeframe,
            lastPrice = markPrice,
            lastUpdateMs = lastUpdateMs,
            hyperliquidReachable = _uiState.value.hyperliquidReachable,
        )
        _uiState.update { state ->
            state.copy(
                candles = candles,
                marketStatus = status,
            )
        }
    }

    private fun updateMarketStatus() {
        val state = _uiState.value
        val status = MarketStatusEvaluator.evaluate(
            isOnline = state.isOnline,
            candles = state.candles,
            timeframe = state.selectedTimeframe,
            lastPrice = state.marketInfo?.markPrice ?: state.marketStatus.lastPrice,
            lastUpdateMs = state.candles.lastOrNull()?.closeTimeMs ?: state.marketStatus.lastUpdateMs,
            hyperliquidReachable = state.hyperliquidReachable,
        )
        _uiState.update { it.copy(marketStatus = status) }
    }

    private fun isCandleStale(candles: List<Candle>, timeframe: Timeframe): Boolean {
        val last = candles.lastOrNull() ?: return true
        val age = System.currentTimeMillis() - last.closeTimeMs
        return age > maxOf(timeframe.intervalMs * 3L, 5 * 60_000L)
    }

    override fun onCleared() {
        super.onCleared()
        repository.disconnectLive()
    }
}

internal fun mergeLiveCandle(existing: List<Candle>, incoming: Candle): List<Candle> {
    if (existing.isEmpty()) return listOf(incoming)
    val mutable = existing.toMutableList()
    val idx = mutable.indexOfLast { it.openTimeMs == incoming.openTimeMs }
    if (idx >= 0) {
        mutable[idx] = incoming
    } else if (incoming.openTimeMs > mutable.last().openTimeMs) {
        mutable.add(incoming)
        if (mutable.size > 350) {
            mutable.removeAt(0)
        }
    } else {
        val insertIdx = mutable.indexOfFirst { it.openTimeMs > incoming.openTimeMs }
        if (insertIdx >= 0) mutable.add(insertIdx, incoming)
    }
    return mutable
}
