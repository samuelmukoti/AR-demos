package com.ardemos.wobblestack

import com.ardemos.wobblestack.engine.ai.Difficulty
import com.ardemos.wobblestack.engine.ai.TowerAi
import com.ardemos.wobblestack.engine.stability.TowerState
import com.ardemos.wobblestack.game.Anim
import com.ardemos.wobblestack.game.GHOST_KEY
import com.ardemos.wobblestack.game.MatchController
import com.ardemos.wobblestack.game.MatchMode
import com.ardemos.wobblestack.game.TOWER_KEY
import com.ardemos.wobblestack.game.TowerRender
import com.ardemos.wobblestack.game.blockPartId
import com.ardemos.wobblestack.game.parseBlockPart
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MatchControllerTest {
    private fun TestScope.controller() = MatchController(
        scope = this,
        now = { testScheduler.currentTime },
        pause = { delay(it) },
    )

    /** The human plays like a Medium AI: pick, hold, place, until the game ends. */
    private suspend fun TestScope.playHuman(c: MatchController, humanSeat: (Int) -> Boolean, maxTurns: Int = 200) {
        var turns = 0
        while (turns++ < maxTurns) {
            advanceUntilIdle()
            val u = c.ui.value!!
            if (u.result != null) return
            if (u.handoverTo != null) { c.dismissHandover(); continue }
            if (!u.myTurn || !humanSeat(u.game.currentSeat)) continue
            val t = TowerAi.turn(u.game, Difficulty.MEDIUM, turns.toLong())
            c.select(t.pullBlockId)
            assertEquals(t.pullBlockId, c.ui.value!!.selected)
            assertNotNull(c.ui.value!!.selectedRisk)
            c.pullSelected(0.9)
            advanceUntilIdle()
            val after = c.ui.value!!
            if (after.result != null) return
            assertEquals(TowerState.Phase.PLACE, after.game.phase)
            c.place(after.game.legalSlots().first())
        }
    }

    @Test
    fun soloGameAgainstEachAiFinishesWithAResult() = runTest {
        for (d in Difficulty.entries) {
            val c = controller()
            c.start(MatchMode.Solo(d, "Sam"), seed = 42L + d.ordinal)
            playHuman(c, humanSeat = { it == 0 })
            advanceUntilIdle()
            val r = c.ui.value!!.result
            assertNotNull("$d game should end", r)
            assertTrue(r!!.youWon == (r.loserSeat != 0))
            assertNull(c.ui.value!!.anim.takeIf { it !is Anim.Topple })
        }
    }

    @Test
    fun aiTakesItsTurnAfterThinking() = runTest {
        val c = controller()
        c.start(MatchMode.Solo(Difficulty.EASY), seed = 7L)
        val first = c.ui.value!!.game.legalPulls().first { it.slot == 1 }
        c.select(first); c.pullSelected(1.0); advanceUntilIdle()
        c.place(c.ui.value!!.game.legalSlots().first())
        advanceUntilIdle()
        val u = c.ui.value!!
        // Either the AI completed its turn (back to us) or someone toppled.
        assertTrue(u.result != null || (u.game.currentSeat == 0 && u.game.turnNumber == 2))
        assertTrue(!u.aiThinking)
    }

    @Test
    fun passAndPlayRotatesSeatsAndShowsHandover() = runTest {
        val c = controller()
        c.start(MatchMode.PassAndPlay(listOf("Ana", "Ben", "Cleo")), seed = 5L)
        assertEquals("Ana", c.ui.value!!.handoverTo)
        c.dismissHandover()
        val seats = mutableListOf<Int>()
        repeat(3) {
            val u = c.ui.value!!
            if (u.result != null) return@repeat
            seats += u.game.currentSeat
            val pull = u.game.legalPulls().first { it.slot == 1 && it.level >= seats.size }
            c.select(pull); c.pullSelected(1.0); advanceUntilIdle()
            if (c.ui.value!!.result != null) return@repeat
            c.place(c.ui.value!!.game.legalSlots().first()); advanceUntilIdle()
            if (c.ui.value!!.result != null) return@repeat
            assertEquals(listOf("Ana", "Ben", "Cleo")[c.ui.value!!.game.currentSeat], c.ui.value!!.handoverTo)
            c.dismissHandover()
        }
        assertEquals(listOf(0, 1, 2).take(seats.size), seats)
    }

    @Test
    fun cannotPullTopLevelOrActDuringAnimation() = runTest {
        val c = controller()
        c.start(MatchMode.PassAndPlay(listOf("A", "B")), seed = 1L)
        c.dismissHandover()
        c.select(com.ardemos.wobblestack.engine.rules.BlockId(17, 1))
        assertNull(c.ui.value!!.selected)
        assertNotNull(c.ui.value!!.message)
        val ok = c.ui.value!!.game.legalPulls().first()
        c.select(ok); c.pullSelected(0.5)
        testScheduler.runCurrent()
        assertTrue(c.ui.value!!.anim is Anim.PullOut)
        assertTrue(!c.ui.value!!.myTurn)
        advanceUntilIdle()
    }

    @Test
    fun resignEndsTheMatch() = runTest {
        val c = controller()
        c.start(MatchMode.Solo(Difficulty.MEDIUM), seed = 3L)
        c.resign()
        val r = c.ui.value!!.result!!
        assertEquals(0, r.loserSeat)
        assertEquals(false, r.youWon)
    }

    @Test
    fun rendererShowsGhostsOnlyWhilePlacingAndUsesPartIds() = runTest {
        val c = controller()
        c.start(MatchMode.PassAndPlay(listOf("A", "B")), seed = 9L)
        c.dismissHandover()
        val u0 = c.ui.value!!
        val m0 = TowerRender.models(u0, 0, 2f, showGhosts = true)
        assertEquals(listOf(TOWER_KEY), m0.map { it.key })
        assertEquals(54 + 2, m0.single().model.parts.size) // 54 blocks + base + ring
        val id = u0.game.legalPulls().first()
        assertEquals(id, parseBlockPart(blockPartId(id)))
        c.select(id); c.pullSelected(1.0); advanceUntilIdle()
        val m1 = TowerRender.models(c.ui.value!!, 0, 2f, showGhosts = true)
        assertTrue(m1.any { it.key == GHOST_KEY })
    }
}
