package com.ardemos.wobblestack.engine

import com.ardemos.core.logic.Pose3
import com.ardemos.core.logic.Ray
import com.ardemos.core.logic.Vec3
import com.ardemos.core.logic.pickParts
import com.ardemos.wobblestack.engine.rules.BlockId
import com.ardemos.wobblestack.engine.rules.RulesConfig
import com.ardemos.wobblestack.engine.rules.TowerGame
import com.ardemos.wobblestack.engine.stability.Collapse
import com.ardemos.wobblestack.engine.stability.Keyframe
import com.ardemos.wobblestack.engine.stability.MoveResult
import com.ardemos.wobblestack.engine.stability.TowerState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PickingAndCollapseTest {
    private val cfg = RulesConfig.DEFAULT

    @Test
    fun rayThroughBlockCentreHitsThatBlock() {
        val g = TowerGame.newGame(1L, cfg, listOf("a", "b"))
        // Level 4 is even: long axis along x, blocks side by side across z. A ray along +x at
        // the target's height and z travels down that block's length and hits only it.
        val target = BlockId(4, 1)
        val pose = g.blockPose(target)
        val ray = Ray(Vec3(-0.5f, pose.translation.y, pose.translation.z), Vec3(1f, 0f, 0f))
        val specs = g.standingParts().map { (b, p) ->
            com.ardemos.core.logic.PartSpec(
                id = b.id.toString(),
                primitive = com.ardemos.core.logic.Primitive.BOX,
                size = cfg.blockSize,
                localPose = p,
                color = com.ardemos.core.logic.PartColor(0xFFFFFFFF.toInt()),
            ) to p
        }
        val hitId = pickParts(specs, ray)
        assertEquals(target.toString(), hitId)
    }

    @Test
    fun rayThroughGapHitsBlockBehind() {
        val g = TowerGame.newGame(1L, cfg, listOf("a", "b"))
        // Pull level 4's middle directly (legal: level 4 < highest complete 17). Level 4 is
        // even (blocks along x), so the gap is at x=0. A ray along +z at x=0 passes through
        // the gap and hits level 3's middle block behind it (level 3 is odd, blocks along z,
        // its middle block sits at x=0).
        var s = g.state
        s = (s.applyPull(BlockId(4, 1), 0.5) as MoveResult.Ok).state
        assertTrue(!s.isPresent(BlockId(4, 1)))
        // Looking straight down through the gap at x=0, z=0: level 4's middle is gone, so the
        // first block hit is level 3's middle (odd level: long axis z, centred at x=0).
        val above = s.blockPose(BlockId(4, 1)).translation
        val ray = Ray(Vec3(0f, above.y, 0f), Vec3(0f, -1f, 0f)) // start inside the gap
        val specs = s.standingBlocks().map { b ->
            com.ardemos.core.logic.PartSpec(
                id = b.id.toString(),
                primitive = com.ardemos.core.logic.Primitive.BOX,
                size = cfg.blockSize,
                localPose = s.blockPose(b.id),
                color = com.ardemos.core.logic.PartColor(0xFFFFFFFF.toInt()),
            ) to s.blockPose(b.id)
        }
        val hit = pickParts(specs, ray)
        assertEquals(BlockId(3, 1).toString(), hit)
    }

    @Test
    fun rayMissReturnsNull() {
        val g = TowerGame.newGame(1L, cfg, listOf("a", "b"))
        val ray = Ray(Vec3(10f, 10f, 10f), Vec3(0f, 0f, 1f))
        val specs = g.standingParts().map { (b, p) ->
            com.ardemos.core.logic.PartSpec(
                id = b.id.toString(),
                primitive = com.ardemos.core.logic.Primitive.BOX,
                size = cfg.blockSize,
                localPose = p,
                color = com.ardemos.core.logic.PartColor(0xFFFFFFFF.toInt()),
            ) to p
        }
        assertNull(pickParts(specs, ray))
    }

    @Test
    fun collapseTrajectoriesAreDeterministicAndCoverAllBlocks() {
        val g = TowerGame.newGame(3L, cfg, listOf("a", "b"))
        val s = g.state
        val t1 = Collapse.trajectories(s, 5, 99L)
        val t2 = Collapse.trajectories(s, 5, 99L)
        assertEquals(t1.size, t2.size)
        assertEquals(t1.size, s.standingBlocks().size)
        for ((a, b) in t1.zip(t2)) {
            assertEquals(a.blockId, b.blockId)
            assertEquals(a.keyframes.size, b.keyframes.size)
            for ((ka, kb) in a.keyframes.zip(b.keyframes)) {
                assertEquals(ka.time, kb.time, 1e-6f)
                assertEquals(ka.pose.translation.x, kb.pose.translation.x, 1e-6f)
                assertEquals(ka.pose.translation.y, kb.pose.translation.y, 1e-6f)
                assertEquals(ka.pose.translation.z, kb.pose.translation.z, 1e-6f)
            }
        }
        // First keyframe at t=0 is the rest pose; last at ~1.5 s.
        val first = t1.first().keyframes.first()
        assertEquals(0f, first.time, 1e-6f)
        val last = t1.first().keyframes.last()
        assertTrue(last.time in 1.4f..1.6f)
    }

    @Test
    fun collapseTrajectoriesStartAtRestAndEndLower() {
        val g = TowerGame.newGame(3L, cfg, listOf("a", "b"))
        val s = g.state
        val trajs = Collapse.trajectories(s, 5, 99L)
        for (t in trajs) {
            val rest = s.blockPose(t.blockId)
            val k0 = t.keyframes.first()
            assertEquals(rest.translation.x, k0.pose.translation.x, 1e-4f)
            assertEquals(rest.translation.y, k0.pose.translation.y, 1e-4f)
            assertEquals(rest.translation.z, k0.pose.translation.z, 1e-4f)
            val last = t.keyframes.last()
            assertTrue("block ${t.blockId} should end no higher", last.pose.translation.y <= k0.pose.translation.y + 1e-4f)
        }
    }

    @Test
    fun noForbiddenStringAnywhereInModule() {
        // Grep-style guard: the module source tree must not contain the forbidden word.
        val root = java.io.File("src")
        assertTrue(root.exists())
        val needle = "j" + "enga"
        val bad = root.walkTopDown().filter { it.isFile && it.extension in setOf("kt", "xml", "json") }
            .filter { it.readText().contains(needle, ignoreCase = true) }
            .toList()
        assertTrue("found forbidden string in: $bad", bad.isEmpty())
    }
}