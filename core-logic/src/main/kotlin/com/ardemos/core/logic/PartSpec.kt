package com.ardemos.core.logic

enum class Primitive { BOX, CYLINDER, SPHERE, CONE }

data class PartColor(val argb: Int)

data class PartSpec(
    val id: String,
    val primitive: Primitive,
    val size: Vec3,
    val localPose: Pose3 = Pose3(),
    val color: PartColor,
    val emissive: Boolean = false
)

data class Model(val id: String, val parts: List<PartSpec>)