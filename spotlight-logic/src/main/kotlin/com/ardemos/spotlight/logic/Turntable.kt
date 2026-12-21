package com.ardemos.spotlight.logic

import com.ardemos.core.logic.TimeSource
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sign

data class TurntableState(
    val yaw: Float = 0f,
    val angularVelocity: Float = 0f,
    val lastInteractionTime: Long = 0L
)

class Turntable(
    private val timeSource: TimeSource,
    private val idleTimeoutMs: Long = 3000L,
    private val autoRotateSpeed: Float = 30f,
    private val friction: Float = 0.95f
) {
    private var state = TurntableState()
    private var lastDragTime: Long = 0L
    private var targetYaw: Float? = null
    
    fun update(dt: Float) {
        val currentTime = timeSource.now()
        val timeSinceInteraction = currentTime - state.lastInteractionTime
        
        // M14: Animate toward target yaw if set
        if (targetYaw != null) {
            val delta = targetYaw!! - state.yaw
            val shortestDelta = normalizeYawDelta(delta)
            if (abs(shortestDelta) < 0.5f) {
                // Close enough, snap to target
                state = state.copy(yaw = targetYaw!!, angularVelocity = 0f)
                targetYaw = null
            } else {
                // Ease toward target
                val step = shortestDelta * 0.15f
                state = state.copy(
                    yaw = normalizeYaw(state.yaw + step),
                    angularVelocity = 0f,
                    lastInteractionTime = currentTime
                )
            }
            return
        }
        
        if (timeSinceInteraction > idleTimeoutMs && abs(state.angularVelocity) < 0.1f) {
            // Auto-rotate when idle
            state = state.copy(
                yaw = normalizeYaw(state.yaw + autoRotateSpeed * dt),
                angularVelocity = 0f
            )
        } else if (abs(state.angularVelocity) > 0.01f) {
            // M17: Apply friction properly based on frame time (60fps reference)
            val frictionFactor = friction.pow(dt * 60f)
            state = state.copy(
                yaw = normalizeYaw(state.yaw + state.angularVelocity * dt),
                angularVelocity = state.angularVelocity * frictionFactor
            )
        }
    }
    
    fun drag(deltaYaw: Float) {
        val currentTime = timeSource.now()
        val timeSinceLastDrag = if (lastDragTime > 0L) currentTime - lastDragTime else 16L
        
        // M17: Calculate velocity as degrees per second, not just degrees
        val velocity = if (timeSinceLastDrag > 0) {
            (deltaYaw / timeSinceLastDrag) * 1000f
        } else deltaYaw
        
        state = state.copy(
            yaw = normalizeYaw(state.yaw + deltaYaw),
            angularVelocity = velocity.coerceIn(-720f, 720f),  // Clamp to reasonable range
            lastInteractionTime = currentTime
        )
        lastDragTime = currentTime
        targetYaw = null  // Cancel any pending turnTo animation
    }
    
    // M14: Turn to a specific yaw angle
    fun turnTo(yaw: Float) {
        targetYaw = normalizeYaw(yaw)
        state = state.copy(lastInteractionTime = timeSource.now())
    }
    
    fun getYaw(): Float = state.yaw
    
    fun getAngularVelocity(): Float = state.angularVelocity
    
    fun getLastInteractionTime(): Long = state.lastInteractionTime
    
    private fun normalizeYaw(yaw: Float): Float {
        var normalized = yaw % 360f
        if (normalized < 0f) normalized += 360f
        return normalized
    }
    
    private fun normalizeYawDelta(delta: Float): Float {
        var normalized = delta % 360f
        if (normalized > 180f) normalized -= 360f
        if (normalized < -180f) normalized += 360f
        return normalized
    }
}