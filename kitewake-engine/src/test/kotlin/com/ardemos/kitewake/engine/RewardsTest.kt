package com.ardemos.kitewake.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RewardsTest {
    private val cmds = ArrayList<Command>()

    /** Ticks with the bot; while [sabotage] is true the bot ignores obstacles (forks still taken). */
    private fun tick(run: Run, sabotage: Boolean = false, preferGold: Boolean = true): List<RunEvent> {
        Autopilot.decide(run, cmds, preferGold)
        if (sabotage) cmds.removeAll { it !is Command.Turn }
        return run.tick(cmds)
    }

    /** Sabotages until [n] impacts (hits or protected) happened. */
    private fun takeImpacts(run: Run, n: Int): List<RunEvent> {
        val seen = ArrayList<RunEvent>()
        var guard = 0
        while (seen.size < n && run.phase == RunPhase.RUNNING && guard++ < 20000) {
            for (e in tick(run, sabotage = true)) if (e is RunEvent.Hit || e is RunEvent.Protected) seen += e
        }
        return seen
    }

    @Test
    fun multiplierBoundaries() {
        assertEquals(1, Points.multiplier(0))
        assertEquals(1, Points.multiplier(4))
        assertEquals(2, Points.multiplier(5))
        assertEquals(4, Points.multiplier(19))
        assertEquals(5, Points.multiplier(20))
        assertEquals(5, Points.multiplier(1000))
        assertEquals(25L, Points.event(Points.CLEAN_OBSTACLE, 4, false))
        assertEquals(50L, Points.event(Points.CLEAN_OBSTACLE, 5, false))
        assertEquals(100L, Points.event(Points.CLEAN_OBSTACLE, 5, true))
        assertEquals(500L, Points.event(Points.CLEAN_TURN, 99, true))
    }

    @Test
    fun scoreUsesChainBeforeTheEventAndIncrementsOncePerCleanRow() {
        val run = Run(RunConfig(3L, Playlist.FREE))
        var cleanRows = 0
        while (cleanRows < 12) for (e in tick(run)) if (e is RunEvent.CleanRow) {
            cleanRows++
            assertEquals(cleanRows, e.chain)
        }
        assertEquals(12, run.chain)
        assertEquals(run.breakdown.total, run.score)
        assertTrue(run.breakdown.obstacles + run.breakdown.turns > 0)
    }

    @Test
    fun simultaneousPickupsBothCount() {
        val run = Run(RunConfig(4L, Playlist.FREE))
        val t = 100
        val d = DistanceTable.SHARED.at(t)
        val idx = run.course.pickups.indexOfFirst { it.distMm > d }.let { if (it < 0) run.course.pickups.size else it }
        run.course.pickups.add(idx, Pickup(9001, PickupKind.SPOOL, 0, 0.3f, t, d, rowId = -1))
        run.course.pickups.add(idx + 1, Pickup(9002, PickupKind.SPOOL, 0, 0.3f, t, d, rowId = -1))
        val collected = ArrayList<Int>()
        repeat(t + 2) { for (e in run.tick(emptyList())) if (e is RunEvent.SpoolCollected) collected += e.pickupId }
        assertEquals(listOf(9001, 9002), collected)
        assertEquals(2, run.spools)
        assertEquals(20L, run.breakdown.spools)
    }

    @Test
    fun hitsCostKnotsWithImmunityAndChaseEndsTheRun() {
        val run = Run(RunConfig(5L, Playlist.FREE))
        repeat(600) { tick(run) }
        assertTrue(run.chain > 0)
        val first = takeImpacts(run, 1)
        assertTrue(first[0] is RunEvent.Hit)
        assertEquals(2, run.knots); assertEquals(0, run.chain)
        assertEquals(Tuning.IMMUNITY_TICKS - 1, run.immunity)
        assertEquals(Mark.HIT, run.marks.last())
        takeImpacts(run, 1); assertEquals(1, run.knots)
        val last = ArrayList<RunEvent>()
        while (run.phase == RunPhase.RUNNING) last += tick(run, sabotage = true)
        assertEquals(0, run.knots)
        assertTrue(last.any { it is RunEvent.Caught })
        assertEquals(RunPhase.OVER, run.phase)
        // Nothing moves after the end.
        val d = run.distMm
        run.tick(listOf(Command.Jump))
        assertEquals(d, run.distMm)
    }

    @Test
    fun immunityProtectsAndResetsRepairButKeepsChain() {
        val run = Run(RunConfig(6L, Playlist.FREE))
        repeat(300) { tick(run) }
        takeImpacts(run, 1)
        val knots = run.knots
        // Force a second impact inside the immunity window with a hand-placed ripple.
        val t = run.activeTick + 10
        val row = Row(77777, RowKind.RIPPLE, 0, t, DistanceTable.SHARED.at(t))
        val idx = run.course.rows.indexOfFirst { it.distMm > row.distMm }
        run.course.rows.add(idx, row)
        val ev = ArrayList<RunEvent>()
        repeat(20) { ev += run.tick(emptyList()) }
        assertTrue(ev.any { it is RunEvent.Protected && it.rowId == 77777 && !it.shellBroke })
        assertEquals(knots, run.knots)
    }

    @Test
    fun shellAbsorbsALethalHit() {
        val run = Run(RunConfig(7L, Playlist.FREE))
        repeat(300) { tick(run) }
        takeImpacts(run, 2)
        assertEquals(1, run.knots)
        repeat(80) { tick(run) } // let immunity lapse
        run.powers.held = PowerType.SHELL
        val act = run.tick(listOf(Command.Activate))
        assertTrue(act.contains(RunEvent.PowerActivated(PowerType.SHELL)))
        val e = takeImpacts(run, 1)
        assertEquals(RunEvent.Protected((e[0] as RunEvent.Protected).rowId, shellBroke = true), e[0])
        assertEquals(1, run.knots)
        assertFalse(run.powers.active(PowerType.SHELL))
    }

    @Test
    fun powersExpireAfterTheirDurationsAndRefresh() {
        val p = Powers()
        for (type in PowerType.entries) {
            assertTrue(p.collect(type))
            assertFalse(p.collect(PowerType.DUET)) // slot full: overflow
            assertEquals(type, p.activate())
            val out = ArrayList<PowerType>()
            var ticks = 0
            while (out.isEmpty()) { p.tick(out); ticks++ }
            assertEquals(Powers.duration(type), ticks)
            assertEquals(listOf(type), out)
        }
        // Same type refresh resets the timer; types overlap.
        p.collect(PowerType.DUET); p.activate()
        repeat(100) { p.tick(ArrayList()) }
        p.collect(PowerType.DUET); p.activate()
        assertEquals(360, p.remaining[PowerType.DUET.ordinal])
        p.collect(PowerType.DRAFT); p.activate()
        assertTrue(p.active(PowerType.DUET) && p.active(PowerType.DRAFT))
    }

    @Test
    fun overflowCapsulePaysThirty() {
        val run = Run(RunConfig(8L, Playlist.FREE))
        run.powers.held = PowerType.SHELL
        var overflow = false
        repeat(6000) { for (e in tick(run)) if (e is RunEvent.CapsuleCollected && !e.stored) overflow = true; if (overflow) return@repeat }
        assertTrue(overflow)
        assertTrue(run.breakdown.bonus >= 30)
    }

    @Test
    fun eightCleanRowsRestoreAKnotUpToThree() {
        val run = Run(RunConfig(9L, Playlist.FREE))
        repeat(300) { tick(run) }
        takeImpacts(run, 1)
        assertEquals(2, run.knots)
        var clean = 0; var restored = -1
        while (restored < 0) for (e in tick(run)) {
            if (e is RunEvent.CleanRow) clean++
            if (e is RunEvent.KnotRestored) restored = clean
        }
        // A mint fork can also restore; otherwise it takes exactly eight clean rows.
        assertTrue(restored <= 8)
        assertEquals(3, run.knots)
        repeat(6000) { tick(run, preferGold = false) }
        assertEquals(3, run.knots)
    }

    @Test
    fun forkOutcomes() {
        // Gold: 50 turn + 3 bonus spools.
        val gold = Run(RunConfig(10L, Playlist.FREE))
        var taken: RunEvent.ForkTaken? = null
        while (taken == null) {
            val before = gold.spools
            for (e in tick(gold)) if (e is RunEvent.ForkTaken) { taken = e; assertEquals(before + 3, gold.spools) }
        }
        assertTrue(taken!!.gold)
        assertTrue(gold.breakdown.turns >= 50)
        assertEquals(1, gold.cleanForks)
        assertEquals(Mark.BRANCH_LEFT.takeIf { taken!!.side < 0 } ?: Mark.BRANCH_RIGHT, gold.marks.last())

        // Mint: +1 knot.
        val mint = Run(RunConfig(10L, Playlist.FREE))
        repeat(300) { tick(mint) }
        takeImpacts(mint, 1)
        assertEquals(2, mint.knots)
        var mintTaken: RunEvent.ForkTaken? = null
        while (mintTaken == null) for (e in tick(mint, preferGold = false)) if (e is RunEvent.ForkTaken) mintTaken = e
        assertFalse(mintTaken!!.gold)
        assertEquals(3, mint.knots)

        // No choice: a hit, following the mint exit without reward.
        val none = Run(RunConfig(10L, Playlist.FREE))
        val ev = ArrayList<RunEvent>()
        while (ev.none { it is RunEvent.ForkMissed }) {
            Autopilot.decide(none, cmds); cmds.removeAll { it is Command.Turn }
            ev += none.tick(cmds)
        }
        assertTrue(ev.any { it is RunEvent.Hit })
        assertEquals(2, none.knots)
        assertEquals(0, none.cleanForks)
        assertEquals(0L, none.breakdown.turns)
    }

    @Test
    fun dailySeedRollsOverAtUtcMidnight() {
        val day = Daily.epochDay(1_766_275_199_999L) // 2025-12-20T23:59:59.999Z
        assertEquals(day + 1, Daily.epochDay(1_766_275_200_000L))
        assertEquals(day xor 0x4B495445L, Daily.seed(day))
        assertNotEquals(Daily.seed(day), Daily.seed(day + 1))
        assertEquals(MissionKind.SPOOLS, MissionKind.forDay(0))
        assertEquals(MissionKind.GRAZES, MissionKind.forDay(1))
        assertEquals(MissionKind.FORKS, MissionKind.forDay(5))
        assertEquals(-1L, Daily.epochDay(-1L))
    }

    @Test
    fun missionStampsOnceOnly() {
        val run = Run(RunConfig(13L, Playlist.DAILY, epochDay = 2)) // FORKS: 4 clean forks
        var stamps = 0
        repeat(60 * 150) { for (e in tick(run)) if (e is RunEvent.MissionComplete) stamps++ }
        assertTrue(run.cleanForks >= 6)
        assertEquals(1, stamps)
        assertTrue(run.missionDone)
    }

    @Test
    fun scoreTablesKeepTopFiveAndSevenDays() {
        var t = emptyList<ScoreEntry>()
        for (s in listOf(5L, 50L, 10L, 40L, 20L, 30L, 1L)) t = ScoreTable.insert(t, ScoreEntry(s, s, 0))
        assertEquals(listOf(50L, 40L, 30L, 20L, 10L), t.map { it.score })
        assertEquals(t, ScoreTable.decode(ScoreTable.encode(t)))
        assertTrue(ScoreTable.decode("garbage;1,2").isEmpty())
        val days = (1L..10L).associateWith { listOf(ScoreEntry(it, it, it)) }
        assertEquals((4L..10L).toSet(), ScoreTable.pruneDays(days).keys)
    }

    @Test
    fun pennantKeepsTheLastSixteenMarks() {
        val run = Run(RunConfig(14L, Playlist.FREE))
        repeat(60 * 200) { tick(run) }
        assertTrue(run.marks.size <= 16)
        assertTrue(run.marks.all { it == Mark.BRANCH_LEFT || it == Mark.BRANCH_RIGHT || it == Mark.GRAZE })
        assertTrue(run.result().marks.isNotEmpty())
    }
}
