package com.ardemos.core.xr

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.ardemos.core.logic.Model
import com.ardemos.core.logic.PartSpec
import com.ardemos.core.logic.Pose3
import com.ardemos.core.logic.Ray
import com.ardemos.core.logic.Vec3
import com.ardemos.core.logic.compose
import com.ardemos.core.logic.inverse
import com.ardemos.core.logic.pickParts
import com.ardemos.core.logic.rotate
import com.ardemos.core.logic.transformPoint

/**
 * One model on the stage. Coordinates are **stage-local**: metres, Y up, origin on the surface the
 * stage sits on (the real table in AR, the virtual ground in Preview, the grabbed pad on XR).
 *
 * Animate parts by changing their localPose: the renderers reuse geometry when only poses change.
 */
data class PlacedModel(
    val key: String,
    val model: Model,
    val pose: Pose3 = Pose3(),
    val scale: Float = 1f,
    val visible: Boolean = true,
    /** Parts the app wants drawn highlighted (picked, hovered, risky...). */
    val highlightedParts: Set<String> = emptySet(),
    val highlightColor: Int = 0xFF7CF7FF.toInt(),
    /** False excludes it from picking, for decorative or ghost models. */
    val pickable: Boolean = true,
)

/** What a tap, pinch-select or gaze-select hit. Points are stage-local. */
data class StagePick(val modelKey: String, val partId: String, val point: Vec3)

enum class DragPhase { START, MOVE, END }

/**
 * A one-finger drag on the stage (or a pinch-drag on XR). [surfacePoint] is where the pointer ray
 * meets the stage ground plane (y = 0), in stage-local metres. [pick] is what was under the pointer
 * when the drag started, or null for empty ground.
 */
data class StageDrag(
    val phase: DragPhase,
    val pick: StagePick?,
    val surfacePoint: Vec3?,
    val deltaPx: androidx.compose.ui.geometry.Offset,
)

/** Two-finger twist and pinch, as deltas since the last event. */
data class StageTransform(val rotationDegrees: Float, val zoom: Float)

/** Where the stage is in its life cycle. Drives the onboarding coach marks. */
enum class StageStatus { STARTING, SCANNING, READY_TO_PLACE, PLACED, TRACKING_LOST, UNAVAILABLE }

/**
 * Hoisted stage state. Apps read [status] for coach marks, call [reset] to re-place, and read
 * [projector] to pin 2D labels to stage-local points.
 */
@Stable
class StageState {
    var status by mutableStateOf(StageStatus.STARTING)
        internal set

    /** Increments every rendered AR or Preview frame; read it to re-project labels. */
    var frame by mutableIntStateOf(0)
        internal set

    internal var resetRequests by mutableIntStateOf(0)

    var projector: StageProjector = StageProjector.NONE
        internal set

    /** Clears the anchor (AR) or recentres the pad (XR) so the user can place again. */
    fun reset() { resetRequests++ }
}

@Composable
fun rememberStageState(): StageState = remember { StageState() }

/** Projects stage-local points to screen pixels for label overlays. Null when off screen. */
fun interface StageProjector {
    fun project(stagePoint: Vec3): androidx.compose.ui.geometry.Offset?

    companion object {
        val NONE = StageProjector { null }
    }
}

/** Visual and interaction options for a stage. */
data class StageConfig(
    /** Stage-local point the Preview orbit camera looks at. */
    val previewTarget: Vec3 = Vec3(0f, 0.15f, 0f),
    val previewDistance: Float = 1.1f,
    val previewMinDistance: Float = 0.25f,
    val previewMaxDistance: Float = 8f,
    val previewPitchDegrees: Float = 28f,
    val previewYawDegrees: Float = 30f,
    /** Radius of the virtual ground disc in Preview. 0 hides it. */
    val groundRadius: Float = 0.6f,
    val groundColor: Int = 0xFF1B2333.toInt(),
    val groundRingColor: Int = 0xFF3A4A66.toInt(),
    /** Radius of the grabbable pad under the content on XR. */
    val xrPadRadius: Float = 0.25f,
    val xrPadColor: Int = 0x99BFEFFF.toInt(),
    /** Initial stage position on XR in activity space, relative to the recommended content box. */
    val xrOffset: Vec3 = Vec3(0f, -0.35f, -0.25f),
    /** Real surfaces the XR pad snaps onto when the user lets go of it. */
    val xrAnchorToTables: Boolean = true,
    val xrAnchorToFloors: Boolean = true,
    /**
     * When true, one-finger drags that start on a model are sent to onDrag instead of orbiting the
     * Preview camera. Two-finger gestures go to onTransform when one is supplied.
     */
    val dragModels: Boolean = false,
    /** With [dragModels], also send drags that start on empty space to onDrag (e.g. a turntable). */
    val dragEmptySpace: Boolean = false,
    /** Shows the AR plane visualiser while the stage is not yet placed. */
    val showPlanes: Boolean = true,
)

/** Shared maths for the renderers. */
internal object StageMath {
    /** World-space parts for picking: applies model pose and uniform scale. */
    fun worldParts(models: List<PlacedModel>): List<Triple<String, PartSpec, Pose3>> =
        models.filter { it.visible && it.pickable }.flatMap { pm ->
            pm.model.parts.map { part ->
                val scaledLocal = Pose3(part.localPose.translation * pm.scale, part.localPose.rotation)
                Triple(pm.key, part.copy(size = part.size * pm.scale), pm.pose.compose(scaledLocal))
            }
        }

    fun pick(models: List<PlacedModel>, ray: Ray): StagePick? {
        val parts = worldParts(models)
        if (parts.isEmpty()) return null
        // Keys can collide across models, so pick against unique synthetic ids.
        val indexed = parts.mapIndexed { i, (_, spec, pose) -> spec.copy(id = i.toString()) to pose }
        val hitId = pickParts(indexed, ray) ?: return null
        val (key, spec, pose) = parts[hitId.toInt()]
        // Approximate hit point: closest point on the ray to the part centre.
        val d = ray.direction.normalize()
        val t = (pose.translation - ray.origin).dot(d).coerceAtLeast(0f)
        return StagePick(key, spec.id, ray.origin + d * t)
    }

    /** Intersects a stage-local ray with the ground plane y = 0. */
    fun ground(ray: Ray): Vec3? {
        val d = ray.direction.normalize()
        if (kotlin.math.abs(d.y) < 1e-5f) return null
        val t = -ray.origin.y / d.y
        if (t < 0f) return null
        return ray.origin + d * t
    }

    fun toStage(stagePose: Pose3, worldRay: Ray): Ray {
        val inv = stagePose.inverse()
        return Ray(inv.transformPoint(worldRay.origin), inv.rotation.rotate(worldRay.direction))
    }
}
