package com.example.data.remote

import android.util.Log
import com.example.data.model.Candle
import com.example.data.model.Timeframe
import com.example.data.model.WsConnectionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import kotlin.math.min

private const val TAG = "HyperliquidWS"

data class AssetContextTick(
    val symbol: String,
    val markPrice: Double,
    val midPrice: Double?,
    val oraclePrice: Double?,
    val prevDayPrice: Double?,
    val dayNotionalVolume: Double?,
    val openInterest: Double?,
    val fundingRate: Double?,
    val receivedAtMs: Long,
)

/**
 * Battery-conscious WebSocket client for Hyperliquid live `candle` and `activeAssetCtx` streams.
 * Automatically reconnects with exponential backoff and supports clean pause/resume on lifecycle.
 */
class HyperliquidWebSocketClient(
    private val httpClient: OkHttpClient = HyperliquidApiService.defaultHttpClient(),
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var webSocket: WebSocket? = null
    private var heartbeatJob: Job? = null
    private var reconnectJob: Job? = null

    private var currentSymbol: String? = null
    private var currentTimeframe: Timeframe? = null
    private var shouldStayConnected = false
    private var reconnectAttempt = 0

    private val _connectionState = MutableStateFlow(WsConnectionState.DISCONNECTED)
    val connectionState: StateFlow<WsConnectionState> = _connectionState.asStateFlow()

    private val _candleUpdates = MutableSharedFlow<Pair<Timeframe, Candle>>(extraBufferCapacity = 32)
    val candleUpdates: SharedFlow<Pair<Timeframe, Candle>> = _candleUpdates.asSharedFlow()

    private val _contextUpdates = MutableSharedFlow<AssetContextTick>(extraBufferCapacity = 16)
    val contextUpdates: SharedFlow<AssetContextTick> = _contextUpdates.asSharedFlow()

    @Synchronized
    fun connectAndSubscribe(symbol: String, timeframe: Timeframe) {
        val prevSymbol = currentSymbol
        val prevTimeframe = currentTimeframe
        currentSymbol = symbol
        currentTimeframe = timeframe
        shouldStayConnected = true

        val socket = webSocket
        if (socket != null && _connectionState.value == WsConnectionState.CONNECTED) {
            if (prevSymbol != symbol || prevTimeframe != timeframe) {
                if (prevSymbol != null && prevTimeframe != null) {
                    sendUnsubscribeCandle(socket, prevSymbol, prevTimeframe)
                }
                if (prevSymbol != null && prevSymbol != symbol) {
                    sendUnsubscribeAssetCtx(socket, prevSymbol)
                }
                sendSubscribeCandle(socket, symbol, timeframe)
                if (prevSymbol != symbol) {
                    sendSubscribeAssetCtx(socket, symbol)
                }
            }
            return
        }

        if (socket == null && _connectionState.value != WsConnectionState.CONNECTING) {
            openSocket()
        }
    }

    @Synchronized
    fun disconnect() {
        shouldStayConnected = false
        reconnectAttempt = 0
        reconnectJob?.cancel()
        reconnectJob = null
        heartbeatJob?.cancel()
        heartbeatJob = null
        webSocket?.close(1000, "Lifecycle pause")
        webSocket = null
        _connectionState.value = WsConnectionState.DISCONNECTED
    }

    @Synchronized
    fun forceReconnect() {
        if (!shouldStayConnected) return
        val symbol = currentSymbol ?: return
        val tf = currentTimeframe ?: return
        reconnectJob?.cancel()
        heartbeatJob?.cancel()
        webSocket?.cancel()
        webSocket = null
        reconnectAttempt = 0
        connectAndSubscribe(symbol, tf)
    }

    private fun openSocket() {
        _connectionState.value = if (reconnectAttempt > 0) {
            WsConnectionState.RECONNECTING
        } else {
            WsConnectionState.CONNECTING
        }

        val request = Request.Builder()
            .url(HyperliquidApiService.WS_URL)
            .build()

        webSocket = httpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (webSocket !== this@HyperliquidWebSocketClient.webSocket) return
                reconnectAttempt = 0
                _connectionState.value = WsConnectionState.CONNECTED
                val symbol = currentSymbol
                val tf = currentTimeframe
                if (symbol != null && tf != null) {
                    sendSubscribeCandle(webSocket, symbol, tf)
                    sendSubscribeAssetCtx(webSocket, symbol)
                }
                startHeartbeat(webSocket)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handleIncomingMessage(text)
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                handleSocketClosed(webSocket)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                Log.w(TAG, "WebSocket failure: ${t.message}")
                handleSocketClosed(webSocket)
            }
        })
    }

    @Synchronized
    private fun handleSocketClosed(socket: WebSocket) {
        if (socket !== webSocket) return
        webSocket = null
        heartbeatJob?.cancel()
        heartbeatJob = null
        if (!shouldStayConnected) {
            _connectionState.value = WsConnectionState.DISCONNECTED
            return
        }
        _connectionState.value = WsConnectionState.RECONNECTING
        scheduleReconnect()
    }

    private fun scheduleReconnect() {
        reconnectJob?.cancel()
        val delayMs = min(30_000L, 2_000L * (1L shl min(reconnectAttempt, 4)))
        reconnectAttempt++
        reconnectJob = scope.launch {
            delay(delayMs)
            synchronized(this@HyperliquidWebSocketClient) {
                if (shouldStayConnected && webSocket == null) {
                    openSocket()
                }
            }
        }
    }

    private fun startHeartbeat(socket: WebSocket) {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            while (isActive) {
                delay(25_000L)
                val ping = JSONObject().put("method", "ping").toString()
                if (!socket.send(ping)) break
            }
        }
    }

    private fun sendSubscribeCandle(socket: WebSocket, symbol: String, timeframe: Timeframe) {
        val sub = JSONObject()
            .put("type", "candle")
            .put("coin", symbol)
            .put("interval", timeframe.apiValue)
        val msg = JSONObject()
            .put("method", "subscribe")
            .put("subscription", sub)
        socket.send(msg.toString())
    }

    private fun sendUnsubscribeCandle(socket: WebSocket, symbol: String, timeframe: Timeframe) {
        val sub = JSONObject()
            .put("type", "candle")
            .put("coin", symbol)
            .put("interval", timeframe.apiValue)
        val msg = JSONObject()
            .put("method", "unsubscribe")
            .put("subscription", sub)
        socket.send(msg.toString())
    }

    private fun sendSubscribeAssetCtx(socket: WebSocket, symbol: String) {
        val sub = JSONObject()
            .put("type", "activeAssetCtx")
            .put("coin", symbol)
        val msg = JSONObject()
            .put("method", "subscribe")
            .put("subscription", sub)
        socket.send(msg.toString())
    }

    private fun sendUnsubscribeAssetCtx(socket: WebSocket, symbol: String) {
        val sub = JSONObject()
            .put("type", "activeAssetCtx")
            .put("coin", symbol)
        val msg = JSONObject()
            .put("method", "unsubscribe")
            .put("subscription", sub)
        socket.send(msg.toString())
    }

    internal fun handleIncomingMessage(text: String) {
        try {
            val root = JSONObject(text)
            val channel = root.optString("channel", "")
            when (channel) {
                "candle" -> {
                    val data = root.optJSONObject("data") ?: return
                    val intervalStr = data.optString("i", "")
                    val coin = data.optString("s", "")
                    if (currentSymbol != null && coin.isNotEmpty() && !coin.equals(currentSymbol, ignoreCase = true)) {
                        return
                    }
                    val candle = parseSingleCandleJson(data) ?: return
                    val tf = Timeframe.fromApi(intervalStr)
                    _candleUpdates.tryEmit(tf to candle)
                }

                "activeAssetCtx" -> {
                    val data = root.optJSONObject("data") ?: return
                    val coin = data.optString("coin", "")
                    if (currentSymbol != null && coin.isNotEmpty() && !coin.equals(currentSymbol, ignoreCase = true)) {
                        return
                    }
                    val ctx = data.optJSONObject("ctx") ?: return
                    val markPx = ctx.optString("markPx", "").toDoubleOrNull() ?: return
                    _contextUpdates.tryEmit(
                        AssetContextTick(
                            symbol = coin.ifBlank { currentSymbol.orEmpty() },
                            markPrice = markPx,
                            midPrice = ctx.optString("midPx", "").toDoubleOrNull(),
                            oraclePrice = ctx.optString("oraclePx", "").toDoubleOrNull(),
                            prevDayPrice = ctx.optString("prevDayPx", "").toDoubleOrNull(),
                            dayNotionalVolume = ctx.optString("dayNtlVlm", "").toDoubleOrNull(),
                            openInterest = ctx.optString("openInterest", "").toDoubleOrNull(),
                            fundingRate = ctx.optString("funding", "").toDoubleOrNull(),
                            receivedAtMs = System.currentTimeMillis(),
                        )
                    )
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Ignoring malformed WS message: ${e.message}")
        }
    }
}
