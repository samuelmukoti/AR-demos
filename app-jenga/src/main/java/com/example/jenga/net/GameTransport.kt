package com.example.jenga.net

/**
 * Transport-agnostic protocol for online Jenga play.
 * MVP ships a local loopback implementation; swap in WebSocket/Firebase later.
 */
sealed class NetMessage {
    data class JoinRoom(val roomId: String, val playerName: String) : NetMessage()
    data class RoomJoined(val roomId: String, val youArePlayer2: Boolean) : NetMessage()
    data class Move(val blockId: Int, val slot: Int?) : NetMessage()
    data class Chat(val text: String) : NetMessage()
    object PeerLeft : NetMessage()
}

interface GameTransport {
    suspend fun connect(roomId: String): Result<Unit>
    suspend fun send(message: NetMessage): Result<Unit>
    fun receive(): kotlinx.coroutines.flow.Flow<NetMessage>
    fun disconnect()
}

/**
 * Loopback transport for testing the online flow without a server.
 * Echoes moves back so the game loop can be exercised offline.
 */
class LoopbackTransport : GameTransport {
    private val channel = kotlinx.coroutines.channels.Channel<NetMessage>(Channel.UNLIMITED)

    override suspend fun connect(roomId: String): Result<Unit> {
        channel.trySend(NetMessage.RoomJoined(roomId, youArePlayer2 = false))
        return Result.success(Unit)
    }

    override suspend fun send(message: NetMessage): Result<Unit> {
        // Echo back as if the peer received and mirrored it.
        when (message) {
            is NetMessage.Move -> channel.trySend(message)
            else -> channel.trySend(message)
        }
        return Result.success(Unit)
    }

    override fun receive(): kotlinx.coroutines.flow.Flow<NetMessage> = channel.receiveAsFlow()

    override fun disconnect() {
        channel.close()
    }
}

private fun kotlinx.coroutines.channels.Channel<NetMessage>.receiveAsFlow() =
    kotlinx.coroutines.flow.flow {
        for (msg in this@receiveAsFlow) emit(msg)
    }