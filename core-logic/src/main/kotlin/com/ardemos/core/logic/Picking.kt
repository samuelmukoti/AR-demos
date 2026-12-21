package com.ardemos.core.logic

import kotlin.math.abs
import kotlin.math.min

/**
 * Picks parts by ray-casting against their oriented bounding boxes.
 * Each part is treated as an OBB centered at worldPose.translation, rotated by worldPose.rotation,
 * with half-extents = size / 2. Returns the id of the closest part hit, or null.
 */
fun pickParts(partsWithPoses: List<Pair<PartSpec, Pose3>>, ray: Ray): String? {
    var best: String? = null
    var bestT = Float.MAX_VALUE
    for ((part, worldPose) in partsWithPoses) {
        val t = rayVsOrientedBox(ray, part, worldPose)
        if (t != null && t < bestT) {
            bestT = t
            best = part.id
        }
    }
    return best
}

/**
 * Ray vs oriented box (OBB) intersection using the slab method in local space.
 * Returns the distance t along the ray to the hit, or null if no intersection.
 */
private fun rayVsOrientedBox(ray: Ray, part: PartSpec, pose: Pose3): Float? {
    val halfExtent = Vec3(part.size.x * 0.5f, part.size.y * 0.5f, part.size.z * 0.5f)
    
    // Transform ray into local space: p_local = R^T * (p_world - translation)
    // Direction transforms as: d_local = R^T * d_world
    val d = ray.direction.normalize()
    val dLocal = transformToFrame(d, pose.rotation)
    val oLocal = transformToFrame(ray.origin - pose.translation, pose.rotation)
    
    // Slab intersection test
    var tMin = Float.NEGATIVE_INFINITY
    var tMax = Float.POSITIVE_INFINITY
    
    for (axis in 0 until 3) {
        val o = if (axis == 0) oLocal.x else if (axis == 1) oLocal.y else oLocal.z
        val dir = if (axis == 0) dLocal.x else if (axis == 1) dLocal.y else dLocal.z
        val h = if (axis == 0) halfExtent.x else if (axis == 1) halfExtent.y else halfExtent.z
        
        if (abs(dir) < 1e-6f) {
            if (o < -h || o > h) return null
        } else {
            val t1 = (-h - o) / dir
            val t2 = (h - o) / dir
            val near = min(t1, t2)
            val far = maxOf(t1, t2)
            tMin = maxOf(tMin, near)
            tMax = min(tMax, far)
            if (tMin > tMax) return null
        }
    }
    
    return if (tMax >= 0f && tMin <= tMax) if (tMin >= 0f) tMin else tMax else null
}

/**
 * Transforms a vector from world space to local space using the inverse rotation.
 * For a unit quaternion, the inverse is the conjugate.
 */
private fun transformToFrame(v: Vec3, rotation: Quat): Vec3 {
    val invRotation = Quat(-rotation.x, -rotation.y, -rotation.z, rotation.w)
    val qv = Quat(v.x, v.y, v.z, 0f)
    val result = invRotation * qv * rotation
    return Vec3(result.x, result.y, result.z)
}