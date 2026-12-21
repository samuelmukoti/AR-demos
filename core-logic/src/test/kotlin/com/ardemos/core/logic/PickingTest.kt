package com.ardemos.core.logic

import org.junit.Assert.*
import org.junit.Test

class PickingTest {
    @Test
    fun rayHitsBoxFromFront() {
        val part = PartSpec("box1", Primitive.BOX, Vec3(2f, 2f, 2f), Pose3(), PartColor(0xFFFFFFFF.toInt()))
        val worldPose = Pose3(Vec3(0f, 0f, 0f), Quat())
        val ray = Ray(Vec3(0f, 0f, 5f), Vec3(0f, 0f, -1f))
        val hit = pickParts(listOf(part to worldPose), ray)
        assertEquals("box1", hit)
    }
    
    @Test
    fun rayMissesBox() {
        val part = PartSpec("box1", Primitive.BOX, Vec3(2f, 2f, 2f), Pose3(), PartColor(0xFFFFFFFF.toInt()))
        val worldPose = Pose3(Vec3(0f, 0f, 0f), Quat())
        val ray = Ray(Vec3(10f, 0f, 5f), Vec3(0f, 0f, -1f))
        val hit = pickParts(listOf(part to worldPose), ray)
        assertNull(hit)
    }
    
    @Test
    fun closestHitWins() {
        val near = PartSpec("near", Primitive.BOX, Vec3(1f, 1f, 1f), Pose3(), PartColor(0xFFFFFFFF.toInt()))
        val far = PartSpec("far", Primitive.BOX, Vec3(2f, 2f, 2f), Pose3(), PartColor(0xFFFFFFFF.toInt()))
        val nearPose = Pose3(Vec3(0f, 0f, 2f), Quat())
        val farPose = Pose3(Vec3(0f, 0f, 0f), Quat())
        val ray = Ray(Vec3(0f, 0f, 5f), Vec3(0f, 0f, -1f))
        val hit = pickParts(listOf(near to nearPose, far to farPose), ray)
        assertEquals("near", hit)
    }
}