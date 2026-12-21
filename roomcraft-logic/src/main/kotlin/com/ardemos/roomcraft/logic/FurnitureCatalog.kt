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
                size = Vec3(0.45f, 0.05f, 0.45f),
                localPose = Pose3(Vec3(0f, 0.45f, 0f)),
                color = rgb(0x8B7355)
            ),
            PartSpec(
                id = "backrest",
                primitive = Primitive.BOX,
                size = Vec3(0.45f, 0.5f, 0.05f),
                localPose = Pose3(Vec3(0f, 0.725f, -0.2f)),
                color = rgb(0x8B7355)
            ),
            PartSpec(
                id = "leg_fl",
                primitive = Primitive.BOX,
                size = Vec3(0.05f, 0.45f, 0.05f),
                localPose = Pose3(Vec3(-0.18f, 0.225f, 0.18f)),
                color = rgb(0x6B5335)
            ),
            PartSpec(
                id = "leg_fr",
                primitive = Primitive.BOX,
                size = Vec3(0.05f, 0.45f, 0.05f),
                localPose = Pose3(Vec3(0.18f, 0.225f, 0.18f)),
                color = rgb(0x6B5335)
            ),
            PartSpec(
                id = "leg_bl",
                primitive = Primitive.BOX,
                size = Vec3(0.05f, 0.45f, 0.05f),
                localPose = Pose3(Vec3(-0.18f, 0.225f, -0.18f)),
                color = rgb(0x6B5335)
            ),
            PartSpec(
                id = "leg_br",
                primitive = Primitive.BOX,
                size = Vec3(0.05f, 0.45f, 0.05f),
                localPose = Pose3(Vec3(0.18f, 0.225f, -0.18f)),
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
                size = Vec3(1.5f, 0.05f, 0.9f),
                localPose = Pose3(Vec3(0f, 0.75f, 0f)),
                color = rgb(0x8B7355)
            ),
            PartSpec(
                id = "leg_1",
                primitive = Primitive.BOX,
                size = Vec3(0.08f, 0.7f, 0.08f),
                localPose = Pose3(Vec3(-0.65f, 0.35f, -0.35f)),
                color = rgb(0x6B5335)
            ),
            PartSpec(
                id = "leg_2",
                primitive = Primitive.BOX,
                size = Vec3(0.08f, 0.7f, 0.08f),
                localPose = Pose3(Vec3(0.65f, 0.35f, -0.35f)),
                color = rgb(0x6B5335)
            ),
            PartSpec(
                id = "leg_3",
                primitive = Primitive.BOX,
                size = Vec3(0.08f, 0.7f, 0.08f),
                localPose = Pose3(Vec3(-0.65f, 0.35f, 0.35f)),
                color = rgb(0x6B5335)
            ),
            PartSpec(
                id = "leg_4",
                primitive = Primitive.BOX,
                size = Vec3(0.08f, 0.7f, 0.08f),
                localPose = Pose3(Vec3(0.65f, 0.35f, 0.35f)),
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
                size = Vec3(2.0f, 0.4f, 0.85f),
                localPose = Pose3(Vec3(0f, 0.2f, 0f)),
                color = rgb(0x4A6FA5)
            ),
            PartSpec(
                id = "backrest",
                primitive = Primitive.BOX,
                size = Vec3(2.0f, 0.45f, 0.15f),
                localPose = Pose3(Vec3(0f, 0.625f, -0.35f)),
                color = rgb(0x4A6FA5)
            ),
            PartSpec(
                id = "armrest_left",
                primitive = Primitive.BOX,
                size = Vec3(0.15f, 0.35f, 0.85f),
                localPose = Pose3(Vec3(-0.925f, 0.575f, 0f)),
                color = rgb(0x3A5F95)
            ),
            PartSpec(
                id = "armrest_right",
                primitive = Primitive.BOX,
                size = Vec3(0.15f, 0.35f, 0.85f),
                localPose = Pose3(Vec3(0.925f, 0.575f, 0f)),
                color = rgb(0x3A5F95)
            ),
            PartSpec(
                id = "cushion_1",
                primitive = Primitive.BOX,
                size = Vec3(0.6f, 0.15f, 0.7f),
                localPose = Pose3(Vec3(-0.65f, 0.475f, 0.05f)),
                color = rgb(0x5A7FB5)
            ),
            PartSpec(
                id = "cushion_2",
                primitive = Primitive.BOX,
                size = Vec3(0.6f, 0.15f, 0.7f),
                localPose = Pose3(Vec3(0f, 0.475f, 0.05f)),
                color = rgb(0x5A7FB5)
            ),
            PartSpec(
                id = "cushion_3",
                primitive = Primitive.BOX,
                size = Vec3(0.6f, 0.15f, 0.7f),
                localPose = Pose3(Vec3(0.65f, 0.475f, 0.05f)),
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
                size = Vec3(0.3f, 0.02f, 0.3f),
                localPose = Pose3(Vec3(0f, 0.01f, 0f)),
                color = rgb(0x2F2F2F)
            ),
            PartSpec(
                id = "pole",
                primitive = Primitive.CYLINDER,
                size = Vec3(0.03f, 1.5f, 0.03f),
                localPose = Pose3(Vec3(0f, 0.77f, 0f)),
                color = rgb(0x4F4F4F)
            ),
            PartSpec(
                id = "shade",
                primitive = Primitive.CONE,
                size = Vec3(0.4f, 0.35f, 0.4f),
                localPose = Pose3(Vec3(0f, 1.675f, 0f)),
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
                size = Vec3(0.03f, 1.8f, 0.3f),
                localPose = Pose3(Vec3(-0.435f, 0.9f, 0f)),
                color = rgb(0x8B7355)
            ),
            PartSpec(
                id = "right_side",
                primitive = Primitive.BOX,
                size = Vec3(0.03f, 1.8f, 0.3f),
                localPose = Pose3(Vec3(0.435f, 0.9f, 0f)),
                color = rgb(0x8B7355)
            ),
            PartSpec(
                id = "shelf_1",
                primitive = Primitive.BOX,
                size = Vec3(0.84f, 0.03f, 0.3f),
                localPose = Pose3(Vec3(0f, 1.8f, 0f)),
                color = rgb(0x8B7355)
            ),
            PartSpec(
                id = "shelf_2",
                primitive = Primitive.BOX,
                size = Vec3(0.84f, 0.03f, 0.3f),
                localPose = Pose3(Vec3(0f, 1.35f, 0f)),
                color = rgb(0x8B7355)
            ),
            PartSpec(
                id = "shelf_3",
                primitive = Primitive.BOX,
                size = Vec3(0.84f, 0.03f, 0.3f),
                localPose = Pose3(Vec3(0f, 0.9f, 0f)),
                color = rgb(0x8B7355)
            ),
            PartSpec(
                id = "shelf_4",
                primitive = Primitive.BOX,
                size = Vec3(0.84f, 0.03f, 0.3f),
                localPose = Pose3(Vec3(0f, 0.45f, 0f)),
                color = rgb(0x8B7355)
            ),
            PartSpec(
                id = "shelf_5",
                primitive = Primitive.BOX,
                size = Vec3(0.84f, 0.03f, 0.3f),
                localPose = Pose3(Vec3(0f, 0.03f, 0f)),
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
                size = Vec3(0.25f, 0.3f, 0.25f),
                localPose = Pose3(Vec3(0f, 0.15f, 0f)),
                color = rgb(0x8B4513)
            ),
            PartSpec(
                id = "soil",
                primitive = Primitive.CYLINDER,
                size = Vec3(0.23f, 0.02f, 0.23f),
                localPose = Pose3(Vec3(0f, 0.29f, 0f)),
                color = rgb(0x3E2723)
            ),
            PartSpec(
                id = "trunk",
                primitive = Primitive.CYLINDER,
                size = Vec3(0.04f, 0.6f, 0.04f),
                localPose = Pose3(Vec3(0f, 0.6f, 0f)),
                color = rgb(0x654321)
            ),
            PartSpec(
                id = "foliage_1",
                primitive = Primitive.SPHERE,
                size = Vec3(0.2f, 0.2f, 0.2f),
                localPose = Pose3(Vec3(0f, 1.0f, 0f)),
                color = rgb(0x228B22)
            ),
            PartSpec(
                id = "foliage_2",
                primitive = Primitive.SPHERE,
                size = Vec3(0.18f, 0.18f, 0.18f),
                localPose = Pose3(Vec3(-0.08f, 0.95f, 0.06f)),
                color = rgb(0x1E7B1E)
            ),
            PartSpec(
                id = "foliage_3",
                primitive = Primitive.SPHERE,
                size = Vec3(0.18f, 0.18f, 0.18f),
                localPose = Pose3(Vec3(0.08f, 0.95f, -0.06f)),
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
                size = Vec3(2.0f, 0.01f, 1.5f),
                localPose = Pose3(Vec3(0f, 0.005f, 0f)),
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
                size = Vec3(0.5f, 0.03f, 0.5f),
                localPose = Pose3(Vec3(0f, 0.55f, 0f)),
                color = rgb(0x8B7355)
            ),
            PartSpec(
                id = "pole",
                primitive = Primitive.CYLINDER,
                size = Vec3(0.05f, 0.5f, 0.05f),
                localPose = Pose3(Vec3(0f, 0.3f, 0f)),
                color = rgb(0x6B5335)
            ),
            PartSpec(
                id = "base",
                primitive = Primitive.CYLINDER,
                size = Vec3(0.35f, 0.03f, 0.35f),
                localPose = Pose3(Vec3(0f, 0.015f, 0f)),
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
     * Create a recolored version of this item by changing all "main" parts.
     * Includes: seat, base, backrest, tabletop, shade, rug, pot, shelves (but not bookshelf sides).
     */
    fun withColor(color: PartColor): Model {
        val recoloredParts = model.parts.map { part ->
            if (part.id.contains("seat") || 
                part.id.contains("base") || 
                part.id.contains("backrest") ||
                part.id.contains("tabletop") ||
                part.id.contains("shade") ||
                part.id.contains("rug") ||
                part.id.contains("pot") ||
                (part.id.startsWith("shelf") && !part.id.contains("side"))) {
                part.copy(color = color)
            } else {
                part
            }
        }
        return model.copy(parts = recoloredParts)
    }
}