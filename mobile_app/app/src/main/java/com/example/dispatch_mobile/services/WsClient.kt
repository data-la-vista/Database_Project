package com.example.dispatch_mobile.services

import com.example.dispatch_mobile.config.AppConfig
import com.example.dispatch_mobile.models.WsEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

enum class WsConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    RECONNECTING,
}

/**
 * Shared WebSocket client built against the backend server contract:
 *   `ws://<IP>:<PORT>/ws?token=<JWT>`
 *
 * Features:
 * - Auto-reconnect timer ([AppConfig.WS_RECONNECT_DELAY_MS]) on close/error
 * - Broadcast [onEvent] flow of parsed [WsEvent] objects
 * - Convenience [eventsOfType] filter for screens (Citizen Tracker & Operator)
 * - [connectionState] StateFlow so UI can show LIVE (sage) vs polling fallback (ochre)
 */
class WsClient(
    private val baseUrl: String = AppConfig.wsUrl,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client = OkHttpClient.Builder()
        .connectTimeout(AppConfig.CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS) // Keep WS open indefinitely.
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private val _eventFlow = MutableSharedFlow<WsEvent>(extraBufferCapacity = 64)
    val onEvent: SharedFlow<WsEvent> = _eventFlow.asSharedFlow()

    private val _connectionState = MutableStateFlow(WsConnectionState.DISCONNECTED)
    val connectionState: StateFlow<WsConnectionState> = _connectionState.asStateFlow()

    @Volatile
    private var activeSocket: WebSocket? = null

    @Volatile
    private var activeToken: String? = null

    @Volatile
    private var manualDisconnect: Boolean = false

    private var reconnectJob: Job? = null

    /** Filter events by type (e.g. `WsEvent.INCIDENT_ASSIGNED`). */
    fun eventsOfType(type: String): Flow<WsEvent> {
        val normalized = type.trim().lowercase()
        return onEvent.filter { it.type == normalized }
    }

    /** Opens (or refreshes) the authenticated WebSocket connection. */
    fun connect(token: String) {
        if (AppConfig.useMockWs || token.isEmpty()) {
            _connectionState.value = WsConnectionState.DISCONNECTED
            return
        }

        val currentState = _connectionState.value
        if (activeToken == token &&
            (currentState == WsConnectionState.CONNECTED ||
                currentState == WsConnectionState.CONNECTING)
        ) {
            return
        }

        manualDisconnect = false
        activeToken = token
        reconnectJob?.cancel()
        reconnectJob = null
        closeSocket()
        openSocket(token = token, isReconnect = false)
    }

    private fun openSocket(token: String, isReconnect: Boolean) {
        if (manualDisconnect || token != activeToken) return

        _connectionState.value = if (isReconnect) {
            WsConnectionState.RECONNECTING
        } else {
            WsConnectionState.CONNECTING
        }

        val separator = if (baseUrl.contains('?')) '&' else '?'
        val encodedToken = URLEncoder.encode(token, "UTF-8")
        val request = Request.Builder()
            .url("$baseUrl${separator}token=$encodedToken")
            .build()

        lateinit var socket: WebSocket
        socket = client.newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    if (manualDisconnect || token != activeToken || activeSocket !== webSocket) {
                        webSocket.close(1000, "Superseded")
                        return
                    }
                    _connectionState.value = WsConnectionState.CONNECTED
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    if (activeSocket !== webSocket) return
                    WsEvent.tryParse(text)?.let { event ->
                        _eventFlow.tryEmit(event)
                    }
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    if (activeSocket !== webSocket) return
                    scheduleReconnect(token)
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    if (activeSocket !== webSocket) return
                    scheduleReconnect(token)
                }
            },
        )
        activeSocket = socket
    }

    private fun scheduleReconnect(token: String) {
        if (manualDisconnect || token != activeToken) return
        activeSocket = null
        _connectionState.value = WsConnectionState.RECONNECTING
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            delay(AppConfig.WS_RECONNECT_DELAY_MS)
            openSocket(token = token, isReconnect = true)
        }
    }

    private fun closeSocket() {
        val old = activeSocket
        activeSocket = null
        try {
            old?.close(1000, "Client closing")
        } catch (_: Exception) {
            // Ignore close errors from already-dropped connections.
        }
    }

    fun disconnect() {
        manualDisconnect = true
        activeToken = null
        reconnectJob?.cancel()
        reconnectJob = null
        closeSocket()
        _connectionState.value = WsConnectionState.DISCONNECTED
    }

    fun dispose() {
        disconnect()
        scope.cancel()
        client.dispatcher.executorService.shutdown()
    }
}
