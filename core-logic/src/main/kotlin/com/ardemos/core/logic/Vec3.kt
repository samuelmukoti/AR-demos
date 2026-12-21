package com.ardemos.core.logic

import kotlin.math.sqrt

data class Vec3(val x: Float = 0f, val y: Float = 0f, val z: Float = 0f) {
    operator fun plus(other: Vec3) = Vec3(x + other.x, y + other.y, z + other.z)
    operator fun minus(other: Vec3) = Vec3(x - other.x, y - other.y, z - other.z)
    operator fun times(scalar: Float) = Vec3(x * scalar, y * scalar, z * scalar)
    operator fun div(scalar: Float) = Vec3(x / scalar, y / scalar, z / scalar)
    fun length() = sqrt(x * x + y * y + z * z)
    fun normalize(): Vec3 {
        val len = length()
        return if (len > 0f) this / len else Vec3()
    }
    fun dot(other: Vec3) = x * other.x + y * other.y + z * other.z
}

data class Quat(val x: Float = 0f, val y: Float = 0f, val z: Float = 0f, val w: Float = 1f) {
    /** Row-major 4x4 rotation matrix (transpose it for GL / Filament, which are column-major). */
    fun toRowMajorMatrix4(): FloatArray = floatArrayOf(
        1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w), 0f,
        2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w), 0f,
        2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y), 0f,
        0f, 0f, 0f, 1f
    )
    
    operator fun times(other: Quat): Quat {
        return Quat(
            w * other.x + x * other.w + y * other.z - z * other.y,
            w * other.y - x * other.z + y * other.w + z * other.x,
            w * other.z + x * other.y - y * other.x + z * other.w,
            w * other.w - x * other.x - y * other.y - z * other.z
        )
    }
}

data class Pose3(val translation: Vec3 = Vec3(), val rotation: Quat = Quat())

data class Ray(val origin: Vec3, val direction: Vec3)

data class Aabb(val min: Vec3, val max: Vec3) {
    fun contains(point: Vec3) = 
        point.x >= min.x && point.x <= max.x &&
        point.y >= min.y && point.y <= max.y &&
        point.z >= min.z && point.z <= max.z
}