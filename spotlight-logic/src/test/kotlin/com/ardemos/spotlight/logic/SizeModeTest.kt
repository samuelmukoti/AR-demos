package com.ardemos.spotlight.logic

import org.junit.Test
import org.junit.Assert.*
import com.ardemos.core.logic.*
import kotlin.math.abs

class SizeModeTest {
    
    @Test
    fun `true size scale is 1x`() {
        assertEquals(1.0f, getSizeScale(SizeMode.TRUE_SIZE), 0.0001f)
    }
    
    @Test
    fun `inspect scale is 3x`() {
        assertEquals(3.0f, getSizeScale(SizeMode.INSPECT), 0.0001f)
    }
    
    @Test
    fun `size toggle keeps base on surface at true size`() {
        val product = ProductCatalog.headphones()
        val basePose = Pose3(Vec3(0f, 0f, 0f))
        
        val adjustedPose = adjustPoseForSizeMode(product, SizeMode.TRUE_SIZE, basePose)
        
        val bounds = product.model.bounds()
        val expectedHeight = bounds.min.y * 1.0f
        
        assertTrue(
            "Base not on surface at true size",
            abs(adjustedPose.translation.y - (-expectedHeight)) < 0.001f
        )
    }
    
    @Test
    fun `size toggle keeps base on surface at inspect size`() {
        val product = ProductCatalog.headphones()
        val basePose = Pose3(Vec3(0f, 0f, 0f))
        
        val adjustedPose = adjustPoseForSizeMode(product, SizeMode.INSPECT, basePose)
        
        val bounds = product.model.bounds()
        val expectedHeight = bounds.min.y * 3.0f
        
        assertTrue(
            "Base not on surface at inspect size",
            abs(adjustedPose.translation.y - (-expectedHeight)) < 0.001f
        )
    }
    
    @Test
    fun `rotor spin angle is function of time`() {
        val angle0 = rotorSpinAngle(0f)
        val angle05 = rotorSpinAngle(0.5f)
        val angle1 = rotorSpinAngle(1f)
        
        assertEquals(0f, angle0, 0.001f)
        assertNotEquals(angle05, angle0, 0.001f)
        assertNotEquals(angle1, angle05, 0.001f)
    }
    
    @Test
    fun `rotor spin angle wraps at 360 degrees`() {
        val angle0 = rotorSpinAngle(0f)
        val angle360 = rotorSpinAngle(1f, 1f)
        
        assertEquals(angle0, angle360, 0.001f)
    }
    
    @Test
    fun `rotor spin angle with speed multiplier`() {
        val angle1x = rotorSpinAngle(0.25f, 1f)
        val angle2x = rotorSpinAngle(0.25f, 2f)
        
        assertTrue("Higher speed should produce larger angle", angle2x > angle1x)
    }
    
    @Test
    fun `adjust pose preserves x and z translation`() {
        val product = ProductCatalog.smartwatch()
        val basePose = Pose3(Vec3(1f, 0f, 2f))
        
        val adjustedPose = adjustPoseForSizeMode(product, SizeMode.TRUE_SIZE, basePose)
        
        assertEquals(1f, adjustedPose.translation.x, 0.0001f)
        assertEquals(2f, adjustedPose.translation.z, 0.0001f)
    }
}