package com.ardemos.wobblestack.engine.stability

import com.ardemos.core.logic.Pose3
import com.ardemos.core.logic.Quat
import com.ardemos.core.logic.Quats
import com.ardemos.core.logic.Vec3
import com.ardemos.wobblestack.engine.rules.BlockId
import com.ardemos.wobblestack.engine.rules.MixHash
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** One keyframe of a tumbling block: time in seconds from collapse start, and the pose. */
data class Keyframe(val time: Float, val pose: Pose3)

/** The scripted tumble of one block. */
data class BlockTrajectory(val blockId: BlockId, val keyframes: List<Keyframe>)

/**
 * Scripted collapse animation data: a pure function of (state, failingLevel, seed) turning
 * the standing tower into per-block tumble keyframes over about 1.5 s. Cosmetic only; the
 * renderer plays them. Deterministic for the same inputs.
 */
object Collapse {
    const val DURATION = 1.5f
    private val KEYFRAME_TIMES = floatArrayOf(0f, 0.3f, 0.6f, 0.9f, 1.2f, 1.5f)

    fun trajectories(state: TowerState, failingLevel: Int, seed: Long): List<BlockTrajectory> {
        val blocks = state.standingBlocks()
        if (blocks.isEmpty()) return emptyList()
        val rng = Random(seed)
        val out = ArrayList<BlockTrajectory>(blocks.size)
        for (b in blocks) {
            val rest = state.blockPose(b.id)
            val above = b.level >= failingLevel
            val dir = if (MixHash.unit(seed, b.id.index) < 0.5) -1f else 1f
            val spinAxis = Quats.axisAngle(
                Vec3(if (rng.nextBoolean()) 1f else 0f, 0f, if (rng.nextBoolean()) 1f else 0f),
                (1.2 + rng.nextFloat() * 2.2).toFloat() * dir,
            )
            val drift = Vec3(
                (rng.nextFloat() - 0.5f).toFloat() * 0.06f * dir,
                0f,
                (rng.nextFloat() - 0.5f).toFloat() * 0.06f,
            )
            val fallSpeed = if (above) 0.5f + rng.nextFloat() * 0.4f else 0.15f + rng.nextFloat() * 0.2f
            val startDelay = if (above) 0f else (0.05f * (failingLevel - b.level)).coerceAtMost(0.5f)
            val frames = ArrayList<Keyframe>(KEYFRAME_TIMES.size)
            for (t in KEYFRAME_TIMES) {
                val local = ((t - startDelay) / (DURATION - startDelay)).coerceIn(0f, 1f)
                val eased = local * local
                val drop = -fallSpeed * eased * DURATION * 0.5f
                val ground = -rest.translation.y + 0.004f
                val y = (rest.translation.y + drop * DURATION).coerceAtLeast(ground)
                val pos = Vec3(
                    rest.translation.x + drift.x * local * DURATION,
                    y,
                    rest.translation.z + drift.z * local * DURATION,
                )
                val angle = spinAxis.w * 2f * local // crude but deterministic tumble amount
                val rot = if (local == 0f) rest.rotation
                else Quats.axisAngle(axisOf(spinAxis), angle) * rest.rotation
                frames += Keyframe(t, Pose3(pos, normalise(rot)))
            }
            out += BlockTrajectory(b.id, frames)
        }
        return out
    }

    private fun axisOf(q: Quat): Vec3 {
        val s = kotlin.math.sqrt(1f - q.w * q.w)
        return if (s < 1e-4f) Vec3(0f, 1f, 0f) else Vec3(q.x / s, q.y / s, q.z / s)
    }

    private fun normalise(q: Quat): Quat {
        val n = kotlin.math.sqrt(q.x * q.x + q.y * q.y + q.z * q.z + q.w * q.w)
        return if (n < 1e-6f) Quat() else Quat(q.x / n, q.y / n, q.z / n, q.w / n)
    }
}