package com.ardemos.kitewake.render

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.graphics.Color
import com.ardemos.core.logic.Model
import com.ardemos.core.logic.PartSpec
import com.ardemos.core.logic.Primitive
import com.ardemos.kitewake.engine.PipNodes
import com.ardemos.kitewake.engine.RecipeId
import com.ardemos.kitewake.engine.Recipes
import com.ardemos.kitewake.engine.RenderFrame
import com.ardemos.kitewake.engine.StageScale
import com.google.android.filament.MaterialInstance
import dev.romainguy.kotlin.math.Float3
import io.github.sceneview.SceneScope
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.math.Position
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Size
import io.github.sceneview.math.toRotation
import io.github.sceneview.node.Node
import dev.romainguy.kotlin.math.Quaternion as KQuat

/** One Filament material instance per colour and emissive flag (≤ 24 shared materials). */
class MaterialCache(private val loader: MaterialLoader) {
    private val cache = HashMap<Long, MaterialInstance>()
    fun get(argb: Int, emissive: Boolean): MaterialInstance =
        cache.getOrPut((argb.toLong() and 0xFFFFFFFFL) or (if (emissive) 1L shl 40 else 0L)) {
            if (emissive) loader.createUnlitColorInstance(argb)
            else loader.createColorInstance(Color(argb), metallic = 0f, roughness = 0.55f, reflectance = 0.4f)
        }
}

/**
 * SceneView node pool for Preview and phone AR. Every recipe is compiled once into stable group
 * nodes (one per pool slot) with primitive children; each frame only the changed group
 * transforms (and Pip's named wing/streamer nodes) are written. Nothing is created in play.
 */
class PhonePool(val scale: StageScale) {
    val models: Map<RecipeId, Model> = Recipes.all(scale)
    private val roots: Array<Array<Node?>> = Array(RecipeId.entries.size) { i ->
        arrayOfNulls(com.ardemos.kitewake.engine.Pools.CAPACITY[RecipeId.entries[i]] ?: 0)
    }
    private val shown: Array<BooleanArray> = Array(RecipeId.entries.size) { i -> BooleanArray(roots[i].size) }
    private val pipNodes = HashMap<String, Node>()
    /** Extra sideways offset in game units (Preview shake). */
    var offsetX = 0f

    val bound: Int get() = roots.sumOf { a -> a.count { it != null } }

    fun bind(id: RecipeId, slot: Int, node: Node) {
        roots[id.ordinal][slot] = node
        node.isVisible = false
        shown[id.ordinal][slot] = false
    }

    fun bindPipPart(name: String, node: Node) { pipNodes[name] = node }

    /** Forgets every handle (their parent anchor was removed); the next composition rebinds. */
    fun clear() {
        for (a in roots) a.fill(null)
        for (v in shown) v.fill(false)
        pipNodes.clear()
    }

    /** Writes this frame's transforms. Main thread, inside the renderer's frame callback. */
    fun apply(frame: RenderFrame) {
        val xy = scale.xy; val zs = scale.z
        for (i in roots.indices) {
            val nodes = roots[i]; val slots = frame.slots[i]; val vis = shown[i]
            for (k in nodes.indices) {
                val n = nodes[k] ?: continue
                val s = slots[k]
                if (!s.visible) {
                    if (vis[k]) { n.isVisible = false; vis[k] = false }
                    continue
                }
                n.position = Float3((s.x + offsetX) * xy, s.y * xy, s.z * zs)
                n.quaternion = KQuat(s.qx, s.qy, s.qz, s.qw)
                n.scale = Float3(s.scale)
                if (!vis[k]) { n.isVisible = true; vis[k] = true }
            }
        }
        for ((name, pose) in frame.pipNodes) {
            val n = pipNodes[name] ?: continue
            n.position = Float3(pose.translation.x * xy, pose.translation.y * xy, pose.translation.z * xy)
            n.quaternion = KQuat(pose.rotation.x, pose.rotation.y, pose.rotation.z, pose.rotation.w)
        }
    }
}

/** Declares every pooled slot once. Reads no changing state, so it never recomposes in play. */
@Composable
fun SceneScope.PoolNodes(pool: PhonePool, materials: MaterialCache) {
    for (id in RecipeId.entries) {
        val model = pool.models[id] ?: continue
        val n = com.ardemos.kitewake.engine.Pools.CAPACITY[id] ?: 0
        for (slot in 0 until n) key(id, slot) {
            Node(isVisible = false, apply = { pool.bind(id, slot, this) }) {
                for (part in model.parts) key(part.id) {
                    val capture: ((Node) -> Unit)? =
                        if (id == RecipeId.PIP && part.id in PipNodes.ANIMATED) { node -> pool.bindPipPart(part.id, node) } else null
                    PartNode(part, materials, capture)
                }
            }
        }
    }
}

@Composable
private fun SceneScope.PartNode(part: PartSpec, materials: MaterialCache, capture: ((Node) -> Unit)?) {
    val mat = materials.get(part.color.argb, part.emissive)
    val t = part.localPose.translation
    val pos = Position(t.x, t.y, t.z)
    val r = part.localPose.rotation
    val rot = KQuat(r.x, r.y, r.z, r.w).toRotation()
    val s = part.size
    when (part.primitive) {
        Primitive.BOX -> CubeNode(size = Size(s.x, s.y, s.z), center = Position(0f), materialInstance = mat, position = pos, rotation = rot,
            apply = { capture?.invoke(this) })
        Primitive.CYLINDER -> CylinderNode(radius = 0.5f, height = 1f, center = Position(0f), sideCount = 24, materialInstance = mat,
            position = pos, rotation = rot, scale = Scale(s.x, s.y, s.z), apply = { capture?.invoke(this) })
        Primitive.CONE -> ConeNode(radius = 0.5f, height = 1f, center = Position(0f), sideCount = 24, materialInstance = mat,
            position = pos, rotation = rot, scale = Scale(s.x, s.y, s.z), apply = { capture?.invoke(this) })
        Primitive.SPHERE -> SphereNode(radius = 0.5f, center = Position(0f), materialInstance = mat, position = pos, rotation = rot,
            scale = Scale(s.x, s.y, s.z), apply = { capture?.invoke(this) })
    }
}
