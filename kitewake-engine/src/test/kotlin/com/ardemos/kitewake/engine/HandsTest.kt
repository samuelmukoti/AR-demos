package com.ardemos.kitewake.engine

import com.ardemos.core.logic.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.min
import kotlin.random.Random

class HandsTest {
    private val right = Vec3(1f, 0f, 0f)
    private val up = Vec3(0f, 1f, 0f)

    private data class Pose(val dx: Float = 0f, val dy: Float = 0f, val pinch: Boolean = false, val valid: Boolean = true, val tips: Boolean = true)

    private fun sample(neutral: Vec3, tNs: Long, p: Pose): HandSample {
        val palm = neutral + Vec3(p.dx, p.dy, 0f)
        val wrist = if (p.valid) palm + Vec3(0f, -0.07f, 0.03f) else palm + Vec3(0f, -0.25f, 0f)
        val thumb = if (p.pinch) palm + Vec3(0f, 0.03f, -0.07f) else palm + Vec3(-0.03f, 0.02f, -0.06f)
        val index = if (p.pinch) palm + Vec3(0.01f, 0.03f, -0.07f) else palm + Vec3(0.02f, 0.03f, -0.08f)
        return HandSample(tNs, tracked = true, palm = palm, wrist = wrist, thumbTip = if (p.tips) thumb else null, indexTip = if (p.tips) index else null)
    }

    /** Plays a trace at [hz] for [ms]; returns emitted signals with their times (ms). */
    private fun play(
        rec: HandRecognizer, neutral: Vec3, hz: Int, ms: Int, startMs: Long = 0, skip: (Long) -> Boolean = { false },
        f: (Long) -> Pose,
    ): List<Pair<Long, HandSignal>> {
        val out = ArrayList<Pair<Long, HandSignal>>()
        val stepNs = 1_000_000_000L / hz
        var t = startMs * 1_000_000L
        val end = (startMs + ms) * 1_000_000L
        while (t <= end) {
            val tMs = t / 1_000_000L
            if (!skip(tMs)) rec.update(sample(neutral, t, f(tMs)))?.let { out += tMs to it }
            rec.heartbeat(t)?.let { out += tMs to it }
            t += stepNs
        }
        return out
    }

    /** A flick of [amp] metres on one axis over [riseMs], held, then returned. */
    private fun flick(tMs: Long, startMs: Long, amp: Float, riseMs: Long = 120, holdMs: Long = 200, returnMs: Long = 300): Float {
        val t = tMs - startMs
        return when {
            t < 0 -> 0f
            t < riseMs -> amp * t / riseMs
            t < riseMs + holdMs -> amp
            t < riseMs + holdMs + returnMs -> amp * (1f - (t - riseMs - holdMs).toFloat() / returnMs)
            else -> 0f
        }
    }

    private val n = Vec3(0.1f, 1.0f, -0.4f)
    private fun rec(seated: Boolean = false) = HandRecognizer(n, right, up, seated)

    @Test
    fun calibrationNeedsSteadyPalmForPointEightSeconds() {
        val c = HandCalibrator()
        val rnd = Random(1)
        var neutral: Vec3? = null
        var t = 0L
        while (t < 2_000_000_000L && neutral == null) {
            neutral = c.add(sample(n, t, Pose(rnd.nextFloat() * 0.006f - 0.003f, rnd.nextFloat() * 0.006f - 0.003f)))
            t += 16_666_667L
        }
        assertNotNull(neutral)
        assertTrue(t in 780_000_000L..900_000_000L)
        assertEquals(n.x, neutral!!.x, 0.004f)
        // Jitter of ±30 mm never calibrates.
        val c2 = HandCalibrator()
        var got: Vec3? = null
        for (i in 0 until 120) got = got ?: c2.add(sample(n, i * 16_666_667L, Pose(rnd.nextFloat() * 0.06f - 0.03f, rnd.nextFloat() * 0.06f - 0.03f)))
        assertNull(got)
        // Too few samples (10 Hz) never calibrates.
        val c3 = HandCalibrator()
        for (i in 0 until 12) got = got ?: c3.add(sample(n, i * 100_000_000L, Pose()))
        assertNull(got)
    }

    @Test
    fun lateralFlickFiresOnceAtThirtySixtyAndNinetyHz() {
        for (hz in listOf(30, 60, 90)) for (dir in listOf(-1, 1)) {
            val r = rec()
            val out = play(r, n, hz, 1500) { Pose(dx = dir * flick(it, 300, 0.08f)) }
            assertEquals("hz $hz dir $dir: $out", listOf<HandSignal>(HandSignal.Step(dir)), out.map { it.second })
            // Fires within the rise, well under the latency budget.
            assertTrue(out[0].first in 300L..480L)
        }
    }

    @Test
    fun eitherHandWorksWithItsOwnNeutral() {
        val leftNeutral = Vec3(-0.25f, 0.95f, -0.35f)
        val r = HandRecognizer(leftNeutral, right, up)
        val out = play(r, leftNeutral, 60, 1500) { Pose(dx = flick(it, 200, -0.08f)) }
        assertEquals(listOf<HandSignal>(HandSignal.Step(-1)), out.map { it.second })
    }

    @Test
    fun jumpAndSlideFlicks() {
        val r = rec()
        val out = play(r, n, 60, 2500) { t -> Pose(dy = flick(t, 200, 0.09f) + flick(t, 1400, -0.08f)) }
        assertEquals(listOf(HandSignal.Jump, HandSignal.Slide), out.map { it.second })
    }

    @Test
    fun jitterAtRestProducesNothing() {
        val rnd = Random(7)
        val r = rec()
        val out = play(r, n, 60, 10_000) { Pose(rnd.nextFloat() * 0.016f - 0.008f, rnd.nextFloat() * 0.016f - 0.008f) }
        assertTrue(out.toString(), out.isEmpty())
    }

    @Test
    fun diagonalMotionIsRejected() {
        val r = rec()
        val out = play(r, n, 60, 1500) { val v = flick(it, 200, 0.08f); Pose(dx = v, dy = v) }
        assertTrue(out.toString(), out.isEmpty())
    }

    @Test
    fun slowDriftNeverFlicks() {
        val r = rec()
        val out = play(r, n, 60, 4000) { Pose(dx = min(0.09f, it / 3000f * 0.09f)) }
        assertTrue(out.toString(), out.isEmpty())
    }

    @Test
    fun heldMotionAndReturnStrokeFireOnce() {
        val r = rec()
        val out = play(r, n, 60, 3000) { Pose(dx = flick(it, 200, 0.08f, riseMs = 120, holdMs = 1500, returnMs = 90)) }
        assertEquals(listOf<HandSignal>(HandSignal.Step(1)), out.map { it.second })
    }

    @Test
    fun cooldownBlocksAQuickSecondFlickButNotALaterOne() {
        val r = rec()
        val out = play(r, n, 90, 2500) { t ->
            Pose(dx = flick(t, 100, 0.08f, 80, 40, 60) + flick(t, 290, 0.08f, 60, 40, 60) + flick(t, 1200, 0.08f, 80, 60, 80))
        }
        assertEquals(2, out.size)
        assertTrue(out[1].first >= 1200)
    }

    @Test
    fun pinchFiresOnceAndChatterDoesNot() {
        val r = rec()
        val out = play(r, n, 60, 2000) { t -> Pose(pinch = t in 300..600) }
        assertEquals(listOf<HandSignal>(HandSignal.Power), out.map { it.second })
        // Chatter: closed 30 ms, open 30 ms.
        val r2 = rec()
        val chatter = play(r2, n, 90, 2000) { t -> Pose(pinch = (t / 30) % 2 == 0L) }
        assertTrue(chatter.toString(), chatter.isEmpty())
        // Fork open: no pinch; missing tips: no pinch but flicks still work.
        val r3 = rec(); r3.forkOpen = true
        assertTrue(play(r3, n, 60, 1000) { t -> Pose(pinch = t > 100) }.isEmpty())
        val r4 = rec()
        val noTips = play(r4, n, 60, 1500) { t -> Pose(dx = flick(t, 300, 0.08f), tips = false) }
        assertEquals(listOf<HandSignal>(HandSignal.Step(1)), noTips.map { it.second })
    }

    @Test
    fun pinchIsSuppressedDuringAFlickAndRequiresRearm() {
        val r = rec()
        // Pinch while far from rest (mid flick): nothing.
        val out = play(r, n, 60, 900) { t -> Pose(dx = if (t > 100) 0.07f else 0f, pinch = t > 100) }
        assertTrue(out.none { it.second == HandSignal.Power })
        // Held pinch only fires once; it must open ≥38 mm for 100 ms to rearm.
        val r2 = rec()
        val held = play(r2, n, 60, 3000) { t -> Pose(pinch = t in 200..2200 || t > 2260) }
        assertEquals(1, held.count { it.second == HandSignal.Power })
        val r3 = rec()
        val rearmed = play(r3, n, 60, 3000) { t -> Pose(pinch = t in 200..500 || t > 1400) }
        assertEquals(2, rearmed.count { it.second == HandSignal.Power })
    }

    @Test
    fun invalidJointsAndStaleFramesClearEvidence() {
        val r = rec()
        // Wrist 250 mm from the palm: invalid, ignored, then lost.
        val bad = play(r, n, 60, 1000) { t -> Pose(dx = flick(t, 200, 0.08f), valid = false) }
        assertTrue(bad.none { it.second is HandSignal.Step })
        // A 150 ms gap in the middle of the rise: the flick is not inferred across it.
        val r2 = rec()
        val gap = play(r2, n, 60, 1500, skip = { it in 330..480 }) { t -> Pose(dx = flick(t, 300, 0.08f, riseMs = 200)) }
        assertTrue(gap.toString(), gap.none { it.second is HandSignal.Step })
    }

    @Test
    fun seatedModeScalesThresholdsToSeventyFivePercent() {
        val small = { t: Long -> Pose(dx = flick(t, 200, 0.048f, riseMs = 110)) }
        assertTrue(play(rec(seated = false), n, 60, 1200, f = small).isEmpty())
        assertEquals(listOf<HandSignal>(HandSignal.Step(1)), play(rec(seated = true), n, 60, 1200, f = small).map { it.second })
    }

    @Test
    fun lossPausesAndReacquisitionNeedsStableNeutral() {
        val r = rec()
        val out = ArrayList<Pair<Long, HandSignal>>()
        out += play(r, n, 60, 500) { Pose() }
        // Hand leaves for 600 ms (no samples at all): heartbeat reports Lost after 300 ms.
        out += play(r, n, 60, 600, startMs = 517, skip = { true }) { Pose() }
        assertEquals(HandSignal.Lost, out.last().second)
        assertTrue(r.lost)
        // Comes back displaced (as if mid-flick): no flick, no Ready.
        val back = play(r, n, 60, 500, startMs = 1120) { Pose(dx = 0.07f) }
        assertTrue(back.isEmpty())
        // Returns to neutral: Ready after 400 ms, then flicks work again.
        val ready = play(r, n, 60, 600, startMs = 1630) { Pose() }
        assertEquals(listOf<HandSignal>(HandSignal.Ready), ready.map { it.second })
        val after = play(r, n, 60, 1200, startMs = 2240) { t -> Pose(dx = flick(t, 2400, 0.08f)) }
        assertEquals(listOf<HandSignal>(HandSignal.Step(1)), after.map { it.second })
    }

    @Test
    fun disabledDuringUiProducesNothing() {
        val r = rec(); r.enabled = false
        assertTrue(play(r, n, 60, 1500) { t -> Pose(dx = flick(t, 300, 0.08f), pinch = t > 900) }.isEmpty())
    }

    @Test
    fun replayableFixtureGivesTheSameSignals() {
        // An in-memory joint fixture, replayed twice, gives identical results.
        val rnd = Random(42)
        val fixture = (0 until 240).map { i ->
            val t = i * 16_666_667L
            val tMs = t / 1_000_000L
            sample(n, t, Pose(dx = flick(tMs, 500, 0.075f) + rnd.nextFloat() * 0.004f, dy = rnd.nextFloat() * 0.004f, pinch = tMs in 2000..2300))
        }
        fun replay(): List<HandSignal> { val r = rec(); return fixture.mapNotNull { r.update(it) } }
        val a = replay()
        assertEquals(a, replay())
        assertEquals(listOf(HandSignal.Step(1), HandSignal.Power), a)
    }
}
