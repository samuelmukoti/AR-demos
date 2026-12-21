package com.ardemos.kitewake.engine

import com.ardemos.core.logic.Model
import com.ardemos.core.logic.PartColor
import com.ardemos.core.logic.PartSpec
import com.ardemos.core.logic.Pose3
import com.ardemos.core.logic.Primitive
import com.ardemos.core.logic.Quat
import com.ardemos.core.logic.Quats
import com.ardemos.core.logic.Vec3
import com.ardemos.core.logic.rgb

/** The sunlit paper-sculpture palette. */
object Palette {
    val IVORY = rgb(0xFFF3D6)
    val CYAN = rgb(0x46F6FF)
    val GOLD = rgb(0xFFD450)
    val CORAL = rgb(0xFF6579)
    val MINT = rgb(0x75FFD0)
    val LAVENDER = rgb(0xC6ACFF)
    val WHITE = rgb(0xFFFFFF)
    /** Cool facet for depth against ivory. */
    val SKY = rgb(0xBFE8FF)
    val PEACH = rgb(0xFFC9A8)
}

/**
 * Game units → stage metres. Course pieces bake the longitudinal [z] scale into their sizes and
 * offsets; proportional pieces (Pip, rewards, effects) use [xy] on every axis. The simulation is
 * never scaled.
 */
data class StageScale(val xy: Float, val z: Float) {
    companion object {
        val PREVIEW = StageScale(1f, 1f)
        val AR = StageScale(0.065f, 0.014f)
        val XR = StageScale(0.10f, 0.022f)
    }
}

/** Every pooled model. [course] pieces bake z scale; the rest stay proportionate. */
enum class RecipeId(val course: Boolean) {
    PIP(false), GHOST(false), SHADOW(false),
    CHUNK(true), FORK(true), BEACON_GOLD(false), BEACON_MINT(false), HALO(false),
    BOBBIN(true), RIPPLE(true), COMB(true),
    SPOOL(false), CAP_SHELL(false), CAP_DRAFT(false), CAP_DUET(false),
    MAST(true), BLADES(false), PINWHEEL(false), SAIL(false), BALLOON(false),
    WAVE(true), SHARD(false), RING(false), BUBBLE(false), BEAD(false),
}

/** Names of Pip's animated glTF nodes (one node per part). */
object PipNodes {
    const val WING_L = "wingL"
    const val WING_R = "wingR"
    const val EDGE_L = "edgeL"
    const val EDGE_R = "edgeR"
    const val STREAMER_A = "streamerA"
    const val STREAMER_B = "streamerB"
    val ANIMATED = listOf(WING_L, WING_R, EDGE_L, EDGE_R, STREAMER_A, STREAMER_B)

    /** Shoulder pivots and rest offsets, game units (Pip's local frame, feet at the origin). */
    val SHOULDER_L = Vec3(-0.20f, 0.74f, 0.02f)
    val SHOULDER_R = Vec3(0.20f, 0.74f, 0.02f)
    const val WING_SPAN = 0.62f
    const val WING_CHORD = 0.36f
    val STREAMER_ROOT_A = Vec3(-0.07f, 0.56f, 0.34f)
    val STREAMER_ROOT_B = Vec3(0.07f, 0.56f, 0.34f)
    const val STREAMER_LEN = 0.95f
}

/** Collision extents of each obstacle recipe, matching [Row.partsFor] (game units). */
object Extents {
    val BOBBIN = Vec3(Row.BOBBIN_W, Row.BOBBIN_H, Row.BOBBIN_D)
    val RIPPLE = Vec3(Row.FULL_W, Row.RIPPLE_H, Row.FULL_D)
    val COMB_LOW = Row.COMB_LOW
    val COMB_HIGH = Row.COMB_HIGH
    const val CHUNK_LEN = 6f
}

object Recipes {
    private fun rotZ(deg: Float) = Quats.axisAngle(Vec3(0f, 0f, 1f), Math.toRadians(deg.toDouble()).toFloat())
    private fun rotX(deg: Float) = Quats.axisAngle(Vec3(1f, 0f, 0f), Math.toRadians(deg.toDouble()).toFloat())
    private fun rotY(deg: Float) = Quats.yawDegrees(deg)

    private class B(val id: String, private val sx: Float, private val sy: Float, private val sz: Float) {
        val parts = ArrayList<PartSpec>()
        fun add(
            name: String, prim: Primitive, w: Float, h: Float, d: Float, x: Float, y: Float, z: Float, color: PartColor,
            emissive: Boolean = false, rot: Quat = Quat(),
        ) {
            parts += PartSpec(name, prim, Vec3(w * sx, h * sy, d * sz), Pose3(Vec3(x * sx, y * sy, z * sz), rot), color, emissive)
        }
        fun build() = Model(id, parts)
    }

    fun all(scale: StageScale): Map<RecipeId, Model> = RecipeId.entries.associateWith { model(it, scale) }

    fun model(id: RecipeId, scale: StageScale): Model {
        val b = if (id.course) B(id.name.lowercase(), scale.xy, scale.xy, scale.z) else B(id.name.lowercase(), scale.xy, scale.xy, scale.xy)
        when (id) {
            RecipeId.PIP -> pip(b)
            RecipeId.GHOST -> ghost(b)
            RecipeId.SHADOW -> b.add("oval", Primitive.CYLINDER, 0.78f, 0.012f, 0.56f, 0f, 0.006f, 0f, Palette.IVORY)
            RecipeId.CHUNK -> chunk(b)
            RecipeId.FORK -> fork(b)
            RecipeId.BEACON_GOLD -> beacon(b, Palette.GOLD, diamond = true)
            RecipeId.BEACON_MINT -> beacon(b, Palette.MINT, diamond = false)
            RecipeId.HALO -> b.add("halo", Primitive.CYLINDER, 0.9f, 0.03f, 0.9f, 0f, 0f, 0f, Palette.WHITE, true, rotX(90f))
            RecipeId.BOBBIN -> bobbin(b)
            RecipeId.RIPPLE -> ripple(b)
            RecipeId.COMB -> comb(b)
            RecipeId.SPOOL -> {
                b.add("thread", Primitive.CYLINDER, 0.40f, 0.26f, 0.40f, 0f, 0f, 0f, Palette.CORAL, rot = rotZ(90f))
                b.add("core", Primitive.CYLINDER, 0.20f, 0.36f, 0.20f, 0f, 0f, 0f, Palette.WHITE, true, rotZ(90f))
            }
            RecipeId.CAP_SHELL -> capsule(b, Palette.MINT, Palette.LAVENDER)
            RecipeId.CAP_DRAFT -> capsule(b, Palette.CYAN, Palette.WHITE)
            RecipeId.CAP_DUET -> capsule(b, Palette.GOLD, Palette.CORAL)
            RecipeId.MAST -> {
                b.add("mast", Primitive.CYLINDER, 0.18f, 7f, 0.18f, 0f, 3.5f, 0f, Palette.IVORY)
            }
            RecipeId.BLADES -> {
                b.add("bladeA", Primitive.BOX, 4.4f, 0.32f, 0.06f, 0f, 0f, 0f, Palette.IVORY, rot = rotZ(0f))
                b.add("bladeB", Primitive.BOX, 4.4f, 0.32f, 0.06f, 0f, 0f, 0f, Palette.SKY, rot = rotZ(90f))
            }
            RecipeId.PINWHEEL -> {
                b.add("stick", Primitive.BOX, 0.08f, 2.2f, 0.08f, 0f, -1.1f, 0f, Palette.IVORY)
                b.add("vaneA", Primitive.BOX, 1.4f, 1.4f, 0.04f, 0f, 0f, 0f, Palette.CORAL, rot = rotZ(45f))
                b.add("vaneB", Primitive.BOX, 0.5f, 0.5f, 0.06f, 0f, 0f, 0f, Palette.GOLD, true, rotZ(0f))
            }
            RecipeId.SAIL -> {
                b.add("boom", Primitive.BOX, 0.08f, 2.4f, 0.08f, 0f, 0f, 0f, Palette.IVORY)
                b.add("sail", Primitive.BOX, 1.3f, 1.9f, 0.04f, 0.68f, 0.15f, 0f, Palette.MINT, rot = rotY(10f))
                b.add("pennant", Primitive.BOX, 0.5f, 0.18f, 0.04f, 0.28f, 1.25f, 0f, Palette.CORAL, true)
            }
            RecipeId.BALLOON -> {
                b.add("envelope", Primitive.SPHERE, 1.5f, 1.8f, 1.5f, 0f, 0.6f, 0f, Palette.LAVENDER)
                b.add("band", Primitive.CYLINDER, 1.3f, 0.16f, 1.3f, 0f, 0.5f, 0f, Palette.GOLD, true)
                b.add("basket", Primitive.BOX, 0.4f, 0.32f, 0.4f, 0f, -0.75f, 0f, Palette.PEACH)
            }
            RecipeId.WAVE -> wave(b)
            RecipeId.SHARD -> b.add("shard", Primitive.BOX, 0.13f, 0.13f, 0.13f, 0f, 0f, 0f, Palette.GOLD, true, rotZ(45f))
            RecipeId.RING -> b.add("ring", Primitive.CYLINDER, 1.5f, 0.04f, 1.5f, 0f, 0f, 0f, Palette.MINT, true, rotX(90f))
            RecipeId.BUBBLE -> b.add("bubble", Primitive.CYLINDER, 1.05f, 0.06f, 1.05f, 0f, 0f, 0f, Palette.MINT, true)
            RecipeId.BEAD -> b.add("bead", Primitive.BOX, 0.08f, 0.08f, 0.08f, 0f, 0f, 0f, Palette.CYAN, true, rotZ(45f))
        }
        return b.build()
    }

    /** Pip, a folded paper swift. Faces −Z. Feet at the origin. */
    private fun pip(b: B) {
        // Faceted breast: warm main box with a cool ridge turned 45° along its spine.
        b.add("breast", Primitive.BOX, 0.40f, 0.42f, 0.62f, 0f, 0.64f, 0f, Palette.IVORY)
        b.add("ridge", Primitive.BOX, 0.26f, 0.26f, 0.64f, 0f, 0.84f, 0f, Palette.SKY, rot = rotZ(45f))
        b.add("head", Primitive.BOX, 0.30f, 0.28f, 0.30f, 0f, 0.92f, -0.30f, Palette.PEACH)
        b.add("beak", Primitive.CONE, 0.12f, 0.24f, 0.12f, 0f, 0.90f, -0.55f, Palette.GOLD, true, rotX(-90f))
        b.add("eye", Primitive.BOX, 0.32f, 0.05f, 0.05f, 0f, 0.97f, -0.42f, Palette.CYAN, true)
        // Wings: rest pose here; the renderer drives them through named nodes.
        val hs = PipNodes.WING_SPAN / 2
        b.add(PipNodes.WING_L, Primitive.BOX, PipNodes.WING_SPAN, 0.05f, PipNodes.WING_CHORD, PipNodes.SHOULDER_L.x - hs, PipNodes.SHOULDER_L.y, PipNodes.SHOULDER_L.z, Palette.LAVENDER)
        b.add(PipNodes.WING_R, Primitive.BOX, PipNodes.WING_SPAN, 0.05f, PipNodes.WING_CHORD, PipNodes.SHOULDER_R.x + hs, PipNodes.SHOULDER_R.y, PipNodes.SHOULDER_R.z, Palette.SKY)
        b.add(PipNodes.EDGE_L, Primitive.BOX, PipNodes.WING_SPAN, 0.07f, 0.07f, PipNodes.SHOULDER_L.x - hs, PipNodes.SHOULDER_L.y, PipNodes.SHOULDER_L.z - PipNodes.WING_CHORD / 2, Palette.GOLD, true)
        b.add(PipNodes.EDGE_R, Primitive.BOX, PipNodes.WING_SPAN, 0.07f, 0.07f, PipNodes.SHOULDER_R.x + hs, PipNodes.SHOULDER_R.y, PipNodes.SHOULDER_R.z - PipNodes.WING_CHORD / 2, Palette.GOLD, true)
        // Twin skate rails.
        b.add("skateL", Primitive.BOX, 0.06f, 0.06f, 0.72f, -0.12f, 0.05f, -0.02f, Palette.CYAN, true)
        b.add("skateR", Primitive.BOX, 0.06f, 0.06f, 0.72f, 0.12f, 0.05f, -0.02f, Palette.CYAN, true)
        b.add("legs", Primitive.BOX, 0.30f, 0.34f, 0.10f, 0f, 0.26f, 0f, Palette.PEACH)
        // Forked streamer, two tapering strips.
        val l = PipNodes.STREAMER_LEN
        b.add(PipNodes.STREAMER_A, Primitive.BOX, 0.09f, 0.025f, l, PipNodes.STREAMER_ROOT_A.x, PipNodes.STREAMER_ROOT_A.y, PipNodes.STREAMER_ROOT_A.z + l / 2, Palette.CORAL, true)
        b.add(PipNodes.STREAMER_B, Primitive.BOX, 0.06f, 0.025f, l * 0.8f, PipNodes.STREAMER_ROOT_B.x, PipNodes.STREAMER_ROOT_B.y, PipNodes.STREAMER_ROOT_B.z + l * 0.4f, Palette.GOLD, true)
    }

    private fun ghost(b: B) {
        b.add("body", Primitive.BOX, 0.36f, 0.60f, 0.56f, 0f, 0.66f, 0f, Palette.MINT, true)
        b.add("wings", Primitive.BOX, 1.40f, 0.04f, 0.30f, 0f, 0.76f, 0.02f, Palette.MINT, true)
        b.add("skates", Primitive.BOX, 0.30f, 0.04f, 0.66f, 0f, 0.04f, 0f, Palette.MINT, true)
    }

    /** 6 m track chunk: three ivory ribbons, two luminous seams, one diagonal stitch. */
    private fun chunk(b: B) {
        val len = Extents.CHUNK_LEN
        for (l in -1..1) b.add("ribbon$l", Primitive.BOX, 1.08f, 0.07f, len, Tuning.laneX(l), -0.035f, 0f, if (l == 0) Palette.IVORY else Palette.PEACH)
        b.add("seamL", Primitive.BOX, 0.07f, 0.05f, len, -0.7f, -0.02f, 0f, Palette.CYAN, true)
        b.add("seamR", Primitive.BOX, 0.07f, 0.05f, len, 0.7f, -0.02f, 0f, Palette.CYAN, true)
        b.add("stitch", Primitive.BOX, 3.6f, 0.03f, 0.08f, 0f, 0.005f, 0f, Palette.GOLD, true, rotY(18f))
    }

    /** Fork overlay: a lit Y with splayed strips and a divider so there is no straight exit. */
    private fun fork(b: B) {
        b.add("armL", Primitive.BOX, 1.2f, 0.06f, 7f, -1.6f, 0.01f, -3.2f, Palette.LAVENDER, rot = rotY(16f))
        b.add("armR", Primitive.BOX, 1.2f, 0.06f, 7f, 1.6f, 0.01f, -3.2f, Palette.LAVENDER, rot = rotY(-16f))
        b.add("divider", Primitive.BOX, 0.5f, 1.4f, 1.6f, 0f, 0.7f, -1.6f, Palette.CORAL, true)
        b.add("vaneL", Primitive.CONE, 0.6f, 0.9f, 0.12f, -1.2f, 1.2f, -1.0f, Palette.CYAN, true, rotZ(90f))
        b.add("vaneR", Primitive.CONE, 0.6f, 0.9f, 0.12f, 1.2f, 1.2f, -1.0f, Palette.CYAN, true, rotZ(-90f))
    }

    private fun beacon(b: B, color: PartColor, diamond: Boolean) {
        if (diamond) b.add("glyph", Primitive.BOX, 0.62f, 0.62f, 0.12f, 0f, 0f, 0f, color, true, rotZ(45f))
        else b.add("glyph", Primitive.CYLINDER, 0.72f, 0.14f, 0.72f, 0f, 0f, 0f, color, true, rotX(90f))
        b.add("pin", Primitive.BOX, 0.08f, 1.2f, 0.08f, 0f, -0.9f, 0f, Palette.IVORY)
    }

    /** Tall striped bobbin blocking one lane. Visual extents never exceed the collision box. */
    private fun bobbin(b: B) {
        val e = Extents.BOBBIN
        b.add("body", Primitive.CYLINDER, 0.86f, e.y - 0.4f, e.z * 0.9f, 0f, e.y / 2, 0f, Palette.CORAL)
        b.add("flangeTop", Primitive.CYLINDER, e.x, 0.2f, e.z, 0f, e.y - 0.1f, 0f, Palette.GOLD)
        b.add("flangeBottom", Primitive.CYLINDER, e.x, 0.2f, e.z, 0f, 0.1f, 0f, Palette.GOLD)
        b.add("stripeA", Primitive.BOX, 0.92f, 0.12f, 0.04f, 0f, e.y * 0.38f, -e.z / 2 + 0.03f, Palette.WHITE, true, rotZ(28f))
        b.add("stripeB", Primitive.BOX, 0.92f, 0.12f, 0.04f, 0f, e.y * 0.64f, -e.z / 2 + 0.03f, Palette.WHITE, true, rotZ(28f))
    }

    /** Full-width rising fold with paired up wedges. */
    private fun ripple(b: B) {
        val e = Extents.RIPPLE
        b.add("fold", Primitive.BOX, e.x, 0.30f, e.z, 0f, 0.15f, 0f, Palette.LAVENDER)
        b.add("crest", Primitive.BOX, e.x, 0.06f, e.z, 0f, e.y - 0.03f, 0f, Palette.CYAN, true)
        for ((i, x) in listOf(-1.4f, 0f, 1.4f).withIndex()) {
            b.add("wedge$i", Primitive.BOX, 0.22f, 0.22f, e.z * 0.9f, x, 0.29f, 0f, Palette.GOLD, true, rotZ(45f))
        }
    }

    /** Full-width hanging comb from 0.62 to 3.0 with downward teeth. */
    private fun comb(b: B) {
        val w = Row.FULL_W; val d = Row.FULL_D
        b.add("bar", Primitive.BOX, w, 0.40f, d, 0f, Extents.COMB_HIGH - 0.2f, 0f, Palette.MINT)
        b.add("edge", Primitive.BOX, w, 0.08f, d, 0f, Extents.COMB_LOW + 0.04f, 0f, Palette.CORAL, true)
        val teeth = 7
        for (i in 0 until teeth) {
            val x = -w / 2 + 0.3f + i * (w - 0.6f) / (teeth - 1)
            val top = Extents.COMB_HIGH - 0.4f; val bottom = Extents.COMB_LOW + 0.08f
            b.add("tooth$i", Primitive.BOX, 0.14f, top - bottom, d * 0.7f, x, (top + bottom) / 2, 0f, if (i % 2 == 0) Palette.IVORY else Palette.SKY)
        }
    }

    private fun capsule(b: B, body: PartColor, band: PartColor) {
        b.add("body", Primitive.CYLINDER, 0.42f, 0.42f, 0.42f, 0f, 0f, 0f, body, true)
        b.add("band", Primitive.CYLINDER, 0.50f, 0.10f, 0.50f, 0f, 0f, 0f, band, true)
    }

    /** The pursuing squall: a jagged coral wave across the course. */
    private fun wave(b: B) {
        for (i in 0 until 4) {
            val x = -1.8f + i * 1.2f
            b.add("crest$i", Primitive.BOX, 1.0f, 1.0f, 0.3f, x, 0.9f + (i % 2) * 0.35f, 0f, if (i % 2 == 0) Palette.CORAL else Palette.LAVENDER, true, rotZ(45f))
        }
    }
}
