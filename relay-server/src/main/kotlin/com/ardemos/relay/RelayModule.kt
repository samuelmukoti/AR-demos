package com.ardemos.relay

import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.plugins.origin
import io.ktor.server.routing.routing
import io.ktor.server.websocket.DefaultWebSocketServerSession
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.pingPeriod
import io.ktor.server.websocket.timeout
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.seconds

/**
 * The relay Ktor module: one WebSocket endpoint at [Relay.PATH] (`/v1`). Each connection
 * gets a [RelayState.Client]; its bounded outbox is drained back to the socket while inbound
 * text frames are routed through the shared [RelayState].
 *
 * Hardened for public hosting: frame size limit, WebSocket ping + timeout (half-open sockets
 * are dropped), per-host connection cap, slow consumers kicked, idle rooms evicted.
 */
fun Application.relayModule(state: RelayState = RelayState(), evictEveryMs: Long = 30_000L): Unit {
    install(WebSockets) {
        maxFrameSize = Relay.MAX_FRAME_BYTES
        pingPeriod = 15.seconds
        timeout = 30.seconds
    }
    val perHost = ConcurrentHashMap<String, AtomicInteger>()
    launch {
        while (isActive) {
            delay(evictEveryMs)
            runCatching { state.evictIdle() }
        }
    }
    routing {
        webSocket(Relay.PATH) {
            val host = call.request.origin.remoteHost
            val count = perHost.computeIfAbsent(host) { AtomicInteger() }
            if (count.incrementAndGet() > Relay.MAX_CONNECTIONS_PER_HOST) {
                count.decrementAndGet()
                close(CloseReason(CloseReason.Codes.TRY_AGAIN_LATER, "too many connections"))
                return@webSocket
            }
            val client = state.newClient()
            val session = this
            client.onKick = { reason ->
                session.launch { runCatching { session.close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, reason)) } }
            }
            val sender = launchSendLoop(this, client)
            try {
                for (frame in incoming) {
                    if (frame is Frame.Text) state.onFrame(client, frame.readText())
                }
            } catch (_: Exception) {
                // Oversized frame, timeout or network error: fall through to cleanup.
            } finally {
                sender.cancel()
                state.onDisconnect(client)
                client.outbox.close()
                if (count.decrementAndGet() <= 0) perHost.remove(host, count)
            }
        }
    }
}

private fun CoroutineScope.launchSendLoop(session: DefaultWebSocketServerSession, client: RelayState.Client): Job =
    launch(Dispatchers.Default) {
        for (text in client.outbox) {
            try {
                session.send(Frame.Text(text))
            } catch (_: Exception) {
                break
            }
        }
    }
