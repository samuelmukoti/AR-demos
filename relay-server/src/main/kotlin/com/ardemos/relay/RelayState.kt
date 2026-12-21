package com.ardemos.relay

import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

/** Room-code alphabet: no 0/O/1/I so codes can be read aloud. */
object Relay {
    const val ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
    const val CODE_LENGTH = 5
    const val PATH = "/v1"

    fun randomCode(random: Random = Random.Default): String =
        (1..CODE_LENGTH).map { ALPHABET[random.nextInt(ALPHABET.length)] }.joinToString("")
}

/**
 * The relay state: rooms keyed by 5-char code, each holding at most a host and a guest.
 * Pure state machine; the Ktor layer feeds it frames and drains its outbound queues.
 * Thread-safe: every mutation goes through [mutex].
 */
class RelayState(private val random: Random = Random.Default) {
    private val mutex = Mutex()

    class Client(val id: Long) {
        val outbox = Channel<String>(Channel.UNLIMITED)
        var name: String = ""
        var room: Room? = null

        @Volatile var closed = false
    }

    class Room(val code: String) {
        var host: Client? = null
        var guest: Client? = null
        val isFull: Boolean get() = host != null && guest != null

        fun peerOf(c: Client): Client? = when (c) {
            host -> guest
            guest -> host
            else -> null
        }
    }

    private val rooms = ConcurrentHashMap<String, Room>()
    private var nextId = 0L

    fun newClient(): Client = Client(nextId++)

    private suspend fun encode(t: String, vararg fields: Pair<String, Any?>): String =
        RelayCodec.encode(t, *fields)

    /** A client connected. Call once. */
    suspend fun onConnect(client: Client) {}

    /**
     * Route one text frame from [client]. Returns after queueing any replies.
     * Parses only hello / create_room / join_room; everything else is forwarded
     * byte-for-byte to the peer.
     */
    suspend fun onFrame(client: Client, text: String) = mutex.withLock {
        val (t, fields) = RelayCodec.parse(text)
        when (t) {
            "hello" -> {
                client.name = fields["name"]?.toString() ?: ""
                client.outbox.trySend(encode("hello_ack", "clientId" to fields["clientId"]))
            }
            "create_room" -> {
                if (client.room != null) {
                    client.outbox.trySend(encode("error", "code" to "ALREADY_IN_ROOM", "message" to "already in a room"))
                    return@withLock
                }
                var code = Relay.randomCode(random)
                while (rooms.containsKey(code)) code = Relay.randomCode(random)
                val room = Room(code)
                room.host = client
                client.room = room
                rooms[code] = room
                client.outbox.trySend(encode("room_created", "code" to code))
            }
            "join_room" -> {
                if (client.room != null) {
                    client.outbox.trySend(encode("error", "code" to "ALREADY_IN_ROOM", "message" to "already in a room"))
                    return@withLock
                }
                val code = fields["code"]?.toString()
                if (code.isNullOrBlank()) {
                    client.outbox.trySend(encode("error", "code" to "NO_ROOM", "message" to "missing code"))
                    return@withLock
                }
                val room = rooms[code]
                if (room == null || room.isFull) {
                    client.outbox.trySend(encode("error", "code" to "NO_ROOM", "message" to "no room $code"))
                    return@withLock
                }
                room.guest = client
                client.room = room
                val host = room.host!!
                client.outbox.trySend(encode("room_joined", "code" to code, "seat" to 1, "peerName" to host.name))
                host.outbox.trySend(encode("room_joined", "code" to code, "seat" to 0, "peerName" to client.name))
            }
            else -> {
                val room = client.room
                val peer = room?.peerOf(client)
                if (peer == null) {
                    client.outbox.trySend(encode("error", "code" to "NO_ROOM", "message" to "not in a room"))
                } else {
                    peer.outbox.trySend(text)
                }
            }
        }
    }

    /** A client disconnected: evict it from its room and tell the peer. */
    suspend fun onDisconnect(client: Client) = mutex.withLock {
        client.closed = true
        val room = client.room ?: return@withLock
        client.room = null
        val peer = room.peerOf(client)
        if (room.host === client) room.host = null
        if (room.guest === client) room.guest = null
        if (room.host == null && room.guest == null) rooms.remove(room.code, room)
        peer?.outbox?.trySend(encode("peer_left", "reason" to "peer disconnected"))
    }

    /** Rooms currently open, for tests and diagnostics. */
    fun openRooms(): List<String> = rooms.keys.toList()
}

/** Minimal JSON helper for the relay's own frames (no serialization dependency needed here). */
object RelayCodec {
    fun parse(text: String): Pair<String, Map<String, Any?>> {
        // The relay only needs "t" plus a few string/number fields; a tolerant scan is enough
        // and never throws on game traffic it does not understand.
        val t = scanString(text, "t") ?: return "unknown" to emptyMap()
        val fields = mutableMapOf<String, Any?>()
        for (key in listOf("code", "name", "clientId")) {
            scanString(text, key)?.let { fields[key] = it }
        }
        return t to fields
    }

    private fun scanString(json: String, key: String): String? {
        val pat = "\"$key\""
        val i = json.indexOf(pat)
        if (i < 0) return null
        var j = i + pat.length
        while (j < json.length && json[j] != ':') j++
        if (j >= json.length) return null
        j++
        while (j < json.length && json[j] == ' ') j++
        if (j >= json.length || json[j] != '"') return null
        j++
        val sb = StringBuilder()
        while (j < json.length && json[j] != '"') {
            if (json[j] == '\\' && j + 1 < json.length) {
                sb.append(json[j + 1])
                j += 2
            } else {
                sb.append(json[j])
                j++
            }
        }
        return sb.toString()
    }

    fun encode(t: String, vararg fields: Pair<String, Any?>): String {
        val sb = StringBuilder()
        sb.append("{\"v\":1,\"t\":\"").append(t).append("\"")
        for ((k, v) in fields) {
            sb.append(",\"").append(k).append("\":")
            when (v) {
                null -> sb.append("null")
                is Number -> sb.append(v)
                is Boolean -> sb.append(v)
                else -> sb.append("\"").append(escape(v.toString())).append("\"")
            }
        }
        sb.append("}")
        return sb.toString()
    }

    fun escape(s: String): String =
        s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r")
}