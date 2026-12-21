package com.ardemos.wobblestack.engine

import com.ardemos.wobblestack.engine.ai.Difficulty
import com.ardemos.wobblestack.engine.ai.TowerAi
import com.ardemos.wobblestack.engine.rules.GameResult
import com.ardemos.wobblestack.engine.rules.RulesConfig
import com.ardemos.wobblestack.engine.rules.TowerGame
import com.ardemos.wobblestack.engine.stability.MoveResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PassAndPlayTest {
    private val cfg = RulesConfig.DEFAULT

    /**
     * Pass-and-play seat rotation: 2, 3 and 4 seats rotate correctly and the game names
     * the right loser when the tower falls.
     */
    @Test
    fun seatRotationTwoPlayers() {
        val g = TowerGame.newGame(2L, cfg, listOf("a", "b"))
        var game = g
        for (i in 0 until 10) {
            assertEquals("turn $i", i % 2, game.currentSeat)
            val pull = safePull(game)
            game = game.pull(pull, 0.5)
            game = game.place(game.legalSlots().first(), 0.5)
        }
        assertEquals(0, game.currentSeat)
    }

    @Test
    fun seatRotationThreePlayers() {
        val g = TowerGame.newGame(2L, cfg, listOf("a", "b", "c"))
        var game = g
        for (i in 0 until 9) {
            assertEquals("turn $i", i % 3, game.currentSeat)
            val pull = safePull(game)
            game = game.pull(pull, 0.5)
            game = game.place(game.legalSlots().first(), 0.5)
        }
        assertEquals(0, game.currentSeat)
    }

    @Test
    fun seatRotationFourPlayers() {
        val g = TowerGame.newGame(2L, cfg, listOf("a", "b", "c", "d"))
        var game = g
        for (i in 0 until 8) {
            assertEquals("turn $i", i % 4, game.currentSeat)
            val pull = safePull(game)
            game = game.pull(pull, 0.5)
            game = game.place(game.legalSlots().first(), 0.5)
        }
        assertEquals(0, game.currentSeat)
    }

    /** The lowest-risk legal pull, so rotation tests do not topple the tower on move one. */
    private fun safePull(game: com.ardemos.wobblestack.engine.rules.TowerGame): com.ardemos.wobblestack.engine.rules.BlockId {
        val pulls = game.legalPulls()
        require(pulls.isNotEmpty())
        return pulls.minByOrNull { game.riskOfPull(it, 0.5).probability }!!
    }

    @Test
    fun topplerLosesAndOthersWin() {
        // Play with EASY ai until collapse; the loser must be one of the seats and the
        // winners everyone else.
        for (seats in listOf(2, 3, 4)) {
            var found = false
            for (seed in 0 until 40) {
                val players = (0 until seats).map { "p$it" }
                val g = TowerGame.newGame(seed.toLong(), cfg, players)
                var game = g
                var guard = 0
                while (guard++ < 200) {
                    val r = game.result()
                    if (r != null) break
                    val turn = TowerAi.turn(game.state, Difficulty.EASY, seed.toLong() + game.moveIndex)
                    val pulled = game.pullResult(turn.pullBlockId, turn.steadiness)
                    if (pulled is MoveResult.Collapsed) {
                        assertEquals(pulled.loserSeat, game.currentSeat)
                        val winners = game.winners(GameResult.Collapsed(pulled.loserSeat, 0, 0))
                        assertEquals(seats - 1, winners.size)
                        assertTrue(pulled.loserSeat !in winners)
                        found = true
                        break
                    }
                    game = game.pull(turn.pullBlockId, turn.steadiness)
                    val placed = game.placeResult(game.legalSlots().first(), turn.steadiness)
                    if (placed is MoveResult.Collapsed) {
                        assertEquals(placed.loserSeat, game.currentSeat)
                        found = true
                        break
                    }
                    game = game.place(game.legalSlots().first(), turn.steadiness)
                }
                if (found) break
            }
            assertTrue("no collapse found for $seats seats", found)
        }
    }

    @Test
    fun resignNamesTheResigningSeat() {
        val g = TowerGame.newGame(2L, cfg, listOf("a", "b", "c"))
        val r = g.resign(1)
        assertTrue(r is GameResult.Resigned)
        assertEquals(1, (r as GameResult.Resigned).loserSeat)
        val winners = g.winners(r)
        assertEquals(listOf(0, 2), winners)
    }
}