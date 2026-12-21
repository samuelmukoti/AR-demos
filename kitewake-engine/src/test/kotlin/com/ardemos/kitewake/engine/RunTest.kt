package com.ardemos.kitewake.engine

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class RunTest {
    private val cmds = ArrayList<Command>()

    @Test
    fun trainingFreezesThenAutoDemonstratesAfterThreeSeconds() {
        val run = Run(RunConfig(1L, Playlist.TRAINING, training = true))
        val ev = ArrayList<RunEvent>()
        while (run.phase != RunPhase.FROZEN) ev += run.tick(emptyList())
        assertTrue(ev.any { it is RunEvent.TeachCue && it.teach == TeachAction.STEP_LEFT })
        assertEquals(TeachAction.STEP_LEFT, run.frozenTeach)
        assertEquals(6 * 60 - Run.FREEZE_LEAD, run.activeTick)
        val frozenAt = run.activeTick
        val d = run.distMm
        var resumed: RunEvent.Resumed? = null
        var waited = 0
        while (resumed == null) { waited++; for (e in run.tick(emptyList())) if (e is RunEvent.Resumed) resumed = e }
        assertTrue(resumed!!.auto)
        assertEquals(run.autoDemoTicks, waited)
        // Simulation time stood still while frozen.
        assertEquals(frozenAt, run.activeTick)
        assertEquals(d, run.distMm)
        assertEquals(-1, run.motion.lane)
    }

    @Test
    fun trainingAcceptsALateActionWhileFrozen() {
        val run = Run(RunConfig(1L, Playlist.TRAINING, training = true))
        while (run.phase != RunPhase.FROZEN) run.tick(emptyList())
        repeat(30) { run.tick(emptyList()) }
        val ev = run.tick(listOf(Command.Step(-1)))
        assertEquals(RunEvent.Resumed(auto = false), ev.last())
        assertEquals(RunPhase.RUNNING, run.phase)
    }

    @Test
    fun trainingWithNoInputFinishesUnhurtAndHandsOverToSeededPlay() {
        val run = Run(RunConfig(2L, Playlist.TRAINING, training = true))
        val ev = ArrayList<RunEvent>()
        var guard = 0
        while (run.activeTick < TrainingScript.LIVE_FROM_TICK && guard++ < 20000) ev += run.tick(emptyList())
        // Every teaching gate froze and auto-demonstrated: no damage in the first 38 s.
        assertEquals(3, run.knots)
        assertEquals(7, ev.count { it is RunEvent.Frozen })
        assertTrue(ev.any { it is RunEvent.ShellGranted })
        assertTrue(ev.any { it is RunEvent.ChaseRevealed })
        assertFalse(run.ranked)
        // The rest is live: the bot plays it through the seam into seeded rows.
        while (run.activeTick < 90 * 60) { Autopilot.decide(run, cmds); ev += run.tick(cmds) }
        assertTrue(ev.any { it is RunEvent.TrainingDone })
        assertEquals(3, run.knots)
        assertTrue(run.course.rows.any { it.teach == null && it.tick > TrainingScript.END_TICK && it.isObstacle })
    }

    @Test
    fun trainingScriptMatchesTheTimeline() {
        val ticks = TrainingScript.rows.associate { it.atTick / 60.0 to it.kind }
        assertEquals(RowKind.SINGLE, ticks[11.0]); assertEquals(RowKind.RIPPLE, ticks[16.0]); assertEquals(RowKind.COMB, ticks[21.0])
        assertEquals(RowKind.FORK, ticks[36.0]); assertEquals(RowKind.FORK, ticks[59.0])
        assertTrue(TrainingScript.rows.filter { it.atTick < TrainingScript.LIVE_FROM_TICK }.all { it.forgiving })
        assertTrue(TrainingScript.rows.filter { it.atTick > TrainingScript.LIVE_FROM_TICK }.none { it.forgiving })
    }

    @Test
    fun pauseStopsTimeAndResumesIdentically() {
        val a = Run(RunConfig(3L, Playlist.FREE)); val b = Run(RunConfig(3L, Playlist.FREE))
        repeat(500) { Autopilot.decide(a, cmds); a.tick(cmds); Autopilot.decide(b, cmds); b.tick(cmds) }
        assertEquals(listOf(RunEvent.Paused), a.tick(listOf(Command.Pause, Command.Jump)))
        assertEquals(RunPhase.PAUSED, a.phase)
        val h = a.stateHash()
        repeat(100) { a.tick(listOf(Command.Jump)) }
        assertEquals(h, a.stateHash())
        a.resume()
        repeat(500) { Autopilot.decide(a, cmds); a.tick(cmds); Autopilot.decide(b, cmds); b.tick(cmds) }
        assertEquals(b.score, a.score)
        assertEquals(b.distMm, a.distMm)
    }

    /** Plays [seconds] through a FixedStepClock at [hz] frames per second; inputs depend only on tick. */
    private fun presented(hz: Int, seconds: Int, seed: Long): Pair<Run, ByteArray> {
        val config = RunConfig(seed, Playlist.FREE)
        val run = Run(config)
        val rec = GhostRecorder(config)
        val frame = RenderFrame()
        val settings = RenderSettings()
        val clock = FixedStepClock()
        val rnd = Random(seed)
        val chaos = HashMap<Int, Command>()
        // Scripted human-ish mistakes on fixed ticks.
        repeat(80) { chaos[rnd.nextInt(60, seconds * 60)] = listOf(Command.Step(-1), Command.Step(1), Command.Jump, Command.Slide, Command.Activate)[rnd.nextInt(5)] }
        var now = 0L
        val frameNs = 1_000_000_000L / hz
        clock.advance(now)
        while (run.tick < seconds * 60 && run.phase != RunPhase.OVER) {
            now += frameNs
            val adv = clock.advance(now)
            repeat(adv.ticks) {
                if (run.tick >= seconds * 60) return@repeat
                Autopilot.decide(run, cmds)
                chaos[run.tick + 1]?.let { cmds += it }
                rec.record(run.tick + 1, cmds, emptyList())
                frame.onEvents(run, run.tick(cmds))
            }
            frame.build(run, adv.alpha, settings)
        }
        return run to GhostCodec.encode(rec.finish(run.tick, run.score)!!)!!
    }

    @Test
    fun sameSeedAndCommandsGiveIdenticalResultsAtAnyPresentationRate() {
        val (base, ghost) = presented(60, 120, 77L)
        for (hz in listOf(30, 72, 90)) {
            val (r, g) = presented(hz, 120, 77L)
            assertEquals("hz $hz", base.stateHash(), r.stateHash())
            assertEquals(base.score, r.score)
            assertEquals(base.knots, r.knots)
            assertEquals(base.marks.toList(), r.marks.toList())
            assertArrayEquals(ghost, g)
        }
    }

    @Test
    fun fixedStepClockBoundsCatchUpAndReportsGaps() {
        val c = FixedStepClock()
        assertEquals(0, c.advance(0).ticks)
        assertEquals(1, c.advance(16_666_667).ticks)
        val a = c.advance(16_666_667 + 8_333_333)
        assertEquals(0, a.ticks); assertEquals(0.5f, a.alpha, 0.01f)
        assertEquals(6, c.advance(16_666_667 + 8_333_333 + 99_000_000).ticks)
        assertTrue(c.advance(1_000_000_000).gap)
        c.reset()
        assertEquals(0, c.advance(5_000_000_000).ticks)
        // 90 Hz frames give 2 ticks every 3 frames on average.
        var total = 0
        var t = 5_000_000_000
        repeat(900) { t += 11_111_111; total += c.advance(t).ticks }
        assertTrue(total in 599..600)
    }

    @Test
    fun ghostCodecRoundTripsAndRejectsBadInput() {
        val log = GhostLog(RULES_VERSION, Playlist.DAILY, -123456789L, 20000L, 9000, 12345L,
            listOf(LoggedCommand(5, Command.Step(-1)), LoggedCommand(5, Command.Jump), LoggedCommand(90, Command.Turn(1, 17), dwell = true),
                LoggedCommand(400, Command.Focus(300), dwell = true), LoggedCommand(8999, Command.Activate)))
        val bytes = GhostCodec.encode(log)!!
        assertEquals(log, GhostCodec.decode(bytes))
        // Truncated, corrupt magic, trailing junk, random bytes, oversized.
        assertNull(GhostCodec.decode(bytes.copyOf(bytes.size - 1)))
        assertNull(GhostCodec.decode(bytes.copyOf().also { it[0] = 'X'.code.toByte() }))
        assertNull(GhostCodec.decode(bytes + byteArrayOf(1)))
        val rnd = Random(3)
        repeat(500) { assertNull(GhostCodec.decode(ByteArray(rnd.nextInt(0, 200)) { rnd.nextInt().toByte() })) }
        assertNull(GhostCodec.decode(ByteArray(GhostCodec.MAX_BYTES + 1)))
        val huge = log.copy(finalTick = Int.MAX_VALUE, commands = List(40000) { LoggedCommand(it * 3, Command.Turn(1, 2_000_000_000)) })
        assertNull(GhostCodec.encode(huge))
        // Command ticks beyond the final tick are invalid.
        assertNull(GhostCodec.decode(GhostCodec.encode(log.copy(finalTick = 10))))
    }

    @Test
    fun ghostOnlyPlaysOnMatchingSeedPlaylistAndRules() {
        val config = RunConfig(55L, Playlist.FREE)
        val log = GhostLog(RULES_VERSION, Playlist.FREE, 55L, 0, 100, 0, emptyList())
        assertNotNull(GhostRunner.create(log, config))
        assertNull(GhostRunner.create(log.copy(seed = 56L), config))
        assertNull(GhostRunner.create(log.copy(rulesVersion = RULES_VERSION + 1), config))
        assertNull(GhostRunner.create(log.copy(playlist = Playlist.DAILY), config))
        assertNull(GhostRunner.create(null, config))
        assertNull(GhostRunner.create(log, config.copy(training = true)))
    }

    @Test
    fun intentQueueOrdersPauseDirectDwellThenSequenceAndDedupes() {
        val q = IntentQueue()
        q.submit(Command.Turn(1, 4), InputSource.EYE, 10)
        q.submit(Command.Step(-1), InputSource.TOUCH, 10)
        q.submit(Command.Step(-1), InputSource.KEY, 10)
        q.submit(Command.Pause, InputSource.BUTTON, 10)
        q.submit(Command.Jump, InputSource.HAND, 12)
        val out = ArrayList<Intent>()
        q.drain(10, out)
        assertEquals(listOf(Command.Pause, Command.Step(-1), Command.Turn(1, 4)), out.map { it.command })
        assertEquals(InputSource.TOUCH, out[1].source)
        q.drain(11, out); assertTrue(out.isEmpty())
        q.drain(12, out); assertEquals(listOf<Command>(Command.Jump), out.map { it.command })
        q.submit(Command.Jump, InputSource.KEY, 20); q.clear()
        q.drain(30, out); assertTrue(out.isEmpty())
    }

    @Test
    fun upcomingReportsTheNextDecision() {
        val run = Run(RunConfig(5L, Playlist.FREE))
        val u = run.upcoming()!!
        assertEquals(Tuning.START_CLEAR_TICKS / 60f, u.secondsAhead, 0.001f)
        assertTrue(run.upcoming(1)!!.secondsAhead > u.secondsAhead)
    }
}
