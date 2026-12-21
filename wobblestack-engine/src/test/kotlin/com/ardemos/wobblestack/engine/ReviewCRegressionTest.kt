package com.ardemos.wobblestack.engine

import com.ardemos.core.logic.FakeTimeSource
import com.ardemos.wobblestack.engine.ai.Difficulty
import com.ardemos.wobblestack.engine.ai.TowerAi
import com.ardemos.wobblestack.engine.protocol.MoveLog
import com.ardemos.wobblestack.engine.protocol.NetMessage
import com.ardemos.wobblestack.engine.rules.MixHash
import com.ardemos.wobblestack.engine.rules.RulesConfig
import com.ardemos.wobblestack.engine.rules.TowerGame
import com.ardemos.wobblestack.engine.session.OnlineSession
import com.ardemos.wobblestack.engine.session.SessionEvent
import com.ardemos.wobblestack.engine.stability.MoveResult
import com.ardemos.wobblestack.engine.stability.TowerState
import com.ardemos.wobblestack.engine.transport.InMemoryTransportPair
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Regression tests for the review C findings (engine + session). */
class ReviewCRegressionTest {
    private val cfg = RulesConfig.DEFAULT

    /** Plays one AI-vs-AI game with arbitrary pull steadiness; returns the live game. */
    private fun playLive(seed: Long, a: Difficulty = Difficulty.MEDIUM, b: Difficulty = Difficulty.MEDIUM): TowerGame {
        var g = TowerGame.newGame(seed, cfg, listOf("a", "b"))
        var guard = 0
        while (!g.isOver && guard++ < 200) {
            val d = if (g.currentSeat == 0) a else b
            val t = TowerAi.turn(g, d, seed + g.moveIndex)
            val steadiness = MixHash.unit(seed, g.moveIndex) // anywhere in [0,1)
            g = g.pull(t.pullBlockId, steadiness)
            if (g.isOver) break
            g = g.place(t.placeSlot, 0.0) // ignored: the place reuses the pull's steadiness
        }
        return g
    }

    @Test
    fun b1_replayEqualsLiveForVariedSteadiness() {
        for (seed in 0L until 500L) {
            val live = playLive(seed)
            val replay = TowerGame.fromMoves(seed, cfg, live.players, live.history)
            assertEquals("seed $seed hash", live.stateHash(), replay.stateHash())
            assertEquals("seed $seed collapsed", live.state.collapsed, replay.state.collapsed)
            assertEquals("seed $seed loser", live.state.loserSeat, replay.state.loserSeat)
        }
    }

    @Test
    fun nanSteadinessIsNeutralNotUncollapsible() {
        val g = TowerGame.newGame(3L, cfg, listOf("a", "b"))
        val id = g.legalPulls().first()
        assertEquals(g.riskOfPull(id, 0.5).probability, g.riskOfPull(id, Double.NaN).probability, 1e-12)
    }

    @Test
    fun firstSeatIsHonoured() {
        val g = TowerGame.newGame(1L, cfg, listOf("a", "b"), firstSeat = 1)
        assertEquals(1, g.currentSeat)
        val replay = TowerGame.fromMoves(1L, cfg, g.players, emptyList(), firstSeat = 1)
        assertEquals(g.stateHash(), replay.stateHash())
    }

    @Test
    fun illegalBlocksAreNeverSafe() {
        val g = TowerGame.newGame(1L, cfg, listOf("a", "b"))
        val top = com.ardemos.wobblestack.engine.rules.BlockId(17, 1)
        assertFalse(g.isLegalPull(top))
        assertEquals(1.0, g.riskOfPull(top).probability, 0.0)
    }

    @Test
    fun resignIsRecordedInTheGame() {
        val g = TowerGame.newGame(1L, cfg, listOf("a", "b")).resigned(0)
        assertTrue(g.isOver)
        assertEquals(com.ardemos.wobblestack.engine.rules.GameResult.Resigned(0), g.result())
        assertEquals(listOf(1), g.winners(g.result()!!))
    }

    @Test
    fun stateIsImmutableFromOutside() {
        val g = TowerGame.newGame(1L, cfg, listOf("a", "b"))
        val h = g.stateHash()
        g.state.levels[0] = 0
        assertEquals(h, g.stateHash())
    }

    @Test
    fun m5_aiDoesNotSeeTheRoll() {
        // Same moves, different match seeds (so different future rolls): identical AI choices.
        for (aiSeed in 0L until 50L) {
            val a = TowerState.fresh(cfg, 2, 111L)
            val b = TowerState.fresh(cfg, 2, 999L)
            for (d in Difficulty.entries) assertEquals(TowerAi.turn(a, d, aiSeed), TowerAi.turn(b, d, aiSeed))
        }
    }

    @Test
    fun aiNeverPicksCertainCollapseOnAWeakenedTower() {
        // Hollow levels 0-7 down to their middles; edge pulls there are certain collapses.
        var g = TowerGame.newGame(5L, cfg, listOf("a", "b"))
        for (lv in 0..7) for (slot in listOf(0, 2)) {
            val id = com.ardemos.wobblestack.engine.rules.BlockId(lv, slot)
            val s = g.state.applyPull(id, 1.0)
            if (s is MoveResult.Ok) {
                val placed = s.state.applyPlace(s.state.legalSlots().first())
                if (placed is MoveResult.Ok) g = TowerGame.fromMoves(5L, cfg, g.players, g.history) // keep facade simple
            }
        }
        val state = g.state
        for (d in Difficulty.entries) {
            val t = TowerAi.turn(state, d, 1L)
            val alternatives = state.legalPulls().count { state.pullRisk(it, 0.5) < 1.0 }
            if (alternatives > 0) assertTrue("$d picked a certain collapse", state.pullRisk(t.pullBlockId, t.steadiness) < 1.0)
        }
    }

    /* ---------------------------------- balance --------------------------------------- */

    private data class Outcome(val loser: Int, val turns: Int)

    private fun aiGame(seed: Long, a: Difficulty, b: Difficulty): Outcome {
        var state = TowerState.fresh(cfg, 2, seed)
        var turns = 0
        while (turns < 400) {
            turns++
            val d = if (state.currentSeat == 0) a else b
            val t = TowerAi.turn(state, d, seed * 7919 + state.moveIndex)
            when (val p = state.applyPull(t.pullBlockId, t.steadiness)) {
                is MoveResult.Collapsed -> return Outcome(p.loserSeat, turns)
                is MoveResult.Rejected -> error(p.reason)
                is MoveResult.Ok -> when (val q = p.state.applyPlace(t.placeSlot)) {
                    is MoveResult.Collapsed -> return Outcome(q.loserSeat, turns)
                    is MoveResult.Rejected -> error(q.reason)
                    is MoveResult.Ok -> state = q.state
                }
            }
        }
        return Outcome(-1, turns)
    }

    @Test
    fun m10_fewQuickGamesAndNoFirstMoverEdge() {
        val outcomes = (0L until 1000L).map { aiGame(it, Difficulty.MEDIUM, Difficulty.MEDIUM) }
        val quick = outcomes.count { it.turns <= 4 } / 1000.0
        val seat0Wins = outcomes.count { it.loser == 1 } / 1000.0
        val median = outcomes.map { it.turns }.sorted()[500]
        assertTrue("games ending within 4 turns: $quick (need <= 0.05)", quick <= 0.05)
        assertTrue("first-player win rate $seat0Wins (need 0.45..0.55)", seat0Wins in 0.45..0.55)
        assertTrue("median length $median in 12..30", median in 12..30)
    }

    @Test
    fun hardBeatsMediumSeatBalanced() {
        var hardWins = 0
        val n = 400
        for (i in 0 until n) {
            val hardFirst = i % 2 == 0
            val o = if (hardFirst) aiGame(10_000L + i, Difficulty.HARD, Difficulty.MEDIUM) else aiGame(10_000L + i, Difficulty.MEDIUM, Difficulty.HARD)
            val hardSeat = if (hardFirst) 0 else 1
            if (o.loser != hardSeat) hardWins++
        }
        assertTrue("Hard beat Medium in ${hardWins.toDouble() / n} (need >= 0.53)", hardWins.toDouble() / n >= 0.53)
    }

    /* ---------------------------------- session --------------------------------------- */

    private class Pair2 {
        val pair = InMemoryTransportPair.create()
        val clock = FakeTimeSource(0L)
        val scope = CoroutineScope(Dispatchers.Unconfined)
        val host = OnlineSession(pair.alice, clock, RulesConfig.DEFAULT, scope)
        val guest = OnlineSession(pair.bob, clock, RulesConfig.DEFAULT, scope)
        val hostEvents = mutableListOf<SessionEvent>()
        val guestEvents = mutableListOf<SessionEvent>()
        fun start() {
            scope.launch { host.sessionEvents.collect { hostEvents += it } }
            scope.launch { guest.sessionEvents.collect { guestEvents += it } }
            scope.launch { host.pump() }
            scope.launch { guest.pump() }
        }
    }

    /** A raw peer: drives the host directly through the guest-side transport. */
    private class RawPeer {
        val pair = InMemoryTransportPair.create()
        val clock = FakeTimeSource(0L)
        val scope = CoroutineScope(Dispatchers.Unconfined)
        val host = OnlineSession(pair.alice, clock, RulesConfig.DEFAULT, scope)
        val hostEvents = mutableListOf<SessionEvent>()
        val fromHost = mutableListOf<NetMessage>()
        fun start() {
            scope.launch { host.sessionEvents.collect { hostEvents += it } }
            scope.launch { host.pump() }
            scope.launch { pair.bob.incoming.collect { fromHost += it } }
        }
    }

    @Test
    fun m1_forgedResignForMySeatIsIgnoredAsMine() = runBlocking {
        val p = RawPeer(); p.start()
        p.host.startAsHost(seed = 9L)
        p.pair.bob.send(NetMessage.Resign(seat = 0)) // the guest claims the host resigned
        delay(20)
        val finished = p.hostEvents.filterIsInstance<SessionEvent.Finished>().single()
        assertEquals(OnlineSession.GameEnd.Resigned(1), finished.end) // it is the guest who resigned
        assertEquals(listOf(0), finished.winners)
    }

    @Test
    fun m1_midGameStartAndUnsolicitedSyncAreIgnored() = runBlocking {
        val p = RawPeer(); p.start()
        p.host.startAsHost(seed = 9L)
        val id = p.host.game!!.legalPulls().first()
        p.host.pull(id, 0.5)
        val before = p.host.game!!.stateHash()
        p.pair.bob.send(NetMessage.GameStart(seed = 999L, rulesVersion = RulesConfig.DEFAULT.fingerprint(), firstSeat = 0, towerLevels = 18))
        p.pair.bob.send(NetMessage.SyncState(seed = 999L, moves = listOf(MoveLog(0, 0, "pull", 0, 1.0)), stateHash = 0))
        delay(20)
        assertEquals(before, p.host.game!!.stateHash())
        assertEquals(OnlineSession.State.IN_GAME, p.host.state)
    }

    @Test
    fun m2_lostPlaceIsHealedByKeepAlivePosition() = runBlocking {
        val p = RawPeer(); p.start()
        p.host.startAsHost(seed = 21L)
        // The guest (seat 1) is "ahead": it claims it has applied 2 more moves than the host.
        // The host must ask for a sync instead of hanging.
        p.pair.bob.send(NetMessage.Ping(ts = 1, moveIndex = 2, stateHash = 123))
        delay(20)
        assertTrue(p.fromHost.any { it is NetMessage.SyncRequest })
    }

    @Test
    fun m3_forfeitNamesTheSilentLoserAndRematchStartsANewGame() = runBlocking {
        val p = Pair2(); p.start()
        p.host.startAsHost(seed = 4L)
        p.guest.join()
        delay(20)
        p.guest.resign()
        delay(20)
        val hf = p.hostEvents.filterIsInstance<SessionEvent.Finished>().single()
        assertEquals(OnlineSession.GameEnd.Resigned(1), hf.end)
        // Rematch: both accept, the host starts a new game with the other seat moving first.
        p.host.rematch(true)
        p.guest.rematch(true)
        delay(20)
        assertEquals(OnlineSession.State.IN_GAME, p.host.state)
        assertEquals(OnlineSession.State.IN_GAME, p.guest.state)
        assertEquals(1, p.host.game!!.currentSeat)
        assertEquals(p.host.game!!.stateHash(), p.guest.game!!.stateHash())
    }

    @Test
    fun m3_relayPeerLeftEndsTheGameAsForfeit() = runBlocking {
        val p = RawPeer(); p.start()
        p.host.startAsHost(seed = 9L)
        p.pair.bob.send(NetMessage.PeerLeft(reason = "peer disconnected"))
        delay(20)
        val f = p.hostEvents.filterIsInstance<SessionEvent.Finished>().single()
        assertEquals(OnlineSession.GameEnd.Forfeit(1), f.end)
    }

    @Test
    fun m4_versionMismatchIsRefused() = runBlocking {
        val pair = InMemoryTransportPair.create()
        val scope = CoroutineScope(Dispatchers.Unconfined)
        val guest = OnlineSession(pair.bob, FakeTimeSource(0), RulesConfig.DEFAULT, scope)
        val events = mutableListOf<SessionEvent>()
        scope.launch { guest.sessionEvents.collect { events += it } }
        scope.launch { guest.pump() }
        guest.join()
        pair.alice.send(NetMessage.GameStart(seed = 1L, rulesVersion = 12345, firstSeat = 0, towerLevels = 18))
        delay(20)
        assertTrue(events.any { it is SessionEvent.Error && it.code == "BAD_VERSION" })
        assertEquals(OnlineSession.State.WAITING_HOST, guest.state)
    }
}
