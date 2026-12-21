package com.ardemos.kitewake.engine

import com.ardemos.core.logic.GlbWriter
import com.ardemos.core.logic.Meshes
import com.ardemos.core.logic.Primitive
import com.ardemos.core.logic.bounds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class RecipesTest {
    private val scales = listOf(StageScale.PREVIEW, StageScale.AR, StageScale.XR)

    @Test
    fun uniqueIdsAndFiniteSizesForEveryRecipeAndScale() {
        for (s in scales) for ((id, m) in Recipes.all(s)) {
            assertEquals("$id", m.parts.size, m.parts.map { it.id }.toSet().size)
            for (p in m.parts) {
                assertTrue("$id/${p.id}", p.size.x > 0f && p.size.y > 0f && p.size.z > 0f)
                assertTrue(p.size.x.isFinite() && p.size.y.isFinite() && p.size.z.isFinite())
                val t = p.localPose.translation
                assertTrue(t.x.isFinite() && t.y.isFinite() && t.z.isFinite())
            }
        }
    }

    @Test
    fun obstacleVisualsStayWithinTheirCollisionExtents() {
        val m = Recipes.all(StageScale.PREVIEW)
        val eps = 1e-3f
        val bob = m.getValue(RecipeId.BOBBIN).bounds()
        assertTrue(bob.max.x <= Row.BOBBIN_W / 2 + eps && bob.min.x >= -Row.BOBBIN_W / 2 - eps)
        assertTrue(bob.max.y <= Row.BOBBIN_H + eps && bob.min.y >= -eps)
        assertTrue(bob.max.z <= Row.BOBBIN_D / 2 + eps && bob.min.z >= -Row.BOBBIN_D / 2 - eps)
        val rip = m.getValue(RecipeId.RIPPLE).bounds()
        assertTrue(rip.max.y <= Row.RIPPLE_H + eps && rip.max.x <= Row.FULL_W / 2 + eps)
        val comb = m.getValue(RecipeId.COMB).bounds()
        assertTrue(comb.min.y >= Row.COMB_LOW - eps && comb.max.y <= Row.COMB_HIGH + eps)
        // Warnings are emissive, so they read on glasses and phones alike.
        assertTrue(m.getValue(RecipeId.COMB).parts.any { it.emissive && it.id == "edge" })
    }

    @Test
    fun courseRecipesBakeLongitudinalScaleAndPipStaysProportionate() {
        val chunkPreview = Recipes.model(RecipeId.CHUNK, StageScale.PREVIEW).parts.first { it.id == "ribbon0" }
        val chunkXr = Recipes.model(RecipeId.CHUNK, StageScale.XR).parts.first { it.id == "ribbon0" }
        assertEquals(chunkPreview.size.z * StageScale.XR.z, chunkXr.size.z, 1e-5f)
        assertEquals(chunkPreview.size.x * StageScale.XR.xy, chunkXr.size.x, 1e-5f)
        val pipXr = Recipes.model(RecipeId.PIP, StageScale.XR).parts.first { it.id == "breast" }
        assertEquals(0.40f * 0.10f, pipXr.size.x, 1e-6f)
        assertEquals(0.62f * 0.10f, pipXr.size.z, 1e-6f)
    }

    private fun glbJson(bytes: ByteArray): String {
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0x46546C67, b.getInt(0))
        assertEquals(bytes.size, b.getInt(8))
        val len = b.getInt(12)
        return String(bytes, 20, len, Charsets.UTF_8)
    }

    @Test
    fun everyRecipeWritesAValidGlbWithNamedAnimatedNodes() {
        for (s in scales) for ((id, m) in Recipes.all(s)) {
            val json = glbJson(GlbWriter.write(m))
            assertTrue("$id", json.contains("\"nodes\""))
            for (p in m.parts) assertTrue("$id ${p.id}", json.contains("\"name\":\"${p.id}\""))
        }
        val pip = Recipes.model(RecipeId.PIP, StageScale.XR)
        for (n in PipNodes.ANIMATED) assertTrue(n, pip.parts.any { it.id == n })
    }

    @Test
    fun animatedPipNodesHaveFinitePosesEveryFrame() {
        val run = Run(RunConfig(1L, Playlist.FREE))
        val f = RenderFrame()
        val cmds = ArrayList<Command>()
        repeat(1200) {
            Autopilot.decide(run, cmds)
            f.onEvents(run, run.tick(cmds))
            f.build(run, 0.5f, RenderSettings())
            for (n in PipNodes.ANIMATED) {
                val p = f.pipNodes[n]!!
                assertTrue(p.translation.x.isFinite() && p.rotation.w.isFinite())
            }
            for (pool in f.slots) for (sl in pool) if (sl.visible) {
                val len = sl.qx * sl.qx + sl.qy * sl.qy + sl.qz * sl.qz + sl.qw * sl.qw
                assertEquals(1f, len, 1e-3f)
            }
        }
    }

    @Test
    fun chunksCoverMinusFortyToPlusFourAtEveryPhase() {
        val run = Run(RunConfig(2L, Playlist.FREE))
        val f = RenderFrame()
        var phase = 0
        while (phase < 2000) {
            run.tick(emptyList()).let { f.onEvents(run, it) }
            if (run.phase != RunPhase.RUNNING) break
            for (a in listOf(0f, 0.33f, 0.99f)) {
                f.build(run, a, RenderSettings())
                val spans = f.slots(RecipeId.CHUNK).filter { it.visible }.map { it.z - 3f to it.z + 3f }.sortedBy { it.first }
                assertTrue(spans.first().first <= -Tuning.RENDER_AHEAD_M)
                assertTrue(spans.last().second >= Tuning.RENDER_BEHIND_M)
                for (i in 1 until spans.size) assertTrue(spans[i].first <= spans[i - 1].second + 1e-3f)
            }
            phase++
        }
    }

    @Test
    fun worstCaseVisibleBudget() {
        val models = Recipes.all(StageScale.XR)
        assertTrue("roots ${Pools.TOTAL}", Pools.TOTAL <= 96)
        val parts = RenderFrame.worstCaseParts(models)
        assertTrue("parts $parts", parts <= 200)
        var tris = 0; var spheres = 0
        for ((id, n) in Pools.CAPACITY) for (p in models.getValue(id).parts) {
            tris += n * Meshes.of(p.primitive, p.size).indices.size / 3
            if (p.primitive == Primitive.SPHERE) spheres += n
        }
        assertTrue("triangles $tris", tris <= 35_000)
        assertTrue("spheres $spheres", spheres <= 4)
        val materials = models.values.flatMap { m -> m.parts.map { it.color.argb to it.emissive } }.toSet()
        assertTrue("materials ${materials.size}", materials.size <= 24)
    }

    @Test
    fun liveFramesStayWithinPoolCaps() {
        val run = Run(RunConfig(3L, Playlist.FREE))
        val f = RenderFrame()
        val cmds = ArrayList<Command>()
        val s = RenderSettings()
        repeat(60 * 200) {
            Autopilot.decide(run, cmds)
            f.onEvents(run, run.tick(cmds))
            if (it % 5 == 0) {
                f.build(run, 1f, s)
                // Every hazard within 40 m is drawn: none culled by full pools.
                val hazards = run.course.rows.filter { r -> r.isObstacle && run.aheadM(r.distMm) in 0f..Tuning.RENDER_AHEAD_M }
                val bobbins = hazards.sumOf { r -> if (r.kind == RowKind.TWIN) 2L else if (r.kind == RowKind.SINGLE) 1L else 0L }
                assertEquals(bobbins.toInt(), f.slots(RecipeId.BOBBIN).count { sl -> sl.visible && sl.z <= 0f })
            }
        }
    }
}
