package com.ardemos.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DemoRegistryTest {
    
    @Test
    fun `registry has exactly 5 entries`() {
        assertEquals(5, DemoRegistry.all.size)
    }
    
    @Test
    fun `all package names are unique`() {
        val packages = DemoRegistry.all.map { it.packageName }
        assertEquals(packages.size, packages.toSet().size)
    }
    
    @Test
    fun `all pitches are under 80 characters`() {
        for (demo in DemoRegistry.all) {
            assertTrue(
                "Pitch for ${demo.name} is ${demo.pitch.length} chars (max 80)",
                demo.pitch.length < 80
            )
        }
    }
    
    @Test
    fun `all demos have at least one chip and badge`() {
        for (demo in DemoRegistry.all) {
            assertTrue("${demo.name} has no chips", demo.chips.isNotEmpty())
            assertTrue("${demo.name} has no badges", demo.badges.isNotEmpty())
        }
    }
    
    @Test
    fun `expected packages are present`() {
        val packages = DemoRegistry.all.map { it.packageName }.toSet()
        assertTrue(packages.contains("com.samuelmukoti.ardemos.wobblestack"))
        assertTrue(packages.contains("com.samuelmukoti.ardemos.roomcraft"))
        assertTrue(packages.contains("com.samuelmukoti.ardemos.spotlight"))
        assertTrue(packages.contains("com.samuelmukoti.ardemos.orbitdash"))
        assertTrue(packages.contains("com.samuelmukoti.ardemos.kitewake"))
    }
}