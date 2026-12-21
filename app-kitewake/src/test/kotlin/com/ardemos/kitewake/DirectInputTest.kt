package com.ardemos.kitewake

import com.ardemos.kitewake.engine.Command
import com.ardemos.kitewake.input.SwipeClassifier
import com.ardemos.kitewake.input.TiltRecognizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DirectInputTest {
    private val swipe = SwipeClassifier(minPx = 80f)

    @Test
    fun swipesNeedDistanceDominanceAndSpeed() {
        assertEquals(Command.Step(-1), swipe.classify(-90f, 10f, 120))
        assertEquals(Command.Step(1), swipe.classify(90f, -60f, 120))
        assertEquals(Command.Jump, swipe.classify(5f, -100f, 200))
        assertEquals(Command.Slide, swipe.classify(-20f, 100f, 200))
        assertNull(swipe.classify(70f, 0f, 100)) // too short
        assertNull(swipe.classify(90f, 80f, 100)) // diagonal: no 1.25× dominance
        assertNull(swipe.classify(200f, 0f, 400)) // too slow
    }

    @Test
    fun tiltStepsOnceUntilRearmed() {
        val t = TiltRecognizer()
        var ms = 0L
        fun feed(roll: Float, n: Int): List<Command> = (0 until n).mapNotNull { ms += 10; t.update(ms, roll) }
        assertEquals(emptyList<Command>(), feed(2f, 60)) // neutral ≈ 2°
        assertEquals(listOf<Command>(Command.Step(1)), feed(16f, 30))
        assertEquals(emptyList<Command>(), feed(16f, 50)) // held: no repeat
        assertEquals(emptyList<Command>(), feed(4f, 5)) // back within 5°: rearmed
        assertEquals(listOf<Command>(Command.Step(-1)), feed(-12f, 30))
        // A brief 50 ms spike does not count.
        feed(2f, 5)
        assertEquals(emptyList<Command>(), feed(20f, 5))
    }
}
