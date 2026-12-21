package com.ardemos.wobblestack.engine.ai

import com.ardemos.wobblestack.engine.rules.BlockId
import com.ardemos.wobblestack.engine.rules.MixHash
import com.ardemos.wobblestack.engine.rules.RulesConfig
import com.ardemos.wobblestack.engine.rules.TowerGame
import com.ardemos.wobblestack.engine.stability.Move
import com.ardemos.wobblestack.engine.stability.TowerState
import kotlin.math.max

enum class Difficulty { EASY, MEDIUM, HARD }

/** One AI turn: the pull it chooses, the slot it will place on, and its steadiness. */
data class AiTurn(val pullBlockId: BlockId, val placeSlot: Int, val steadiness: Double)

/**
 * The AI is a pure function of (state, difficulty, seed): the same inputs always give the
 * same turn. No wall clock, no shared RNG.
 *
 * - EASY: random among pulls with p < 1; 20% of the time picks the riskiest of 3 samples.
 *   Steadiness 0.35.
 * - MEDIUM: lowest own risk with small random tie-break noise; best-margin slot. 0.60.
 * - HARD: two-ply: among pulls within 5 risk points of its safest, pick the turn that makes
 *   the opponent's safest reply as risky as possible. Steadiness 0.80.
 *
 * No level ever picks a certain-collapse pull while another exists.
 */
object TowerAi {
    const val EASY_STEADINESS = 0.35
    const val MEDIUM_STEADINESS = 0.60
    const val HARD_STEADINESS = 0.80
    private const val HARD_WINDOW_POINTS = 5.0

    fun turn(state: TowerState, difficulty: Difficulty, seed: Long): AiTurn {
        val pulls = state.legalPulls()
        require(pulls.isNotEmpty()) { "AI asked to move with no legal pulls" }
        val nonCertain = pulls.filter { state.pullRisk(it, neutralSteadiness(difficulty)) < 1.0 }
        val candidates = nonCertain.ifEmpty { pulls }
        return when (difficulty) {
            Difficulty.EASY -> easyTurn(state, candidates, seed)
            Difficulty.MEDIUM -> mediumTurn(state, candidates, seed)
            Difficulty.HARD -> hardTurn(state, candidates, seed)
        }
    }

    /** Convenience for the facade API. */
    fun turn(game: TowerGame, difficulty: Difficulty, seed: Long): AiTurn =
        turn(game.state, difficulty, seed)

    private fun neutralSteadiness(d: Difficulty): Double = when (d) {
        Difficulty.EASY -> EASY_STEADINESS
        Difficulty.MEDIUM -> MEDIUM_STEADINESS
        Difficulty.HARD -> HARD_STEADINESS
    }

    private fun easyTurn(state: TowerState, candidates: List<BlockId>, seed: Long): AiTurn {
        val steadiness = EASY_STEADINESS
        val risky = MixHash.unit(seed, 1) < 0.20
        val pick: BlockId = if (risky && candidates.size >= 3) {
            // The riskiest of 3 samples.
            val i0 = (MixHash.unit(seed, 2) * candidates.size).toInt().coerceIn(0, candidates.size - 1)
            val i1 = (MixHash.unit(seed, 3) * candidates.size).toInt().coerceIn(0, candidates.size - 1)
            val i2 = (MixHash.unit(seed, 4) * candidates.size).toInt().coerceIn(0, candidates.size - 1)
            listOf(candidates[i0], candidates[i1], candidates[i2])
                .maxByOrNull { state.pullRisk(it, steadiness) }!!
        } else {
            val u = MixHash.unit(seed, 5)
            candidates[(u * candidates.size).toInt().coerceIn(0, candidates.size - 1)]
        }
        val slot = easyPlace(state)
        return AiTurn(pick, slot, steadiness)
    }

    private fun easyPlace(state: TowerState): Int {
        val slots = state.legalSlots()
        if (slots.isEmpty()) return 1
        val u = MixHash.unit(MixHash.hashString("easy-place"), state.moveIndex)
        return slots[(u * slots.size).toInt().coerceIn(0, slots.size - 1)]
    }

    private fun mediumTurn(state: TowerState, candidates: List<BlockId>, seed: Long): AiTurn {
        val steadiness = MEDIUM_STEADINESS
        // Lowest own risk with small random tie-break noise.
        val scored = candidates.map { id ->
            val risk = state.pullRisk(id, steadiness)
            val noise = (MixHash.unit(seed, id.index.coerceAtLeast(0) + 17) - 0.5) * 0.01
            id to risk + noise
        }
        val best = scored.minByOrNull { it.second }!!.first
        val after = (state.applyPull(best, steadiness) as? com.ardemos.wobblestack.engine.stability.MoveResult.Ok)?.state
            ?: return AiTurn(best, state.legalSlots().firstOrNull() ?: 1, steadiness)
        val slot = bestPlaceSlot(after)
        return AiTurn(best, slot, steadiness)
    }

    private fun hardTurn(state: TowerState, candidates: List<BlockId>, seed: Long): AiTurn {
        val steadiness = HARD_STEADINESS
        val scored = candidates.map { id -> id to state.pullRisk(id, steadiness) }
        val safest = scored.minOf { it.second }
        val window = scored.filter { it.second <= safest + HARD_WINDOW_POINTS / 100.0 }.map { it.first }
        // Among the window, pick the turn (pull + place) that makes the opponent's safest
        // reply as risky as possible.
        var bestTurn: Pair<BlockId, Int>? = null
        var bestValue = Double.NEGATIVE_INFINITY
        for (id in window) {
            val after = state.applyPull(id, steadiness)
            val placeResult = when (after) {
                is com.ardemos.wobblestack.engine.stability.MoveResult.Ok -> after.state
                else -> continue
            }
            val slot = bestPlaceSlot(placeResult)
            val placed = placeResult.applyPlace(slot, steadiness)
            val afterPlace = (placed as? com.ardemos.wobblestack.engine.stability.MoveResult.Ok)?.state
                ?: continue
            // Opponent's safest reply next turn.
            val replies = afterPlace.legalPulls()
            val oppValue = if (replies.isEmpty()) {
                Double.MAX_VALUE // opponent cannot move: they lose, great for us
            } else {
                replies.minOf { r -> afterPlace.pullRisk(r, HARD_STEADINESS) }
            }
            // Prefer high opponent risk; tie-break by our own low risk (already in window).
            val value = oppValue
            if (value > bestValue) {
                bestValue = value
                bestTurn = id to slot
            }
        }
        val (pick, slot) = bestTurn ?: run {
            val id = window.first()
            val after = state.applyPull(id, steadiness)
            val placeResult = (after as? com.ardemos.wobblestack.engine.stability.MoveResult.Ok)?.state ?: state
            id to bestPlaceSlot(placeResult)
        }
        return AiTurn(pick, slot, steadiness)
    }

    /** Slot that leaves the highest margin after the place. */
    private fun bestPlaceSlot(state: TowerState): Int {
        val slots = state.legalSlots()
        if (slots.isEmpty()) return 1
        var bestSlot = slots.first()
        var bestMargin = Double.NEGATIVE_INFINITY
        for (s in slots) {
            val r = state.applyPlace(s)
            val m = (r as? com.ardemos.wobblestack.engine.stability.MoveResult.Ok)?.state?.margin()
                ?: Double.NEGATIVE_INFINITY
            if (m > bestMargin) {
                bestMargin = m
                bestSlot = s
            }
        }
        return bestSlot
    }
}