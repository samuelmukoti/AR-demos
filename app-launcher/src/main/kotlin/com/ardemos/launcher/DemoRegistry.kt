package com.ardemos.launcher

import androidx.compose.ui.graphics.Color

/**
 * Registry of the five AR/XR demos. Pure Kotlin, no Android dependencies.
 * Each entry has a unique package name and a pitch under 80 characters.
 */
data class DemoEntry(
    val name: String,
    val packageName: String,
    val pitch: String,
    val accent: Color,
    val chips: List<String>,
    val badges: List<String>,
)

object DemoRegistry {
    val all = listOf(
        DemoEntry(
            name = "Wobblestack",
            packageName = "com.samuelmukoti.ardemos.wobblestack",
            pitch = "Pull a block, stack it on top — don't topple the tower.",
            accent = Color(0xFFFFB547),
            chips = listOf("Tabletop AR", "AI opponent", "Online play"),
            badges = listOf("AR", "Preview", "Spatial"),
        ),
        DemoEntry(
            name = "Roomcraft",
            packageName = "com.samuelmukoti.ardemos.roomcraft",
            pitch = "Furnish your real room with true-scale furniture.",
            accent = Color(0xFF4CE0A0),
            chips = listOf("Plane placement", "Gestures", "Measuring"),
            badges = listOf("AR", "Preview", "Spatial"),
        ),
        DemoEntry(
            name = "Spotlight",
            packageName = "com.samuelmukoti.ardemos.spotlight",
            pitch = "Spin, recolour and explode products on your table.",
            accent = Color(0xFFFF6FB5),
            chips = listOf("Product viz", "Hotspots", "Configurator"),
            badges = listOf("AR", "Preview", "Spatial"),
        ),
        DemoEntry(
            name = "Orbit Dash",
            packageName = "com.samuelmukoti.ardemos.orbitdash",
            pitch = "A mission-control wall of live panels around you.",
            accent = Color(0xFF7CF7FF),
            chips = listOf("Spatial panels", "Live data", "Headset-first"),
            badges = listOf("AR", "Preview", "Spatial"),
        ),
        DemoEntry(
            name = "Kitewake",
            packageName = "com.samuelmukoti.ardemos.kitewake",
            pitch = "Skate the sky ribbons and outrun a paper storm.",
            accent = Color(0xFFFFD450),
            chips = listOf("Hands", "Look steering", "Daily run"),
            badges = listOf("AR", "Preview", "Spatial"),
        ),
    )
}