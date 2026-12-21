package com.ardemos.wobblestack.engine

import com.ardemos.wobblestack.engine.ai.AiTurn
import com.ardemos.wobblestack.engine.ai.Difficulty
import com.ardemos.wobblestack.engine.ai.TowerAi
import com.ardemos.wobblestack.engine.rules.BlockId
import com.ardemos.wobblestack.engine.rules.GameResult
import com.ardemos.wobblestack.engine.rules.RulesConfig
import com.ardemos.wobblestack.engine.rules.TowerGame
import com.ardemos.wobblestack.engine.stability.Move
import com.ardemos.wobblestack.engine.stability.MoveResult
import com.ardemos.wobblestack.engine.stability.TowerState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TowerAiTest {
    private val cfg = RulesConfig.DEFAULT

    @Test
    fun aiAlwaysReturnsLegalTurn() {
        for (seed in 0 until 30) {
            for (d in Difficulty.entries) {
                val g = TowerGame.newGame(seed.toLong(), cfg, listOf("a", "b"))
                var state = g.state
                var guard = 0
                while (!state.collapsed && guard++ < 200) {
                    val turn = TowerAi.turn(state, d, seed.toLong() * 31 + guard.toLong())
                    assertTrue("pull legal", turn.pullBlockId in state.legalPulls())
                    val pulled = state.applyPull(turn.pullBlockId, turn.steadiness)
                    when (pulled) {
                        is MoveResult.Ok -> {
                            state = pulled.state
                            val placed = state.applyPlace(turn.placeSlot)
                            when (placed) {
                                is MoveResult.Ok -> state = placed.state
                                is MoveResult.Collapsed -> break
                                is MoveResult.Rejected -> error("legal place rejected: ${placed.reason}")
                            }
                        }
                        is MoveResult.Collapsed -> break
                        is MoveResult.Rejected -> error("legal pull rejected: ${pulled.reason}")
                    }
                }
            }
        }
    }

    @Test
    fun aiNeverPicksCertainCollapseWhenAlternativeExists() {
        for (seed in 0 until 20) {
            for (d in Difficulty.entries) {
                val g = TowerGame.newGame(seed.toLong(), cfg, listOf("a", "b"))
                val state = g.state
                val turn = TowerAi.turn(state, d, seed.toLong())
                val p = state.pullRisk(turn.pullBlockId, turn.steadiness)
                val alternatives = state.legalPulls().filter { state.pullRisk(it, turn.steadiness) < 1.0 }
                if (alternatives.isNotEmpty()) {
                    assertTrue("p=$p should be < 1 when alternatives exist", p < 1.0)
                }
            }
        }
    }

    @Test
    fun sameSeedSameMove() {
        for (d in Difficulty.entries) {
            val g = TowerGame.newGame(555L, cfg, listOf("a", "b"))
            val t1 = TowerAi.turn(g.state, d, 99L)
            val t2 = TowerAi.turn(g.state, d, 99L)
            assertEquals(t1, t2)
        }
    }

    @Test
    fun hardBeatsEasyAtLeast65PercentOf500() {
        val wins = playSeries(Difficulty.HARD, Difficulty.EASY, 500, 11)
        val rate = wins.toDouble() / 500.0
        assertTrue("Hard beat Easy in $rate (need >= 0.65)", rate >= 0.65)
    }

    @Test
    fun mediumBeatsEasyAtLeast55Percent() {
        val wins = playSeries(Difficulty.MEDIUM, Difficulty.EASY, 300, 22)
        val rate = wins.toDouble() / 300.0
        assertTrue("Medium beat Easy in $rate (need >= 0.55)", rate >= 0.55)
    }

    @Test
    fun balanceMedianMediumVsMediumLength12To30() {
        val lengths = mutableListOf<Int>()
        for (seed in 0 until 1000) {
            lengths += playLength(Difficulty.MEDIUM, Difficulty.MEDIUM, seed.toLong(), 7)
        }
        lengths.sort()
        val median = lengths[lengths.size / 2]
        assertTrue("median length $median in [12,30]", median in 12..30)
    }

    /** Length in guard iterations of one game (how many turns were played). */
    private fun playLength(a: Difficulty, b: Difficulty, seed: Long, moveSeedBase: Int): Int {
        val cfg = RulesConfig.DEFAULT
        val g = TowerGame.newGame(seed, cfg, listOf("a", "b"))
        var state = g.state
        var guard = 0
        while (!state.collapsed && guard++ < 400) {
            val d = if (state.currentSeat == 0) a else b
            val turn = TowerAi.turn(state, d, seed * 1000 + state.moveIndex.toLong() + moveSeedBase)
            val pulled = state.applyPull(turn.pullBlockId, turn.steadiness)
            when (pulled) {
                is MoveResult.Ok -> {
                    state = pulled.state
                    val placed = state.applyPlace(turn.placeSlot)
                    when (placed) {
                        is MoveResult.Ok -> state = placed.state
                        is MoveResult.Collapsed -> return guard
                        is MoveResult.Rejected -> return guard
                    }
                }
                is MoveResult.Collapsed -> return guard
                is MoveResult.Rejected -> return guard
            }
        }
        return guard
    }

    /**
     * Number of games won by [a] over [b], seat-balanced: [a] plays seat 0 in even games and
     * seat 1 in odd games, so the first-move edge cancels out (review C, M11).
     */
    private fun playSeries(a: Difficulty, b: Difficulty, games: Int, seedBase: Int): Int {
        var wins = 0
        for (i in 0 until games) {
            val aFirst = i % 2 == 0
            val loser = if (aFirst) playGame(a, b, (seedBase + i).toLong(), 3) else playGame(b, a, (seedBase + i).toLong(), 3)
            val aSeat = if (aFirst) 0 else 1
            if (loser != aSeat) wins++
        }
        return wins
    }

    /** Plays one game; returns the losing seat index. */
    private fun playGame(a: Difficulty, b: Difficulty, seed: Long, moveSeedBase: Int): Int {
        val cfg = RulesConfig.DEFAULT
        val g = TowerGame.newGame(seed, cfg, listOf("a", "b"))
        var state = g.state
        var guard = 0
        while (!state.collapsed && guard++ < 400) {
            val d = if (state.currentSeat == 0) a else b
            val turn = TowerAi.turn(state, d, seed * 1000 + state.moveIndex.toLong() + moveSeedBase)
            val pulled = state.applyPull(turn.pullBlockId, turn.steadiness)
            when (pulled) {
                is MoveResult.Ok -> {
                    state = pulled.state
                    val placed = state.applyPlace(turn.placeSlot)
                    when (placed) {
                        is MoveResult.Ok -> state = placed.state
                        is MoveResult.Collapsed -> return placed.loserSeat
                        is MoveResult.Rejected -> error("place rejected: ${placed.reason}")
                    }
                }
                is MoveResult.Collapsed -> return pulled.loserSeat
                is MoveResult.Rejected -> error("pull rejected: ${pulled.reason}")
            }
        }
        // No collapse within the guard: the safer side (more margin) "wins" by survival.
        return if (state.margin() >= 0.5) 1 else 0
    }
}