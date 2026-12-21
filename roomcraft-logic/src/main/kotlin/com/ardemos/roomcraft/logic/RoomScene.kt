package com.ardemos.roomcraft.logic

import com.ardemos.core.logic.*
import kotlin.math.cos
import kotlin.math.sin

/**
 * Immutable scene state representing furniture placed in a room.
 */
data class RoomScene(
    val items: List<PlacedItem> = emptyList(),
    val selectedId: String? = null
)

/**
 * A furniture item placed in the scene with position, rotation, scale, and color.
 */
data class PlacedItem(
    val id: String,
    val catalogId: String,
    val position: Vec3,
    val yawDegrees: Float,
    val scale: Float = 1.0f,
    val mainColor: PartColor? = null
) {
    /**
     * Get the oriented bounding box (OBB) of this item's footprint in the XZ plane.
     */
    fun footprintOBB(): OBB {
        val item = FurnitureCatalog.getItem(catalogId) ?: return OBB(
            center = position,
            halfExtents = Vec3(0f, 0f, 0f),
            yawRadians = 0f
        )
        
        val halfWidth = item.footprint.x * 0.5f * scale
        val halfDepth = item.footprint.z * 0.5f * scale
        val yawRadians = Math.toRadians(yawDegrees.toDouble()).toFloat()
        
        return OBB(
            center = position,
            halfExtents = Vec3(halfWidth, 0f, halfDepth),
            yawRadians = yawRadians
        )
    }
}

/**
 * Oriented Bounding Box for overlap detection.
 */
data class OBB(
    val center: Vec3,
    val halfExtents: Vec3,
    val yawRadians: Float
) {
    /**
     * Get the four corners of this OBB in the XZ plane.
     * Rotation matches Quats.yawDegrees: yawDegrees(90).rotate(+X) = -Z.
     * Local corner (lx, lz) maps to world (cx + lx*c + lz*s, cz - lx*s + lz*c).
     */
    fun corners(): List<Vec2> {
        val cos = kotlin.math.cos(yawRadians)
        val sin = kotlin.math.sin(yawRadians)
        val hw = halfExtents.x
        val hd = halfExtents.z
        
        return listOf(
            Vec2(center.x + hw * cos + hd * sin, center.z - hw * sin + hd * cos),
            Vec2(center.x - hw * cos + hd * sin, center.z + hw * sin + hd * cos),
            Vec2(center.x - hw * cos - hd * sin, center.z + hw * sin - hd * cos),
            Vec2(center.x + hw * cos - hd * sin, center.z - hw * sin - hd * cos)
        )
    }
}

data class Vec2(val x: Float, val y: Float)

/**
 * Scene actions that can be applied via the reducer.
 */
sealed class SceneAction {
    data class Add(
        val catalogId: String,
        val position: Vec3,
        val yawDegrees: Float = 0f
    ) : SceneAction()
    
    data class Move(val itemId: String, val newPosition: Vec3) : SceneAction()
    
    data class Rotate(val itemId: String, val newYawDegrees: Float) : SceneAction()
    
    data class Scale(val itemId: String, val newScale: Float) : SceneAction()
    
    data class Recolour(val itemId: String, val color: PartColor) : SceneAction()
    
    data class Duplicate(val itemId: String) : SceneAction()
    
    data class Delete(val itemId: String) : SceneAction()
    
    data object ClearAll : SceneAction()
    
    data class Select(val itemId: String?) : SceneAction()
}

/**
 * Reducer for scene state.
 * Applies actions to produce new scene states with unique IDs and proper clamping.
 */
object RoomSceneReducer {
    
    /**
     * Apply an action to the scene and return the new scene.
     */
    fun reduce(scene: RoomScene, action: SceneAction): RoomScene {
        return when (action) {
            is SceneAction.Add -> addAction(scene, action)
            is SceneAction.Move -> moveAction(scene, action)
            is SceneAction.Rotate -> rotateAction(scene, action)
            is SceneAction.Scale -> scaleAction(scene, action)
            is SceneAction.Recolour -> recolourAction(scene, action)
            is SceneAction.Duplicate -> duplicateAction(scene, action)
            is SceneAction.Delete -> deleteAction(scene, action)
            is SceneAction.ClearAll -> clearAllAction(scene)
            is SceneAction.Select -> selectAction(scene, action)
        }
    }
    
    /**
     * Generate a unique id for a new item based on existing ids in the scene.
     * Handles loaded layouts where ids may not start from 1.
     */
    private fun nextItemId(scene: RoomScene): String {
        val maxId = scene.items
            .mapNotNull { item ->
                item.id.removePrefix("item_").toIntOrNull()
            }
            .maxOrNull() ?: 0
        return "item_${maxId + 1}"
    }
    
    private fun addAction(scene: RoomScene, action: SceneAction.Add): RoomScene {
        val id = nextItemId(scene)
        val item = PlacedItem(
            id = id,
            catalogId = action.catalogId,
            position = action.position,
            yawDegrees = action.yawDegrees,
            scale = 1.0f
        )
        return scene.copy(items = scene.items + item, selectedId = id)
    }
    
    private fun moveAction(scene: RoomScene, action: SceneAction.Move): RoomScene {
        return scene.copy(
            items = scene.items.map { item ->
                if (item.id == action.itemId) {
                    item.copy(position = action.newPosition)
                } else {
                    item
                }
            }
        )
    }
    
    private fun rotateAction(scene: RoomScene, action: SceneAction.Rotate): RoomScene {
        return scene.copy(
            items = scene.items.map { item ->
                if (item.id == action.itemId) {
                    item.copy(yawDegrees = action.newYawDegrees)
                } else {
                    item
                }
            }
        )
    }
    
    private fun scaleAction(scene: RoomScene, action: SceneAction.Scale): RoomScene {
        val clampedScale = action.newScale.coerceIn(0.5f, 2.0f)
        return scene.copy(
            items = scene.items.map { item ->
                if (item.id == action.itemId) {
                    item.copy(scale = clampedScale)
                } else {
                    item
                }
            }
        )
    }
    
    private fun recolourAction(scene: RoomScene, action: SceneAction.Recolour): RoomScene {
        return scene.copy(
            items = scene.items.map { item ->
                if (item.id == action.itemId) {
                    item.copy(mainColor = action.color)
                } else {
                    item
                }
            }
        )
    }
    
    private fun duplicateAction(scene: RoomScene, action: SceneAction.Duplicate): RoomScene {
        val source = scene.items.find { it.id == action.itemId } ?: return scene
        val id = nextItemId(scene)
        
        // Offset the duplicate along the item's local +X axis to avoid overlap
        val yawRadians = Math.toRadians(source.yawDegrees.toDouble()).toFloat()
        val cos = kotlin.math.cos(yawRadians)
        val sin = kotlin.math.sin(yawRadians)
        
        // Local +X offset of 0.5 m (50 cm) rotated by yaw
        val offsetMagnitude = 0.5f
        val offsetX = offsetMagnitude * cos
        val offsetZ = -offsetMagnitude * sin
        
        val duplicate = source.copy(
            id = id,
            position = source.position + Vec3(offsetX, 0f, offsetZ)
        )
        
        return scene.copy(items = scene.items + duplicate, selectedId = id)
    }
    
    private fun deleteAction(scene: RoomScene, action: SceneAction.Delete): RoomScene {
        val newItems = scene.items.filter { it.id != action.itemId }
        val newSelectedId = if (scene.selectedId == action.itemId) null else scene.selectedId
        return scene.copy(items = newItems, selectedId = newSelectedId)
    }
    
    private fun clearAllAction(scene: RoomScene): RoomScene {
        return scene.copy(items = emptyList(), selectedId = null)
    }
    
    private fun selectAction(scene: RoomScene, action: SceneAction.Select): RoomScene {
        return scene.copy(selectedId = action.itemId)
    }
}

/**
 * History tracker with undo/redo support (capped at 30 steps).
 */
class History(private val maxSize: Int = 30) {
    private val undoStack = mutableListOf<RoomScene>()
    private val redoStack = mutableListOf<RoomScene>()
    
    /**
     * Record a new scene state after an edit.
     * Clears the redo stack (new edit invalidates redo history).
     */
    fun record(scene: RoomScene) {
        undoStack.add(scene)
        if (undoStack.size > maxSize) {
            undoStack.removeAt(0)
        }
        redoStack.clear()
    }
    
    /**
     * Undo the last edit. Returns null if nothing to undo.
     */
    fun undo(currentScene: RoomScene): RoomScene? {
        if (undoStack.isEmpty()) return null
        val previous = undoStack.removeAt(undoStack.size - 1)
        redoStack.add(currentScene)
        return previous
    }
    
    /**
     * Redo the last undone edit. Returns null if nothing to redo.
     */
    fun redo(currentScene: RoomScene): RoomScene? {
        if (redoStack.isEmpty()) return null
        val next = redoStack.removeAt(redoStack.size - 1)
        undoStack.add(currentScene)
        return next
    }
    
    /**
     * Check if undo is available.
     */
    fun canUndo(): Boolean = undoStack.isNotEmpty()
    
    /**
     * Check if redo is available.
     */
    fun canRedo(): Boolean = redoStack.isNotEmpty()
    
    /**
     * Clear all history.
     */
    fun clear() {
        undoStack.clear()
        redoStack.clear()
    }
}