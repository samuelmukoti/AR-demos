package com.example.designstudio

import androidx.lifecycle.ViewModel
import com.example.corexr.ar.PlacementController
import com.example.corexr.ar.SharedArSession
import com.example.corexr.placement.PlacedObject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class DesignStudioViewModel : ViewModel() {

    private val _placedObjects = MutableStateFlow<List<PlacedObject>>(emptyList())
    val placedObjects: StateFlow<List<PlacedObject>> = _placedObjects.asStateFlow()

    private val _selectedCatalogItem = MutableStateFlow(DEFAULT_CATALOG.first())
    val selectedCatalogItem: StateFlow<CatalogItem> = _selectedCatalogItem.asStateFlow()

    private val _selectedPlaced = MutableStateFlow<PlacedObject?>(null)
    val selectedPlaced: StateFlow<PlacedObject?> = _selectedPlaced.asStateFlow()

    fun selectCatalogItem(item: CatalogItem) {
        _selectedCatalogItem.value = item
    }

    fun placeAt(pose: com.google.ar.core.Pose) {
        val item = _selectedCatalogItem.value
        val obj = PlacedObject(
            id = "${item.id}_${System.currentTimeMillis()}",
            modelPath = item.modelPath,
            position = floatArrayOf(pose.tx(), pose.ty(), pose.tz()),
            rotationY = pose.getRotationEulerAngles()[1]
        )
        _placedObjects.value = _placedObjects.value + obj
        _selectedPlaced.value = obj
    }

    fun selectPlaced(obj: PlacedObject?) {
        _selectedPlaced.value = obj
    }

    fun rotateSelected(deltaDegrees: Float) {
        _selectedPlaced.value = _selectedPlaced.value?.let { sel ->
            val updated = sel.withRotationY(sel.rotationY + Math.toRadians(deltaDegrees).toFloat())
            _placedObjects.value = _placedObjects.value.map { if (it.id == updated.id) updated else it }
            updated
        }
    }

    fun scaleSelected(factor: Float) {
        _selectedPlaced.value = _selectedPlaced.value?.let { sel ->
            val updated = sel.withScale((sel.scale * factor).coerceIn(0.2f, 5f))
            _placedObjects.value = _placedObjects.value.map { if (it.id == updated.id) updated else it }
            updated
        }
    }

    fun deleteSelected() {
        _selectedPlaced.value?.let { sel ->
            _placedObjects.value = _placedObjects.value.filter { it.id != sel.id }
            _selectedPlaced.value = null
        }
    }

    fun clearAll() {
        _placedObjects.value = emptyList()
        _selectedPlaced.value = null
    }

    companion object {
        val DEFAULT_CATALOG = listOf(
            CatalogItem("chair", "Chair", "models/chair.glb", "🪑"),
            CatalogItem("table", "Table", "models/table.glb", "🛋"),
            CatalogItem("lamp", "Lamp", "models/lamp.glb", "💡"),
            CatalogItem("plant", "Plant", "models/plant.glb", "🪴"),
            CatalogItem("art", "Art Piece", "models/art.glb", "🖼")
        )
    }
}

data class CatalogItem(
    val id: String,
    val displayName: String,
    val modelPath: String,
    val emoji: String
)

private fun com.google.ar.core.Pose.getRotationEulerAngles(): FloatArray {
    val q = doubleArrayOf(0.0, 0.0, 0.0, 1.0)
    getRotationQuaternion(q)
    // Y-axis rotation extracted from quaternion (yaw)
    val sinYcosP = 2.0 * (q[3] * q[1] - q[2] * q[0])
    return floatArrayOf(
        0f,
        (kotlin.math.atan2(2.0 * (q[3] * q[1] + q[2] * q[0]), 1.0 - 2.0 * (q[1] * q[1] + q[0] * q[0]))).toFloat(),
        0f
    )
}