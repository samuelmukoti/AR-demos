package com.ardemos.core.logic

import org.junit.Assert.*
import org.junit.Test

class MathTest {
    @Test
    fun vec3Addition() {
        val a = Vec3(1f, 2f, 3f)
        val b = Vec3(4f, 5f, 6f)
        val sum = a + b
        assertEquals(5f, sum.x, 1e-6f)
        assertEquals(7f, sum.y, 1e-6f)
        assertEquals(9f, sum.z, 1e-6f)
    }
    
    @Test
    fun vec3Length() {
        val v = Vec3(3f, 4f, 0f)
        assertEquals(5f, v.length(), 1e-6f)
    }
    
    @Test
    fun vec3Normalize() {
        val v = Vec3(3f, 4f, 0f)
        val n = v.normalize()
        assertEquals(1f, n.length(), 1e-6f)
    }
    
    @Test
    fun quatIdentity() {
        val q = Quat()
        val m = q.toRowMajorMatrix4()
        assertEquals(1f, m[0], 1e-6f)
        assertEquals(1f, m[5], 1e-6f)
        assertEquals(1f, m[10], 1e-6f)
    }
    
    @Test
    fun quatMultiplication() {
        val q1 = Quat(0f, 0f, 0f, 1f) // identity
        val q2 = Quat(0f, 0f, 0f, 1f) // identity
        val q3 = q1 * q2
        assertEquals(1f, q3.w, 1e-6f)
        assertEquals(0f, q3.x, 1e-6f)
    }
    
    @Test
    fun aabbContains() {
        val box = Aabb(Vec3(0f, 0f, 0f), Vec3(10f, 10f, 10f))
        assertTrue(box.contains(Vec3(5f, 5f, 5f)))
        assertFalse(box.contains(Vec3(15f, 5f, 5f)))
    }
}