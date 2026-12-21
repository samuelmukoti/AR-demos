package com.ardemos.core.logic

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Triangle mesh in local space: interleaving is left to the writer. */
class MeshData(val positions: FloatArray, val normals: FloatArray, val indices: ShortArray) {
    val vertexCount get() = positions.size / 3
}

/**
 * Procedural meshes for each [Primitive]. [size] is the full extent on each axis, centred on the
 * origin. Cylinders and cones stand on the Y axis; their radius comes from size.x and size.z, so
 * they can be elliptical.
 */
object Meshes {
    private const val SEGMENTS = 32
    private const val RINGS = 16

    fun of(primitive: Primitive, size: Vec3): MeshData = when (primitive) {
        Primitive.BOX -> box(size)
        Primitive.CYLINDER -> cylinder(size, coneTop = false)
        Primitive.CONE -> cylinder(size, coneTop = true)
        Primitive.SPHERE -> sphere(size)
    }

    private class Builder {
        val p = ArrayList<Float>(); val n = ArrayList<Float>(); val i = ArrayList<Short>()
        fun v(px: Float, py: Float, pz: Float, nx: Float, ny: Float, nz: Float): Int {
            p += px; p += py; p += pz
            val len = sqrt(nx * nx + ny * ny + nz * nz).takeIf { it > 0f } ?: 1f
            n += nx / len; n += ny / len; n += nz / len
            return p.size / 3 - 1
        }
        fun tri(a: Int, b: Int, c: Int) { i += a.toShort(); i += b.toShort(); i += c.toShort() }
        fun build() = MeshData(p.toFloatArray(), n.toFloatArray(), i.toShortArray())
    }

    fun box(size: Vec3): MeshData {
        val b = Builder()
        val hx = size.x / 2; val hy = size.y / 2; val hz = size.z / 2
        // Each face: normal, then 4 corners counter-clockwise when viewed from outside.
        val faces = listOf(
            floatArrayOf(1f, 0f, 0f) to listOf(Vec3(hx, -hy, hz), Vec3(hx, -hy, -hz), Vec3(hx, hy, -hz), Vec3(hx, hy, hz)),
            floatArrayOf(-1f, 0f, 0f) to listOf(Vec3(-hx, -hy, -hz), Vec3(-hx, -hy, hz), Vec3(-hx, hy, hz), Vec3(-hx, hy, -hz)),
            floatArrayOf(0f, 1f, 0f) to listOf(Vec3(-hx, hy, hz), Vec3(hx, hy, hz), Vec3(hx, hy, -hz), Vec3(-hx, hy, -hz)),
            floatArrayOf(0f, -1f, 0f) to listOf(Vec3(-hx, -hy, -hz), Vec3(hx, -hy, -hz), Vec3(hx, -hy, hz), Vec3(-hx, -hy, hz)),
            floatArrayOf(0f, 0f, 1f) to listOf(Vec3(-hx, -hy, hz), Vec3(hx, -hy, hz), Vec3(hx, hy, hz), Vec3(-hx, hy, hz)),
            floatArrayOf(0f, 0f, -1f) to listOf(Vec3(hx, -hy, -hz), Vec3(-hx, -hy, -hz), Vec3(-hx, hy, -hz), Vec3(hx, hy, -hz)),
        )
        for ((nrm, c) in faces) {
            val ids = c.map { b.v(it.x, it.y, it.z, nrm[0], nrm[1], nrm[2]) }
            b.tri(ids[0], ids[1], ids[2]); b.tri(ids[0], ids[2], ids[3])
        }
        return b.build()
    }

    private fun cylinder(size: Vec3, coneTop: Boolean): MeshData {
        val b = Builder()
        val rx = size.x / 2; val rz = size.z / 2; val hy = size.y / 2
        val topR = if (coneTop) 0f else 1f
        // Side wall. The cone's normal tilts upward by the slope.
        val slope = if (coneTop) (maxOf(rx, rz) / size.y) else 0f
        val bottomRing = IntArray(SEGMENTS + 1); val topRing = IntArray(SEGMENTS + 1)
        for (s in 0..SEGMENTS) {
            val a = 2.0 * PI * s / SEGMENTS
            val cx = cos(a).toFloat(); val sz = sin(a).toFloat()
            val nx = cx; val nz = sz
            bottomRing[s] = b.v(cx * rx, -hy, sz * rz, nx, slope, nz)
            topRing[s] = b.v(cx * rx * topR, hy, sz * rz * topR, nx, slope, nz)
        }
        for (s in 0 until SEGMENTS) {
            b.tri(bottomRing[s], topRing[s + 1], bottomRing[s + 1])
            b.tri(bottomRing[s], topRing[s], topRing[s + 1])
        }
        // Caps.
        val bc = b.v(0f, -hy, 0f, 0f, -1f, 0f)
        val bottomCap = IntArray(SEGMENTS + 1) { s ->
            val a = 2.0 * PI * s / SEGMENTS
            b.v(cos(a).toFloat() * rx, -hy, sin(a).toFloat() * rz, 0f, -1f, 0f)
        }
        for (s in 0 until SEGMENTS) b.tri(bc, bottomCap[s], bottomCap[s + 1])
        if (!coneTop) {
            val tc = b.v(0f, hy, 0f, 0f, 1f, 0f)
            val topCap = IntArray(SEGMENTS + 1) { s ->
                val a = 2.0 * PI * s / SEGMENTS
                b.v(cos(a).toFloat() * rx, hy, sin(a).toFloat() * rz, 0f, 1f, 0f)
            }
            for (s in 0 until SEGMENTS) b.tri(tc, topCap[s + 1], topCap[s])
        }
        return b.build()
    }

    private fun sphere(size: Vec3): MeshData {
        val b = Builder()
        val rx = size.x / 2; val ry = size.y / 2; val rz = size.z / 2
        val grid = Array(RINGS + 1) { IntArray(SEGMENTS + 1) }
        for (r in 0..RINGS) {
            val phi = PI * r / RINGS
            val y = cos(phi).toFloat(); val sr = sin(phi).toFloat()
            for (s in 0..SEGMENTS) {
                val th = 2.0 * PI * s / SEGMENTS
                val x = sr * cos(th).toFloat(); val z = sr * sin(th).toFloat()
                // Ellipsoid normal is the gradient: (x/rx, y/ry, z/rz) scaled.
                grid[r][s] = b.v(x * rx, y * ry, z * rz, x / rx, y / ry, z / rz)
            }
        }
        for (r in 0 until RINGS) for (s in 0 until SEGMENTS) {
            val a = grid[r][s]; val c = grid[r + 1][s]; val d = grid[r + 1][s + 1]; val e = grid[r][s + 1]
            b.tri(a, e, d); b.tri(a, d, c)
        }
        return b.build()
    }
}

/**
 * glTF 2.0 binary writer for procedural models. Each part becomes one node (named with the part
 * id) carrying its local translation and rotation, with its own mesh and a PBR material. Emissive
 * parts get an emissive factor equal to their colour, so they glow on optical see-through glasses.
 */
object GlbWriter {
    private const val GLB_MAGIC = 0x46546C67 // "glTF"
    private const val CHUNK_JSON = 0x4E4F534A
    private const val CHUNK_BIN = 0x004E4942
    private const val ARRAY_BUFFER = 34962
    private const val ELEMENT_ARRAY_BUFFER = 34963
    private const val FLOAT = 5126
    private const val UNSIGNED_SHORT = 5123

    fun write(model: Model): ByteArray = writeParts(model.id, model.parts)

    /** One GLB containing a single part at the origin (ignores its localPose). Handy for per-part entities. */
    fun writePart(part: PartSpec): ByteArray = writeParts(part.id, listOf(part.copy(localPose = Pose3())))

    fun writeParts(name: String, parts: List<PartSpec>): ByteArray {
        require(parts.isNotEmpty()) { "model '$name' has no parts" }
        val bin = ByteArrayOutputStream()
        val bufferViews = StringBuilder(); val accessors = StringBuilder()
        val meshes = StringBuilder(); val nodes = StringBuilder()
        val materials = LinkedHashMap<Pair<Int, Boolean>, Int>()
        var viewCount = 0; var accessorCount = 0

        fun pad4() { while (bin.size() % 4 != 0) bin.write(0) }
        fun addView(bytes: ByteArray, target: Int): Int {
            pad4()
            val offset = bin.size(); bin.write(bytes)
            if (viewCount > 0) bufferViews.append(',')
            bufferViews.append("""{"buffer":0,"byteOffset":$offset,"byteLength":${bytes.size},"target":$target}""")
            return viewCount++
        }
        fun addAccessor(view: Int, componentType: Int, count: Int, type: String, minMax: String = ""): Int {
            if (accessorCount > 0) accessors.append(',')
            accessors.append("""{"bufferView":$view,"componentType":$componentType,"count":$count,"type":"$type"$minMax}""")
            return accessorCount++
        }

        parts.forEachIndexed { index, part ->
            val mesh = Meshes.of(part.primitive, part.size)
            val pos = floatsLe(mesh.positions); val nrm = floatsLe(mesh.normals); val idx = shortsLe(mesh.indices)
            val (mn, mx) = minMax(mesh.positions)
            val posAcc = addAccessor(addView(pos, ARRAY_BUFFER), FLOAT, mesh.vertexCount, "VEC3",
                ""","min":[${f(mn[0])},${f(mn[1])},${f(mn[2])}],"max":[${f(mx[0])},${f(mx[1])},${f(mx[2])}]""")
            val nrmAcc = addAccessor(addView(nrm, ARRAY_BUFFER), FLOAT, mesh.vertexCount, "VEC3")
            val idxAcc = addAccessor(addView(idx, ELEMENT_ARRAY_BUFFER), UNSIGNED_SHORT, mesh.indices.size, "SCALAR")
            val mat = materials.getOrPut(part.color.argb to part.emissive) { materials.size }
            if (index > 0) { meshes.append(','); nodes.append(',') }
            meshes.append("""{"name":${json(part.id)},"primitives":[{"attributes":{"POSITION":$posAcc,"NORMAL":$nrmAcc},"indices":$idxAcc,"material":$mat}]}""")
            val t = part.localPose.translation; val r = part.localPose.rotation.normalized()
            nodes.append("""{"name":${json(part.id)},"mesh":$index,"translation":[${f(t.x)},${f(t.y)},${f(t.z)}],"rotation":[${f(r.x)},${f(r.y)},${f(r.z)},${f(r.w)}]}""")
        }
        pad4()

        val materialJson = materials.keys.joinToString(",") { (argb, emissive) ->
            val c = PartColor(argb)
            val alpha = c.alpha
            val base = "[${f(srgbToLinear(c.red))},${f(srgbToLinear(c.green))},${f(srgbToLinear(c.blue))},${f(alpha)}]"
            val emit = if (emissive) ""","emissiveFactor":[${f(srgbToLinear(c.red))},${f(srgbToLinear(c.green))},${f(srgbToLinear(c.blue))}]""" else ""
            val blend = if (alpha < 0.999f) ""","alphaMode":"BLEND"""" else ""
            val rough = if (emissive) 0.4f else 0.55f
            """{"pbrMetallicRoughness":{"baseColorFactor":$base,"metallicFactor":0.0,"roughnessFactor":${f(rough)}}$emit$blend,"doubleSided":false}"""
        }
        val rootChildren = parts.indices.joinToString(",") { (it + 1).toString() }
        // Node 0 is the root, named after the model. Part nodes follow, so shift them by one.
        val partNodes = nodes.toString()
        val json = buildString {
            append("""{"asset":{"version":"2.0","generator":"ardemos-glb"},"scene":0,"scenes":[{"nodes":[0]}],""")
            append(""""nodes":[{"name":${json(name)},"children":[$rootChildren]},$partNodes],""")
            append(""""meshes":[$meshes],"materials":[$materialJson],""")
            append(""""accessors":[$accessors],"bufferViews":[$bufferViews],"buffers":[{"byteLength":${bin.size()}}]}""")
        }
        var jsonBytes = json.toByteArray(Charsets.UTF_8)
        if (jsonBytes.size % 4 != 0) jsonBytes = jsonBytes + ByteArray(4 - jsonBytes.size % 4) { ' '.code.toByte() }
        val binBytes = bin.toByteArray()
        val total = 12 + 8 + jsonBytes.size + 8 + binBytes.size
        val out = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
        out.putInt(GLB_MAGIC).putInt(2).putInt(total)
        out.putInt(jsonBytes.size).putInt(CHUNK_JSON).put(jsonBytes)
        out.putInt(binBytes.size).putInt(CHUNK_BIN).put(binBytes)
        return out.array()
    }

    private fun srgbToLinear(c: Float): Float =
        if (c <= 0.04045f) c / 12.92f else Math.pow(((c + 0.055f) / 1.055f).toDouble(), 2.4).toFloat()

    private fun f(v: Float): String = if (v.isFinite()) "%.6f".format(java.util.Locale.ROOT, v).trimEnd('0').let { if (it.endsWith('.')) it + "0" else it } else "0.0"

    private fun json(s: String) = buildString {
        append('"')
        for (ch in s) when (ch) {
            '"' -> append("\\\""); '\\' -> append("\\\\"); '\n' -> append("\\n")
            else -> if (ch < ' ') append("\\u%04x".format(ch.code)) else append(ch)
        }
        append('"')
    }

    private fun floatsLe(a: FloatArray): ByteArray =
        ByteBuffer.allocate(a.size * 4).order(ByteOrder.LITTLE_ENDIAN).apply { a.forEach { putFloat(it) } }.array()

    private fun shortsLe(a: ShortArray): ByteArray =
        ByteBuffer.allocate(a.size * 2).order(ByteOrder.LITTLE_ENDIAN).apply { a.forEach { putShort(it) } }.array()

    private fun minMax(p: FloatArray): Pair<FloatArray, FloatArray> {
        val mn = floatArrayOf(Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE)
        val mx = floatArrayOf(-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE)
        for (i in p.indices) { val k = i % 3; mn[k] = minOf(mn[k], p[i]); mx[k] = maxOf(mx[k], p[i]) }
        return mn to mx
    }
}
