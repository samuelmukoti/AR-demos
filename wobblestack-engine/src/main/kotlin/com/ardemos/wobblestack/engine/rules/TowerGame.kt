package com.ardemos.wobblestack.engine.rules

import com.ardemos.core.logic.Pose3
import com.ardemos.wobblestack.engine.stability.Block
import com.ardemos.wobblestack.engine.stability.Move
import com.ardemos.wobblestack.engine.stability.MoveResult
import com.ardemos.wobblestack.engine.stability.TowerState

/**
 * Risk band shown to the player before they commit a pull.
 */
enum class RiskBand { SAFE, RISKY, RECKLESS }

/** Probability plus its display band for one candidate pull. */
data class RiskInfo(val probability: Double, val band: RiskBand)

/** Outcome of a finished or resigned game. */
sealed class GameResult {
    /** Toppler lost; winners are the other seats. */
    data class Collapsed(val loserSeat: Int, val turnsSurvived: Int, val tallestLevel: Int) : GameResult()
    data class Resigned(val loserSeat: Int) : GameResult()
    /** Nobody wins: connection problem or forfeit-to-silence with no agreed loser. */
    data class NoContest(val reason: String) : GameResult()
    data class NoLegalMoves(val loserSeat: Int) : GameResult()
}

/**
 * The pure, immutable game facade. One [TowerGame] is one match: a seed, a config, a seat
 * count and a move log. [pull] and [place] never mutate; they return a new [TowerGame].
 *
 * Turn flow per player: pull(blockId, steadiness) then place(slot). The turn passes only
 * after the place. A collapse on either step ends the match and names the loser.
 */
class TowerGame private constructor(
    val state: TowerState,
    val config: RulesConfig,
    val players: List<String>,
    val history: List<Move>,
) {
    val currentSeat: Int get() = state.currentSeat
    val seatCount: Int get() = state.seatCount
    val moveIndex: Int get() = state.moveIndex
    val isOver: Boolean get() = state.collapsed || history.isEmpty() && state.legalPulls().isEmpty()

    /** Every legal pull right now. */
    fun legalPulls(): List<BlockId> = state.legalPulls()

    /** Every legal place slot right now. */
    fun legalSlots(): List<Int> = state.legalSlots()

    /** Current tower margin m (1.0 fresh). */
    fun margin(): Double = state.margin()

    /** Stable state hash for lockstep validation. */
    fun stateHash(): Long = state.stateHash()

    /** World pose (metres at 1x) of a block, for rendering and picking. */
    fun blockPose(blockId: BlockId, scale: Float = 1f): Pose3 = state.blockPose(blockId, scale)

    /** All standing blocks with poses, bottom-up. */
    fun standingParts(scale: Float = 1f): List<Pair<Block, Pose3>> =
        state.standingBlocks().map { it to state.blockPose(it.id, scale) }

    /** Risk of pulling [blockId] at [steadiness]: probability plus SAFE/RISKY/RECKLESS band. */
    fun riskOfPull(blockId: BlockId, steadiness: Double = config.steadinessNeutral): RiskInfo {
        val p = state.pullRisk(blockId, steadiness)
        val band = when {
            p >= RECKLESS_AT -> RiskBand.RECKLESS
            p >= RISKY_AT -> RiskBand.RISKY
            else -> RiskBand.SAFE
        }
        return RiskInfo(p, band)
    }

    /** Risk of placing at [slot] with the held block, for the same UI affordance. */
    fun riskOfPlace(slot: Int, steadiness: Double = config.steadinessNeutral): RiskInfo {
        val p = state.placeRisk(slot, steadiness)
        val band = when {
            p >= RECKLESS_AT -> RiskBand.RECKLESS
            p >= RISKY_AT -> RiskBand.RISKY
            else -> RiskBand.SAFE
        }
        return RiskInfo(p, band)
    }

    /**
     * Step 1 of the current player's turn: pull [blockId] out at [steadiness].
     * Rejected when illegal, when a block is already held, or when the game is over.
     */
    fun pull(blockId: BlockId, steadiness: Double = config.steadinessNeutral): TowerGame {
        if (state.collapsed) return this
        if (state.phase != TowerState.Phase.PULL) return this
        if (blockId !in state.legalPulls()) return this
        val r = state.applyPull(blockId, steadiness)
        return when (r) {
            is MoveResult.Ok -> TowerGame(r.state, config, players, history + Move.Pull(moveIndex, currentSeat, blockId, steadiness))
            is MoveResult.Collapsed -> TowerGame(r.state, config, players, history + Move.Pull(moveIndex, currentSeat, blockId, steadiness))
            is MoveResult.Rejected -> this
        }
    }

    /** Step 2: place the held block at [slot]. The turn passes afterwards. */
    fun place(slot: Int, steadiness: Double = config.steadinessNeutral): TowerGame {
        if (state.collapsed) return this
        if (state.phase != TowerState.Phase.PLACE) return this
        if (slot !in state.legalSlots()) return this
        val r = state.applyPlace(slot, steadiness)
        return when (r) {
            is MoveResult.Ok -> TowerGame(r.state, config, players, history + Move.Place(moveIndex, currentSeat, slot))
            is MoveResult.Collapsed -> TowerGame(r.state, config, players, history + Move.Place(moveIndex, currentSeat, slot))
            is MoveResult.Rejected -> this
        }
    }

    /** Same as [pull] but with the rejection reason, for UI and protocol layers. */
    fun pullResult(blockId: BlockId, steadiness: Double = config.steadinessNeutral): MoveResult =
        state.applyPull(blockId, steadiness)

    /** Same as [place] but with the rejection reason. */
    fun placeResult(slot: Int, steadiness: Double = config.steadinessNeutral): MoveResult =
        state.applyPlace(slot, steadiness)

    /** A player resigns; they lose. */
    fun resign(seat: Int): GameResult {
        require(seat in 0 until seatCount)
        return GameResult.Resigned(seat)
    }

    /** Result of the match, or null while it is still running. */
    fun result(): GameResult? {
        if (state.collapsed) {
            val tallest = state.levels.indices.sumOf { if (state.levels[it] != 0) 1 else 0 }
            return GameResult.Collapsed(state.loserSeat, state.turnNumber, tallest)
        }
        if (state.legalPulls().isEmpty() && state.phase == TowerState.Phase.PULL) {
            return GameResult.NoLegalMoves(state.currentSeat)
        }
        return null
    }

    /** Winners given the result: everyone but the loser. */
    fun winners(result: GameResult): List<Int> = when (result) {
        is GameResult.Collapsed -> (0 until seatCount).filter { it != result.loserSeat }
        is GameResult.Resigned -> (0 until seatCount).filter { it != result.loserSeat }
        is GameResult.NoLegalMoves -> (0 until seatCount).filter { it != result.loserSeat }
        is GameResult.NoContest -> emptyList()
    }

    companion object {
        const val RISKY_AT = 0.15
        const val RECKLESS_AT = 0.40

        fun newGame(seed: Long, config: RulesConfig = RulesConfig.DEFAULT, players: List<String>): TowerGame {
            require(players.size in 2..4) { "need 2..4 players" }
            return TowerGame(TowerState.fresh(config, players.size, seed), config, players, emptyList())
        }

        /** Rebuild from a seed and a move log (lockstep sync, tests). */
        fun fromMoves(
            seed: Long,
            config: RulesConfig = RulesConfig.DEFAULT,
            players: List<String>,
            moves: List<Move>,
        ): TowerGame {
            val (state, _) = TowerState.fromMoves(config, players.size, seed, moves)
            return TowerGame(state, config, players, moves)
        }
    }
}