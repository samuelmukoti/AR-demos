package com.ardemos.wobblestack.engine.protocol

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The wire protocol (PRODUCT-PLAN 1.6). Every frame is one JSON object with "v":1 and "t".
 * The class discriminator "t" carries the message name; the version is an explicit field
 * checked on decode so a wrong version is refused cleanly with [ProtocolException].
 */
@Serializable
sealed class NetMessage {
    abstract val v: Int

    @Serializable
    @SerialName("hello")
    data class Hello(
        override val v: Int = PROTOCOL_VERSION,
        val clientId: String,
        val name: String,
    ) : NetMessage()

    @Serializable
    @SerialName("create_room")
    data class CreateRoom(
        override val v: Int = PROTOCOL_VERSION,
    ) : NetMessage()

    @Serializable
    @SerialName("room_created")
    data class RoomCreated(
        override val v: Int = PROTOCOL_VERSION,
        val code: String,
    ) : NetMessage()

    @Serializable
    @SerialName("join_room")
    data class JoinRoom(
        override val v: Int = PROTOCOL_VERSION,
        val code: String,
    ) : NetMessage()

    @Serializable
    @SerialName("room_joined")
    data class RoomJoined(
        override val v: Int = PROTOCOL_VERSION,
        val code: String,
        val seat: Int,
        val peerName: String,
    ) : NetMessage()

    @Serializable
    @SerialName("peer_left")
    data class PeerLeft(
        override val v: Int = PROTOCOL_VERSION,
        val reason: String,
    ) : NetMessage()

    @Serializable
    @SerialName("game_start")
    data class GameStart(
        override val v: Int = PROTOCOL_VERSION,
        val seed: Long,
        val rulesVersion: Int,
        val firstSeat: Int,
        val towerLevels: Int,
    ) : NetMessage()

    @Serializable
    @SerialName("preview")
    data class Preview(
        override val v: Int = PROTOCOL_VERSION,
        val blockId: Int? = null,
    ) : NetMessage()

    @Serializable
    @SerialName("pull")
    data class Pull(
        override val v: Int = PROTOCOL_VERSION,
        val moveIndex: Int,
        val seat: Int,
        val blockId: Int,
        val steadiness: Double,
        val stateHash: Long,
    ) : NetMessage()

    @Serializable
    @SerialName("place")
    data class Place(
        override val v: Int = PROTOCOL_VERSION,
        val moveIndex: Int,
        val seat: Int,
        val slot: Int,
        val stateHash: Long,
    ) : NetMessage()

    @Serializable
    @SerialName("sync_request")
    data class SyncRequest(
        override val v: Int = PROTOCOL_VERSION,
        val haveMoveIndex: Int,
    ) : NetMessage()

    @Serializable
    @SerialName("sync_state")
    data class SyncState(
        override val v: Int = PROTOCOL_VERSION,
        val seed: Long,
        val moves: List<MoveLog>,
        /** The sender's state hash after these moves; the receiver verifies its replay. */
        val stateHash: Long = 0,
    ) : NetMessage()

    @Serializable
    @SerialName("resign")
    data class Resign(
        override val v: Int = PROTOCOL_VERSION,
        val seat: Int,
    ) : NetMessage()

    @Serializable
    @SerialName("rematch")
    data class Rematch(
        override val v: Int = PROTOCOL_VERSION,
        val accept: Boolean,
    ) : NetMessage()

    @Serializable
    @SerialName("ping")
    data class Ping(
        override val v: Int = PROTOCOL_VERSION,
        val ts: Long,
        /** Sender's game position (optional): lets a peer detect a lost final frame. -1 = none. */
        val moveIndex: Int = -1,
        val stateHash: Long = 0,
    ) : NetMessage()

    @Serializable
    @SerialName("pong")
    data class Pong(
        override val v: Int = PROTOCOL_VERSION,
        val ts: Long,
        /** Sender's game position (optional): lets a peer detect a lost final frame. -1 = none. */
        val moveIndex: Int = -1,
        val stateHash: Long = 0,
    ) : NetMessage()

    @Serializable
    @SerialName("error")
    data class Error(
        override val v: Int = PROTOCOL_VERSION,
        val code: String,
        val message: String,
    ) : NetMessage()

    companion object {
        const val PROTOCOL_VERSION = 1
    }
}

/** One logged move inside a [NetMessage.SyncState], carrying everything needed to replay. */
@Serializable
data class MoveLog(
    val moveIndex: Int,
    val seat: Int,
    /** "pull" or "place". */
    val kind: String,
    /** Block index for a pull; slot for a place. */
    val blockOrSlot: Int,
    val steadiness: Double = 0.5,
    val stateHash: Long = 0,
)

/** Thrown when a frame cannot be decoded: unknown "t", wrong "v", or malformed JSON. */
class ProtocolException(message: String, val code: String = "BAD_FRAME") : Exception(message)

@OptIn(ExperimentalSerializationApi::class)
val ProtocolJson = Json {
    classDiscriminator = "t"
    ignoreUnknownKeys = true
    encodeDefaults = true
    useArrayPolymorphism = false
}

private val typeToSerializer: Map<String, kotlinx.serialization.DeserializationStrategy<out NetMessage>> = mapOf(
    "hello" to NetMessage.Hello.serializer(),
    "create_room" to NetMessage.CreateRoom.serializer(),
    "room_created" to NetMessage.RoomCreated.serializer(),
    "join_room" to NetMessage.JoinRoom.serializer(),
    "room_joined" to NetMessage.RoomJoined.serializer(),
    "peer_left" to NetMessage.PeerLeft.serializer(),
    "game_start" to NetMessage.GameStart.serializer(),
    "preview" to NetMessage.Preview.serializer(),
    "pull" to NetMessage.Pull.serializer(),
    "place" to NetMessage.Place.serializer(),
    "sync_request" to NetMessage.SyncRequest.serializer(),
    "sync_state" to NetMessage.SyncState.serializer(),
    "resign" to NetMessage.Resign.serializer(),
    "rematch" to NetMessage.Rematch.serializer(),
    "ping" to NetMessage.Ping.serializer(),
    "pong" to NetMessage.Pong.serializer(),
    "error" to NetMessage.Error.serializer(),
)

/** Encode one message to its wire text. */
fun encodeMessage(m: NetMessage): String =
    ProtocolJson.encodeToString(NetMessage.serializer(), m)

/**
 * Decode one wire frame. Rejects unknown "t" with BAD_TYPE and a wrong "v" with
 * BAD_VERSION, as [ProtocolException]s, never by crashing.
 */
fun decodeMessage(text: String): NetMessage {
    val root = try {
        ProtocolJson.parseToJsonElement(text)
    } catch (e: Exception) {
        throw ProtocolException("malformed JSON: ${e.message}")
    }
    val obj = root as? kotlinx.serialization.json.JsonObject
        ?: throw ProtocolException("frame is not a JSON object")
    val t = (obj["t"] as? kotlinx.serialization.json.JsonPrimitive)?.content
        ?: throw ProtocolException("missing \"t\"", "BAD_TYPE")
    val vEl = obj["v"] as? kotlinx.serialization.json.JsonPrimitive
    val v = (vEl as? kotlinx.serialization.json.JsonPrimitive)?.content?.toIntOrNull()
    if (v == null) throw ProtocolException("missing \"v\"", "BAD_VERSION")
    if (v != NetMessage.PROTOCOL_VERSION) {
        throw ProtocolException("unsupported protocol version $v (expected ${NetMessage.PROTOCOL_VERSION})", "BAD_VERSION")
    }
    val ser = typeToSerializer[t] ?: throw ProtocolException("unknown message type \"$t\"", "BAD_TYPE")
    @Suppress("UNCHECKED_CAST")
    return try {
        ProtocolJson.decodeFromString(ser as kotlinx.serialization.DeserializationStrategy<NetMessage>, text)
    } catch (e: ProtocolException) {
        throw e
    } catch (e: Exception) {
        throw ProtocolException("malformed \"$t\" frame: ${e.message}")
    }
}