package com.liuguang.player.player.watchparty

import com.liuguang.player.data.TimeTicks
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

@Serializable
data class LobbyRoomItem(
    val roomCode: String = "",
    val itemId: String = "",
    val hostUserId: String = "",
    val hostName: String = "",
    val avatarUrl: String? = null,
    val memberCount: Int = 0,
    val positionSec: Double = 0.0,
    val paused: Boolean = false,
    val speed: Double = 1.0,
    val createdAtMs: Long = 0L,
)

@Serializable
data class LobbyRoomsResponse(
    val rooms: List<LobbyRoomItem> = emptyList(),
)

data class RoomMember(
    val userId: String,
    val name: String,
    val avatarUrl: String? = null,
)

data class RoomPlaybackState(
    val itemId: String,
    val positionSec: Double,
    val paused: Boolean,
    val speed: Double,
    val reason: String,
    val ageMs: Long,
)

sealed interface WatchServerEvent {
    data class Created(
        val roomCode: String,
        val you: RoomMember,
        val hostUserId: String,
    ) : WatchServerEvent

    data class Joined(
        val roomCode: String,
        val you: RoomMember,
        val hostUserId: String,
        val members: List<RoomMember>,
        val state: RoomPlaybackState?,
    ) : WatchServerEvent

    data class State(
        val state: RoomPlaybackState,
    ) : WatchServerEvent

    data class Members(
        val members: List<RoomMember>,
        val hostUserId: String,
    ) : WatchServerEvent

    data class HostChanged(
        val hostUserId: String,
        val name: String,
        val avatarUrl: String? = null,
    ) : WatchServerEvent

    data class Chat(
        val fromUserId: String,
        val fromName: String,
        val avatarUrl: String? = null,
        val text: String,
        val serverTimeMs: Long,
    ) : WatchServerEvent

    data class Error(
        val code: String,
        val message: String,
    ) : WatchServerEvent

    data class RoomClosed(
        val reason: String,
    ) : WatchServerEvent

    data object Pong : WatchServerEvent

    data class Unknown(val type: String) : WatchServerEvent
}

object WatchRoomProtocol {
    const val MAX_CHAT_LENGTH = 200

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun encodeCreate(
        itemId: String,
        positionSec: Double,
        paused: Boolean,
        speed: Double,
    ): String = buildJsonObject {
        put("type", "create")
        put("itemId", itemId)
        put("positionSec", sanitizePosition(positionSec))
        put("paused", paused)
        put("speed", sanitizeSpeed(speed))
    }.toString()

    fun encodeJoin(roomCode: String): String = buildJsonObject {
        put("type", "join")
        put("roomCode", roomCode)
    }.toString()

    fun encodeState(
        itemId: String,
        positionSec: Double,
        paused: Boolean,
        speed: Double,
        reason: String,
    ): String = buildJsonObject {
        put("type", "state")
        put("itemId", itemId)
        put("positionSec", sanitizePosition(positionSec))
        put("paused", paused)
        put("speed", sanitizeSpeed(speed))
        put("reason", reason)
    }.toString()

    fun encodeChat(text: String): String = buildJsonObject {
        put("type", "chat")
        put("text", text.take(MAX_CHAT_LENGTH))
    }.toString()

    fun encodeLeave(): String = """{"type":"leave"}"""

    fun encodePing(): String = """{"type":"ping"}"""

    fun parseServerMessage(rawJson: String): WatchServerEvent? {
        val obj = try {
            json.parseToJsonElement(rawJson).jsonObject
        } catch (_: Exception) {
            return null
        }
        val type = obj["type"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (type.isEmpty()) return null

        return when (type) {
            "pong" -> WatchServerEvent.Pong
            "created" -> {
                val roomCode = obj.str("roomCode") ?: return null
                val you = obj["you"]?.let { parseMember(it as? JsonObject) } ?: return null
                val hostUserId = obj.str("hostUserId") ?: you.userId
                WatchServerEvent.Created(roomCode = roomCode, you = you, hostUserId = hostUserId)
            }
            "joined" -> {
                val roomCode = obj.str("roomCode") ?: return null
                val you = obj["you"]?.let { parseMember(it as? JsonObject) } ?: return null
                val hostUserId = obj.str("hostUserId").orEmpty()
                val members = parseMembers(obj)
                val stateObj = obj["state"] as? JsonObject
                val state = stateObj?.let { parseState(it) }
                WatchServerEvent.Joined(
                    roomCode = roomCode,
                    you = you,
                    hostUserId = hostUserId,
                    members = members,
                    state = state,
                )
            }
            "state" -> {
                val st = parseState(obj) ?: return null
                WatchServerEvent.State(st)
            }
            "members" -> {
                val members = parseMembers(obj)
                val hostUserId = obj.str("hostUserId").orEmpty()
                WatchServerEvent.Members(members = members, hostUserId = hostUserId)
            }
            "host_changed" -> {
                val hostUserId = obj.str("hostUserId") ?: return null
                val name = obj.str("name").orEmpty()
                val avatarUrl = obj.str("avatarUrl")?.takeIf { it.isNotBlank() }
                WatchServerEvent.HostChanged(hostUserId = hostUserId, name = name, avatarUrl = avatarUrl)
            }
            "chat" -> {
                val fromUserId = obj.str("fromUserId").orEmpty()
                val fromName = obj.str("fromName").orEmpty()
                val avatarUrl = obj.str("avatarUrl")?.takeIf { it.isNotBlank() }
                val text = obj.str("text") ?: return null
                val serverTimeMs = obj["serverTimeMs"]?.jsonPrimitive?.longOrNull ?: 0L
                WatchServerEvent.Chat(
                    fromUserId = fromUserId,
                    fromName = fromName,
                    avatarUrl = avatarUrl,
                    text = text,
                    serverTimeMs = serverTimeMs,
                )
            }
            "error" -> {
                val code = obj.str("code").orEmpty()
                val message = obj.str("message").orEmpty()
                WatchServerEvent.Error(code = code, message = message)
            }
            "room_closed" -> {
                val reason = obj.str("reason").orEmpty()
                WatchServerEvent.RoomClosed(reason = reason)
            }
            else -> WatchServerEvent.Unknown(type)
        }
    }

    fun parseHttpErrorMessage(rawBody: String?, fallback: String = "暂时无法使用一起看"): String {
        if (rawBody.isNullOrBlank()) return fallback
        return try {
            val obj = json.parseToJsonElement(rawBody).jsonObject
            obj.str("message")?.takeIf { it.isNotBlank() }
                ?: obj.str("Message")?.takeIf { it.isNotBlank() }
                ?: obj.str("detail")?.takeIf { it.isNotBlank() }
                ?: fallback
        } catch (_: Exception) {
            fallback
        }
    }

    private fun parseMember(obj: JsonObject?): RoomMember? {
        if (obj == null) return null
        val uid = obj.str("userId") ?: return null
        val name = obj.str("name").orEmpty().ifBlank { uid.take(8) }
        val avatarUrl = obj.str("avatarUrl")?.takeIf { it.isNotBlank() }
        return RoomMember(userId = uid, name = name, avatarUrl = avatarUrl)
    }

    private fun parseMembers(obj: JsonObject): List<RoomMember> {
        val arr = try {
            obj["members"]?.jsonArray ?: return emptyList()
        } catch (_: Exception) {
            return emptyList()
        }
        return arr.mapNotNull { el -> parseMember(el as? JsonObject) }
    }

    private fun parseState(obj: JsonObject): RoomPlaybackState? {
        val itemId = obj.str("itemId") ?: return null
        val pos = obj["positionSec"]?.jsonPrimitive?.doubleOrNull ?: return null
        if (!pos.isFinite() || pos < 0.0) return null
        val paused = obj["paused"]?.jsonPrimitive?.booleanOrNull ?: false
        val speed = obj["speed"]?.jsonPrimitive?.doubleOrNull?.takeIf { it.isFinite() && it > 0.0 && it <= 4.0 } ?: 1.0
        val reason = obj.str("reason").orEmpty().ifBlank { "tick" }
        val ageMs = (obj["ageMs"]?.jsonPrimitive?.longOrNull ?: 0L).coerceAtLeast(0L)
        return RoomPlaybackState(
            itemId = itemId,
            positionSec = pos,
            paused = paused,
            speed = speed,
            reason = reason,
            ageMs = ageMs,
        )
    }

    private fun JsonObject.str(key: String): String? =
        try {
            this[key]?.jsonPrimitive?.contentOrNull
        } catch (_: Exception) {
            null
        }

    private fun sanitizePosition(pos: Double): Double =
        if (pos.isFinite()) pos.coerceIn(0.0, 172_800.0) else 0.0

    private fun sanitizeSpeed(spd: Double): Double =
        if (spd.isFinite()) spd.coerceIn(0.25, 4.0) else 1.0
}

object WatchRoomFormatter {
    fun formatLobbyProgress(
        positionSec: Double,
        durationSec: Double?,
        paused: Boolean,
    ): String {
        if (paused) return "已暂停"
        val posStr = TimeTicks.formatSeconds(positionSec.coerceAtLeast(0.0).toLong())
        val dur = durationSec?.takeIf { it.isFinite() && it > 0.0 }
        return if (dur != null) {
            "$posStr / ${TimeTicks.formatSeconds(dur.toLong())}"
        } else {
            posStr
        }
    }

    /** Preserves server-returned ordering without re-sorting on the client. */
    fun preserveServerOrder(rooms: List<LobbyRoomItem>): List<LobbyRoomItem> = rooms.toList()
}
