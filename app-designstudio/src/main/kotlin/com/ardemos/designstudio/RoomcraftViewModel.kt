package com.ardemos.designstudio

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ardemos.core.logic.Vec3
import com.ardemos.roomcraft.logic.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * ViewModel wrapping RoomScene, History, snapping, overlap detection, measuring and layout persistence.
 */
class RoomcraftViewModel(app: Application) : AndroidViewModel(app) {
    
    private val _scene = MutableStateFlow(RoomScene())
    val scene: StateFlow<RoomScene> = _scene.asStateFlow()
    
    private val _history = History(maxSize = 30)
    
    private val _selectedCatalogId = MutableStateFlow<String?>(null)
    val selectedCatalogId: StateFlow<String?> = _selectedCatalogId.asStateFlow()
    
    private val _measureMode = MutableStateFlow(false)
    val measureMode: StateFlow<Boolean> = _measureMode.asStateFlow()
    
    private val _measurePoints = MutableStateFlow<List<Vec3>>(emptyList())
    val measurePoints: StateFlow<List<Vec3>> = _measurePoints.asStateFlow()
    
    private val _snappingEnabled = MutableStateFlow(true)
    val snappingEnabled: StateFlow<Boolean> = _snappingEnabled.asStateFlow()
    
    private val _overlappingIds = MutableStateFlow<Set<String>>(emptySet())
    val overlappingIds: StateFlow<Set<String>> = _overlappingIds.asStateFlow()
    
    private val _layouts = MutableStateFlow<List<LayoutInfo>>(emptyList())
    val layouts: StateFlow<List<LayoutInfo>> = _layouts.asStateFlow()
    
    // Gesture tracking for M1: record one undo step per gesture, not per pointer event
    private var gestureSnapshot: RoomScene? = null
    
    private val layoutsDir: File by lazy {
        File(app.filesDir, "layouts").apply { mkdirs() }
    }
    
    init {
        refreshLayouts()
    }
    
    /**
     * Select an item from the catalog to place.
     */
    fun selectCatalogItem(catalogId: String?) {
        _selectedCatalogId.value = catalogId
    }
    
    /**
     * Place a furniture item at the given position.
     */
    fun placeItem(catalogId: String, position: Vec3, yawDegrees: Float = 0f) {
        viewModelScope.launch {
            val oldScene = _scene.value
            _history.record(oldScene)
            
            val action = SceneAction.Add(catalogId, position, yawDegrees)
            val newScene = RoomSceneReducer.reduce(oldScene, action)
            
            _scene.value = newScene
            _selectedCatalogId.value = null
            
            updateOverlapDetection()
        }
    }
    
    /**
     * Select an existing item in the scene.
     */
    fun selectItem(itemId: String?) {
        _scene.value = _scene.value.copy(selectedId = itemId)
    }
    
    /**
     * Move an item to a new position (with optional snapping).
     */
    fun moveItem(itemId: String, newPosition: Vec3) {
        viewModelScope.launch {
            val oldScene = _scene.value
            _history.record(oldScene)
            
            val snappedPos = Snapping.snapPosition(newPosition, _snappingEnabled.value)
            val action = SceneAction.Move(itemId, snappedPos)
            val newScene = RoomSceneReducer.reduce(oldScene, action)
            
            _scene.value = newScene
            updateOverlapDetection()
        }
    }
    
    /**
     * Rotate an item (with optional snapping).
     */
    fun rotateItem(itemId: String, newYawDegrees: Float) {
        viewModelScope.launch {
            val oldScene = _scene.value
            _history.record(oldScene)
            
            val snappedYaw = Snapping.snapYaw(newYawDegrees, _snappingEnabled.value)
            val action = SceneAction.Rotate(itemId, snappedYaw)
            val newScene = RoomSceneReducer.reduce(oldScene, action)
            
            _scene.value = newScene
            updateOverlapDetection()
        }
    }
    
    /**
     * Scale an item.
     */
    fun scaleItem(itemId: String, newScale: Float) {
        viewModelScope.launch {
            val oldScene = _scene.value
            _history.record(oldScene)
            
            val action = SceneAction.Scale(itemId, newScale)
            val newScene = RoomSceneReducer.reduce(oldScene, action)
            
            _scene.value = newScene
            updateOverlapDetection()
        }
    }
    
    /**
     * Recolour an item.
     */
    fun recolourItem(itemId: String, color: com.ardemos.core.logic.PartColor) {
        viewModelScope.launch {
            val oldScene = _scene.value
            _history.record(oldScene)
            
            val action = SceneAction.Recolour(itemId, color)
            val newScene = RoomSceneReducer.reduce(oldScene, action)
            
            _scene.value = newScene
        }
    }
    
    /**
     * Duplicate an item.
     */
    fun duplicateItem(itemId: String) {
        viewModelScope.launch {
            val oldScene = _scene.value
            _history.record(oldScene)
            
            val action = SceneAction.Duplicate(itemId)
            val newScene = RoomSceneReducer.reduce(oldScene, action)
            
            _scene.value = newScene
            updateOverlapDetection()
        }
    }
    
    /**
     * Delete an item.
     */
    fun deleteItem(itemId: String) {
        viewModelScope.launch {
            val oldScene = _scene.value
            _history.record(oldScene)
            
            val action = SceneAction.Delete(itemId)
            val newScene = RoomSceneReducer.reduce(oldScene, action)
            
            _scene.value = newScene
            updateOverlapDetection()
        }
    }
    
    /**
     * Clear all items.
     */
    fun clearAll() {
        viewModelScope.launch {
            val oldScene = _scene.value
            _history.record(oldScene)
            
            val action = SceneAction.ClearAll
            val newScene = RoomSceneReducer.reduce(oldScene, action)
            
            _scene.value = newScene
            updateOverlapDetection()
        }
    }
    
    /**
     * Undo the last edit.
     */
    fun undo() {
        val previous = _history.undo(_scene.value)
        if (previous != null) {
            _scene.value = previous
            updateOverlapDetection()
        }
    }
    
    /**
     * Redo the last undone edit.
     */
    fun redo() {
        val next = _history.redo(_scene.value)
        if (next != null) {
            _scene.value = next
            updateOverlapDetection()
        }
    }
    
    /**
     * Check if undo is available.
     */
    fun canUndo(): Boolean = _history.canUndo()
    
    /**
     * Check if redo is available.
     */
    fun canRedo(): Boolean = _history.canRedo()
    
    /**
     * Toggle snapping on/off.
     */
    fun toggleSnapping() {
        _snappingEnabled.value = !_snappingEnabled.value
    }
    
    /**
     * Toggle measure mode.
     */
    fun toggleMeasureMode() {
        _measureMode.value = !_measureMode.value
        if (!_measureMode.value) {
            _measurePoints.value = emptyList()
        }
    }
    
    /**
     * Add a point for measuring.
     */
    fun addMeasurePoint(point: Vec3) {
        val current = _measurePoints.value.toMutableList()
        current.add(point)
        if (current.size > 2) {
            current.clear()
            current.add(point)
        }
        _measurePoints.value = current
    }
    
    /**
     * Clear measure points.
     */
    fun clearMeasurePoints() {
        _measurePoints.value = emptyList()
    }
    
    /**
     * Load a starter layout.
     */
    fun loadStarterLayout(layoutName: String) {
        viewModelScope.launch {
            val oldScene = _scene.value
            _history.record(oldScene)
            
            val layout = StarterLayouts.all()[layoutName]?.invoke()
            if (layout != null) {
                _scene.value = layout
                updateOverlapDetection()
            }
        }
    }
    
    /**
     * Save the current scene as a layout.
     * Sanitizes file name and handles IO errors safely (B5).
     */
    fun saveLayout(name: String) {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val jsonString = LayoutCodec.save(_scene.value, name)
                    // Sanitize file name: replace unsafe chars, limit length
                    val safeName = name
                        .replace(Regex("[^A-Za-z0-9 _-]"), "_")
                        .take(60)
                        .ifBlank { "layout" }
                    val file = File(layoutsDir, "$safeName.json")
                    file.writeText(jsonString)
                }
                refreshLayouts()
            }.onFailure { error ->
                // In a real app, emit to a snackbar flow
                android.util.Log.e("RoomcraftVM", "Failed to save layout", error)
            }
        }
    }
    
    /**
     * Open a saved layout.
     */
    fun openLayout(fileName: String) {
        viewModelScope.launch {
            runCatching {
                val file = File(layoutsDir, fileName)
                if (!file.exists()) {
                    android.util.Log.w("RoomcraftVM", "Layout file not found: $fileName")
                    return@runCatching
                }
                
                val jsonString = withContext(Dispatchers.IO) {
                    file.readText()
                }
                
                when (val result = LayoutCodec.load(jsonString)) {
                    is LayoutCodec.LoadResult.Success -> {
                        _scene.value = result.scene
                        updateOverlapDetection()
                    }
                    is LayoutCodec.LoadResult.Error -> {
                        android.util.Log.e("RoomcraftVM", "Failed to load layout: ${result.message}")
                        // In a real app, emit to a snackbar flow
                    }
                }
            }.onFailure { error ->
                android.util.Log.e("RoomcraftVM", "Error opening layout", error)
            }
        }
    }
    
    /**
     * Delete a saved layout.
     */
    fun deleteLayout(fileName: String) {
        viewModelScope.launch {
            runCatching {
                val file = File(layoutsDir, fileName)
                if (file.exists()) {
                    withContext(Dispatchers.IO) {
                        file.delete()
                    }
                    refreshLayouts()
                }
            }.onFailure { error ->
                android.util.Log.e("RoomcraftVM", "Error deleting layout", error)
            }
        }
    }
    
    /**
     * Refresh the list of saved layouts.
     */
    fun refreshLayouts() {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val files = layoutsDir.listFiles { f -> f.extension == "json" } ?: emptyArray()
                    val infos = files.map { file ->
                        val content = file.readText()
                        val name = when (val result = LayoutCodec.load(content)) {
                            is LayoutCodec.LoadResult.Success -> result.name
                            is LayoutCodec.LoadResult.Error -> file.nameWithoutExtension
                        }
                        LayoutInfo(file.name, name, file.length())
                    }.sortedBy { it.name }
                    _layouts.value = infos
                }
            }.onFailure { error ->
                android.util.Log.e("RoomcraftVM", "Error refreshing layouts", error)
            }
        }
    }
    
    private fun updateOverlapDetection() {
        _overlappingIds.value = OverlapDetector.overlappingIds(_scene.value)
    }
    
    /**
     * Begin a gesture (drag, rotate, scale). Takes a snapshot for M1: one undo per gesture.
     */
    fun beginGesture() {
        gestureSnapshot = _scene.value
    }
    
    /**
     * Commit a gesture. Records one history entry if the scene changed.
     */
    fun commitGesture() {
        val snapshot = gestureSnapshot ?: return
        val currentScene = _scene.value
        if (snapshot != currentScene) {
            _history.record(snapshot)
        }
        gestureSnapshot = null
    }
    
    /**
     * Move an item with gesture support (no history record, caller handles via begin/commit).
     */
    fun moveItemInGesture(itemId: String, newPosition: Vec3) {
        val oldScene = _scene.value
        val snappedPos = Snapping.snapPosition(newPosition, _snappingEnabled.value)
        val action = SceneAction.Move(itemId, snappedPos)
        val newScene = RoomSceneReducer.reduce(oldScene, action)
        _scene.value = newScene
        updateOverlapDetection()
    }
    
    /**
     * Rotate an item with gesture support (no history record, caller handles via begin/commit).
     */
    fun rotateItemInGesture(itemId: String, newYawDegrees: Float) {
        val oldScene = _scene.value
        val snappedYaw = Snapping.snapYaw(newYawDegrees, _snappingEnabled.value)
        val action = SceneAction.Rotate(itemId, snappedYaw)
        val newScene = RoomSceneReducer.reduce(oldScene, action)
        _scene.value = newScene
        updateOverlapDetection()
    }
    
    /**
     * Scale an item with gesture support (no history record, caller handles via begin/commit).
     */
    fun scaleItemInGesture(itemId: String, newScale: Float) {
        val oldScene = _scene.value
        val action = SceneAction.Scale(itemId, newScale)
        val newScene = RoomSceneReducer.reduce(oldScene, action)
        _scene.value = newScene
        updateOverlapDetection()
    }
}

data class LayoutInfo(
    val fileName: String,
    val name: String,
    val size: Long
)