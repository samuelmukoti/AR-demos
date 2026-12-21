package com.ardemos.kitewake.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CollisionTest {
    private val bobbin0 = Row(1, RowKind.SINGLE, 0, 0, 0)
    private val ripple = Row(2, RowKind.RIPPLE, 0, 0, 0)
    private val comb = Row(3, RowKind.COMB, 0, 0, 0)
    private val twin = Row(4, RowKind.TWIN, 0, 0, 0)

    private fun still(x: Float, feet: Float = 0f, h: Float = Tuning.STAND_HEIGHT) = BodySample(x, feet, feet + h)

    @Test
    fun exactLateralTangencyClearsAndBarelyInsideHits() {
        val p = bobbin0.parts[0]
        val tangent = p.maxX + Tuning.PIP_HALF_WIDTH
        assertFalse(Collision.sweep(bobbin0, 0.3f, -0.3f, still(tangent), still(tangent)).hit)
        val inside = Math.nextDown(tangent)
        assertTrue(Collision.sweep(bobbin0, 0.3f, -0.3f, still(inside), still(inside)).hit)
        assertFalse(Collision.sweep(bobbin0, 0.3f, -0.3f, still(Math.nextUp(tangent)), still(Math.nextUp(tangent))).hit)
    }

    @Test
    fun exactVerticalTangencyClears() {
        // Feet exactly at the ripple top: tangent, no hit. A hair lower: hit.
        assertFalse(Collision.sweep(ripple, 0.2f, -0.2f, still(0f, Row.RIPPLE_H), still(0f, Row.RIPPLE_H)).hit)
        assertTrue(Collision.sweep(ripple, 0.2f, -0.2f, still(0f, Math.nextDown(Row.RIPPLE_H)), still(0f, Math.nextDown(Row.RIPPLE_H))).hit)
        // Crown exactly at the comb's lower edge clears.
        val s = BodySample(0f, 0f, Row.COMB_LOW)
        assertFalse(Collision.sweep(comb, 0.2f, -0.2f, s, s).hit)
        assertTrue(Collision.sweep(comb, 0.2f, -0.2f, s.copy(crown = Math.nextUp(Row.COMB_LOW)), s.copy(crown = Math.nextUp(Row.COMB_LOW))).hit)
    }

    @Test
    fun zTangencyClearsAndOverlapHits() {
        val hd = Row.BOBBIN_D / 2 + Tuning.PIP_HALF_DEPTH
        assertFalse(Collision.sweep(bobbin0, hd + 0.2f, hd, still(0f), still(0f)).hit)
        assertTrue(Collision.sweep(bobbin0, hd + 0.2f, Math.nextDown(hd), still(0f), still(0f)).hit)
    }

    @Test
    fun noTunnellingWhenTheRowPassesInsideOneTick() {
        // The row jumps from 5 m ahead to 5 m behind in one tick: still a hit.
        assertTrue(Collision.sweep(bobbin0, 5f, -5f, still(0f), still(0f)).hit)
        // ...but not if Pip is in the next lane the whole time.
        assertFalse(Collision.sweep(bobbin0, 5f, -5f, still(1.4f), still(1.4f)).hit)
    }

    @Test
    fun laneInterpolationWithinTheTick() {
        // Pip moves from lane 0 to clear during a tick where the z overlap is only at the end.
        val hd = Row.BOBBIN_D / 2 + Tuning.PIP_HALF_DEPTH
        // z overlap occupies s ∈ (0.5, 1]; x leaves the bobbin's x range at s = 0.4: clear.
        val clearX = bobbin0.parts[0].maxX + Tuning.PIP_HALF_WIDTH
        val x1 = clearX / 0.4f
        assertFalse(Collision.sweep(bobbin0, hd * 3, -hd, still(0f), still(x1)).hit)
        // Leaving at s = 0.6 overlaps (0.5, 0.6): hit.
        assertTrue(Collision.sweep(bobbin0, hd * 3, -hd, still(0f), still(clearX / 0.6f)).hit)
    }

    @Test
    fun earlyAndLateJumpsAndSlides() {
        val v = 9000
        assertTrue(CourseValidator.clearsFrom(RowKind.RIPPLE, 0, 0, v, 24))
        assertFalse(CourseValidator.clearsFrom(RowKind.RIPPLE, 0, 0, v, 3)) // too late
        assertFalse(CourseValidator.clearsFrom(RowKind.RIPPLE, 0, 0, v, 50)) // landed before the crossing
        assertTrue(CourseValidator.clearsFrom(RowKind.COMB, 0, 0, v, 24))
        assertFalse(CourseValidator.clearsFrom(RowKind.COMB, 0, 0, v, 2))
        assertFalse(CourseValidator.clearsFrom(RowKind.COMB, 0, 0, v, 55)) // slide expired
        // A jump never passes a comb, a slide never passes a ripple.
        val m = PlayerMotion(); m.apply(Command.Jump)
        repeat(24) { m.advance(); m.expire() }
        assertTrue(Collision.sweep(comb, 0.1f, -0.1f, m.sample(), m.sample()).hit)
    }

    @Test
    fun stanceExpiresAtTickBoundaries() {
        val m = PlayerMotion()
        m.apply(Command.Slide)
        assertEquals(Tuning.SLIDE_HEIGHT, m.sample().crown - m.sample().feet, 0f)
        repeat(Tuning.SLIDE_TICKS) {
            // The whole tick sweeps with the folded crown, including the expiry tick.
            m.advance()
            assertEquals(Tuning.SLIDE_HEIGHT, m.sample().crown, 1e-6f)
            m.expire()
        }
        assertEquals(Stance.RUN, m.stance)
        assertEquals(Tuning.STAND_HEIGHT, m.sample().crown, 1e-6f)
        // Jump follows 1.3·4u(1−u) and lands at exactly 48 ticks.
        m.apply(Command.Jump)
        repeat(24) { m.advance(); m.expire() }
        assertEquals(1.3f, m.feet, 1e-5f)
        repeat(24) { m.advance(); m.expire() }
        assertEquals(Stance.RUN, m.stance)
        assertEquals(0f, m.feet, 0f)
    }

    @Test
    fun stepsAreLinearIgnoreEdgesAndBufferSixTicks() {
        val m = PlayerMotion()
        m.apply(Command.Step(1))
        m.advance()
        assertEquals(1.4f / 12, m.x, 1e-6f)
        // Outward at the edge is ignored once there.
        repeat(11) { m.advance() }
        assertEquals(1.4f, m.x, 1e-6f)
        assertFalse(m.apply(Command.Step(1)))
        // Buffer: a step arriving 6 ticks before the axis frees runs; one arriving 7 ticks before does not.
        m.apply(Command.Step(-1))
        repeat(5) { m.advance() }
        assertTrue(m.apply(Command.Step(-1))) // buffered, 7 ticks left
        repeat(7) { m.startBuffered(); m.advance() }
        m.startBuffered()
        assertEquals(0, m.lane)
        assertFalse(m.horizontalBusy)
        m.apply(Command.Step(-1))
        repeat(6) { m.advance() }
        m.apply(Command.Step(1)) // 6 ticks before free
        repeat(6) { m.startBuffered(); m.advance() }
        m.startBuffered()
        assertTrue(m.horizontalBusy)
        assertEquals(0, m.lane)
    }

    @Test
    fun grazeMetricMeasuresMinimumClearanceDuringOverlap() {
        val p = bobbin0.parts[0]
        val near = p.maxX + Tuning.PIP_HALF_WIDTH + 0.1f
        val r = Collision.sweep(bobbin0, 0.3f, -0.3f, still(near), still(near))
        assertFalse(r.hit)
        assertEquals(0.1f, r.minClearance, 1e-5f)
        // Adjacent lane at rest: 0.6 clear, no graze.
        assertEquals(0.6f, Collision.sweep(bobbin0, 0.3f, -0.3f, still(1.4f), still(1.4f)).minClearance, 1e-5f)
        // No z overlap: infinite clearance.
        assertEquals(Float.POSITIVE_INFINITY, Collision.sweep(bobbin0, 3f, 2f, still(near), still(near)).minClearance)
        // Moving away: the minimum is at the start of the overlap.
        val r2 = Collision.sweep(bobbin0, 0.45f, 0.25f, still(near), still(near + 1f))
        assertEquals(0.1f, r2.minClearance, 1e-4f)
        // Vertical over a ripple.
        val j = Collision.sweep(ripple, 0.2f, -0.2f, still(0f, Row.RIPPLE_H + 0.05f), still(0f, Row.RIPPLE_H + 0.05f))
        assertEquals(0.05f, j.minClearance, 1e-5f)
    }

    @Test
    fun twinRowResolvesOnceAcrossBothParts() {
        val run = Run(RunConfig(1L, Playlist.FREE))
        // Find the first twin and stand in an outer lane.
        run.course.ensure(3_000_000)
        val tw = run.course.rows.first { it.kind == RowKind.TWIN }
        assertTrue(Collision.sweep(twin, 0.1f, -0.1f, still(-1.4f), still(1.4f)).hit)
        assertEquals(2, tw.parts.size)
        var hits = 0
        val cmds = ArrayList<Command>()
        while (run.activeTick < tw.tick + 30 && run.phase == RunPhase.RUNNING) {
            Autopilot.decide(run, cmds)
            // Sabotage only the twin: stay in lane −1 before it.
            if (tw.tick - run.activeTick in 0..40) {
                cmds.removeAll { it is Command.Step }
                if (run.motion.lane != -1 && !run.motion.horizontalBusy) cmds += Command.Step(-1)
            }
            for (e in run.tick(cmds)) if (e is RunEvent.Hit && e.rowId == tw.id) hits++
        }
        assertEquals(1, hits)
    }

    @Test
    fun collectionBoundaries() {
        val s = still(0f)
        assertTrue(Collision.collects(0.55f, 0.3f, 0f, s, s, false))
        assertFalse(Collision.collects(Math.nextUp(0.55f), 0.3f, 0f, s, s, false))
        assertTrue(Collision.collects(5f, 0.3f, 0f, s, s, ignoreLateral = true))
        // Vertical distance to the body interval [feet, crown].
        assertTrue(Collision.collects(0f, Tuning.STAND_HEIGHT + 0.40f, 0f, s, s, false))
        assertFalse(Collision.collects(0f, Tuning.STAND_HEIGHT + 0.41f, 0f, s, s, false))
        val air = BodySample(0f, 1.2f, 2.3f)
        assertTrue(Collision.collects(0f, 1.45f, 0f, air, air, false))
        assertFalse(Collision.collects(0f, 0.30f, 0f, air, air, false))
        // Interpolated x at the crossing parameter.
        assertTrue(Collision.collects(1.4f, 0.3f, 1f, still(0f), still(1.4f), false))
        assertFalse(Collision.collects(1.4f, 0.3f, 0f, still(0f), still(1.4f), false))
    }
}
