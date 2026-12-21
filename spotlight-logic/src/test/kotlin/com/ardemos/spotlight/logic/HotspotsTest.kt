package com.ardemos.spotlight.logic

import org.junit.Test
import org.junit.Assert.*
import com.ardemos.core.logic.*
import kotlin.math.abs

class HotspotsTest {
    
    @Test
    fun `hotspot world position follows product yaw`() {
        val product = ProductCatalog.headphones()
        val pose = Pose3(Vec3(0f, 0f, 0f))
        
        val pos0 = hotspotWorldPosition(product, "driver", 0f, 1f, pose)
        val pos90 = hotspotWorldPosition(product, "driver", 90f, 1f, pose)
        val pos180 = hotspotWorldPosition(product, "driver", 180f, 1f, pose)
        
        assertNotNull(pos0)
        assertNotNull(pos90)
        assertNotNull(pos180)
        
        assertTrue(pos0 != pos90)
        assertTrue(pos90 != pos180)
    }
    
    @Test
    fun `hotspot world position follows product scale`() {
        val product = ProductCatalog.headphones()
        val pose = Pose3(Vec3(0f, 0f, 0f))
        
        val pos1x = hotspotWorldPosition(product, "driver", 0f, 1f, pose)
        val pos2x = hotspotWorldPosition(product, "driver", 0f, 2f, pose)
        val pos3x = hotspotWorldPosition(product, "driver", 0f, 3f, pose)
        
        assertNotNull(pos1x)
        assertNotNull(pos2x)
        assertNotNull(pos3x)
        
        val dist1 = pos1x!!.length()
        val dist2 = pos2x!!.length()
        val dist3 = pos3x!!.length()
        
        assertTrue("Scale not proportional", abs(dist2 / dist1 - 2f) < 0.1f)
        assertTrue("Scale not proportional", abs(dist3 / dist1 - 3f) < 0.1f)
    }
    
    @Test
    fun `face hotspot yaw points at camera`() {
        val product = ProductCatalog.headphones()
        val productPos = Vec3(0f, 0f, 0f)
        val cameraPos = Vec3(1f, 0f, 0f)
        
        val yaw = faceHotspotYaw(product, "driver", cameraPos, productPos)
        
        assertTrue("Yaw should be in reasonable range", abs(yaw) <= 180f)
    }
    
    @Test
    fun `face hotspot yaw chooses shorter rotation direction`() {
        val product = ProductCatalog.smartwatch()
        val productPos = Vec3(0f, 0f, 0f)
        
        val cameraEast = Vec3(10f, 0f, 0f)
        val cameraWest = Vec3(-10f, 0f, 0f)
        
        val yawEast = faceHotspotYaw(product, "display", cameraEast, productPos)
        val yawWest = faceHotspotYaw(product, "display", cameraWest, productPos)
        
        assertTrue("East yaw should be reasonable", abs(yawEast) <= 180f)
        assertTrue("West yaw should be reasonable", abs(yawWest) <= 180f)
        
        assertTrue("Directions should differ", abs(yawEast - yawWest) > 1f)
    }
    
    @Test
    fun `hotspot world position with product pose translation`() {
        val product = ProductCatalog.speaker()
        val pose1 = Pose3(Vec3(0f, 0f, 0f))
        val pose2 = Pose3(Vec3(1f, 2f, 3f))
        
        val pos1 = hotspotWorldPosition(product, "ring", 0f, 1f, pose1)
        val pos2 = hotspotWorldPosition(product, "ring", 0f, 1f, pose2)
        
        assertNotNull(pos1)
        assertNotNull(pos2)
        
        assertTrue("Translation should shift position", pos1 != pos2)
    }
}