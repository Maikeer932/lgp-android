package com.liuguang.player.player.watchparty

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchPartyTest {

    // ---- Lobby progress formatting & server order preservation ----

    @Test
    fun lobbyProgressFormattingAndServerOrder() {
        assertEquals(
            "35:12 / 1:58:00",
            WatchRoomFormatter.formatLobbyProgress(
                positionSec = 35 * 60 + 12.0,
                durationSec = 1 * 3600 + 58 * 60.0,
                paused = false,
            )
        )
        assertEquals(
            "05:09",
            WatchRoomFormatter.formatLobbyProgress(
                positionSec = 309.0,
                durationSec = null,
                paused = false,
            )
        )
        assertEquals(
            "已暂停",
            WatchRoomFormatter.formatLobbyProgress(
                positionSec = 1200.0,
                durationSec = 5400.0,
                paused = true,
            )
        )

        val serverList = listOf(
            LobbyRoomItem(roomCode = "300001", itemId = "a", memberCount = 1, createdAtMs = 100L),
            LobbyRoomItem(roomCode = "100002", itemId = "b", memberCount = 5, createdAtMs = 50L),
            LobbyRoomItem(roomCode = "200003", itemId = "c", memberCount = 2, createdAtMs = 200L),
        )
        val preserved = WatchRoomFormatter.preserveServerOrder(serverList)
        assertEquals(listOf("300001", "100002", "200003"), preserved.map { it.roomCode })
    }

    // ---- MemberSyncPolicy tests ----

    private fun baseInput(
        remoteItemId: String = "93715",
        remotePositionSec: Double = 100.0,
        remotePaused: Boolean = false,
        remoteSpeed: Double = 1.0,
        remoteAgeMs: Long = 0L,
        stateReceivedAtMs: Long = 10_000L,
        nowMs: Long = 10_000L,
        localItemId: String = "93715",
        localPositionSec: Double = 100.0,
        localPaused: Boolean = false,
        localSpeed: Double = 1.0,
        firstFrameRendered: Boolean = true,
        isBuffering: Boolean = false,
        lastSeekAtMs: Long = 0L,
    ) = MemberSyncInput(
        remoteItemId = remoteItemId,
        remotePositionSec = remotePositionSec,
        remotePaused = remotePaused,
        remoteSpeed = remoteSpeed,
        remoteAgeMs = remoteAgeMs,
        stateReceivedAtMs = stateReceivedAtMs,
        nowMs = nowMs,
        localItemId = localItemId,
        localPositionSec = localPositionSec,
        localPaused = localPaused,
        localSpeed = localSpeed,
        firstFrameRendered = firstFrameRendered,
        isBuffering = isBuffering,
        lastSeekAtMs = lastSeekAtMs,
    )

    @Test
    fun driftWithinThresholdDoesNotSeek() {
        val action = MemberSyncPolicy.evaluate(
            baseInput(remotePositionSec = 100.0, localPositionSec = 98.1) // diff = 1.9s
        )
        assertNull(action.switchToItemId)
        assertNull(action.seekToSec)
        assertNull(action.setPaused)
        assertNull(action.setSpeed)
    }

    @Test
    fun driftAboveThresholdTriggersExactSeek() {
        val action = MemberSyncPolicy.evaluate(
            baseInput(remotePositionSec = 100.0, localPositionSec = 97.9) // diff = 2.1s
        )
        assertNotNull(action.seekToSec)
        assertEquals(100.0, action.seekToSec!!, 0.001)
    }

    @Test
    fun cooldownWithin3SecondsSuppressesRepeatSeek() {
        val suppressed = MemberSyncPolicy.evaluate(
            baseInput(
                remotePositionSec = 110.0,
                localPositionSec = 100.0,
                nowMs = 12_999L,
                stateReceivedAtMs = 12_999L,
                lastSeekAtMs = 10_000L,
            )
        )
        assertNull(suppressed.seekToSec)

        val allowed = MemberSyncPolicy.evaluate(
            baseInput(
                remotePositionSec = 110.0,
                localPositionSec = 100.0,
                nowMs = 13_000L,
                stateReceivedAtMs = 13_000L,
                lastSeekAtMs = 10_000L,
            )
        )
        assertNotNull(allowed.seekToSec)
        assertEquals(110.0, allowed.seekToSec!!, 0.001)
    }

    @Test
    fun bufferingAndPreFirstFrameSuppressSeek() {
        val bufferingAction = MemberSyncPolicy.evaluate(
            baseInput(remotePositionSec = 120.0, localPositionSec = 100.0, isBuffering = true)
        )
        assertNull(bufferingAction.seekToSec)

        val preFrameAction = MemberSyncPolicy.evaluate(
            baseInput(remotePositionSec = 120.0, localPositionSec = 100.0, firstFrameRendered = false)
        )
        assertNull(preFrameAction.seekToSec)
    }

    @Test
    fun pausedDoesNotProjectElapsedTime() {
        val action = MemberSyncPolicy.evaluate(
            baseInput(
                remotePositionSec = 50.0,
                remotePaused = true,
                remoteAgeMs = 4_000L,
                stateReceivedAtMs = 10_000L,
                nowMs = 20_000L,
                localPositionSec = 50.0,
                localPaused = false,
            )
        )
        assertEquals(50.0, action.targetPositionSec, 0.001)
        assertEquals(true, action.setPaused)
        assertNull(action.seekToSec)
    }

    @Test
    fun ageMsAndDoubleSpeedProjectionAreIncluded() {
        // remote=100s, ageMs=1500ms, localElapsed=1000ms, speed=2.0 -> expected = 100 + 2.5*2 = 105.0s
        val action = MemberSyncPolicy.evaluate(
            baseInput(
                remotePositionSec = 100.0,
                remotePaused = false,
                remoteSpeed = 2.0,
                remoteAgeMs = 1_500L,
                stateReceivedAtMs = 10_000L,
                nowMs = 11_000L,
                localPositionSec = 100.0,
                localSpeed = 1.0,
            )
        )
        assertEquals(105.0, action.targetPositionSec, 0.001)
        assertEquals(2.0, action.setSpeed!!, 0.001)
        assertEquals(105.0, action.seekToSec!!, 0.001)
    }

    @Test
    fun itemSwitchHasHigherPriorityThanSeek() {
        val action = MemberSyncPolicy.evaluate(
            baseInput(
                remoteItemId = "99999",
                remotePositionSec = 42.0,
                localItemId = "93715",
                localPositionSec = 0.0,
            )
        )
        assertEquals("99999", action.switchToItemId)
        assertEquals(42.0, action.targetPositionSec, 0.001)
        assertNull(action.seekToSec)
    }

    // ---- Protocol JSON parsing tests ----

    @Test
    fun protocolParsesAllKnownTypesAndIgnoresUnknownSafely() {
        val created = WatchRoomProtocol.parseServerMessage(
            """{"type":"created","roomCode":"123456","you":{"userId":"u1","name":"Alice"},"hostUserId":"u1"}"""
        ) as WatchServerEvent.Created
        assertEquals("123456", created.roomCode)
        assertEquals("u1", created.you.userId)
        assertEquals("Alice", created.you.name)

        val joined = WatchRoomProtocol.parseServerMessage(
            """{"type":"joined","roomCode":"123456","you":{"userId":"u2","name":"Bob"},"hostUserId":"u1","members":[{"userId":"u1","name":"Alice"},{"userId":"u2","name":"Bob"}],"state":{"type":"state","itemId":"93715","positionSec":120.5,"paused":false,"speed":1.5,"reason":"play","ageMs":800}}"""
        ) as WatchServerEvent.Joined
        assertEquals(2, joined.members.size)
        assertNotNull(joined.state)
        assertEquals(120.5, joined.state!!.positionSec, 0.001)
        assertEquals(800L, joined.state!!.ageMs)

        val state = WatchRoomProtocol.parseServerMessage(
            """{"type":"state","itemId":"93715","positionSec":10,"paused":true,"speed":1.0,"reason":"pause","ageMs":0}"""
        ) as WatchServerEvent.State
        assertTrue(state.state.paused)
        assertEquals("pause", state.state.reason)

        val members = WatchRoomProtocol.parseServerMessage(
            """{"type":"members","members":[{"userId":"u1","name":"Alice"}],"hostUserId":"u1"}"""
        ) as WatchServerEvent.Members
        assertEquals(1, members.members.size)

        val hostChanged = WatchRoomProtocol.parseServerMessage(
            """{"type":"host_changed","hostUserId":"u2","name":"Bob"}"""
        ) as WatchServerEvent.HostChanged
        assertEquals("u2", hostChanged.hostUserId)
        assertEquals("Bob", hostChanged.name)

        val chat = WatchRoomProtocol.parseServerMessage(
            """{"type":"chat","fromUserId":"u1","fromName":"Alice","text":"hello","serverTimeMs":1700000000000}"""
        ) as WatchServerEvent.Chat
        assertEquals("hello", chat.text)

        val err = WatchRoomProtocol.parseServerMessage(
            """{"type":"error","code":"rate_limited","message":"发言太快了"}"""
        ) as WatchServerEvent.Error
        assertEquals("rate_limited", err.code)
        assertEquals("发言太快了", err.message)

        val closed = WatchRoomProtocol.parseServerMessage(
            """{"type":"room_closed","reason":"empty"}"""
        ) as WatchServerEvent.RoomClosed
        assertEquals("empty", closed.reason)

        assertEquals(WatchServerEvent.Pong, WatchRoomProtocol.parseServerMessage("""{"type":"pong"}"""))

        val unknown = WatchRoomProtocol.parseServerMessage("""{"type":"future_event","foo":123}""")
        assertTrue(unknown is WatchServerEvent.Unknown)
        assertEquals("future_event", (unknown as WatchServerEvent.Unknown).type)

        // Malformed JSON returns null safely without throwing
        assertNull(WatchRoomProtocol.parseServerMessage("not-json"))
        assertFalse(WatchRoomProtocol.encodeChat("x".repeat(300)).length > 260)

        // avatarUrl parsed on created / chat / members
        val createdWithAvatar = WatchRoomProtocol.parseServerMessage(
            """{"type":"created","roomCode":"123456","you":{"userId":"u1","name":"TGName","avatarUrl":"/lgroom/avatar/u1"},"hostUserId":"u1"}"""
        ) as WatchServerEvent.Created
        assertEquals("/lgroom/avatar/u1", createdWithAvatar.you.avatarUrl)

        val chatWithAvatar = WatchRoomProtocol.parseServerMessage(
            """{"type":"chat","fromUserId":"u1","fromName":"TGName","avatarUrl":"/lgroom/avatar/u1","text":"hi","serverTimeMs":1}"""
        ) as WatchServerEvent.Chat
        assertEquals("/lgroom/avatar/u1", chatWithAvatar.avatarUrl)
    }

    @Test
    fun wsHandshake403And426StopReconnectingAndSendVersionHeader() = runBlocking {
        for (code in listOf(403, 426)) {
            val server = MockWebServer()
            server.enqueue(
                MockResponse()
                    .setResponseCode(code)
                    .setBody("""{"code":"denied","message":"需要升级或权限"}""")
            )
            server.start()
            try {
                val wsUrl = server.url("/lgroom/ws").toString().replaceFirst("http://", "ws://")
                val client = WatchRoomClient(
                    baseClient = OkHttpClient(),
                    tokenProvider = { "test-tok" },
                    authHeaderProvider = { "MediaBrowser Token=\"test-tok\"" },
                    wsUrl = wsUrl,
                    appVersionCode = 15,
                    nowMsProvider = { 1_000L },
                )
                client.connectAndJoin("123456")
                val ev = withTimeout(5_000L) {
                    client.events.first { it is WatchRoomUiEvent.AccessDenied }
                } as WatchRoomUiEvent.AccessDenied
                assertEquals("需要升级或权限", ev.message)
                assertEquals(code == 426, ev.upgradeRequired)

                val req = server.takeRequest()
                assertEquals("15", req.getHeader("X-LG-App-Version"))

                // Wait longer than first reconnect delay (1s) and assert NO retry occurred
                Thread.sleep(1_300L)
                assertEquals(1, server.requestCount)
                assertEquals(WatchRoomConnectionState.CLOSED, client.snapshot.value.connectionState)
            } finally {
                server.shutdown()
            }
        }
    }

    @Test
    fun wsServerNotEntitledErrorClosesRoomWithoutReconnect() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse().withWebSocketUpgrade(object : okhttp3.WebSocketListener() {
                override fun onOpen(webSocket: okhttp3.WebSocket, response: okhttp3.Response) {
                    webSocket.send("""{"type":"error","code":"not_entitled","message":"会员已过期"}""")
                }

                override fun onClosing(webSocket: okhttp3.WebSocket, code: Int, reason: String) {
                    webSocket.close(code, reason)
                }
            })
        )
        server.start()
        try {
            val wsUrl = server.url("/lgroom/ws").toString().replaceFirst("http://", "ws://")
            val client = WatchRoomClient(
                baseClient = OkHttpClient(),
                tokenProvider = { "test-tok" },
                authHeaderProvider = { "MediaBrowser Token=\"test-tok\"" },
                wsUrl = wsUrl,
                appVersionCode = 15,
                nowMsProvider = { 1_000L },
            )
            client.connectAndJoin("123456")
            val ev = withTimeout(5_000L) {
                client.events.first { it is WatchRoomUiEvent.AccessDenied }
            } as WatchRoomUiEvent.AccessDenied
            assertEquals("not_entitled", ev.code)
            assertEquals("会员已过期", ev.message)
            assertFalse(ev.upgradeRequired)

            Thread.sleep(1_300L)
            assertEquals(1, server.requestCount)
            assertEquals(WatchRoomConnectionState.CLOSED, client.snapshot.value.connectionState)
        } finally {
            runCatching { server.shutdown() }
        }
    }
}
