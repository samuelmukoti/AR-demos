package com.ardemos.relay

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Direct tests of the relay state machine (review C: B2, M6, M7, m4, m5). */
class RelayStateTest {
    private var clock = 0L
    private val state = RelayState(Random(1), now = { clock })

    private fun RelayState.Client.drain(): List<String> = generateSequence { outbox.tryReceive().getOrNull() }.toList()

    private suspend fun pairUp(): Triple<RelayState.Client, RelayState.Client, String> {
        val host = state.newClient(); val guest = state.newClient()
        state.onFrame(host, """{"v":1,"t":"create_room"}""")
        val code = Regex("\"code\":\"([A-Z0-9]{5})\"").find(host.drain().single())!!.groupValues[1]
        state.onFrame(guest, """{"v":1,"t":"join_room","code":"$code"}""")
        host.drain(); guest.drain()
        return Triple(host, guest, code)
    }

    @Test
    fun thirdJoinerGetsRoomFull() = runBlocking {
        val (_, _, code) = pairUp()
        val third = state.newClient()
        state.onFrame(third, """{"v":1,"t":"join_room","code":"$code"}""")
        assertTrue(third.drain().single().contains("ROOM_FULL"))
    }

    @Test
    fun hostLeavingClosesTheRoomAndNotifiesTheGuest() = runBlocking {
        val (host, guest, code) = pairUp()
        state.onDisconnect(host)
        assertTrue(guest.drain().single().contains("peer_left"))
        assertFalse(code in state.openRooms())
        val stranger = state.newClient()
        state.onFrame(stranger, """{"v":1,"t":"join_room","code":"$code"}""") // no crash
        assertTrue(stranger.drain().single().contains("NO_ROOM"))
    }

    @Test
    fun forgedRelayFramesAreNotForwarded() = runBlocking {
        val (host, guest, _) = pairUp()
        state.onFrame(guest, """{"v":1,"t":"peer_left","reason":"fake"}""")
        state.onFrame(guest, """{"v":1,"t":"room_joined","code":"X","seat":0}""")
        assertTrue(host.drain().isEmpty())
        state.onFrame(guest, """{"v":1,"t":"pull","moveIndex":0}""")
        assertEquals(listOf("""{"v":1,"t":"pull","moveIndex":0}"""), host.drain())
    }

    @Test
    fun codeGuessingGetsKicked() = runBlocking {
        val c = state.newClient()
        var kicked: String? = null
        c.onKick = { kicked = it }
        repeat(Relay.MAX_FAILED_JOINS) { state.onFrame(c, """{"v":1,"t":"join_room","code":"ZZZZZ"}""") }
        assertEquals("too many failed joins", kicked)
    }

    @Test
    fun slowConsumerGetsKicked() = runBlocking {
        val (host, guest, _) = pairUp()
        var kicked: String? = null
        host.onKick = { kicked = it }
        repeat(Relay.OUTBOX_CAPACITY + 1) { state.onFrame(guest, """{"v":1,"t":"ping","ts":$it}""") }
        assertEquals("slow consumer", kicked)
    }

    @Test
    fun idleRoomsAreEvicted() = runBlocking {
        val lonely = state.newClient()
        var kicked: String? = null
        lonely.onKick = { kicked = it }
        state.onFrame(lonely, """{"v":1,"t":"create_room"}""")
        clock += Relay.UNPAIRED_ROOM_TTL_MS + 1
        assertEquals(1, state.evictIdle().size)
        assertEquals("idle", kicked)
        assertTrue(state.openRooms().isEmpty())
    }

    @Test
    fun wrongVersionHelloIsRefused() = runBlocking {
        val c = state.newClient()
        var kicked: String? = null
        c.onKick = { kicked = it }
        state.onFrame(c, """{"v":2,"t":"hello","clientId":"x","name":"n"}""")
        assertTrue(c.drain().single().contains("BAD_VERSION"))
        assertEquals("bad version", kicked)
    }
}
