package com.ardemos.kitewake.engine

import kotlin.math.abs

/** Pip's body at one instant: centre x, feet and crown heights, in game units. */
data class BodySample(val x: Float, val feet: Float, val crown: Float)

enum class Stance { RUN, JUMP, SLIDE }

/**
 * Lane stepping and the shared jump/slide axis. Steps are linear over 12 ticks; a jump follows
 * 1.3 × 4u(1−u); a slide folds Pip to 0.38 high for 45 ticks. A command arriving while its axis
 * is busy is buffered for up to 6 ticks, and runs as soon as the axis frees.
 */
class PlayerMotion {
    var lane = 0; private set
    var fromLane = 0; private set
    var stepLeft = 0; private set
    var stance = Stance.RUN; private set
    var stanceTicks = 0; private set
    private var bufferedStep = 0
    private var bufferedStepAge = 0
    private var bufferedVertical: Stance? = null
    private var bufferedVerticalAge = 0

    val horizontalBusy get() = stepLeft > 0
    val verticalBusy get() = stance != Stance.RUN
    val hasBuffered get() = bufferedStep != 0 || bufferedVertical != null

    fun restAt(l: Int) {
        lane = l; fromLane = l; stepLeft = 0; stance = Stance.RUN; stanceTicks = 0; clearBuffers()
    }

    fun clearBuffers() { bufferedStep = 0; bufferedVertical = null; bufferedStepAge = 0; bufferedVerticalAge = 0 }
    fun clearStepBuffer() { bufferedStep = 0; bufferedStepAge = 0 }

    /** Snaps to [l] with no step in progress (fork rejoin). Vertical motion continues. */
    fun recenter(l: Int = 0) { lane = l; fromLane = l; stepLeft = 0; clearStepBuffer() }

    /** Applies a motion command. Returns true when it started or was buffered. */
    fun apply(c: Command): Boolean = when (c) {
        is Command.Step -> step(c.dir)
        Command.Jump -> vertical(Stance.JUMP)
        Command.Slide -> vertical(Stance.SLIDE)
        else -> false
    }

    private fun step(dir: Int): Boolean {
        if (stepLeft > 0) {
            // Ignore an outward step at the edge even when buffered.
            if (lane + dir !in -1..1) return false
            bufferedStep = dir; bufferedStepAge = 0
            return true
        }
        val target = lane + dir
        if (target !in -1..1) return false
        fromLane = lane; lane = target; stepLeft = Tuning.STEP_TICKS
        return true
    }

    private fun vertical(s: Stance): Boolean {
        if (stance != Stance.RUN) { bufferedVertical = s; bufferedVerticalAge = 0; return true }
        stance = s; stanceTicks = 0
        return true
    }

    /** Runs buffered commands whose axis has freed. Call at the start of each tick. */
    fun startBuffered() {
        if (bufferedStep != 0 && stepLeft == 0) { val d = bufferedStep; bufferedStep = 0; step(d) }
        val bv = bufferedVertical
        if (bv != null && stance == Stance.RUN) { bufferedVertical = null; vertical(bv) }
    }

    /** Moves one tick. */
    fun advance() {
        if (stepLeft > 0) stepLeft--
        if (stance != Stance.RUN) stanceTicks++
        if (bufferedStep != 0 && ++bufferedStepAge > Tuning.BUFFER_TICKS) bufferedStep = 0
        if (bufferedVertical != null && ++bufferedVerticalAge > Tuning.BUFFER_TICKS) bufferedVertical = null
    }

    /** Ends a jump or slide at expiry. Call after collision for the tick (stance splits at ticks). */
    fun expire() {
        if (stance == Stance.JUMP && stanceTicks >= Tuning.JUMP_TICKS) { stance = Stance.RUN; stanceTicks = 0 }
        if (stance == Stance.SLIDE && stanceTicks >= Tuning.SLIDE_TICKS) { stance = Stance.RUN; stanceTicks = 0 }
    }

    val x: Float get() {
        if (stepLeft == 0) return Tuning.laneX(lane)
        val a = Tuning.laneX(fromLane); val b = Tuning.laneX(lane)
        return a + (b - a) * (Tuning.STEP_TICKS - stepLeft) / Tuning.STEP_TICKS
    }

    val feet: Float get() = if (stance == Stance.JUMP) jumpHeight(stanceTicks) else 0f

    val height: Float get() = if (stance == Stance.SLIDE) Tuning.SLIDE_HEIGHT else Tuning.STAND_HEIGHT

    fun sample() = BodySample(x, feet, feet + height)

    fun copy(): PlayerMotion = PlayerMotion().also {
        it.lane = lane; it.fromLane = fromLane; it.stepLeft = stepLeft; it.stance = stance; it.stanceTicks = stanceTicks
        it.bufferedStep = bufferedStep; it.bufferedStepAge = bufferedStepAge
        it.bufferedVertical = bufferedVertical; it.bufferedVerticalAge = bufferedVerticalAge
    }

    fun stateHash(): Int = ((((lane * 31 + fromLane) * 31 + stepLeft) * 31 + stance.ordinal) * 31 + stanceTicks) * 31 +
        bufferedStep * 7 + (bufferedVertical?.ordinal ?: 9)

    companion object {
        fun jumpHeight(elapsed: Int): Float {
            val u = elapsed.toFloat() / Tuning.JUMP_TICKS
            return if (u <= 0f || u >= 1f) 0f else Tuning.JUMP_HEIGHT * 4f * u * (1f - u)
        }
    }
}

/** Result of sweeping Pip against one row over one tick. */
data class SweepResult(val hit: Boolean, val zOverlap: Boolean, val minClearance: Float)

/**
 * Swept collision. Over a tick the row's relative z, Pip's x, feet and crown move linearly from
 * the start sample to the end sample. Each overlap condition gives an open interval of the tick
 * parameter s ∈ [0,1]; a hit needs all three open intervals to intersect inside the tick, so
 * positive overlap damages and exact tangency clears. No tunnelling: the whole tick is covered.
 */
object Collision {
    private const val INF = Float.POSITIVE_INFINITY

    /** Open interval of s where lo < p0 + (p1 − p0)·s < hi, as (a, b); empty when a ≥ b. */
    private fun interval(p0: Float, p1: Float, lo: Float, hi: Float): Pair<Float, Float> {
        val dp = p1 - p0
        if (dp == 0f) return if (p0 > lo && p0 < hi) (-INF to INF) else (INF to -INF)
        val t1 = (lo - p0) / dp; val t2 = (hi - p0) / dp
        return minOf(t1, t2) to maxOf(t1, t2)
    }

    /** Closed interval of s where |relZ(s)| ≤ hd, clipped to [0,1], or null. */
    private fun closedZ(z0: Float, z1: Float, hd: Float): Pair<Float, Float>? {
        val dz = z1 - z0
        if (dz == 0f) return if (abs(z0) <= hd) 0f to 1f else null
        val t1 = (-hd - z0) / dz; val t2 = (hd - z0) / dz
        val a = maxOf(0f, minOf(t1, t2)); val b = minOf(1f, maxOf(t1, t2))
        return if (a <= b) a to b else null
    }

    fun partHit(part: GatePart, z0: Float, z1: Float, s0: BodySample, s1: BodySample): Boolean {
        val hd = part.halfDepth + Tuning.PIP_HALF_DEPTH
        val hw = Tuning.PIP_HALF_WIDTH
        val iz = interval(z0, z1, -hd, hd)
        val ix = interval(s0.x, s1.x, part.minX - hw, part.maxX + hw)
        // Vertical: feet < top and crown > bottom.
        val iFeet = interval(s0.feet, s1.feet, -INF, part.maxY)
        val iCrown = interval(s0.crown, s1.crown, part.minY, INF)
        val a = maxOf(maxOf(iz.first, ix.first), maxOf(iFeet.first, iCrown.first))
        val b = minOf(minOf(iz.second, ix.second), minOf(iFeet.second, iCrown.second))
        return a < b && a < 1f && b > 0f
    }

    /**
     * Minimum clearance between Pip and [part] while their z extents overlap during the tick
     * (positive = separated). Clearance is the larger of the lateral and vertical gaps; it is a
     * max of linear functions, so its minimum lies at an interval end or a pairwise crossing.
     */
    fun partClearance(part: GatePart, z0: Float, z1: Float, s0: BodySample, s1: BodySample): Float {
        val hd = part.halfDepth + Tuning.PIP_HALF_DEPTH
        val (a, b) = closedZ(z0, z1, hd) ?: return INF
        val hw = part.halfWidth + Tuning.PIP_HALF_WIDTH
        val cx = part.centerX
        // Linear pieces f(s) = c + m·s.
        val cs = floatArrayOf(s0.x - cx - hw, -(s0.x - cx) - hw, s0.feet - part.maxY, part.minY - s0.crown)
        val ms = floatArrayOf(s1.x - s0.x, -(s1.x - s0.x), s1.feet - s0.feet, -(s1.crown - s0.crown))
        fun clearance(s: Float): Float { var m = -INF; for (i in 0..3) m = maxOf(m, cs[i] + ms[i] * s); return m }
        var best = minOf(clearance(a), clearance(b))
        for (i in 0..3) for (j in i + 1..3) {
            val dm = ms[i] - ms[j]
            if (dm == 0f) continue
            val s = (cs[j] - cs[i]) / dm
            if (s > a && s < b) best = minOf(best, clearance(s))
        }
        return best
    }

    /** Sweeps every part of [row]. [z0]/[z1] are the row centre's distance ahead of Pip, metres. */
    fun sweep(row: Row, z0: Float, z1: Float, s0: BodySample, s1: BodySample): SweepResult {
        var hit = false; var overlap = false; var clear = INF
        for (p in row.parts) {
            if (partHit(p, z0, z1, s0, s1)) hit = true
            val c = partClearance(p, z0, z1, s0, s1)
            if (c != INF) { overlap = true; clear = minOf(clear, c) }
        }
        return SweepResult(hit, overlap, clear)
    }

    /**
     * Pickup test at the z crossing: within 0.55 laterally and 0.40 vertically of Pip's body
     * interval [feet, crown]. [s] is the crossing parameter within the tick.
     */
    fun collects(pickupX: Float, pickupY: Float, s: Float, s0: BodySample, s1: BodySample, ignoreLateral: Boolean): Boolean {
        val x = s0.x + (s1.x - s0.x) * s
        val feet = s0.feet + (s1.feet - s0.feet) * s
        val crown = s0.crown + (s1.crown - s0.crown) * s
        val lateralOk = ignoreLateral || abs(x - pickupX) <= Tuning.SPOOL_LATERAL
        val dv = when {
            pickupY < feet -> feet - pickupY
            pickupY > crown -> pickupY - crown
            else -> 0f
        }
        return lateralOk && dv <= Tuning.SPOOL_VERTICAL
    }
}
