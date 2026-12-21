package com.ardemos.spotlight.logic

import com.ardemos.core.logic.*
import com.ardemos.core.logic.Vec3s
import kotlin.math.abs

fun explode(product: Product, t: Float): Map<String, Pose3> {
    val clamped = t.coerceIn(0f, 1f)
    val poses = mutableMapOf<String, Pose3>()
    
    for (part in product.model.parts) {
        val restPose = part.localPose
        val explodeVector = product.explodeVectors[part.id] ?: Vec3s.ZERO
        
        val offset = explodeVector * clamped
        val explodedPose = Pose3(
            translation = restPose.translation + offset,
            rotation = restPose.rotation
        )
        
        poses[part.id] = explodedPose
    }
    
    return poses
}

fun explodeNoOverlap(product: Product): Boolean {
    val poses = explode(product, 1f)
    val boundsList = mutableListOf<Aabb>()
    
    for (part in product.model.parts) {
        val pose = poses[part.id] ?: continue
        val localAabb = part.localBounds()
        val worldAabb = transformAabb(localAabb, pose)
        boundsList.add(worldAabb)
    }
    
    for (i in boundsList.indices) {
        for (j in i + 1 until boundsList.size) {
            if (aabbOverlap(boundsList[i], boundsList[j])) {
                return false
            }
        }
    }
    
    return true
}

fun explodeMonotonic(product: Product): Boolean {
    val steps = 10
    for (part in product.model.parts) {
        val explodeVector = product.explodeVectors[part.id] ?: continue
        var lastDistance = 0f
        
        for (step in 0..steps) {
            val t = step.toFloat() / steps
            val poses = explode(product, t)
            val pose = poses[part.id] ?: continue
            val offset = pose.translation - part.localPose.translation
            val distance = offset.length()
            
            if (distance < lastDistance - 0.0001f) {
                return false
            }
            lastDistance = distance
        }
    }
    
    return true
}

private fun transformAabb(aabb: Aabb, pose: Pose3): Aabb {
    val minCorner = Vec3(aabb.min.x, aabb.min.y, aabb.min.z)
    val maxCorner = Vec3(aabb.max.x, aabb.max.y, aabb.max.z)
    
    val corners = listOf(
        Vec3(minCorner.x, minCorner.y, minCorner.z),
        Vec3(maxCorner.x, minCorner.y, minCorner.z),
        Vec3(minCorner.x, maxCorner.y, minCorner.z),
        Vec3(minCorner.x, minCorner.y, maxCorner.z),
        Vec3(maxCorner.x, maxCorner.y, minCorner.z),
        Vec3(maxCorner.x, minCorner.y, maxCorner.z),
        Vec3(minCorner.x, maxCorner.y, maxCorner.z),
        Vec3(maxCorner.x, maxCorner.y, maxCorner.z)
    )
    
    val transformedCorners = corners.map { pose.transformPoint(it) }
    
    var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE; var minZ = Float.MAX_VALUE
    var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE; var maxZ = -Float.MAX_VALUE
    
    for (corner in transformedCorners) {
        minX = minOf(minX, corner.x)
        minY = minOf(minY, corner.y)
        minZ = minOf(minZ, corner.z)
        maxX = maxOf(maxX, corner.x)
        maxY = maxOf(maxY, corner.y)
        maxZ = maxOf(maxZ, corner.z)
    }
    
    return Aabb(Vec3(minX, minY, minZ), Vec3(maxX, maxY, maxZ))
}

private fun aabbOverlap(a: Aabb, b: Aabb): Boolean {
    return a.min.x <= b.max.x && a.max.x >= b.min.x &&
           a.min.y <= b.max.y && a.max.y >= b.min.y &&
           a.min.z <= b.max.z && a.max.z >= b.min.z
}