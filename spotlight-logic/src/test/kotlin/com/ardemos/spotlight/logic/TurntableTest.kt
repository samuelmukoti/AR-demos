package com.ardemos.spotlight.logic

import org.junit.Test
import org.junit.Assert.*
import com.ardemos.core.logic.FakeTimeSource
import kotlin.math.abs

class TurntableTest {
    
    @Test
    fun `inertia decays to zero`() {
        val timeSource = FakeTimeSource(0L)
        val turntable = Turntable(timeSource, idleTimeoutMs = 3000L, autoRotateSpeed = 30f, friction = 0.9f)
        
        turntable.drag(10f)
        val initialVelocity = turntable.getAngularVelocity()
        assertTrue(initialVelocity > 0f)
        
        for (i in 0 until 100) {
            timeSource.advance(16L)
            turntable.update(0.016f)
        }
        
        val finalVelocity = turntable.getAngularVelocity()
        assertTrue("Velocity should decay to near zero", abs(finalVelocity) < 0.1f)
    }
    
    @Test
    fun `auto-rotate resumes after idle timeout`() {
        val timeSource = FakeTimeSource(0L)
        val turntable = Turntable(timeSource, idleTimeoutMs = 1000L, autoRotateSpeed = 30f, friction = 0.9f)
        
        turntable.drag(10f)
        val yawAfterDrag = turntable.getYaw()
        
        timeSource.advance(500L)
        turntable.update(0.016f)
        val yawBeforeTimeout = turntable.getYaw()
        
        timeSource.advance(1000L)
        for (i in 0 until 10) {
            turntable.update(0.016f)
        }
        
        val yawAfterTimeout = turntable.getYaw()
        
        assertTrue("Auto-rotate should resume after timeout", yawAfterTimeout != yawBeforeTimeout)
    }
    
    @Test
    fun `yaw stays normalized to valid range`() {
        val timeSource = FakeTimeSource(0L)
        val turntable = Turntable(timeSource)
        
        turntable.drag(45f)
        var yaw = turntable.getYaw()
        assertTrue("Yaw should be in [0, 360)", yaw >= 0f && yaw < 360f)
        
        turntable.drag(350f)
        yaw = turntable.getYaw()
        assertTrue("Yaw should be in [0, 360)", yaw >= 0f && yaw < 360f)
        
        turntable.drag(-100f)
        yaw = turntable.getYaw()
        assertTrue("Yaw should be in [0, 360)", yaw >= 0f && yaw < 360f)
    }
    
    @Test
    fun `drag updates yaw immediately`() {
        val timeSource = FakeTimeSource(0L)
        val turntable = Turntable(timeSource)
        
        val initialYaw = turntable.getYaw()
        turntable.drag(45f)
        val newYaw = turntable.getYaw()
        
        assertTrue("Yaw should change after drag", newYaw != initialYaw)
    }
    
    @Test
    fun `auto-rotate speed is consistent`() {
        val timeSource = FakeTimeSource(0L)
        val expectedSpeed = 30f
        val turntable = Turntable(timeSource, idleTimeoutMs = 0L, autoRotateSpeed = expectedSpeed, friction = 0.0f)
        
        turntable.drag(0.001f)
        
        timeSource.advance(1L)
        val initialYaw = turntable.getYaw()
        
        timeSource.advance(1000L)
        turntable.update(1f)
        val finalYaw = turntable.getYaw()
        
        val actualRotation = if (finalYaw > initialYaw) finalYaw - initialYaw else finalYaw + 360f - initialYaw
        val expectedRotation = expectedSpeed * 1f
        
        assertTrue("Auto-rotate speed should be consistent", abs(actualRotation - expectedRotation) < 1f)
    }
}