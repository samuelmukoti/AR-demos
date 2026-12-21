package com.ardemos.kitewake.engine

import com.ardemos.core.logic.SeededHash

/** Fixed tuning for the simulation. Game units are metres; ticks are 1/60 s of active play. */
object Tuning {
    const val HZ = 60
    const val LANE_SPACING = 1.4f
    const val STEP_TICKS = 12
    const val JUMP_TICKS = 48
    const val JUMP_HEIGHT = 1.3f
    const val SLIDE_TICKS = 45
    const val STAND_HEIGHT = 1.10f
    const val SLIDE_HEIGHT = 0.38f
    const val PIP_HALF_WIDTH = 0.25f
    const val PIP_HALF_DEPTH = 0.20f
    const val BUFFER_TICKS = 6
    const val IMMUNITY_TICKS = 72
    const val START_CLEAR_TICKS = 240
    const val FORK_LEAD_TICKS = 144
    const val FORK_RESERVE_BEFORE = 204
    const val FORK_RESERVE_AFTER = 144
    const val GRAZE_MAX = 0.12f
    const val KNOTS_MAX = 3
    const val REPAIR_ROWS = 8
    const val SPOOL_GAP_TICKS = 15
    const val SPOOL_LATERAL = 0.55f
    const val SPOOL_VERTICAL = 0.40f
    const val CAPSULE_EVERY = 6
    const val RENDER_AHEAD_M = 40f
    const val RENDER_BEHIND_M = 4f
    const val GENERATE_AHEAD_MM = 48_000L
    const val BOT_LEAD_TICKS = 24
    const val BOT_FORK_LEAD_TICKS = 60
    const val TURN_VISUAL_TICKS = 39
    const val FOCUS_COOLDOWN_TICKS = 60
    const val FOCUS_MIN_TICKS = 18
    const val FOCUS_MAX_TICKS = 72

    fun laneX(lane: Int): Float = lane * LANE_SPACING
}

/** Speed and difficulty bands as functions of active ticks. Integer maths only. */
object SpeedProfile {
    private val T = intArrayOf(0, 1200, 3600, 7200, 10800)
    private val V = intArrayOf(7000, 9000, 12000, 15000, 16000)
    const val MAX_MM_S = 16000
    const val MIN_MM_S = 7000

    fun mmPerS(tick: Int): Int {
        if (tick <= 0) return V[0]
        if (tick >= T.last()) return V.last()
        var i = 0
        while (tick >= T[i + 1]) i++
        return V[i] + ((V[i + 1] - V[i]).toLong() * (tick - T[i]) / (T[i + 1] - T[i])).toInt()
    }

    /** Ticks between ordinary rows, by band of the current row. */
    fun rowSpacing(tick: Int): Int = when {
        tick < 1200 -> 168
        tick < 3600 -> 132
        tick < 7200 -> 102
        tick < 10800 -> 90
        else -> 81
    }

    /** Ticks from a fork at [tick] to the next fork. */
    fun forkInterval(tick: Int): Int = when {
        tick < 3600 -> 1200
        tick < 7200 -> 960
        tick < 10800 -> 840
        else -> 720
    }

    const val FIRST_FORK_TICK = 1200
    val BAND_STARTS = intArrayOf(0, 1200, 3600, 7200, 10800)
}

/**
 * Cumulative distance in millimetres after N active ticks. Each tick adds speed/60 with the
 * remainder carried, so player motion and gate placement use exactly the same integral.
 */
class DistanceTable {
    private var dist = LongArray(4096)
    private var computed = 0 // dist[0..computed] valid
    private var remainder = 0

    fun at(tick: Int): Long {
        require(tick >= 0)
        while (computed < tick) {
            if (computed + 1 >= dist.size) dist = dist.copyOf(dist.size * 2)
            val acc = remainder + SpeedProfile.mmPerS(computed)
            dist[computed + 1] = dist[computed] + acc / Tuning.HZ
            remainder = acc % Tuning.HZ
            computed++
        }
        return dist[tick]
    }

    companion object {
        /** Shared immutable integral (the function is the same for every run). */
        val SHARED: DistanceTable get() = holder.get()
        private val holder = ThreadLocal.withInitial { DistanceTable() }
    }
}

enum class RowKind { SINGLE, TWIN, RIPPLE, COMB, FORK, TRAIL, CLEAR }

enum class PowerType { SHELL, DRAFT, DUET }

/** One solid collision part, in game units relative to the row centre line. */
data class GatePart(val minX: Float, val maxX: Float, val minY: Float, val maxY: Float, val halfDepth: Float) {
    val centerX get() = (minX + maxX) / 2f
    val halfWidth get() = (maxX - minX) / 2f
}

/** What a scripted training row asks of the player. */
enum class TeachAction { STEP_LEFT, STEP_RIGHT, JUMP, SLIDE, DODGE, ACTIVATE, TURN }

/**
 * A row ("gate") on the course. [tick] is the active tick at which Pip's centre reaches the row
 * centre; [distMm] the course distance of the row centre.
 */
class Row(
    val id: Int,
    val kind: RowKind,
    val lane: Int,
    val tick: Int,
    val distMm: Long,
    /** Fork only: which side (-1 left / +1 right) carries the gold diamond. */
    val goldSide: Int = 0,
    /** Training: what this row teaches, null for live rows. */
    val teach: TeachAction? = null,
    /** Training rows before 38 s freeze instead of damaging. */
    val forgiving: Boolean = false,
) {
    val parts: List<GatePart> = partsFor(kind, lane)
    val isObstacle get() = kind == RowKind.SINGLE || kind == RowKind.TWIN || kind == RowKind.RIPPLE || kind == RowKind.COMB
    val maxHalfDepth: Float get() = parts.maxOfOrNull { it.halfDepth } ?: 0f

    /** Lanes blocked by this row (for routing). */
    fun blocks(l: Int): Boolean = when (kind) {
        RowKind.SINGLE -> l == lane
        RowKind.TWIN -> l != 0
        else -> false
    }

    override fun toString() = "Row($id,$kind,lane=$lane,tick=$tick)"

    companion object {
        const val BOBBIN_W = 1.10f; const val BOBBIN_H = 2.8f; const val BOBBIN_D = 0.50f
        const val RIPPLE_H = 0.46f; const val COMB_LOW = 0.62f; const val COMB_HIGH = 3.0f
        const val FULL_W = 4.2f; const val FULL_D = 0.40f

        fun partsFor(kind: RowKind, lane: Int): List<GatePart> {
            fun bobbin(l: Int) = Tuning.laneX(l).let { GatePart(it - BOBBIN_W / 2, it + BOBBIN_W / 2, 0f, BOBBIN_H, BOBBIN_D / 2) }
            return when (kind) {
                RowKind.SINGLE -> listOf(bobbin(lane))
                RowKind.TWIN -> listOf(bobbin(-1), bobbin(1))
                RowKind.RIPPLE -> listOf(GatePart(-FULL_W / 2, FULL_W / 2, 0f, RIPPLE_H, FULL_D / 2))
                RowKind.COMB -> listOf(GatePart(-FULL_W / 2, FULL_W / 2, COMB_LOW, COMB_HIGH, FULL_D / 2))
                else -> emptyList()
            }
        }
    }
}

enum class PickupKind { SPOOL, CAPSULE }

/** A spool or power capsule. Collected when Pip crosses [distMm] close enough. */
class Pickup(
    val id: Int,
    val kind: PickupKind,
    val lane: Int,
    val y: Float,
    val tick: Int,
    val distMm: Long,
    val power: PowerType? = null,
    val rowId: Int,
) {
    val x get() = Tuning.laneX(lane)
    var collected = false
    var missed = false
}

/** A scripted training row. Seconds are active-time seconds from the start of the run. */
data class ScriptRow(val atTick: Int, val kind: RowKind, val lane: Int, val teach: TeachAction?, val forgiving: Boolean, val goldSide: Int = -1)

data class ScriptPickup(val atTick: Int, val lane: Int, val y: Float, val power: PowerType? = null)

/** The first 60 seconds of the first Free Flight. */
object TrainingScript {
    private fun s(sec: Double) = (sec * 60).toInt()
    const val LIVE_FROM_TICK = 38 * 60
    const val END_TICK = 60 * 60
    const val SHELL_GRANT_TICK = 29 * 60

    val rows = listOf(
        ScriptRow(s(6.0), RowKind.TRAIL, -1, TeachAction.STEP_LEFT, true),
        ScriptRow(s(11.0), RowKind.SINGLE, -1, TeachAction.STEP_RIGHT, true),
        ScriptRow(s(16.0), RowKind.RIPPLE, 0, TeachAction.JUMP, true),
        ScriptRow(s(21.0), RowKind.COMB, 0, TeachAction.SLIDE, true),
        ScriptRow(s(26.0), RowKind.SINGLE, 0, TeachAction.DODGE, true),
        ScriptRow(s(31.5), RowKind.CLEAR, 0, TeachAction.ACTIVATE, true),
        ScriptRow(s(36.0), RowKind.FORK, 0, TeachAction.TURN, true, goldSide = 1),
        ScriptRow(s(41.0), RowKind.SINGLE, 1, null, false),
        ScriptRow(s(46.0), RowKind.TWIN, 0, null, false),
        ScriptRow(s(49.0), RowKind.RIPPLE, 0, null, false),
        ScriptRow(s(52.0), RowKind.SINGLE, 0, null, false),
        ScriptRow(s(55.0), RowKind.COMB, 0, null, false),
        ScriptRow(s(59.0), RowKind.FORK, 0, null, false, goldSide = -1),
    )

    val pickups = listOf(
        ScriptPickup(s(2.0), 0, 0.30f), ScriptPickup(s(2.4), 0, 0.30f), ScriptPickup(s(2.8), 0, 0.30f),
        ScriptPickup(s(6.0), -1, 0.30f), ScriptPickup(s(6.3), -1, 0.30f), ScriptPickup(s(6.6), -1, 0.30f),
        ScriptPickup(s(10.25), 0, 0.30f), ScriptPickup(s(10.5), 0, 0.30f), ScriptPickup(s(10.75), 0, 0.30f),
        ScriptPickup(s(15.25), 0, 0.30f), ScriptPickup(s(15.5), 0, 0.30f), ScriptPickup(s(15.75), 0, 1.45f),
        ScriptPickup(s(20.25), 0, 0.30f), ScriptPickup(s(20.5), 0, 0.30f), ScriptPickup(s(20.75), 0, 0.30f),
        ScriptPickup(s(44.0), 0, 1.45f),
        ScriptPickup(s(48.25), 0, 0.30f), ScriptPickup(s(48.5), 0, 0.30f), ScriptPickup(s(48.75), 0, 1.45f),
        ScriptPickup(s(54.25), 0, 0.30f), ScriptPickup(s(54.5), 0, 0.30f), ScriptPickup(s(54.75), 0, 0.30f),
    )

    /** Seeded play resumes this many ticks after the last scripted fork. */
    val lastForkTick = rows.last { it.kind == RowKind.FORK }.atTick
}

/**
 * Deterministic course generator. Forks are scheduled first; ordinary rows fill the gaps at the
 * band spacing. Every random choice reads `SeededHash.unit(seed, rowIndex * 16 + field)`, so
 * nothing outside the seed and the row index (render frames, skips, branch choices) changes it.
 */
class Course(val seed: Long, val training: Boolean, private val table: DistanceTable = DistanceTable.SHARED) {
    val rows = ArrayDeque<Row>()
    val pickups = ArrayDeque<Pickup>()

    private var rowIndex = 0
    private var ordinaryIndex = 0
    private var pickupId = 0
    private var nextOrdinary: Int
    private var nextFork: Int
    private var lastKinds = ArrayDeque<Pair<RowKind, Int>>()
    /** Generated up to (and including) rows with tick < this. */
    var generatedUntil = 0
        private set
    var rejectedRows = 0
        private set

    init {
        if (training) {
            for (r in TrainingScript.rows) {
                rows += Row(rowIndex++, r.kind, r.lane, r.atTick, table.at(r.atTick), goldSide = r.goldSide, teach = r.teach,
                    forgiving = r.forgiving)
            }
            for (p in TrainingScript.pickups) {
                pickups += Pickup(pickupId++, if (p.power != null) PickupKind.CAPSULE else PickupKind.SPOOL, p.lane, p.y, p.atTick,
                    table.at(p.atTick), p.power, rowId = -1)
            }
            nextFork = TrainingScript.lastForkTick + SpeedProfile.forkInterval(TrainingScript.lastForkTick)
            nextOrdinary = TrainingScript.lastForkTick + Tuning.FORK_RESERVE_AFTER
            generatedUntil = TrainingScript.END_TICK
        } else {
            nextFork = SpeedProfile.FIRST_FORK_TICK
            nextOrdinary = Tuning.START_CLEAR_TICKS
        }
    }

    fun unit(field: Int, index: Int = rowIndex): Float = SeededHash.unit(seed, index * 16 + field)

    private fun pick(field: Int, buckets: Int): Int = (unit(field) * buckets).toInt().coerceIn(0, buckets - 1)

    /** Generates rows until the course reaches [distMm] (plus the look-ahead) is covered. */
    fun ensure(playerDistMm: Long) {
        val target = playerDistMm + Tuning.GENERATE_AHEAD_MM
        while ((rows.lastOrNull()?.distMm ?: 0L) < target || generatedUntil == 0) generateNext()
    }

    private fun generateNext() {
        val fork = nextFork
        if (nextOrdinary > fork - Tuning.FORK_RESERVE_BEFORE) {
            val gold = if (unit(2) < 0.5f) -1 else 1
            rows += Row(rowIndex, RowKind.FORK, 0, fork, table.at(fork), goldSide = gold)
            rowIndex++
            nextFork = fork + SpeedProfile.forkInterval(fork)
            nextOrdinary = maxOf(nextOrdinary, fork + Tuning.FORK_RESERVE_AFTER)
            generatedUntil = fork + 1
            return
        }
        val t = nextOrdinary
        var (kind, lane) = chooseTemplate(t)
        // Reject a template the constructive validator cannot prove safe at this speed.
        if (!CourseValidator.templateSafe(kind, lane, SpeedProfile.mmPerS(t))) {
            rejectedRows++
            kind = RowKind.CLEAR; lane = 0
        }
        val row = Row(rowIndex, kind, lane, t, table.at(t))
        rows += row
        lastKinds.addLast(kind to lane)
        if (lastKinds.size > 2) lastKinds.removeFirst()
        if (kind != RowKind.CLEAR) addSpools(row, ordinaryIndex)
        rowIndex++
        ordinaryIndex++
        nextOrdinary = t + SpeedProfile.rowSpacing(t)
        generatedUntil = t + 1
    }

    private fun chooseTemplate(t: Int): Pair<RowKind, Int> {
        val u = unit(0)
        var kind = when {
            u < 0.4f -> RowKind.SINGLE
            u < 0.6f -> RowKind.TWIN
            u < 0.8f -> RowKind.RIPPLE
            else -> RowKind.COMB
        }
        if (kind == RowKind.TWIN && t < 1200) kind = RowKind.SINGLE
        var lane = if (kind == RowKind.SINGLE) pick(1, 3) - 1 else 0
        // Break a third identical row into a different type.
        if (lastKinds.size == 2 && lastKinds.all { it.first == kind }) {
            val options = listOf(RowKind.SINGLE, RowKind.RIPPLE, RowKind.COMB, RowKind.TWIN)
                .filter { it != kind && !(it == RowKind.TWIN && t < 1200) }
            kind = options[pick(4, options.size)]
            lane = if (kind == RowKind.SINGLE) pick(1, 3) - 1 else 0
        }
        return kind to lane
    }

    /** Safe lane for the spool trail ahead of [row]: centre when open, else alternate by row parity. */
    fun spoolLane(row: Row): Int = when {
        !row.blocks(0) -> 0
        row.id % 2 == 0 -> -1
        else -> 1
    }

    private fun addSpools(row: Row, ordinal: Int) {
        val lane = spoolLane(row)
        val capsule = ordinal % Tuning.CAPSULE_EVERY == Tuning.CAPSULE_EVERY - 1
        for (k in 0 until 3) {
            val t = row.tick - Tuning.SPOOL_GAP_TICKS * (3 - k)
            val last = k == 2
            val y = if (last && row.kind == RowKind.RIPPLE) 1.45f else 0.30f
            if (capsule && k == 1) {
                val power = PowerType.entries[pick(3, 3)]
                pickups += Pickup(pickupId++, PickupKind.CAPSULE, lane, y, t, table.at(t), power, row.id)
            } else {
                pickups += Pickup(pickupId++, PickupKind.SPOOL, lane, y, t, table.at(t), null, row.id)
            }
        }
    }

    /** Drops rows and pickups more than [behindMm] behind the player. */
    fun retire(playerDistMm: Long, behindMm: Long = 6000L) {
        while (rows.isNotEmpty() && rows.first().distMm < playerDistMm - behindMm) rows.removeFirst()
        while (pickups.isNotEmpty() && pickups.first().distMm < playerDistMm - behindMm) pickups.removeFirst()
    }
}

/**
 * Constructive fairness check: each finite template is cleared from all three resting lanes by
 * the prescribed bot actions (nearest open neighbour, ties toward centre, or a jump / slide,
 * 24 ticks before the centre crossing) at the given speed. Results are cached per template and
 * speed.
 */
object CourseValidator {
    private val cache = HashMap<Long, Boolean>()

    fun templateSafe(kind: RowKind, lane: Int, speedMmS: Int): Boolean {
        if (kind == RowKind.CLEAR || kind == RowKind.FORK || kind == RowKind.TRAIL) return true
        val key = (kind.ordinal.toLong() shl 40) or ((lane + 1).toLong() shl 32) or speedMmS.toLong()
        synchronized(cache) { cache[key]?.let { return it } }
        val ok = (-1..1).all { start -> clearsFrom(kind, lane, start, speedMmS, Tuning.BOT_LEAD_TICKS) }
        synchronized(cache) { cache[key] = ok }
        return ok
    }

    /** Prescribed response for a resting lane, or null when no move is needed. */
    fun prescribed(kind: RowKind, lane: Int, from: Int, parityLeft: Boolean = true): Command? {
        val row = Row(0, kind, lane, 0, 0)
        return when (kind) {
            RowKind.RIPPLE -> Command.Jump
            RowKind.COMB -> Command.Slide
            RowKind.SINGLE, RowKind.TWIN -> if (!row.blocks(from)) null else {
                val target = nearestOpen(row, from, parityLeft)
                Command.Step(if (target < from) -1 else 1)
            }
            else -> null
        }
    }

    fun nearestOpen(row: Row, from: Int, parityLeft: Boolean = true): Int {
        val candidates = listOf(from - 1, from + 1).filter { it in -1..1 && !row.blocks(it) }
        if (candidates.isEmpty()) return from
        if (candidates.size == 1) return candidates[0]
        // Ties toward centre; when both neighbours are equally central, use the parity side.
        val byCentre = candidates.sortedBy { kotlin.math.abs(it) }
        return if (kotlin.math.abs(byCentre[0]) != kotlin.math.abs(byCentre[1])) byCentre[0] else if (parityLeft) -1 else 1
    }

    /**
     * Simulates a resting player in lane [from] approaching the template at constant speed, acting
     * [leadTicks] before the centre crossing. Returns true when no part is touched.
     */
    fun clearsFrom(kind: RowKind, lane: Int, from: Int, speedMmS: Int, leadTicks: Int): Boolean {
        val row = Row(0, kind, lane, 0, 0)
        val p = PlayerMotion()
        p.restAt(from)
        val action = prescribed(kind, lane, from)
        val perTick = speedMmS / 60f / 1000f
        val startTicks = leadTicks + 40
        var relZ = perTick * startTicks // metres ahead
        for (i in 0 until startTicks + 60) {
            val ticksToCross = startTicks - i
            if (ticksToCross == leadTicks && action != null) p.apply(action)
            val s0 = p.sample()
            p.advance()
            val s1 = p.sample()
            val z0 = relZ; relZ -= perTick
            if (Collision.sweep(row, z0, relZ, s0, s1).hit) return false
            p.expire()
        }
        return true
    }
}
