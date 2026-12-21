package com.ardemos.kitewake.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CourseTest {
    /** Runs the prescribed bot for [seconds]; returns the run. Fails on any damage. */
    private fun botRun(seed: Long, seconds: Int, playlist: Playlist = Playlist.FREE, check: (Run) -> Unit = {}): Run {
        val run = Run(RunConfig(seed, playlist))
        val cmds = ArrayList<Command>()
        repeat(seconds * 60) {
            Autopilot.decide(run, cmds)
            val ev = run.tick(cmds)
            for (e in ev) {
                assertFalse("seed $seed hit at tick ${run.activeTick}: $e", e is RunEvent.Hit || e is RunEvent.Protected || e is RunEvent.ForkMissed)
            }
            check(run)
        }
        return run
    }

    @Test
    fun speedCurveIsMonotonicIntegerAndCapped() {
        var prev = 0
        for (t in 0..12000) {
            val v = SpeedProfile.mmPerS(t)
            assertTrue(v >= prev); prev = v
        }
        assertEquals(7000, SpeedProfile.mmPerS(0))
        assertEquals(9000, SpeedProfile.mmPerS(1200))
        assertEquals(12000, SpeedProfile.mmPerS(3600))
        assertEquals(15000, SpeedProfile.mmPerS(7200))
        assertEquals(16000, SpeedProfile.mmPerS(10800))
        assertEquals(16000, SpeedProfile.mmPerS(500000))
    }

    @Test
    fun distanceIntegralCarriesRemainder() {
        val table = DistanceTable()
        // 60 ticks at 7000 mm/s ≈ 7 m (speed rises slightly through the first second).
        assertTrue(table.at(60) in 7000L..7100L)
        var sum = 0L; var rem = 0
        for (t in 0 until 600) { val acc = rem + SpeedProfile.mmPerS(t); sum += acc / 60; rem = acc % 60 }
        assertEquals(sum, table.at(600))
    }

    @Test
    fun goldenSeedFirstTwentyRowsArePinned() {
        val c = Course(GOLDEN_SEED, training = false, table = DistanceTable())
        c.ensure(1_000_000)
        val sig = c.rows.take(20).joinToString(" ") { "${it.kind.name[0]}${if (it.kind == RowKind.SINGLE) it.lane + 1 else ""}@${it.tick}" }
        assertEquals(GOLDEN, sig)
        assertEquals(20, sig.split(' ').size)
    }

    @Test
    fun forksScheduledFirstWithReservations() {
        val c = Course(99L, training = false, table = DistanceTable())
        c.ensure(4_000_000)
        val forks = c.rows.filter { it.kind == RowKind.FORK }
        assertEquals(1200, forks[0].tick)
        for (i in 1 until forks.size) assertEquals(SpeedProfile.forkInterval(forks[i - 1].tick), forks[i].tick - forks[i - 1].tick)
        val ordinary = c.rows.filter { it.kind != RowKind.FORK }
        for (f in forks) for (r in ordinary) {
            assertFalse("row ${r.tick} inside reservation of fork ${f.tick}", r.tick > f.tick - Tuning.FORK_RESERVE_BEFORE && r.tick < f.tick + Tuning.FORK_RESERVE_AFTER)
        }
        // Fork approaches carry no pickups once selection opens.
        for (f in forks) for (p in c.pickups) assertFalse(p.tick in (f.tick - Tuning.FORK_LEAD_TICKS)..f.tick)
        // Gold side is randomised.
        assertTrue(forks.any { it.goldSide < 0 } && forks.any { it.goldSide > 0 })
    }

    @Test
    fun spacingFollowsBandsAndNoThirdIdenticalRow() {
        for (seed in 0L until 50L) {
            val c = Course(seed, training = false, table = DistanceTable())
            c.ensure(3_500_000)
            val rows = c.rows.toList()
            assertEquals(Tuning.START_CLEAR_TICKS, rows.first { it.kind != RowKind.FORK }.tick)
            for (i in 1 until rows.size) {
                val a = rows[i - 1]; val b = rows[i]
                if (a.kind != RowKind.FORK && b.kind != RowKind.FORK) assertEquals(SpeedProfile.rowSpacing(a.tick), b.tick - a.tick)
                assertTrue(b.tick - a.tick >= 81)
                if (b.tick < 1200) assertTrue(b.kind != RowKind.TWIN)
            }
            val ord = rows.filter { it.kind != RowKind.FORK }
            for (i in 2 until ord.size) assertFalse("seed $seed three ${ord[i].kind}", ord[i].kind == ord[i - 1].kind && ord[i].kind == ord[i - 2].kind)
            assertEquals(0, c.rejectedRows)
        }
    }

    @Test
    fun templateMixIsRoughlyFortyTwentyTwentyTwenty() {
        val counts = IntArray(RowKind.entries.size)
        for (seed in 0L until 40L) {
            val c = Course(seed * 7919, training = false, table = DistanceTable())
            c.ensure(5_000_000)
            c.rows.filter { it.tick >= 1200 && it.isObstacle }.forEach { counts[it.kind.ordinal]++ }
        }
        val total = counts.sum().toFloat()
        val single = counts[RowKind.SINGLE.ordinal] / total
        val twin = counts[RowKind.TWIN.ordinal] / total
        assertTrue("single $single", single in 0.30f..0.48f)
        assertTrue("twin $twin", twin in 0.12f..0.28f)
        assertTrue(counts[RowKind.RIPPLE.ordinal] / total in 0.12f..0.30f)
        assertTrue(counts[RowKind.COMB.ordinal] / total in 0.12f..0.30f)
    }

    @Test
    fun spoolsFollowTheSafeRouteWithCapsulesEverySixthRow() {
        val c = Course(5L, training = false, table = DistanceTable())
        c.ensure(2_000_000)
        val byRow = c.pickups.groupBy { it.rowId }
        var ordinal = 0
        for (row in c.rows) {
            if (row.kind == RowKind.FORK) continue
            val ps = byRow[row.id]!!
            assertEquals(3, ps.size)
            assertEquals(listOf(row.tick - 45, row.tick - 30, row.tick - 15), ps.map { it.tick })
            for (p in ps) assertFalse("spool on a blocked lane", row.blocks(p.lane))
            assertEquals(if (row.kind == RowKind.RIPPLE) 1.45f else 0.30f, ps[2].y)
            assertEquals(ordinal % 6 == 5, ps[1].kind == PickupKind.CAPSULE)
            if (!row.blocks(0)) assertTrue(ps.all { it.lane == 0 })
            ordinal++
        }
    }

    @Test
    fun everyTemplateClearsFromAllLanesAcrossTheSafeWindowAtEveryBandBoundary() {
        val speeds = SpeedProfile.BAND_STARTS.map { SpeedProfile.mmPerS(it) } + SpeedProfile.MAX_MM_S
        val templates = listOf(RowKind.SINGLE to -1, RowKind.SINGLE to 0, RowKind.SINGLE to 1, RowKind.TWIN to 0, RowKind.RIPPLE to 0, RowKind.COMB to 0)
        for (v in speeds) for ((k, l) in templates) for (from in -1..1) {
            // Broad safe window: 0.60 s (36 ticks) to 0.20 s (12 ticks) ahead, every tick in between.
            for (lead in 12..36) assertTrue("$k lane $l from $from at $v lead $lead", CourseValidator.clearsFrom(k, l, from, v, lead))
            // And no prescribed move needed means resting is safe.
            if (CourseValidator.prescribed(k, l, from) == null) assertTrue(CourseValidator.clearsFrom(k, l, from, v, 0))
        }
    }

    @Test
    fun earliestAndLatestAcceptedMovesBracketTheWindow() {
        for (v in SpeedProfile.BAND_STARTS.map { SpeedProfile.mmPerS(it) }) {
            for (k in listOf(RowKind.RIPPLE, RowKind.COMB)) {
                val ok = (0..60).filter { CourseValidator.clearsFrom(k, 0, 0, v, it) }
                assertTrue("$k at $v: $ok", ok.first() <= 12 && ok.last() >= 36)
                // Too early fails against the far face (the action has expired), too late against the near face.
                assertFalse(CourseValidator.clearsFrom(k, 0, 0, v, 60))
                assertFalse(CourseValidator.clearsFrom(k, 0, 0, v, 1))
            }
            val okStep = (0..60).filter { CourseValidator.clearsFrom(RowKind.SINGLE, 0, 0, v, it) }
            assertTrue(okStep.first() <= 12 && okStep.last() == 60)
            assertFalse(CourseValidator.clearsFrom(RowKind.SINGLE, 0, 0, v, 2))
        }
    }

    @Test
    fun thousandSeedsFourMinutesWithoutDamageAndBoundedPools() {
        for (seed in 0L until 1000L) {
            val run = botRun(seed * 104729L + 17, 240) { r ->
                if (r.activeTick % 30 == 0) {
                    val ahead = r.course.rows.filter { val a = r.aheadM(it.distMm); a > -Tuning.RENDER_BEHIND_M && a < Tuning.RENDER_AHEAD_M }
                    assertTrue(ahead.count { it.isObstacle } <= 4)
                    assertTrue(ahead.count { it.kind == RowKind.FORK } <= 1)
                    val rewards = r.course.pickups.count { !it.collected && r.aheadM(it.distMm) in -2f..Tuning.RENDER_AHEAD_M }
                    assertTrue(rewards <= Pools.MAX_REWARDS)
                }
            }
            assertEquals(3, run.knots)
            assertEquals(0, run.course.rejectedRows)
        }
    }

    @Test
    fun recordedSafeRunReachesTheSpeedCapWithoutDamage() {
        val run = botRun(GOLDEN_SEED, 200)
        assertEquals(SpeedProfile.MAX_MM_S, run.speedMmS())
        assertTrue(run.cleanForks >= 9)
        assertTrue(run.score > 0)
    }

    @Test
    fun cueLeadAtLeastOnePointTwoFiveSecondsAtEverySpeed() {
        for (t in listOf(0, 1200, 3600, 7200, 10800, 20000)) {
            val v = SpeedProfile.mmPerS(t) / 1000f
            assertTrue(Tuning.RENDER_AHEAD_M / v >= 1.25f)
            // The largest half-depth sum is 0.45 m: under four ticks of lead or tail at minimum speed.
            assertTrue((Row.BOBBIN_D / 2 + Tuning.PIP_HALF_DEPTH) / (SpeedProfile.MIN_MM_S / 60000f) < 4f)
        }
    }

    @Test
    fun hourLongRunReplaysIdenticallyFromItsGhost() {
        val config = RunConfig(424242L, Playlist.FREE)
        val run = Run(config)
        val rec = GhostRecorder(config)
        val cmds = ArrayList<Command>()
        repeat(60 * 60 * 60) {
            Autopilot.decide(run, cmds)
            rec.record(run.tick + 1, cmds, emptyList())
            run.tick(cmds)
            assertTrue(run.phase == RunPhase.RUNNING)
        }
        assertEquals(3, run.knots)
        assertTrue(run.distMm > 50_000_000L)
        val bytes = GhostCodec.encode(rec.finish(run.tick, run.score)!!)
        assertNotNull(bytes)
        assertTrue(bytes!!.size < GhostCodec.MAX_BYTES)
        val ghost = GhostRunner.create(GhostCodec.decode(bytes), config)!!
        ghost.advanceTo(run.tick)
        assertEquals(run.stateHash(), ghost.run.stateHash())
        assertEquals(run.score, ghost.run.score)
    }

    companion object {
        const val GOLDEN_SEED = 20261221L
        const val GOLDEN = "S1@240 C@408 S0@576 S1@744 C@912 F@1200 R@1344 R@1476 T@1608 S0@1740 R@1872 R@2004 T@2136 F@2400 S0@2544 C@2676 R@2808 C@2940 S2@3072 T@3204"
    }
}
