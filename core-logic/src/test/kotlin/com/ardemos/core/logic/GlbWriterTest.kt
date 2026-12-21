package com.ardemos.core.logic

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class GlbWriterTest {
    private val model = Model(
        "lamp",
        listOf(
            PartSpec("base", Primitive.CYLINDER, Vec3(0.3f, 0.03f, 0.3f), Pose3(Vec3(0f, 0.015f, 0f)), rgb(0x333333)),
            PartSpec("pole", Primitive.BOX, Vec3(0.03f, 1.4f, 0.03f), Pose3(Vec3(0f, 0.73f, 0f)), rgb(0xC0C0C0)),
            PartSpec("shade", Primitive.CONE, Vec3(0.4f, 0.3f, 0.4f), Pose3(Vec3(0f, 1.5f, 0f), Quats.yawDegrees(30f)), rgb(0xFFE2A8), emissive = true),
            PartSpec("bulb", Primitive.SPHERE, Vec3(0.08f, 0.08f, 0.08f), Pose3(Vec3(0f, 1.42f, 0f)), rgb(0xFFE2A8), emissive = true),
        ),
    )

    private fun chunks(glb: ByteArray): Pair<JsonObject, ByteArray> {
        val bb = ByteBuffer.wrap(glb).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0x46546C67, bb.int)
        assertEquals(2, bb.int)
        assertEquals(glb.size, bb.int)
        val jsonLen = bb.int
        assertEquals(0x4E4F534A, bb.int)
        assertEquals(0, jsonLen % 4)
        val jsonBytes = ByteArray(jsonLen).also { bb.get(it) }
        val binLen = bb.int
        assertEquals(0x004E4942, bb.int)
        assertEquals(0, binLen % 4)
        val bin = ByteArray(binLen).also { bb.get(it) }
        assertEquals(0, bb.remaining())
        return Json.parseToJsonElement(jsonBytes.decodeToString()).jsonObject to bin
    }

    @Test fun headerAndChunksAreValid() {
        val (json, bin) = chunks(GlbWriter.write(model))
        assertEquals("2.0", json["asset"]!!.jsonObject["version"]!!.jsonPrimitive.content)
        assertEquals(bin.size, json["buffers"]!!.jsonArray[0].jsonObject["byteLength"]!!.jsonPrimitive.int)
    }

    @Test fun oneNodePerPartUnderRoot() {
        val (json, _) = chunks(GlbWriter.write(model))
        val nodes = json["nodes"]!!.jsonArray
        assertEquals(model.parts.size + 1, nodes.size)
        assertEquals("lamp", nodes[0].jsonObject["name"]!!.jsonPrimitive.content)
        assertEquals(model.parts.size, nodes[0].jsonObject["children"]!!.jsonArray.size)
        assertEquals(listOf("base", "pole", "shade", "bulb"), nodes.drop(1).map { it.jsonObject["name"]!!.jsonPrimitive.content })
    }

    @Test fun materialsAreDedupedAndEmissiveGlows() {
        val (json, _) = chunks(GlbWriter.write(model))
        val mats = json["materials"]!!.jsonArray
        assertEquals(3, mats.size) // shade and bulb share one emissive material
        assertTrue(mats.any { it.jsonObject.containsKey("emissiveFactor") })
    }

    @Test fun bufferViewsAndAccessorsFitInsideBuffer() {
        val (json, bin) = chunks(GlbWriter.write(model))
        val views = json["bufferViews"]!!.jsonArray.map { it.jsonObject }
        for (v in views) {
            val off = v["byteOffset"]!!.jsonPrimitive.int; val len = v["byteLength"]!!.jsonPrimitive.int
            assertTrue(off + len <= bin.size)
            assertEquals(0, off % 4)
        }
        val accessors = json["accessors"]!!.jsonArray.map { it.jsonObject }
        for (a in accessors) {
            val view = views[a["bufferView"]!!.jsonPrimitive.int]
            val compSize = if (a["componentType"]!!.jsonPrimitive.int == 5126) 4 else 2
            val comps = if (a["type"]!!.jsonPrimitive.content == "VEC3") 3 else 1
            assertEquals(view["byteLength"]!!.jsonPrimitive.int, a["count"]!!.jsonPrimitive.int * compSize * comps)
        }
    }

    @Test fun indicesReferenceExistingVertices() {
        for (prim in Primitive.entries) {
            val m = Meshes.of(prim, Vec3(1f, 2f, 1f))
            assertTrue(m.indices.isNotEmpty())
            assertEquals(0, m.indices.size % 3)
            assertTrue(m.indices.all { it in 0 until m.vertexCount })
            assertTrue(m.vertexCount < 65536)
        }
    }

    @Test fun meshExtentsMatchSize() {
        for (prim in Primitive.entries) {
            val m = Meshes.of(prim, Vec3(0.4f, 1f, 0.2f))
            val xs = m.positions.filterIndexed { i, _ -> i % 3 == 0 }
            val ys = m.positions.filterIndexed { i, _ -> i % 3 == 1 }
            assertEquals(0.4f, xs.max() - xs.min(), 1e-3f)
            assertEquals(1f, ys.max() - ys.min(), 1e-3f)
        }
    }

    @Test fun boxNormalsPointOutward() {
        val m = Meshes.box(Vec3(1f, 1f, 1f))
        for (v in 0 until m.vertexCount) {
            val d = m.positions[v * 3] * m.normals[v * 3] + m.positions[v * 3 + 1] * m.normals[v * 3 + 1] + m.positions[v * 3 + 2] * m.normals[v * 3 + 2]
            assertTrue(d > 0f)
        }
    }

    @Test fun boxTrianglesWindCounterClockwiseFromOutside() {
        val m = Meshes.box(Vec3(1f, 1f, 1f))
        for (t in 0 until m.indices.size / 3) {
            fun p(k: Int) = m.indices[t * 3 + k].toInt().let { Vec3(m.positions[it * 3], m.positions[it * 3 + 1], m.positions[it * 3 + 2]) }
            val a = p(0); val b = p(1); val c = p(2)
            val faceN = (b - a).cross(c - a)
            val centroid = (a + b + c) / 3f
            assertTrue("triangle $t winds inward", faceN.dot(centroid) > 0f)
        }
    }

    @Test fun singlePartWriterWorks() {
        val (json, _) = chunks(GlbWriter.writePart(model.parts[2]))
        assertEquals(2, json["nodes"]!!.jsonArray.size)
    }
}
