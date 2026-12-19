package com.example.xrdesignstudio.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.xrdesignstudio.ar.ARSessionManager
import com.example.xrdesignstudio.ar.HandTrackingManager
import com.example.xrdesignstudio.ar.ObjectPlacementManager
import com.example.xrdesignstudio.models.DesignElement
import com.example.xrdesignstudio.models.Plane
import com.example.xrdesignstudio.models.SceneState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * UI State for the XR Design Studio
 */
data class XRDesignStudioUiState(
    val isPlacementMode: Boolean = false,
    val canPlace: Boolean = false,
    val currentPlacementPose: Any? = null,
    val isHandTrackingEnabled: Boolean = false,
    val isTracking: Boolean = false,
    val detectedPlanesCount: Int = 0,
    val designElements: List<DesignElement> = emptyList(),
    val selectedElement: DesignElement? = null,
    val isLoading: Boolean = false,
    val error: String? = null
)

@HiltViewModel
class XRDesignStudioViewModel @Inject constructor(
    private val arSessionManager: ARSessionManager,
    private val objectPlacementManager: ObjectPlacementManager,
    private val handTrackingManager: HandTrackingManager,
    private val sceneState: SceneState
) : ViewModel() {
    
    private val _uiState = MutableStateFlow(XRDesignStudioUiState())
    val uiState: StateFlow<XRDesignStudioUiState> = _uiState.asStateFlow()
    
    init {
        observeState()
    }
    
    /**
     * Observe all state changes and update UI state
     */
    private fun observeState() {
        viewModelScope.launch {
            combine(
                objectPlacementManager.placementMode,
                objectPlacementManager.canPlace,
                objectPlacementManager.currentPlacementPose,
                handTrackingManager.isHandTrackingEnabled,
                sceneState.isTracking,
                sceneState.detectedPlanes,
                sceneState.designElements,
                sceneState.selectedElement
            ) { placementMode, canPlace, placementPose, handTracking, tracking, planes, elements, selected ->
                XRDesignStudioUiState(
                    isPlacementMode = placementMode,
                    canPlace = canPlace,
                    currentPlacementPose = placementPose,
                    isHandTrackingEnabled = handTracking,
                    isTracking = tracking,
                    detectedPlanesCount = planes.size,
                    designElements = elements,
                    selectedElement = selected
                )
            }.collect { newState ->
                _uiState.value = newState
            }
        }
    }
    
    /**
     * Toggle placement mode
     */
    fun togglePlacementMode() {
        if (_uiState.value.isPlacementMode) {
            objectPlacementManager.stopPlacementMode()
        } else {
            objectPlacementManager.startPlacementMode()
        }
    }
    
    /**
     * Place object at current position
     */
    fun placeObject(modelPath: String, objectId: String, objectName: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true)
            
            try {
                val result = objectPlacementManager.placeObject(modelPath, viewModelScope)
                
                if (result != null) {
                    val designElement = DesignElement(
                        id = objectId,
                        name = objectName,
                        modelPath = modelPath,
                        position = floatArrayOf(
                            result.pose.tx,
                            result.pose.ty,
                            result.pose.tz
                        )
                    )
                    
                    sceneState.addDesignElement(designElement)
                }
                
                _uiState.value = _uiState.value.copy(isLoading = false)
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    error = e.message
                )
            }
        }
    }
    
    /**
     * Select design element
     */
    fun selectElement(element: DesignElement?) {
        sceneState.selectElement(element)
    }
    
    /**
     * Delete selected element
     */
    fun deleteSelectedElement() {
        _uiState.value.selectedElement?.let { element ->
            sceneState.removeDesignElement(element.id)
        }
    }
    
    /**
     * Clear entire scene
     */
    fun clearScene() {
        sceneState.clearScene()
    }
    
    /**
     * Toggle hand tracking
     */
    fun toggleHandTracking() {
        if (_uiState.value.isHandTrackingEnabled) {
            handTrackingManager.disableHandTracking()
        } else {
            // Hand tracking will be enabled when AR session starts
            // This is handled in the AR viewport
        }
    }
    
    /**
     * Update AR session
     */
    fun updateARSession() {
        viewModelScope.launch {
            try {
                arSessionManager.update()?.let { frame ->
                    // Update tracking state
                    val camera = frame.camera
                    sceneState.updateTrackingState(
                        camera.trackingState == TrackingState.TRACKING
                    )
                    
                    // Update detected planes
                    val planes = frame.updatePlaneDetection().map { plane ->
                        Plane(
                            id = plane.semanticLabel ?: plane.toString(),
                            center = floatArrayOf(
                                plane.centerPose.tx,
                                plane.centerPose.ty,
                                plane.centerPose.tz
                            ),
                            extentX = plane.extentX,
                            extentZ = plane.extentZ,
                            isHorizontal = plane.isHorizontal
                        )
                    }
                    sceneState.updateDetectedPlanes(planes)
                    
                    // Update placement if in placement mode
                    if (_uiState.value.isPlacementMode) {
                        objectPlacementManager.updatePlacement(
                            frame,
                            screenX = 0.5f, // Center of screen
                            screenY = 0.5f
                        )
                    }
                }
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    error = e.message
                )
            }
        }
    }
    
    override fun onCleared() {
        super.onCleared()
        arSessionManager.cleanup()
        handTrackingManager.cleanup()
    }
}