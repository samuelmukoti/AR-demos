package com.example.jenga.game

import org.junit.Assert.*
import org.junit.Test

class JengaGameTest {

    @Test
    fun `initial tower has 54 blocks in 18 levels`() {
        val game = JengaGame()
        val state = game.currentState()
        assertEquals(54, state.blocks.size)
        assertEquals(18, state.blocks.maxOf { it.level })
        assertEquals(Player.HUMAN, state.currentPlayer)
    }

    @Test
    fun `orientation alternates by level`() {
        val game = JengaGame()
        val state = game.currentState()
        val level0 = state.blocks.first { it.level == 0 }
        val level1 = state.blocks.first { it.level == 1 }
        assertEquals(Orientation.X, level0.orientation)
        assertEquals(Orientation.Z, level1.orientation)
    }

    @Test
    fun `pulling a legal block switches player`() {
        val game = JengaGame()
        val state = game.pullBlock(0) // level 0, legal
        assertEquals(Player.AI, state.currentPlayer)
        assertTrue(state.blocks.first { it.id == 0 }.isRemoved)
    }

    @Test
    fun `cannot pull from the top level`() {
        val game = JengaGame()
        val state = game.currentState()
        val topBlock = state.blocks.first { it.level == 18 - 1 && it.slot == 0 }
        try {
            game.pullBlock(topBlock.id)
            fail("Expected IllegalStateException")
        } catch (e: IllegalStateException) {
            // expected
        }
    }

    @Test
    fun `placing a pulled block on top adds a new level`() {
        val game = JengaGame()
        game.pullBlock(0)
        val state = game.placeOnTop(0, 1)
        val placed = state.blocks.first { it.id == 0 }
        assertEquals(18, placed.level)
        assertTrue(placed.isPlacedOnTop)
        assertEquals(Player.AI, state.currentPlayer)
    }

    @Test
    fun `stability decreases as blocks are removed`() {
        val game = JengaGame()
        val initial = game.stabilityIndex()
        for (id in 0 until 12) {
            game.pullBlock(id)
        }
        assertTrue(game.stabilityIndex() < initial)
    }

    @Test
    fun `illegal move on unknown block throws`() {
        val game = JengaGame()
        try {
            game.pullBlock(9999)
            fail("Expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            // expected
        }
    }
}