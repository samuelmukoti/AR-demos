package com.ardemos.wobblestack.engine.transport

import com.ardemos.wobblestack.engine.protocol.NetMessage
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.receiveAsFlow

/**
 * A bidirectional message channel between two game sessions. Implementations:
 * [InMemoryTransportPair] for tests, `KtorWebSocketTransport` for the relay, and a
 * Nearby Connections stub slot for a future offline mode.
 */
interface GameTransport {
    /** Frames arriving from the peer. */
    val incoming: Flow<NetMessage>

    /** Send one frame to the peer. */
    suspend fun send(message: NetMessage)

    /** Close the channel; the peer sees its [incoming] complete. */
    suspend fun close()
}

/**
 * Two linked in-memory transports for tests and single-process play. Messages sent on one
 * side appear on the other; closing either side completes both [incoming] flows.
 */
class InMemoryTransportPair private constructor(
    private val aToB: Channel<NetMessage>,
    private val bToA: Channel<NetMessage>,
) {
    val alice: GameTransport = object : GameTransport {
        override val incoming: Flow<NetMessage> = bToA.receiveAsFlow()
        override suspend fun send(message: NetMessage) {
            aToB.send(message)
        }

        override suspend fun close() {
            aToB.close()
            bToA.close()
        }
    }

    val bob: GameTransport = object : GameTransport {
        override val incoming: Flow<NetMessage> = aToB.receiveAsFlow()
        override suspend fun send(message: NetMessage) {
            bToA.send(message)
        }

        override suspend fun close() {
            aToB.close()
            bToA.close()
        }
    }

    companion object {
        fun create(): InMemoryTransportPair =
            InMemoryTransportPair(Channel(Channel.UNLIMITED), Channel(Channel.UNLIMITED))
    }
}

/** A transport that silently drops everything: simulates a dropped connection in tests. */
class NullTransport : GameTransport {
    override val incoming: Flow<NetMessage> = object : Flow<NetMessage> {
        override suspend fun collect(collector: FlowCollector<NetMessage>): Nothing {
            kotlinx.coroutines.awaitCancellation()
        }
    }

    override suspend fun send(message: NetMessage) {}
    override suspend fun close() {}
}