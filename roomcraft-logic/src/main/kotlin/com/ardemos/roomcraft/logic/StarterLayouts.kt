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
                position = Vec3(0.6f, 0f, 0.3f),
                yawDegrees = 0f,
                scale = 1.0f,
                mainColor = rgb(0x654321)
            ),
            PlacedItem(
                id = "reading_lamp",
                catalogId = "floor_lamp",
                position = Vec3(-0.4f, 0f, 0.4f),
                yawDegrees = 0f,
                scale = 1.0f,
                mainColor = rgb(0xFFF8DC)
            ),
            PlacedItem(
                id = "reading_plant",
                catalogId = "plant",
                position = Vec3(-0.8f, 0f, -0.2f),
                yawDegrees = 0f,
                scale = 1.0f,
                mainColor = rgb(0x228B22)
            )
        )
        
        return RoomScene(items = items, selectedId = null)
    }
    
    /**
     * "Dinner for four" - A dining table with four chairs arranged around it.
     * Chairs are placed at table half-size plus chair half-size plus small gap.
     */
    fun dinnerForFour(): RoomScene {
        val tablePosition = Vec3(0f, 0f, 0f)
        val table = FurnitureCatalog.getItem("dining_table")!!
        val chair = FurnitureCatalog.getItem("chair")!!
        
        // Distance from table center to chair center along z-axis (north/south)
        // Table half-depth + chair half-depth + 2cm gap
        val zDistance = table.footprint.z * 0.5f + chair.footprint.z * 0.5f + 0.02f
        
        // Distance from table center to chair center along x-axis (east/west)  
        // Table half-width + chair half-width + 2cm gap
        val xDistance = table.footprint.x * 0.5f + chair.footprint.x * 0.5f + 0.02f
        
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
            // Chair at front (south) - facing table (180 degrees)
            PlacedItem(
                id = "chair_south",
                catalogId = "chair",
                position = Vec3(0f, 0f, zDistance),
                yawDegrees = 180f,
                scale = 1.0f,
                mainColor = rgb(0x8B7355)
            ),
            // Chair at back (north) - facing table (0 degrees)
            PlacedItem(
                id = "chair_north",
                catalogId = "chair",
                position = Vec3(0f, 0f, -zDistance),
                yawDegrees = 0f,
                scale = 1.0f,
                mainColor = rgb(0x8B7355)
            ),
            // Chair at left (west) - facing table (90 degrees)
            PlacedItem(
                id = "chair_west",
                catalogId = "chair",
                position = Vec3(-xDistance, 0f, 0f),
                yawDegrees = 90f,
                scale = 1.0f,
                mainColor = rgb(0x8B7355)
            ),
            // Chair at right (east) - facing table (270 degrees)
            PlacedItem(
                id = "chair_east",
                catalogId = "chair",
                position = Vec3(xDistance, 0f, 0f),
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