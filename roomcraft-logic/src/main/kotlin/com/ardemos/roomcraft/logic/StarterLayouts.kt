package com.ardemos.roomcraft.logic

import com.ardemos.core.logic.*

/**
 * Curated starter layouts for quick demo loading.
 */
object StarterLayouts {
    
    /**
     * "Reading nook" - A cozy corner with a chair, side table, floor lamp, and plant.
     */
    fun readingNook(): RoomScene {
        val items = listOf(
            PlacedItem(
                id = "reading_chair",
                catalogId = "chair",
                position = Vec3(0f, 0f, 0f),
                yawDegrees = 45f,
                scale = 1.0f,
                mainColor = rgb(0x8B4513)
            ),
            PlacedItem(
                id = "reading_table",
                catalogId = "side_table",
                position = Vec3(60f, 0f, 30f),
                yawDegrees = 0f,
                scale = 1.0f,
                mainColor = rgb(0x654321)
            ),
            PlacedItem(
                id = "reading_lamp",
                catalogId = "floor_lamp",
                position = Vec3(-40f, 0f, 40f),
                yawDegrees = 0f,
                scale = 1.0f,
                mainColor = rgb(0xFFF8DC)
            ),
            PlacedItem(
                id = "reading_plant",
                catalogId = "plant",
                position = Vec3(-80f, 0f, -20f),
                yawDegrees = 0f,
                scale = 1.0f,
                mainColor = rgb(0x228B22)
            )
        )
        
        return RoomScene(items = items, selectedId = null)
    }
    
    /**
     * "Dinner for four" - A dining table with four chairs arranged around it.
     */
    fun dinnerForFour(): RoomScene {
        val tablePosition = Vec3(0f, 0f, 0f)
        val chairDistance = 70f // Distance from table center to chair center
        
        val items = listOf(
            // Dining table in the center
            PlacedItem(
                id = "dining_table",
                catalogId = "dining_table",
                position = tablePosition,
                yawDegrees = 0f,
                scale = 1.0f,
                mainColor = rgb(0x8B7355)
            ),
            // Chair at front (south)
            PlacedItem(
                id = "chair_south",
                catalogId = "chair",
                position = Vec3(0f, 0f, chairDistance),
                yawDegrees = 180f,
                scale = 1.0f,
                mainColor = rgb(0x8B7355)
            ),
            // Chair at back (north)
            PlacedItem(
                id = "chair_north",
                catalogId = "chair",
                position = Vec3(0f, 0f, -chairDistance),
                yawDegrees = 0f,
                scale = 1.0f,
                mainColor = rgb(0x8B7355)
            ),
            // Chair at left (west)
            PlacedItem(
                id = "chair_west",
                catalogId = "chair",
                position = Vec3(-chairDistance, 0f, 0f),
                yawDegrees = 90f,
                scale = 1.0f,
                mainColor = rgb(0x8B7355)
            ),
            // Chair at right (east)
            PlacedItem(
                id = "chair_east",
                catalogId = "chair",
                position = Vec3(chairDistance, 0f, 0f),
                yawDegrees = 270f,
                scale = 1.0f,
                mainColor = rgb(0x8B7355)
            )
        )
        
        return RoomScene(items = items, selectedId = null)
    }
    
    /**
     * Get all available starter layouts.
     */
    fun all(): Map<String, () -> RoomScene> = mapOf(
        "Reading nook" to ::readingNook,
        "Dinner for four" to ::dinnerForFour
    )
}