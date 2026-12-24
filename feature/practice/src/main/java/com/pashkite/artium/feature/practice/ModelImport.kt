package com.pashkite.artium.feature.practice

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Reads 3D files made by other programs: glTF (.glb, .gltf in one file, .vrm), OBJ and STL (ADR-0035). */
object ModelImport {
    /** Why a file cannot be used, in words for the user. */
    class Refused(message: String) : Exception(message)

    const val MAX_FILE_BYTES = 64 * 1024 * 1024
    private const val GREY = 0xCED0D6

    fun read(fileName: String, bytes: ByteArray): SceneModel {
        if (bytes.size > MAX_FILE_BYTES) throw Refused("파일이 너무 큽니다. 64MB까지 읽을 수 있습니다.")
        val title = fileName.substringAfterLast('/').substringBeforeLast('.')
        val start = String(bytes, 0, minOf(bytes.size, 512), Charsets.ISO_8859_1)
        return try {
            when {
                start.startsWith("glTF") -> glb(title, bytes)
                start.trimStart('\uFEFF', '\u00EF', '\u00BB', '\u00BF', ' ', '\n', '\r', '\t').startsWith("{") -> Gltf(bytes.toString(Charsets.UTF_8).trimStart('\uFEFF'), null).model(title)
                fileName.endsWith(".stl", true) || isBinaryStl(bytes) -> stl(title, bytes)
                fileName.endsWith(".obj", true) || Regex("(?m)^v\\s+-?[0-9.]").containsMatchIn(start) || start.contains("\nmtllib") -> obj(title, bytes)
                start.startsWith("Kaydara FBX") || fileName.endsWith(".fbx", true) -> throw Refused("FBX는 읽을 수 없습니다. Blender 같은 프로그램에서 GLB로 내보내 주세요.")
                else -> throw Refused("읽을 수 있는 3D 파일이 아닙니다. GLB, VRM, OBJ, STL 파일을 골라 주세요.")
            }
        } catch (e: Refused) {
            throw e
        } catch (e: OutOfMemoryError) {
            throw Refused("모델이 너무 커서 메모리가 부족합니다.")
        } catch (e: Exception) {
            throw Refused("파일이 손상되었거나 지원하지 않는 내용이 있습니다.").also { it.initCause(e) }
        }
    }

    // ---- OBJ ----

    private fun obj(title: String, bytes: ByteArray): SceneModel {
        val v = ArrayList<FloatArray>(); val c = ArrayList<Int>(); val n = ArrayList<FloatArray>()
        val b = ModelBuilder()
        bytes.inputStream().bufferedReader().useLines { lines ->
            for (line in lines) {
                val s = line.trim()
                when {
                    s.startsWith("v ") -> s.split(SPACE).let { p ->
                        v += floatArrayOf(p[1].toFloat(), p[2].toFloat(), p[3].toFloat())
                        // Some programs write a colour behind the position.
                        c += if (p.size >= 7) rgb(p[4].toFloat(), p[5].toFloat(), p[6].toFloat()) else GREY
                    }
                    s.startsWith("vn ") -> s.split(SPACE).let { p -> n += floatArrayOf(p[1].toFloat(), p[2].toFloat(), p[3].toFloat()) }
                    s.startsWith("f ") -> {
                        val corners = s.split(SPACE).drop(1).map { it.split('/') }
                        fun put(k: List<String>) {
                            val i = k[0].toInt().let { if (it < 0) v.size + it else it - 1 }
                            val m = k.getOrNull(2)?.toIntOrNull()?.let { if (it < 0) n.size + it else it - 1 }
                            b.corner(v[i], m?.let { n.getOrNull(it) }, c[i])
                        }
                        for (k in 1 until corners.size - 1) { put(corners[0]); put(corners[k]); put(corners[k + 1]) }
                    }
                }
            }
        }
        return b.build(title, metres = false)
    }

    private val SPACE = Regex("\\s+")

    // ---- STL ----

    private fun isBinaryStl(bytes: ByteArray): Boolean {
        if (bytes.size < 134) return false
        val n = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getInt(80).toLong() and 0xFFFFFFFFL
        return 84 + n * 50 == bytes.size.toLong()
    }

    /** STL files usually have z pointing up. */
    private fun stl(title: String, bytes: ByteArray): SceneModel {
        val b = ModelBuilder()
        fun put(x: Float, y: Float, z: Float) = b.corner(floatArrayOf(x, z, -y), null, GREY)
        if (isBinaryStl(bytes)) {
            val d = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val n = d.getInt(80)
            for (t in 0 until n) for (k in 0 until 3) { val o = 84 + t * 50 + 12 + k * 12; put(d.getFloat(o), d.getFloat(o + 4), d.getFloat(o + 8)) }
        } else {
            for (m in Regex("vertex\\s+(\\S+)\\s+(\\S+)\\s+(\\S+)").findAll(bytes.toString(Charsets.ISO_8859_1))) put(m.groupValues[1].toFloat(), m.groupValues[2].toFloat(), m.groupValues[3].toFloat())
        }
        return b.build(title, metres = false)
    }

    // ---- glTF ----

    private fun glb(title: String, bytes: ByteArray): SceneModel {
        val d = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        if (d.getInt(4) != 2) throw Refused("오래된 glTF 1.0 파일은 읽을 수 없습니다. 2.0으로 다시 내보내 주세요.")
        var at = 12
        var json: String? = null
        var bin: ByteBuffer? = null
        while (at + 8 <= bytes.size) {
            val length = d.getInt(at); val type = d.getInt(at + 4)
            require(length >= 0 && at + 8L + length <= bytes.size)
            if (type == 0x4E4F534A) json = String(bytes, at + 8, length, Charsets.UTF_8)
            if (type == 0x004E4942 && bin == null) bin = slice(d, at + 8, length)
            at += 8 + length
        }
        return Gltf(requireNotNull(json), bin).model(title)
    }

    private fun slice(b: ByteBuffer, at: Int, length: Int): ByteBuffer = b.duplicate().run { position(at); limit(at + length); slice().order(ByteOrder.LITTLE_ENDIAN) }

    private class Gltf(text: String, private val bin: ByteBuffer?) {
        private val root = Json.parseToJsonElement(text).jsonObject
        private fun list(name: String): JsonArray = root[name]?.jsonArray ?: JsonArray(emptyList())
        private fun JsonObject.int(name: String) = this[name]?.jsonPrimitive?.intOrNull
        private fun JsonObject.floats(name: String) = this[name]?.jsonArray?.map { it.jsonPrimitive.floatOrNull ?: 0f }?.toFloatArray()
        private fun JsonObject.text(name: String) = this[name]?.jsonPrimitive?.contentOrNull

        private val buffers = list("buffers").map { b ->
            val uri = b.jsonObject.text("uri")
            when {
                uri == null -> bin ?: throw Refused("모델의 데이터가 파일에 들어 있지 않습니다.")
                uri.startsWith("data:") -> ByteBuffer.wrap(Base64.getDecoder().decode(uri.substringAfter("base64,"))).order(ByteOrder.LITTLE_ENDIAN)
                else -> throw Refused("여러 파일로 나뉜 glTF입니다. 한 파일로 된 GLB로 내보내 주세요.")
            }
        }

        private fun view(index: Int): Pair<ByteBuffer, Int?> {
            val v = list("bufferViews")[index].jsonObject
            return slice(buffers[v.int("buffer") ?: 0], v.int("byteOffset") ?: 0, v.int("byteLength")!!) to v.int("byteStride")
        }

        /** An accessor as numbers, [n] for each element. */
        private fun numbers(index: Int): Pair<FloatArray, Int> {
            val a = list("accessors")[index].jsonObject
            if (a["sparse"] != null) throw Refused("이 모델의 저장 방식(sparse)은 읽을 수 없습니다. GLB로 다시 내보내 주세요.")
            val n = when (a.text("type")) { "SCALAR" -> 1; "VEC2" -> 2; "VEC3" -> 3; "VEC4" -> 4; "MAT4" -> 16; else -> throw IllegalArgumentException() }
            val count = a.int("count")!!
            require(count in 0..4_000_000)
            val type = a.int("componentType")!!
            val bytes = when (type) { 5120, 5121 -> 1; 5122, 5123 -> 2; else -> 4 }
            val out = FloatArray(count * n)
            val (b, stride) = view(a.int("bufferView") ?: return out to n)
            val step = stride ?: (bytes * n)
            val from = a.int("byteOffset") ?: 0
            val share = a["normalized"]?.jsonPrimitive?.contentOrNull == "true"
            for (i in 0 until count) for (k in 0 until n) {
                val o = from + i * step + k * bytes
                out[i * n + k] = when (type) {
                    5120 -> b.get(o).toFloat() / if (share) 127f else 1f
                    5121 -> (b.get(o).toInt() and 0xFF) / if (share) 255f else 1f
                    5122 -> b.getShort(o).toFloat() / if (share) 32767f else 1f
                    5123 -> (b.getShort(o).toInt() and 0xFFFF) / if (share) 65535f else 1f
                    5125 -> (b.getInt(o).toLong() and 0xFFFFFFFFL).toFloat()
                    else -> b.getFloat(o)
                }
            }
            return out to n
        }

        private fun indices(index: Int): IntArray {
            val a = list("accessors")[index].jsonObject
            val count = a.int("count")!!
            require(count in 0..12_000_000)
            val (b, _) = view(a.int("bufferView")!!)
            val from = a.int("byteOffset") ?: 0
            return when (a.int("componentType")) {
                5121 -> IntArray(count) { b.get(from + it).toInt() and 0xFF }
                5123 -> IntArray(count) { b.getShort(from + it * 2).toInt() and 0xFFFF }
                else -> IntArray(count) { b.getInt(from + it * 4) }
            }
        }

        private class Paint(val factor: FloatArray, val picture: Bitmap?, val uv: Int)

        private val paints = HashMap<Int?, Paint>()

        private fun paint(material: Int?): Paint = paints.getOrPut(material) {
            val m = material?.let { list("materials").getOrNull(it)?.jsonObject }
            val p = m?.get("pbrMetallicRoughness")?.jsonObject
            val t = p?.get("baseColorTexture")?.jsonObject
            val picture = runCatching {
                t?.int("index")?.let { list("textures")[it].jsonObject.int("source") }?.let { source ->
                    val image = list("images")[source].jsonObject
                    val bytes = image.int("bufferView")?.let { view(it).first }?.let { b -> ByteArray(b.remaining()).also { b.duplicate().get(it) } }
                        ?: Base64.getDecoder().decode(image.text("uri")!!.substringAfter("base64,"))
                    val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
                    var shrink = 1
                    while (maxOf(size.outWidth, size.outHeight) / shrink > 512) shrink *= 2
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = shrink })
                }
            }.getOrNull()
            Paint(p?.floats("baseColorFactor") ?: if (m == null) floatArrayOf(0.62f, 0.63f, 0.67f, 1f) else floatArrayOf(1f, 1f, 1f, 1f), picture, t?.int("texCoord") ?: 0)
        }

        fun model(title: String): SceneModel {
            val needed = root["extensionsRequired"]?.jsonArray?.map { it.jsonPrimitive.contentOrNull }.orEmpty()
            if ("KHR_draco_mesh_compression" in needed || "EXT_meshopt_compression" in needed) throw Refused("압축된 모델(Draco 등)은 읽을 수 없습니다. 압축 없이 GLB로 내보내 주세요.")
            val nodes = list("nodes").map { it.jsonObject }
            val world = arrayOfNulls<FloatArray>(nodes.size)
            fun place(i: Int, above: FloatArray, depth: Int) {
                require(depth < 256 && world[i] == null)
                val m = times(above, own(nodes[i])).also { world[i] = it }
                nodes[i]["children"]?.jsonArray?.forEach { place(it.jsonPrimitive.intOrNull!!, m, depth + 1) }
            }
            val scene = list("scenes").getOrNull(root.int("scene") ?: 0)?.jsonObject?.get("nodes")?.jsonArray?.map { it.jsonPrimitive.intOrNull!! }
            val children = nodes.flatMap { it["children"]?.jsonArray?.map { c -> c.jsonPrimitive.intOrNull!! }.orEmpty() }.toSet()
            for (r in scene ?: nodes.indices.filter { it !in children }) place(r, IDENTITY, 0)
            val b = ModelBuilder()
            for ((i, node) in nodes.withIndex()) {
                val at = world[i] ?: continue
                val mesh = node.int("mesh") ?: continue
                val bones = node.int("skin")?.let { s ->
                    val skin = list("skins")[s].jsonObject
                    val inverse = skin.int("inverseBindMatrices")?.let { numbers(it).first }
                    skin["joints"]!!.jsonArray.mapIndexed { k, j -> times(world[j.jsonPrimitive.intOrNull!!] ?: IDENTITY, inverse?.copyOfRange(k * 16, k * 16 + 16) ?: IDENTITY) }
                }
                for (p in list("meshes")[mesh].jsonObject["primitives"]!!.jsonArray) piece(p.jsonObject, at, bones, b)
            }
            return b.build(title, metres = true)
        }

        private fun piece(p: JsonObject, at: FloatArray, bones: List<FloatArray>?, b: ModelBuilder) {
            val mode = p.int("mode") ?: 4
            if (mode !in 4..6) return
            val has = p["attributes"]!!.jsonObject
            val (v, _) = numbers(has.int("POSITION") ?: return)
            val n = has.int("NORMAL")?.let { numbers(it).first }
            val paint = paint(p.int("material"))
            val uv = if (paint.picture != null) has.int("TEXCOORD_${paint.uv}")?.let { numbers(it).first } else null
            val tint = has.int("COLOR_0")?.let { numbers(it) }
            val joints = if (bones != null) has.int("JOINTS_0")?.let { numbers(it).first } else null
            val weights = if (bones != null) has.int("WEIGHTS_0")?.let { numbers(it).first } else null
            val count = v.size / 3
            val index = p.int("indices")?.let { indices(it) } ?: IntArray(count) { it }

            val pos = arrayOfNulls<FloatArray>(count); val nrm = arrayOfNulls<FloatArray>(count); val col = IntArray(count)
            fun ready(i: Int) {
                if (pos[i] != null) return
                val m = if (joints != null && weights != null) {
                    FloatArray(16).also { sum -> for (k in 0 until 4) { val w = weights[i * 4 + k]; if (w > 0f) { val bone = bones!![joints[i * 4 + k].toInt()]; for (e in 0 until 16) sum[e] += bone[e] * w } } }
                } else at
                val x = v[i * 3]; val y = v[i * 3 + 1]; val z = v[i * 3 + 2]
                pos[i] = FloatArray(3) { r -> m[r] * x + m[4 + r] * y + m[8 + r] * z + m[12 + r] }
                // Right for turned and evenly scaled parts, which is nearly all there is.
                nrm[i] = n?.let { FloatArray(3) { r -> m[r] * it[i * 3] + m[4 + r] * it[i * 3 + 1] + m[8 + r] * it[i * 3 + 2] } }
                var r = shown(paint.factor[0]); var g = shown(paint.factor[1]); var bl = shown(paint.factor[2])
                if (tint != null) { r *= shown(tint.first[i * tint.second]); g *= shown(tint.first[i * tint.second + 1]); bl *= shown(tint.first[i * tint.second + 2]) }
                if (uv != null && paint.picture != null) {
                    fun wrap(t: Float, size: Int) = (((t % 1f) + 1f) % 1f * size).toInt().coerceIn(0, size - 1)
                    val c = paint.picture.getPixel(wrap(uv[i * 2], paint.picture.width), wrap(uv[i * 2 + 1], paint.picture.height))
                    r *= (c shr 16 and 255) / 255f; g *= (c shr 8 and 255) / 255f; bl *= (c and 255) / 255f
                }
                col[i] = rgb(r, g, bl)
            }
            fun put(i: Int) { ready(i); b.corner(pos[i]!!, nrm[i], col[i]) }
            when (mode) {
                4 -> for (t in 0 until index.size / 3) for (k in 0 until 3) put(index[t * 3 + k])
                5 -> for (t in 0 until index.size - 2) { put(index[t]); put(index[t + 1 + t % 2]); put(index[t + 2 - t % 2]) }
                6 -> for (t in 1 until index.size - 1) { put(index[0]); put(index[t]); put(index[t + 1]) }
            }
        }

        private fun own(node: JsonObject): FloatArray {
            node.floats("matrix")?.let { if (it.size == 16) return it }
            val t = node.floats("translation") ?: floatArrayOf(0f, 0f, 0f)
            val q = node.floats("rotation") ?: floatArrayOf(0f, 0f, 0f, 1f)
            val s = node.floats("scale") ?: floatArrayOf(1f, 1f, 1f)
            val (x, y, z) = q; val w = q[3]
            return floatArrayOf(
                (1 - 2 * (y * y + z * z)) * s[0], 2 * (x * y + z * w) * s[0], 2 * (x * z - y * w) * s[0], 0f,
                2 * (x * y - z * w) * s[1], (1 - 2 * (x * x + z * z)) * s[1], 2 * (y * z + x * w) * s[1], 0f,
                2 * (x * z + y * w) * s[2], 2 * (y * z - x * w) * s[2], (1 - 2 * (x * x + y * y)) * s[2], 0f,
                t[0], t[1], t[2], 1f,
            )
        }

        /** Column by column, as glTF stores them. */
        private fun times(a: FloatArray, b: FloatArray) = FloatArray(16) { i -> (0 until 4).sumOf { k -> (a[k * 4 + i % 4] * b[i / 4 * 4 + k]).toDouble() }.toFloat() }

        private companion object { val IDENTITY = FloatArray(16) { if (it % 5 == 0) 1f else 0f } }
    }

    /** glTF gives colours as amounts of light; the screen wants them as they look. */
    private fun shown(v: Float): Float = v.coerceIn(0f, 1f).let { if (it <= 0.0031308f) it * 12.92f else 1.055f * it.pow(1 / 2.4f) - 0.055f }

    private fun rgb(r: Float, g: Float, b: Float): Int {
        fun ch(v: Float) = (v.coerceIn(0f, 1f) * 255).roundToInt()
        return (ch(r) shl 16) or (ch(g) shl 8) or ch(b)
    }
}
