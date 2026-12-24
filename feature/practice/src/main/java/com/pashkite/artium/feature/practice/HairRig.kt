package com.pashkite.artium.feature.practice

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min

/**
 * Lets long hair hang (ADR-0033). A few guide strands run through the hair; each keeps the direction of the
 * head at its root and turns towards the ground further down, and is pushed out where it would enter the
 * body. The hair is drawn along with the strands. The result depends on the pose alone, not on how it was reached.
 */
internal class HairRig private constructor(private val mesh: SkinnedMesh, private val strands: List<Strand>) {
    /** [points] from the head joint in the rest pose; [clear]: how far the strand stays from the skin at each. */
    private class Strand(val points: List<Vec3>, val clear: FloatArray, val sheet: Boolean)

    private val head = mesh.restPositions[mesh.boneNames.indexOf("head")]

    /** Up to four (strand, point) pairs for each vertex; none = it stays with the head. */
    private val holds = IntArray(mesh.vertexCount * 4) { -1 }
    private val shares = FloatArray(mesh.vertexCount * 4)
    private val rest = FloatArray(mesh.positions.size)

    init {
        val sheet = strands.withIndex().filter { it.value.sheet }
        for (i in 0 until mesh.vertexCount) {
            var v = Vec3(mesh.positions[i * 3], mesh.positions[i * 3 + 1], mesh.positions[i * 3 + 2]) - head
            var n = 0
            fun hold(strand: Int, at: Float, share: Float) {
                val last = strands[strand].points.size - 1
                val a = at.coerceIn(0f, last.toFloat())
                val j = min(a.toInt(), last - 1)
                for ((p, w) in listOf(j to 1f - (a - j), j + 1 to a - j)) {
                    holds[i * 4 + n] = strand * 64 + p
                    shares[i * 4 + n++] = w * share
                }
            }
            // The strand this vertex belongs to, if it lies close enough to one.
            val own = strands.withIndex().filter { !it.value.sheet }.map { (k, s) -> Triple(k, s, s.nearest(v)) }
                .filter { (_, s, near) -> near.second < s.clear[near.first.toInt()] * 1.9f + 0.012f && near.first > 0f }.minByOrNull { it.third.second }
            if (own != null) {
                hold(own.first, own.third.first, 1f)
            } else if (sheet.isNotEmpty() && v.y < sheet[0].value.points[0].y) {
                // The hair down the back hangs in front of no one: draw its inner side towards the strands.
                val s = sheet[0].value
                val at = s.nearestByHeight(v.y)
                val z = s.points[at.toInt()].z
                if (v.z > z) v = Vec3(v.x, v.y, z + (v.z - z) * mix(1f, 0.45f, smooth(-0.04f, -0.16f, v.y)))
                val right = sheet.indexOfFirst { it.value.points[0].x >= v.x }.let { if (it < 0) sheet.size - 1 else it }
                if (right == 0 || v.x >= sheet.last().value.points[0].x) {
                    hold(sheet[right].index, at, 1f)
                } else {
                    val a = sheet[right - 1]; val b = sheet[right]
                    val t = (v.x - a.value.points[0].x) / (b.value.points[0].x - a.value.points[0].x)
                    hold(a.index, at, 1f - t)
                    hold(b.index, at, t)
                }
            }
            rest[i * 3] = v.x; rest[i * 3 + 1] = v.y; rest[i * 3 + 2] = v.z
        }
    }

    private fun Strand.nearestByHeight(y: Float): Float {
        for (j in 0 until points.size - 1) if (y >= points[j + 1].y) return j + ((points[j].y - y) / (points[j].y - points[j + 1].y)).coerceIn(0f, 1f)
        return points.size - 1f
    }

    /** Where along the strand [v] is closest to it, and how far away. */
    private fun Strand.nearest(v: Vec3): Pair<Float, Float> {
        var best = 0f to Float.MAX_VALUE
        for (j in 0 until points.size - 1) {
            val d = points[j + 1] - points[j]
            val t = ((v - points[j]).dot(d) / d.dot(d)).coerceIn(0f, 1f)
            val gap = (v - points[j] - d * t).len()
            if (gap < best.second) best = j + t to gap
        }
        return best
    }

    /**
     * Vertices and normals of the hair with the head at [pose], scaled by [k]. [skin] and [skinNormals] are the
     * posed body, [parts] its body parts; clothes add [cloth] to the distance kept from it.
     */
    fun hang(pose: JointPose, k: Float, skin: FloatArray, skinNormals: FloatArray, parts: ByteArray, cloth: Float): Pair<FloatArray, FloatArray> {
        val r = pose.rotation
        // The head's turn about the vertical, without its tilt: how the hair would hang from an upright head.
        val upright = Mat3.rotY(Math.toDegrees(atan2(r.m[2] - r.m[6], r.m[0] + r.m[8]).toDouble()).toFloat())
        // Only the body around the hair matters.
        val reach = 0.75f * k
        val near = (0 until skin.size / 3).filter { i ->
            parts[i].toInt() != 5 && parts[i].toInt() != 4 && abs(skin[i * 3] - pose.position.x) < reach && abs(skin[i * 3 + 1] - pose.position.y) < reach && abs(skin[i * 3 + 2] - pose.position.z) < reach
        }.toIntArray()

        fun outside(p: Vec3, clear: Float): Vec3 {
            var best = Float.MAX_VALUE
            var at = -1
            for (i in near) {
                val x = skin[i * 3] - p.x; val y = skin[i * 3 + 1] - p.y; val z = skin[i * 3 + 2] - p.z
                val d = x * x + y * y + z * z
                if (d < best) { best = d; at = i }
            }
            if (at < 0 || best > 0.15f * 0.15f) return p
            val n = Vec3(skinNormals[at * 3], skinNormals[at * 3 + 1], skinNormals[at * 3 + 2])
            val gap = (p - Vec3(skin[at * 3], skin[at * 3 + 1], skin[at * 3 + 2])).dot(n)
            return if (gap < clear) p + n * (clear - gap) else p
        }

        val hung = strands.map { s ->
            val out = Array(s.points.size) { pose.position }
            out[0] = pose.position + r * (s.points[0] * k)
            for (j in 1 until s.points.size) {
                val d = (s.points[j] - s.points[j - 1]) * k
                val length = d.len()
                val loose = LOOSE[min(j - 1, LOOSE.size - 1)]
                var p = out[j - 1] + ((r * d) * (1f - loose) + (upright * d) * loose).norm() * length
                if (j > 1) repeat(4) {
                    p = outside(p, s.clear[j] * k + cloth)
                    p = out[j - 1] + (p - out[j - 1]).norm() * length
                }
                out[j] = p
            }
            out
        }
        // Neighbouring strands of a sheet of hair do not part far from each other.
        val sheet = strands.indices.filter { strands[it].sheet }
        repeat(2) {
            val old = sheet.map { hung[it].copyOf() }
            for (c in 1 until sheet.size - 1) for (j in 2 until old[c].size) {
                val p = old[c][j] * 0.5f + (old[c - 1][j] + old[c + 1][j]) * 0.25f
                hung[sheet[c]][j] = outside(p, strands[sheet[c]].clear[j] * k + cloth)
            }
        }
        val frames = strands.mapIndexed { i, s ->
            Array(s.points.size) { j ->
                if (j == 0) return@Array r
                val a = max(0, j - 1); val b = min(s.points.size - 1, j + 1)
                between(r * (s.points[b] - s.points[a]).norm(), (hung[i][b] - hung[i][a]).norm()) * r
            }
        }

        val v = FloatArray(rest.size)
        val n = FloatArray(rest.size)
        for (i in 0 until mesh.vertexCount) {
            val p = Vec3(rest[i * 3], rest[i * 3 + 1], rest[i * 3 + 2])
            val m = Vec3(mesh.normals[i * 3], mesh.normals[i * 3 + 1], mesh.normals[i * 3 + 2])
            var q = Vec3(0f, 0f, 0f)
            var w = Vec3(0f, 0f, 0f)
            if (holds[i * 4] < 0) {
                q = pose.position + r * (p * k)
                w = r * m
            } else {
                for (h in 0 until 4) {
                    val share = shares[i * 4 + h]
                    if (share == 0f) continue
                    val s = holds[i * 4 + h] / 64; val j = holds[i * 4 + h] % 64
                    q += (hung[s][j] + frames[s][j] * ((p - strands[s].points[j]) * k)) * share
                    w += (frames[s][j] * m) * share
                }
                w = w.norm()
            }
            v[i * 3] = q.x; v[i * 3 + 1] = q.y; v[i * 3 + 2] = q.z
            n[i * 3] = w.x; n[i * 3 + 1] = w.y; n[i * 3 + 2] = w.z
        }
        return v to n
    }

    companion object {
        /** How far each piece of a strand, from the root on, has turned from following the head to hanging down. */
        private val LOOSE = floatArrayOf(0.25f, 0.6f, 0.85f, 1f)

        private val rigs = HashMap<HairStyle, HairRig?>()

        /** Null for hair too short to hang. */
        fun of(style: HairStyle): HairRig? = synchronized(rigs) {
            rigs.getOrPut(style) {
                val mesh = style.mesh?.let(SkinnedMesh::load) ?: return@getOrPut null
                strands(style)?.let { HairRig(mesh, it) }
            }
        }

        // These follow the shapes made in tools/mannequin/build_figures.py (hair_field).
        private fun strands(style: HairStyle): List<Strand>? = when (style) {
            HairStyle.LONG -> listOf(-0.088f, -0.046f, 0f, 0.046f, 0.088f).map { x ->
                val z = -0.100f + 0.045f * (abs(x) / 0.088f) * (abs(x) / 0.088f)
                Strand(List(9) { Vec3(x * (1f - 0.03f * it), 0.02f - 0.057f * it, z + 0.002f * it) }, FloatArray(9) { 0.012f }, sheet = true)
            } + locks(-0.190f)
            HairStyle.PONYTAIL -> listOf(tail(1f, PONYTAIL, floatArrayOf(0.022f, 0.040f, 0.052f, 0.050f, 0.032f, 0.010f))) + locks(-0.090f)
            HairStyle.TWIN -> listOf(-1f, 1f).map { k -> tail(k, TWIN, floatArrayOf(0.018f, 0.033f, 0.041f, 0.039f, 0.025f, 0.010f)) } + locks(-0.080f)
            HairStyle.BOB -> locks(-0.070f)
            HairStyle.BUN -> locks(-0.055f)
            else -> null
        }

        /** The strands in front of the ears, down to [low]. */
        private fun locks(low: Float) = listOf(-1f, 1f).map { k -> Strand(List(5) { Vec3(k * 0.080f, mix(0.030f, low, it / 4f), 0.045f) }, FloatArray(5) { 0.012f }, sheet = false) }

        private val PONYTAIL = listOf(Vec3(0f, 0.148f, -0.150f), Vec3(0f, 0.140f, -0.195f), Vec3(0f, 0.050f, -0.225f), Vec3(0f, -0.090f, -0.215f), Vec3(0f, -0.230f, -0.185f), Vec3(0f, -0.345f, -0.150f))
        private val TWIN = listOf(Vec3(0.112f, 0.124f, -0.048f), Vec3(0.146f, 0.112f, -0.052f), Vec3(0.166f, 0.020f, -0.054f), Vec3(0.166f, -0.110f, -0.046f), Vec3(0.156f, -0.240f, -0.034f), Vec3(0.142f, -0.350f, -0.022f))

        /** The middle line of a bound tail, with a point halfway along each long piece. */
        private fun tail(side: Float, line: List<Vec3>, radii: FloatArray): Strand {
            val pts = ArrayList<Vec3>()
            val size = ArrayList<Float>()
            for (i in line.indices) {
                pts += Vec3(line[i].x * side, line[i].y, line[i].z); size += radii[i]
                if (i in 1 until line.size - 1) { pts += ((line[i] + line[i + 1]) * 0.5f).let { Vec3(it.x * side, it.y, it.z) }; size += (radii[i] + radii[i + 1]) / 2 }
            }
            return Strand(pts, size.toFloatArray(), sheet = false)
        }

        /** The smallest rotation that takes direction [a] to [b]. */
        private fun between(a: Vec3, b: Vec3): Mat3 {
            val c = a.dot(b)
            if (c < -0.999f) return Mat3.rotX(180f)
            val v = a.cross(b)
            val h = 1f / (1f + c)
            return Mat3(floatArrayOf(
                c + h * v.x * v.x, h * v.x * v.y - v.z, h * v.x * v.z + v.y,
                h * v.x * v.y + v.z, c + h * v.y * v.y, h * v.y * v.z - v.x,
                h * v.x * v.z - v.y, h * v.y * v.z + v.x, c + h * v.z * v.z,
            ))
        }

        private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t
        private fun smooth(from: Float, to: Float, v: Float) = ((v - from) / (to - from)).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
    }
}
