package com.ardemos.kitewake

import com.ardemos.kitewake.engine.Autopilot
import com.ardemos.kitewake.engine.Command
import com.ardemos.kitewake.engine.GhostCodec
import com.ardemos.kitewake.engine.GhostLog
import com.ardemos.kitewake.engine.InputSource
import com.ardemos.kitewake.engine.Playlist
import com.ardemos.kitewake.engine.RunConfig
import com.ardemos.kitewake.engine.RunEvent
import com.ardemos.kitewake.engine.RunResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RunControllerTest {
    private class Sink : RunSink {
        val results = ArrayList<RunResult>()
        var ghost: GhostLog? = null
        var best = 0L
        override fun finished(result: RunResult, ghost: GhostLog?): Long {
            results += result; this.ghost = ghost
            val prev = best; best = maxOf(best, result.score); return prev
        }
    }

    /** Fake monotonic clock in nanoseconds. */
    private var now = 1_000_000_000L
    private val frame = 16_666_667L
    private val driver = Any()

    private fun frames(c: RunController, n: Int, d: Any = driver, step: Long = frame) { repeat(n) { now += step; c.onFrame(now, d) } }

    private fun started(seed: Long = 1L, playlist: Playlist = Playlist.FREE, training: Boolean = false, sink: Sink = Sink()): RunController {
        val c = RunController(sink)
        c.start(RunConfig(seed, playlist, training = training), null)
        assertEquals(PlayUi.Stage.SETUP, c.stage)
        c.beginCountdown()
        assertEquals(PlayUi.Stage.COUNTDOWN, c.stage)
        frames(c, 1)
        frames(c, (RunController.COUNTDOWN_NS / frame).toInt() + 2)
        assertEquals(PlayUi.Stage.RUNNING, c.stage)
        return c
    }

    @Test
    fun countdownThenRunsAtSixtyTicksPerSecond() {
        val c = started()
        val t0 = c.run!!.tick
        frames(c, 120)
        assertTrue(kotlin.math.abs(120 - (c.run!!.tick - t0)) <= 1)
        assertNotNull(c.ui.value.hud)
    }

    @Test
    fun aSecondDriverCannotDoubleStepTheRun() {
        val c = started()
        val other = Any()
        val t0 = c.run!!.tick
        repeat(60) { now += frame; c.onFrame(now, driver); assertFalse(c.onFrame(now, other)) }
        assertTrue(kotlin.math.abs(60 - (c.run!!.tick - t0)) <= 1)
        // After a mode change the old renderer releases; the new one takes over.
        c.pause(PauseReason.MODE_CHANGE)
        c.releaseDriver(driver)
        c.beginCountdown()
        repeat(200) { now += frame; assertTrue(c.onFrame(now, other)) }
        assertEquals(PlayUi.Stage.RUNNING, c.stage)
        assertFalse(c.onFrame(now + frame, driver))
    }

    @Test
    fun pauseFreezesTimeAndResumeNeedsCountdown() {
        val c = started()
        frames(c, 30)
        c.submit(Command.Pause, InputSource.KEY)
        assertEquals(PlayUi.Stage.PAUSED, c.stage)
        assertEquals(PauseReason.USER, c.ui.value.pauseReason)
        val t = c.run!!.tick
        frames(c, 600)
        assertEquals(t, c.run!!.tick)
        // Commands while paused are dropped, not queued.
        c.submit(Command.Jump, InputSource.KEY)
        c.beginCountdown()
        frames(c, 1)
        assertEquals(PlayUi.Stage.COUNTDOWN, c.stage)
        assertEquals(t, c.run!!.tick)
        frames(c, 130)
        assertEquals(PlayUi.Stage.RUNNING, c.stage)
        assertTrue(c.run!!.tick > t)
    }

    @Test
    fun longFrameGapPausesWithoutSimulatingUnseenTime() {
        val c = started()
        frames(c, 10)
        val t = c.run!!.tick
        now += 2_000_000_000L
        c.onFrame(now, driver)
        assertEquals(PlayUi.Stage.PAUSED, c.stage)
        assertEquals(PauseReason.GAP, c.ui.value.pauseReason)
        assertEquals(t, c.run!!.tick)
    }

    @Test
    fun handLossPausesAndTrackingPausesAreDistinct() {
        val c = started()
        c.pause(PauseReason.HAND_LOST)
        assertEquals(PauseReason.HAND_LOST, c.ui.value.pauseReason)
        c.beginCountdown(); frames(c, 140)
        c.pause(PauseReason.TRACKING)
        assertEquals(PauseReason.TRACKING, c.ui.value.pauseReason)
    }

    @Test
    fun commandsReachTheRunOnTheNextTick() {
        val c = started()
        frames(c, 5)
        c.submit(Command.Step(-1), InputSource.TOUCH)
        frames(c, 1)
        assertEquals(-1, c.run!!.motion.lane)
    }

    @Test
    fun crashFinishesWithResultGhostAndRetryUsesTheSameSeed() {
        val sink = Sink()
        val c = started(seed = 42L, sink = sink)
        var guard = 0
        while (c.stage != PlayUi.Stage.OVER && guard++ < 20000) frames(c, 1)
        assertEquals(PlayUi.Stage.OVER, c.stage)
        val r = c.ui.value.result!!
        assertEquals(1, sink.results.size)
        assertTrue(r.ranked)
        assertNotNull(GhostCodec.encode(sink.ghost!!))
        assertEquals(42L, sink.ghost!!.seed)
        c.retry()
        assertEquals(42L, c.run!!.config.seed)
        assertEquals(PlayUi.Stage.SETUP, c.stage)
    }

    @Test
    fun ghostReplaysAlongsideTheLiveRun() {
        // Record a bot run, then race it.
        val sink = Sink()
        val c = RunController(sink)
        c.start(RunConfig(9L, Playlist.FREE), null)
        c.beginCountdown(); frames(c, 140)
        val cmds = ArrayList<Command>()
        repeat(600) {
            Autopilot.decide(c.run!!, cmds)
            cmds.forEach { c.submit(it, InputSource.AUTO) }
            frames(c, 1)
        }
        c.run!!.end()
        val log = GhostLog(com.ardemos.kitewake.engine.RULES_VERSION, Playlist.FREE, 9L, 0, c.run!!.tick, c.run!!.score, emptyList())
        val c2 = RunController(Sink())
        c2.start(RunConfig(9L, Playlist.FREE), log)
        assertNotNull(c2.ghost)
        c2.beginCountdown(); frames(c2, 200)
        assertEquals(c2.run!!.tick, c2.ghost!!.run.tick)
        // A ghost for another seed is ignored.
        val c3 = RunController(Sink())
        c3.start(RunConfig(10L, Playlist.FREE), log)
        assertNull(c3.ghost)
    }

    @Test
    fun trainingRunsAreUnrankedAndFreezeVisibly() {
        val sink = Sink()
        val c = started(training = true, playlist = Playlist.TRAINING, sink = sink)
        var frozenSeen = false
        repeat(900) { frames(c, 1); if (c.ui.value.frozen) frozenSeen = true }
        assertTrue(frozenSeen)
        assertTrue(c.ui.value.training)
        c.retry()
        assertFalse(c.run!!.config.training)
        assertEquals(Playlist.FREE, c.run!!.config.playlist)
    }

    @Test
    fun eventsReachFeedbackInOrder() {
        val seen = ArrayList<RunEvent>()
        val c = RunController(Sink()) { _, ev -> seen += ev }
        c.start(RunConfig(3L, Playlist.FREE), null)
        c.beginCountdown(); frames(c, 140)
        frames(c, 600)
        assertTrue(seen.any { it is RunEvent.SpoolCollected || it is RunEvent.Hit })
    }

    @Test
    fun quitClearsTheRun() {
        val c = started()
        c.quit()
        assertNull(c.run)
        assertEquals(PlayUi.Stage.IDLE, c.stage)
        assertTrue(c.onFrame(now + frame, driver))
    }

    @Test
    fun sustainedOverBudgetFramesDegradeCosmeticsInOrder() {
        val c = RunController(Sink())
        var t = 0L
        // Cheap frames never degrade.
        repeat(600) { t += frame; c.reportWork(1_000_000L, t) }
        assertEquals(0, c.degradeLevel)
        // 8 ms of work per frame for well over 2 s: sparks go first, then scenery, then the ghost.
        repeat(400) { t += frame; c.reportWork(8_000_000L, t) }
        assertTrue(c.degradeLevel >= 1)
        assertFalse(c.settings.sparks)
        repeat(2000) { t += frame; c.reportWork(8_000_000L, t) }
        assertEquals(3, c.degradeLevel)
        assertEquals(0.5f, c.settings.sceneryFraction)
        assertFalse(c.settings.showGhost)
    }
}
