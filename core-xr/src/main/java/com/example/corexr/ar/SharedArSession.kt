package com.example.corexr.ar

import android.content.Context
import com.google.ar.core.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Shared ARCore session wrapper used by all demo apps.
 * Owns session lifecycle, frame updates, plane tracking and hit testing.
 */
class SharedArSession(private val context: Context) {

    private var session: Session? = null

    private val _trackingState = MutableStateFlow(TrackingState.PAUSED)
    val trackingState: StateFlow<TrackingState> = _trackingState.asStateFlow()

    private val _planes = MutableStateFlow<List<Plane>>(emptyList())
    val planes: StateFlow<List<Plane>> = _planes.asStateFlow()

    val isReady: Boolean get() = session != null

    fun createSession(): Result<Session> {
        return runCatching {
            val config = Config().apply {
                planeFinderConfig = PlaneFinderConfig.Builder()
                    .setHorizontalPlaneFindingMode(PlaneFinderConfig.Mode.HORIZONTAL)
                    .setVerticalPlaneFindingMode(PlaneFinderConfig.Mode.DISABLED)
                    .build()
                instantPlacementConfig = InstantPlacementConfig.Builder()
                    .enableHorizontalMode(true)
                    .enableVerticalMode(false)
                    .build()
            }
            session = Session(context, config).also { it.resume() }
        }
    }

    fun pause() = session?.pause()

    fun resume() = session?.resume()

    fun update(): Frame? {
        val frame = runCatching { session?.update() }.getOrNull() ?: return null
        _trackingState.value = frame.camera.trackingState
        _planes.value = frame.updatePlaneDetection().toList()
        return frame
    }

    fun hitTest(x: Float, y: Float): HitResult? =
        session?.let { s ->
            s.hitTest(x, y).firstOrNull { hit ->
                hit.trackable is Plane &&
                    (hit.trackable as Plane).isPoseInPolygon(hit.hitPose)
            }
        }

    fun createAnchor(pose: Pose, frame: Frame): Anchor? =
        runCatching { frame.createAnchor(pose, session!!) }.getOrNull()

    fun cameraPose(frame: Frame): Pose = frame.camera.pose

    fun close() {
        session?.close()
        session = null
    }
}