package com.example.xrdesignstudio.ar

import android.content.Context
import android.opengl.Matrix
import com.google.ar.core.*
import com.google.ar.core.exceptions.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.nio.FloatBuffer
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Manages the ARCore session and provides AR functionality
 */
@Singleton
class ARSessionManager @Inject constructor(
    private val context: Context
) {
    private var session: Session? = null
    private var config: Config? = null
    
    private val _isSessionCreated = MutableStateFlow(false)
    val isSessionCreated: StateFlow<Boolean> = _isSessionCreated.asStateFlow()
    
    private val _trackedPlaneNodes = MutableStateFlow<Map<String, PlaneNode>>(emptyMap())
    val trackedPlaneNodes: StateFlow<Map<String, PlaneNode>> = _trackedPlaneNodes.asStateFlow()
    
    private val _hitTestResult = MutableStateFlow<HitResult?>(null)
    val hitTestResult: StateFlow<HitResult?> = _hitTestResult.asStateFlow()
    
    /**
     * Create and configure ARCore session
     */
    fun createSession(scope: CoroutineScope) {
        scope.launch(Dispatchers.IO) {
            try {
                config = Config().apply {
                    // Enable features
                    requiredUpdates.add(UpdateEvent.INSTALLED_APP_UPDATE_AVAILABLE)
                    
                    // Configure plane detection
                    planeFinderConfig = PlaneFinderConfig.Builder()
                        .setHorizontalPlaneFindingMode(PlaneFinderConfig.Mode.HORIZONTAL)
                        .setVerticalPlaneFindingMode(PlaneFinderConfig.Mode.DISABLED)
                        .build()
                    
                    // Configure instant placement
                    instantPlacementConfig = InstantPlacementConfig.Builder()
                        .enableDesktopVerticalMode(false)
                        .enableHorizontalMode(true)
                        .enableVerticalMode(false)
                        .build()
                    
                    // Depth configuration
                    depthMode = Depth.Mode.RAW
                    
                    session = Session(context, this)
                    _isSessionCreated.value = true
                }
            } catch (e: UnavailableReasonException) {
                // Handle ARCore not available
                e.printStackTrace()
            }
        }
    }
    
    /**
     * Resume AR session
     */
    fun resume() {
        session?.resume()
    }
    
    /**
     * Pause AR session
     */
    fun pause() {
        session?.pause()
    }
    
    /**
     * Resume AR session with specific config
     */
    fun resume(config: Config) {
        this.config = config
        session?.resume(config)
    }
    
    /**
     * Update AR session with current frame
     */
    fun update(): Frame? {
        return try {
            session?.update()
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }
    
    /**
     * Perform hit test to find placement locations
     */
    fun performHitTest(frame: Frame, screenCenter: FloatArray): HitResult? {
        val hitResult = frame.hitTest(screenCenter[0], screenCenter[1])
        
        return hitResult.firstOrNull { result ->
            result.isPoseInSemanticPoll &&
            result.trackable is Plane &&
            (result.trackable as Plane).isPoseInPolygon(result.hitPose)
        }
    }
    
    /**
     * Get camera image texture name
     */
    fun getCameraImageTextureName(): Int {
        return try {
            val cameraImage = session?.camera?.image
            cameraImage?.textureName ?: 0
        } catch (e: Exception) {
            0
        }
    }
    
    /**
     * Get view matrix from camera
     */
    fun getViewMatrix(): FloatArray {
        val camera = session?.camera
        if (camera != null) {
            val viewMatrix = FloatArray(16)
            Matrix.setLookAtM(
                viewMatrix, 0,
                camera.pose.tx, camera.pose.ty, camera.pose.tz,
                camera.pose.tx + camera.pose.forward.x,
                camera.pose.ty + camera.pose.forward.y,
                camera.pose.tz + camera.pose.forward.z,
                camera.pose.up.x, camera.pose.up.y, camera.pose.up.z
            )
            return viewMatrix
        }
        return FloatArray(16)
    }
    
    /**
     * Get projection matrix
     */
    fun getProjectionMatrix(zNear: Float = 0.1f, zFar: Float = 100.0f): FloatArray {
        val camera = session?.camera
        if (camera != null) {
            val projectionMatrix = FloatArray(16)
            Matrix.frustumM(
                projectionMatrix, 0,
                -camera.imageWidth / 2f, camera.imageWidth / 2f,
                -camera.imageHeight / 2f, camera.imageHeight / 2f,
                zNear, zFar
            )
            return projectionMatrix
        }
        return FloatArray(16)
    }
    
    /**
     * Clean up resources
     */
    fun cleanup() {
        session?.close()
        session = null
        _isSessionCreated.value = false
    }
}

/**
 * Represents a tracked plane node
 */
data class PlaneNode(
    val plane: Plane,
    val anchor: Anchor,
    val isVisible: Boolean = false
)