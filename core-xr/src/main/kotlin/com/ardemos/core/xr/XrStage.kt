package com.ardemos.core.xr

import android.Manifest
import android.content.pm.PackageManager
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.xr.compose.platform.LocalSession
import androidx.xr.runtime.Session
import androidx.xr.runtime.math.Pose
import androidx.xr.runtime.math.Quaternion
import androidx.xr.runtime.math.Vector3
import androidx.xr.scenecore.AnchorPlacement
import androidx.xr.scenecore.Entity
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

private fun renderModel(pm: PlacedModel): Model =
    if (pm.highlightedParts.isEmpty()) pm.model
    else pm.model.copy(parts = pm.model.parts.map {
        if (it.id in pm.highlightedParts) it.copy(color = PartColor(pm.highlightColor), emissive = true) else it
    })

/**
 * Android XR (XREAL Aura, headsets): every model is a SceneCore glTF entity generated at runtime
 * from its PartSpecs, parented to a grabbable pad. Users pinch-drag the pad and it snaps onto a
 * real table or floor; pinching a model reports a [StagePick].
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
    var sceneGranted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, SCENE_PERMISSION) == PackageManager.PERMISSION_GRANTED)
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { sceneGranted = it }
    LaunchedEffect(Unit) { if (!sceneGranted) launcher.launch(SCENE_PERMISSION) }

    val scope = rememberCoroutineScope()
    val latestModels by rememberUpdatedState(models)
    val latestCallbacks by rememberUpdatedState(callbacks)
    // glTF assets by geometry key, and the live entity per placed model.
    val gltfCache = remember { HashMap<String, GltfModel>() }
    val loading = remember { HashSet<String>() }
    val loaded = remember { mutableStateMapOf<String, Boolean>() }
    val entities = remember { HashMap<String, Pair<String, GltfModelEntity>>() }

    val pad: GltfModelEntity? = rememberPad(session, config, sceneGranted, state) { ray, isUp ->
        if (!isUp) return@rememberPad
        val pick = StageMath.pick(latestModels, ray)
        if (pick != null) latestCallbacks.onPick(pick) else StageMath.ground(ray)?.let(latestCallbacks.onSurfaceTap)
    }

    // Kick off loads for any geometry we have not seen yet.
    for (pm in models) {
        val gk = geometryKey(pm.model, pm.highlightedParts, pm.highlightColor)
        if (gk !in gltfCache && loading.add(gk)) {
            val bytes = GlbWriter.write(renderModel(pm))
            scope.launch {
                try {
                    gltfCache[gk] = GltfModel.create(session, bytes, "ardemos-${gk.hashCode()}")
                    loaded[gk] = true
                } catch (t: Throwable) {
                    Log.e(TAG, "glTF load failed for ${pm.key}", t)
                } finally { loading.remove(gk) }
            }
        }
    }

    // Sync entities with the model list every recomposition.
    SideEffect {
        val parent = pad ?: return@SideEffect
        val alive = HashSet<String>()
        for (pm in models) {
            alive += pm.key
            val gk = geometryKey(pm.model, pm.highlightedParts, pm.highlightColor)
            val gltf = gltfCache[gk] ?: continue
            var entry = entities[pm.key]
            if (entry == null || entry.first != gk) {
                entry?.second?.dispose()
                val e = GltfModelEntity.create(session, gltf, pm.pose.toXr(), parent)
                e.addComponent(InteractableComponent.create(session) { ev -> onModelInput(ev, parent) { ray, up ->
                    if (!up) return@onModelInput
                    StageMath.pick(latestModels, ray)?.let(latestCallbacks.onPick)
                } })
                entry = gk to e
                entities[pm.key] = entry
            }
            val e = entry.second
            e.setPose(pm.pose.toXr())
            e.setScale(pm.scale)
            e.setEnabled(pm.visible)
            // Animate parts in place: glTF node 0 is the root, then one node per part, by name.
            val byName = pm.model.parts.associateBy { it.id }
            for (node in e.nodes) {
                val part = byName[node.name] ?: continue
                node.localPose = part.localPose.toXr()
            }
        }
        val dead = entities.keys - alive
        for (k in dead) entities.remove(k)?.second?.dispose()
        state.status = StageStatus.PLACED
    }
    // `loaded` is read so a finished load recomposes and the entity gets created.
    loaded.size

    DisposableEffect(session) {
        onDispose {
            entities.values.forEach { it.second.dispose() }
            entities.clear()
            gltfCache.values.forEach { runCatching { it.close() } }
            gltfCache.clear()
        }
    }
}

/** Converts an XR input event to a stage-local ray, then reports it. */
private fun onModelInput(ev: InputEvent, pad: Entity, report: (Ray, Boolean) -> Unit) {
    val padPose = pad.getPose(Space.ACTIVITY).toP()
    val padScale = pad.getScale(Space.ACTIVITY).takeIf { it > 0f } ?: 1f
    val worldRay = Ray(ev.origin.toV(), (ev.direction.toV()))
    val local = StageMath.toStage(padPose, worldRay)
    val scaled = Ray(local.origin / padScale, local.direction)
    report(scaled, ev.action == InputEvent.Action.UP)
}

@Composable
private fun rememberPad(
    session: Session,
    config: StageConfig,
    sceneGranted: Boolean,
    state: StageState,
    onInput: (Ray, Boolean) -> Unit,
): GltfModelEntity? {
    var pad by remember { mutableStateOf<GltfModelEntity?>(null) }
    val latestOnInput by rememberUpdatedState(onInput)
    LaunchedEffect(session, sceneGranted, state.resetRequests) {
        pad?.dispose()
        pad = null
        try {
            val padModel = Model(
                "stage-pad",
                listOf(
                    PartSpec("pad", Primitive.CYLINDER, Vec3(config.xrPadRadius * 2, 0.01f, config.xrPadRadius * 2), Pose3(Vec3(0f, -0.005f, 0f)), PartColor(config.xrPadColor)),
                    PartSpec("rim", Primitive.CYLINDER, Vec3(config.xrPadRadius * 2 + 0.02f, 0.004f, config.xrPadRadius * 2 + 0.02f), Pose3(Vec3(0f, -0.009f, 0f)), PartColor(0xFF7CF7FF.toInt()), emissive = true),
                ),
            )
            val gltf = GltfModel.create(session, GlbWriter.write(padModel), "ardemos-pad-${config.xrPadRadius}")
            val box = session.scene.activitySpace.recommendedContentBoxInFullSpace
            val centre = Vector3(
                (box.min.x + box.max.x) / 2f + config.xrOffset.x,
                (box.min.y + box.max.y) / 2f + config.xrOffset.y,
                (box.min.z + box.max.z) / 2f + config.xrOffset.z,
            )
            val e = GltfModelEntity.create(session, gltf, Pose(centre, Quaternion.Identity))
            val orientations = setOf(PlaneOrientation.HORIZONTAL)
            val semantics = buildSet {
                if (config.xrAnchorToTables) add(PlaneSemanticType.TABLE)
                if (config.xrAnchorToFloors) add(PlaneSemanticType.FLOOR)
            }
            val movable = if (sceneGranted && semantics.isNotEmpty()) {
                MovableComponent.createAnchorable(session, setOf(AnchorPlacement.createForPlanes(orientations, semantics)))
            } else MovableComponent.createSystemMovable(session, scaleInZ = false)
            e.addComponent(movable)
            e.addComponent(InteractableComponent.create(session) { ev -> onModelInput(ev, e, latestOnInput) })
            pad = e
        } catch (t: Throwable) {
            Log.e(TAG, "Could not create XR stage pad", t)
            state.status = StageStatus.UNAVAILABLE
        }
    }
    DisposableEffect(session) { onDispose { pad?.dispose() } }
    return pad
}
