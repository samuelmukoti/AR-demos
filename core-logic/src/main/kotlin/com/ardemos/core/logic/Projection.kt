package com.ardemos.core.logic

import kotlin.math.abs

data class ScreenPoint(val x: Float, val y: Float, val depth: Float)

/**
 * Projects a world point to screen coordinates using column-major view and projection matrices
 * (OpenGL/ARCore convention). Returns null if the point is behind the camera.
 */
fun projectToScreen(
    view: FloatArray,
    proj: FloatArray,
    width: Int,
    height: Int,
    p: Vec3
): ScreenPoint? {
    require(view.size >= 16 && proj.size >= 16)
    val eye = FloatArray(4)
    for (row in 0 until 4) {
        eye[row] = view[row] * p.x + view[4 + row] * p.y + view[8 + row] * p.z + view[12 + row]
    }
    val clip = FloatArray(4)
    for (row in 0 until 4) {
        clip[row] = proj[row] * eye[0] + proj[4 + row] * eye[1] + proj[8 + row] * eye[2] + proj[12 + row] * eye[3]
    }
    if (abs(clip[3]) < 1e-6f) return null
    val nz = clip[2] / clip[3]
    if (nz < -1f || nz > 1f) return null
    return ScreenPoint(
        x = (clip[0] / clip[3] + 1f) * 0.5f * width,
        y = (1f - clip[1] / clip[3]) * 0.5f * height,
        depth = nz
    )
}