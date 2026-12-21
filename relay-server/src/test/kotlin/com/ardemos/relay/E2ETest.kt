package com.ardemos.relay

import com.ardemos.wobblestack.engine.net.KtorWebSocketTransport
import com.ardemos.wobblestack.engine.protocol.NetMessage
import com.ardemos.wobblestack.engine.rules.BlockId
import com.ardemos.wobblestack.engine.rules.RulesConfig
import com.ardemos.wobblestack.engine.session.OnlineSession
import com.ardemos.wobblestack.engine.stability.MoveResult
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.server.cio.CIO as CioEngine
import io.ktor.server.engine.embeddedServer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * End to end: two [OnlineSession]s over [KtorWebSocketTransport] against a real relay
 * server (CIO on a loopback port) play a scripted game and reach the same result.
 */
class E2ETest {
    @Test
    fun twoSessionsOverWebSocketPlayToTheSameResult() = runBlocking {
        // Start a real relay on an ephemeral port.
        val server = embeddedServer(CioEngine, port = 0) { relayModule() }
        server.start(wait = false)
        val port = server.engine.resolvedConnectors().first().port
        val url = "ws://127.0.0.1:$port${Relay.PATH}"
        val clientA = HttpClient(CIO) { install(io.ktor.client.plugins.websocket.WebSockets) }
        val clientB = HttpClient(CIO) { install(io.ktor.client.plugins.websocket.WebSockets) }
        try {
            val ta = KtorWebSocketTransport(clientA, url)
            val tb = KtorWebSocketTransport(clientB, url)
            ta.connect()
            tb.connect()
            // Pair through the relay: A creates, B joins.
            ta.send(NetMessage.Hello(clientId = "a", name = "Alice"))
            tb.send(NetMessage.Hello(clientId = "b", name = "Bob"))
            ta.send(NetMessage.CreateRoom())
            val created = withTimeout(5_000) {
                ta.incoming.first { it is NetMessage.RoomCreated } as NetMessage.RoomCreated
            }
            val code = created.code
            assertTrue("got a room code: $code", code.isNotEmpty())
            tb.send(NetMessage.JoinRoom(code = code))
            val joinedA = withTimeout(5_000) {
                ta.incoming.first { it is NetMessage.RoomJoined } as NetMessage.RoomJoined
            }
            val joinedB = withTimeout(5_000) {
                tb.incoming.first { it is NetMessage.RoomJoined } as NetMessage.RoomJoined
            }
            assertEquals(0, joinedA.seat)
            assertEquals(1, joinedB.seat)

            val sessionA = OnlineSession(ta, com.ardemos.core.logic.SystemTimeSource(), RulesConfig.DEFAULT, this)
            val sessionB = OnlineSession(tb, com.ardemos.core.logic.SystemTimeSource(), RulesConfig.DEFAULT, this)
            val pumpA = launch(Dispatchers.Default) { sessionA.pump() }
            val pumpB = launch(Dispatchers.Default) { sessionB.pump() }
            sessionA.startAsHost(seed = 2024L, firstSeat = 0)
            sessionB.join()
            withTimeout(5_000) {
                while (sessionA.state != OnlineSession.State.IN_GAME || sessionB.state != OnlineSession.State.IN_GAME) {
                    kotlinx.coroutines.delay(20)
                }
            }
            // Scripted game: pull from low levels, place on the top, until collapse.
            // After each move, let the peer's pump catch up before the next turn.
            var guard = 0
            while (guard++ < 60) {
                val g = sessionA.game ?: break
                if (g.state.collapsed) break
                val seat = g.currentSeat
                val pull = if (g.legalPulls().any { it.slot == 1 }) BlockId((g.moveIndex / 2) % 8, 1) else g.legalPulls().first()
                val mover = if (seat == 0) sessionA else sessionB
                val r = mover.pull(pull, 0.5)
                kotlinx.coroutines.delay(30)
                if (r is MoveResult.Collapsed) break
                if (r is MoveResult.Rejected) break
                val slot = mover.game?.legalSlots()?.first() ?: break
                val r2 = mover.place(slot, 0.5)
                kotlinx.coroutines.delay(30)
                if (r2 is MoveResult.Collapsed) break
            }
            // Let any final frames settle.
            kotlinx.coroutines.delay(100)
            // Both engines agree.
            val ga = sessionA.game
            val gb = sessionB.game
            assertTrue(ga != null && gb != null)
            assertEquals(ga!!.stateHash(), gb!!.stateHash())
            assertEquals(ga.state.collapsed, gb.state.collapsed)
            assertEquals(ga.state.loserSeat, gb.state.loserSeat)
            pumpA.cancel()
            pumpB.cancel()
            ta.close()
            tb.close()
        } finally {
            clientA.close()
            clientB.close()
            server.stop(100, 200)
        }
    }

    private suspend fun <T> firstMatching(flow: kotlinx.coroutines.flow.Flow<T>, predicate: (T) -> Boolean): T {
        var result: T? = null
        withTimeout(5_000) {
            flow.collect {
                if (predicate(it) && result == null) {
                    result = it
                    return@collect
                }
            }
        }
        @Suppress("UNCHECKED_CAST")
        return result as T
    }
}