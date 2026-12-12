package com.thequartzite.geraet

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** 4×4 matrices as column-major FloatArrays (same layout as glTF and OpenGL). */
object M4 {
    fun identity() = FloatArray(16).also { it[0] = 1f; it[5] = 1f; it[10] = 1f; it[15] = 1f }

    fun mul(a: FloatArray, b: FloatArray): FloatArray {
        val o = FloatArray(16)
        for (c in 0 until 4) for (r in 0 until 4) {
            var s = 0f
            for (k in 0 until 4) s += a[k * 4 + r] * b[c * 4 + k]
            o[c * 4 + r] = s
        }
        return o
    }

    /** translation · rotation (quaternion x,y,z,w) · scale */
    fun trs(t: FloatArray, q: FloatArray, s: FloatArray): FloatArray {
        val (x, y, z, w) = q.let { listOf(it[0], it[1], it[2], it[3]) }
        val xx = x * x; val yy = y * y; val zz = z * z
        val xy = x * y; val xz = x * z; val yz = y * z; val wx = w * x; val wy = w * y; val wz = w * z
        return floatArrayOf(
            (1 - 2 * (yy + zz)) * s[0], (2 * (xy + wz)) * s[0], (2 * (xz - wy)) * s[0], 0f,
            (2 * (xy - wz)) * s[1], (1 - 2 * (xx + zz)) * s[1], (2 * (yz + wx)) * s[1], 0f,
            (2 * (xz + wy)) * s[2], (2 * (yz - wx)) * s[2], (1 - 2 * (xx + yy)) * s[2], 0f,
            t[0], t[1], t[2], 1f)
    }

    fun perspective(fovYDeg: Float, aspect: Float, near: Float, far: Float): FloatArray {
        val f = 1f / kotlin.math.tan(fovYDeg * kotlin.math.PI.toFloat() / 360f)
        return floatArrayOf(f / aspect, 0f, 0f, 0f, 0f, f, 0f, 0f, 0f, 0f, (far + near) / (near - far), -1f,
            0f, 0f, 2f * far * near / (near - far), 0f)
    }

    fun lookAt(eye: FloatArray, target: FloatArray, up: FloatArray = floatArrayOf(0f, 1f, 0f)): FloatArray {
        val f = norm(floatArrayOf(target[0] - eye[0], target[1] - eye[1], target[2] - eye[2]))
        val s = norm(cross(f, up))
        val u = cross(s, f)
        return floatArrayOf(s[0], u[0], -f[0], 0f, s[1], u[1], -f[1], 0f, s[2], u[2], -f[2], 0f,
            -dot(s, eye), -dot(u, eye), dot(f, eye), 1f)
    }

    fun cross(a: FloatArray, b: FloatArray) = floatArrayOf(a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])
    fun dot(a: FloatArray, b: FloatArray) = a[0] * b[0] + a[1] * b[1] + a[2] * b[2]
    fun norm(a: FloatArray): FloatArray { val l = sqrt(dot(a, a)).takeIf { it > 1e-12f } ?: 1f; return floatArrayOf(a[0] / l, a[1] / l, a[2] / l) }
}

/** One triangle list of a glTF model, ready to draw. */
class GltfPrim(
    val node: Int, val skin: Int?, val positions: FloatArray, val normals: FloatArray, val uvs: FloatArray,
    val joints: IntArray?, val weights: FloatArray?, val indices: IntArray, val color: FloatArray, val image: Int?,
) { val vertexCount get() = positions.size / 3 }

class GltfClip internal constructor(val name: String, val length: Float, internal val channels: List<Channel>) {
    internal class Channel(val node: Int, val path: String, val times: FloatArray, val values: FloatArray, val n: Int, val interp: String)
}

/** A glTF/GLB model: meshes, base-colour textures, node hierarchy, skins and animations. */
class GltfModel private constructor(
    val prims: List<GltfPrim>, val images: List<ByteArray>, val clips: List<GltfClip>,
    private val nodes: List<Node>, private val parents: IntArray, private val skins: List<Skin>,
) {
    internal class Node(val t: FloatArray, val r: FloatArray, val s: FloatArray, val matrix: FloatArray?)
    internal class Skin(val joints: IntArray, val ibm: List<FloatArray>)

    val triangles: Int get() = prims.sumOf { it.indices.size / 3 }
    /** Bounds of the rest pose in world space: min xyz, max xyz. */
    val boundsMin: FloatArray
    val boundsMax: FloatArray
    val center get() = FloatArray(3) { (boundsMin[it] + boundsMax[it]) / 2 }
    val radius get() = max(1e-3f, sqrt((0..2).sumOf { ((boundsMax[it] - boundsMin[it]) * (boundsMax[it] - boundsMin[it])).toDouble() }.toFloat()) / 2)

    init {
        val f = frame(-1, 0f)
        val lo = floatArrayOf(Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE)
        val hi = floatArrayOf(-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE)
        for (p in f) for (i in 0 until p.first.size / 3) for (k in 0..2) {
            val v = p.first[i * 3 + k]; lo[k] = min(lo[k], v); hi[k] = max(hi[k], v)
        }
        boundsMin = lo; boundsMax = hi
    }

    /** World matrices of every node at time t of clip (rest pose for clip < 0). */
    fun pose(clip: Int, t: Float): List<FloatArray> {
        val local = nodes.map { Node(it.t.copyOf(), it.r.copyOf(), it.s.copyOf(), it.matrix) }.toMutableList()
        clips.getOrNull(clip)?.let { c ->
            for (ch in c.channels) {
                val v = sample(ch, t)
                val nd = local[ch.node]
                when (ch.path) {
                    "translation" -> v.copyInto(nd.t, 0, 0, 3)
                    "scale" -> v.copyInto(nd.s, 0, 0, 3)
                    "rotation" -> v.copyInto(nd.r, 0, 0, 4)
                }
                if (nd.matrix != null) local[ch.node] = Node(nd.t, nd.r, nd.s, null)
            }
        }
        val world = arrayOfNulls<FloatArray>(nodes.size)
        fun w(i: Int): FloatArray = world[i] ?: run {
            val n = local[i]
            val m = n.matrix ?: M4.trs(n.t, n.r, n.s)
            val p = parents[i]
            (if (p >= 0) M4.mul(w(p), m) else m).also { world[i] = it }
        }
        return nodes.indices.map { w(it) }
    }

    /** Positions and normals of every primitive in world space (skinned) at time t of clip. */
    fun frame(clip: Int, t: Float): List<Pair<FloatArray, FloatArray>> {
        val world = pose(clip, t)
        return prims.map { p ->
            val pos = FloatArray(p.positions.size)
            val nrm = FloatArray(p.normals.size)
            val skin = p.skin?.let { skins.getOrNull(it) }
            if (skin != null && p.joints != null && p.weights != null) {
                val jm = skin.joints.indices.map { j -> M4.mul(world[skin.joints[j]], skin.ibm[j]) }
                val m = FloatArray(16)
                for (v in 0 until p.vertexCount) {
                    m.fill(0f)
                    for (k in 0..3) {
                        val wgt = p.weights[v * 4 + k]
                        if (wgt == 0f) continue
                        val jmat = jm.getOrNull(p.joints[v * 4 + k]) ?: continue
                        for (e in 0 until 16) m[e] += wgt * jmat[e]
                    }
                    apply(m, p.positions, p.normals, v, pos, nrm)
                }
            } else {
                val m = world[p.node]
                for (v in 0 until p.vertexCount) apply(m, p.positions, p.normals, v, pos, nrm)
            }
            pos to nrm
        }
    }

    private fun apply(m: FloatArray, sp: FloatArray, sn: FloatArray, v: Int, dp: FloatArray, dn: FloatArray) {
        val i = v * 3
        val x = sp[i]; val y = sp[i + 1]; val z = sp[i + 2]
        dp[i] = m[0] * x + m[4] * y + m[8] * z + m[12]
        dp[i + 1] = m[1] * x + m[5] * y + m[9] * z + m[13]
        dp[i + 2] = m[2] * x + m[6] * y + m[10] * z + m[14]
        val nx = sn[i]; val ny = sn[i + 1]; val nz = sn[i + 2]
        val ox = m[0] * nx + m[4] * ny + m[8] * nz
        val oy = m[1] * nx + m[5] * ny + m[9] * nz
        val oz = m[2] * nx + m[6] * ny + m[10] * nz
        val l = sqrt(ox * ox + oy * oy + oz * oz).takeIf { it > 1e-12f } ?: 1f
        dn[i] = ox / l; dn[i + 1] = oy / l; dn[i + 2] = oz / l
    }

    private fun sample(ch: GltfClip.Channel, t: Float): FloatArray {
        val n = ch.n
        val cubic = ch.interp == "CUBICSPLINE"
        val stride = if (cubic) n * 3 else n
        val mid = if (cubic) n else 0
        fun value(i: Int) = ch.values.copyOfRange(i * stride + mid, i * stride + mid + n)
        val ts = ch.times
        if (ts.isEmpty()) return FloatArray(n)
        if (t <= ts[0]) return value(0)
        if (t >= ts.last()) return value(ts.size - 1)
        var i = 0
        while (i < ts.size - 2 && ts[i + 1] <= t) i++
        if (ch.interp == "STEP") return value(i)
        val f = (t - ts[i]) / max(ts[i + 1] - ts[i], 1e-9f)
        val a = value(i); val b = value(i + 1)
        return if (ch.path == "rotation") slerp(a, b, f) else FloatArray(n) { a[it] + (b[it] - a[it]) * f }
    }

    private fun slerp(a: FloatArray, b0: FloatArray, f: Float): FloatArray {
        var b = b0
        var d = a[0] * b[0] + a[1] * b[1] + a[2] * b[2] + a[3] * b[3]
        if (d < 0) { b = FloatArray(4) { -b0[it] }; d = -d }
        val out = if (d > 0.9995f) FloatArray(4) { a[it] + (b[it] - a[it]) * f } else {
            val th = acos(d); val s = sin(th)
            val wa = sin((1 - f) * th) / s; val wb = sin(f * th) / s
            FloatArray(4) { a[it] * wa + b[it] * wb }
        }
        val l = sqrt(out.sumOf { (it * it).toDouble() }.toFloat()).takeIf { it > 1e-12f } ?: 1f
        return FloatArray(4) { out[it] / l }
    }

    companion object {
        private const val FLOAT = 5126

        fun parse(data: ByteArray): GltfModel {
            val (js, bin) = split(data)
            val g = js as? JsonObject ?: throw ApiError("That file isn't a glTF model.")
            val acc = g.arr("accessors") ?: JsonArray(emptyList())
            val views = g.arr("bufferViews") ?: JsonArray(emptyList())

            fun accessor(i: Int, asFloat: Boolean): Pair<FloatArray, Int> {
                val a = acc[i] as JsonObject
                val ctype = a.int("componentType")
                val n = when (a.str("type")) { "SCALAR" -> 1; "VEC2" -> 2; "VEC3" -> 3; "VEC4" -> 4; "MAT4" -> 16; "MAT3" -> 9; "MAT2" -> 4; else -> 1 }
                val count = a.int("count")
                val size = when (ctype) { 5120, 5121 -> 1; 5122, 5123 -> 2; else -> 4 }
                val out = FloatArray(count * n)
                val bvIndex = a["bufferView"]?.let { (it as JsonPrimitive).intOrNull } ?: return out to n
                val bv = views[bvIndex] as JsonObject
                val off = bv.int("byteOffset", 0) + a.int("byteOffset", 0)
                val stride = bv.int("byteStride", 0).takeIf { it > 0 } ?: (size * n)
                val normalized = (a["normalized"] as? JsonPrimitive)?.contentOrNull == "true"
                for (e in 0 until count) for (k in 0 until n) {
                    val p = off + e * stride + k * size
                    if (p + size > bin.size) throw ApiError("The model file is cut short.")
                    out[e * n + k] = when (ctype) {
                        5120 -> bin[p].toFloat().let { if (normalized && asFloat) max(it / 127f, -1f) else it }
                        5121 -> (bin[p].toInt() and 0xFF).toFloat().let { if (normalized && asFloat) it / 255f else it }
                        5122 -> le16(bin, p).toShort().toFloat().let { if (normalized && asFloat) max(it / 32767f, -1f) else it }
                        5123 -> le16(bin, p).toFloat().let { if (normalized && asFloat) it / 65535f else it }
                        5125 -> (le32(bin, p).toLong() and 0xFFFFFFFFL).toFloat()
                        else -> Float.fromBits(le32(bin, p))
                    }
                }
                return out to n
            }

            // images and textures
            val images = (g.arr("images") ?: JsonArray(emptyList())).map { im ->
                val o = im as JsonObject
                val bvi = (o["bufferView"] as? JsonPrimitive)?.intOrNull
                when {
                    bvi != null -> { val bv = views[bvi] as JsonObject; val s = bv.int("byteOffset", 0); bin.copyOfRange(s, s + bv.int("byteLength")) }
                    o.str("uri")?.startsWith("data:") == true -> B64.decode(o.str("uri")!!.substringAfter(","))
                    else -> ByteArray(0)
                }
            }
            val textures = (g.arr("textures") ?: JsonArray(emptyList())).map { (it as JsonObject).optInt("source") }

            // nodes
            val nodesJs = g.arr("nodes") ?: JsonArray(emptyList())
            val parents = IntArray(nodesJs.size) { -1 }
            val nodes = nodesJs.mapIndexed { i, nj ->
                val o = nj as JsonObject
                o.arr("children")?.forEach { c -> (c as JsonPrimitive).intOrNull?.let { if (it in parents.indices) parents[it] = i } }
                Node(o.floats("translation") ?: floatArrayOf(0f, 0f, 0f), o.floats("rotation") ?: floatArrayOf(0f, 0f, 0f, 1f),
                    o.floats("scale") ?: floatArrayOf(1f, 1f, 1f), o.floats("matrix"))
            }

            // meshes
            val meshes = g.arr("meshes") ?: JsonArray(emptyList())
            val materials = g.arr("materials") ?: JsonArray(emptyList())
            val prims = mutableListOf<GltfPrim>()
            nodesJs.forEachIndexed { ni, nj ->
                val o = nj as JsonObject
                val mi = o.optInt("mesh") ?: return@forEachIndexed
                val skin = o.optInt("skin")
                val mesh = meshes.getOrNull(mi) as? JsonObject ?: return@forEachIndexed
                for (pj in mesh.arr("primitives") ?: JsonArray(emptyList())) {
                    val p = pj as JsonObject
                    if (p.int("mode", 4) != 4) continue
                    val at = p["attributes"] as? JsonObject ?: continue
                    val posI = at.optInt("POSITION") ?: continue
                    val pos = accessor(posI, true).first
                    val vc = pos.size / 3
                    val idx = p.optInt("indices")?.let { accessor(it, false).first.let { f -> IntArray(f.size) { k -> f[k].toInt() } } }
                        ?: IntArray(vc) { it }
                    val nrm = at.optInt("NORMAL")?.let { accessor(it, true).first } ?: normals(pos, idx)
                    val uv = at.optInt("TEXCOORD_0")?.let { accessor(it, true).first } ?: FloatArray(vc * 2)
                    var joints: IntArray? = null; var weights: FloatArray? = null
                    if (skin != null && at.optInt("JOINTS_0") != null && at.optInt("WEIGHTS_0") != null) {
                        joints = accessor(at.optInt("JOINTS_0")!!, false).first.let { f -> IntArray(f.size) { k -> f[k].toInt() } }
                        weights = accessor(at.optInt("WEIGHTS_0")!!, true).first
                    }
                    val mat = p.optInt("material")?.let { materials.getOrNull(it) as? JsonObject }
                    val pbr = mat?.get("pbrMetallicRoughness") as? JsonObject
                    val color = pbr?.floats("baseColorFactor") ?: floatArrayOf(1f, 1f, 1f, 1f)
                    val tex = (pbr?.get("baseColorTexture") as? JsonObject)?.optInt("index")
                    prims += GltfPrim(ni, if (joints != null) skin else null, pos, nrm, uv, joints, weights, idx, color,
                        tex?.let { textures.getOrNull(it) })
                }
            }
            if (prims.isEmpty()) throw ApiError("The model has no triangles to show.")

            val skins = (g.arr("skins") ?: JsonArray(emptyList())).map { sj ->
                val o = sj as JsonObject
                val joints = o.arr("joints")!!.map { (it as JsonPrimitive).intOrNull ?: 0 }.toIntArray()
                val ibm = o.optInt("inverseBindMatrices")?.let { accessor(it, true).first }
                Skin(joints, joints.indices.map { j -> ibm?.copyOfRange(j * 16, j * 16 + 16) ?: M4.identity() })
            }

            val clips = (g.arr("animations") ?: JsonArray(emptyList())).mapIndexedNotNull { ai, aj ->
                val o = aj as JsonObject
                val samplers = (o.arr("samplers") ?: JsonArray(emptyList())).map { sj ->
                    val s = sj as JsonObject
                    val t = accessor(s.int("input"), true).first
                    val (v, n) = accessor(s.int("output"), true)
                    Triple(t, v to n, s.str("interpolation") ?: "LINEAR")
                }
                val chans = (o.arr("channels") ?: JsonArray(emptyList())).mapNotNull { cj ->
                    val c = cj as JsonObject
                    val tgt = c["target"] as? JsonObject ?: return@mapNotNull null
                    val node = tgt.optInt("node") ?: return@mapNotNull null
                    val path = tgt.str("path") ?: return@mapNotNull null
                    if (path !in listOf("translation", "rotation", "scale")) return@mapNotNull null
                    val s = samplers.getOrNull(c.int("sampler")) ?: return@mapNotNull null
                    GltfClip.Channel(node, path, s.first, s.second.first, s.second.second, s.third)
                }
                val len = chans.maxOfOrNull { it.times.lastOrNull() ?: 0f } ?: 0f
                if (chans.isEmpty() || len <= 0f) null else GltfClip(o.str("name")?.takeIf { it.isNotBlank() } ?: "Clip ${ai + 1}", len, chans)
            }
            return GltfModel(prims, images, clips, nodes, parents, skins)
        }

        private fun split(data: ByteArray): Pair<JsonElement, ByteArray> {
            if (data.size >= 12 && data[0] == 'g'.code.toByte() && data[1] == 'l'.code.toByte() && data[2] == 'T'.code.toByte() && data[3] == 'F'.code.toByte()) {
                val length = min(le32(data, 8), data.size)
                var off = 12
                var js: JsonElement? = null
                var bin = ByteArray(0)
                while (off + 8 <= length) {
                    val clen = le32(data, off); val ctype = le32(data, off + 4)
                    val end = min(off + 8 + clen, data.size)
                    val chunk = data.copyOfRange(off + 8, end)
                    if (ctype == 0x4E4F534A) js = JSON.parseToJsonElement(chunk.decodeToString())
                    else if (ctype == 0x004E4942) bin = chunk
                    off += 8 + clen
                }
                return (js ?: throw ApiError("That file isn't a valid GLB.")) to bin
            }
            val js = try { JSON.parseToJsonElement(data.decodeToString()) } catch (e: Exception) { throw ApiError("That file isn't a glTF/GLB model.") }
            val uri = ((js as? JsonObject)?.arr("buffers")?.firstOrNull() as? JsonObject)?.str("uri") ?: ""
            return js to (if (uri.startsWith("data:")) B64.decode(uri.substringAfter(",")) else ByteArray(0))
        }

        private fun le16(b: ByteArray, p: Int) = (b[p].toInt() and 0xFF) or ((b[p + 1].toInt() and 0xFF) shl 8)
        private fun le32(b: ByteArray, p: Int) = (b[p].toInt() and 0xFF) or ((b[p + 1].toInt() and 0xFF) shl 8) or
            ((b[p + 2].toInt() and 0xFF) shl 16) or ((b[p + 3].toInt() and 0xFF) shl 24)

        private fun JsonObject.int(k: String, d: Int? = null): Int =
            (this[k] as? JsonPrimitive)?.intOrNull ?: d ?: throw ApiError("The model file is missing “$k”.")
        private fun JsonObject.optInt(k: String): Int? = (this[k] as? JsonPrimitive)?.intOrNull
        private fun JsonObject.floats(k: String): FloatArray? =
            (this[k] as? JsonArray)?.map { (it as JsonPrimitive).doubleOrNull?.toFloat() ?: 0f }?.toFloatArray()

        private fun normals(pos: FloatArray, idx: IntArray): FloatArray {
            val n = FloatArray(pos.size)
            var k = 0
            while (k + 2 < idx.size) {
                val a = idx[k] * 3; val b = idx[k + 1] * 3; val c = idx[k + 2] * 3
                val ux = pos[b] - pos[a]; val uy = pos[b + 1] - pos[a + 1]; val uz = pos[b + 2] - pos[a + 2]
                val vx = pos[c] - pos[a]; val vy = pos[c + 1] - pos[a + 1]; val vz = pos[c + 2] - pos[a + 2]
                val nx = uy * vz - uz * vy; val ny = uz * vx - ux * vz; val nz = ux * vy - uy * vx
                for (v in intArrayOf(a, b, c)) { n[v] += nx; n[v + 1] += ny; n[v + 2] += nz }
                k += 3
            }
            for (i in 0 until n.size / 3) {
                val l = sqrt(n[i * 3] * n[i * 3] + n[i * 3 + 1] * n[i * 3 + 1] + n[i * 3 + 2] * n[i * 3 + 2])
                if (l > 1e-12f && abs(l) > 0f) { n[i * 3] /= l; n[i * 3 + 1] /= l; n[i * 3 + 2] /= l } else n[i * 3 + 1] = 1f
            }
            return n
        }
    }
}

/** Orbit camera shared by the platform viewers. */
class OrbitCamera {
    var yaw = 35f; var pitch = 12f; var dist = 3f
    var target = floatArrayOf(0f, 0f, 0f)
    var radius = 1f

    fun frame(model: GltfModel) { radius = model.radius; target = model.center; reset() }
    fun reset() { yaw = 35f; pitch = 12f; dist = radius * 3.6f }
    fun rotate(dx: Float, dy: Float) { yaw -= dx * 0.4f; pitch = (pitch + dy * 0.3f).coerceIn(-85f, 85f) }
    fun zoom(factor: Float) { dist = (dist / factor).coerceIn(radius * 0.3f, radius * 20f) }

    fun eye(): FloatArray {
        val yr = yaw * kotlin.math.PI.toFloat() / 180f; val pr = pitch * kotlin.math.PI.toFloat() / 180f
        return floatArrayOf(target[0] + kotlin.math.cos(pr) * kotlin.math.sin(yr) * dist,
            target[1] + kotlin.math.sin(pr) * dist, target[2] + kotlin.math.cos(pr) * kotlin.math.cos(yr) * dist)
    }

    fun viewProj(aspect: Float): FloatArray =
        M4.mul(M4.perspective(40f, aspect, radius * 0.02f, radius * 60f), M4.lookAt(eye(), target))
}

/** The 3D preview: drag to spin, pinch to zoom, double-tap to reset; plays the chosen animation clip. */
@androidx.compose.runtime.Composable
expect fun ModelViewer(model: GltfModel?, clip: Int, playing: Boolean, resetKey: Int, background: androidx.compose.ui.graphics.Color,
                       modifier: androidx.compose.ui.Modifier)
