package com.liuguang.player.player.watchparty

import android.os.SystemClock
import android.util.Log
import com.liuguang.player.BuildConfig
import com.liuguang.player.data.EmbyApiClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit

enum class WatchRoomConnectionState {
    IDLE,
    CONNECTING,
    CONNECTED,
    RECONNECTING,
    CLOSED,
}

data class ChatDisplayMessage(
    val id: Long,
    val fromUserId: String,
    val fromName: String,
    val avatarUrl: String? = null,
    val text: String,
    val receivedAtMs: Long,
)

data class WatchRoomSnapshot(
    val connectionState: WatchRoomConnectionState = WatchRoomConnectionState.IDLE,
    val roomCode: String? = null,
    val you: RoomMember? = null,
    val hostUserId: String? = null,
    val members: List<RoomMember> = emptyList(),
    val latestState: RoomPlaybackState? = null,
    val latestStateReceivedAtMs: Long = 0L,
    val latestStateSeq: Long = 0L,
) {
    val isHost: Boolean
        get() = !hostUserId.isNullOrBlank() && you?.userId == hostUserId

    val onlineCount: Int
        get() = members.size.coerceAtLeast(if (roomCode != null) 1 else 0)
}

sealed interface WatchRoomUiEvent {
    data class ChatReceived(val message: ChatDisplayMessage) : WatchRoomUiEvent
    data object HostBecameSelf : WatchRoomUiEvent
    data class HostChanged(val newHostName: String) : WatchRoomUiEvent
    data object Replaced : WatchRoomUiEvent
    data class RoomClosed(val reason: String) : WatchRoomUiEvent
    data class AccessDenied(
        val code: String,
        val message: String,
        val upgradeRequired: Boolean,
    ) : WatchRoomUiEvent
    data class ServerError(val code: String, val message: String) : WatchRoomUiEvent
}

/**
 * WebSocket client for wss://jf.dqx99999.shop/lgroom/ws.
 * Handles exponential backoff reconnect (1/2/4/8s), auto-rejoin, and 15s keepalive ping.
 * Stops reconnecting on 401/403/426 or server not_entitled/upgrade_required errors.
 * Never logs raw tokens or chat text.
 */
class WatchRoomClient(
    baseClient: OkHttpClient,
    private val tokenProvider: () -> String,
    private val authHeaderProvider: () -> String,
    private val wsUrl: String = WS_URL,
    private val appVersionCode: Int = BuildConfig.VERSION_CODE,
    private val nowMsProvider: () -> Long = { SystemClock.elapsedRealtime() },
) {
    private val wsClient: OkHttpClient = baseClient.newBuilder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(0, TimeUnit.MILLISECONDS)
        .build()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _snapshot = MutableStateFlow(WatchRoomSnapshot())
    val snapshot: StateFlow<WatchRoomSnapshot> = _snapshot.asStateFlow()

    private val _events = MutableSharedFlow<WatchRoomUiEvent>(extraBufferCapacity = 64)
    val events: SharedFlow<WatchRoomUiEvent> = _events.asSharedFlow()

    @Volatile
    private var webSocket: WebSocket? = null
    @Volatile
    private var closedManually = false
    @Volatile
    private var desiredRoomCode: String? = null
    @Volatile
    private var pendingCreatePayload: String? = null
    @Volatile
    private var reconnectAttempt = 0
    @Volatile
    private var chatSeq = 0L

    private var pingJob: Job? = null
    private var reconnectJob: Job? = null

    fun connectAndCreate(
        itemId: String,
        positionSec: Double,
        paused: Boolean,
        speed: Double,
    ) {
        closedManually = false
        desiredRoomCode = null
        pendingCreatePayload = WatchRoomProtocol.encodeCreate(itemId, positionSec, paused, speed)
        reconnectAttempt = 0
        openSocket(isReconnect = false)
    }

    fun connectAndJoin(roomCode: String) {
        closedManually = false
        desiredRoomCode = roomCode
        pendingCreatePayload = null
        reconnectAttempt = 0
        openSocket(isReconnect = false)
    }

    fun sendState(
        itemId: String,
        positionSec: Double,
        paused: Boolean,
        speed: Double,
        reason: String,
    ) {
        val ws = webSocket ?: return
        val payload = WatchRoomProtocol.encodeState(itemId, positionSec, paused, speed, reason)
        ws.send(payload)
    }

    fun sendChat(text: String): Boolean {
        val trimmed = text.trim().take(WatchRoomProtocol.MAX_CHAT_LENGTH)
        if (trimmed.isEmpty()) return false
        val ws = webSocket ?: return false
        return ws.send(WatchRoomProtocol.encodeChat(trimmed))
    }

    fun leaveAndClose() {
        if (closedManually) return
        closedManually = true
        pingJob?.cancel()
        reconnectJob?.cancel()
        val ws = webSocket
        webSocket = null
        try {
            ws?.send(WatchRoomProtocol.encodeLeave())
            ws?.close(1000, "leave")
        } catch (_: Exception) {
        }
        _snapshot.update { it.copy(connectionState = WatchRoomConnectionState.CLOSED) }
        scope.cancel()
    }

    fun closeWithoutLeave() {
        if (closedManually) return
        closedManually = true
        pingJob?.cancel()
        reconnectJob?.cancel()
        val ws = webSocket
        webSocket = null
        try {
            ws?.close(1000, "closed")
        } catch (_: Exception) {
        }
        _snapshot.update { it.copy(connectionState = WatchRoomConnectionState.CLOSED) }
        scope.cancel()
    }

    private fun openSocket(isReconnect: Boolean) {
        if (closedManually) return
        val token = tokenProvider().trim()
        if (token.isEmpty()) {
            safeLogW("missing token; cannot open watch room ws")
            _events.tryEmit(WatchRoomUiEvent.ServerError("bad_token", "登录状态已失效"))
            return
        }
        _snapshot.update {
            it.copy(
                connectionState = if (isReconnect) {
                    WatchRoomConnectionState.RECONNECTING
                } else {
                    WatchRoomConnectionState.CONNECTING
                }
            )
        }
        val req = Request.Builder()
            .url(wsUrl)
            .header("X-Emby-Token", token)
            .header("X-Emby-Authorization", authHeaderProvider())
            .header("X-LG-App-Version", appVersionCode.toString())
            .build()

        val ws = wsClient.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (closedManually || this@WatchRoomClient.webSocket !== webSocket) {
                    webSocket.close(1000, "stale")
                    return
                }
                reconnectAttempt = 0
                _snapshot.update { it.copy(connectionState = WatchRoomConnectionState.CONNECTED) }
                val codeToJoin = desiredRoomCode
                if (!codeToJoin.isNullOrBlank()) {
                    webSocket.send(WatchRoomProtocol.encodeJoin(codeToJoin))
                } else {
                    pendingCreatePayload?.let { webSocket.send(it) }
                }
                startPingLoop(webSocket)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (closedManually || this@WatchRoomClient.webSocket !== webSocket) return
                val event = WatchRoomProtocol.parseServerMessage(text) ?: return
                handleServerEvent(event)
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(code, reason)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (this@WatchRoomClient.webSocket === webSocket) {
                    this@WatchRoomClient.webSocket = null
                    pingJob?.cancel()
                }
                if (!closedManually) {
                    scheduleReconnect()
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (this@WatchRoomClient.webSocket === webSocket) {
                    this@WatchRoomClient.webSocket = null
                    pingJob?.cancel()
                }
                val httpCode = response?.code
                safeLogW("ws failure http=$httpCode err=${t.javaClass.simpleName}")
                if (httpCode == 401) {
                    _events.tryEmit(WatchRoomUiEvent.ServerError("bad_token", "登录状态已失效，请重新登录"))
                    closeWithoutLeave()
                    return
                }
                if (httpCode == 403 || httpCode == 426) {
                    val bodyStr = try {
                        response.body?.string()
                    } catch (_: Exception) {
                        null
                    }
                    val msg = WatchRoomProtocol.parseHttpErrorMessage(bodyStr, "暂时无法使用一起看")
                    val code = if (httpCode == 426) "upgrade_required" else "not_entitled"
                    _events.tryEmit(
                        WatchRoomUiEvent.AccessDenied(
                            code = code,
                            message = msg,
                            upgradeRequired = httpCode == 426,
                        )
                    )
                    closeWithoutLeave()
                    return
                }
                if (httpCode == 503) {
                    _events.tryEmit(WatchRoomUiEvent.ServerError("auth_unavailable", "服务器忙，正在重试..."))
                }
                if (!closedManually) {
                    scheduleReconnect()
                }
            }
        })
        webSocket = ws
    }

    private fun handleServerEvent(event: WatchServerEvent) {
        val nowMs = nowMsProvider()
        when (event) {
            is WatchServerEvent.Created -> {
                desiredRoomCode = event.roomCode
                pendingCreatePayload = null
                _snapshot.update {
                    it.copy(
                        roomCode = event.roomCode,
                        you = event.you,
                        hostUserId = event.hostUserId,
                        members = listOf(event.you),
                    )
                }
            }
            is WatchServerEvent.Joined -> {
                desiredRoomCode = event.roomCode
                pendingCreatePayload = null
                _snapshot.update { prev ->
                    prev.copy(
                        roomCode = event.roomCode,
                        you = event.you,
                        hostUserId = event.hostUserId,
                        members = event.members,
                        latestState = event.state ?: prev.latestState,
                        latestStateReceivedAtMs = if (event.state != null) nowMs else prev.latestStateReceivedAtMs,
                        latestStateSeq = if (event.state != null) prev.latestStateSeq + 1 else prev.latestStateSeq,
                    )
                }
            }
            is WatchServerEvent.State -> {
                _snapshot.update { prev ->
                    prev.copy(
                        latestState = event.state,
                        latestStateReceivedAtMs = nowMs,
                        latestStateSeq = prev.latestStateSeq + 1,
                    )
                }
            }
            is WatchServerEvent.Members -> {
                _snapshot.update { prev ->
                    prev.copy(
                        members = event.members,
                        hostUserId = event.hostUserId.ifBlank { prev.hostUserId },
                    )
                }
            }
            is WatchServerEvent.HostChanged -> {
                val myId = _snapshot.value.you?.userId
                val wasHost = _snapshot.value.isHost
                _snapshot.update { prev ->
                    prev.copy(hostUserId = event.hostUserId)
                }
                if (!wasHost && myId != null && myId == event.hostUserId) {
                    _events.tryEmit(WatchRoomUiEvent.HostBecameSelf)
                } else if (event.name.isNotBlank()) {
                    _events.tryEmit(WatchRoomUiEvent.HostChanged(event.name))
                }
            }
            is WatchServerEvent.Chat -> {
                chatSeq++
                _events.tryEmit(
                    WatchRoomUiEvent.ChatReceived(
                        ChatDisplayMessage(
                            id = chatSeq,
                            fromUserId = event.fromUserId,
                            fromName = event.fromName,
                            avatarUrl = event.avatarUrl,
                            text = event.text,
                            receivedAtMs = nowMs,
                        )
                    )
                )
            }
            is WatchServerEvent.Error -> {
                if (event.code == "replaced") {
                    _events.tryEmit(WatchRoomUiEvent.Replaced)
                    closeWithoutLeave()
                } else if (event.code == "not_entitled" || event.code == "upgrade_required") {
                    _events.tryEmit(
                        WatchRoomUiEvent.AccessDenied(
                            code = event.code,
                            message = event.message.ifBlank { "暂时无法使用一起看" },
                            upgradeRequired = event.code == "upgrade_required",
                        )
                    )
                    closeWithoutLeave()
                } else if (event.code == "room_not_found") {
                    _events.tryEmit(WatchRoomUiEvent.ServerError(event.code, event.message.ifBlank { "房间不存在或已解散" }))
                    closeWithoutLeave()
                } else {
                    _events.tryEmit(WatchRoomUiEvent.ServerError(event.code, event.message.ifBlank { "操作失败" }))
                }
            }
            is WatchServerEvent.RoomClosed -> {
                _events.tryEmit(WatchRoomUiEvent.RoomClosed(event.reason))
                closeWithoutLeave()
            }
            WatchServerEvent.Pong, is WatchServerEvent.Unknown -> Unit
        }
    }

    private fun startPingLoop(ws: WebSocket) {
        pingJob?.cancel()
        pingJob = scope.launch {
            while (isActive && !closedManually && webSocket === ws) {
                delay(PING_INTERVAL_MS)
                if (!closedManually && webSocket === ws) {
                    ws.send(WatchRoomProtocol.encodePing())
                }
            }
        }
    }

    private fun scheduleReconnect() {
        if (closedManually) return
        reconnectJob?.cancel()
        val delayMs = BACKOFF_DELAYS_MS[reconnectAttempt.coerceAtMost(BACKOFF_DELAYS_MS.lastIndex)]
        reconnectAttempt = (reconnectAttempt + 1).coerceAtMost(BACKOFF_DELAYS_MS.lastIndex)
        _snapshot.update { it.copy(connectionState = WatchRoomConnectionState.RECONNECTING) }
        reconnectJob = scope.launch {
            delay(delayMs)
            if (!closedManually) {
                openSocket(isReconnect = true)
            }
        }
    }

    companion object {
        private const val TAG = "WatchRoomClient"
        const val WS_URL = "wss://${EmbyApiClient.SERVER_HOST}/lgroom/ws"
        private const val PING_INTERVAL_MS = 15_000L
        private val BACKOFF_DELAYS_MS = longArrayOf(1_000L, 2_000L, 4_000L, 8_000L)

        private fun safeLogW(msg: String) {
            try {
                Log.w(TAG, msg)
            } catch (_: Throwable) {
            }
        }
    }
}
