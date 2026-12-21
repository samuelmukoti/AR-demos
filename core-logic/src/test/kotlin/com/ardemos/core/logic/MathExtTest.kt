package com.ardemos.core.logic

import org.junit.Assert.assertEquals
import org.junit.Test

class MathExtTest {
    private fun near(a: Vec3, b: Vec3) {
        assertEquals(a.x, b.x, 1e-4f); assertEquals(a.y, b.y, 1e-4f); assertEquals(a.z, b.z, 1e-4f)
    }

    @Test fun yawRotatesForwardToLeft() =
        near(Vec3(-1f, 0f, 0f), Quats.yawDegrees(90f).rotate(Vec3(0f, 0f, -1f)))

    @Test fun yawRoundTrips() = assertEquals(0.7f, Quats.yaw(0.7f).yaw(), 1e-4f)

    @Test fun poseInverseUndoesPose() {
        val p = Pose3(Vec3(1f, 2f, 3f), Quats.yaw(1.1f))
        near(Vec3(0.3f, -0.2f, 0.5f), p.inverse().transformPoint(p.transformPoint(Vec3(0.3f, -0.2f, 0.5f))))
    }

    @Test fun modelBoundsCoverRotatedPart() {
        val m = Model("m", listOf(PartSpec("a", Primitive.BOX, Vec3(2f, 1f, 1f), Pose3(Vec3(0f, 0.5f, 0f), Quats.yawDegrees(90f)), rgb(0xFF0000))))
        val b = m.bounds()
        assertEquals(-0.5f, b.min.x, 1e-4f); assertEquals(1f, b.max.z, 1e-4f); assertEquals(0f, b.min.y, 1e-4f)
    }
}
