package com.ardemos.spotlight.logic

import org.junit.Test
import org.junit.Assert.*
import com.ardemos.core.logic.*
import com.ardemos.core.logic.Vec3s
import kotlin.math.abs

class ExplodeTest {
    
    @Test
    fun `explode at t=0 is at rest transform`() {
        val product = ProductCatalog.headphones()
        val poses = explode(product, 0f)
        
        for (part in product.model.parts) {
            val pose = poses[part.id]
            assertNotNull(pose)
            pose!!
            
            val restPose = part.localPose
            assertTrue(
                "Part ${part.id} not at rest at t=0",
                abs(pose.translation.x - restPose.translation.x) < 0.0001f &&
                abs(pose.translation.y - restPose.translation.y) < 0.0001f &&
                abs(pose.translation.z - restPose.translation.z) < 0.0001f
            )
        }
    }
    
    @Test
    fun `explode at t=1 is rest plus full vector`() {
        val product = ProductCatalog.headphones()
        val poses = explode(product, 1f)
        
        for (part in product.model.parts) {
            val pose = poses[part.id]
            assertNotNull(pose)
            pose!!
            
            val restPose = part.localPose
            val explodeVector = product.explodeVectors[part.id] ?: Vec3s.ZERO
            
            val expectedTranslation = restPose.translation + explodeVector
            
            assertTrue(
                "Part ${part.id} not at full explode at t=1",
                abs(pose.translation.x - expectedTranslation.x) < 0.0001f &&
                abs(pose.translation.y - expectedTranslation.y) < 0.0001f &&
                abs(pose.translation.z - expectedTranslation.z) < 0.0001f
            )
        }
    }
    
    @Test
    fun `explode is monotonic in t`() {
        for (product in ProductCatalog.allProducts()) {
            assertTrue(
                "Explode not monotonic for ${product.id}",
                explodeMonotonic(product)
            )
        }
    }
    
    @Test
    fun `no part bounding boxes overlap at t=1`() {
        for (product in ProductCatalog.allProducts()) {
            assertTrue(
                "Part bounding boxes overlap at t=1 for ${product.id}",
                explodeNoOverlap(product)
            )
        }
    }
    
    @Test
    fun `explode clamps t to valid range`() {
        val product = ProductCatalog.headphones()
        
        val posesLow = explode(product, -0.5f)
        val posesHigh = explode(product, 1.5f)
        val posesClampedLow = explode(product, 0f)
        val posesClampedHigh = explode(product, 1f)
        
        for (part in product.model.parts) {
            val poseLow = posesLow[part.id]!!
            val poseClampedLow = posesClampedLow[part.id]!!
            assertEquals(poseClampedLow.translation.x, poseLow.translation.x, 0.0001f)
            assertEquals(poseClampedLow.translation.y, poseLow.translation.y, 0.0001f)
            assertEquals(poseClampedLow.translation.z, poseLow.translation.z, 0.0001f)
            
            val poseHigh = posesHigh[part.id]!!
            val poseClampedHigh = posesClampedHigh[part.id]!!
            assertEquals(poseClampedHigh.translation.x, poseHigh.translation.x, 0.0001f)
            assertEquals(poseClampedHigh.translation.y, poseHigh.translation.y, 0.0001f)
            assertEquals(poseClampedHigh.translation.z, poseHigh.translation.z, 0.0001f)
        }
    }
    
    @Test
    fun `explode at intermediate t is linear interpolation`() {
        val product = ProductCatalog.headphones()
        val t = 0.5f
        
        val poses = explode(product, t)
        
        for (part in product.model.parts) {
            val pose = poses[part.id]!!
            val restPose = part.localPose
            val explodeVector = product.explodeVectors[part.id] ?: Vec3s.ZERO
            
            val expectedTranslation = restPose.translation + explodeVector * t
            
            assertTrue(
                "Part ${part.id} not linearly interpolated at t=0.5",
                abs(pose.translation.x - expectedTranslation.x) < 0.0001f &&
                abs(pose.translation.y - expectedTranslation.y) < 0.0001f &&
                abs(pose.translation.z - expectedTranslation.z) < 0.0001f
            )
        }
    }
}