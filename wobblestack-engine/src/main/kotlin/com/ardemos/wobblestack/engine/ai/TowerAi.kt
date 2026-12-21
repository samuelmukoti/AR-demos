package com.ardemos.wobblestack.engine.ai

import com.ardemos.wobblestack.engine.rules.BlockId
import com.ardemos.wobblestack.engine.rules.MixHash
import com.ardemos.wobblestack.engine.rules.RulesConfig
import com.ardemos.wobblestack.engine.rules.TowerGame
import com.ardemos.wobblestack.engine.stability.Move
import com.ardemos.wobblestack.engine.stability.TowerState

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
    private const val HARD_WINDOW_POINTS = 6.0
    private const val HARD_OWN_RISK_WEIGHT = 2.0

    fun turn(state: TowerState, difficulty: Difficulty, seed: Long): AiTurn {
        require(state.phase == TowerState.Phase.PULL && !state.collapsed) { "AI moves only at the start of a turn" }
        val pulls = state.legalPulls()
        require(pulls.isNotEmpty()) { "AI asked to move with no legal pulls" }
        // Key every random draw on the position (not the match seed or roll) as well as the AI seed, so a VM that passes the
        // match seed every turn still gets fresh, deterministic variety (review C, m2).
        val s = MixHash.hashParts(seed, state.moveIndex.toLong(), state.levels.contentHashCode().toLong())
        val nonCertain = pulls.filter { state.pullRisk(it, neutralSteadiness(difficulty)) < 1.0 }
        val candidates = nonCertain.ifEmpty { pulls }
        return when (difficulty) {
            Difficulty.EASY -> easyTurn(state, candidates, s)
            Difficulty.MEDIUM -> mediumTurn(state, candidates, s)
            Difficulty.HARD -> hardTurn(state, candidates, s)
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

    private fun pickIndex(u: Double, n: Int) = (u * n).toInt().coerceIn(0, n - 1)

    private fun easyTurn(state: TowerState, candidates: List<BlockId>, seed: Long): AiTurn {
        val steadiness = EASY_STEADINESS
        val risky = MixHash.unit(seed, 1) < 0.20
        val pick: BlockId = if (risky && candidates.size >= 3) {
            // The riskiest of 3 samples.
            listOf(2, 3, 4).map { candidates[pickIndex(MixHash.unit(seed, it), candidates.size)] }
                .maxByOrNull { state.pullRisk(it, steadiness) }!!
        } else {
            candidates[pickIndex(MixHash.unit(seed, 5), candidates.size)]
        }
        val after = state.previewPull(pick, steadiness)
        val slots = after.legalSlots()
        val slot = if (slots.isEmpty()) 1 else slots[pickIndex(MixHash.unit(seed, 6), slots.size)]
        return AiTurn(pick, slot, steadiness)
    }

    private fun mediumTurn(state: TowerState, candidates: List<BlockId>, seed: Long): AiTurn {
        val steadiness = MEDIUM_STEADINESS
        // Lowest own risk with small random tie-break noise.
        val best = candidates.minByOrNull { id ->
            state.pullRisk(id, steadiness) + (MixHash.unit(seed, id.index + 17) - 0.5) * 0.01
        }!!
        return AiTurn(best, bestPlaceSlot(state.previewPull(best, steadiness)), steadiness)
    }

    /**
     * Two-ply search on pure previews (no rolls are consulted, so the AI cannot see the future):
     * among pulls near its safest, choose the turn that leaves the opponent's safest reply as
     * risky as possible, discounted by its own pull + place risk.
     */
    private fun hardTurn(state: TowerState, candidates: List<BlockId>, seed: Long): AiTurn {
        val steadiness = HARD_STEADINESS
        val scored = candidates.map { id -> id to state.pullRisk(id, steadiness) }
        val safest = scored.minOf { it.second }
        val window = scored.filter { it.second <= safest + HARD_WINDOW_POINTS / 100.0 }
        var best: AiTurn? = null
        var bestValue = Double.NEGATIVE_INFINITY
        for ((id, ownPull) in window) {
            val held = state.previewPull(id, steadiness)
            for (slot in held.legalSlots()) {
                val ownPlace = held.placeRisk(slot)
                if (ownPlace >= 1.0) continue
                val next = held.previewPlace(slot) ?: continue
                val replies = next.legalPulls()
                val oppSafest = if (replies.isEmpty()) 1.0 else replies.minOf { next.pullRisk(it, MEDIUM_STEADINESS) }
                val noise = (MixHash.unit(seed, id.index * 7 + slot) - 0.5) * 1e-4
                val value = oppSafest - HARD_OWN_RISK_WEIGHT * (ownPull + ownPlace) + noise
                if (value > bestValue) { bestValue = value; best = AiTurn(id, slot, steadiness) }
            }
        }
        return best ?: window.first().first.let { id -> AiTurn(id, bestPlaceSlot(state.previewPull(id, steadiness)), steadiness) }
    }

    /** Slot that leaves the highest margin after the place (pure preview, no roll). */
    private fun bestPlaceSlot(held: TowerState): Int {
        val slots = held.legalSlots()
        if (slots.isEmpty()) return 1
        return slots.maxByOrNull { s ->
            val next = held.previewPlace(s)
            if (next == null || next.certainFailure() >= 0) Double.NEGATIVE_INFINITY else next.margin() - held.placeRisk(s)
        }!!
    }
}
