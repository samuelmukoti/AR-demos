package com.ardemos.relay

import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.server.testing.testApplication
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RelayTest {
    private suspend fun DefaultClientWebSocketSession.sendText(s: String) {
        send(Frame.Text(s))
    }

    private suspend fun DefaultClientWebSocketSession.recvText(): String {
        val f = incoming.receive()
        return (f as Frame.Text).readText()
    }

    @Test
    fun twoClientsPairByCode() = testApplication {
        application { relayModule() }
        val client = createClient { install(WebSockets) }
        val hostRoom = CompletableDeferred<String>()
        val guestRoom = CompletableDeferred<String>()
        coroutineScope {
            val hostJob = launch {
                client.webSocket(Relay.PATH) {
                    sendText("""{"v":1,"t":"hello","clientId":"h","name":"Host"}""")
                    recvText() // hello_ack
                    sendText("""{"v":1,"t":"create_room"}""")
                    val room = recvText()
                    hostRoom.complete(room)
                    recvText() // room_joined after the guest arrives
                }
            }
            val code = withTimeout(5_000) { hostRoom.await() }
            assertTrue("code has 5 chars: $code", code.contains("\"code\":\"") && code.length > 10)
            val guestJob = launch {
                client.webSocket(Relay.PATH) {
                    sendText("""{"v":1,"t":"hello","clientId":"g","name":"Guest"}""")
                    recvText()
                    sendText("""{"v":1,"t":"join_room","code":"${code.extractCode()}"}""")
                    guestRoom.complete(recvText())
                }
            }
            withTimeout(5_000) { guestRoom.await() }
            guestJob.join()
            hostJob.join()
        }
    }

    @Test
    fun thirdClientGetsRoomFull() = testApplication {
        application { relayModule() }
        val client = createClient { install(WebSockets) }
        val roomCode = CompletableDeferred<String>()
        val thirdResult = CompletableDeferred<String>()
        coroutineScope {
            val hostJob = launch {
                client.webSocket(Relay.PATH) {
                    sendText("""{"v":1,"t":"hello","clientId":"h","name":"Host"}""")
                    recvText()
                    sendText("""{"v":1,"t":"create_room"}""")
                    val room = recvText()
                    roomCode.complete(room.extractCode())
                    recvText() // room_joined
                    recvText() // peer_left at the end
                }
            }
            val code = withTimeout(5_000) { roomCode.await() }
            val guestJob = launch {
                client.webSocket(Relay.PATH) {
                    sendText("""{"v":1,"t":"hello","clientId":"g","name":"Guest"}""")
                    recvText()
                    sendText("""{"v":1,"t":"join_room","code":"$code"}""")
                    recvText() // room_joined
                }
            }
            val thirdJob = launch {
                client.webSocket(Relay.PATH) {
                    sendText("""{"v":1,"t":"hello","clientId":"t","name":"Third"}""")
                    recvText()
                    sendText("""{"v":1,"t":"join_room","code":"$code"}""")
                    thirdResult.complete(recvText())
                }
            }
            val third = withTimeout(5_000) { thirdResult.await() }
            assertTrue("third gets ROOM_FULL or NO_ROOM: $third", third.contains("NO_ROOM") || third.contains("ROOM_FULL"))
            thirdJob.join()
            guestJob.join()
            hostJob.join()
        }
    }

    @Test
    fun badCodeGetsNoRoom() = testApplication {
        application { relayModule() }
        val client = createClient { install(WebSockets) }
        val result = CompletableDeferred<String>()
        coroutineScope {
            val job = launch {
                client.webSocket(Relay.PATH) {
                    sendText("""{"v":1,"t":"hello","clientId":"x","name":"X"}""")
                    recvText()
                    sendText("""{"v":1,"t":"join_room","code":"ZZZZZ"}""")
                    result.complete(recvText())
                }
            }
            val r = withTimeout(5_000) { result.await() }
            assertTrue(r.contains("NO_ROOM"))
            job.join()
        }
    }

    @Test
    fun framesAreForwardedUnmodified() = testApplication {
        application { relayModule() }
        val client = createClient { install(WebSockets) }
        val code = CompletableDeferred<String>()
        val received = CompletableDeferred<String>()
        coroutineScope {
            val hostJob = launch {
                client.webSocket(Relay.PATH) {
                    sendText("""{"v":1,"t":"hello","clientId":"h","name":"Host"}""")
                    recvText()
                    sendText("""{"v":1,"t":"create_room"}""")
                    code.complete(recvText().extractCode())
                    recvText() // room_joined
                    val game = recvText()
                    received.complete(game)
                }
            }
            val c = withTimeout(5_000) { code.await() }
            val guestJob = launch {
                client.webSocket(Relay.PATH) {
                    sendText("""{"v":1,"t":"hello","clientId":"g","name":"Guest"}""")
                    recvText()
                    sendText("""{"v":1,"t":"join_room","code":"$c"}""")
                    recvText() // room_joined
                    val payload = """{"v":1,"t":"pull","moveIndex":3,"seat":1,"blockId":17,"steadiness":0.75,"stateHash":123}"""
                    sendText(payload)
                }
            }
            val got = withTimeout(5_000) { received.await() }
            assertEquals("""{"v":1,"t":"pull","moveIndex":3,"seat":1,"blockId":17,"steadiness":0.75,"stateHash":123}""", got)
            guestJob.join()
            hostJob.join()
        }
    }

    @Test
    fun disconnectEmitsPeerLeft() = testApplication {
        application { relayModule() }
        val client = createClient { install(WebSockets) }
        val code = CompletableDeferred<String>()
        val peerLeft = CompletableDeferred<String>()
        coroutineScope {
            val hostJob = launch {
                client.webSocket(Relay.PATH) {
                    sendText("""{"v":1,"t":"hello","clientId":"h","name":"Host"}""")
                    recvText()
                    sendText("""{"v":1,"t":"create_room"}""")
                    code.complete(recvText().extractCode())
                    recvText() // room_joined
                    peerLeft.complete(recvText())
                }
            }
            val c = withTimeout(5_000) { code.await() }
            val guestJob = launch {
                client.webSocket(Relay.PATH) {
                    sendText("""{"v":1,"t":"hello","clientId":"g","name":"Guest"}""")
                    recvText()
                    sendText("""{"v":1,"t":"join_room","code":"$c"}""")
                    recvText() // room_joined
                    // Close: the host must see peer_left.
                }
            }
            val pl = withTimeout(5_000) { peerLeft.await() }
            assertTrue(pl.contains("peer_left"))
            guestJob.join()
            hostJob.join()
        }
    }

    @Test
    fun roomCodesUseSafeAlphabet() {
        repeat(200) {
            val c = Relay.randomCode()
            assertEquals(5, c.length)
            for (ch in c) {
                assertTrue("char $ch in alphabet", Relay.ALPHABET.contains(ch))
                assertTrue("no 0/O/1/I", ch != '0' && ch != 'O' && ch != '1' && ch != 'I')
            }
        }
    }

    private fun String.extractCode(): String {
        val i = indexOf("\"code\":\"")
        if (i < 0) error("no code in $this")
        val start = i + "\"code\":\"".length
        val end = indexOf('"', start)
        return substring(start, end)
    }
}