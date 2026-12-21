package com.ardemos.spotlight.logic

import com.ardemos.core.logic.*
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

data class ColorVariant(
    val id: String,
    val name: String,
    val surcharge: Int,
    val partColors: Map<String, PartColor>
)

data class PricedOption(
    val id: String,
    val name: String,
    val price: Int
)

data class Hotspot(
    val id: String,
    val title: String,
    val description: String,
    val partId: String
)

data class Product(
    val id: String,
    val name: String,
    val tagline: String,
    val basePrice: Int,
    val model: Model,
    val variants: List<ColorVariant>,
    val options: List<PricedOption>,
    val hotspots: List<Hotspot>,
    val explodeVectors: Map<String, Vec3>,
    val specs: List<Pair<String, String>>
)

object ProductCatalog {
    
    fun allProducts(): List<Product> = listOf(
        headphones(),
        smartwatch(),
        speaker(),
        drone()
    )
    
    fun headphones(): Product {
        val band = PartSpec(
            id = "band",
            primitive = Primitive.BOX,
            size = Vec3(0.18f, 0.015f, 0.08f),
            localPose = Pose3(Vec3(0f, 0.06f, 0f)),
            color = rgb(0x2C2C2C)
        )
        
        val cupLeft = PartSpec(
            id = "cup_left",
            primitive = Primitive.CYLINDER,
            size = Vec3(0.07f, 0.035f, 0.07f),
            localPose = Pose3(Vec3(-0.09f, 0.0f, 0f), Quats.yawDegrees(90f)),
            color = rgb(0x1A1A1A)
        )
        
        val cupRight = PartSpec(
            id = "cup_right",
            primitive = Primitive.CYLINDER,
            size = Vec3(0.07f, 0.035f, 0.07f),
            localPose = Pose3(Vec3(0.09f, 0f, 0f), Quats.yawDegrees(90f)),
            color = rgb(0x1A1A1A)
        )
        
        val cushionLeft = PartSpec(
            id = "cushion_left",
            primitive = Primitive.CYLINDER,
            size = Vec3(0.065f, 0.015f, 0.065f),
            localPose = Pose3(Vec3(-0.09f, -0.018f, 0f), Quats.yawDegrees(90f)),
            color = rgb(0x3A3A3A)
        )
        
        val cushionRight = PartSpec(
            id = "cushion_right",
            primitive = Primitive.CYLINDER,
            size = Vec3(0.065f, 0.015f, 0.065f),
            localPose = Pose3(Vec3(0.09f, -0.018f, 0f), Quats.yawDegrees(90f)),
            color = rgb(0x3A3A3A)
        )
        
        val model = Model("headphones", listOf(band, cupLeft, cupRight, cushionLeft, cushionRight))
        
        val midnight = ColorVariant(
            id = "midnight",
            name = "Midnight Black",
            surcharge = 0,
            partColors = mapOf(
                "band" to rgb(0x2C2C2C),
                "cup_left" to rgb(0x1A1A1A),
                "cup_right" to rgb(0x1A1A1A),
                "cushion_left" to rgb(0x3A3A3A),
                "cushion_right" to rgb(0x3A3A3A)
            )
        )
        
        val silver = ColorVariant(
            id = "silver",
            name = "Sterling Silver",
            surcharge = 3000,
            partColors = mapOf(
                "band" to rgb(0xC0C0C0),
                "cup_left" to rgb(0xD8D8D8),
                "cup_right" to rgb(0xD8D8D8),
                "cushion_left" to rgb(0x404040),
                "cushion_right" to rgb(0x404040)
            )
        )
        
        val rose = ColorVariant(
            id = "rose",
            name = "Rose Gold",
            surcharge = 5000,
            partColors = mapOf(
                "band" to rgb(0xB76E79),
                "cup_left" to rgb(0xC9A0A0),
                "cup_right" to rgb(0xC9A0A0),
                "cushion_left" to rgb(0x404040),
                "cushion_right" to rgb(0x404040)
            )
        )
        
        val options = listOf(
            PricedOption("anc", "Active Noise Cancellation", 8000),
            PricedOption("wireless", "Wireless Charging Case", 4500)
        )
        
        val hotspots = listOf(
            Hotspot("driver", "40mm Dynamic Drivers", "Custom-tuned drivers deliver studio-quality sound with deep bass.", "cup_left"),
            Hotspot("cushion", "Memory Foam Cushions", "Protein leather cushions conform to your ears for all-day comfort.", "cushion_left"),
            Hotspot("band", "Adjustable Headband", "Self-adjusting band with soft padding distributes weight evenly.", "band")
        )
        
        val explodeVectors = mapOf(
            "band" to Vec3(0f, 0.3f, 0f),
            "cup_left" to Vec3(-0.4f, 0f, 0f),
            "cup_right" to Vec3(0.4f, 0f, 0f),
            "cushion_left" to Vec3(-0.4f, -0.2f, 0f),
            "cushion_right" to Vec3(0.4f, -0.2f, 0f)
        )
        
        val specs = listOf(
            "Driver Size" to "40mm",
            "Frequency Response" to "20Hz - 20kHz",
            "Impedance" to "32 ohms",
            "Battery Life" to "30 hours",
            "Weight" to "250g"
        )
        
        return Product(
            id = "headphones",
            name = "Aura Pro Headphones",
            tagline = "Immersive sound, refined design",
            basePrice = 34900,
            model = model,
            variants = listOf(midnight, silver, rose),
            options = options,
            hotspots = hotspots,
            explodeVectors = explodeVectors,
            specs = specs
        )
    }
    
    fun smartwatch(): Product {
        val case = PartSpec(
            id = "case",
            primitive = Primitive.BOX,
            size = Vec3(0.04f, 0.04f, 0.01f),
            localPose = Pose3(Vec3(0f, 0.02f, 0f)),
            color = rgb(0x1A1A1A)
        )
        
        val screen = PartSpec(
            id = "screen",
            primitive = Primitive.BOX,
            size = Vec3(0.035f, 0.035f, 0.002f),
            localPose = Pose3(Vec3(0f, 0.02f, 0.006f)),
            color = rgb(0x00A8E8),
            emissive = true
        )
        
        val crown = PartSpec(
            id = "crown",
            primitive = Primitive.CYLINDER,
            size = Vec3(0.008f, 0.015f, 0.008f),
            localPose = Pose3(Vec3(0.022f, 0.02f, 0f), Quats.yawDegrees(90f)),
            color = rgb(0x2C2C2C)
        )
        
        val strapTop = PartSpec(
            id = "strap_top",
            primitive = Primitive.BOX,
            size = Vec3(0.022f, 0.08f, 0.004f),
            localPose = Pose3(Vec3(0f, 0.06f, 0f)),
            color = rgb(0x3A3A3A)
        )
        
        val strapBottom = PartSpec(
            id = "strap_bottom",
            primitive = Primitive.BOX,
            size = Vec3(0.022f, 0.08f, 0.004f),
            localPose = Pose3(Vec3(0f, -0.02f, 0f)),
            color = rgb(0x3A3A3A)
        )
        
        val model = Model("smartwatch", listOf(case, screen, crown, strapTop, strapBottom))
        
        val black = ColorVariant(
            id = "black",
            name = "Space Black",
            surcharge = 0,
            partColors = mapOf(
                "case" to rgb(0x1A1A1A),
                "screen" to rgb(0x00A8E8),
                "crown" to rgb(0x2C2C2C),
                "strap_top" to rgb(0x3A3A3A),
                "strap_bottom" to rgb(0x3A3A3A)
            )
        )
        
        val gold = ColorVariant(
            id = "gold",
            name = "Gold",
            surcharge = 10000,
            partColors = mapOf(
                "case" to rgb(0xFFD700),
                "screen" to rgb(0x00A8E8),
                "crown" to rgb(0xFFD700),
                "strap_top" to rgb(0x2A2A2A),
                "strap_bottom" to rgb(0x2A2A2A)
            )
        )
        
        val silver = ColorVariant(
            id = "silver",
            name = "Silver",
            surcharge = 5000,
            partColors = mapOf(
                "case" to rgb(0xC0C0C0),
                "screen" to rgb(0x00A8E8),
                "crown" to rgb(0xC0C0C0),
                "strap_top" to rgb(0x3A3A3A),
                "strap_bottom" to rgb(0x3A3A3A)
            )
        )
        
        val options = listOf(
            PricedOption("gps", "GPS + Cellular", 5000)
        )
        
        val hotspots = listOf(
            Hotspot("display", "Retina LTPO OLED", "Always-on display with 1000 nits peak brightness.", "screen"),
            Hotspot("crown", "Digital Crown", "Precision haptic crown for navigation and zoom.", "crown"),
            Hotspot("sensor", "Health Sensors", "Heart rate, blood oxygen, ECG, and temperature sensing.", "case")
        )
        
        val explodeVectors = mapOf(
            "case" to Vec3(0f, 0f, 0.3f),
            "screen" to Vec3(0f, 0f, 0.5f),
            "crown" to Vec3(0.3f, 0f, 0f),
            "strap_top" to Vec3(0f, 0.4f, 0f),
            "strap_bottom" to Vec3(0f, -0.4f, 0f)
        )
        
        val specs = listOf(
            "Display" to "1.9\" OLED",
            "Battery" to "36 hours",
            "Water Resistance" to "50m",
            "Storage" to "32GB",
            "Weight" to "38g"
        )
        
        return Product(
            id = "smartwatch",
            name = "Chronos X Smartwatch",
            tagline = "Your health, on your wrist",
            basePrice = 42900,
            model = model,
            variants = listOf(black, gold, silver),
            options = options,
            hotspots = hotspots,
            explodeVectors = explodeVectors,
            specs = specs
        )
    }
    
    fun speaker(): Product {
        val body = PartSpec(
            id = "body",
            primitive = Primitive.CYLINDER,
            size = Vec3(0.08f, 0.2f, 0.08f),
            localPose = Pose3(Vec3(0f, 0.1f, 0f)),
            color = rgb(0x2A2A2A)
        )
        
        val grille = PartSpec(
            id = "grille",
            primitive = Primitive.CYLINDER,
            size = Vec3(0.082f, 0.12f, 0.082f),
            localPose = Pose3(Vec3(0f, 0.12f, 0f)),
            color = rgb(0x1A1A1A)
        )
        
        val base = PartSpec(
            id = "base",
            primitive = Primitive.CYLINDER,
            size = Vec3(0.09f, 0.01f, 0.09f),
            localPose = Pose3(Vec3(0f, 0.005f, 0f)),
            color = rgb(0x3A3A3A)
        )
        
        val lightRing = PartSpec(
            id = "light_ring",
            primitive = Primitive.CYLINDER,
            size = Vec3(0.083f, 0.005f, 0.083f),
            localPose = Pose3(Vec3(0f, 0.2f, 0f)),
            color = rgb(0x00FF88),
            emissive = true
        )
        
        val model = Model("speaker", listOf(body, grille, base, lightRing))
        
        val charcoal = ColorVariant(
            id = "charcoal",
            name = "Charcoal",
            surcharge = 0,
            partColors = mapOf(
                "body" to rgb(0x2A2A2A),
                "grille" to rgb(0x1A1A1A),
                "base" to rgb(0x3A3A3A),
                "light_ring" to rgb(0x00FF88)
            )
        )
        
        val white = ColorVariant(
            id = "white",
            name = "Cloud White",
            surcharge = 2000,
            partColors = mapOf(
                "body" to rgb(0xF5F5F5),
                "grille" to rgb(0xE0E0E0),
                "base" to rgb(0xFAFAFA),
                "light_ring" to rgb(0x00A8E8)
            )
        )
        
        val blue = ColorVariant(
            id = "blue",
            name = "Ocean Blue",
            surcharge = 3000,
            partColors = mapOf(
                "body" to rgb(0x1E3A5F),
                "grille" to rgb(0x152D47),
                "base" to rgb(0x2A4A6B),
                "light_ring" to rgb(0x00D4FF)
            )
        )
        
        val options = listOf(
            PricedOption("bass", "Extra Bass Module", 15000),
            PricedOption("stereo", "Stereo Pair", 25000)
        )
        
        val hotspots = listOf(
            Hotspot("driver", "360° Sound", "Multiple drivers create omnidirectional audio.", "body"),
            Hotspot("ring", "Adaptive Light Ring", "Visualizes sound, notifications, and voice assistant status.", "light_ring"),
            Hotspot("grille", "Acoustic Mesh", "Precision-perforated grille optimizes sound projection.", "grille")
        )
        
        val explodeVectors = mapOf(
            "body" to Vec3(0f, 0f, 0f),
            "grille" to Vec3(0f, 0.25f, 0f),
            "base" to Vec3(0f, -0.3f, 0f),
            "light_ring" to Vec3(0f, 0.4f, 0f)
        )
        
        val specs = listOf(
            "Power Output" to "40W",
            "Battery Life" to "12 hours",
            "Connectivity" to "Bluetooth 5.3",
            "Water Resistance" to "IPX7",
            "Weight" to "900g"
        )
        
        return Product(
            id = "speaker",
            name = "Echo Sphere Speaker",
            tagline = "Room-filling sound, anywhere",
            basePrice = 19900,
            model = model,
            variants = listOf(charcoal, white, blue),
            options = options,
            hotspots = hotspots,
            explodeVectors = explodeVectors,
            specs = specs
        )
    }
    
    fun drone(): Product {
        val body = PartSpec(
            id = "body",
            primitive = Primitive.BOX,
            size = Vec3(0.15f, 0.04f, 0.15f),
            localPose = Pose3(Vec3(0f, 0.05f, 0f)),
            color = rgb(0x2A2A2A)
        )
        
        val arm1 = PartSpec(
            id = "arm1",
            primitive = Primitive.BOX,
            size = Vec3(0.02f, 0.015f, 0.12f),
            localPose = Pose3(Vec3(-0.08f, 0.05f, 0.08f), Quats.yawDegrees(-45f)),
            color = rgb(0x3A3A3A)
        )
        
        val arm2 = PartSpec(
            id = "arm2",
            primitive = Primitive.BOX,
            size = Vec3(0.02f, 0.015f, 0.12f),
            localPose = Pose3(Vec3(0.08f, 0.05f, 0.08f), Quats.yawDegrees(45f)),
            color = rgb(0x3A3A3A)
        )
        
        val arm3 = PartSpec(
            id = "arm3",
            primitive = Primitive.BOX,
            size = Vec3(0.02f, 0.015f, 0.12f),
            localPose = Pose3(Vec3(-0.08f, 0.05f, -0.08f), Quats.yawDegrees(45f)),
            color = rgb(0x3A3A3A)
        )
        
        val arm4 = PartSpec(
            id = "arm4",
            primitive = Primitive.BOX,
            size = Vec3(0.02f, 0.015f, 0.12f),
            localPose = Pose3(Vec3(0.08f, 0.05f, -0.08f), Quats.yawDegrees(-45f)),
            color = rgb(0x3A3A3A)
        )
        
        val rotor1 = PartSpec(
            id = "rotor1",
            primitive = Primitive.CYLINDER,
            size = Vec3(0.1f, 0.005f, 0.1f),
            localPose = Pose3(Vec3(-0.15f, 0.07f, 0.15f)),
            color = rgb(0x1A1A1A)
        )
        
        val rotor2 = PartSpec(
            id = "rotor2",
            primitive = Primitive.CYLINDER,
            size = Vec3(0.1f, 0.005f, 0.1f),
            localPose = Pose3(Vec3(0.15f, 0.07f, 0.15f)),
            color = rgb(0x1A1A1A)
        )
        
        val rotor3 = PartSpec(
            id = "rotor3",
            primitive = Primitive.CYLINDER,
            size = Vec3(0.1f, 0.005f, 0.1f),
            localPose = Pose3(Vec3(-0.15f, 0.07f, -0.15f)),
            color = rgb(0x1A1A1A)
        )
        
        val rotor4 = PartSpec(
            id = "rotor4",
            primitive = Primitive.CYLINDER,
            size = Vec3(0.1f, 0.005f, 0.1f),
            localPose = Pose3(Vec3(0.15f, 0.07f, -0.15f)),
            color = rgb(0x1A1A1A)
        )
        
        val cameraPod = PartSpec(
            id = "camera_pod",
            primitive = Primitive.SPHERE,
            size = Vec3(0.03f, 0.03f, 0.03f),
            localPose = Pose3(Vec3(0f, 0.02f, 0.075f)),
            color = rgb(0x2C2C2C)
        )
        
        val model = Model("drone", listOf(body, arm1, arm2, arm3, arm4, rotor1, rotor2, rotor3, rotor4, cameraPod))
        
        val graphite = ColorVariant(
            id = "graphite",
            name = "Graphite Gray",
            surcharge = 0,
            partColors = mapOf(
                "body" to rgb(0x2A2A2A),
                "arm1" to rgb(0x3A3A3A),
                "arm2" to rgb(0x3A3A3A),
                "arm3" to rgb(0x3A3A3A),
                "arm4" to rgb(0x3A3A3A),
                "rotor1" to rgb(0x1A1A1A),
                "rotor2" to rgb(0x1A1A1A),
                "rotor3" to rgb(0x1A1A1A),
                "rotor4" to rgb(0x1A1A1A),
                "camera_pod" to rgb(0x2C2C2C)
            )
        )
        
        val white = ColorVariant(
            id = "white",
            name = "Arctic White",
            surcharge = 3000,
            partColors = mapOf(
                "body" to rgb(0xF5F5F5),
                "arm1" to rgb(0xE8E8E8),
                "arm2" to rgb(0xE8E8E8),
                "arm3" to rgb(0xE8E8E8),
                "arm4" to rgb(0xE8E8E8),
                "rotor1" to rgb(0xD0D0D0),
                "rotor2" to rgb(0xD0D0D0),
                "rotor3" to rgb(0xD0D0D0),
                "rotor4" to rgb(0xD0D0D0),
                "camera_pod" to rgb(0x3A3A3A)
            )
        )
        
        val orange = ColorVariant(
            id = "orange",
            name = "Racing Orange",
            surcharge = 5000,
            partColors = mapOf(
                "body" to rgb(0xFF6B35),
                "arm1" to rgb(0xFF8555),
                "arm2" to rgb(0xFF8555),
                "arm3" to rgb(0xFF8555),
                "arm4" to rgb(0xFF8555),
                "rotor1" to rgb(0x1A1A1A),
                "rotor2" to rgb(0x1A1A1A),
                "rotor3" to rgb(0x1A1A1A),
                "rotor4" to rgb(0x1A1A1A),
                "camera_pod" to rgb(0x2A2A2A)
            )
        )
        
        val options = listOf(
            PricedOption("gimbal", "3-Axis Gimbal", 12000),
            PricedOption("battery", "Extended Flight Battery", 8000)
        )
        
        val hotspots = listOf(
            Hotspot("camera", "4K/60fps Camera", "Ultra HD video with electronic stabilization.", "camera_pod"),
            Hotspot("rotor", "Quick-Release Propellers", "Tool-free propeller replacement for fast field repairs.", "rotor1"),
            Hotspot("body", "Intelligent Flight Control", "Obstacle avoidance and autonomous flight modes.", "body")
        )
        
        val explodeVectors = mapOf(
            "body" to Vec3(0f, 0f, 0f),
            "arm1" to Vec3(-0.3f, 0.05f, 0.3f),
            "arm2" to Vec3(0.3f, 0.05f, 0.3f),
            "arm3" to Vec3(-0.3f, 0.05f, -0.3f),
            "arm4" to Vec3(0.3f, 0.05f, -0.3f),
            "rotor1" to Vec3(-0.5f, 0.2f, 0.5f),
            "rotor2" to Vec3(0.5f, 0.2f, 0.5f),
            "rotor3" to Vec3(-0.5f, 0.2f, -0.5f),
            "rotor4" to Vec3(0.5f, 0.2f, -0.5f),
            "camera_pod" to Vec3(0f, -0.3f, 0.4f)
        )
        
        val specs = listOf(
            "Flight Time" to "34 minutes",
            "Camera" to "4K/60fps",
            "Range" to "10km",
            "Max Speed" to "68 km/h",
            "Weight" to "895g"
        )
        
        return Product(
            id = "drone",
            name = "SkyLens Pro Drone",
            tagline = "Capture the world from above",
            basePrice = 129900,
            model = model,
            variants = listOf(graphite, white, orange),
            options = options,
            hotspots = hotspots,
            explodeVectors = explodeVectors,
            specs = specs
        )
    }
}