package com.example.xrdesignstudio.models

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Represents a 3D design element that can be placed in AR space
 */
data class DesignElement(
    val id: String,
    val name: String,
    val modelPath: String,
    val scale: Float = 1.0f,
    val position: Array<Float> = arrayOf(0f, 0f, 0f),
    val rotation: Array<Float> = arrayOf(0f, 0f, 0f, 1f), // Quaternion
    val isSelected: Boolean = false
)

/**
 * Manages the state of the AR design scene
 */
@Stable
class SceneState {
    private val _designElements = MutableStateFlow<List<DesignElement>>(emptyList())
    val designElements: StateFlow<List<DesignElement>> = _designElements.asStateFlow()
    
    private val _selectedElement = MutableStateFlow<DesignElement?>(null)
    val selectedElement: StateFlow<DesignElement?> = _selectedElement.asStateFlow()
    
    private val _isTracking = MutableStateFlow(false)
    val isTracking: StateFlow<Boolean> = _isTracking.asStateFlow()
    
    private val _detectedPlanes = MutableStateFlow<List<Plane>>(emptyList())
    val detectedPlanes: StateFlow<List<Plane>> = _detectedPlanes.asStateFlow()
    
    fun addDesignElement(element: DesignElement) {
        _designElements.value = _designElements.value + element
    }
    
    fun removeDesignElement(id: String) {
        _designElements.value = _designElements.value.filter { it.id != id }
        if (_selectedElement.value?.id == id) {
            _selectedElement.value = null
        }
    }
    
    fun updateDesignElement(element: DesignElement) {
        _designElements.value = _designElements.value.map { 
            if (it.id == element.id) element else it 
        }
    }
    
    fun selectElement(element: DesignElement?) {
        _selectedElement.value = element
        // Update selected state
        _designElements.value = _designElements.value.map {
            it.copy(isSelected = it.id == element?.id)
        }
    }
    
    fun updateTrackingState(tracking: Boolean) {
        _isTracking.value = tracking
    }
    
    fun updateDetectedPlanes(planes: List<Plane>) {
        _detectedPlanes.value = planes
    }
    
    fun clearScene() {
        _designElements.value = emptyList()
        _selectedElement.value = null
    }
}

/**
 * Represents a detected horizontal plane in AR space
 */
data class Plane(
    val id: String,
    val center: Array<Float>,
    val extentX: Float,
    val extentZ: Float,
    val isHorizontal: Boolean
)