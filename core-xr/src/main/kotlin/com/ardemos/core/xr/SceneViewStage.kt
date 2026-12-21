package com.ardemos.core.xr

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalViewConfiguration
import com.ardemos.core.logic.PartSpec
import com.ardemos.core.logic.Pose3
import com.ardemos.core.logic.Primitive
import com.ardemos.core.logic.Quat
import com.ardemos.core.logic.Quats
import com.ardemos.core.logic.Ray
import com.ardemos.core.logic.Vec3
import com.ardemos.core.logic.transformPoint
import com.google.android.filament.MaterialInstance
import com.google.ar.core.Anchor
import com.google.ar.core.Config
import com.google.ar.core.Frame
import com.google.ar.core.Plane
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import dev.romainguy.kotlin.math.Float3
import io.github.sceneview.SceneScope
import io.github.sceneview.SceneView
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.math.Position
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Size
import io.github.sceneview.math.toRotation
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberARView
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironment
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberView
import io.github.sceneview.SurfaceType
import io.github.sceneview.FrameRatePolicy
import io.github.sceneview.utils.screenToRay
import io.github.sceneview.utils.worldToScreen
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import dev.romainguy.kotlin.math.Quaternion as KQuat

/* ---------------------------------------------------------------------------------------------
 * Shared part rendering for SceneView (AR and Preview).
 * ------------------------------------------------------------------------------------------- */

private fun Quat.toK() = KQuat(x, y, z, w)
private fun Vec3.toF3() = Float3(x, y, z)

private class MaterialCache(private val loader: MaterialLoader) {
    private val cache = HashMap<Long, MaterialInstance>()
    fun get(argb: Int, emissive: Boolean): MaterialInstance =
        cache.getOrPut((argb.toLong() and 0xFFFFFFFFL) or (if (emissive) 1L shl 40 else 0L)) {
            if (emissive) loader.createUnlitColorInstance(argb)
            else loader.createColorInstance(Color(argb), metallic = 0f, roughness = 0.55f, reflectance = 0.4f)
        }
}

@Composable
private fun SceneScope.PartNode(part: PartSpec, color: Int, emissive: Boolean, materials: MaterialCache) {
    val mat = materials.get(color, emissive)
    val pos = part.localPose.translation.toF3()
    val rot = part.localPose.rotation.toK().toRotation()
    val s = part.size
    when (part.primitive) {
        Primitive.BOX -> CubeNode(size = Size(s.x, s.y, s.z), center = Position(0f), materialInstance = mat, position = pos, rotation = rot)
        Primitive.CYLINDER -> CylinderNode(
            radius = 0.5f, height = 1f, center = Position(0f), sideCount = 32, materialInstance = mat,
            position = pos, rotation = rot, scale = Scale(s.x, s.y, s.z),
        )
        Primitive.CONE -> ConeNode(
            radius = 0.5f, height = 1f, center = Position(0f), sideCount = 32, materialInstance = mat,
            position = pos, rotation = rot, scale = Scale(s.x, s.y, s.z),
        )
        Primitive.SPHERE -> SphereNode(
            radius = 0.5f, center = Position(0f), materialInstance = mat,
            position = pos, rotation = rot, scale = Scale(s.x, s.y, s.z),
        )
    }
}

@Composable
private fun SceneScope.Models(models: List<PlacedModel>, materials: MaterialCache) {
    for (pm in models) key(pm.key) {
        if (pm.visible) {
            Node(position = pm.pose.translation.toF3(), rotation = pm.pose.rotation.toK().toRotation(), scale = Scale(pm.scale)) {
                for (part in pm.model.parts) key(part.id) {
                    val hl = part.id in pm.highlightedParts
                    PartNode(part, if (hl) pm.highlightColor else part.color.argb, part.emissive || hl, materials)
                }
            }
        }
    }
}

/* ---------------------------------------------------------------------------------------------
 * Gestures: one handler shared by AR and Preview. It turns raw pointers into tap / drag /
 * transform callbacks with stage-local rays, so apps never see screen maths.
 * ------------------------------------------------------------------------------------------- */

internal class StageCallbacks(
    val onPick: (StagePick) -> Unit,
    val onSurfaceTap: (Vec3) -> Unit,
    val onDrag: ((StageDrag) -> Unit)?,
    val onTransform: ((StageTransform) -> Unit)?,
)

private suspend fun PointerInputScope.stageGestures(
    touchSlop: Float,
    rayAt: (Offset) -> Ray?,
    models: () -> List<PlacedModel>,
    config: () -> StageConfig,
    callbacks: () -> StageCallbacks,
    onTap: (Offset) -> Unit,
    orbit: (pan: Offset, zoom: Float, twist: Float) -> Unit,
) = awaitEachGesture {
    // requireUnconsumed: taps on overlay buttons never reach the stage.
    val down = awaitFirstDown(requireUnconsumed = true)
    val startRay = rayAt(down.position)
    val startPick = startRay?.let { StageMath.pick(models(), it) }
    val modelDrag = config().dragModels && callbacks().onDrag != null && (startPick != null || config().dragEmptySpace)
    var moved = 0f
    var dragging = false
    var multi = false
    while (true) {
        val event = awaitPointerEvent()
        val pressed = event.changes.filter { it.pressed }
        if (pressed.isEmpty()) {
            if (dragging && modelDrag) {
                val p = event.changes.first().position
                callbacks().onDrag?.invoke(StageDrag(DragPhase.END, startPick, rayAt(p)?.let(StageMath::ground), Offset.Zero))
            } else if (!multi && moved < touchSlop && event.changes.none { it.isConsumed }) onTap(down.position)
            break
        }
        if (pressed.size >= 2) {
            if (dragging && modelDrag && !multi) {
                callbacks().onDrag?.invoke(StageDrag(DragPhase.END, startPick, null, Offset.Zero))
            }
            multi = true
            val zoom = event.calculateZoom(); val twist = event.calculateRotation(); val pan = event.calculatePan()
            val t = callbacks().onTransform
            if (t != null && config().dragModels) t(StageTransform(twist, zoom)) else orbit(pan, zoom, twist)
            event.changes.forEach { if (it.positionChanged()) it.consume() }
            continue
        }
        if (multi) continue // ignore the tail of a two-finger gesture
        val change = pressed.first()
        val delta = change.position - change.previousPosition
        moved += delta.getDistance()
        if (moved < touchSlop) continue
        if (modelDrag) {
            val phase = if (!dragging) DragPhase.START else DragPhase.MOVE
            dragging = true
            callbacks().onDrag?.invoke(StageDrag(phase, startPick, rayAt(change.position)?.let(StageMath::ground), delta))
        } else {
            dragging = true
            orbit(delta, 1f, 0f)
        }
        change.consume()
    }
}

/* ---------------------------------------------------------------------------------------------
 * Preview: virtual ground, orbit camera, studio backdrop.
 * ------------------------------------------------------------------------------------------- */

private class OrbitCamera(var yaw: Float, var pitch: Float, var distance: Float)

@Composable
internal fun PreviewStage(
    models: List<PlacedModel>,
    config: StageConfig,
    state: StageState,
    callbacks: StageCallbacks,
    modifier: Modifier,
    overlay: @Composable BoxScope.() -> Unit,
) {
    val engine = rememberEngine()
    val materialLoader = rememberMaterialLoader(engine)
    val view = rememberView(engine)
    val cameraNode = rememberCameraNode(engine)
    val materials = remember(materialLoader) { MaterialCache(materialLoader) }
    val palette = Suite.palette
    fun rad(d: Float) = Math.toRadians(d.toDouble()).toFloat()
    val orbitCam = remember { OrbitCamera(rad(config.previewYawDegrees), rad(config.previewPitchDegrees), config.previewDistance) }
    val latestConfig by rememberUpdatedState(config)
    // The camera is driven imperatively, so gestures move it immediately without recomposition.
    fun applyCamera() {
        val t = latestConfig.previewTarget
        val eye = Vec3(
            t.x + orbitCam.distance * cos(orbitCam.pitch) * sin(orbitCam.yaw),
            t.y + orbitCam.distance * sin(orbitCam.pitch),
            t.z + orbitCam.distance * cos(orbitCam.pitch) * cos(orbitCam.yaw),
        )
        cameraNode.position = eye.toF3()
        cameraNode.lookAt(t.toF3())
    }
    LaunchedEffect(state.resetRequests, config.previewTarget, config.previewDistance) {
        if (state.resetRequests > 0 || orbitCam.distance != config.previewDistance) {
            orbitCam.yaw = rad(config.previewYawDegrees); orbitCam.pitch = rad(config.previewPitchDegrees)
            orbitCam.distance = config.previewDistance
        }
        applyCamera()
    }
    DisposableEffect(view) {
        state.status = StageStatus.PLACED
        state.projector = StageProjector { p -> view.worldToScreen(p.toF3())?.let { Offset(it.x, it.y) } }
        onDispose { state.projector = StageProjector.NONE }
    }
    val latestModels by rememberUpdatedState(models)
    val latestCallbacks by rememberUpdatedState(callbacks)
    val slop = LocalViewConfiguration.current.touchSlop
    val rayAt: (Offset) -> Ray? = { o ->
        view.screenToRay(o.x, o.y)?.let { r ->
            val a = r.origin; val d = r.direction
            Ray(Vec3(a.x, a.y, a.z), Vec3(d.x, d.y, d.z))
        }
    }
    val backdrop = if (palette.isOpticalSeeThrough) Brush.radialGradient(listOf(Color(0x33DCE6FF), Color(0x00000000)), radius = 1600f)
        else Brush.radialGradient(listOf(Color(0xFF253049), Color(0xFF0B0F17)), radius = 1600f)
    val groundColor = if (palette.isOpticalSeeThrough) 0x99DCE6FF.toInt() else config.groundColor

    Box(modifier.background(backdrop)) {
        // Gestures live on the 3D layer only; overlay siblings above it keep their own touches.
        Box(
            Modifier.fillMaxSize().pointerInput(Unit) {
                stageGestures(
                    touchSlop = slop, rayAt = rayAt,
                    models = { latestModels }, config = { latestConfig }, callbacks = { latestCallbacks },
                    onTap = { o -> handleTap(rayAt(o), latestModels, latestCallbacks) },
                    orbit = { pan, zoom, twist ->
                        val c = latestConfig
                        orbitCam.yaw -= pan.x * 0.008f + rad(twist)
                        orbitCam.pitch = (orbitCam.pitch + pan.y * 0.006f).coerceIn(0.05f, 1.45f)
                        orbitCam.distance = (orbitCam.distance / zoom).coerceIn(c.previewMinDistance, c.previewMaxDistance)
                        applyCamera()
                    },
                )
            },
        ) {
            SceneView(
                modifier = Modifier.fillMaxSize(),
                surfaceType = SurfaceType.TextureSurface,
                engine = engine,
                materialLoader = materialLoader,
                view = view,
                isOpaque = false,
                environment = rememberEnvironment(engine, isOpaque = false),
                cameraNode = cameraNode,
                cameraManipulator = null,
                onGestureListener = null,
                autoCenterContent = false,
                frameRatePolicy = FrameRatePolicy.Continuous(),
                onFrame = { state.frame++ },
            ) {
                if (config.groundRadius > 0f) {
                    CylinderNode(
                        radius = config.groundRadius + 0.02f, height = 0.004f, center = Position(0f), sideCount = 64,
                        materialInstance = materials.get(config.groundRingColor, true), position = Position(0f, -0.0035f, 0f),
                    )
                    CylinderNode(
                        radius = config.groundRadius, height = 0.004f, center = Position(0f), sideCount = 64,
                        materialInstance = materials.get(groundColor, false), position = Position(0f, -0.002f, 0f),
                    )
                }
                Models(models, materials)
            }
        }
        overlay()
    }
}

private fun handleTap(ray: Ray?, models: List<PlacedModel>, callbacks: StageCallbacks) {
    ray ?: return
    val pick = StageMath.pick(models, ray)
    if (pick != null) callbacks.onPick(pick) else StageMath.ground(ray)?.let(callbacks.onSurfaceTap)
}

/* ---------------------------------------------------------------------------------------------
 * AR (ARCore phones): scan, tap a plane to anchor the stage, then interact in stage space.
 * ------------------------------------------------------------------------------------------- */

/** Per-frame AR data kept outside snapshot state (written at 60 Hz). */
private class ArFrameHolder { var session: Session? = null; var frame: Frame? = null }

@Composable
internal fun ArStage(
    models: List<PlacedModel>,
    config: StageConfig,
    state: StageState,
    callbacks: StageCallbacks,
    onUnavailable: () -> Unit,
    modifier: Modifier,
    overlay: @Composable BoxScope.() -> Unit,
) {
    val engine = rememberEngine()
    val materialLoader = rememberMaterialLoader(engine)
    val view = rememberARView(engine)
    val materials = remember(materialLoader) { MaterialCache(materialLoader) }
    val holder = remember { ArFrameHolder() }
    var anchor by remember { mutableStateOf<Anchor?>(null) }
    val latestOnUnavailable by rememberUpdatedState(onUnavailable)

    LaunchedEffect(state.resetRequests) {
        if (state.resetRequests > 0) { anchor?.let { a -> runCatching { a.detach() } }; anchor = null }
    }
    DisposableEffect(Unit) {
        state.status = StageStatus.STARTING
        onDispose { state.projector = StageProjector.NONE }
    }

    fun stagePose(): Pose3? = anchor?.takeIf { it.trackingState == TrackingState.TRACKING }?.pose?.let { p ->
        Pose3(Vec3(p.tx(), p.ty(), p.tz()), Quat(p.qx(), p.qy(), p.qz(), p.qw()))
    }
    DisposableEffect(view) {
        state.projector = StageProjector { p ->
            val pose = stagePose() ?: return@StageProjector null
            view.worldToScreen(pose.transformPoint(p).toF3())?.let { Offset(it.x, it.y) }
        }
        onDispose { }
    }

    val latestModels by rememberUpdatedState(models)
    val latestConfig by rememberUpdatedState(config)
    val latestCallbacks by rememberUpdatedState(callbacks)
    val slop = LocalViewConfiguration.current.touchSlop
    val stageRayAt: (Offset) -> Ray? = { o ->
        val sp = stagePose()
        if (sp == null) null else view.screenToRay(o.x, o.y)?.let { r ->
            val a = r.origin; val d = r.direction
            StageMath.toStage(sp, Ray(Vec3(a.x, a.y, a.z), Vec3(d.x, d.y, d.z)))
        }
    }

    Box(modifier) {
        Box(
            Modifier.fillMaxSize().pointerInput(Unit) {
                stageGestures(
                    touchSlop = slop, rayAt = stageRayAt,
                    models = { latestModels }, config = { latestConfig }, callbacks = { latestCallbacks },
                    onTap = { o ->
                        if (anchor == null) {
                            val f = holder.frame; val s = holder.session
                            if (f != null && s != null) placeAnchor(f, s, o)?.let { anchor = it }
                        } else handleTap(stageRayAt(o), latestModels, latestCallbacks)
                    },
                    orbit = { _, _, _ -> },
                )
            },
        ) {
            ARSceneView(
                modifier = Modifier.fillMaxSize(),
                engine = engine,
                materialLoader = materialLoader,
                view = view,
                planeFindingMode = Config.PlaneFindingMode.HORIZONTAL,
                planeRenderer = config.showPlanes && anchor == null,
                depthMode = null,
                onSessionCreated = { holder.session = it },
                onSessionFailed = {
                    state.status = StageStatus.UNAVAILABLE
                    latestOnUnavailable()
                },
                onSessionUpdated = { s, f ->
                    holder.session = s; holder.frame = f
                    // Status is computed here, once per frame, and written only when it changes.
                    val tracking = f.camera.trackingState == TrackingState.TRACKING
                    val a = anchor
                    val next = when {
                        a != null && tracking && a.trackingState == TrackingState.TRACKING -> StageStatus.PLACED
                        a != null -> StageStatus.TRACKING_LOST
                        !tracking -> StageStatus.SCANNING
                        hasTrackedPlane(s) -> StageStatus.READY_TO_PLACE
                        else -> StageStatus.SCANNING
                    }
                    if (state.status != next && state.status != StageStatus.UNAVAILABLE) state.status = next
                    state.frame++
                },
                onCameraPermissionStateChanged = { perm ->
                    // Permanently denied: fall back to Preview (the overlay handles the recoverable case).
                    if (perm != null && perm.permanentlyDenied) {
                        state.status = StageStatus.UNAVAILABLE
                        latestOnUnavailable()
                    }
                },
                onGestureListener = null,
            ) {
                anchor?.let { a ->
                    AnchorNode(anchor = a) {
                        Models(models, materials)
                    }
                }
            }
        }
        overlay()
    }
}

private fun hasTrackedPlane(session: Session?): Boolean = runCatching {
    session?.getAllTrackables(Plane::class.java)?.any { it.trackingState == TrackingState.TRACKING && it.subsumedBy == null } == true
}.getOrDefault(false)

/** Hit-tests a horizontal plane under [o] and anchors the stage there, facing the camera. */
private fun placeAnchor(frame: Frame, session: Session, o: Offset): Anchor? = runCatching {
    val hit = frame.hitTest(o.x, o.y).firstOrNull { h ->
        val t = h.trackable
        t is Plane && t.isPoseInPolygon(h.hitPose) && t.type == Plane.Type.HORIZONTAL_UPWARD_FACING
    } ?: return@runCatching null
    val hp = hit.hitPose
    val cam = frame.camera.pose
    // Yaw so the stage's +Z axis points at the camera (content "faces" the user).
    val yaw = atan2(cam.tx() - hp.tx(), cam.tz() - hp.tz())
    val q = Quats.yaw(yaw)
    session.createAnchor(
        com.google.ar.core.Pose(floatArrayOf(hp.tx(), hp.ty(), hp.tz()), floatArrayOf(q.x, q.y, q.z, q.w)),
    )
}.getOrNull()
