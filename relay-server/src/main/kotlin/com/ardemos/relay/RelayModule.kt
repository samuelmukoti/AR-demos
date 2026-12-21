package com.ardemos.relay

import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.routing.Route
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * The relay Ktor module: one WebSocket endpoint at [Relay.PATH] (`/v1`). Each connection
 * gets a [RelayState.Client]; its outbox is drained back to the socket while inbound text
 * frames are routed through the shared [RelayState].
 */
fun Application.relayModule(state: RelayState = RelayState()): Unit {
    install(WebSockets)
    routing {
        webSocket(Relay.PATH) {
            val client = state.newClient()
            val sender = launchSendLoop(this, client)
            try {
                for (frame in incoming) {
                    if (frame is Frame.Text) {
                        state.onFrame(client, frame.readText())
                    }
                }
            } finally {
                sender.cancel()
                state.onDisconnect(client)
                client.outbox.close()
            }
        }
    }
}

private fun CoroutineScope.launchSendLoop(
    session: io.ktor.server.websocket.DefaultWebSocketServerSession,
    client: RelayState.Client,
): Job = launch(Dispatchers.Default) {
    for (text in client.outbox) {
        try {
            session.send(Frame.Text(text))
        } catch (_: Exception) {
            break
        }
    }
}