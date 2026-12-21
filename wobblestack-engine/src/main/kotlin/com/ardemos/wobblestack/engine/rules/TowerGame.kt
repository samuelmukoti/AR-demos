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
    /** Set when a player resigned (the game is then over without a collapse). */
    val resignedSeat: Int = -1,
    val firstSeat: Int = 0,
) {
    val currentSeat: Int get() = state.currentSeat
    val seatCount: Int get() = state.seatCount
    val moveIndex: Int get() = state.moveIndex
    val isOver: Boolean get() = result() != null

    /** Which step the player to move is on. */
    val phase: TowerState.Phase get() = state.phase
    /** The block pulled this turn and waiting to be placed, if any. */
    val heldBlock: BlockId? get() = state.heldBlock
    /** The level a placed block lands on. */
    val placeLevel: Int get() = state.placeLevel
    /** Number of completed turns (pull + place). */
    val turnNumber: Int get() = state.turnNumber

    fun isLegalPull(blockId: BlockId): Boolean = !isOver && state.phase == TowerState.Phase.PULL && blockId in state.legalPulls()

    /** Where a block placed at [slot] would sit (for ghost placement previews). */
    fun placePose(slot: Int, scale: Float = 1f): Pose3 = state.blockPose(BlockId(placeLevel, slot), scale)

    /** A move attempt plus the game after it (== this when rejected). */
    data class Step(val game: TowerGame, val result: MoveResult)

    fun tryPull(blockId: BlockId, steadiness: Double = config.steadinessNeutral): Step {
        if (isOver) return Step(this, MoveResult.Rejected("game over"))
        val r = state.applyPull(blockId, steadiness)
        val g = when (r) {
            is MoveResult.Rejected -> this
            else -> TowerGame(stateOf(r), config, players, history + Move.Pull(moveIndex, currentSeat, blockId, steadiness), resignedSeat, firstSeat)
        }
        return Step(g, r)
    }

    fun tryPlace(slot: Int): Step {
        if (isOver) return Step(this, MoveResult.Rejected("game over"))
        val r = state.applyPlace(slot)
        val g = when (r) {
            is MoveResult.Rejected -> this
            else -> TowerGame(stateOf(r), config, players, history + Move.Place(moveIndex, currentSeat, slot), resignedSeat, firstSeat)
        }
        return Step(g, r)
    }

    private fun stateOf(r: MoveResult): TowerState = when (r) {
        is MoveResult.Ok -> r.state
        is MoveResult.Collapsed -> r.state
        is MoveResult.Rejected -> state
    }

    /** The game with [seat]'s resignation recorded: [result] then reports [GameResult.Resigned]. */
    fun resigned(seat: Int): TowerGame {
        require(seat in 0 until seatCount)
        if (isOver) return this
        return TowerGame(state, config, players, history, seat, firstSeat)
    }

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
        // Illegal blocks (e.g. on the top levels) are never "safe": report them as certain.
        val p = if (blockId in state.legalPulls()) state.pullRisk(blockId, steadiness) else 1.0
        val band = when {
            p >= RECKLESS_AT -> RiskBand.RECKLESS
            p >= RISKY_AT -> RiskBand.RISKY
            else -> RiskBand.SAFE
        }
        return RiskInfo(p, band)
    }

    /** Risk of placing at [slot] with the held block (uses the pull's steadiness; [steadiness] is ignored). */
    fun riskOfPlace(slot: Int, @Suppress("UNUSED_PARAMETER") steadiness: Double = config.steadinessNeutral): RiskInfo {
        val p = state.placeRisk(slot)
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
    fun pull(blockId: BlockId, steadiness: Double = config.steadinessNeutral): TowerGame = tryPull(blockId, steadiness).game

    /**
     * Step 2: place the held block at [slot]. The turn passes afterwards. The place reuses the
     * pull's steadiness (so replay and peers agree); [steadiness] is ignored.
     */
    fun place(slot: Int, @Suppress("UNUSED_PARAMETER") steadiness: Double = config.steadinessNeutral): TowerGame = tryPlace(slot).game

    /** Same as [pull] but with the rejection reason, for UI and protocol layers. */
    fun pullResult(blockId: BlockId, steadiness: Double = config.steadinessNeutral): MoveResult =
        if (isOver) MoveResult.Rejected("game over") else state.applyPull(blockId, steadiness)

    /** Same as [place] but with the rejection reason. */
    fun placeResult(slot: Int, @Suppress("UNUSED_PARAMETER") steadiness: Double = config.steadinessNeutral): MoveResult =
        if (isOver) MoveResult.Rejected("game over") else state.applyPlace(slot)

    /** A player resigns; they lose. */
    fun resign(seat: Int): GameResult {
        require(seat in 0 until seatCount)
        return GameResult.Resigned(seat)
    }

    /** Result of the match, or null while it is still running. */
    fun result(): GameResult? {
        if (resignedSeat >= 0) return GameResult.Resigned(resignedSeat)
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

        fun newGame(seed: Long, config: RulesConfig = RulesConfig.DEFAULT, players: List<String>, firstSeat: Int = 0): TowerGame {
            require(players.size in 2..4) { "need 2..4 players" }
            return TowerGame(TowerState.fresh(config, players.size, seed, firstSeat), config, players, emptyList(), -1, firstSeat)
        }

        /** Rebuild from a seed and a move log (lockstep sync, tests). */
        fun fromMoves(
            seed: Long,
            config: RulesConfig = RulesConfig.DEFAULT,
            players: List<String>,
            moves: List<Move>,
            firstSeat: Int = 0,
        ): TowerGame = replay(seed, config, players, moves, firstSeat).first

        /**
         * Rebuild from a move log and report where it stopped. The returned game's history is
         * the applied prefix only (a rejected move is not included), so history always matches state.
         */
        fun replay(
            seed: Long,
            config: RulesConfig = RulesConfig.DEFAULT,
            players: List<String>,
            moves: List<Move>,
            firstSeat: Int = 0,
        ): Pair<TowerGame, MoveResult?> {
            val (state, failure) = TowerState.fromMoves(config, players.size, seed, moves, firstSeat)
            val applied = if (failure is MoveResult.Rejected) moves.take(state.moveIndex) else moves.take(state.moveIndex)
            return TowerGame(state, config, players, applied, -1, firstSeat) to failure
        }
    }
}