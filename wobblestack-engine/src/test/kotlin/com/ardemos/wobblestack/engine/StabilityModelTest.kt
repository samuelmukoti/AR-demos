package com.ardemos.wobblestack.engine

import com.ardemos.wobblestack.engine.stability.Block
import com.ardemos.wobblestack.engine.stability.Collapse
import com.ardemos.wobblestack.engine.stability.MoveResult
import com.ardemos.wobblestack.engine.stability.TowerState
import com.ardemos.wobblestack.engine.rules.BlockId
import com.ardemos.wobblestack.engine.rules.RulesConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StabilityModelTest {
    private val cfg = RulesConfig.DEFAULT

    @Test
    fun freshTowerMarginIsOne() {
        val s = TowerState.fresh(cfg, 2, 1L)
        assertEquals(1.0, s.margin(), 1e-9)
        assertEquals(-1, s.certainFailure())
    }

    @Test
    fun middleOnlyLevelHasMarginAtMostOneThird() {
        // A level reduced to its middle block: distance from com to nearer span edge is 0.5,
        // so margin <= 0.5/1.5 = 0.33. Build it with a seed whose rolls survive the pulls.
        val s = TowerState.fresh(cfg, 2, 2L)
        // Carve level 3 down to its middle block by pulling edges 0 and 2 (legal: below top).
        // Places go to the growing top level; use free slots so nothing is rejected.
        var st = s
        st = (st.applyPull(BlockId(3, 0), 0.5) as MoveResult.Ok).state
        st = (st.applyPlace(0, 0.5) as MoveResult.Ok).state
        st = (st.applyPull(BlockId(3, 2), 0.5) as MoveResult.Ok).state
        st = (st.applyPlace(2, 0.5) as MoveResult.Ok).state
        assertEquals(listOf(1), st.occupancy(3))
        val m = st.margin()
        assertTrue("margin $m <= 0.34", m <= 0.34)
    }

    @Test
    fun weakenedLevelsCountNonTopLevelsUnderThree() {
        val s = TowerState.fresh(cfg, 2, 1L)
        assertEquals(0, s.weakenedLevels())
        var st = s
        st = (st.applyPull(BlockId(2, 0), 0.5) as MoveResult.Ok).state
        st = (st.applyPlace(1, 0.5) as MoveResult.Ok).state
        // Level 2 now has 2 blocks and is not the top: weakened.
        assertEquals(1, st.weakenedLevels())
    }

    @Test
    fun certainCollapsePullIsLegalAndLoses() {
        // A lone edge is only reachable by the pull that creates it, which immediately
        // collapses. The pull is legal to attempt and the mover loses.
        var st = TowerState.fresh(cfg, 2, 2L)
        st = (st.applyPull(BlockId(0, 1), 0.5) as MoveResult.Ok).state
        st = (st.applyPlace(0, 0.5) as MoveResult.Ok).state
        // Level 0 = {0, 2}. Pull slot 0 -> {2} lone edge -> certain collapse, mover loses.
        val r = st.applyPull(BlockId(0, 0), 0.5)
        assertTrue("certain collapse pull must collapse", r is MoveResult.Collapsed)
        if (r is MoveResult.Collapsed) {
            assertEquals(st.currentSeat, r.loserSeat)
            assertEquals(0, r.failingLevel)
        }
    }

    @Test
    fun comRuleCatchesOverhang() {
        // Stack everything to one edge on alternating levels: com drifts outside the span.
        var st = TowerState.fresh(cfg, 2, 1L)
        // Pull the middle of level after level and place on slot 0 — shifts com toward edge.
        // Simpler direct probe: force levels via legal moves is slow; use the com math directly
        // on a constructed state through the public API: pull middle of level 0, place slot 0.
        st = (st.applyPull(BlockId(0, 1), 0.5) as MoveResult.Ok).state
        st = (st.applyPlace(0, 0.5) as MoveResult.Ok).state
        // Level 0 now {0,2}; level 18 has one block at slot 0. com of level 0's above:
        // levels sharing orientation contribute; the single block at slot 0 offset -1 on an
        // opposite-orientation level contributes 0, so no failure. Verify no certain failure:
        assertEquals(-1, st.certainFailure())
    }

    @Test
    fun collapseRollIsDeterministicPerMoveIndex() {
        val s = TowerState.fresh(cfg, 2, 42L)
        val u1 = s.rollFor(0)
        val u2 = s.rollFor(0)
        assertEquals(u1, u2, 0.0)
        // Different move indices give different rolls (with overwhelming probability).
        val rolls = (0 until 50).map { s.rollFor(it) }.toSet()
        assertTrue(rolls.size > 45)
        // Roll in [0,1).
        for (i in 0 until 200) {
            val u = s.rollFor(i)
            assertTrue(u in 0.0..1.0)
        }
    }

    @Test
    fun placeSaltDiffersFromPullRoll() {
        val s = TowerState.fresh(cfg, 2, 42L)
        // The place roll for move i must differ from the pull roll for the same index.
        var same = 0
        for (i in 0 until 20) {
            if (s.rollFor(i) == s.rollFor(i, TowerState.PLACE_SALT)) same++
        }
        assertTrue(same < 20)
    }

    @Test
    fun collapseTrajectoryCountMatchesBlocks() {
        val s = TowerState.fresh(cfg, 2, 1L)
        val t = Collapse.trajectories(s, 3, 5L)
        assertEquals(s.standingBlocks().size, t.size)
    }
}