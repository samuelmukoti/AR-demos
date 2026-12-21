package com.ardemos.kitewake.render

import android.util.Log
import androidx.xr.runtime.Session
import androidx.xr.runtime.math.Pose
import androidx.xr.runtime.math.Quaternion
import androidx.xr.runtime.math.Vector3
import androidx.xr.scenecore.GltfModel
import androidx.xr.scenecore.GltfModelEntity
import androidx.xr.scenecore.GltfModelNode
import androidx.xr.scenecore.Space
import androidx.xr.scenecore.scene
import com.ardemos.core.logic.GlbWriter
import com.ardemos.core.logic.Model
import com.ardemos.core.logic.PartSpec
import com.ardemos.core.logic.Pose3
import com.ardemos.core.logic.Primitive
import com.ardemos.core.logic.Quat
import com.ardemos.core.logic.Vec3
import com.ardemos.core.logic.rgb
import com.ardemos.kitewake.engine.Palette
import com.ardemos.kitewake.engine.PipNodes
import com.ardemos.kitewake.engine.Pools
import com.ardemos.kitewake.engine.RecipeId
import com.ardemos.kitewake.engine.Recipes
import com.ardemos.kitewake.engine.RenderFrame
import com.ardemos.kitewake.engine.StageScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * SceneCore entity pool for Android XR. GLBs are written once per recipe on the Default
 * dispatcher, each glTF model is loaded once, and every pool slot gets one entity parented to the
 * pad, created before the countdown and parked disabled. In play only poses, scales, enabled
 * flags and Pip's named node poses change: no GLB writes and no entity creation per frame.
 */
class XrPool(private val session: Session) {
    val scale = StageScale.XR
    private val models: Map<RecipeId, Model> = Recipes.all(scale)
    private val gltf = HashMap<RecipeId, GltfModel>()
    private var padGltf: GltfModel? = null
    var pad: GltfModelEntity? = null; private set
    private val slots: Array<Array<GltfModelEntity?>> = Array(RecipeId.entries.size) { i -> arrayOfNulls(Pools.CAPACITY[RecipeId.entries[i]] ?: 0) }
    private val enabled: Array<BooleanArray> = Array(RecipeId.entries.size) { i -> BooleanArray(slots[i].size) }
    private val lastScale: Array<FloatArray> = Array(RecipeId.entries.size) { i -> FloatArray(slots[i].size) { -1f } }
    private val pipNodes = HashMap<String, GltfModelNode>()
    @Volatile var ready = false; private set
    @Volatile var failed = false; private set
    var glbWrites = 0; private set
    var entitiesCreated = 0; private set
    /** Calibration target in game units (shown with the gold beacon), or null. */
    var calibrationTarget: Vec3? = null

    /** Loads every recipe and binds every slot. Call once per session before the countdown. */
    suspend fun prewarm(padPose: Pose) {
        if (ready || failed) return
        try {
            val bytes = withContext(Dispatchers.Default) {
                val m = models.mapValues { (_, v) -> GlbWriter.write(v) }
                m + (null to GlbWriter.write(padModel()))
            }
            glbWrites += bytes.size
            for ((id, b) in bytes) {
                val key = "kitewake-${id?.name ?: "pad"}-${b.size}-${b.contentHashCode()}"
                val model = GltfModel.create(session, b, key)
                if (id == null) padGltf = model else gltf[id] = model
            }
            val p = GltfModelEntity.create(session, padGltf!!, padPose, session.scene.activitySpace)
            entitiesCreated++
            pad = p
            for (id in RecipeId.entries) {
                val g = gltf[id] ?: continue
                val arr = slots[id.ordinal]
                for (k in arr.indices) {
                    val e = GltfModelEntity.create(session, g, Pose.Identity, p)
                    entitiesCreated++
                    e.setEnabled(false)
                    arr[k] = e
                    if (id == RecipeId.PIP && k == 0) for (n in e.nodes) if (n.name in PipNodes.ANIMATED) n.name?.let { nm -> pipNodes[nm] = n }
                }
            }
            ready = true
        } catch (t: Throwable) {
            Log.e("KitewakeXr", "XR pool prewarm failed", t)
            failed = true
            dispose()
        }
    }

    /** Writes this frame's transforms into the entities. Main thread. */
    fun apply(frame: RenderFrame) {
        if (!ready) return
        val xy = scale.xy; val zs = scale.z
        try {
            for (i in slots.indices) {
                val arr = slots[i]; val fs = frame.slots[i]; val en = enabled[i]
                for (k in arr.indices) {
                    val e = arr[k] ?: continue
                    val s = fs[k]
                    val calib = calibrationTarget
                    if (i == RecipeId.BEACON_GOLD.ordinal && calib != null) {
                        e.setPose(Pose(Vector3(calib.x * xy, calib.y * xy, calib.z * zs), Quaternion.Identity))
                        if (!en[k]) { e.setEnabled(true); en[k] = true }
                        continue
                    }
                    if (!s.visible) {
                        if (en[k]) { e.setEnabled(false); en[k] = false }
                        continue
                    }
                    e.setPose(Pose(Vector3(s.x * xy, s.y * xy, s.z * zs), Quaternion(s.qx, s.qy, s.qz, s.qw)))
                    if (lastScale[i][k] != s.scale) { e.setScale(s.scale); lastScale[i][k] = s.scale }
                    if (!en[k]) { e.setEnabled(true); en[k] = true }
                }
            }
            for ((name, pose) in frame.pipNodes) {
                val n = pipNodes[name] ?: continue
                val t = pose.translation; val r = pose.rotation
                n.localPose = Pose(Vector3(t.x * xy, t.y * xy, t.z * xy), Quaternion(r.x, r.y, r.z, r.w))
            }
        } catch (t: Throwable) {
            Log.w("KitewakeXr", "XR apply failed", t)
        }
    }

    /** Pad pose in activity space, or null. */
    fun padPose(): Pose3? = runCatching {
        val p = pad?.getPose(Space.ACTIVITY) ?: return null
        Pose3(Vec3(p.translation.x, p.translation.y, p.translation.z), Quat(p.rotation.x, p.rotation.y, p.rotation.z, p.rotation.w))
    }.getOrNull()

    /** Game units → pad-local metres. */
    fun toPadLocal(v: Vec3) = Vec3(v.x * scale.xy, v.y * scale.xy, v.z * scale.z)

    /** Disposes child entities first, then the pad, then closes each model once. */
    fun dispose() {
        ready = false
        for (arr in slots) for (k in arr.indices) { arr[k]?.let { runCatching { it.dispose() } }; arr[k] = null }
        for (en in enabled) en.fill(false)
        pipNodes.clear()
        pad?.let { runCatching { it.dispose() } }
        pad = null
        for (g in gltf.values) runCatching { g.close() }
        gltf.clear()
        padGltf?.let { runCatching { it.close() } }
        padGltf = null
    }

    companion object {
        /** A light board under the course with a glowing near-edge handle for pinch-and-drag. */
        fun padModel(): Model {
            val s = StageScale.XR
            fun part(id: String, prim: Primitive, w: Float, h: Float, d: Float, x: Float, y: Float, z: Float, c: Int, em: Boolean) =
                PartSpec(id, prim, Vec3(w, h, d), Pose3(Vec3(x, y, z)), rgb(c), em)
            val len = 44f * s.z
            val mid = -(40f - 4f) / 2f * s.z
            return Model("kitewake-pad", listOf(
                part("board", Primitive.BOX, 5.4f * s.xy, 0.006f, len, 0f, -0.012f, mid, 0xE8EEFF, false),
                part("rim", Primitive.BOX, 5.6f * s.xy, 0.004f, len + 0.01f, 0f, -0.016f, mid, 0xC6ACFF, true),
                part("handle", Primitive.BOX, 3.2f * s.xy, 0.018f, 0.03f, 0f, -0.004f, 4f * s.z + 0.04f, Palette.CYAN.argb and 0xFFFFFF, true),
            ))
        }
    }
}
