package com.ardemos.core.xr

import android.content.pm.PackageManager
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.xr.compose.platform.LocalSession
import androidx.xr.runtime.PlaneTrackingMode
import androidx.xr.runtime.Session
import androidx.xr.runtime.SessionConfigureSuccess
import androidx.xr.runtime.math.Pose
import androidx.xr.runtime.math.Quaternion
import androidx.xr.runtime.math.Vector3
import androidx.xr.scenecore.AnchorPlacement
import androidx.xr.scenecore.Entity
import androidx.xr.scenecore.EntityMoveListener
import androidx.xr.scenecore.GltfModel
import androidx.xr.scenecore.GltfModelEntity
import androidx.xr.scenecore.InputEvent
import androidx.xr.scenecore.InteractableComponent
import androidx.xr.scenecore.MovableComponent
import androidx.xr.scenecore.PlaneOrientation
import androidx.xr.scenecore.PlaneSemanticType
import androidx.xr.scenecore.Space
import androidx.xr.scenecore.scene
import com.ardemos.core.logic.GlbWriter
import com.ardemos.core.logic.Model
import com.ardemos.core.logic.PartColor
import com.ardemos.core.logic.PartSpec
import com.ardemos.core.logic.Pose3
import com.ardemos.core.logic.Primitive
import com.ardemos.core.logic.Quat
import com.ardemos.core.logic.Ray
import com.ardemos.core.logic.Vec3
import kotlinx.coroutines.launch
import java.security.MessageDigest
import kotlin.math.acos

private const val TAG = "XrStage"
private const val SCENE_PERMISSION = "android.permission.SCENE_UNDERSTANDING_COARSE"

private fun Vec3.toXr() = Vector3(x, y, z)
private fun Quat.toXr() = Quaternion(x, y, z, w)
private fun Pose3.toXr() = Pose(translation.toXr(), rotation.toXr())
private fun Vector3.toV() = Vec3(x, y, z)
private fun Pose.toP() = Pose3(translation.toV(), Quat(rotation.x, rotation.y, rotation.z, rotation.w))

/**
 * Geometry signature of a model, ignoring part poses. Models with the same signature share one
 * glTF, and pose-only changes are applied to glTF nodes in place (cheap enough to animate).
 */
private fun geometryKey(model: Model, highlighted: Set<String>, highlightColor: Int): String = buildString {
    append(model.id)
    for (p in model.parts) {
        append('|').append(p.id).append(':').append(p.primitive.ordinal).append(':')
        append(p.size.x).append(',').append(p.size.y).append(',').append(p.size.z).append(':')
        val hl = p.id in highlighted
        append(if (hl) highlightColor else p.color.argb).append(if (p.emissive || hl) "e" else "")
    }
}

private fun sha1(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-1").digest(bytes).joinToString("") { "%02x".format(it) }

/**
 * Optical see-through displays (XREAL Aura) cannot show black: dark surfaces become invisible.
 * Lift dark colours towards a cool light grey so every part stays visible against the room.
 */
internal fun liftForOpticalSeeThrough(c: PartColor): PartColor {
    val r = (c.argb shr 16) and 0xFF; val g = (c.argb shr 8) and 0xFF; val b = c.argb and 0xFF
    val luma = (0.2126f * r + 0.7152f * g + 0.0722f * b) / 255f
    if (luma >= 0.35f) return c
    val t = (0.35f - luma) / 0.35f * 0.6f // up to 60% towards the lift colour
    fun mix(x: Int, y: Int) = (x + (y - x) * t).toInt().coerceIn(0, 255)
    val a = (c.argb ushr 24) and 0xFF
    return PartColor((a shl 24) or (mix(r, 0xB8) shl 16) or (mix(g, 0xC6) shl 8) or mix(b, 0xE0))
}

private fun renderModel(pm: PlacedModel): Model = pm.model.copy(parts = pm.model.parts.map {
    if (it.id in pm.highlightedParts) it.copy(color = PartColor(pm.highlightColor), emissive = true)
    else if (it.emissive) it else it.copy(color = liftForOpticalSeeThrough(it.color))
})

/** Tracks pinch DOWN → UP so only short, still pinches count as taps (not drags or pad moves). */
private class TapFilter {
    private var downDir: Vec3? = null
    private var downAt = 0L
    @Volatile var moving = false

    /** Returns true when [ev] completes a tap. */
    fun accept(ev: InputEvent): Boolean {
        val dir = ev.direction.toV().normalize()
        return when (ev.action) {
            InputEvent.Action.DOWN -> { downDir = dir; downAt = ev.timestamp; false }
            InputEvent.Action.UP -> {
                val d0 = downDir
                downDir = null
                if (moving || d0 == null) return false
                val angle = Math.toDegrees(acos(d0.dot(dir).coerceIn(-1f, 1f).toDouble()))
                val elapsedMs = (ev.timestamp - downAt) / 1_000_000L
                angle < 3.0 && (elapsedMs in 0..600 || downAt == 0L)
            }
            else -> false
        }
    }
}

/**
 * Android XR (XREAL Aura, headsets): every model is a SceneCore glTF entity generated at runtime
 * from its PartSpecs, parented to a grabbable pad. Users pinch-drag the pad and it snaps onto a
 * real table or floor; a short pinch on a model reports a [StagePick].
 *
 * This composable has no 2D UI of its own: apps put their controls in spatial panels.
 */
@Composable
internal fun XrStage(models: List<PlacedModel>, config: StageConfig, state: StageState, callbacks: StageCallbacks) {
    val session = LocalSession.current
    if (session == null) {
        SideEffect { state.status = StageStatus.UNAVAILABLE }
        return
    }
    val context = LocalContext.current
    val wantsAnchoring = config.xrAnchorToTables || config.xrAnchorToFloors
    var sceneGranted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, SCENE_PERMISSION) == PackageManager.PERMISSION_GRANTED)
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { sceneGranted = it }
    LaunchedEffect(wantsAnchoring) { if (wantsAnchoring && !sceneGranted) launcher.launch(SCENE_PERMISSION) }

    val scope = rememberCoroutineScope()
    val latestModels by rememberUpdatedState(models)
    val latestCallbacks by rememberUpdatedState(callbacks)
    val gltfCache = remember { HashMap<String, GltfModel>() }
    val loading = remember { HashSet<String>() }
    var loadedCount by remember { mutableIntStateOf(0) }
    val entities = remember { HashMap<String, Pair<String, GltfModelEntity>>() }
    val lastApplied = remember { HashMap<String, PlacedModel>() }
    val tapFilter = remember { TapFilter() }

    val pad = rememberPad(session, config, sceneGranted && wantsAnchoring, state, tapFilter,
        onPadInput = { ray ->
            val pick = StageMath.pick(latestModels, ray)
            if (pick != null) latestCallbacks.onPick(pick) else StageMath.ground(ray)?.let(latestCallbacks.onSurfaceTap)
        },
        beforeReset = {
            // The pad's children are disposed with it: forget them so they are recreated.
            entities.values.forEach { runCatching { it.second.dispose() } }
            entities.clear(); lastApplied.clear()
        },
    )

    // Kick off loads for any geometry we have not seen yet.
    for (pm in models) {
        val gk = geometryKey(pm.model, pm.highlightedParts, pm.highlightColor)
        if (gk !in gltfCache && loading.add(gk)) {
            scope.launch {
                try {
                    val bytes = GlbWriter.write(renderModel(pm))
                    gltfCache[gk] = GltfModel.create(session, bytes, "ardemos-${sha1(bytes)}")
                    loadedCount++
                } catch (t: Throwable) {
                    Log.e(TAG, "glTF load failed for ${pm.key}", t)
                } finally { loading.remove(gk) }
            }
        }
    }
    @Suppress("UNUSED_EXPRESSION") loadedCount // read so finished loads recompose and create entities

    SideEffect {
        val parent = pad ?: return@SideEffect
        val alive = HashSet<String>()
        for (pm in models) {
            alive += pm.key
            val gk = geometryKey(pm.model, pm.highlightedParts, pm.highlightColor)
            val gltf = gltfCache[gk] ?: continue
            var entry = entities[pm.key]
            if (entry == null || entry.first != gk || entry.second.isDisposed) {
                entry?.second?.let { runCatching { it.dispose() } }
                val e = try {
                    GltfModelEntity.create(session, gltf, pm.pose.toXr(), parent)
                } catch (t: Throwable) { Log.e(TAG, "entity create failed", t); continue }
                e.addComponent(InteractableComponent.create(session) { ev ->
                    if (!tapFilter.accept(ev)) return@create
                    stageRay(ev, parent)?.let { ray -> StageMath.pick(latestModels, ray)?.let(latestCallbacks.onPick) }
                })
                entry = gk to e
                entities[pm.key] = entry
                lastApplied.remove(pm.key)
            }
            if (lastApplied[pm.key] == pm) continue
            val e = entry.second
            try {
                e.setPose(pm.pose.toXr())
                e.setScale(pm.scale)
                e.setEnabled(pm.visible)
                // Animate parts in place: one glTF node per part, named by part id.
                val prev = lastApplied[pm.key]
                val prevPoses = prev?.model?.parts?.associate { it.id to it.localPose }
                val byName = pm.model.parts.associateBy { it.id }
                for (node in e.nodes) {
                    val part = byName[node.name] ?: continue
                    if (prevPoses?.get(part.id) == part.localPose) continue
                    node.localPose = part.localPose.toXr()
                }
                lastApplied[pm.key] = pm
            } catch (t: Throwable) {
                Log.w(TAG, "entity update failed for ${pm.key}", t)
                entities.remove(pm.key); lastApplied.remove(pm.key)
            }
        }
        for (k in entities.keys - alive) {
            entities.remove(k)?.second?.let { runCatching { it.dispose() } }
            lastApplied.remove(k)
        }
    }

    DisposableEffect(session) {
        onDispose {
            entities.values.forEach { runCatching { it.second.dispose() } }
            entities.clear(); lastApplied.clear()
            gltfCache.values.forEach { runCatching { it.close() } }
            gltfCache.clear()
        }
    }
}

/** Converts an XR input ray (activity space) to a stage-local ray. */
private fun stageRay(ev: InputEvent, pad: Entity): Ray? = try {
    val padPose = pad.getPose(Space.ACTIVITY).toP()
    val padScale = pad.getScale(Space.ACTIVITY).takeIf { it > 0f } ?: 1f
    val local = StageMath.toStage(padPose, Ray(ev.origin.toV(), ev.direction.toV()))
    Ray(local.origin / padScale, local.direction)
} catch (t: Throwable) { null }

@Composable
private fun rememberPad(
    session: Session,
    config: StageConfig,
    anchoringAllowed: Boolean,
    state: StageState,
    tapFilter: TapFilter,
    onPadInput: (Ray) -> Unit,
    beforeReset: () -> Unit,
): GltfModelEntity? {
    var pad by remember { mutableStateOf<GltfModelEntity?>(null) }
    var movable by remember { mutableStateOf<MovableComponent?>(null) }
    val latestOnInput by rememberUpdatedState(onPadInput)
    val latestBeforeReset by rememberUpdatedState(beforeReset)

    val moveListener = remember {
        object : EntityMoveListener {
            override fun onMoveStart(entity: Entity, initialInputRay: androidx.xr.runtime.math.Ray, initialPose: Pose, initialScale: Float, initialParent: Entity) {
                tapFilter.moving = true
            }
            override fun onMoveEnd(entity: Entity, finalInputRay: androidx.xr.runtime.math.Ray, finalPose: Pose, finalScale: Float, updatedParent: Entity?) {
                tapFilter.moving = false
                state.status = StageStatus.PLACED
            }
        }
    }

    // Create the pad once per session and on explicit reset (never on a permission change).
    LaunchedEffect(session, state.resetRequests) {
        val old = pad
        if (old != null) {
            latestBeforeReset()
            pad = null; movable = null
            runCatching { old.dispose() }
        }
        try {
            val padModel = Model(
                "stage-pad",
                listOf(
                    PartSpec("pad", Primitive.CYLINDER, Vec3(config.xrPadRadius * 2, 0.008f, config.xrPadRadius * 2), Pose3(Vec3(0f, -0.004f, 0f)), PartColor(config.xrPadColor), emissive = true),
                    PartSpec("rim", Primitive.CYLINDER, Vec3(config.xrPadRadius * 2 + 0.025f, 0.004f, config.xrPadRadius * 2 + 0.025f), Pose3(Vec3(0f, -0.006f, 0f)), PartColor(0xFF7CF7FF.toInt()), emissive = true),
                ),
            )
            val bytes = GlbWriter.write(padModel)
            val gltf = GltfModel.create(session, bytes, "ardemos-${sha1(bytes)}")
            val box = session.scene.activitySpace.recommendedContentBoxInFullSpace
            val centre = Vector3(
                (box.min.x + box.max.x) / 2f + config.xrOffset.x,
                (box.min.y + box.max.y) / 2f + config.xrOffset.y,
                (box.min.z + box.max.z) / 2f + config.xrOffset.z,
            )
            // Parent to the activity space: an entity without a parent is not in the scene graph.
            val e = GltfModelEntity.create(session, gltf, Pose(centre, Quaternion.Identity), session.scene.activitySpace)
            e.addComponent(InteractableComponent.create(session) { ev ->
                if (tapFilter.accept(ev)) stageRay(ev, e)?.let(latestOnInput)
            })
            pad = e
            state.status = if (anchoringAllowed) StageStatus.READY_TO_PLACE else StageStatus.PLACED
        } catch (t: Throwable) {
            Log.e(TAG, "Could not create XR stage pad", t)
            state.status = StageStatus.UNAVAILABLE
        }
    }

    // Movable behaviour: snap-to-surface once plane tracking is configured, free move otherwise.
    LaunchedEffect(pad, anchoringAllowed) {
        val e = pad ?: return@LaunchedEffect
        movable?.let { runCatching { e.removeComponent(it) } }
        movable = null
        val semantics = buildSet {
            if (config.xrAnchorToTables) add(PlaneSemanticType.TABLE)
            if (config.xrAnchorToFloors) add(PlaneSemanticType.FLOOR)
        }
        var anchorable = false
        if (anchoringAllowed && semantics.isNotEmpty()) {
            val result = runCatching {
                session.configure(session.config.copy(planeTracking = PlaneTrackingMode.HORIZONTAL_AND_VERTICAL))
            }.getOrNull()
            anchorable = result is SessionConfigureSuccess
            if (!anchorable) Log.w(TAG, "Plane tracking unavailable ($result); pad moves freely")
        }
        val m = runCatching {
            if (anchorable) MovableComponent.createAnchorable(session, setOf(AnchorPlacement.createForPlanes(setOf(PlaneOrientation.HORIZONTAL), semantics)))
            else MovableComponent.createSystemMovable(session, scaleInZ = false)
        }.getOrNull() ?: return@LaunchedEffect
        m.addMoveListener(moveListener)
        if (e.addComponent(m)) movable = m
    }

    DisposableEffect(session) { onDispose { pad?.let { runCatching { it.dispose() } } } }
    return pad
}
