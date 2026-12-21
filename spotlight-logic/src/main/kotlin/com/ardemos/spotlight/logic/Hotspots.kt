package com.ardemos.spotlight.logic

import com.ardemos.core.logic.*
import kotlin.math.atan2
import kotlin.math.abs
import kotlin.math.PI

fun hotspotWorldPosition(
    product: Product,
    hotspotId: String,
    productYawDegrees: Float,
    productScale: Float,
    productPose: Pose3,
    explodeOffsets: Map<String, Pose3>? = null
): Vec3? {
    val hotspot = product.hotspots.find { it.id == hotspotId } ?: return null
    val part = product.model.parts.find { it.id == hotspot.partId } ?: return null
    
    val partBounds = part.localBounds()
    val localCenter = (partBounds.min + partBounds.max) * 0.5f
    
    // Apply explode offset if provided
    val explodedPose = explodeOffsets?.get(part.id)
    val baseCenter = if (explodedPose != null) {
        explodedPose.translation
    } else {
        part.localPose.translation
    }
    val localWithExplode = baseCenter + (localCenter - part.localPose.translation)
    
    // Scale, then apply product rotation, then translation (in correct order)
    val scaledCenter = localWithExplode * productScale
    val rotatedCenter = Quats.yawDegrees(productYawDegrees).rotate(scaledCenter)
    
    return productPose.translation + rotatedCenter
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
    val yawNeededRad = cameraAngle - currentAngle
    val yawNeeded = (yawNeededRad * 180.0 / PI).toFloat()
    
    // Normalize to (-180, 180]
    return ((yawNeeded % 360f + 540f) % 360f) - 180f
}