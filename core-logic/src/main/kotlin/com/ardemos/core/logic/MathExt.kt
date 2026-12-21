package com.ardemos.core.logic

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Common helpers shared by every demo. Angles are in radians unless the name says otherwise. */

fun Vec3.cross(o: Vec3) = Vec3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
fun Vec3.distanceTo(o: Vec3) = (this - o).length()
operator fun Vec3.unaryMinus() = Vec3(-x, -y, -z)
fun Vec3.hadamard(o: Vec3) = Vec3(x * o.x, y * o.y, z * o.z)
fun lerp(a: Vec3, b: Vec3, t: Float) = a + (b - a) * t
fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

object Vec3s {
    val ZERO = Vec3(0f, 0f, 0f)
    val ONE = Vec3(1f, 1f, 1f)
    val UP = Vec3(0f, 1f, 0f)
    val FORWARD = Vec3(0f, 0f, -1f)
}

fun Quat.conjugate() = Quat(-x, -y, -z, w)
fun Quat.normalized(): Quat {
    val n = sqrt(x * x + y * y + z * z + w * w)
    return if (n == 0f) Quat() else Quat(x / n, y / n, z / n, w / n)
}

/** Rotates [v] by this (unit) quaternion. */
fun Quat.rotate(v: Vec3): Vec3 {
    val r = this * Quat(v.x, v.y, v.z, 0f) * conjugate()
    return Vec3(r.x, r.y, r.z)
}

/** Yaw (rotation about +Y) of this quaternion, in radians. */
fun Quat.yaw(): Float = atan2(2f * (w * y + x * z), 1f - 2f * (y * y + x * x))

object Quats {
    val IDENTITY = Quat()
    fun axisAngle(axis: Vec3, radians: Float): Quat {
        val a = axis.normalize()
        val s = sin(radians / 2f)
        return Quat(a.x * s, a.y * s, a.z * s, cos(radians / 2f))
    }
    fun yaw(radians: Float) = axisAngle(Vec3s.UP, radians)
    fun yawDegrees(degrees: Float) = yaw(Math.toRadians(degrees.toDouble()).toFloat())
}

/** Applies this pose to a local point: rotation then translation. */
fun Pose3.transformPoint(p: Vec3): Vec3 = translation + rotation.rotate(p)

/** Composes poses: result = this * child (child expressed in this pose's frame). */
fun Pose3.compose(child: Pose3): Pose3 =
    Pose3(transformPoint(child.translation), (rotation * child.rotation).normalized())

fun Pose3.inverse(): Pose3 {
    val inv = rotation.conjugate()
    return Pose3(inv.rotate(-translation), inv)
}

/** Builds a [PartColor] from 0xRRGGBB with full opacity. */
fun rgb(hex: Int) = PartColor((0xFF shl 24) or (hex and 0xFFFFFF))
val PartColor.red get() = ((argb shr 16) and 0xFF) / 255f
val PartColor.green get() = ((argb shr 8) and 0xFF) / 255f
val PartColor.blue get() = (argb and 0xFF) / 255f
val PartColor.alpha get() = ((argb ushr 24) and 0xFF) / 255f

/** Local axis-aligned bounds of a part (its size centred on localPose, rotation ignored). */
fun PartSpec.localBounds(): Aabb {
    val h = size * 0.5f
    val c = localPose.translation
    return Aabb(c - h, c + h)
}

/** Union of part bounds, conservative for rotated parts using their rotated corners. */
fun Model.bounds(): Aabb {
    if (parts.isEmpty()) return Aabb(Vec3s.ZERO, Vec3s.ZERO)
    var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE; var minZ = Float.MAX_VALUE
    var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE; var maxZ = -Float.MAX_VALUE
    for (p in parts) {
        val h = p.size * 0.5f
        for (sx in listOf(-1f, 1f)) for (sy in listOf(-1f, 1f)) for (sz in listOf(-1f, 1f)) {
            val w = p.localPose.transformPoint(Vec3(h.x * sx, h.y * sy, h.z * sz))
            minX = minOf(minX, w.x); minY = minOf(minY, w.y); minZ = minOf(minZ, w.z)
            maxX = maxOf(maxX, w.x); maxY = maxOf(maxY, w.y); maxZ = maxOf(maxZ, w.z)
        }
    }
    return Aabb(Vec3(minX, minY, minZ), Vec3(maxX, maxY, maxZ))
}
