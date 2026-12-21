package com.ardemos.spotlight.logic

import com.ardemos.core.logic.*

enum class SizeMode {
    TRUE_SIZE,
    INSPECT
}

fun getSizeScale(mode: SizeMode): Float = when (mode) {
    SizeMode.TRUE_SIZE -> 1.0f
    SizeMode.INSPECT -> 3.0f
}

fun adjustPoseForSizeMode(
    product: Product,
    mode: SizeMode,
    basePose: Pose3
): Pose3 {
    val scale = getSizeScale(mode)
    val bounds = product.model.bounds()
    val baseHeight = bounds.min.y
    
    val scaledHeight = baseHeight * scale
    val heightAdjustment = -scaledHeight
    
    return basePose.copy(
        translation = Vec3(
            basePose.translation.x,
            basePose.translation.y + heightAdjustment,
            basePose.translation.z
        )
    )
}

fun rotorSpinAngle(timeSeconds: Float, speed: Float = 1.0f): Float {
    return (timeSeconds * speed * 360f) % 360f
}