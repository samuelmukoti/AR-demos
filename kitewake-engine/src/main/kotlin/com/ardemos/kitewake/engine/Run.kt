package com.ardemos.kitewake.engine

/** Rules version stamped into ghosts; bump when simulation results change. */
const val RULES_VERSION = 1

data class RunConfig(
    val seed: Long,
    val playlist: Playlist,
    /** UTC epoch day for missions and Daily. */
    val epochDay: Long = 0,
    /** Scripted first-minute training (unranked). */
    val training: Boolean = false,
)

enum class RunPhase { RUNNING, FROZEN, PAUSED, OVER }

/** Discrete things that happened on a tick, for sound, haptics and effects. */
sealed interface RunEvent {
    data class SpoolCollected(val pickupId: Int, val stitch: Int, val focused: Boolean) : RunEvent
    data class CapsuleCollected(val pickupId: Int, val power: PowerType, val stored: Boolean) : RunEvent
    data class PowerActivated(val power: PowerType) : RunEvent
    data class PowerExpired(val power: PowerType) : RunEvent
    data class Graze(val rowId: Int) : RunEvent
    data class CleanRow(val rowId: Int, val chain: Int) : RunEvent
    data class Hit(val rowId: Int, val knotsLeft: Int) : RunEvent
    data class Protected(val rowId: Int, val shellBroke: Boolean) : RunEvent
    data class ForkTaken(val forkId: Int, val side: Int, val gold: Boolean, val perfect: Boolean) : RunEvent
    data class ForkMissed(val forkId: Int) : RunEvent
    data class ForkOpened(val forkId: Int, val goldSide: Int) : RunEvent
    data class KnotRestored(val knots: Int) : RunEvent
    data class MultiplierUp(val multiplier: Int) : RunEvent
    data class MissionComplete(val mission: MissionKind) : RunEvent
    data class Frozen(val teach: TeachAction) : RunEvent
    data class Resumed(val auto: Boolean) : RunEvent
    data class TeachCue(val teach: TeachAction, val rowId: Int) : RunEvent
    data object ChaseRevealed : RunEvent
    data object TrainingDone : RunEvent
    data object ShellGranted : RunEvent
    data object Paused : RunEvent
    data object Caught : RunEvent
    data class Accepted(val command: com.ardemos.kitewake.engine.Command) : RunEvent
}

/** HUD numbers, posted at 10 Hz by the controller. */
data class HudSnapshot(
    val metres: Long,
    val score: Long,
    val multiplier: Int,
    val chain: Int,
    val knots: Int,
    val chaseVisible: Boolean,
    val held: PowerType?,
    val shellTicks: Int,
    val draftTicks: Int,
    val duetTicks: Int,
    val speedMmS: Int,
    val phase: RunPhase,
    val training: Boolean,
)

/** An upcoming decision for the HUD glyph and timing arc. */
data class Upcoming(
    val rowId: Int,
    val kind: RowKind,
    val lane: Int,
    /** Seconds until Pip's centre crosses the row. */
    val secondsAhead: Float,
    /** Suggested action from Pip's current lane (null when nothing is needed). */
    val action: Command?,
    val teach: TeachAction?,
    val goldSide: Int,
)

/**
 * The simulation. One call to [tick] advances 1/60 s of game time. Everything is deterministic
 * in (seed, playlist, commands per tick): the same inputs give identical snapshots, score, chase,
 * pennant and ghost at any presentation rate.
 */
class Run(val config: RunConfig, private val table: DistanceTable = DistanceTable.SHARED) {
    val course = Course(config.seed, config.training, table)
    val motion = PlayerMotion()
    val powers = Powers()

    /** Ticks processed while running or frozen. Command ticks for replay use this clock. */
    var tick = 0; private set
    /** Ticks of course motion: drives speed and difficulty. */
    var activeTick = 0; private set
    var phase = RunPhase.RUNNING; private set
    var distMm = 0L; private set
    var prevDistMm = 0L; private set
    var prevSample = motion.sample(); private set
    var curSample = motion.sample(); private set

    var score = 0L; private set
    var knots = Tuning.KNOTS_MAX; private set
    var chain = 0; private set
    var longestChain = 0; private set
    private var repair = 0
    var immunity = 0; private set
    var spools = 0; private set
    var grazes = 0; private set
    var cleanForks = 0; private set
    val breakdown = Breakdown()
    val mission: MissionKind? = if (config.playlist == Playlist.TRAINING) null else MissionKind.forDay(config.epochDay)
    var missionDone = false; private set
    val marks = ArrayDeque<Mark>()
    var stitch = 0; private set

    /** Visual chase gap in metres behind Pip (3, 2, 1, 0). */
    val chaseGap: Float get() = knots.toFloat()
    val chaseVisible get() = !config.training || activeTick >= TrainingScript.LIVE_FROM_TICK
    val ranked get() = !config.training

    // Fork state.
    var openFork: Row? = null; private set
    var forkChoice = 0; private set
    private var forkChoiceManual = false
    /** Visual turn sweep after a fork: side and ticks remaining. */
    var turnSide = 0; private set
    var turnTicks = 0; private set
    var lastForkGold = false; private set

    // Gaze focus.
    var focusedPickup = -1; private set
    private var focusCooldown = 0

    // Training.
    private var frozenRow: Row? = null
    private var frozenTicks = 0
    private val cuedRows = HashSet<Int>()
    private val frozenOnce = HashSet<Int>()
    private var shellGranted = false
    private var trainingDone = false
    var frozenTeach: TeachAction? = null; private set
    /** Training waiting time in ticks before the auto demonstration (3 s). */
    val autoDemoTicks = 180

    // Row bookkeeping: hit already resolved, minimum clearance.
    private val rowHit = HashSet<Int>()
    private val rowClear = HashMap<Int, Float>()
    private val settled = HashSet<Int>()

    val events = ArrayList<RunEvent>()
    private val expired = ArrayList<PowerType>()
    private var metresCounted = 0L

    init {
        course.ensure(0)
    }

    fun speedMmS() = SpeedProfile.mmPerS(activeTick)

    /** Distance of [mm] ahead of Pip at the interpolated frame (metres, positive ahead). */
    fun aheadM(mm: Long, alpha: Float = 1f): Float {
        val d = prevDistMm + (distMm - prevDistMm) * alpha
        return ((mm - d) / 1000.0).toFloat()
    }

    fun hud() = HudSnapshot(
        metres = distMm / 1000, score = score, multiplier = Points.multiplier(chain), chain = chain, knots = knots,
        chaseVisible = chaseVisible, held = powers.held,
        shellTicks = powers.remaining[PowerType.SHELL.ordinal], draftTicks = powers.remaining[PowerType.DRAFT.ordinal],
        duetTicks = powers.remaining[PowerType.DUET.ordinal], speedMmS = speedMmS(), phase = phase, training = config.training,
    )

    /** Pauses (from the Pause command or the controller). */
    fun pause() { if (phase == RunPhase.RUNNING || phase == RunPhase.FROZEN) { resumePhase = phase; phase = RunPhase.PAUSED } }
    private var resumePhase = RunPhase.RUNNING
    fun resume() { if (phase == RunPhase.PAUSED) phase = resumePhase }

    /**
     * Advances one tick with the commands drained for it. [dwell] holds eye/head commands, which
     * run after direct input and can only latch an empty fork choice. Returns the tick's events.
     */
    fun tick(commands: List<Command>, dwell: List<Command> = emptyList()): List<RunEvent> {
        events.clear()
        if (phase == RunPhase.OVER || phase == RunPhase.PAUSED) return events
        if (Command.Pause in commands) {
            pause(); events += RunEvent.Paused
            return events
        }
        tick++
        if (phase == RunPhase.FROZEN) { frozenTick(commands, dwell); return events }

        motion.startBuffered()
        // Activate before motion.
        if (Command.Activate in commands) activate()
        for (c in commands) applyMotion(c)
        for (c in dwell) applyDwell(c)
        prevDistMm = distMm
        prevSample = motion.sample()
        val s0 = prevSample
        activeTick++
        distMm = table.at(activeTick)
        motion.advance()
        val s1 = motion.sample()
        curSample = s1

        resolveRows(s0, s1)
        if (phase == RunPhase.OVER) { motion.expire(); return events }
        resolvePickups(s0, s1)
        settleRows()

        // Timers.
        expired.clear(); powers.tick(expired)
        for (p in expired) events += RunEvent.PowerExpired(p)
        if (immunity > 0) immunity--
        if (focusCooldown > 0) focusCooldown--
        if (turnTicks > 0) turnTicks--
        val metres = distMm / 1000
        if (metres > metresCounted) {
            val d = metres - metresCounted
            score += d; breakdown.distance += d; metresCounted = metres
        }
        motion.expire()

        updateFork()
        training()
        course.ensure(distMm)
        course.retire(distMm)
        return events
    }

    // ---------------------------------------------------------------------------------------
    // Commands
    // ---------------------------------------------------------------------------------------

    private fun activate() {
        val p = powers.activate() ?: return
        events += RunEvent.PowerActivated(p)
    }

    private fun applyMotion(c: Command) {
        when (c) {
            is Command.Step -> {
                val f = openFork
                if (f != null) { choose(c.dir, f.id, manual = true); return }
                if (motion.apply(c)) events += RunEvent.Accepted(c)
            }
            Command.Jump, Command.Slide -> if (motion.apply(c)) events += RunEvent.Accepted(c)
            is Command.Turn -> {
                val f = openFork ?: return
                if (c.forkId != f.id) return // stale fork id
                // Turn commands from a dwell can only latch an empty choice; direct ones override.
                choose(c.side, f.id, manual = true)
            }
            is Command.Focus -> focus(c.spoolId)
            else -> {}
        }
    }

    /** Gaze turn: first completed dwell latches; manual input overrides until the crossing. */
    private fun gazeTurn(side: Int, forkId: Int) {
        val f = openFork ?: return
        if (f.id != forkId || forkChoice != 0) return
        forkChoice = side; forkChoiceManual = false
        events += RunEvent.Accepted(Command.Turn(side, forkId))
    }

    private fun choose(side: Int, forkId: Int, manual: Boolean) {
        val f = openFork ?: return
        if (f.id != forkId) return
        if (!manual && forkChoice != 0) return
        if (forkChoice != side) events += RunEvent.Accepted(Command.Turn(side, forkId))
        forkChoice = side; forkChoiceManual = manual
    }

    /** Applies a dwell-sourced command (eye/head turn latches only an empty choice). */
    private fun applyDwell(c: Command) {
        if (c is Command.Turn) gazeTurn(c.side, c.forkId) else if (c is Command.Focus) focus(c.spoolId)
    }

    private fun focus(pickupId: Int) {
        if (focusCooldown > 0 || focusedPickup >= 0 || openFork != null) return
        val p = course.pickups.firstOrNull { it.id == pickupId } ?: return
        if (p.kind != PickupKind.SPOOL || p.collected) return
        val ticksAhead = p.tick - activeTick
        if (ticksAhead < Tuning.FOCUS_MIN_TICKS || ticksAhead > Tuning.FOCUS_MAX_TICKS) return
        focusedPickup = p.id
        focusCooldown = Tuning.FOCUS_COOLDOWN_TICKS
        events += RunEvent.Accepted(Command.Focus(pickupId))
    }

    /** Nearest eligible spool for a focus tap or the spatial Focus button. */
    fun nearestFocusable(): Pickup? = course.pickups.firstOrNull {
        it.kind == PickupKind.SPOOL && !it.collected && it.tick - activeTick in Tuning.FOCUS_MIN_TICKS..Tuning.FOCUS_MAX_TICKS
    }

    // ---------------------------------------------------------------------------------------
    // Collision and rewards
    // ---------------------------------------------------------------------------------------

    private fun resolveRows(s0: BodySample, s1: BodySample) {
        for (row in course.rows) {
            if (row.distMm > distMm + 2000) break
            if (row.kind == RowKind.FORK) { forkCrossing(row); continue }
            if (!row.isObstacle || row.id in settled) continue
            val z0 = ((row.distMm - prevDistMm) / 1000.0).toFloat()
            val z1 = ((row.distMm - distMm) / 1000.0).toFloat()
            val r = Collision.sweep(row, z0, z1, s0, s1)
            if (r.zOverlap) rowClear[row.id] = minOf(rowClear[row.id] ?: Float.POSITIVE_INFINITY, r.minClearance)
            if (r.hit && row.id !in rowHit) {
                rowHit += row.id
                impact(row)
                if (phase == RunPhase.OVER) return
            }
        }
    }

    /** An unprotected or protected impact with [row]. */
    private fun impact(row: Row) {
        val forgiving = row.forgiving || (config.training && activeTick < TrainingScript.LIVE_FROM_TICK)
        when {
            forgiving || immunity > 0 -> { repair = 0; events += RunEvent.Protected(row.id, shellBroke = false) }
            powers.consumeShell() -> { repair = 0; events += RunEvent.Protected(row.id, shellBroke = true) }
            else -> {
                knots--; chain = 0; repair = 0; immunity = Tuning.IMMUNITY_TICKS
                addMark(Mark.HIT)
                events += RunEvent.Hit(row.id, knots)
                if (knots <= 0) { phase = RunPhase.OVER; events += RunEvent.Caught }
            }
        }
    }

    private fun settleRows() {
        for (row in course.rows) {
            if (row.distMm > distMm) break
            if (!row.isObstacle || row.id in settled) continue
            // Settle once the row's back face is behind Pip's back face.
            if (row.distMm + ((row.maxHalfDepth + Tuning.PIP_HALF_DEPTH) * 1000).toLong() >= distMm) continue
            settled += row.id
            val clear = rowClear.remove(row.id) ?: Float.POSITIVE_INFINITY
            if (row.id in rowHit) { rowHit.remove(row.id); continue }
            val duet = powers.active(PowerType.DUET)
            val base = Points.event(Points.CLEAN_OBSTACLE, chain, duet)
            score += base; breakdown.obstacles += base
            if (clear >= 0f && clear <= Tuning.GRAZE_MAX) {
                val g = Points.event(Points.GRAZE, chain, duet)
                score += g; breakdown.grazes += g
                grazes++
                addMark(Mark.GRAZE)
                events += RunEvent.Graze(row.id)
                checkMission()
            }
            cleanCredit(row.id)
        }
    }

    private fun cleanCredit(rowId: Int) {
        val before = Points.multiplier(chain)
        chain++
        longestChain = maxOf(longestChain, chain)
        events += RunEvent.CleanRow(rowId, chain)
        val after = Points.multiplier(chain)
        if (after > before) events += RunEvent.MultiplierUp(after)
        repair++
        if (repair >= Tuning.REPAIR_ROWS) {
            repair = 0
            if (knots < Tuning.KNOTS_MAX) { knots++; events += RunEvent.KnotRestored(knots) }
        }
    }

    private fun resolvePickups(s0: BodySample, s1: BodySample) {
        val span = distMm - prevDistMm
        if (span <= 0) return
        val draft = powers.active(PowerType.DRAFT)
        for (p in course.pickups) {
            if (p.distMm > distMm) break
            if (p.collected || p.missed || p.distMm <= prevDistMm) continue
            val s = (p.distMm - prevDistMm).toFloat() / span
            val focused = p.id == focusedPickup
            val ignoreLateral = focused || (draft && p.kind == PickupKind.SPOOL)
            if (focused) focusedPickup = -1
            if (!Collision.collects(p.x, p.y, s, s0, s1, ignoreLateral)) { p.missed = true; continue }
            p.collected = true
            val duet = powers.active(PowerType.DUET)
            when (p.kind) {
                PickupKind.SPOOL -> {
                    val pts = Points.event(Points.SPOOL, chain, duet)
                    score += pts; breakdown.spools += pts
                    spools++
                    events += RunEvent.SpoolCollected(p.id, stitch++ % 5, focused)
                    checkMission()
                }
                PickupKind.CAPSULE -> {
                    val power = p.power ?: PowerType.SHELL
                    val stored = powers.collect(power)
                    if (!stored) {
                        val pts = Points.event(Points.OVERFLOW_CAPSULE, chain, duet)
                        score += pts; breakdown.bonus += pts
                    }
                    events += RunEvent.CapsuleCollected(p.id, power, stored)
                }
            }
        }
    }

    // ---------------------------------------------------------------------------------------
    // Forks
    // ---------------------------------------------------------------------------------------

    private fun updateFork() {
        if (openFork != null) return
        val next = course.rows.firstOrNull { it.kind == RowKind.FORK && it.tick > activeTick } ?: return
        if (next.tick - activeTick <= Tuning.FORK_LEAD_TICKS) {
            openFork = next; forkChoice = 0; forkChoiceManual = false
            motion.clearStepBuffer()
            focusedPickup = -1
            events += RunEvent.ForkOpened(next.id, next.goldSide)
        }
    }

    private fun forkCrossing(row: Row) {
        if (row.distMm > distMm || row.distMm <= prevDistMm || row.id in settled) return
        settled += row.id
        val choice = if (openFork?.id == row.id) forkChoice else 0
        openFork = null
        motion.recenter(0)
        if (choice == 0) {
            // No choice costs a hit and follows the mint exit without reward.
            turnSide = -row.goldSide; turnTicks = Tuning.TURN_VISUAL_TICKS
            events += RunEvent.ForkMissed(row.id)
            impact(row)
            return
        }
        turnSide = choice; turnTicks = Tuning.TURN_VISUAL_TICKS
        val gold = choice == row.goldSide
        lastForkGold = gold
        val duet = powers.active(PowerType.DUET)
        val turnPts = Points.event(Points.CLEAN_TURN, chain, duet)
        score += turnPts; breakdown.turns += turnPts
        if (gold) {
            val bonus = Points.event(Points.SPOOL * Points.GOLD_SPOOLS, chain, duet)
            score += bonus; breakdown.spools += bonus
            spools += Points.GOLD_SPOOLS
        } else if (knots < Tuning.KNOTS_MAX) {
            knots++
            events += RunEvent.KnotRestored(knots)
        }
        cleanForks++
        addMark(if (choice < 0) Mark.BRANCH_LEFT else Mark.BRANCH_RIGHT)
        events += RunEvent.ForkTaken(row.id, choice, gold, perfect = gold)
        cleanCredit(row.id)
        checkMission()
    }

    // ---------------------------------------------------------------------------------------
    // Training
    // ---------------------------------------------------------------------------------------

    private fun training() {
        if (!config.training) return
        if (!shellGranted && activeTick >= TrainingScript.SHELL_GRANT_TICK) {
            shellGranted = true
            if (powers.held == null) powers.held = PowerType.SHELL
            events += RunEvent.ShellGranted
        }
        if (activeTick == TrainingScript.LIVE_FROM_TICK) events += RunEvent.ChaseRevealed
        if (!trainingDone && activeTick >= TrainingScript.END_TICK) { trainingDone = true; events += RunEvent.TrainingDone }
        for (row in course.rows) {
            val teach = row.teach ?: continue
            if (row.tick > activeTick + 130) break
            // Motion demo 2 s before each teaching gate.
            if (row.tick - activeTick <= 120 && row.id !in cuedRows && row.tick > activeTick) {
                cuedRows += row.id
                events += RunEvent.TeachCue(teach, row.id)
            }
            // Freeze 0.45 s before impact if the required action is missing.
            if (row.forgiving && row.id !in frozenOnce && row.tick - activeTick == FREEZE_LEAD && !satisfied(row)) {
                frozenOnce += row.id
                frozenRow = row; frozenTicks = 0; frozenTeach = teach
                phase = RunPhase.FROZEN
                events += RunEvent.Frozen(teach)
            }
        }
    }

    private fun frozenTick(commands: List<Command>, dwell: List<Command>) {
        val row = frozenRow
        if (row == null) { phase = RunPhase.RUNNING; return }
        frozenTicks++
        if (Command.Activate in commands) activate()
        for (c in commands) applyMotion(c)
        for (c in dwell) applyDwell(c)
        var auto = false
        if (!satisfied(row) && frozenTicks >= autoDemoTicks) {
            auto = true
            demonstrate(row)
        }
        if (satisfied(row)) {
            phase = RunPhase.RUNNING; frozenRow = null; frozenTeach = null
            events += RunEvent.Resumed(auto)
        }
    }

    private fun demonstrate(row: Row) {
        when (row.teach) {
            TeachAction.ACTIVATE -> activate()
            TeachAction.TURN -> openFork?.let { choose(it.goldSide, it.id, manual = true) }
            else -> CourseValidator.prescribed(row.kind, row.lane, motion.lane)?.let { motion.apply(it) }
                ?: if (row.kind == RowKind.TRAIL) motion.apply(Command.Step(if (row.lane < motion.lane) -1 else 1)) else Unit
        }
    }

    /** Would the current state clear [row] with no further input? */
    fun satisfied(row: Row): Boolean = when (row.teach) {
        TeachAction.ACTIVATE -> powers.held == null
        TeachAction.TURN -> forkChoice != 0 && openFork?.id == row.id
        else -> if (row.kind == RowKind.TRAIL) motion.lane == row.lane else predictClear(row)
    }

    /** Projects the current motion forward with no input and sweeps against [row]. */
    fun predictClear(row: Row): Boolean {
        val m = motion.copy()
        var t = activeTick
        var d0 = distMm
        repeat(row.tick - activeTick + 30) {
            m.startBuffered()
            val s0 = m.sample()
            t++
            val d1 = table.at(t)
            m.advance()
            val s1 = m.sample()
            if (Collision.sweep(row, ((row.distMm - d0) / 1000.0).toFloat(), ((row.distMm - d1) / 1000.0).toFloat(), s0, s1).hit) return false
            m.expire()
            d0 = d1
        }
        return true
    }

    // ---------------------------------------------------------------------------------------

    private fun addMark(m: Mark) {
        marks.addLast(m)
        while (marks.size > 16) marks.removeFirst()
    }

    private fun checkMission() {
        val m = mission ?: return
        if (missionDone) return
        val v = when (m) { MissionKind.SPOOLS -> spools; MissionKind.GRAZES -> grazes; MissionKind.FORKS -> cleanForks }
        if (v >= m.target) { missionDone = true; events += RunEvent.MissionComplete(m) }
    }

    /** The next decision ahead of Pip, for the HUD glyph. */
    fun upcoming(index: Int = 0): Upcoming? {
        var n = 0
        for (row in course.rows) {
            if (row.tick <= activeTick) continue
            if (!(row.isObstacle || row.kind == RowKind.FORK || row.teach != null)) continue
            if (n++ < index) continue
            val action = when (row.kind) {
                RowKind.FORK -> if (forkChoice != 0 && openFork?.id == row.id) Command.Turn(forkChoice, row.id) else null
                RowKind.TRAIL -> if (motion.lane != row.lane) Command.Step(if (row.lane < motion.lane) -1 else 1) else null
                else -> CourseValidator.prescribed(row.kind, row.lane, motion.lane, parityLeft = row.id % 2 == 0)
            }
            return Upcoming(row.id, row.kind, row.lane, (row.tick - activeTick) / 60f, action, row.teach, row.goldSide)
        }
        return null
    }

    fun result() = RunResult(
        playlist = config.playlist, seed = config.seed, score = score, metres = distMm / 1000, spools = spools,
        grazes = grazes, cleanForks = cleanForks, longestChain = longestChain, missionDone = missionDone, mission = mission,
        marks = marks.toList(), breakdown = breakdown.copy(), finalTick = tick, ranked = ranked,
    )

    /** Ends the run on request (quit). */
    fun end() { phase = RunPhase.OVER }

    /** Hash of the full gameplay state, for determinism tests. */
    fun stateHash(): Long {
        var h = 1125899906842597L
        fun mix(v: Long) { h = 31 * h + v }
        mix(tick.toLong()); mix(activeTick.toLong()); mix(distMm); mix(score); mix(knots.toLong()); mix(chain.toLong())
        mix(repair.toLong()); mix(immunity.toLong()); mix(spools.toLong()); mix(grazes.toLong()); mix(motion.stateHash().toLong())
        mix(powers.hash().toLong()); mix(forkChoice.toLong()); mix(focusedPickup.toLong()); mix(phase.ordinal.toLong())
        return h
    }

    companion object {
        const val FREEZE_LEAD = 27 // 0.45 s
    }
}

/**
 * The prescribed safe player used by the fairness proofs, tests and the attract loop: acts 24
 * ticks before each obstacle (nearest open neighbour, ties toward centre, jump or slide), picks a
 * fork branch 60 ticks out, and follows training prompts. Never needs grazes, powers or buffers.
 */
object Autopilot {
    fun decide(run: Run, out: MutableList<Command>, preferGold: Boolean = true) {
        out.clear()
        val now = run.activeTick
        for (row in run.course.rows) {
            val ahead = row.tick - now
            if (ahead > Tuning.BOT_FORK_LEAD_TICKS + 1) break
            if (row.kind == RowKind.FORK && ahead in 1..Tuning.BOT_FORK_LEAD_TICKS && run.forkChoice == 0 && run.openFork?.id == row.id) {
                out += Command.Turn(if (preferGold) row.goldSide else -row.goldSide, row.id)
            }
            if (ahead != Tuning.BOT_LEAD_TICKS) continue
            when {
                row.teach == TeachAction.ACTIVATE -> if (run.powers.held != null) out += Command.Activate
                row.kind == RowKind.TRAIL -> if (run.motion.lane != row.lane) out += Command.Step(if (row.lane < run.motion.lane) -1 else 1)
                row.isObstacle -> CourseValidator.prescribed(row.kind, row.lane, run.motion.lane, parityLeft = row.id % 2 == 0)?.let { out += it }
            }
        }
    }
}

/**
 * Fixed-step accumulator: converts monotonic nanosecond frame deltas into 60 Hz ticks
 * (delta × 60, subtract 10⁹ per tick) and the remaining interpolation fraction. Catch-up is
 * bounded to six ticks; a gap above 100 ms reports [Advance.gap] so the caller pauses instead of
 * simulating time nobody saw.
 */
class FixedStepClock {
    private var lastNs = Long.MIN_VALUE
    private var acc = 0L

    data class Advance(val ticks: Int, val alpha: Float, val gap: Boolean)

    /** Forgets the clock origin (after pause, reset, mode change or focus loss). */
    fun reset() { lastNs = Long.MIN_VALUE; acc = 0L }

    fun advance(nowNs: Long): Advance {
        if (lastNs == Long.MIN_VALUE) { lastNs = nowNs; return Advance(0, 0f, false) }
        val delta = nowNs - lastNs
        lastNs = nowNs
        if (delta < 0) return Advance(0, alpha(), false)
        if (delta > GAP_NS) { acc = 0L; return Advance(0, 0f, true) }
        acc += delta * Tuning.HZ
        var ticks = (acc / NS).toInt()
        acc -= ticks * NS
        if (ticks > MAX_CATCH_UP) { ticks = MAX_CATCH_UP; acc = 0L }
        return Advance(ticks, alpha(), false)
    }

    private fun alpha() = (acc.toDouble() / NS).toFloat().coerceIn(0f, 1f)

    companion object {
        const val NS = 1_000_000_000L
        const val GAP_NS = 100_000_000L
        const val MAX_CATCH_UP = 6
    }
}
