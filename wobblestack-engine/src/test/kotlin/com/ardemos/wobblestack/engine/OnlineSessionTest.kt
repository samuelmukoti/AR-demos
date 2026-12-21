package com.ardemos.wobblestack.engine

import com.ardemos.core.logic.FakeTimeSource
import com.ardemos.wobblestack.engine.protocol.NetMessage
import com.ardemos.wobblestack.engine.rules.BlockId
import com.ardemos.wobblestack.engine.rules.RulesConfig
import com.ardemos.wobblestack.engine.rules.TowerGame
import com.ardemos.wobblestack.engine.session.OnlineSession
import com.ardemos.wobblestack.engine.session.SessionEvent
import com.ardemos.wobblestack.engine.stability.MoveResult
import com.ardemos.wobblestack.engine.transport.GameTransport
import com.ardemos.wobblestack.engine.transport.InMemoryTransportPair
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OnlineSessionTest {
    private class Harness(val seed: Long = 7L) {
        val pair = InMemoryTransportPair.create()
        val clock = FakeTimeSource(0L)
        val scope = CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined)
        lateinit var host: OnlineSession
        lateinit var guest: OnlineSession
        lateinit var hostJob: Job
        lateinit var guestJob: Job

        init {
            host = OnlineSession(pair.alice, clock, RulesConfig.DEFAULT, scope)
            guest = OnlineSession(pair.bob, clock, RulesConfig.DEFAULT, scope)
        }

        fun start() {
            hostJob = scope.launch { host.pump() }
            guestJob = scope.launch { guest.pump() }
        }

        fun collect(session: OnlineSession): MutableList<SessionEvent> {
            val out = mutableListOf<SessionEvent>()
            scope.launch { session.sessionEvents.collect { out += it } }
            return out
        }
    }

    @Test
    fun twoSessionsPlayScriptedGameToSameResult() = runBlocking {
        val h = Harness(7L)
        val hostEvents = h.collect(h.host)
        val guestEvents = h.collect(h.guest)
        h.start()
        h.host.startAsHost(seed = 7L, firstSeat = 0)
        h.guest.join()
        // Let game_start propagate.
        kotlinx.coroutines.delay(50)
        assertEquals(OnlineSession.State.IN_GAME, h.host.state)
        assertEquals(OnlineSession.State.IN_GAME, h.guest.state)
        // Seat assignment: host is seat 0 (firstSeat), guest seat 1.
        // Play a scripted game: both sides pull middles and place middles until someone falls.
        var guard = 0
        var done = false
        while (!done && guard++ < 100) {
            val g = h.host.game ?: break
            if (g.state.collapsed) {
                done = true
                break
            }
            val seat = g.currentSeat
            val pull = BlockId((g.moveIndex / 2) % 8, 1)
            val legal = g.legalPulls().any { it == pull }
            val target = if (legal) pull else g.legalPulls().first()
            val mover = if (seat == 0) h.host else h.guest
            val r = mover.pull(target, 0.5)
            if (r is MoveResult.Collapsed) {
                done = true
                break
            }
            if (r is MoveResult.Rejected) break
            val slot = (mover.game ?: continue).legalSlots().first()
            val r2 = mover.place(slot, 0.5)
            if (r2 is MoveResult.Collapsed) {
                done = true
                break
            }
        }
        // Both engines agree on the final state hash.
        val hg = h.host.game
        val gg = h.guest.game
        assertTrue("host has a game", hg != null)
        assertTrue("guest has a game", gg != null)
        assertEquals(hg!!.stateHash(), gg!!.stateHash())
        assertEquals(hg.state.collapsed, gg.state.collapsed)
        assertEquals(hg.state.loserSeat, gg.state.loserSeat)
    }

    @Test
    fun illegalMoveYieldsErrorAndNoStateChange() = runBlocking {
        val h = Harness(7L)
        h.start()
        h.host.startAsHost(seed = 7L, firstSeat = 0)
        h.guest.join()
        kotlinx.coroutines.delay(50)
        val g = h.host.game!!
        val before = g.stateHash()
        // Guest (seat 1) tries to move out of turn.
        val r = h.guest.pull(BlockId(0, 1), 0.5)
        assertTrue(r is MoveResult.Rejected)
        kotlinx.coroutines.delay(50)
        val g2 = h.host.game!!
        assertEquals(before, g2.stateHash())
        // Guest tried an illegal pull (top level).
        val top = g2.state.topLevel
        val r2 = h.host.pull(BlockId(top, 1), 0.5)
        assertTrue(r2 is MoveResult.Rejected)
        assertEquals(before, h.host.game!!.stateHash())
    }

    @Test
    fun droppedFrameHealedBySyncRequest() = runBlocking {
        // A transport that drops the second frame it sees (the first pull), after game_start.
        val pair = InMemoryTransportPair.create()
        val clock = FakeTimeSource(0L)
        val scope = CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined)
        val host = OnlineSession(pair.alice, clock, RulesConfig.DEFAULT, scope)
        val guest = OnlineSession(DroppingTransport(pair.bob, dropIndex = 2), clock, RulesConfig.DEFAULT, scope)
        scope.launch { host.pump() }
        scope.launch { guest.pump() }
        host.startAsHost(seed = 7L, firstSeat = 0)
        guest.join()
        kotlinx.coroutines.delay(50)
        // Play one full turn from the host; the guest misses the pull frame and must heal
        // itself with sync_request/sync_state.
        val g = host.game!!
        val pull = g.legalPulls().first()
        host.pull(pull, 0.5)
        kotlinx.coroutines.delay(50)
        host.place(host.game!!.legalSlots().first(), 0.5)
        kotlinx.coroutines.delay(100)
        // After healing, both engines agree.
        assertEquals(host.game!!.stateHash(), guest.game!!.stateHash())
    }

    @Test
    fun thirtySecondsOfSilenceForfeits() = runBlocking {
        val pair = InMemoryTransportPair.create()
        val clock = FakeTimeSource(0L)
        val scope = CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined)
        val host = OnlineSession(pair.alice, clock, RulesConfig.DEFAULT, scope)
        val guest = OnlineSession(pair.bob, clock, RulesConfig.DEFAULT, scope)
        val guestEvents = mutableListOf<SessionEvent>()
        scope.launch { guest.sessionEvents.collect { guestEvents += it } }
        scope.launch { host.pump() }
        scope.launch { guest.pump() }
        host.startAsHost(seed = 7L, firstSeat = 0)
        guest.join()
        kotlinx.coroutines.delay(50)
        // Silence: advance the clock past the forfeit timeout without any frames.
        clock.advance(RulesConfig.DEFAULT.forfeitMillis + 1_000)
        kotlinx.coroutines.delay(1_500)
        assertTrue(
            "expected a peer-left/forfeit event, got $guestEvents",
            guestEvents.any { it is SessionEvent.PeerLeft },
        )
    }

    @Test
    fun resignEndsGame() = runBlocking {
        val h = Harness(7L)
        h.start()
        h.host.startAsHost(seed = 7L, firstSeat = 0)
        h.guest.join()
        kotlinx.coroutines.delay(50)
        h.guest.resign()
        kotlinx.coroutines.delay(50)
        assertEquals(OnlineSession.State.OVER, h.guest.state)
    }

    /** Wraps a transport and silently drops the (dropIndex)-th inbound frame (1-based). */
    private class DroppingTransport(private val inner: GameTransport, private val dropIndex: Int) : GameTransport {
        private var seen = 0
        override val incoming = kotlinx.coroutines.flow.flow<NetMessage> {
            inner.incoming.collect { msg ->
                seen++
                if (seen != dropIndex) {
                    emit(msg)
                }
            }
        }

        override suspend fun send(message: NetMessage) = inner.send(message)
        override suspend fun close() = inner.close()
    }
}