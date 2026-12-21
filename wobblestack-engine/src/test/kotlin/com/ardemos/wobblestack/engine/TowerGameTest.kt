package com.ardemos.wobblestack.engine

import com.ardemos.wobblestack.engine.rules.BlockId
import com.ardemos.wobblestack.engine.rules.RiskBand
import com.ardemos.wobblestack.engine.rules.RulesConfig
import com.ardemos.wobblestack.engine.rules.TowerGame
import com.ardemos.wobblestack.engine.stability.MoveResult
import com.ardemos.wobblestack.engine.stability.TowerState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TowerGameTest {
    private val cfg = RulesConfig.DEFAULT

    private fun freshGame(): TowerGame = TowerGame.newGame(1234L, cfg, listOf("a", "b"))

    @Test
    fun newTowerHas54Blocks18LevelsMarginOne() {
        val g = freshGame()
        val s = g.state
        assertEquals(18, s.levelCount)
        assertEquals(54, s.standingBlocks().size)
        assertEquals(1.0, s.margin(), 1e-9)
        assertTrue(s.topLevelComplete())
        // Alternating orientation: even levels along x, odd along z.
        for (lv in 0 until 18) {
            val p0 = s.blockPose(BlockId(lv, 0))
            val p2 = s.blockPose(BlockId(lv, 2))
            val spread = kotlin.math.abs(p2.translation.x - p0.translation.x) +
                kotlin.math.abs(p2.translation.z - p0.translation.z)
            if (lv and 1 == 0) {
                // Even level: blocks lie along x, spread across x, fixed z.
                assertTrue("level $lv should spread along x", spread > 0.01f)
                assertEquals(0f, p0.translation.z, 1e-6f)
                assertEquals(0f, p2.translation.z, 1e-6f)
            } else {
                // Odd level: blocks lie along z, spread across z, fixed x.
                assertTrue("level $lv should spread along z", spread > 0.01f)
                assertEquals(0f, p0.translation.x, 1e-6f)
                assertEquals(0f, p2.translation.x, 1e-6f)
            }
        }
    }

    @Test
    fun blockSizeIsTabletopAtOneXScaledByTwoForRendering() {
        val g = freshGame()
        val p = g.blockPose(BlockId(0, 1), scale = 1f)
        // Centre of the middle block of level 0 sits half a block-height above the table.
        assertEquals(cfg.blockHeight / 2f, p.translation.y, 1e-6f)
        assertEquals(0f, p.translation.x, 1e-6f)
        assertEquals(0f, p.translation.z, 1e-6f)
    }

    @Test
    fun turnIsPullThenPlaceBySamePlayer() {
        val g = freshGame()
        assertEquals(0, g.currentSeat)
        val pull = BlockId(0, 1)
        val g1 = g.pull(pull, 0.5)
        assertEquals(0, g1.currentSeat) // still my turn
        assertEquals(TowerState.Phase.PLACE, g1.state.phase)
        val g2 = g1.place(1, 0.5)
        assertEquals(1, g2.currentSeat) // turn passed
        assertEquals(TowerState.Phase.PULL, g2.state.phase)
        assertEquals(2, g2.moveIndex)
    }

    @Test
    fun placingWithoutPullIsRejectedAndStateUnchanged() {
        val g = freshGame()
        val r = g.placeResult(1)
        assertTrue(r is MoveResult.Rejected)
        val g2 = g.place(1)
        assertEquals(g.state.levels.joinToString(), g2.state.levels.joinToString())
        assertEquals(g.moveIndex, g2.moveIndex)
    }

    @Test
    fun pullingTwiceIsRejected() {
        val g = freshGame().pull(BlockId(0, 1), 0.5)
        val r = g.pullResult(BlockId(0, 0), 0.5)
        assertTrue(r is MoveResult.Rejected)
    }

    @Test
    fun actingOutOfTurnIsRejectedBySessionLayer() {
        // TowerGame itself is seat-agnostic; the session layer enforces turn order.
        // Here we verify the engine rejects a pull from a non-current seat via applyMove.
        val g = freshGame()
        val s = g.state
        val r = s.applyMove(com.ardemos.wobblestack.engine.stability.Move.Pull(0, 1, BlockId(0, 1), 0.5))
        assertTrue(r is MoveResult.Rejected)
    }

    @Test
    fun engineStateIsImmutableBetweenMoves() {
        val g = freshGame()
        val hashBefore = g.stateHash()
        val g1 = g.pull(BlockId(0, 1), 0.5)
        assertEquals(hashBefore, g.stateHash()) // original untouched
        assertNotEquals(hashBefore, g1.stateHash())
        val g2 = g1.place(1, 0.5)
        assertEquals(g1.stateHash(), g1.state.stateHash())
    }

    @Test
    fun pullsFromHighestCompleteLevelOrAboveAreIllegal() {
        val g = freshGame()
        val top = g.state.topLevel
        val hcl = g.state.highestCompleteLevel
        val above = g.state.legalPulls().filter { it.level >= hcl }
        assertTrue("no legal pulls at or above the highest complete level $hcl", above.isEmpty())
        val r = g.pullResult(BlockId(top, 1), 0.5)
        assertTrue(r is MoveResult.Rejected)
    }

    @Test
    fun placingInOccupiedSlotIsIllegal() {
        // Fresh tower: top level complete, so a place starts a new level with all slots free.
        val damaged = TowerState.fresh(cfg, 2, 7L)
        val st = damaged.legalSlots()
        assertEquals(listOf(0, 1, 2), st)
        // An incomplete top level exposes only its free slots.
        val g = freshGame().pull(BlockId(0, 1), 0.5)
        val g2 = g.place(1, 0.5) // seat 0 places on new level 18 slot 1
        // Level array is fixed at 18 entries; the new level lives at index 17 (replaces top).
        // Verify via legalSlots: only slot 1 is occupied on the new top.
        assertEquals(listOf(0, 2), g2.state.legalSlots())
        // Placing into occupied slot 1 is rejected.
        val r = g2.placeResult(1)
        assertTrue(r is MoveResult.Rejected)
    }

    @Test
    fun placeOnCompleteTopLevelStartsNewLevel() {
        var g = freshGame()
        // Level 17 is complete at start; one full turn (pull + place) adds a block above it.
        val pull = BlockId(16, 1)
        g = g.pull(pull, 0.5)
        val g2 = g.place(1, 0.5)
        // The placed block went onto a new level: topLevel advanced past 17.
        assertTrue("topLevel ${g2.state.topLevel} > 17", g2.state.topLevel > 17)
        // The new top holds exactly the placed block.
        assertEquals(0b010, g2.state.levels[g2.state.topLevel])
    }

    @Test
    fun structuralRuleAllowedOccupancies() {
        // {0,1,2} {0,1} {1,2} {0,2} {1} stand; {0} {2} empty fall.
        val allowed = listOf(0b111, 0b011, 0b110, 0b101, 0b010)
        val falling = listOf(0b001, 0b100, 0b000)
        for (mask in allowed) {
            val s = TowerState.fresh(cfg, 2, 1L)
            val probe = setLevel(s, 0, mask)
            assertEquals("mask $mask should stand", -1, probe.structuralFailure())
        }
        for (mask in falling) {
            val s = TowerState.fresh(cfg, 2, 1L)
            val probe = setLevel(s, 0, mask)
            assertTrue("mask $mask should fall", probe.structuralFailure() >= 0)
        }
    }

    @Test
    fun loneEdgeAndEmptyCollapseWithCertainLoss() {
        // A lone edge is only reachable by the pull that creates it, which immediately
        // collapses (product rule: pulling a certain-collapse block is legal and losing).
        var s = TowerState.fresh(cfg, 2, 2L)
        s = (s.applyPull(BlockId(0, 1), 0.5) as MoveResult.Ok).state
        s = (s.applyPlace(0, 0.5) as MoveResult.Ok).state
        // Level 0 = {0, 2}. Pull slot 0: level 0 = {2} lone edge -> certain collapse.
        val r = s.applyPull(BlockId(0, 0), 0.5)
        assertTrue("lone-edge pull must collapse", r is MoveResult.Collapsed)
        if (r is MoveResult.Collapsed) {
            assertTrue(r.loserSeat in 0..1)
            assertEquals(0, r.failingLevel)
        }
        // A forced lone-edge state is flagged by the structural rule.
        val loneEdge = setLevel(TowerState.fresh(cfg, 2, 2L), 0, 0b001)
        assertEquals(0, loneEdge.structuralFailure())
    }

    @Test
    fun riskProperties() {
        val s = TowerState.fresh(cfg, 2, 42L)
        // p in [0, 0.95] for non-certain moves
        for (b in s.legalPulls()) {
            val p = s.pullRisk(b, 0.5)
            if (p < 1.0) {
                assertTrue("p=$p in [0,0.95]", p in 0.0..0.95)
            }
        }
        // Middle pull never riskier than edge pull from the same level.
        val mid = s.pullRisk(BlockId(5, 1), 0.5)
        val edge = s.pullRisk(BlockId(5, 0), 0.5)
        assertTrue("middle $mid <= edge $edge", mid <= edge)
        val edge2 = s.pullRisk(BlockId(5, 2), 0.5)
        assertTrue(mid <= edge2)
        // p does not decrease as weakenedLevels grows: compare a full tower to one with a hole.
        val damaged = setLevel(s, 3, 0b010) // level 3 reduced to middle: weakened
        val pFull = s.pullRisk(BlockId(2, 1), 0.5)
        val pDam = damaged.pullRisk(BlockId(2, 1), 0.5)
        assertTrue("weakened raises risk: $pDam >= $pFull", pDam >= pFull)
        // Higher steadiness never raises p.
        for (st in listOf(0.0, 0.25, 0.5, 0.75, 1.0)) {
            val p1 = s.pullRisk(BlockId(4, 1), st)
            val p2 = s.pullRisk(BlockId(4, 1), (st + 0.25).coerceAtMost(1.0))
            assertTrue(p2 <= p1)
        }
        // Place risk <= pull risk for the same state: compare the place of the held block
        // against the pull that produced it, from the same pre-pull state. Use a low level
        // and a seed whose roll survives, so the pull is Ok.
        val seed2 = 7L
        val s2 = TowerState.fresh(cfg, 2, seed2)
        val held = when (val r = s2.applyPull(BlockId(4, 1), 0.5)) {
            is MoveResult.Ok -> r.state
            is MoveResult.Collapsed -> r.state
            is MoveResult.Rejected -> error("pull rejected")
        }
        val pullRisk = s2.pullRisk(BlockId(4, 1), 0.5)
        val placeRisk = held.placeRisk(1, 0.5)
        assertTrue("place $placeRisk <= pull $pullRisk", placeRisk <= pullRisk)
    }

    @Test
    fun sameSeedSameMovesSameStateOnTwoInstances() {
        val moves = scriptedMoves()
        val g1 = replay(1L, moves)
        val g2 = replay(1L, moves)
        assertEquals(g1.stateHash(), g2.stateHash())
        assertEquals(g1.state.levels.joinToString(), g2.state.levels.joinToString())
        val g3 = replay(2L, moves)
        // Different seed: same move list, possibly different collapse; hashes differ only if
        // a collapse happened at a different point. Verify determinism per seed instead.
        val g4 = replay(2L, moves)
        assertEquals(g3.stateHash(), g4.stateHash())
    }

    @Test
    fun riskBandsOrdered() {
        val g = freshGame()
        val r = g.riskOfPull(BlockId(5, 1), 0.5)
        assertTrue(r.probability in 0.0..1.0)
        val band = when {
            r.probability >= 0.40 -> RiskBand.RECKLESS
            r.probability >= 0.15 -> RiskBand.RISKY
            else -> RiskBand.SAFE
        }
        assertEquals(band, r.band)
    }

    @Test
    fun noLegalMovesEndsGame() {
        // A 1-level tower: level 0 is the top and complete; legal pulls are levels strictly
        // below the highest complete level: none. The player to move loses.
        val tiny = cfg.copy(levels = 1)
        val g = TowerGame.newGame(9L, tiny, listOf("a", "b"))
        assertTrue(g.legalPulls().isEmpty())
        val result = g.result()
        assertTrue(result is com.ardemos.wobblestack.engine.rules.GameResult.NoLegalMoves)
    }

    private fun setLevel(s: TowerState, level: Int, mask: Int): TowerState {
        // Test helper: rebuild state with one level forced to a mask, rest fresh.
        val levels = IntArray(s.levelCount) { TowerState.FULL_MASK }
        levels[level] = mask
        val f = TowerState::class.java.getDeclaredConstructor(
            RulesConfig::class.java, IntArray::class.java, BlockId::class.java,
            TowerState.Phase::class.java, Int::class.java, Int::class.java, Int::class.java,
            Long::class.java, Boolean::class.java, Int::class.java, Int::class.java, Int::class.java,
        )
        f.isAccessible = true
        return f.newInstance(s.config, levels, null, TowerState.Phase.PULL, 0, 0, s.seatCount, s.seed, false, -1, -1, 0)
    }

    private fun scriptedMoves(): List<com.ardemos.wobblestack.engine.stability.Move> {
        val out = mutableListOf<com.ardemos.wobblestack.engine.stability.Move>()
        var mi = 0
        var seat = 0
        // A fixed, mostly-safe script: pull middle of low levels, place middle.
        for (lv in listOf(0, 1, 2, 3, 4, 5, 6, 7)) {
            out += com.ardemos.wobblestack.engine.stability.Move.Pull(mi, seat, BlockId(lv, 1), 0.5)
            mi++
            out += com.ardemos.wobblestack.engine.stability.Move.Place(mi, seat, 1)
            mi++
            seat = (seat + 1) % 2
        }
        return out
    }

    private fun replay(seed: Long, moves: List<com.ardemos.wobblestack.engine.stability.Move>): TowerGame =
        TowerGame.fromMoves(seed, cfg, listOf("a", "b"), moves)
}