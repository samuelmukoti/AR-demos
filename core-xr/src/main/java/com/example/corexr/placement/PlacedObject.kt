package com.example.corexr.placement

/**
 * Serializable representation of a placed object, shared across demos
 * (used for persistence and multiplayer sync).
 */
data class PlacedObject(
    val id: String,
    val modelPath: String,
    val position: FloatArray,
    val rotationY: Float = 0f,
    val scale: Float = 1f
) {
    fun withRotationY(newRotation: Float): PlacedObject = copy(rotationY = newRotation)
    fun withScale(newScale: Float): PlacedObject = copy(scale = newScale)
}