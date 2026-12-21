package com.ardemos.kitewake

import com.ardemos.kitewake.engine.Command
import com.ardemos.kitewake.engine.FixedStepClock
import com.ardemos.kitewake.engine.GhostLog
import com.ardemos.kitewake.engine.GhostRecorder
import com.ardemos.kitewake.engine.GhostRunner
import com.ardemos.kitewake.engine.HudSnapshot
import com.ardemos.kitewake.engine.InputSource
import com.ardemos.kitewake.engine.Intent
import com.ardemos.kitewake.engine.IntentQueue
import com.ardemos.kitewake.engine.RenderFrame
import com.ardemos.kitewake.engine.RenderSettings
import com.ardemos.kitewake.engine.Run
import com.ardemos.kitewake.engine.RunConfig
import com.ardemos.kitewake.engine.RunEvent
import com.ardemos.kitewake.engine.RunPhase
import com.ardemos.kitewake.engine.RunResult
import com.ardemos.kitewake.engine.TeachAction
import com.ardemos.kitewake.engine.Upcoming
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Why the run is paused. */
enum class PauseReason { USER, BACKGROUND, GAP, MODE_CHANGE, TRACKING, HAND_LOST, PLACEMENT }

/** What the play screen shows, posted on transitions and at 10 Hz. */
data class PlayUi(
    val stage: Stage = Stage.IDLE,
    val countdown: Int = 0,
    val hud: HudSnapshot? = null,
    val pauseReason: PauseReason? = null,
    val teach: TeachAction? = null,
    val frozen: Boolean = false,
    val result: RunResult? = null,
    val previousBest: Long = 0,
    val newBest: Boolean = false,
    val training: Boolean = false,
    val trainingDone: Boolean = false,
) {
    enum class Stage { IDLE, SETUP, COUNTDOWN, RUNNING, PAUSED, OVER }
}

/** Where finished runs go (scores, ghosts). The ViewModel wires the store; tests use fakes. */
interface RunSink {
    /** Returns the previous best for the playlist. */
    fun finished(result: RunResult, ghost: GhostLog?): Long
}

/**
 * Owns one run's loop: a monotonic accumulator, the command queue, pause/countdown, ghost
 * replay and feedback. Exactly one renderer drives [onFrame] at a time; every call happens on
 * the main thread. Nothing here touches Android, so it is unit-tested with a fake clock.
 */
class RunController(
    private val sink: RunSink,
    private val onEvents: (Run, List<RunEvent>) -> Unit = { _, _ -> },
) {
    private val _ui = MutableStateFlow(PlayUi())
    val ui: StateFlow<PlayUi> = _ui.asStateFlow()

    var run: Run? = null; private set
    var ghost: GhostRunner? = null; private set
    private var config: RunConfig? = null
    private var ghostLog: GhostLog? = null
    private var recorder: GhostRecorder? = null
    private val queue = IntentQueue()
    private val clock = FixedStepClock()
    val frame = RenderFrame()
    val settings = RenderSettings()
    private val drained = ArrayList<Intent>()
    private val direct = ArrayList<Command>()
    private val dwell = ArrayList<Command>()
    private var countdownEndNs = 0L
    private var countdownStartRequested = false
    private var lastHudTick = -100
    /** Number of active frame drivers seen this frame window; guards against duplicate loops. */
    private var driverToken: Any? = null
    var lastAlpha = 1f; private set

    /** Upcoming decision for the HUD glyph, refreshed every tick (read in draw, not state). */
    var upcoming: Upcoming? = null; private set
    var upcomingNext: Upcoming? = null; private set

    val stage get() = _ui.value.stage

    /** Prepares a run; it waits in SETUP until [beginCountdown] (placement/calibration first). */
    fun start(c: RunConfig, ghost: GhostLog?) {
        config = c
        ghostLog = ghost
        val r = Run(c)
        run = r
        this.ghost = GhostRunner.create(ghost, c)
        recorder = if (c.training) null else GhostRecorder(c)
        queue.clear(); clock.reset()
        frame.build(r, 1f, settings, this.ghost?.run)
        refreshUpcoming(r)
        _ui.value = PlayUi(stage = PlayUi.Stage.SETUP, hud = r.hud(), training = c.training)
    }

    /** Same seed again (Daily always retries its locked seed). */
    fun retry() { config?.let { start(it.copy(training = false, playlist = if (it.training) com.ardemos.kitewake.engine.Playlist.FREE else it.playlist), ghostLog) } }

    /** Starts the three-beat countdown (from SETUP or PAUSED). */
    fun beginCountdown() {
        val s = stage
        if (s != PlayUi.Stage.SETUP && s != PlayUi.Stage.PAUSED) return
        if (run?.phase == RunPhase.OVER) return
        run?.resume()
        queue.clear(); clock.reset()
        countdownStartRequested = true
        _ui.value = _ui.value.copy(stage = PlayUi.Stage.COUNTDOWN, countdown = 3, pauseReason = null)
    }

    fun pause(reason: PauseReason) {
        val s = stage
        if (s != PlayUi.Stage.RUNNING && s != PlayUi.Stage.COUNTDOWN) return
        run?.pause()
        // Clear queued actions, dwell and the clock origin; resuming needs an explicit Resume.
        queue.clear(); clock.reset()
        _ui.value = _ui.value.copy(stage = PlayUi.Stage.PAUSED, pauseReason = reason, countdown = 0)
    }

    /** Ends the current run early (quit to home). */
    fun quit() {
        run?.end()
        queue.clear()
        _ui.value = PlayUi()
        run = null; ghost = null
    }

    /** Queues a gameplay command for the next tick. Ignored outside play. */
    fun submit(command: Command, source: InputSource) {
        val r = run ?: return
        if (command == Command.Pause) { pause(PauseReason.USER); return }
        if (stage != PlayUi.Stage.RUNNING) return
        queue.submit(command, source, r.tick + 1)
    }

    /** Taps or the Focus button target the nearest eligible spool. */
    fun focusNearest(source: InputSource) {
        val p = run?.nearestFocusable() ?: return
        submit(Command.Focus(p.id), source)
    }

    /**
     * Advances the simulation to [nowNs] (monotonic). Returns false if [driver] is not the active
     * frame driver (a second renderer must not double-step the run).
     */
    fun onFrame(nowNs: Long, driver: Any = Unit): Boolean {
        if (driverToken == null) driverToken = driver
        if (driverToken !== driver) return false
        val r = run ?: return true
        when (stage) {
            PlayUi.Stage.COUNTDOWN -> {
                if (countdownStartRequested) { countdownEndNs = nowNs + COUNTDOWN_NS; countdownStartRequested = false }
                val left = countdownEndNs - nowNs
                if (left <= 0) {
                    _ui.value = _ui.value.copy(stage = PlayUi.Stage.RUNNING, countdown = 0)
                    clock.reset(); clock.advance(nowNs)
                } else {
                    val n = (left / BEAT_NS + 1).toInt().coerceIn(1, 3)
                    if (n != _ui.value.countdown) _ui.value = _ui.value.copy(countdown = n)
                }
                frame.build(r, 1f, settings, ghost?.run); lastAlpha = 1f
            }
            PlayUi.Stage.RUNNING -> step(r, nowNs)
            else -> { frame.build(r, 1f, settings, ghost?.run); lastAlpha = 1f }
        }
        return true
    }

    /** Releases the frame driver slot (renderer disposed or mode switch). */
    fun releaseDriver(driver: Any) { if (driverToken === driver) driverToken = null }

    private fun step(r: Run, nowNs: Long) {
        val adv = clock.advance(nowNs)
        if (adv.gap) { pause(PauseReason.GAP); frame.build(r, 1f, settings, ghost?.run); return }
        var transition = false
        repeat(adv.ticks) {
            if (r.phase == RunPhase.OVER || stage != PlayUi.Stage.RUNNING) return@repeat
            queue.drain(r.tick + 1, drained)
            direct.clear(); dwell.clear()
            for (i in drained) {
                if (i.command == Command.Pause) { pause(PauseReason.USER); return@repeat }
                if (i.source.dwell) dwell += i.command else direct += i.command
            }
            recorder?.record(r.tick + 1, direct, dwell)
            val wasFrozen = r.phase == RunPhase.FROZEN
            val events = r.tick(direct, dwell)
            frame.onEvents(r, events)
            onEvents(r, events)
            ghost?.advanceTo(r.tick)
            refreshUpcoming(r)
            if (events.isNotEmpty() && events.any { it.isTransition() }) transition = true
            if (wasFrozen != (r.phase == RunPhase.FROZEN)) transition = true
            if (r.phase == RunPhase.OVER) { finish(r); return@repeat }
        }
        lastAlpha = adv.alpha
        frame.build(r, adv.alpha, settings, ghost?.run)
        if (stage == PlayUi.Stage.RUNNING && (transition || r.tick - lastHudTick >= HUD_EVERY_TICKS)) postHud(r)
    }

    private fun RunEvent.isTransition() = this is RunEvent.Hit || this is RunEvent.ForkTaken || this is RunEvent.ForkMissed ||
        this is RunEvent.CapsuleCollected || this is RunEvent.PowerActivated || this is RunEvent.PowerExpired ||
        this is RunEvent.KnotRestored || this is RunEvent.MultiplierUp || this is RunEvent.Frozen || this is RunEvent.Resumed ||
        this is RunEvent.TeachCue || this is RunEvent.TrainingDone || this is RunEvent.ChaseRevealed || this is RunEvent.MissionComplete ||
        this is RunEvent.ShellGranted

    private fun refreshUpcoming(r: Run) {
        upcoming = r.upcoming(0)
        upcomingNext = r.upcoming(1)
    }

    private fun postHud(r: Run) {
        lastHudTick = r.tick
        val u = _ui.value
        _ui.value = u.copy(hud = r.hud(), teach = r.frozenTeach ?: teachAhead(r), frozen = r.phase == RunPhase.FROZEN,
            trainingDone = u.trainingDone || (r.config.training && r.activeTick >= com.ardemos.kitewake.engine.TrainingScript.END_TICK))
    }

    private fun teachAhead(r: Run): TeachAction? {
        if (!r.config.training) return null
        val up = upcoming ?: return null
        return if (up.teach != null && up.secondsAhead <= 2.2f) up.teach else null
    }

    private fun finish(r: Run) {
        val result = r.result()
        val ghostOut = recorder?.finish(r.tick, r.score)
        val prev = if (result.ranked) sink.finished(result, ghostOut) else 0L
        _ui.value = _ui.value.copy(stage = PlayUi.Stage.OVER, hud = r.hud(), result = result, previousBest = prev,
            newBest = result.ranked && result.score > prev, frozen = false, teach = null)
    }

    // Frame budget: p95 of simulation + transform submission per frame.
    private val workNs = LongArray(BUDGET_WINDOW)
    private var workCount = 0
    private var overSinceNs = -1L
    /** 0 = full detail; 1 = no sparks; 2 = half scenery; 3 = no ghost. Never culls gates. */
    var degradeLevel = 0; private set

    /**
     * Renderers report how long the run step plus transform submission took this frame. If the
     * p95 stays above budget for 2 s, drop sparks, then half the scenery, then the ghost.
     */
    fun reportWork(workNanos: Long, nowNs: Long) {
        workNs[workCount % BUDGET_WINDOW] = workNanos
        workCount++
        if (workCount < BUDGET_WINDOW || workCount % 15 != 0 || degradeLevel >= 3) return
        val sorted = workNs.copyOf().also { it.sort() }
        val p95 = sorted[(BUDGET_WINDOW * 95) / 100]
        if (p95 <= BUDGET_NS) { overSinceNs = -1L; return }
        if (overSinceNs < 0) { overSinceNs = nowNs; return }
        if (nowNs - overSinceNs < 2_000_000_000L) return
        degradeLevel++
        when (degradeLevel) {
            1 -> settings.sparks = false
            2 -> settings.sceneryFraction = 0.5f
            else -> settings.showGhost = false
        }
        overSinceNs = -1L; workCount = 0
    }

    companion object {
        const val BUDGET_WINDOW = 120
        const val BUDGET_NS = 5_000_000L
        const val HUD_EVERY_TICKS = 6
        const val BEAT_NS = 700_000_000L
        const val COUNTDOWN_NS = 3 * BEAT_NS
    }
}
