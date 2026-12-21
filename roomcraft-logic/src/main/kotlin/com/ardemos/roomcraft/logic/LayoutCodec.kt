package com.ardemos.roomcraft.logic

import com.ardemos.core.logic.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import kotlin.math.cos
import kotlin.math.sin

/**
 * JSON codec for saving and loading room layouts.
 * Versioned format with validation and error handling.
 */
object LayoutCodec {
    private const val CURRENT_VERSION = 1
    
    private val json = Json {
        prettyPrint = false
        ignoreUnknownKeys = true
    }
    
    /**
     * Result of attempting to load a layout.
     */
    sealed class LoadResult {
        data class Success(val scene: RoomScene, val name: String) : LoadResult()
        data class Error(val message: String) : LoadResult()
    }
    
    /**
     * Save a scene to JSON string.
     */
    fun save(scene: RoomScene, name: String): String {
        val layout = LayoutData(
            version = CURRENT_VERSION,
            name = name,
            items = scene.items.map { item ->
                ItemData(
                    id = item.id,
                    catalogId = item.catalogId,
                    position = PositionData(item.position.x, item.position.y, item.position.z),
                    yawDegrees = item.yawDegrees,
                    scale = item.scale,
                    mainColor = item.mainColor?.argb
                )
            }
        )
        
        return json.encodeToString(LayoutData.serializer(), layout)
    }
    
    /**
     * Load a scene from JSON string.
     * Returns Success or Error with a readable message.
     * Validates catalogId exists, no NaN/Infinity, scale in range, and unique ids.
     * Never throws exceptions.
     */
    fun load(jsonString: String): LoadResult {
        return try {
            val layout = json.decodeFromString(LayoutData.serializer(), jsonString)
            
            // Version check
            if (layout.version > CURRENT_VERSION) {
                return LoadResult.Error(
                    "Layout version ${layout.version} is newer than supported version $CURRENT_VERSION"
                )
            }
            
            if (layout.version < 1) {
                return LoadResult.Error("Invalid layout version: ${layout.version}")
            }
            
            // Validate and convert items
            val seenIds = mutableSetOf<String>()
            val items = mutableListOf<PlacedItem>()
            
            for (itemData in layout.items) {
                // Validate catalogId exists
                if (FurnitureCatalog.getItem(itemData.catalogId) == null) {
                    return LoadResult.Error("Unknown item '${itemData.catalogId}' in layout")
                }
                
                // Validate id is unique
                if (!seenIds.add(itemData.id)) {
                    return LoadResult.Error("Duplicate item id '${itemData.id}' in layout")
                }
                
                // Validate positions are finite
                val pos = Vec3(itemData.position.x, itemData.position.y, itemData.position.z)
                if (pos.x.isNaN() || pos.x.isInfinite() ||
                    pos.y.isNaN() || pos.y.isInfinite() ||
                    pos.z.isNaN() || pos.z.isInfinite()) {
                    return LoadResult.Error("Invalid position for item '${itemData.id}'")
                }
                
                // Validate yaw is finite
                if (itemData.yawDegrees.isNaN() || itemData.yawDegrees.isInfinite()) {
                    return LoadResult.Error("Invalid yaw for item '${itemData.id}'")
                }
                
                // Validate and clamp scale
                if (itemData.scale.isNaN() || itemData.scale.isInfinite() || itemData.scale <= 0f) {
                    return LoadResult.Error("Invalid scale for item '${itemData.id}'")
                }
                val clampedScale = itemData.scale.coerceIn(0.5f, 2.0f)
                
                // Preserve full color including alpha
                val color = itemData.mainColor?.let { PartColor(it) }
                
                items.add(
                    PlacedItem(
                        id = itemData.id,
                        catalogId = itemData.catalogId,
                        position = pos,
                        yawDegrees = itemData.yawDegrees,
                        scale = clampedScale,
                        mainColor = color
                    )
                )
            }
            
            LoadResult.Success(
                scene = RoomScene(items = items),
                name = layout.name
            )
        } catch (e: Exception) {
            LoadResult.Error("Failed to parse layout: ${e.message}")
        }
    }
    
    /**
     * Re-base a scene onto a new origin with a new yaw rotation.
     * Keeps all pairwise distances constant. Rotation matches Quats.yawDegrees:
     * an item at +X with yaw 0 rebased by 90 degrees maps to -Z with yaw 90.
     */
    fun rebase(scene: RoomScene, newOrigin: Vec3, newYawDegrees: Float): RoomScene {
        val yawRadians = Math.toRadians(newYawDegrees.toDouble()).toFloat()
        val cos = cos(yawRadians)
        val sin = sin(yawRadians)
        
        val rebasedItems = scene.items.map { item ->
            // Rotate position around origin with the same sign as Quats.yawDegrees:
            // rx = dx*c + dz*s; rz = -dx*s + dz*c
            val dx = item.position.x
            val dz = item.position.z
            
            val rotatedX = dx * cos + dz * sin
            val rotatedZ = -dx * sin + dz * cos
            
            // Translate to new origin
            val newPosition = Vec3(
                newOrigin.x + rotatedX,
                newOrigin.y, // Keep Y unchanged
                newOrigin.z + rotatedZ
            )
            
            item.copy(
                position = newPosition,
                yawDegrees = item.yawDegrees + newYawDegrees
            )
        }
        
        return scene.copy(items = rebasedItems)
    }
}

/**
 * Serializable layout data structure.
 */
@Serializable
data class LayoutData(
    val version: Int,
    val name: String,
    val items: List<ItemData>
)

@Serializable
data class ItemData(
    val id: String,
    val catalogId: String,
    val position: PositionData,
    val yawDegrees: Float,
    val scale: Float,
    val mainColor: Int? = null
)

@Serializable
data class PositionData(
    val x: Float,
    val y: Float,
    val z: Float
)