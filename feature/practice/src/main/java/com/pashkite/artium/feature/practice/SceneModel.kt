package com.pashkite.artium.feature.practice

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.zip.DeflaterOutputStream
import java.util.zip.InflaterInputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * A 3D object brought in from the user's own file (ADR-0035). Positions fill a box of 1 x 1 x 1 standing on
 * the floor; [width], [height] and [depth] say how large it was, in scene units.
 */
class SceneModel(
    val name: String,
    internal val positions: FloatArray,
    internal val normals: FloatArray,
    /** 0xRRGGBB for each vertex. */
    internal val colors: IntArray,
    /** Smooth pieces of the surface; the edge between two of them is drawn as a line. */
    internal val parts: ByteArray,
    internal val triangles: ShortArray,
    val width: Float,
    val height: Float,
    val depth: Float,
) {
    val vertexCount: Int get() = parts.size
    val triangleCount: Int get() = triangles.size / 3

    fun encode(): ByteArray {
        val raw = ByteArrayOutputStream()
        raw.write(MAGIC)
        DataOutputStream(DeflaterOutputStream(raw)).use { o ->
            o.writeUTF(name)
            o.writeFloat(width); o.writeFloat(height); o.writeFloat(depth)
            o.writeInt(vertexCount); o.writeInt(triangles.size)
            for (i in positions.indices) o.writeShort(((positions[i] + if (i % 3 == 1) 0f else 0.5f) * 65535f).roundToInt().coerceIn(0, 65535))
            for (n in normals) o.writeByte((n * 127f).roundToInt())
            for (c in colors) { o.writeByte(c shr 16); o.writeByte(c shr 8); o.writeByte(c) }
            o.write(parts)
            for (t in triangles) o.writeShort(t.toInt())
        }
        return raw.toByteArray()
    }

    companion object {
        const val MAX_VERTICES = 40_000
        const val MAX_TRIANGLES = 60_000
        private val MAGIC = "ARTO1".toByteArray()

        /** @throws IllegalArgumentException or an I/O exception when [bytes] is not such a model. */
        fun decode(bytes: ByteArray): SceneModel {
            require(bytes.size > MAGIC.size && bytes.copyOf(MAGIC.size).contentEquals(MAGIC)) { "not a model" }
            DataInputStream(InflaterInputStream(ByteArrayInputStream(bytes, MAGIC.size, bytes.size - MAGIC.size))).use { d ->
                val name = d.readUTF()
                val w = d.readFloat(); val h = d.readFloat(); val dep = d.readFloat()
                val nv = d.readInt(); val nt = d.readInt()
                require(nv in 1..65535 && nt in 3..MAX_TRIANGLES * 6 && nt % 3 == 0 && listOf(w, h, dep).all { it.isFinite() && it > 0f }) { "damaged model" }
                val p = FloatArray(nv * 3) { i -> d.readUnsignedShort() / 65535f - if (i % 3 == 1) 0f else 0.5f }
                val n = FloatArray(nv * 3) { d.readByte() / 127f }
                val c = IntArray(nv) { (d.readUnsignedByte() shl 16) or (d.readUnsignedByte() shl 8) or d.readUnsignedByte() }
                val parts = ByteArray(nv).also(d::readFully)
                val t = ShortArray(nt) { d.readShort() }
                require(t.all { (it.toInt() and 0xFFFF) < nv }) { "damaged model" }
                return SceneModel(name, p, n, c, parts, t, w, h, dep)
            }
        }
    }
}

/** Models the scenes on screen refer to, by id. The renderer looks them up here. */
object SceneModels {
    private val loaded = HashMap<String, SceneModel>()

    operator fun get(id: String?): SceneModel? = synchronized(loaded) { loaded[id] }

    fun put(id: String, model: SceneModel) { synchronized(loaded) { loaded[id] = model } }

    fun idOf(encoded: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(encoded).take(12).joinToString("") { "%02x".format(it) }

    private val ID = Regex("[0-9a-f]{24}")

    fun isId(text: String) = ID.matches(text)
}

/** The user's imported models, kept in the app so that they can be used in other artworks too. */
class SceneModelStore(private val dir: File) {
    data class Entry(val id: String, val name: String)

    fun list(): List<Entry> = dir.listFiles { f -> f.extension == "model" }.orEmpty().sortedByDescending { it.lastModified() }
        .mapNotNull { f -> runCatching { Entry(f.nameWithoutExtension, load(f.nameWithoutExtension)!!.name) }.getOrNull() }

    fun load(id: String): SceneModel? {
        SceneModels[id]?.let { return it }
        if (!SceneModels.isId(id)) return null
        val f = File(dir, "$id.model")
        if (!f.isFile) return null
        return runCatching { SceneModel.decode(f.readBytes()) }.getOrNull()?.also { SceneModels.put(id, it) }
    }

    fun bytes(id: String): ByteArray? = if (SceneModels.isId(id)) File(dir, "$id.model").takeIf { it.isFile }?.readBytes() else null

    /** Keeps [encoded] (checked first) and returns its id. */
    fun save(encoded: ByteArray): Entry {
        val model = SceneModel.decode(encoded)
        val id = SceneModels.idOf(encoded)
        dir.mkdirs()
        val f = File(dir, "$id.model")
        if (!f.isFile) {
            val tmp = File(dir, "$id.tmp")
            tmp.writeBytes(encoded)
            check(tmp.renameTo(f)) { "could not store the model" }
        }
        SceneModels.put(id, model)
        return Entry(id, model.name)
    }

    fun delete(id: String) { if (SceneModels.isId(id)) File(dir, "$id.model").delete() }
}

/** Gathers loose triangles from any file format and makes a [SceneModel] of them. */
internal class ModelBuilder {
    private val pos = Floats()
    private val nrm = Floats()
    private val col = Ints()
    private var allNormals = true
    val triangleCount get() = col.size / 3

    private class Floats { var a = FloatArray(1024); var size = 0; fun add(v: Float) { if (size == a.size) a = a.copyOf(size * 2); a[size++] = v } }
    private class Ints { var a = IntArray(1024); var size = 0; fun add(v: Int) { if (size == a.size) a = a.copyOf(size * 2); a[size++] = v } }

    /** One corner; three make a triangle. */
    fun corner(p: FloatArray, n: FloatArray?, rgb: Int) {
        for (k in 0 until 3) { require(p[k].isFinite()) { "damaged coordinates" }; pos.add(p[k]) }
        if (n == null) allNormals = false
        for (k in 0 until 3) nrm.add(n?.get(k)?.takeIf { it.isFinite() } ?: 0f)
        col.add(rgb and 0xFFFFFF)
        if (col.size > MAX_CORNERS) throw ModelImport.Refused("모델이 너무 큽니다. 삼각형 ${MAX_CORNERS / 3 / 10_000}만 개까지 읽을 수 있습니다.")
    }

    /** [metres]: the file's unit is the metre, so its size can be believed. */
    fun build(name: String, metres: Boolean): SceneModel {
        if (col.size < 3) throw ModelImport.Refused("파일에 그릴 수 있는 면이 없습니다.")
        val lo = FloatArray(3) { Float.MAX_VALUE }; val hi = FloatArray(3) { -Float.MAX_VALUE }
        for (i in 0 until pos.size) { lo[i % 3] = min(lo[i % 3], pos.a[i]); hi[i % 3] = max(hi[i % 3], pos.a[i]) }
        val size = FloatArray(3) { hi[it] - lo[it] }
        val largest = size.max()
        if (largest <= 0f) throw ModelImport.Refused("파일에 그릴 수 있는 면이 없습니다.")

        // Coarser and coarser until it is light enough to draw while the finger moves.
        var grid = 65535
        var out = weld(lo, largest, grid)
        while (out.parts.size > SceneModel.MAX_VERTICES || out.tri.size / 3 > SceneModel.MAX_TRIANGLES) {
            grid = if (grid > 1024) 1024 else (grid * 0.8f).toInt()
            out = weld(lo, largest, grid)
        }
        if (out.tri.isEmpty()) throw ModelImport.Refused("파일에 그릴 수 있는 면이 없습니다.")
        val flat = FloatArray(3) { max(size[it], largest * 0.002f) }
        val p = FloatArray(out.pos.size) { i -> val k = i % 3; val v = (out.pos[i] - lo[k]) / flat[k]; if (k == 1) v else v - 0.5f * size[k] / flat[k] }
        // People here are 1.9 units tall and about 1.7 metres.
        val scale = if (metres && largest in 0.03f..30f) UNITS_PER_METRE else 1f / largest
        return SceneModel(name.take(60).ifBlank { "3D 모델" }, p, out.nrm, out.col, out.parts, out.tri, flat[0] * scale, flat[1] * scale, flat[2] * scale)
    }

    private class Welded(val pos: FloatArray, val nrm: FloatArray, val col: IntArray, val parts: ByteArray, val tri: ShortArray)

    private fun weld(lo: FloatArray, largest: Float, grid: Int): Welded {
        val corners = col.size
        // Corners at the same place share a spot.
        val spotOf = IntArray(corners)
        val spots = HashMap<Long, Int>()
        val sum = Floats(); val hits = Ints()
        for (c in 0 until corners) {
            var key = 0L
            for (k in 0 until 3) key = key * 65536 + (((pos.a[c * 3 + k] - lo[k]) / largest) * grid).roundToInt()
            val s = spots.getOrPut(key) { repeat(3) { sum.add(0f) }; hits.add(0); hits.size - 1 }
            spotOf[c] = s
            for (k in 0 until 3) sum.a[s * 3 + k] += pos.a[c * 3 + k]
            hits.a[s]++
        }
        for (s in 0 until hits.size) for (k in 0 until 3) sum.a[s * 3 + k] /= hits.a[s]

        val faces = (0 until corners / 3).filter { spotOf[it * 3] != spotOf[it * 3 + 1] && spotOf[it * 3 + 1] != spotOf[it * 3 + 2] && spotOf[it * 3] != spotOf[it * 3 + 2] }.toIntArray()
        val normal = FloatArray(faces.size * 3)
        val area = FloatArray(faces.size)
        for ((f, t) in faces.withIndex()) {
            val a = spotOf[t * 3] * 3; val b = spotOf[t * 3 + 1] * 3; val c = spotOf[t * 3 + 2] * 3
            val ux = sum.a[b] - sum.a[a]; val uy = sum.a[b + 1] - sum.a[a + 1]; val uz = sum.a[b + 2] - sum.a[a + 2]
            val vx = sum.a[c] - sum.a[a]; val vy = sum.a[c + 1] - sum.a[a + 1]; val vz = sum.a[c + 2] - sum.a[a + 2]
            val x = uy * vz - uz * vy; val y = uz * vx - ux * vz; val z = ux * vy - uy * vx
            val l = sqrt(x * x + y * y + z * z)
            area[f] = l
            if (l > 0f) { normal[f * 3] = x / l; normal[f * 3 + 1] = y / l; normal[f * 3 + 2] = z / l }
        }

        // Faces that meet at a shallow angle belong to one smooth piece.
        val piece = IntArray(faces.size) { it }
        fun root(i: Int): Int { var r = i; while (piece[r] != r) { piece[r] = piece[piece[r]]; r = piece[r] }; return r }
        val edges = HashMap<Long, Int>()
        val sharp = ArrayList<LongArray>()
        for ((f, t) in faces.withIndex()) for (k in 0 until 3) {
            val a = spotOf[t * 3 + k]; val b = spotOf[t * 3 + (k + 1) % 3]
            val key = min(a, b).toLong() * hits.size + max(a, b)
            val g = edges.put(key, f) ?: continue
            val dot = normal[f * 3] * normal[g * 3] + normal[f * 3 + 1] * normal[g * 3 + 1] + normal[f * 3 + 2] * normal[g * 3 + 2]
            if (dot > SMOOTH) piece[root(f)] = root(g) else sharp += longArrayOf(f.toLong(), g.toLong())
        }
        val roots = faces.indices.map { root(it) }.toSet()
        // A surface with hundreds of small facets is meant to be smooth: lines would only be noise there.
        val lines = roots.size <= MAX_PIECES
        val number = HashMap<Int, Int>()
        if (lines) {
            val beside = HashMap<Int, MutableSet<Int>>()
            for ((f, g) in sharp) { val a = root(f.toInt()); val b = root(g.toInt()); if (a != b) { beside.getOrPut(a) { HashSet() } += b; beside.getOrPut(b) { HashSet() } += a } }
            for (r in roots) { val taken = beside[r]?.mapNotNull { number[it] }.orEmpty().toSet(); number[r] = (0 until PARTS).firstOrNull { it !in taken } ?: 0 }
        }

        val keep = allNormals && grid == 65535
        val smooth = HashMap<Long, FloatArray>()
        if (!keep) for ((f, t) in faces.withIndex()) for (k in 0 until 3) {
            val s = smooth.getOrPut(spotOf[t * 3 + k].toLong() * faces.size + if (lines) root(f) else 0) { FloatArray(3) }
            for (d in 0 until 3) s[d] += normal[f * 3 + d] * area[f]
        }

        val made = HashMap<List<Int>, Int>()
        val oPos = Floats(); val oNrm = Floats(); val oCol = Ints(); val oPart = Ints(); val tri = Ints()
        for ((f, t) in faces.withIndex()) for (k in 0 until 3) {
            val c = t * 3 + k
            val part = if (lines) FIRST_PART + number.getValue(root(f)) else FIRST_PART - 1
            val n = if (keep) floatArrayOf(nrm.a[c * 3], nrm.a[c * 3 + 1], nrm.a[c * 3 + 2]) else smooth.getValue(spotOf[c].toLong() * faces.size + if (lines) root(f) else 0)
            val l = max(1e-12f, sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]))
            val nx = n[0] / l; val ny = n[1] / l; val nz = n[2] / l
            val key = listOf(spotOf[c], part, ((nx * 60).roundToInt() + 64) * 16384 + ((ny * 60).roundToInt() + 64) * 128 + (nz * 60).roundToInt() + 64, col.a[c] and 0xF8F8F8)
            tri.add(made.getOrPut(key) {
                for (d in 0 until 3) oPos.add(sum.a[spotOf[c] * 3 + d])
                oNrm.add(nx); oNrm.add(ny); oNrm.add(nz)
                oCol.add(col.a[c]); oPart.add(part)
                oPart.size - 1
            })
        }
        return Welded(oPos.a.copyOf(oPos.size), oNrm.a.copyOf(oNrm.size), oCol.a.copyOf(oCol.size), ByteArray(oPart.size) { oPart.a[it].toByte() }, ShortArray(tri.size) { tri.a[it].toShort() })
    }

    private companion object {
        const val MAX_CORNERS = 3 * 1_000_000
        const val UNITS_PER_METRE = 1.12f
        const val SMOOTH = 0.80f
        const val MAX_PIECES = 600
        /** See PoseSceneRenderer.FLAT: edges between these part numbers are always drawn. */
        const val FIRST_PART = 40
        const val PARTS = 20
    }
}
