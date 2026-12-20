package com.example.corexr.ar

import com.google.ar.core.Frame
import com.google.ar.core.Pose
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Handles reticle-style hit testing for placing objects on detected planes.
 */
class PlacementController(private val arSession: SharedArSession) {

    private val _reticlePose = MutableStateFlow<Pose?>(null)
    val reticlePose: StateFlow<Pose?> = _reticlePose.asStateFlow()

    private val _canPlace = MutableStateFlow(false)
    val canPlace: StateFlow<Boolean> = _canPlace.asStateFlow()

    fun updateFromFrame(frame: Frame, screenX: Float, screenY: Float) {
        val hit = arSession.hitTest(screenX, screenY)
        if (hit != null) {
            _reticlePose.value = hit.hitPose
            _canPlace.value = true
        } else {
            _reticlePose.value = null
            _canPlace.value = false
        }
    }

    fun clear() {
        _reticlePose.value = null
        _canPlace.value = false
    }
}