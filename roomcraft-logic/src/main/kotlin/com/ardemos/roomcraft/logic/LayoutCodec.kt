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
            
            // Convert back to scene
            val items = layout.items.map { itemData ->
                PlacedItem(
                    id = itemData.id,
                    catalogId = itemData.catalogId,
                    position = Vec3(itemData.position.x, itemData.position.y, itemData.position.z),
                    yawDegrees = itemData.yawDegrees,
                    scale = itemData.scale,
                    mainColor = itemData.mainColor?.let { rgb(it) }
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
     * Keeps all pairwise distances constant.
     */
    fun rebase(scene: RoomScene, newOrigin: Vec3, newYawDegrees: Float): RoomScene {
        val yawRadians = Math.toRadians(newYawDegrees.toDouble()).toFloat()
        val cos = cos(yawRadians)
        val sin = sin(yawRadians)
        
        val rebasedItems = scene.items.map { item ->
            // Rotate position around origin
            val dx = item.position.x
            val dz = item.position.z
            
            val rotatedX = dx * cos - dz * sin
            val rotatedZ = dx * sin + dz * cos
            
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