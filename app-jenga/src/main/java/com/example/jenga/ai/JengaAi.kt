package com.example.jenga.ai

import com.example.jenga.game.Block
import com.example.jenga.game.JengaGame
import com.example.jenga.game.Player
import com.example.jenga.game.TowerState
import kotlin.math.abs
import kotlin.random.Random

/**
 * Heuristic AI opponent.
 *
 * Strategy:
 *  - When PULLING: prefer edge blocks (slot 0/2), avoid middle blocks,
 *    prefer lower levels (safer), avoid blocks directly under gaps.
 *  - When PLACING: put blocks on top in the position that best restores
 *    stability (fills gaps in the top level).
 */
class JengaAi(private val difficulty: Difficulty = Difficulty.MEDIUM) {

    enum class Difficulty { EASY, MEDIUM, HARD }

    private val rng = Random(System.currentTimeMillis())

    data class AiMove(
        val type: MoveType,
        val blockId: Int? = null,
        val slot: Int? = null
    ) {
        enum class MoveType { PULL, PLACE }
    }

    fun decideMove(state: TowerState, game: JengaGame): AiMove {
        val blocksInHand = state.blocks.filter { it.isRemoved }

        return if (blocksInHand.isNotEmpty() && difficulty != Difficulty.EASY) {
            // Place the block that best balances the top level.
            val bestSlot = chooseBestPlacementSlot(state)
            AiMove(AiMove.MoveType.PLACE, blockId = blocksInHand.first().id, slot = bestSlot)
        } else {
            val candidate = chooseBlockToPull(state, game)
                ?: throw IllegalStateException("AI has no legal moves")
            AiMove(AiMove.MoveType.PULL, blockId = candidate.id)
        }
    }

    private fun chooseBlockToPull(state: TowerState, game: JengaGame): Block? {
        val legal = state.blocks.filter { state.isLegalMove(it) }
        if (legal.isEmpty()) return null

        val scored = legal.map { block ->
            var score = 0f

            // Edge blocks are safer to pull.
            score += if (block.slot == 1) 0f else 1f

            // Lower levels are safer.
            score += (1 - block.level.toFloat() / JengaGame.LEVELS) * difficultyBonus(0.5f)

            // Avoid weakening levels that have fewer remaining side blocks.
            val sameLevel = state.blocks.filter {
                it.level == block.level && !it.isRemoved && !it.isPlacedOnTop
            }
            if (sameLevel.size <= 2) score -= difficultyBonus(1f)

            // Difficulty noise: easy AI is more random.
            score += rng.nextFloat() * (1.5f - difficultyBonus(1f))

            block to score
        }

        return scored.maxByOrNull { it.second }?.first
    }

    private fun chooseBestPlacementSlot(state: TowerState): Int {
        val topLevel = state.topLevel
        val occupied = state.blocks
            .filter { it.level == topLevel && it.isPlacedOnTop }
            .map { it.slot }
            .toSet()
        val free = (0..2).filter { it !in occupied }
        return free.minByOrNull { slot ->
            // Prefer center slot (most support), then edges.
            abs(slot - 1) + rng.nextFloat() * 0.1f
        } ?: 1
    }

    private fun difficultyBonus(base: Float): Float = when (difficulty) {
        Difficulty.EASY -> base * 0.3f
        Difficulty.MEDIUM -> base * 0.7f
        Difficulty.HARD -> base
    }
}