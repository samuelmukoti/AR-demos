package com.ardemos.wobblestack.engine.net

import com.ardemos.wobblestack.engine.protocol.NetMessage
import com.ardemos.wobblestack.engine.protocol.ProtocolException
import com.ardemos.wobblestack.engine.protocol.decodeMessage
import com.ardemos.wobblestack.engine.protocol.encodeMessage
import com.ardemos.wobblestack.engine.transport.GameTransport
import io.ktor.client.HttpClient
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * [GameTransport] over a Ktor WebSocket. The [HttpClient] is injected (OkHttp on Android,
 * CIO in JVM tests); this module never constructs one itself. Frames are JSON text;
 * undecodable frames are skipped rather than killing the session.
 *
 * Call [connect] once (it opens the socket and starts reading), then use [send] and
 * [incoming] as usual. [close] closes the socket.
 */
class KtorWebSocketTransport(
    private val client: HttpClient,
    private val url: String,
) : GameTransport {
    private lateinit var session: DefaultClientWebSocketSession
    private val incomingChannel = Channel<NetMessage>(Channel.UNLIMITED)
    private val sendMutex = Mutex()

    @Volatile
    private var closed = false

    override val incoming: Flow<NetMessage> = incomingChannel.receiveAsFlow()

    /** Open the socket and start pumping frames into [incoming]. Call once. */
    suspend fun connect() {
        session = client.webSocketSession(urlString = url)
        CoroutineScope(Dispatchers.Default).launch {
            try {
                for (frame in session.incoming) {
                    if (frame is Frame.Text) {
                        val text = frame.readText()
                        try {
                            incomingChannel.trySend(decodeMessage(text))
                        } catch (_: ProtocolException) {
                            // Skip undecodable frames; the peer's error frame explains.
                        }
                    } else if (frame is Frame.Close) {
                        break
                    }
                }
            } catch (_: Exception) {
            } finally {
                closed = true
                incomingChannel.close()
            }
        }
    }

    override suspend fun send(message: NetMessage) {
        if (closed) return
        sendMutex.withLock {
            try {
                session.send(Frame.Text(encodeMessage(message)))
            } catch (e: Exception) {
                closed = true
                incomingChannel.close(e)
            }
        }
    }

    override suspend fun close() {
        if (closed) return
        closed = true
        try {
            session.outgoing.close()
        } catch (_: Exception) {
        }
        incomingChannel.close()
    }
}