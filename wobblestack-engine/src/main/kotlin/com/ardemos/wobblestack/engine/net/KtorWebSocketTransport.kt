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
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Thrown by [KtorWebSocketTransport.send] once the socket is closed. */
class TransportClosedException(message: String) : Exception(message)

/**
 * [GameTransport] over a Ktor WebSocket. The [HttpClient] is injected (OkHttp on Android,
 * CIO in JVM tests); configure it with `install(WebSockets) { maxFrameSize = 64 * 1024 }` so a
 * hostile peer cannot push huge frames to the phone.
 *
 * Call [connect] once, then use [send] and [incoming]. Frames that cannot be decoded are
 * skipped. [incoming] completes normally when the socket closes; the cause is in [connection].
 * [send] throws [TransportClosedException] after close, so callers never lose a move silently.
 * The reader runs in a child of [parentScope] (default: its own scope) and is cancelled by [close].
 */
class KtorWebSocketTransport(
    private val client: HttpClient,
    private val url: String,
    parentScope: CoroutineScope? = null,
) : GameTransport {
    sealed class ConnectionState {
        data object Connecting : ConnectionState()
        data object Open : ConnectionState()
        data class Closed(val cause: String?) : ConnectionState()
    }

    private val scope: CoroutineScope = parentScope?.let { CoroutineScope(it.coroutineContext + SupervisorJob(it.coroutineContext[Job])) }
        ?: CoroutineScope(Dispatchers.Default + SupervisorJob())
    private var session: DefaultClientWebSocketSession? = null
    private var readerJob: Job? = null
    private val incomingChannel = Channel<NetMessage>(Channel.UNLIMITED)
    private val sendMutex = Mutex()
    private val _connection = MutableStateFlow<ConnectionState>(ConnectionState.Connecting)

    /** Connection status for the UI. */
    val connection: StateFlow<ConnectionState> = _connection.asStateFlow()

    override val incoming: Flow<NetMessage> = incomingChannel.receiveAsFlow()

    /** Open the socket and start pumping frames into [incoming]. Call once. Throws if it cannot connect. */
    suspend fun connect() {
        val s = try {
            client.webSocketSession(urlString = url)
        } catch (e: Exception) {
            markClosed(e.message ?: "could not connect")
            throw e
        }
        session = s
        _connection.value = ConnectionState.Open
        readerJob = scope.launch {
            var cause: String? = null
            try {
                for (frame in s.incoming) {
                    when (frame) {
                        is Frame.Text -> try {
                            incomingChannel.trySend(decodeMessage(frame.readText()))
                        } catch (_: ProtocolException) {
                            // Skip undecodable frames; the peer's error frame explains.
                        }
                        is Frame.Close -> break
                        else -> {}
                    }
                }
            } catch (e: Exception) {
                cause = e.message ?: e::class.simpleName
            } finally {
                markClosed(cause)
            }
        }
    }

    override suspend fun send(message: NetMessage) {
        val s = session
        if (s == null || _connection.value is ConnectionState.Closed) throw TransportClosedException("not connected")
        sendMutex.withLock {
            try {
                s.send(Frame.Text(encodeMessage(message)))
            } catch (e: Exception) {
                markClosed(e.message ?: "send failed")
                throw TransportClosedException(e.message ?: "send failed")
            }
        }
    }

    override suspend fun close() {
        if (_connection.value is ConnectionState.Closed) return
        try { session?.close(CloseReason(CloseReason.Codes.NORMAL, "bye")) } catch (_: Exception) {}
        readerJob?.cancel()
        markClosed(null)
    }

    private fun markClosed(cause: String?) {
        if (_connection.value !is ConnectionState.Closed) _connection.value = ConnectionState.Closed(cause)
        incomingChannel.close()
    }
}
