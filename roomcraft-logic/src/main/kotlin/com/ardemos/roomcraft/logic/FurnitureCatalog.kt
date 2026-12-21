package com.ardemos.roomcraft.logic

import com.ardemos.core.logic.*
import kotlin.math.PI

/**
 * Catalog of 8 procedural furniture items at real dimensions.
 * Each item is a Model with 3-12 primitives, real-world footprint, and 6 color swatches.
 */
object FurnitureCatalog {
    
    /**
     * Complete catalog of 8 furniture items.
     * Items: chair, dining table, sofa, floor lamp, bookshelf, plant, rug, side table
     */
    val items: List<FurnitureItem> = listOf(
        createChair(),
        createDiningTable(),
        createSofa(),
        createFloorLamp(),
        createBookshelf(),
        createPlant(),
        createRug(),
        createSideTable()
    )
    
    /** Get item by ID */
    fun getItem(id: String): FurnitureItem? = items.find { it.model.id == id }
    
    /** Get all items in a category */
    fun getItemsInCategory(category: String): List<FurnitureItem> = 
        items.filter { it.category == category }
    
    private fun createChair(): FurnitureItem {
        val parts = listOf(
            PartSpec(
                id = "seat",
                primitive = Primitive.BOX,
                size = Vec3(45f, 5f, 45f),
                localPose = Pose3(Vec3(0f, 45f, 0f)),
                color = rgb(0x8B7355)
            ),
            PartSpec(
                id = "backrest",
                primitive = Primitive.BOX,
                size = Vec3(45f, 50f, 5f),
                localPose = Pose3(Vec3(0f, 72.5f, -20f)),
                color = rgb(0x8B7355)
            ),
            PartSpec(
                id = "leg_fl",
                primitive = Primitive.BOX,
                size = Vec3(5f, 45f, 5f),
                localPose = Pose3(Vec3(-18f, 22.5f, 18f)),
                color = rgb(0x6B5335)
            ),
            PartSpec(
                id = "leg_fr",
                primitive = Primitive.BOX,
                size = Vec3(5f, 45f, 5f),
                localPose = Pose3(Vec3(18f, 22.5f, 18f)),
                color = rgb(0x6B5335)
            ),
            PartSpec(
                id = "leg_bl",
                primitive = Primitive.BOX,
                size = Vec3(5f, 45f, 5f),
                localPose = Pose3(Vec3(-18f, 22.5f, -18f)),
                color = rgb(0x6B5335)
            ),
            PartSpec(
                id = "leg_br",
                primitive = Primitive.BOX,
                size = Vec3(5f, 45f, 5f),
                localPose = Pose3(Vec3(18f, 22.5f, -18f)),
                color = rgb(0x6B5335)
            )
        )
        
        val model = Model(id = "chair", parts = parts)
        val bounds = model.bounds()
        // Footprint based on actual bounds
        val footprint = Vec3(bounds.max.x - bounds.min.x, bounds.max.y, bounds.max.z - bounds.min.z)
        
        return FurnitureItem(
            model = model,
            name = "Chair",
            footprint = footprint,
            category = "Seating",
            colorSwatches = listOf(
                rgb(0x8B7355), rgb(0x654321), rgb(0xD2B48C),
                rgb(0x4A4A4A), rgb(0x2F4F4F), rgb(0x8B0000)
            )
        )
    }
    
    private fun createDiningTable(): FurnitureItem {
        val parts = listOf(
            PartSpec(
                id = "tabletop",
                primitive = Primitive.BOX,
                size = Vec3(150f, 5f, 90f),
                localPose = Pose3(Vec3(0f, 75f, 0f)),
                color = rgb(0x8B7355)
            ),
            PartSpec(
                id = "leg_1",
                primitive = Primitive.BOX,
                size = Vec3(8f, 70f, 8f),
                localPose = Pose3(Vec3(-65f, 35f, -35f)),
                color = rgb(0x6B5335)
            ),
            PartSpec(
                id = "leg_2",
                primitive = Primitive.BOX,
                size = Vec3(8f, 70f, 8f),
                localPose = Pose3(Vec3(65f, 35f, -35f)),
                color = rgb(0x6B5335)
            ),
            PartSpec(
                id = "leg_3",
                primitive = Primitive.BOX,
                size = Vec3(8f, 70f, 8f),
                localPose = Pose3(Vec3(-65f, 35f, 35f)),
                color = rgb(0x6B5335)
            ),
            PartSpec(
                id = "leg_4",
                primitive = Primitive.BOX,
                size = Vec3(8f, 70f, 8f),
                localPose = Pose3(Vec3(65f, 35f, 35f)),
                color = rgb(0x6B5335)
            )
        )
        
        val model = Model(id = "dining_table", parts = parts)
        val bounds = model.bounds()
        // Footprint based on actual bounds
        val footprint = Vec3(bounds.max.x - bounds.min.x, bounds.max.y, bounds.max.z - bounds.min.z)
        
        return FurnitureItem(
            model = model,
            name = "Dining Table",
            footprint = footprint,
            category = "Table",
            colorSwatches = listOf(
                rgb(0x8B7355), rgb(0x654321), rgb(0xD2B48C),
                rgb(0xFFFFFF), rgb(0x1C1C1C), rgb(0x800020)
            )
        )
    }
    
    private fun createSofa(): FurnitureItem {
        val parts = listOf(
            PartSpec(
                id = "base",
                primitive = Primitive.BOX,
                size = Vec3(200f, 40f, 85f),
                localPose = Pose3(Vec3(0f, 20f, 0f)),
                color = rgb(0x4A6FA5)
            ),
            PartSpec(
                id = "backrest",
                primitive = Primitive.BOX,
                size = Vec3(200f, 45f, 15f),
                localPose = Pose3(Vec3(0f, 62.5f, -35f)),
                color = rgb(0x4A6FA5)
            ),
            PartSpec(
                id = "armrest_left",
                primitive = Primitive.BOX,
                size = Vec3(15f, 35f, 85f),
                localPose = Pose3(Vec3(-92.5f, 57.5f, 0f)),
                color = rgb(0x3A5F95)
            ),
            PartSpec(
                id = "armrest_right",
                primitive = Primitive.BOX,
                size = Vec3(15f, 35f, 85f),
                localPose = Pose3(Vec3(92.5f, 57.5f, 0f)),
                color = rgb(0x3A5F95)
            ),
            PartSpec(
                id = "cushion_1",
                primitive = Primitive.BOX,
                size = Vec3(60f, 15f, 70f),
                localPose = Pose3(Vec3(-65f, 47.5f, 5f)),
                color = rgb(0x5A7FB5)
            ),
            PartSpec(
                id = "cushion_2",
                primitive = Primitive.BOX,
                size = Vec3(60f, 15f, 70f),
                localPose = Pose3(Vec3(0f, 47.5f, 5f)),
                color = rgb(0x5A7FB5)
            ),
            PartSpec(
                id = "cushion_3",
                primitive = Primitive.BOX,
                size = Vec3(60f, 15f, 70f),
                localPose = Pose3(Vec3(65f, 47.5f, 5f)),
                color = rgb(0x5A7FB5)
            )
        )
        
        val model = Model(id = "sofa", parts = parts)
        val bounds = model.bounds()
        // Footprint based on actual bounds
        val footprint = Vec3(bounds.max.x - bounds.min.x, bounds.max.y, bounds.max.z - bounds.min.z)
        
        return FurnitureItem(
            model = model,
            name = "Sofa",
            footprint = footprint,
            category = "Seating",
            colorSwatches = listOf(
                rgb(0x4A6FA5), rgb(0x8B4513), rgb(0x696969),
                rgb(0x2F4F4F), rgb(0xDAA520), rgb(0x8B0000)
            )
        )
    }
    
    private fun createFloorLamp(): FurnitureItem {
        val parts = listOf(
            PartSpec(
                id = "base",
                primitive = Primitive.CYLINDER,
                size = Vec3(30f, 2f, 30f),
                localPose = Pose3(Vec3(0f, 1f, 0f)),
                color = rgb(0x2F2F2F)
            ),
            PartSpec(
                id = "pole",
                primitive = Primitive.CYLINDER,
                size = Vec3(3f, 150f, 3f),
                localPose = Pose3(Vec3(0f, 77f, 0f)),
                color = rgb(0x4F4F4F)
            ),
            PartSpec(
                id = "shade",
                primitive = Primitive.CONE,
                size = Vec3(40f, 35f, 40f),
                localPose = Pose3(Vec3(0f, 167.5f, 0f)),
                color = rgb(0xFFF8DC),
                emissive = true
            )
        )
        
        val model = Model(id = "floor_lamp", parts = parts)
        val bounds = model.bounds()
        // Footprint based on actual bounds
        val footprint = Vec3(bounds.max.x - bounds.min.x, bounds.max.y, bounds.max.z - bounds.min.z)
        
        return FurnitureItem(
            model = model,
            name = "Floor Lamp",
            footprint = footprint,
            category = "Lighting",
            colorSwatches = listOf(
                rgb(0xFFF8DC), rgb(0xFFFFFF), rgb(0xF5DEB3),
                rgb(0x2F2F2F), rgb(0x4F4F4F), rgb(0x8B4513)
            )
        )
    }
    
    private fun createBookshelf(): FurnitureItem {
        val parts = listOf(
            PartSpec(
                id = "left_side",
                primitive = Primitive.BOX,
                size = Vec3(3f, 180f, 30f),
                localPose = Pose3(Vec3(-43.5f, 90f, 0f)),
                color = rgb(0x8B7355)
            ),
            PartSpec(
                id = "right_side",
                primitive = Primitive.BOX,
                size = Vec3(3f, 180f, 30f),
                localPose = Pose3(Vec3(43.5f, 90f, 0f)),
                color = rgb(0x8B7355)
            ),
            PartSpec(
                id = "shelf_1",
                primitive = Primitive.BOX,
                size = Vec3(84f, 3f, 30f),
                localPose = Pose3(Vec3(0f, 180f, 0f)),
                color = rgb(0x8B7355)
            ),
            PartSpec(
                id = "shelf_2",
                primitive = Primitive.BOX,
                size = Vec3(84f, 3f, 30f),
                localPose = Pose3(Vec3(0f, 135f, 0f)),
                color = rgb(0x8B7355)
            ),
            PartSpec(
                id = "shelf_3",
                primitive = Primitive.BOX,
                size = Vec3(84f, 3f, 30f),
                localPose = Pose3(Vec3(0f, 90f, 0f)),
                color = rgb(0x8B7355)
            ),
            PartSpec(
                id = "shelf_4",
                primitive = Primitive.BOX,
                size = Vec3(84f, 3f, 30f),
                localPose = Pose3(Vec3(0f, 45f, 0f)),
                color = rgb(0x8B7355)
            ),
            PartSpec(
                id = "shelf_5",
                primitive = Primitive.BOX,
                size = Vec3(84f, 3f, 30f),
                localPose = Pose3(Vec3(0f, 3f, 0f)),
                color = rgb(0x8B7355)
            )
        )
        
        val model = Model(id = "bookshelf", parts = parts)
        val bounds = model.bounds()
        // Footprint based on actual bounds
        val footprint = Vec3(bounds.max.x - bounds.min.x, bounds.max.y, bounds.max.z - bounds.min.z)
        
        return FurnitureItem(
            model = model,
            name = "Bookshelf",
            footprint = footprint,
            category = "Storage",
            colorSwatches = listOf(
                rgb(0x8B7355), rgb(0x654321), rgb(0xFFFFFF),
                rgb(0x1C1C1C), rgb(0x2F4F4F), rgb(0x8B0000)
            )
        )
    }
    
    private fun createPlant(): FurnitureItem {
        val parts = listOf(
            PartSpec(
                id = "pot",
                primitive = Primitive.CYLINDER,
                size = Vec3(25f, 30f, 25f),
                localPose = Pose3(Vec3(0f, 15f, 0f)),
                color = rgb(0x8B4513)
            ),
            PartSpec(
                id = "soil",
                primitive = Primitive.CYLINDER,
                size = Vec3(23f, 2f, 23f),
                localPose = Pose3(Vec3(0f, 29f, 0f)),
                color = rgb(0x3E2723)
            ),
            PartSpec(
                id = "trunk",
                primitive = Primitive.CYLINDER,
                size = Vec3(4f, 60f, 4f),
                localPose = Pose3(Vec3(0f, 60f, 0f)),
                color = rgb(0x654321)
            ),
            PartSpec(
                id = "foliage_1",
                primitive = Primitive.SPHERE,
                size = Vec3(20f, 20f, 20f),
                localPose = Pose3(Vec3(0f, 100f, 0f)),
                color = rgb(0x228B22)
            ),
            PartSpec(
                id = "foliage_2",
                primitive = Primitive.SPHERE,
                size = Vec3(18f, 18f, 18f),
                localPose = Pose3(Vec3(-8f, 95f, 6f)),
                color = rgb(0x1E7B1E)
            ),
            PartSpec(
                id = "foliage_3",
                primitive = Primitive.SPHERE,
                size = Vec3(18f, 18f, 18f),
                localPose = Pose3(Vec3(8f, 95f, -6f)),
                color = rgb(0x1E7B1E)
            )
        )
        
        val model = Model(id = "plant", parts = parts)
        val bounds = model.bounds()
        // Footprint based on actual bounds
        val footprint = Vec3(bounds.max.x - bounds.min.x, bounds.max.y, bounds.max.z - bounds.min.z)
        
        return FurnitureItem(
            model = model,
            name = "Plant",
            footprint = footprint,
            category = "Decor",
            colorSwatches = listOf(
                rgb(0x228B22), rgb(0x006400), rgb(0x32CD32),
                rgb(0x8B4513), rgb(0x808080), rgb(0xFFFFFF)
            )
        )
    }
    
    private fun createRug(): FurnitureItem {
        val parts = listOf(
            PartSpec(
                id = "rug",
                primitive = Primitive.BOX,
                size = Vec3(200f, 1f, 150f),
                localPose = Pose3(Vec3(0f, 0.5f, 0f)),
                color = rgb(0x8B0000)
            )
        )
        
        val model = Model(id = "rug", parts = parts)
        val bounds = model.bounds()
        // Footprint based on actual bounds
        val footprint = Vec3(bounds.max.x - bounds.min.x, bounds.max.y, bounds.max.z - bounds.min.z)
        
        return FurnitureItem(
            model = model,
            name = "Rug",
            footprint = footprint,
            category = "Decor",
            colorSwatches = listOf(
                rgb(0x8B0000), rgb(0x2F4F4F), rgb(0x696969),
                rgb(0xDAA520), rgb(0x4A6FA5), rgb(0x8B4513)
            )
        )
    }
    
    private fun createSideTable(): FurnitureItem {
        val parts = listOf(
            PartSpec(
                id = "tabletop",
                primitive = Primitive.CYLINDER,
                size = Vec3(50f, 3f, 50f),
                localPose = Pose3(Vec3(0f, 55f, 0f)),
                color = rgb(0x8B7355)
            ),
            PartSpec(
                id = "pole",
                primitive = Primitive.CYLINDER,
                size = Vec3(5f, 50f, 5f),
                localPose = Pose3(Vec3(0f, 30f, 0f)),
                color = rgb(0x6B5335)
            ),
            PartSpec(
                id = "base",
                primitive = Primitive.CYLINDER,
                size = Vec3(35f, 3f, 35f),
                localPose = Pose3(Vec3(0f, 1.5f, 0f)),
                color = rgb(0x6B5335)
            )
        )
        
        val model = Model(id = "side_table", parts = parts)
        val bounds = model.bounds()
        // Footprint based on actual bounds
        val footprint = Vec3(bounds.max.x - bounds.min.x, bounds.max.y, bounds.max.z - bounds.min.z)
        
        return FurnitureItem(
            model = model,
            name = "Side Table",
            footprint = footprint,
            category = "Table",
            colorSwatches = listOf(
                rgb(0x8B7355), rgb(0x654321), rgb(0xFFFFFF),
                rgb(0x1C1C1C), rgb(0x2F4F4F), rgb(0xDAA520)
            )
        )
    }
}

/**
 * A furniture item with its model, metadata, and color swatches.
 */
data class FurnitureItem(
    val model: Model,
    val name: String,
    val footprint: Vec3,
    val category: String,
    val colorSwatches: List<PartColor>
) {
    /**
     * Create a recolored version of this item by changing all parts tagged as "main".
     */
    fun withColor(color: PartColor): Model {
        val recoloredParts = model.parts.map { part ->
            if (part.id.contains("seat") || 
                part.id.contains("base") || 
                part.id.contains("backrest") ||
                part.id.contains("tabletop") ||
                part.id.contains("shade") ||
                part.id.contains("rug") ||
                (part.id.startsWith("shelf") && !part.id.contains("side"))) {
                part.copy(color = color)
            } else {
                part
            }
        }
        return model.copy(parts = recoloredParts)
    }
}