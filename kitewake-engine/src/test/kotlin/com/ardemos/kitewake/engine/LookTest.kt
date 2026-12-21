package com.ardemos.kitewake.engine

import com.ardemos.core.logic.Pose3
import com.ardemos.core.logic.Quats
import com.ardemos.core.logic.Vec3
import com.ardemos.core.logic.transformPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.tan

class LookTest {
    private val eye = Vec3(0f, 0f, 0f)
    private fun dirAt(deg: Float, dist: Float = 1f) = Vec3(tan(Math.toRadians(deg.toDouble())).toFloat() * dist, 0f, -dist)
    private fun ray(deg: Float) = LookRay(eye, dirAt(deg).unit())
    private val left = dirAt(-8f); private val right = dirAt(8f)

    /** Feeds [ray] every 10 ms from [from] to [to] ms inclusive; returns the first selection. */
    private fun feed(f: ForkLook, forkId: Int, src: LookSource, from: Long, to: Long, l: Vec3 = left, r: Vec3 = right, ray: (Long) -> LookRay?): Pair<Long, Int>? {
        var t = from
        while (t <= to) { f.update(t, forkId, src, ray(t), l, r)?.let { return t to it }; t += 10 }
        return null
    }

    @Test
    fun eyeRayUsesBothOpenTrackedEyes() {
        val q = Quats.yawDegrees(-10f) // looking right
        val l = EyeSample(Vec3(-0.032f, 0f, 0f), q, open = true, tracking = true)
        val r = EyeSample(Vec3(0.032f, 0f, 0f), q, open = true, tracking = true)
        val ray = LookMath.eyeRay(l, r)!!
        assertEquals(0f, ray.origin.x, 1e-6f)
        assertEquals(10f, LookMath.angleTo(ray, Vec3(0f, 0f, -1f)), 0.01f)
        assertTrue(ray.dir.x > 0f)
        // TRACKING with a shut eye is filtered, as is a missing eye.
        assertNull(LookMath.eyeRay(l, r.copy(open = false)))
        assertNull(LookMath.eyeRay(l.copy(tracking = false), r))
        assertNull(LookMath.eyeRay(null, r))
    }

    @Test
    fun beaconSelectedAfterDwellWithExactTiming() {
        val f = ForkLook()
        val sel = feed(f, 7, LookSource.EYE, 0, 1000) { ray(8f) }
        assertEquals(220L to 1, sel)
        // Wrong side picks left.
        val f2 = ForkLook()
        assertEquals(-1, feed(f2, 7, LookSource.EYE, 0, 1000) { ray(-8.5f) }!!.second)
    }

    @Test
    fun dwellBoundaryPlusMinusOneMillisecond() {
        val d = DwellSelector(4f, 5.5f, 220)
        val targets = listOf(LookTarget(1, right))
        assertNull(d.update(0, ray(8f), targets))
        assertNull(d.update(219, ray(8f), targets))
        assertEquals(1, d.update(220, ray(8f), targets))
        val d2 = DwellSelector(4f, 5.5f, 220)
        assertNull(d2.update(0, ray(8f), targets))
        assertNull(d2.update(219, ray(8f), targets))
        assertNull(d2.update(221, null, targets))
    }

    @Test
    fun headDwellIsLongerAndCentreIsIgnored() {
        val f = ForkLook()
        assertEquals(300L, feed(f, 1, LookSource.HEAD, 0, 1000) { ray(-8f) }!!.first)
        // Straight ahead (between the beacons) never selects.
        assertNull(feed(ForkLook(), 1, LookSource.EYE, 0, 3000) { ray(0f) })
        // Manual source never dwells.
        assertNull(feed(ForkLook(), 1, LookSource.MANUAL, 0, 3000) { ray(8f) })
    }

    @Test
    fun hysteresisEntryFourExitFiveAndAHalf() {
        val d = DwellSelector(4f, 5.5f, 220)
        val target = listOf(LookTarget(1, Vec3(0f, 0f, -1f)))
        // 5° away: not entered.
        assertNull(d.update(0, ray(5f), target)); assertEquals(-1, d.current)
        // Enter at 3.9°, then drift to 5.2°: still held, dwell completes.
        assertNull(d.update(10, ray(3.9f), target))
        assertNull(d.update(100, ray(5.2f), target))
        assertEquals(1, d.update(230, ray(5.2f), target))
        // Leaving beyond 5.5° drops it.
        val d2 = DwellSelector(4f, 5.5f, 220)
        d2.update(0, ray(3f), target)
        d2.update(100, ray(5.6f), target)
        assertEquals(-1, d2.current)
    }

    @Test
    fun blinkInterruptsAndDwellRestarts() {
        val f = ForkLook()
        val sel = feed(f, 3, LookSource.EYE, 0, 1000) { t -> if (t == 150L) null else ray(8f) }
        // Restarted at 160 after the blink at 150: completes at 380.
        assertEquals(380L to 1, sel)
    }

    @Test
    fun latchesOncePerForkAndStaleForkIdsAreIgnoredByTheRun() {
        val f = ForkLook()
        assertNotNull(feed(f, 5, LookSource.EYE, 0, 400) { ray(8f) })
        assertNull(feed(f, 5, LookSource.EYE, 410, 2000) { ray(-8f) })
        // A new fork id can be chosen again.
        assertNotNull(feed(f, 6, LookSource.EYE, 2010, 2400) { ray(-8f) })
    }

    @Test
    fun targetsTransformedAfterPadMovement() {
        // The pad moved and turned: beacon centres follow the actual activity-space transform.
        val pad = Pose3(Vec3(0.3f, -0.2f, -0.5f), Quats.yawDegrees(20f))
        val scale = 0.1f
        val bl = pad.transformPoint(Vec3(-RenderFrame.BEACON_X, RenderFrame.BEACON_Y, -20f) * scale)
        val br = pad.transformPoint(Vec3(RenderFrame.BEACON_X, RenderFrame.BEACON_Y, -20f) * scale)
        val f = ForkLook()
        val sel = feed(f, 9, LookSource.EYE, 0, 1000, bl, br) { LookRay(eye, (br - eye).unit()) }
        assertEquals(1, sel!!.second)
        // The untransformed position would have missed.
        val f2 = ForkLook()
        val stale = feed(f2, 9, LookSource.EYE, 0, 1000, bl, br) { LookRay(eye, (Vec3(RenderFrame.BEACON_X, RenderFrame.BEACON_Y, -20f) * scale - eye).unit()) }
        assertNull(stale)
    }

    @Test
    fun manualOverridesGazeAndStaleForkIdIsIgnored() {
        val run = Run(RunConfig(11L, Playlist.FREE))
        val cmds = ArrayList<Command>()
        while (run.openFork == null) { Autopilot.decide(run, cmds); cmds.removeAll { it is Command.Turn }; run.tick(cmds) }
        val fork = run.openFork!!
        run.tick(emptyList(), listOf(Command.Turn(-1, fork.id + 100))) // stale id
        assertEquals(0, run.forkChoice)
        run.tick(emptyList(), listOf(Command.Turn(-1, fork.id))) // gaze latches
        assertEquals(-1, run.forkChoice)
        run.tick(emptyList(), listOf(Command.Turn(1, fork.id))) // second dwell cannot change it
        assertEquals(-1, run.forkChoice)
        run.tick(listOf(Command.Step(1)), emptyList()) // manual overrides
        assertEquals(1, run.forkChoice)
        // Same tick: direct beats dwell.
        run.tick(listOf(Command.Turn(-1, fork.id)), listOf(Command.Turn(1, fork.id)))
        assertEquals(-1, run.forkChoice)
    }

    @Test
    fun oneSpoolFocusAtATimeWithCooldown() {
        val run = Run(RunConfig(12L, Playlist.FREE))
        val cmds = ArrayList<Command>()
        while (run.nearestFocusable() == null) { Autopilot.decide(run, cmds); run.tick(cmds) }
        val first = run.nearestFocusable()!!
        run.tick(emptyList(), listOf(Command.Focus(first.id)))
        assertEquals(first.id, run.focusedPickup)
        val other = run.course.pickups.first { it.id != first.id && it.kind == PickupKind.SPOOL && it.tick > first.tick }
        run.tick(emptyList(), listOf(Command.Focus(other.id)))
        assertEquals(first.id, run.focusedPickup)
        // Focused spool is collected at its crossing even from another lane.
        var collected = false
        repeat(90) {
            for (e in run.tick(emptyList())) if (e is RunEvent.SpoolCollected && e.pickupId == first.id) { collected = true; assertTrue(e.focused) }
        }
        assertTrue(collected)
        // Spool focus dwell: 3°, 160 ms, then 1 s cooldown.
        val sf = SpoolFocus()
        val tgt = listOf(LookTarget(42, dirAt(2f)))
        var got: Pair<Long, Int>? = null
        var t = 0L
        while (t <= 2000 && got == null) { sf.update(t, ray(2f), tgt, pending = false)?.let { got = t to it }; t += 10 }
        assertEquals(160L to 42, got)
        assertNull(sf.update(600, ray(2f), tgt, pending = false))
        assertNull(sf.update(900, ray(2f), tgt, pending = true))
    }

    @Test
    fun eyeThenHeadThenButtonsWithNoInheritedDwell() {
        val arb = LookArbiter(eyeEnabled = true, headEnabled = true)
        assertEquals(LookSource.EYE, arb.update(0, eyeAvailable = true, headAvailable = true))
        assertEquals(LookSource.EYE, arb.update(300, eyeAvailable = false, headAvailable = true)) // within 350 ms
        assertEquals(LookSource.HEAD, arb.update(660, eyeAvailable = false, headAvailable = true))
        val gen = arb.generation
        assertEquals(LookSource.MANUAL, arb.update(1100, eyeAvailable = false, headAvailable = false).let { arb.update(1500, false, false) })
        assertTrue(arb.generation > gen)
        // Partial eye dwell does not transfer to head.
        val f = ForkLook()
        feed(f, 1, LookSource.EYE, 0, 150) { ray(8f) }
        assertTrue(f.progress > 0.5f)
        assertNull(feed(f, 1, LookSource.HEAD, 160, 400) { ray(8f) })
        assertEquals(460L, feed(f, 1, LookSource.HEAD, 410, 1000) { ray(8f) }!!.first)
    }

    private fun drive(c: LookCalibration, look: (LookCalibration.Step) -> Float) {
        var t = 0L
        repeat(400) {
            val s = c.step
            if (s == LookCalibration.Step.DONE || s == LookCalibration.Step.FAILED) return
            val target = when (s) { LookCalibration.Step.CENTER -> dirAt(0f); LookCalibration.Step.LEFT -> dirAt(-8f); else -> dirAt(8f) }
            c.update(t, ray(look(s)), target)
            t += 10
        }
    }

    private fun aim(s: LookCalibration.Step, centre: Float) = when (s) { LookCalibration.Step.CENTER -> centre; LookCalibration.Step.LEFT -> -8f; else -> 8f }

    @Test
    fun calibrationNeedsCentreAccuracyAndCorrectSigns() {
        val c = LookCalibration(Vec3(1f, 0f, 0f))
        drive(c) { aim(it, 1f) }
        assertEquals(LookCalibration.Step.DONE, c.step)
        // Mirrored signs fail.
        val c2 = LookCalibration(Vec3(-1f, 0f, 0f))
        drive(c2) { aim(it, 0f) }
        assertEquals(LookCalibration.Step.FAILED, c2.step)
        // Centre error above 4° fails.
        val c3 = LookCalibration(Vec3(1f, 0f, 0f))
        drive(c3) { aim(it, 6f) }
        assertEquals(LookCalibration.Step.FAILED, c3.step)
    }
}
