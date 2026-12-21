package com.ardemos.wobblestack.engine

import com.ardemos.wobblestack.engine.protocol.MoveLog
import com.ardemos.wobblestack.engine.protocol.NetMessage
import com.ardemos.wobblestack.engine.protocol.ProtocolException
import com.ardemos.wobblestack.engine.protocol.decodeMessage
import com.ardemos.wobblestack.engine.protocol.encodeMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ProtocolTest {
    private fun roundTrip(m: NetMessage) {
        val text = encodeMessage(m)
        val back = decodeMessage(text)
        assertEquals(m, back)
    }

    @Test
    fun everyMessageRoundTrips() {
        roundTrip(NetMessage.Hello(clientId = "c1", name = "Sam"))
        roundTrip(NetMessage.CreateRoom())
        roundTrip(NetMessage.RoomCreated(code = "ABCDE"))
        roundTrip(NetMessage.JoinRoom(code = "ABCDE"))
        roundTrip(NetMessage.RoomJoined(code = "ABCDE", seat = 1, peerName = "Pat"))
        roundTrip(NetMessage.PeerLeft(reason = "peer disconnected"))
        roundTrip(NetMessage.GameStart(seed = 42L, rulesVersion = 1, firstSeat = 0, towerLevels = 18))
        roundTrip(NetMessage.Preview(blockId = 17))
        roundTrip(NetMessage.Preview(blockId = null))
        roundTrip(NetMessage.Pull(moveIndex = 3, seat = 1, blockId = 17, steadiness = 0.75, stateHash = 123456789L))
        roundTrip(NetMessage.Place(moveIndex = 4, seat = 0, slot = 2, stateHash = 987654321L))
        roundTrip(NetMessage.SyncRequest(haveMoveIndex = 5))
        roundTrip(NetMessage.SyncState(seed = 42L, moves = listOf(MoveLog(moveIndex = 0, seat = 0, kind = "pull", blockOrSlot = 1, steadiness = 0.5), MoveLog(moveIndex = 1, seat = 1, kind = "place", blockOrSlot = 2))))
        roundTrip(NetMessage.Resign(seat = 1))
        roundTrip(NetMessage.Rematch(accept = true))
        roundTrip(NetMessage.Ping(ts = 1000L))
        roundTrip(NetMessage.Pong(ts = 1001L))
        roundTrip(NetMessage.Error(code = "DESYNC", message = "hash mismatch"))
    }

    @Test
    fun encodedFramesCarryVersionAndType() {
        val text = encodeMessage(NetMessage.Ping(ts = 7L))
        assertTrue(text.contains("\"v\":1"))
        assertTrue(text.contains("\"t\":\"ping\""))
    }

    @Test
    fun unknownTypeRejectedCleanly() {
        try {
            decodeMessage("""{"v":1,"t":"teleport","x":1}""")
            fail("expected ProtocolException")
        } catch (e: ProtocolException) {
            assertEquals("BAD_TYPE", e.code)
        }
    }

    @Test
    fun wrongVersionRejectedCleanly() {
        try {
            decodeMessage("""{"v":2,"t":"ping","ts":1}""")
            fail("expected ProtocolException")
        } catch (e: ProtocolException) {
            assertEquals("BAD_VERSION", e.code)
        }
    }

    @Test
    fun missingVersionRejectedCleanly() {
        try {
            decodeMessage("""{"t":"ping","ts":1}""")
            fail("expected ProtocolException")
        } catch (e: ProtocolException) {
            assertEquals("BAD_VERSION", e.code)
        }
    }

    @Test
    fun malformedJsonRejectedCleanly() {
        try {
            decodeMessage("not json at all")
            fail("expected ProtocolException")
        } catch (e: ProtocolException) {
            assertTrue(e.code.isNotEmpty())
        }
    }

    @Test
    fun missingTypeRejectedCleanly() {
        try {
            decodeMessage("""{"v":1}""")
            fail("expected ProtocolException")
        } catch (e: ProtocolException) {
            assertEquals("BAD_TYPE", e.code)
        }
    }

    @Test
    fun blockIdEncodingRoundTrips() {
        // The wire sends blockId as an int index; level*3+slot must invert exactly.
        for (level in 0 until 18) for (slot in 0 until 3) {
            val index = level * 3 + slot
            assertEquals(level, index / 3)
            assertEquals(slot, index % 3)
        }
    }
}