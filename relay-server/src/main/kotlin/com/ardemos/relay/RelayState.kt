package com.ardemos.relay

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random
import kotlin.random.asKotlinRandom

/** Room-code alphabet: no 0/O/1/I so codes can be read aloud. */
object Relay {
    const val ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
    const val CODE_LENGTH = 5
    const val PATH = "/v1"

    /** Largest frame accepted (the biggest legit frame, a full sync_state, is ~8 KiB). */
    const val MAX_FRAME_BYTES = 16 * 1024L
    /** Frames queued per client before it is dropped as a slow consumer. */
    const val OUTBOX_CAPACITY = 64
    const val MAX_ROOMS = 5_000
    const val MAX_CONNECTIONS_PER_HOST = 8
    /** Failed join attempts before the socket is closed (code guessing). */
    const val MAX_FAILED_JOINS = 5
    const val UNPAIRED_ROOM_TTL_MS = 10 * 60_000L
    const val SILENT_ROOM_TTL_MS = 2 * 60_000L

    /** Frame types only the relay may send; clients cannot forge them to their peer. */
    val RELAY_ONLY = setOf("room_created", "room_joined", "peer_left", "hello_ack")

    fun randomCode(random: Random = Random.Default): String =
        (1..CODE_LENGTH).map { ALPHABET[random.nextInt(ALPHABET.length)] }.joinToString("")
}

/**
 * The relay state: rooms keyed by 5-char code, each holding at most a host and a guest.
 * Pure state machine; the Ktor layer feeds it frames and drains its outbound queues.
 * Thread-safe: every mutation goes through [mutex]. Bounded: outboxes, rooms, join attempts.
 */
class RelayState(
    private val random: Random = SecureRandom().asKotlinRandom(),
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val mutex = Mutex()

    class Client(val id: Long) {
        val outbox = Channel<String>(Relay.OUTBOX_CAPACITY)
        var name: String = ""
        var room: Room? = null
        var failedJoins = 0

        /** Called (outside the lock) when the client must be disconnected. Set by the Ktor layer. */
        @Volatile var onKick: ((String) -> Unit)? = null

        @Volatile var closed = false

        /** Queue a frame; a full outbox means the client stopped reading: kick it. */
        fun offer(text: String) {
            if (outbox.trySend(text).isFailure && !closed) onKick?.invoke("slow consumer")
        }
    }

    class Room(val code: String, val createdAt: Long) {
        var host: Client? = null
        var guest: Client? = null
        var lastActivity: Long = createdAt
        val isFull: Boolean get() = host != null && guest != null

        fun peerOf(c: Client): Client? = when (c) {
            host -> guest
            guest -> host
            else -> null
        }
    }

    private val rooms = ConcurrentHashMap<String, Room>()
    private val nextId = AtomicLong(0)

    fun newClient(): Client = Client(nextId.getAndIncrement())

    private fun encode(t: String, vararg fields: Pair<String, Any?>): String = RelayCodec.encode(t, *fields)

    /** A client connected. Call once. */
    suspend fun onConnect(client: Client) {}

    /**
     * Route one text frame from [client]. Returns after queueing any replies.
     * Parses only hello / create_room / join_room; everything else is forwarded
     * byte-for-byte to the peer (relay-only types are dropped, never forwarded).
     */
    suspend fun onFrame(client: Client, text: String) {
        var kick: String? = null
        mutex.withLock {
            val (t, fields) = RelayCodec.parse(text)
            client.room?.lastActivity = now()
            when (t) {
                "hello" -> {
                    val v = RelayCodec.scanInt(text, "v")
                    if (v != null && v != 1) {
                        client.offer(encode("error", "code" to "BAD_VERSION", "message" to "Update the app: this relay speaks protocol 1"))
                        kick = "bad version"
                        return@withLock
                    }
                    client.name = (fields["name"]?.toString() ?: "").take(40)
                    client.offer(encode("hello_ack", "clientId" to fields["clientId"]))
                }
                "create_room" -> {
                    if (client.room != null) {
                        client.offer(encode("error", "code" to "ALREADY_IN_ROOM", "message" to "already in a room"))
                        return@withLock
                    }
                    if (rooms.size >= Relay.MAX_ROOMS) {
                        client.offer(encode("error", "code" to "SERVER_FULL", "message" to "relay is full, try again later"))
                        return@withLock
                    }
                    var code = Relay.randomCode(random)
                    while (rooms.containsKey(code)) code = Relay.randomCode(random)
                    val room = Room(code, now())
                    room.host = client
                    client.room = room
                    rooms[code] = room
                    client.offer(encode("room_created", "code" to code))
                }
                "join_room" -> {
                    if (client.room != null) {
                        client.offer(encode("error", "code" to "ALREADY_IN_ROOM", "message" to "already in a room"))
                        return@withLock
                    }
                    val code = fields["code"]?.toString()?.uppercase()
                    val room = code?.let { rooms[it] }
                    val error = when {
                        code.isNullOrBlank() -> "NO_ROOM" to "missing code"
                        room == null -> "NO_ROOM" to "no room $code"
                        room.isFull -> "ROOM_FULL" to "room $code is full"
                        room.host == null -> "NO_ROOM" to "host left"
                        else -> null
                    }
                    if (error != null) {
                        client.offer(encode("error", "code" to error.first, "message" to error.second))
                        if (++client.failedJoins >= Relay.MAX_FAILED_JOINS) kick = "too many failed joins"
                        return@withLock
                    }
                    room!!.guest = client
                    client.room = room
                    room.lastActivity = now()
                    val host = room.host!!
                    client.offer(encode("room_joined", "code" to code, "seat" to 1, "peerName" to host.name))
                    host.offer(encode("room_joined", "code" to code, "seat" to 0, "peerName" to client.name))
                }
                in Relay.RELAY_ONLY -> {} // forged lobby frame from a client: drop it
                else -> {
                    val peer = client.room?.peerOf(client)
                    if (peer == null) client.offer(encode("error", "code" to "NO_ROOM", "message" to "not in a room"))
                    else peer.offer(text)
                }
            }
        }
        kick?.let { reason -> client.onKick?.invoke(reason) }
    }

    /** A client disconnected: evict it from its room and tell the peer. No host-less rooms. */
    suspend fun onDisconnect(client: Client) = mutex.withLock {
        client.closed = true
        val room = client.room ?: return@withLock
        client.room = null
        val peer = room.peerOf(client)
        if (room.host === client) {
            // The host left: close the room so strangers cannot join the remaining guest.
            room.host = null
            rooms.remove(room.code, room)
            room.guest?.room = null
            room.guest = null
        }
        if (room.guest === client) room.guest = null
        if (room.host == null && room.guest == null) rooms.remove(room.code, room)
        peer?.offer(encode("peer_left", "reason" to "peer disconnected"))
    }

    /**
     * Remove rooms that never paired within [Relay.UNPAIRED_ROOM_TTL_MS] or went silent for
     * [Relay.SILENT_ROOM_TTL_MS], kicking their clients. Returns the evicted codes.
     */
    suspend fun evictIdle(): List<String> {
        val kicks = mutableListOf<Client>()
        val evicted = mutableListOf<String>()
        mutex.withLock {
            val t = now()
            for (room in rooms.values.toList()) {
                val stale = (!room.isFull && t - room.createdAt > Relay.UNPAIRED_ROOM_TTL_MS) ||
                    (t - room.lastActivity > Relay.SILENT_ROOM_TTL_MS)
                if (stale) {
                    rooms.remove(room.code, room)
                    evicted += room.code
                    listOfNotNull(room.host, room.guest).forEach { it.room = null; kicks += it }
                }
            }
        }
        kicks.forEach { it.onKick?.invoke("idle") }
        return evicted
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

    /** Reads an integer field (e.g. "v"), or null. */
    fun scanInt(json: String, key: String): Int? {
        val pat = "\"$key\""
        val i = json.indexOf(pat)
        if (i < 0) return null
        var j = i + pat.length
        while (j < json.length && (json[j] == ':' || json[j] == ' ')) j++
        val start = j
        while (j < json.length && (json[j].isDigit() || json[j] == '-')) j++
        return json.substring(start, j).toIntOrNull()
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