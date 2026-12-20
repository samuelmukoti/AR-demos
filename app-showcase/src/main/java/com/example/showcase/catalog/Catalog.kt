package com.example.showcase.catalog

/**
 * Demo product catalog. In production this comes from a commerce backend.
 */
data class Product(
    val id: String,
    val name: String,
    val tagline: String,
    val priceUsd: Double,
    val modelPath: String,
    val colorHex: Long,
    val description: String,
    val specs: List<String>
)

object Catalog {
    val products = listOf(
        Product(
            id = "headphones",
            name = "AuraSound Pro",
            tagline = "Spatial audio, everywhere",
            priceUsd = 349.0,
            modelPath = "models/headphones.glb",
            colorHex = 0xFF7CB8FF,
            description = "Over-ear headphones with adaptive spatial audio and 40h battery.",
            specs = listOf("40h battery", "ANC", "Spatial audio", "USB-C")
        ),
        Product(
            id = "watch",
            name = "PulseTrack X",
            tagline = "Your health, in orbit",
            priceUsd = 429.0,
            modelPath = "models/watch.glb",
            colorHex = 0xFF4DD0C4,
            description = "Smartwatch with ECG, body temp and 7-day battery.",
            specs = listOf("ECG", "SpO2", "7-day battery", "5ATM")
        ),
        Product(
            id = "speaker",
            name = "Orb Speaker",
            tagline = "Sound that fills the room",
            priceUsd = 199.0,
            modelPath = "models/speaker.glb",
            colorHex = 0xFFFFB74D,
            description = "360° smart speaker with room-filling spatial audio.",
            specs = listOf("360° audio", "Wi-Fi 6", "Voice assistant", "Multi-room")
        ),
        Product(
            id = "drone",
            name = "SkyFrame Mini",
            tagline = "Cinema in your pocket",
            priceUsd = 799.0,
            modelPath = "models/drone.glb",
            colorHex = 0xFFE57373,
            description = "Foldable camera drone with 3-axis gimbal and obstacle avoidance.",
            specs = listOf("4K/60", "3-axis gimbal", "34min flight", "Obstacle avoidance")
        )
    )
}