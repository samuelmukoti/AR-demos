package com.ardemos.kitewake.input

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.view.Surface
import android.view.WindowManager
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import com.ardemos.kitewake.engine.Command
import kotlin.math.abs

/** Pure swipe classifier: one dominant-axis swipe per pointer (≥32 dp within 350 ms, 1.25×). */
class SwipeClassifier(private val minPx: Float) {
    fun classify(dx: Float, dy: Float, elapsedMs: Long): Command? {
        if (elapsedMs > MAX_MS) return null
        val ax = abs(dx); val ay = abs(dy)
        if (ax >= minPx && ax >= DOMINANCE * ay) return Command.Step(if (dx > 0) 1 else -1)
        if (ay >= minPx && ay >= DOMINANCE * ax) return if (dy < 0) Command.Jump else Command.Slide
        return null
    }

    companion object {
        const val MAX_MS = 350L
        const val DOMINANCE = 1.25f
        const val MIN_DP = 32f
    }
}

/**
 * Playfield touch: fires a swipe as soon as it qualifies (no waiting for lift-off), ignores
 * multi-touch and touches already consumed by UI. Short still taps report [onTap]. While
 * [orbitMode] is true horizontal drags go to [onOrbit] instead (inspection before countdown).
 */
fun Modifier.playfieldInput(
    minPx: Float,
    slopPx: Float,
    orbitMode: () -> Boolean,
    onSwipe: (Command) -> Unit,
    onTap: (Offset) -> Unit,
    onOrbit: (Float) -> Unit,
): Modifier = pointerInput(minPx) {
    val classifier = SwipeClassifier(minPx)
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = true)
        val start = down.position
        val t0 = down.uptimeMillis
        var fired = false
        var multi = false
        var moved = 0f
        while (true) {
            val ev = awaitPointerEvent()
            val pressed = ev.changes.filter { it.pressed }
            if (pressed.size > 1) multi = true
            if (pressed.isEmpty()) {
                if (!fired && !multi && moved < slopPx) onTap(start)
                break
            }
            val c = ev.changes.firstOrNull { it.id == down.id } ?: continue
            if (c.isConsumed) { fired = true }
            val d = c.position - start
            moved = maxOf(moved, d.getDistance())
            if (orbitMode()) { onOrbit((c.position - c.previousPosition).x); c.consume(); continue }
            if (!fired && !multi) {
                val cmd = classifier.classify(d.x, d.y, c.uptimeMillis - t0)
                if (cmd != null) { fired = true; onSwipe(cmd); c.consume() }
            }
        }
    }
}

/** Keyboard and gamepad mapping. Key repeats are ignored by the caller (repeatCount > 0). */
object KeyMap {
    sealed interface Action {
        data class Game(val command: Command) : Action
        data object Pause : Action
        data object Focus : Action
    }

    fun map(key: Key): Action? = when (key) {
        Key.DirectionLeft, Key.A -> Action.Game(Command.Step(-1))
        Key.DirectionRight, Key.D -> Action.Game(Command.Step(1))
        Key.DirectionUp, Key.W, Key.Spacebar, Key.ButtonA -> Action.Game(Command.Jump)
        Key.DirectionDown, Key.S, Key.ButtonB -> Action.Game(Command.Slide)
        Key.ButtonX, Key.E, Key.ShiftLeft, Key.ShiftRight -> Action.Game(Command.Activate)
        Key.ButtonY, Key.F -> Action.Focus
        Key.ButtonStart, Key.Escape, Key.P -> Action.Pause
        else -> null
    }

    /** Returns the action for a key-down without repeat, else null. */
    fun of(e: KeyEvent): Action? {
        if (e.type != KeyEventType.KeyDown) return null
        if (e.nativeKeyEvent.repeatCount > 0) return null
        return map(e.key)
    }
}

/**
 * Tilt steering for Preview: display-adjusted roll from the rotation vector, relative to a 0.5 s
 * neutral sample. ±12° held for 80 ms steps once; rearm within 5°; 250 ms cooldown.
 */
class TiltRecognizer {
    private var neutral = Float.NaN
    private var acc = 0f; private var count = 0; private var startMs = -1L
    private var overSince = -1L
    private var armed = true
    private var lastFire = -10_000L

    fun reset() { neutral = Float.NaN; acc = 0f; count = 0; startMs = -1L; overSince = -1L; armed = true }

    fun update(tMs: Long, rollDeg: Float): Command? {
        if (neutral.isNaN()) {
            if (startMs < 0) startMs = tMs
            acc += rollDeg; count++
            if (tMs - startMs >= 500 && count > 0) neutral = acc / count
            return null
        }
        val d = rollDeg - neutral
        if (abs(d) <= REARM) { armed = true; overSince = -1L; return null }
        if (!armed || abs(d) < TRIGGER) { overSince = -1L; return null }
        if (overSince < 0) overSince = tMs
        if (tMs - overSince >= HOLD_MS && tMs - lastFire >= COOLDOWN_MS) {
            armed = false; lastFire = tMs; overSince = -1L
            return Command.Step(if (d > 0) 1 else -1)
        }
        return null
    }

    companion object {
        const val TRIGGER = 12f
        const val REARM = 5f
        const val HOLD_MS = 80L
        const val COOLDOWN_MS = 250L
    }
}

/** Registers the rotation-vector sensor while [enabled]; emits tilt steps. */
@Composable
fun TiltSteering(enabled: Boolean, onStep: (Command) -> Unit) {
    val context = LocalContext.current
    val latest by rememberUpdatedState(onStep)
    DisposableEffect(enabled) {
        if (!enabled) return@DisposableEffect onDispose { }
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = sm?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR) ?: sm?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        if (sm == null || sensor == null) return@DisposableEffect onDispose { }
        val rec = TiltRecognizer()
        val rot = FloatArray(9); val remapped = FloatArray(9); val orient = FloatArray(3)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                SensorManager.getRotationMatrixFromVector(rot, e.values)
                val rotation = displayRotation(context)
                val (ax, ay) = when (rotation) {
                    Surface.ROTATION_90 -> SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X
                    Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Y
                    Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_Y to SensorManager.AXIS_X
                    else -> SensorManager.AXIS_X to SensorManager.AXIS_Y
                }
                SensorManager.remapCoordinateSystem(rot, ax, ay, remapped)
                SensorManager.getOrientation(remapped, orient)
                val roll = Math.toDegrees(orient[2].toDouble()).toFloat()
                rec.update(e.timestamp / 1_000_000L, roll)?.let(latest)
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
        onDispose { sm.unregisterListener(listener) }
    }
}

@Suppress("DEPRECATION")
private fun displayRotation(context: Context): Int = runCatching {
    if (Build.VERSION.SDK_INT >= 30) context.display?.rotation ?: Surface.ROTATION_0
    else (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.rotation
}.getOrDefault(Surface.ROTATION_0)
