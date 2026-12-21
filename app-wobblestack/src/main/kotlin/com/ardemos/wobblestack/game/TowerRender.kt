package com.ardemos.wobblestack.game

import com.ardemos.core.logic.Model
import com.ardemos.core.logic.PartColor
import com.ardemos.core.logic.PartSpec
import com.ardemos.core.logic.Pose3
import com.ardemos.core.logic.Primitive
import com.ardemos.core.logic.Quat
import com.ardemos.core.logic.Quats
import com.ardemos.core.logic.Vec3
import com.ardemos.core.logic.lerp
import com.ardemos.core.logic.normalized
import com.ardemos.core.logic.rgb
import com.ardemos.core.logic.rotate
import com.ardemos.core.xr.PlacedModel
import com.ardemos.wobblestack.engine.rules.BlockId
import com.ardemos.wobblestack.engine.rules.MixHash
import com.ardemos.wobblestack.engine.rules.RiskBand
import com.ardemos.wobblestack.engine.rules.RulesConfig
import com.ardemos.wobblestack.engine.stability.BlockTrajectory
import com.ardemos.wobblestack.engine.stability.TowerState
import kotlin.math.PI
import kotlin.math.sin

/** Colours shared by the renderer and the HUD. */
object TowerColors {
    val WOOD = intArrayOf(0xD9A86E, 0xC8955C, 0xE3B985, 0xBF8A52, 0xD2A066, 0xE8C495)
    const val SAFE = 0xFF4CE0A0.toInt()
    const val RISKY = 0xFFFFC25C.toInt()
    const val RECKLESS = 0xFFFF5C7A.toInt()
    const val EYE = 0xFF7CF7FF.toInt()
    const val GHOST = 0x887CF7FF.toInt()

    fun forBand(b: RiskBand?) = when (b) {
        RiskBand.SAFE, null -> SAFE
        RiskBand.RISKY -> RISKY
        RiskBand.RECKLESS -> RECKLESS
    }
}

fun blockPartId(id: BlockId) = "b${id.index}"
fun slotPartId(slot: Int) = "slot$slot"
fun parseBlockPart(partId: String): BlockId? = partId.removePrefix("b").toIntOrNull()?.takeIf { partId.startsWith("b") }?.let { BlockId(it / 3, it % 3) }
fun parseSlotPart(partId: String): Int? = partId.removePrefix("slot").toIntOrNull()?.takeIf { partId.startsWith("slot") }

const val TOWER_KEY = "tower"
const val GHOST_KEY = "ghosts"

/**
 * Builds the stage models for one frame. Pure: (ui, time) -> models. Every pose is in metres at
 * 1x; [scale] is applied by the stage through [PlacedModel.scale].
 */
object TowerRender {
    private val cfg = RulesConfig.DEFAULT
    private val blockSize = cfg.blockSize

    private fun woodFor(id: BlockId): PartColor {
        val i = (MixHash.unit(0xB10CL, id.index) * TowerColors.WOOD.size).toInt().coerceIn(0, TowerColors.WOOD.size - 1)
        return rgb(TowerColors.WOOD[i])
    }

    /** Where the held block hovers while its player chooses a slot. */
    fun hoverPose(state: TowerState, held: BlockId, nowMs: Long): Pose3 {
        val lv = state.placeLevel
        val target = state.blockPose(BlockId(lv, 1))
        val bob = sin(nowMs / 420.0 * PI).toFloat() * 0.004f
        val spin = Quats.yawDegrees(sin(nowMs / 900.0).toFloat() * 8f)
        return Pose3(Vec3(0f, target.translation.y + cfg.blockHeight * 3.2f + bob, 0f), (spin * target.rotation).normalized())
    }

    private fun pullOutPose(state: TowerState, id: BlockId, t: Float): Pose3 {
        val rest = state.blockPose(id)
        // Slide out along the block's long axis (x in its local frame), then lift slightly.
        val ease = t * t * (3 - 2 * t)
        val along = rest.rotation.rotate(Vec3(1f, 0f, 0f)) * (cfg.blockWidth * 1.25f * ease)
        val lift = Vec3(0f, cfg.blockHeight * 1.5f * ((t - 0.6f).coerceAtLeast(0f) / 0.4f), 0f)
        return Pose3(rest.translation + along + lift, rest.rotation)
    }

    private fun interpolate(tr: BlockTrajectory, seconds: Float): Pose3 {
        val k = tr.keyframes
        if (seconds <= k.first().time) return k.first().pose
        if (seconds >= k.last().time) return k.last().pose
        val i = k.indexOfLast { it.time <= seconds }.coerceIn(0, k.size - 2)
        val a = k[i]; val b = k[i + 1]
        val f = ((seconds - a.time) / (b.time - a.time)).coerceIn(0f, 1f)
        val qa = a.pose.rotation; var qb = b.pose.rotation
        if (qa.x * qb.x + qa.y * qb.y + qa.z * qb.z + qa.w * qb.w < 0) qb = Quat(-qb.x, -qb.y, -qb.z, -qb.w)
        val q = Quat(lerp(qa.x, qb.x, f), lerp(qa.y, qb.y, f), lerp(qa.z, qb.z, f), lerp(qa.w, qb.w, f)).normalized()
        return Pose3(lerp(a.pose.translation, b.pose.translation, f), q)
    }

    fun models(ui: MatchUi, nowMs: Long, scale: Float, showGhosts: Boolean): List<PlacedModel> {
        val game = ui.game
        val state = game.state
        val anim = ui.anim
        val parts = ArrayList<PartSpec>(60)
        val highlighted = HashSet<String>()
        var highlightColor = TowerColors.SAFE

        // A dark walnut base plate so the tower has presence on any table.
        parts += PartSpec("base", Primitive.CYLINDER, Vec3(0.16f, 0.006f, 0.16f), Pose3(Vec3(0f, -0.003f, 0f)), rgb(0x5A3A22))
        parts += PartSpec("ring", Primitive.CYLINDER, Vec3(0.165f, 0.003f, 0.165f), Pose3(Vec3(0f, -0.0055f, 0f)), rgb(0xFFB547), emissive = true)

        if (anim is Anim.Topple) {
            val secs = (nowMs - anim.startMs) / 1000f
            for (tr in anim.trajectories) {
                parts += PartSpec(blockPartId(tr.blockId), Primitive.BOX, blockSize, interpolate(tr, secs), woodFor(tr.blockId))
            }
            return listOf(PlacedModel(TOWER_KEY, Model(TOWER_KEY, parts), scale = scale, pickable = false))
        }

        val pulling = (anim as? Anim.PullOut)?.block
        val placing = anim as? Anim.PlaceIn
        for (block in state.standingBlocks()) {
            val id = block.id
            val pose = if (id == pulling) pullOutPose(state, id, anim!!.progress(nowMs)) else state.blockPose(id)
            parts += PartSpec(blockPartId(id), Primitive.BOX, blockSize, pose, woodFor(id))
        }
        // The held block: hovering (choosing a slot) or flying to its target.
        val held = game.heldBlock
        if (placing != null) {
            val from = hoverPose(state, placing.block, placing.startMs)
            val to = state.blockPose(placing.target)
            val t = placing.progress(nowMs)
            val ease = 1 - (1 - t) * (1 - t)
            val drop = Vec3(0f, (1 - ease) * cfg.blockHeight * 2f, 0f)
            val pos = lerp(from.translation, to.translation, ease) + drop
            parts += PartSpec(blockPartId(placing.block), Primitive.BOX, blockSize, Pose3(pos, to.rotation), woodFor(placing.block))
        } else if (held != null && pulling == null) {
            parts += PartSpec(blockPartId(held), Primitive.BOX, blockSize, hoverPose(state, held, nowMs), woodFor(held))
        }

        ui.selected?.let { highlighted += blockPartId(it); highlightColor = TowerColors.forBand(ui.selectedRisk?.band) }
        ui.eyeing?.let {
            // Pulse between wood and cyan while the opponent eyes a block.
            if ((nowMs / 260) % 2 == 0L) { highlighted += blockPartId(it); highlightColor = TowerColors.EYE }
        }

        val out = mutableListOf(
            PlacedModel(TOWER_KEY, Model(TOWER_KEY, parts), scale = scale, highlightedParts = highlighted, highlightColor = highlightColor),
        )
        if (showGhosts && held != null && anim == null) {
            val ghosts = game.legalSlots().map { slot ->
                val p = game.placePose(slot)
                // Geometry stays constant (XR reuses the glTF); only the pose bobs.
                val bob = Vec3(0f, 0.002f * sin(nowMs / 300.0 + slot).toFloat(), 0f)
                PartSpec(slotPartId(slot), Primitive.BOX, blockSize, Pose3(p.translation + bob, p.rotation), PartColor(TowerColors.GHOST), emissive = true)
            }
            out += PlacedModel(GHOST_KEY, Model(GHOST_KEY, ghosts), scale = scale)
        }
        return out
    }

    /** Stage-local point just above a block (for the risk chip), at [scale]. */
    fun labelPoint(state: TowerState, id: BlockId, scale: Float): Vec3 {
        val p = state.blockPose(id).translation
        val out = p + state.blockPose(id).rotation.rotate(Vec3(cfg.blockWidth * 0.55f, 0f, 0f))
        return Vec3(out.x * scale, (out.y + cfg.blockHeight) * scale, out.z * scale)
    }

    /** Height of the tower in metres at 1x (for camera framing). */
    fun height(state: TowerState): Float = (state.levelCount + 2) * cfg.blockHeight
}
