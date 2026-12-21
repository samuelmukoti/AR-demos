package com.ardemos.kitewake.render

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import com.ardemos.core.logic.Quats
import com.ardemos.core.logic.OnboardingEvent
import com.ardemos.core.logic.OnboardingStage
import com.ardemos.core.logic.OnboardingState
import com.ardemos.core.logic.reduce
import com.ardemos.kitewake.PauseReason
import com.ardemos.kitewake.RunController
import com.ardemos.kitewake.engine.StageScale
import com.google.ar.core.Anchor
import com.google.ar.core.Config
import com.google.ar.core.Frame
import com.google.ar.core.Plane
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.rememberARView
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader
import kotlin.math.atan2

/** Taps on the playfield are offered to the AR stage first while it is placing. */
class ArPlacement {
    var tap: ((Offset) -> Boolean)? = null
    var reset: (() -> Unit)? = null
}

/** Per-frame ARCore data kept outside snapshot state. */
private class ArHolder { var session: Session? = null; var frame: Frame? = null }

/**
 * Phone AR: scan, tap an upward table plane to anchor the course (its +Z facing you), then play.
 * The same node pool as Preview lives under one AnchorNode at 0.065 m per unit across and
 * 0.014 m per unit along the course. Tracking loss pauses the run; nothing is simulated unseen.
 * The camera pose and projection are left to ARCore.
 */
@Composable
fun ArStage(
    controller: RunController,
    modifier: Modifier,
    onStatus: (StageStatus) -> Unit,
    onUnavailable: () -> Unit,
    placement: ArPlacement,
    overlay: @Composable BoxScope.() -> Unit,
) {
    val engine = rememberEngine()
    val materialLoader = rememberMaterialLoader(engine)
    val view = rememberARView(engine)
    val pool = remember { PhonePool(StageScale.AR) }
    val materials = remember(materialLoader) { MaterialCache(materialLoader) }
    val holder = remember { ArHolder() }
    val driver = remember { Any() }
    var anchor by remember { mutableStateOf<Anchor?>(null) }
    var onboarding by remember { mutableStateOf(reduce(OnboardingState(), OnboardingEvent.PermissionGranted)) }
    val latestStatus by rememberUpdatedState(onStatus)
    val latestUnavailable by rememberUpdatedState(onUnavailable)

    fun event(e: OnboardingEvent) {
        val next = reduce(onboarding, e)
        if (next.stage == onboarding.stage) return
        onboarding = next
        latestStatus(
            when (next.stage) {
                OnboardingStage.SCANNING -> StageStatus.SCANNING
                OnboardingStage.READY_TO_PLACE -> StageStatus.PLACING
                OnboardingStage.PLACED -> StageStatus.READY
                OnboardingStage.TRACKING_LOST -> StageStatus.LOST
                else -> StageStatus.UNAVAILABLE
            },
        )
    }

    fun clearAnchor() {
        anchor?.let { a -> runCatching { a.detach() } }
        anchor = null
        pool.clear()
    }

    DisposableEffect(Unit) {
        latestStatus(StageStatus.SCANNING)
        placement.tap = { o ->
            if (anchor != null) false else {
                val f = holder.frame; val s = holder.session
                val a = if (f != null && s != null) placeAnchor(f, s, o) else null
                if (a != null) { anchor = a; event(OnboardingEvent.Placed) }
                a != null
            }
        }
        placement.reset = {
            controller.pause(PauseReason.PLACEMENT)
            clearAnchor()
            onboarding = reduce(OnboardingState(), OnboardingEvent.PermissionGranted)
            latestStatus(StageStatus.SCANNING)
        }
        onDispose {
            placement.tap = null; placement.reset = null
            controller.releaseDriver(driver)
            clearAnchor()
        }
    }

    Box(modifier) {
        ARSceneView(
            modifier = Modifier.fillMaxSize(),
            engine = engine,
            materialLoader = materialLoader,
            view = view,
            planeFindingMode = Config.PlaneFindingMode.HORIZONTAL,
            planeRenderer = anchor == null,
            depthMode = null,
            onSessionCreated = { holder.session = it },
            onSessionFailed = {
                latestStatus(StageStatus.UNAVAILABLE)
                controller.pause(PauseReason.MODE_CHANGE)
                latestUnavailable()
            },
            onSessionUpdated = { s, f ->
                holder.session = s; holder.frame = f
                val camTracking = f.camera.trackingState == TrackingState.TRACKING
                val a = anchor
                if (a == null) {
                    if (camTracking && hasTrackedPlane(s)) event(OnboardingEvent.SurfaceFound)
                } else {
                    val ok = camTracking && a.trackingState == TrackingState.TRACKING
                    if (!ok) {
                        if (onboarding.stage == OnboardingStage.PLACED) {
                            event(OnboardingEvent.TrackingLost)
                            controller.pause(PauseReason.TRACKING)
                        }
                    } else if (onboarding.stage == OnboardingStage.TRACKING_LOST) {
                        // Restored: back to placed with the same anchor; the player resumes.
                        onboarding = OnboardingState(OnboardingStage.PLACED, OnboardingState.COACH[OnboardingStage.PLACED]!!)
                        latestStatus(StageStatus.READY)
                    }
                }
                if (anchor != null) {
                    val t0 = System.nanoTime()
                    if (controller.onFrame(t0, driver)) {
                        pool.apply(controller.frame)
                        controller.reportWork(System.nanoTime() - t0, t0)
                    }
                }
            },
            onCameraPermissionStateChanged = { perm ->
                if (perm != null && perm.permanentlyDenied) {
                    latestStatus(StageStatus.UNAVAILABLE)
                    controller.pause(PauseReason.MODE_CHANGE)
                    latestUnavailable()
                }
            },
            onGestureListener = null,
        ) {
            anchor?.let { a ->
                AnchorNode(anchor = a) {
                    PoolNodes(pool, materials)
                }
            }
        }
        overlay()
    }
}

private fun hasTrackedPlane(session: Session?): Boolean = runCatching {
    session?.getAllTrackables(Plane::class.java)?.any { it.trackingState == TrackingState.TRACKING && it.subsumedBy == null && it.type == Plane.Type.HORIZONTAL_UPWARD_FACING } == true
}.getOrDefault(false)

/** Hit-tests an upward plane under [o] and anchors the course there, +Z yawed toward the camera. */
private fun placeAnchor(frame: Frame, session: Session, o: Offset): Anchor? = runCatching {
    val hit = frame.hitTest(o.x, o.y).firstOrNull { h ->
        val t = h.trackable
        t is Plane && t.isPoseInPolygon(h.hitPose) && t.type == Plane.Type.HORIZONTAL_UPWARD_FACING
    } ?: return@runCatching null
    val hp = hit.hitPose
    val cam = frame.camera.pose
    val yaw = atan2(cam.tx() - hp.tx(), cam.tz() - hp.tz())
    val q = Quats.yaw(yaw)
    session.createAnchor(com.google.ar.core.Pose(floatArrayOf(hp.tx(), hp.ty(), hp.tz()), floatArrayOf(q.x, q.y, q.z, q.w)))
}.getOrNull()
