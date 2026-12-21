package com.ardemos.wobblestack.engine.stability

import com.ardemos.core.logic.Pose3
import com.ardemos.core.logic.Quats
import com.ardemos.core.logic.Vec3
import com.ardemos.wobblestack.engine.rules.BlockId
import com.ardemos.wobblestack.engine.rules.MixHash
import com.ardemos.wobblestack.engine.rules.RulesConfig
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min

/** Which way a level's blocks lie: long axis along x (X) or z (Z). Alternates per level. */
enum class Orientation { X, Z;
    fun alternated() = if (this == X) Z else X
}

/** A block sitting in the tower: level (0 = bottom) and slot (0..2, 1 = middle). */
data class Block(val id: BlockId) {
    val level: Int get() = id.level
    val slot: Int get() = id.slot
    /** Offset along this level's cross-axis: -1, 0, +1. */
    val offset: Int get() = slot - 1
    val isMiddle: Boolean get() = slot == 1
}

/** One input step of a turn. [seat] is the seat that applied it. */
sealed class Move {
    abstract val moveIndex: Int
    abstract val seat: Int
    data class Pull(
        override val moveIndex: Int,
        override val seat: Int,
        val blockId: BlockId,
        val steadiness: Double,
    ) : Move()

    data class Place(override val moveIndex: Int, override val seat: Int, val slot: Int) : Move()
}

/** Result of trying to apply a move. */
sealed class MoveResult {
    data class Ok(val state: TowerState) : MoveResult()
    data class Collapsed(val state: TowerState, val loserSeat: Int, val failingLevel: Int) : MoveResult()
    data class Rejected(val reason: String) : MoveResult()
}

/**
 * Immutable tower state: 18 levels of 3 blocks, alternating 90 degrees, slots 0,1,2.
 * Levels are bitmasks (bit 0 = slot 0); a removed block clears its bit.
 */
class TowerState private constructor(
    val config: RulesConfig,
    private val masks: IntArray,
    val heldBlock: BlockId?,
    /** Steadiness of the pull that took [heldBlock]; the place step reuses it (it is in the log). */
    val heldSteadiness: Double,
    val phase: Phase,
    val currentSeat: Int,
    val moveIndex: Int,
    val seatCount: Int,
    val seed: Long,
    val collapsed: Boolean,
    val loserSeat: Int,
    val failingLevel: Int,
    val turnNumber: Int,
) {
    enum class Phase { PULL, PLACE }

    /** Level bitmasks (bit 0 = slot 0). Returns a copy: the state stays immutable. */
    val levels: IntArray get() = masks.copyOf()
    internal val levelsInternal: IntArray get() = masks

    val levelCount: Int get() = masks.size

    /** Bitmask of one level. */
    fun levelMask(level: Int): Int = masks[level]

    fun isPresent(blockId: BlockId): Boolean =
        blockId.level in masks.indices && (masks[blockId.level] and (1 shl blockId.slot)) != 0

    /** Occupied slots of a level, sorted ascending. */
    fun occupancy(level: Int): List<Int> =
        if (level !in masks.indices) emptyList()
        else (0 until config.slotsPerLevel).filter { (masks[level] and (1 shl it)) != 0 }

    val topLevel: Int get() = masks.lastIndex

    /** The level a placed block lands on: the top level if it has a free slot, else a new level. */
    val placeLevel: Int
        get() = if (topLevelComplete()) topLevel + 1 else topLevel

    fun topLevelComplete(): Boolean = topLevel >= 0 && masks[topLevel] == FULL_MASK

    /** Every block currently standing, bottom-up. */
    fun standingBlocks(): List<Block> {
        val out = ArrayList<Block>(config.blockCount)
        for (lv in masks.indices) {
            for (s in 0 until config.slotsPerLevel) {
                if ((masks[lv] and (1 shl s)) != 0) out += Block(BlockId(lv, s))
            }
        }
        return out
    }

    /** Highest level index holding all 3 blocks, or -1. */
    val highestCompleteLevel: Int
        get() {
            var lv = topLevel
            while (lv >= 0) {
                if (masks[lv] == FULL_MASK) return lv
                lv--
            }
            return -1
        }

    /** Legal pull: any standing block on a level strictly below the highest complete level. */
    fun legalPulls(): List<BlockId> {
        val limit = highestCompleteLevel
        if (limit <= 0) return emptyList()
        val out = ArrayList<BlockId>()
        for (lv in 0 until limit) {
            for (s in 0 until config.slotsPerLevel) {
                if ((masks[lv] and (1 shl s)) != 0) out += BlockId(lv, s)
            }
        }
        return out
    }

    /** Legal place: free slots of the top level, or all slots when it is complete. */
    fun legalSlots(): List<Int> {
        val top = topLevel
        if (top < 0) return (0 until config.slotsPerLevel).toList()
        return if (masks[top] == FULL_MASK) {
            (0 until config.slotsPerLevel).toList()
        } else {
            (0 until config.slotsPerLevel).filter { (masks[top] and (1 shl it)) == 0 }
        }
    }

    /** Non-top levels with fewer than `weakenedThreshold` blocks. */
    fun weakenedLevels(): Int {
        var n = 0
        val top = topLevel
        for (lv in 0 until top) {
            if (Integer.bitCount(masks[lv]) < config.weakenedThreshold) n++
        }
        return n
    }

    /**
     * Structural rule: every level that carries blocks above must keep one of the occupancies
     * {0,1,2}, {0,1}, {1,2}, {0,2}, {1}. A lone edge {0}/{2} or empty falls.
     * Returns the failing level, or -1 when the tower stands.
     */
    fun structuralFailure(): Int {
        val top = topLevel
        for (lv in 0 until top) {
            val mask = masks[lv]
            val above = countAbove(lv)
            if (above == 0) continue
            val count = Integer.bitCount(mask)
            val ok = when (count) {
                3 -> true
                1 -> mask == MIDDLE_BIT
                2 -> mask == EDGE_PAIR_MASK || mask and MIDDLE_BIT != 0
                else -> false
            }
            if (!ok) return lv
        }
        return -1
    }

    /**
     * Centre-of-mass rule: for each level L with blocks above, the centre of mass of those
     * blocks along L's cross-axis (in offset units -1, 0, +1) must lie inside L's support
     * span [minOffset-0.5, maxOffset+0.5]. Only levels sharing L's orientation contribute
     * offsets; the rest contribute 0. Returns the failing level, or -1.
     */
    fun comFailure(): Int {
        val top = topLevel
        for (lv in 0 until top) {
            val n = countAbove(lv)
            if (n == 0) continue
            val com = comOf(lv, top) / n
            val occ = occupancy(lv)
            if (occ.isEmpty()) return lv
            val lo = occ.first() - 1 - 0.5
            val hi = occ.last() - 1 + 0.5
            if (com < lo || com > hi) return lv
        }
        return -1
    }

    /** Structural check first, then centre of mass. -1 when standing. */
    fun certainFailure(): Int {
        val s = structuralFailure()
        if (s >= 0) return s
        return comFailure()
    }

    /**
     * Margin: min over levels of (distance from the above-com to the nearer support span edge)
     * divided by 1.5, so a fresh tower has margin 1.0.
     */
    fun margin(): Double {
        val top = topLevel
        var best = Double.MAX_VALUE
        for (lv in 0..top) {
            val n = countAbove(lv)
            if (n == 0) continue
            val com = comOf(lv, top) / n
            val occ = occupancy(lv)
            if (occ.isEmpty()) continue
            val lo = occ.first() - 1 - 0.5
            val hi = occ.last() - 1 + 0.5
            val d = min(abs(com - lo), abs(hi - com))
            if (d < best) best = d
        }
        if (best == Double.MAX_VALUE) return 1.0
        return best / config.marginDivisor
    }

    /**
     * Wobble risk (chance collapse) for pulling [blockId] at [steadiness] in 0..1, evaluated
     * on the state after the pull. Returns 1.0 when the pull is a certain collapse.
     */
    fun pullRisk(blockId: BlockId, steadiness: Double): Double {
        if (!isPresent(blockId)) return 1.0
        val after = rawPull(blockId)
        if (after.certainFailure() >= 0) return 1.0
        val above = levelsAbove(blockId.level)
        val base = config.baseRisk +
            config.marginRisk * sq(1 - after.margin()) +
            weakenedTerm(after.weakenedLevels()) +
            config.abovePulledRisk * above
        return chance(base, steadiness, place = false)
    }

    /**
     * Wobble risk for placing the held block at [slot]. 1.0 when the place is a certain collapse.
     * The probe state ignores the roll (risk is the probability, not the outcome).
     */
    fun placeRisk(slot: Int, @Suppress("UNUSED_PARAMETER") steadiness: Double = heldSteadiness): Double {
        val held = heldBlock ?: return 1.0
        if (slot !in 0 until config.slotsPerLevel) return 1.0
        val after = rawPlace(slot) ?: return 1.0
        if (after.certainFailure() >= 0) return 1.0
        val base = config.baseRisk +
            config.marginRisk * sq(1 - after.margin()) +
            weakenedTerm(after.weakenedLevels())
        // The place reuses the pull's steadiness (recorded in the log and on the wire), so live
        // play, replay and the peer always agree. The parameter is kept for source compatibility.
        return chance(base, heldSteadiness, place = true)
    }

    /** Test/tooling hook: this state with its level masks replaced (module-internal). */
    internal fun withMasks(levels: IntArray): TowerState = copyWith(levels = levels.copyOf())

    /** Weakened-levels risk: convex, so the early game is calm and risk ramps late (see RulesConfig). */
    private fun weakenedTerm(weakened: Int): Double =
        config.weakenedRisk * Math.pow(weakened.toDouble(), config.weakenedExponent)

    /** The state after pulling [blockId], with no risk check and no roll (AI search, UI previews). */
    fun previewPull(blockId: BlockId, steadiness: Double = config.steadinessNeutral): TowerState =
        rawPull(blockId).copyWith(heldSteadiness = sanitize(steadiness))

    /** The state after placing the held block at [slot], with no roll; null when impossible. */
    fun previewPlace(slot: Int): TowerState? =
        if (heldBlock == null || slot !in legalSlots()) null
        else rawPlace(slot)?.copyWith(currentSeat = (currentSeat + 1) % seatCount, turnNumber = turnNumber + 1)

    /** State after removing [blockId] from its level, without any risk or roll check. */
    private fun rawPull(blockId: BlockId): TowerState {
        val mask = masks[blockId.level] and (1 shl blockId.slot).inv()
        val next = masks.copyOf().also { it[blockId.level] = mask }
        return copyWith(levels = next, heldBlock = blockId, phase = Phase.PLACE, moveIndex = moveIndex + 1)
    }

    /** State after placing the held block at [slot], without any risk or roll check. */
    private fun rawPlace(slot: Int): TowerState? {
        val target = placeLevel
        val next: IntArray
        if (target < masks.size) {
            next = masks.copyOf().also { it[target] = it[target] or (1 shl slot) }
        } else {
            // Tower reached its configured height: grow the levels array by one so the new
            // level is a real level above the complete top.
            next = masks.copyOf(masks.size + 1).also { it[it.lastIndex] = 1 shl slot }
        }
        return copyWith(levels = next, heldBlock = null, phase = Phase.PULL, moveIndex = moveIndex + 1)
    }

    private fun sanitize(steadiness: Double): Double =
        if (steadiness.isNaN()) config.steadinessNeutral else steadiness.coerceIn(0.0, 1.0)

    private fun chance(base: Double, steadiness: Double, place: Boolean): Double {
        val st = sanitize(steadiness)
        val scale = if (place) config.placeScale else 1.0
        return (base * (1.5 - st) * scale).coerceIn(0.0, config.maxRisk)
    }

    private fun sq(x: Double): Double {
        val c = x.coerceIn(0.0, 1.0)
        return c * c
    }

    /** Number of standing blocks strictly above [level]. */
    private fun countAbove(level: Int): Int {
        var n = 0
        for (lv in level + 1..topLevel) n += Integer.bitCount(masks[lv])
        return n
    }

    /** Signed offset sum of blocks above [level] that share its orientation. */
    private fun comOf(level: Int, top: Int): Double {
        var sum = 0
        for (i in level + 1..top) {
            if (((i - level) and 1) == 0) {
                val m = masks[i]
                for (s in 0 until config.slotsPerLevel) {
                    if ((m and (1 shl s)) != 0) sum += s - 1
                }
            }
        }
        return sum.toDouble()
    }

    /** Levels strictly above [level] that hold at least one block. */
    private fun levelsAbove(level: Int): Int {
        var n = 0
        for (lv in level + 1..topLevel) if (masks[lv] != 0) n++
        return n
    }

    /** Deterministic roll in [0,1) for a move: hash(matchSeed, moveIndex). */
    fun rollFor(moveIndex: Int, salt: Long = 0): Double = MixHash.unit(seed, moveIndex, salt)

    /** Collapse iff the deterministic roll for [moveIndex] lands below [p]. */
    fun collapses(p: Double, moveIndex: Int, salt: Long = 0): Boolean = rollFor(moveIndex, salt) < p

    private fun copyWith(
        levels: IntArray = this.masks,
        heldBlock: BlockId? = this.heldBlock,
        heldSteadiness: Double = this.heldSteadiness,
        phase: Phase = this.phase,
        currentSeat: Int = this.currentSeat,
        moveIndex: Int = this.moveIndex,
        collapsed: Boolean = this.collapsed,
        loserSeat: Int = this.loserSeat,
        failingLevel: Int = this.failingLevel,
        turnNumber: Int = this.turnNumber,
    ) = TowerState(config, levels, heldBlock, heldSteadiness, phase, currentSeat, moveIndex, seatCount, seed, collapsed, loserSeat, failingLevel, turnNumber)

    /**
     * Applies a pull. The pulled block leaves its level; the turn stays with this seat and
     * moves to the PLACE phase. Collapse is checked immediately.
     */
    fun applyPull(blockId: BlockId, steadiness: Double = config.steadinessNeutral): MoveResult {
        if (collapsed) return MoveResult.Rejected("game already collapsed")
        if (phase != Phase.PULL) return MoveResult.Rejected("already pulled; place the held block")
        if (blockId !in legalPulls()) return MoveResult.Rejected("illegal pull: $blockId")
        val mi = moveIndex
        val p = pullRisk(blockId, steadiness)
        if (p >= 1.0 || collapses(p, mi)) {
            val after = rawPull(blockId)
            val failing = after.certainFailure()
            val state = copyWith(
                levels = after.levelsInternal,
                heldBlock = null,
                phase = Phase.PULL,
                collapsed = true,
                loserSeat = currentSeat,
                failingLevel = if (failing >= 0) failing else blockId.level,
                moveIndex = mi + 1,
            )
            return MoveResult.Collapsed(state, currentSeat, state.failingLevel)
        }
        val after = rawPull(blockId)
        return MoveResult.Ok(
            copyWith(levels = after.levelsInternal, heldBlock = blockId, heldSteadiness = sanitize(steadiness), phase = Phase.PLACE, moveIndex = mi + 1)
        )
    }

    /**
     * Applies a place of the held block at [slot]; the turn passes to the next seat after a
     * successful place. Collapse is checked again. [rollIndex] selects the deterministic roll;
     * risk probing passes the current moveIndex so the probe matches the real move.
     */
    fun applyPlace(slot: Int, @Suppress("UNUSED_PARAMETER") steadiness: Double = heldSteadiness, rollIndex: Int = moveIndex): MoveResult {
        if (collapsed) return MoveResult.Rejected("game already collapsed")
        if (phase != Phase.PLACE) return MoveResult.Rejected("pull a block first")
        if (heldBlock == null) return MoveResult.Rejected("no held block")
        if (slot !in 0 until config.slotsPerLevel) return MoveResult.Rejected("slot out of range")
        if (slot !in legalSlots()) return MoveResult.Rejected("slot occupied: $slot")
        val target = placeLevel
        val mi = moveIndex
        val p = placeRisk(slot)
        val after = rawPlace(slot) ?: return MoveResult.Rejected("tower at configured height")
        if (p >= 1.0 || collapses(p, rollIndex, PLACE_SALT)) {
            val failing = after.certainFailure()
            val state = copyWith(
                levels = after.levelsInternal,
                heldBlock = null,
                phase = Phase.PULL,
                collapsed = true,
                loserSeat = currentSeat,
                failingLevel = if (failing >= 0) failing else target,
                moveIndex = mi + 1,
                turnNumber = turnNumber + 1,
            )
            return MoveResult.Collapsed(state, currentSeat, state.failingLevel)
        }
        return MoveResult.Ok(
            copyWith(
                levels = after.levelsInternal,
                heldBlock = null,
                heldSteadiness = config.steadinessNeutral,
                phase = Phase.PULL,
                currentSeat = (currentSeat + 1) % seatCount,
                moveIndex = mi + 1,
                turnNumber = turnNumber + 1,
            )
        )
    }

    /** Applies a wire move (used by sync replay and tests). Seat is validated against state. */
    fun applyMove(move: Move): MoveResult {
        if (move.moveIndex != moveIndex) return MoveResult.Rejected("moveIndex mismatch")
        if (move.seat != currentSeat) return MoveResult.Rejected("NOT_YOUR_TURN")
        return when (move) {
            is Move.Pull -> applyPull(move.blockId, move.steadiness)
            is Move.Place -> applyPlace(move.slot)
        }
    }

    /** The deterministic collapse roll for a move: hash(matchSeed, moveIndex), place salted. */
    fun rollFor(move: Move): Double = when (move) {
        is Move.Pull -> rollFor(move.moveIndex)
        is Move.Place -> rollFor(move.moveIndex, PLACE_SALT)
    }

    /** Stable hash of this state for lockstep validation. */
    fun stateHash(): Long {
        var h = MixHash.hashParts(MixHash.hashString("wobblestack-v1"), config.fingerprint().toLong(), seed)
        h = MixHash.mix64(h, masks.size)
        for (v in masks) h = MixHash.mix64(h, v)
        val hs = java.lang.Double.doubleToLongBits(heldSteadiness)
        h = MixHash.mix64(h, (hs ushr 32).toInt())
        h = MixHash.mix64(h, hs.toInt())
        h = MixHash.mix64(h, phase.ordinal)
        h = MixHash.mix64(h, currentSeat)
        h = MixHash.mix64(h, moveIndex)
        h = MixHash.mix64(h, heldBlock?.index ?: -1)
        h = MixHash.mix64(h, if (collapsed) 1 else 0)
        return h
    }

    /**
     * World pose of a standing or pulled block at 1x scale (metres): block is
     * 0.075 x 0.015 x 0.025 m; levels stack in y; orientation alternates 90 degrees;
     * slot offset runs along the level's cross-axis.
     */
    fun blockPose(blockId: BlockId, scale: Float = 1f): Pose3 {
        val lv = blockId.level
        val h = config.blockHeight * scale
        // Even levels: long axis along x, the three blocks side by side across z.
        // Odd levels: long axis along z (yaw 90°), side by side across x.
        // Blocks sit side by side by their depth (3 x 2.5 cm = one 7.5 cm block length).
        val alongX = lv and 1 == 0
        val crossOffset = (blockId.slot - 1) * config.blockDepth * scale
        val y = h / 2f + lv * h
        val pos = if (alongX) Vec3(0f, y, crossOffset) else Vec3(crossOffset, y, 0f)
        val rot = if (alongX) Quats.IDENTITY else Quats.yawDegrees(90f)
        return Pose3(pos, rot)
    }

    companion object {
        const val FULL_MASK = 0b111
        const val MIDDLE_BIT = 0b010
        const val EDGE_PAIR_MASK = 0b101
        const val PLACE_SALT = 0x5DEECE66DL

        fun fresh(config: RulesConfig, seatCount: Int, seed: Long, firstSeat: Int = 0): TowerState {
            require(seatCount in 2..4) { "seatCount must be 2..4" }
            require(firstSeat in 0 until seatCount) { "firstSeat out of range" }
            val levels = IntArray(config.levels) { FULL_MASK }
            return TowerState(
                config = config,
                masks = levels,
                heldBlock = null,
                heldSteadiness = config.steadinessNeutral,
                phase = Phase.PULL,
                currentSeat = firstSeat,
                moveIndex = 0,
                seatCount = seatCount,
                seed = seed,
                collapsed = false,
                loserSeat = -1,
                failingLevel = -1,
                turnNumber = 0,
            )
        }

        /** Rebuild a state from a move log (sync healing, replay, tests). */
        fun fromMoves(
            config: RulesConfig,
            seatCount: Int,
            seed: Long,
            moves: List<Move>,
            firstSeat: Int = 0,
        ): Pair<TowerState, MoveResult?> {
            var s = fresh(config, seatCount, seed, firstSeat)
            var failure: MoveResult? = null
            for (m in moves) {
                val r = s.applyMove(m)
                when (r) {
                    is MoveResult.Ok -> s = r.state
                    is MoveResult.Collapsed -> {
                        s = r.state
                        failure = r
                        break
                    }
                    is MoveResult.Rejected -> {
                        failure = r
                        break
                    }
                }
            }
            return s to failure
        }
    }
}