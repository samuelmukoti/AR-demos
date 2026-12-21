package com.ardemos.spotlight.logic

import com.ardemos.core.logic.TimeSource
import kotlin.math.abs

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
    
    fun update(dt: Float) {
        val currentTime = timeSource.now()
        val timeSinceInteraction = currentTime - state.lastInteractionTime
        
        if (timeSinceInteraction > idleTimeoutMs && abs(state.angularVelocity) < 0.1f) {
            state = state.copy(
                yaw = normalizeYaw(state.yaw + autoRotateSpeed * dt),
                angularVelocity = 0f
            )
        } else if (abs(state.angularVelocity) > 0.01f) {
            state = state.copy(
                yaw = normalizeYaw(state.yaw + state.angularVelocity * dt),
                angularVelocity = state.angularVelocity * friction
            )
        }
    }
    
    fun drag(deltaYaw: Float) {
        val currentTime = timeSource.now()
        state = state.copy(
            yaw = normalizeYaw(state.yaw + deltaYaw),
            angularVelocity = deltaYaw,
            lastInteractionTime = currentTime
        )
    }
    
    fun getYaw(): Float = state.yaw
    
    fun getAngularVelocity(): Float = state.angularVelocity
    
    fun getLastInteractionTime(): Long = state.lastInteractionTime
    
    private fun normalizeYaw(yaw: Float): Float {
        var normalized = yaw % 360f
        if (normalized < 0f) normalized += 360f
        return normalized
    }
}