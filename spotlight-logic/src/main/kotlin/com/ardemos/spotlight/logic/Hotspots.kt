package com.ardemos.spotlight.logic

import com.ardemos.core.logic.*
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.PI
import kotlin.math.abs

fun hotspotWorldPosition(
    product: Product,
    hotspotId: String,
    productYaw: Float,
    productScale: Float,
    productPose: Pose3
): Vec3? {
    val hotspot = product.hotspots.find { it.id == hotspotId } ?: return null
    val part = product.model.parts.find { it.id == hotspot.partId } ?: return null
    
    val partBounds = part.localBounds()
    val localCenter = (partBounds.min + partBounds.max) * 0.5f
    
    val scaledCenter = localCenter * productScale
    val worldCenter = productPose.transformPoint(scaledCenter)
    
    val rotationMatrix = Quats.yaw(productYaw)
    val rotatedCenter = rotationMatrix.rotate(worldCenter)
    
    return rotatedCenter + productPose.translation
}

fun faceHotspotYaw(
    product: Product,
    hotspotId: String,
    cameraPosition: Vec3,
    productPosition: Vec3
): Float {
    val hotspot = product.hotspots.find { it.id == hotspotId } ?: return 0f
    val part = product.model.parts.find { it.id == hotspot.partId } ?: return 0f
    
    val partBounds = part.localBounds()
    val localCenter = (partBounds.min + partBounds.max) * 0.5f
    
    val toCamera = cameraPosition - productPosition
    val cameraAngle = atan2(toCamera.x, toCamera.z)
    
    val currentAngle = atan2(localCenter.x, localCenter.z)
    val yawNeeded = cameraAngle - currentAngle
    
    val normalizedYaw = normalizeDegrees(yawNeeded)
    
    if (abs(normalizedYaw) <= 180f) {
        return normalizedYaw
    } else {
        return normalizedYaw - 360f * kotlin.math.sign(normalizedYaw)
    }
}

private fun normalizeDegrees(degrees: Float): Float {
    var normalized = degrees % 360f
    if (normalized > 180f) normalized -= 360f
    if (normalized < -180f) normalized += 360f
    return normalized
}