package com.pashkite.artium.feature.practice

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Solid 3D mannequin renderer (G03, ADR-0006).
 *
 * The body is one closed skin with separate fingers (tools/mannequin/build_figures.py →
 * resources/mannequin/male.bin, ADR-0030), deformed by linear blend skinning from
 * the forward-kinematics pose. If the mesh resource cannot be read, a capsule body is built instead. The
 * posed mesh is rasterised in software with a
 * depth buffer: per-pixel Lambert shading from a world-fixed light, a cast shadow on the floor along the
 * light direction, and outlines where body parts or depth change (useful as a drawing reference).
 * Pure Kotlin on an IntArray so it runs the same on device and in JVM tests.
 */
internal class Mat3(val m: FloatArray) {
    operator fun times(o: Mat3): Mat3 {
        val r = FloatArray(9)
        for (i in 0 until 3) for (j in 0 until 3) {
            r[i * 3 + j] = m[i * 3] * o.m[j] + m[i * 3 + 1] * o.m[3 + j] + m[i * 3 + 2] * o.m[6 + j]
        }
        return Mat3(r)
    }

    operator fun times(v: Vec3): Vec3 = Vec3(
        m[0] * v.x + m[1] * v.y + m[2] * v.z,
        m[3] * v.x + m[4] * v.y + m[5] * v.z,
        m[6] * v.x + m[7] * v.y + m[8] * v.z,
    )

    companion object {
        val I = Mat3(floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f))

        private fun rad(d: Float) = Math.toRadians(d.toDouble()).toFloat()

        fun rotX(d: Float): Mat3 { val c = cos(rad(d)); val s = sin(rad(d)); return Mat3(floatArrayOf(1f, 0f, 0f, 0f, c, -s, 0f, s, c)) }
        fun rotY(d: Float): Mat3 { val c = cos(rad(d)); val s = sin(rad(d)); return Mat3(floatArrayOf(c, 0f, s, 0f, 1f, 0f, -s, 0f, c)) }
        fun rotZ(d: Float): Mat3 { val c = cos(rad(d)); val s = sin(rad(d)); return Mat3(floatArrayOf(c, -s, 0f, s, c, 0f, 0f, 0f, 1f)) }

        /** A joint's local rotation: X first, then Y, then Z (the order the presets were authored in). */
        fun euler(x: Float, y: Float, z: Float): Mat3 = rotZ(z) * rotY(y) * rotX(x)
    }
}

internal operator fun Vec3.minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
internal operator fun Vec3.times(k: Float) = Vec3(x * k, y * k, z * k)
internal fun Vec3.dot(o: Vec3) = x * o.x + y * o.y + z * o.z
internal fun Vec3.cross(o: Vec3) = Vec3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
internal fun Vec3.len() = sqrt(dot(this))
internal fun Vec3.norm(): Vec3 { val l = len(); return if (l < 1e-6f) Vec3(0f, 1f, 0f) else this * (1f / l) }

/** A line drawn on the skin: the construction cross of the face. */
internal class SurfaceLine(val kind: Int, val points: FloatArray)

/** Skinned mesh read from `resources/mannequin/` (written by tools/mannequin/build_figures.py). */
internal class SkinnedMesh(
    val boneNames: List<String>,
    val restPositions: List<Vec3>,
    val positions: FloatArray,
    val normals: FloatArray,
    val parts: ByteArray,
    val boneIndices: ByteArray,
    val boneWeights: ByteArray,
    val triangles: ShortArray,
    val lines: List<SurfaceLine> = emptyList(),
    /** For a skirt: how far, and in which direction, each point hangs away from the body. It sinks when a pose turns it upwards. */
    val slack: FloatArray? = null,
) {
    val vertexCount: Int get() = parts.size
    val triangleCount: Int get() = triangles.size / 3

    /** Where eyes, brows and mouth are drawn. */
    val face: FaceSurface by lazy { FaceSurface(this) }

    /** Above 0 where a figure in a plain suit is bare: beyond the collar and the cuffs. Straight edges, unlike [parts]. */
    val bare: FloatArray by lazy {
        val neck = restPositions[boneNames.indexOf("neck")].y
        val wrist = restPositions[boneNames.indexOf("wrist_R")]
        FloatArray(vertexCount) { i ->
            val x = kotlin.math.abs(positions[i * 3])
            val y = positions[i * 3 + 1]
            val collar = y - (neck + 0.028f - 0.35f * positions[i * 3 + 2])
            val cuff = if (parts[i].toInt() == 5 || parts[i].toInt() == 3 && x > wrist.x - 0.07f) wrist.y + 0.016f - y else -1f
            kotlin.math.max(collar, cuff)
        }
    }

    companion object {

        fun read(bytes: ByteArray): SkinnedMesh {
            val b = java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            val magic = ByteArray(4).also { b.get(it) }
            require(String(magic, Charsets.US_ASCII) == "ARTM") { "not a mannequin mesh" }
            require(b.short.toInt() == 2) { "unsupported mannequin mesh version" }
            val nBones = b.short.toInt() and 0xFFFF
            val names = ArrayList<String>(nBones)
            val rest = ArrayList<Vec3>(nBones)
            repeat(nBones) {
                val len = b.get().toInt() and 0xFF
                names += String(ByteArray(len).also { a -> b.get(a) }, Charsets.UTF_8)
                rest += Vec3(b.float, b.float, b.float)
            }
            val nv = b.int
            val pos = FloatArray(nv * 3); val nrm = FloatArray(nv * 3)
            val part = ByteArray(nv); val idx = ByteArray(nv * 4); val wts = ByteArray(nv * 4)
            for (i in 0 until nv) {
                for (k in 0 until 3) pos[i * 3 + k] = b.float
                for (k in 0 until 3) nrm[i * 3 + k] = b.float
                part[i] = b.get()
                for (k in 0 until 4) idx[i * 4 + k] = b.get()
                for (k in 0 until 4) wts[i * 4 + k] = b.get()
            }
            val nt = b.int
            val tris = ShortArray(nt * 3) { b.short }
            val lines = List(b.short.toInt() and 0xFFFF) {
                val kind = b.get().toInt()
                val points = FloatArray((b.get().toInt() and 0xFF) * 3)
                for (k in points.indices) points[k] = b.float
                SurfaceLine(kind, points)
            }
            return SkinnedMesh(names, rest, pos, nrm, part, idx, wts, tris, lines)
        }

        /** Loaded once from the classpath (packaged as a Java resource, so it also works in JVM tests). */
        fun load(name: String): SkinnedMesh? = synchronized(loaded) {
            loaded.getOrPut(name) {
                runCatching { SkinnedMesh::class.java.getResourceAsStream("/mannequin/$name.bin")?.use { read(it.readBytes()) } }.getOrNull()
            }
        }

        private val loaded = HashMap<String, SkinnedMesh?>()

        /** The figure of the practice screen. */
        val bundled: SkinnedMesh? get() = load("male")
    }
}

/** World pose of one joint. */
internal data class JointPose(val position: Vec3, val rotation: Mat3)

/** One triangle of the body mesh: positions, per-vertex normals and the body part it belongs to. */
internal class Tri(val a: Vec3, val b: Vec3, val c: Vec3, val na: Vec3, val nb: Vec3, val nc: Vec3, val part: Int)

object MannequinSolidRenderer {
    const val FLOOR_Y = -0.95f
    private const val BG = 0xFFF4F6FA.toInt()
    private const val FLOOR = 0xFFE6E9EF.toInt()

    internal fun solve(skeleton: List<ArticulatedJoint>): Map<String, JointPose> {
        val out = linkedMapOf<String, JointPose>()
        for (j in skeleton) {
            val parent = j.parentId?.let { out[it] }
            val pPos = parent?.position ?: Vec3(0f, 0f, 0f)
            val pRot = parent?.rotation ?: Mat3.I
            out[j.id] = JointPose(pPos + pRot * j.localOffset, pRot * Mat3.euler(j.rotXDeg, j.rotYDeg, j.rotZDeg))
        }
        return out
    }

    // ------------------------------------------------------------------------------------------ mesh
    private fun perpendicular(d: Vec3): Pair<Vec3, Vec3> {
        val helper = if (abs(d.y) < 0.9f) Vec3(0f, 1f, 0f) else Vec3(1f, 0f, 0f)
        val u = d.cross(helper).norm()
        return u to d.cross(u).norm()
    }

    /** Tapered capsule from a (radius ra) to b (radius rb): a cylinder band plus two hemispherical caps. */
    internal fun capsule(a: Vec3, ra: Float, b: Vec3, rb: Float, part: Int, out: MutableList<Tri>, seg: Int = 12) {
        val axis = b - a
        if (axis.len() < 1e-4f) return ellipsoid(a, Mat3.I, Vec3(ra, ra, ra), part, out, seg, seg / 2)
        val d = axis.norm()
        val (u, v) = perpendicular(d)
        // rings: cap at a (from pole to equator), band, cap at b (equator to pole)
        val rings = mutableListOf<Pair<List<Vec3>, List<Vec3>>>() // positions, normals
        val capSteps = 3
        fun ring(center: Vec3, r: Float, axial: Float): Pair<List<Vec3>, List<Vec3>> {
            // axial in [-1,1]: -1 pole at a-side, +1 pole at b-side; radius factor sqrt(1-axial²)
            val rf = sqrt(max(0f, 1f - axial * axial))
            val pts = ArrayList<Vec3>(seg)
            val nrm = ArrayList<Vec3>(seg)
            for (i in 0 until seg) {
                val t = (2 * Math.PI * i / seg).toFloat()
                val radial = u * cos(t) + v * sin(t)
                pts += center + radial * (r * rf) + d * (r * axial)
                nrm += (radial * rf + d * axial).norm()
            }
            return pts to nrm
        }
        for (k in 0..capSteps) rings += ring(a, ra, -1f + k.toFloat() / capSteps)
        for (k in 0..capSteps) rings += ring(b, rb, k.toFloat() / capSteps)
        stitch(rings, part, out, seg)
    }

    /** Ellipsoid with radii r in the frame `rot` around centre c. */
    internal fun ellipsoid(c: Vec3, rot: Mat3, r: Vec3, part: Int, out: MutableList<Tri>, seg: Int = 14, stacks: Int = 8) {
        val rings = mutableListOf<Pair<List<Vec3>, List<Vec3>>>()
        for (k in 0..stacks) {
            val phi = (Math.PI * k / stacks - Math.PI / 2).toFloat()
            val pts = ArrayList<Vec3>(seg)
            val nrm = ArrayList<Vec3>(seg)
            for (i in 0 until seg) {
                val t = (2 * Math.PI * i / seg).toFloat()
                val unit = Vec3(cos(phi) * cos(t), sin(phi), cos(phi) * sin(t))
                pts += c + rot * Vec3(unit.x * r.x, unit.y * r.y, unit.z * r.z)
                nrm += (rot * Vec3(unit.x / r.x, unit.y / r.y, unit.z / r.z)).norm()
            }
            rings += pts to nrm
        }
        stitch(rings, part, out, seg)
    }

    private fun stitch(rings: List<Pair<List<Vec3>, List<Vec3>>>, part: Int, out: MutableList<Tri>, seg: Int) {
        for (k in 0 until rings.size - 1) {
            val (p0, n0) = rings[k]
            val (p1, n1) = rings[k + 1]
            for (i in 0 until seg) {
                val j = (i + 1) % seg
                out += Tri(p0[i], p1[i], p1[j], n0[i], n1[i], n1[j], part)
                out += Tri(p0[i], p1[j], p0[j], n0[i], n1[j], n0[j], part)
            }
        }
    }

    /** Builds the posed body mesh. Part ids: 1 head, 2 torso, 3 arms, 4 legs, 5 hands. */
    internal fun buildMesh(skeleton: List<ArticulatedJoint>): List<Tri> {
        val mesh = SkinnedMesh.bundled ?: return buildCapsuleMesh(skeleton)
        return grounded(skin(mesh, solve(skeleton)))
    }

    /** Linear blend skinning: every vertex follows its bones' world rotation (rest pose has identity rotations). */
    internal fun skin(mesh: SkinnedMesh, pose: Map<String, JointPose>): List<Tri> {
        val nb = mesh.boneNames.size
        val rot = Array(nb) { pose[mesh.boneNames[it]]?.rotation ?: Mat3.I }
        val trans = Array(nb) { b ->
            val jp = pose[mesh.boneNames[b]]
            if (jp == null) Vec3(0f, 0f, 0f) else jp.position - jp.rotation * mesh.restPositions[b]
        }
        val nv = mesh.vertexCount
        val outP = arrayOfNulls<Vec3>(nv)
        val outN = arrayOfNulls<Vec3>(nv)
        for (i in 0 until nv) {
            val p = Vec3(mesh.positions[i * 3], mesh.positions[i * 3 + 1], mesh.positions[i * 3 + 2])
            val n = Vec3(mesh.normals[i * 3], mesh.normals[i * 3 + 1], mesh.normals[i * 3 + 2])
            var px = 0f; var py = 0f; var pz = 0f; var nx = 0f; var ny = 0f; var nz = 0f
            for (k in 0 until 4) {
                val w = (mesh.boneWeights[i * 4 + k].toInt() and 0xFF) / 255f
                if (w <= 0f) continue
                val b = mesh.boneIndices[i * 4 + k].toInt() and 0xFF
                val rp = rot[b] * p + trans[b]
                val rn = rot[b] * n
                px += rp.x * w; py += rp.y * w; pz += rp.z * w
                nx += rn.x * w; ny += rn.y * w; nz += rn.z * w
            }
            outP[i] = Vec3(px, py, pz)
            outN[i] = Vec3(nx, ny, nz).norm()
        }
        val tris = ArrayList<Tri>(mesh.triangleCount)
        val t = mesh.triangles
        for (k in 0 until mesh.triangleCount) {
            val a = t[k * 3].toInt() and 0xFFFF; val b = t[k * 3 + 1].toInt() and 0xFFFF; val c = t[k * 3 + 2].toInt() and 0xFFFF
            tris += Tri(outP[a]!!, outP[b]!!, outP[c]!!, outN[a]!!, outN[b]!!, outN[c]!!, mesh.parts[a].toInt())
        }
        return tris
    }

    /** Fallback body made of capsules and ellipsoids, used only if the Blender mesh resource is missing. */
    internal fun buildCapsuleMesh(skeleton: List<ArticulatedJoint>): List<Tri> {
        val pose = solve(skeleton)
        val byId = skeleton.associateBy { it.id }
        val tris = ArrayList<Tri>(8000)
        fun p(id: String) = pose.getValue(id).position
        fun r(id: String) = pose.getValue(id).rotation
        // Core masses
        ellipsoid(p("head") + r("head") * Vec3(0f, 0.08f, 0.015f), r("head"), Vec3(0.105f, 0.13f, 0.12f), 1, tris)
        ellipsoid(p("chest") + r("chest") * Vec3(0f, 0.04f, 0f), r("chest"), Vec3(0.18f, 0.19f, 0.125f), 2, tris)
        ellipsoid(p("pelvis") + r("pelvis") * Vec3(0f, -0.02f, 0f), r("pelvis"), Vec3(0.175f, 0.12f, 0.115f), 2, tris)
        capsule(p("pelvis"), 0.135f, p("spine"), 0.125f, 2, tris)
        capsule(p("spine"), 0.125f, p("chest"), 0.145f, 2, tris)
        capsule(p("chest"), 0.07f, p("neck"), 0.055f, 2, tris)
        capsule(p("neck"), 0.055f, p("head"), 0.05f, 1, tris)
        for (s in listOf("L", "R")) {
            capsule(p("clavicle_$s"), 0.06f, p("shoulder_$s"), 0.07f, 2, tris)
            capsule(p("shoulder_$s"), 0.068f, p("elbow_$s"), 0.05f, 3, tris)
            capsule(p("elbow_$s"), 0.05f, p("wrist_$s"), 0.036f, 3, tris)
            capsule(p("hip_$s"), 0.1f, p("knee_$s"), 0.066f, 4, tris)
            capsule(p("knee_$s"), 0.064f, p("ankle_$s"), 0.042f, 4, tris)
            capsule(p("ankle_$s"), 0.042f, p("foot_$s"), 0.036f, 4, tris)
            for (f in listOf("thumb", "index", "middle", "ring", "pinky")) {
                val base = "${f}_1_$s"
                capsule(p("wrist_$s"), 0.016f, p(base), 0.014f, 5, tris, 8)
                capsule(p(base), byId.getValue(base).radius, p("${f}_2_$s"), byId.getValue("${f}_2_$s").radius, 5, tris, 8)
                capsule(p("${f}_2_$s"), byId.getValue("${f}_2_$s").radius, p("${f}_3_$s"), byId.getValue("${f}_3_$s").radius, 5, tris, 8)
            }
        }
        return grounded(tris)
    }

    /** Moves the whole body up or down so its lowest point rests on the floor (kneeling, crouching, sitting). */
    private fun grounded(tris: List<Tri>): List<Tri> {
        var low = Float.POSITIVE_INFINITY
        for (t in tris) low = min(low, min(t.a.y, min(t.b.y, t.c.y)))
        val dy = FLOOR_Y - low
        if (abs(dy) < 1e-4f) return tris
        val d = Vec3(0f, dy, 0f)
        return tris.map { Tri(it.a + d, it.b + d, it.c + d, it.na, it.nb, it.nc, it.part) }
    }

    // ------------------------------------------------------------------------------------------ raster
    private class Projector(val cam: MannequinCamera, val w: Int, val h: Int) {
        private val view = Mat3.rotX(cam.pitchDeg) * Mat3.rotY(cam.yawDeg)

        /** Returns screen x, y and view depth (larger = nearer the camera). */
        fun project(p: Vec3): FloatArray {
            val v = view * Vec3(p.x, p.y - 0.05f, p.z)
            val s = if (cam.orthographic) min(w, h) * 0.42f / max(0.5f, cam.distance * 0.32f)
            else min(w, h) * 1.1f / max(0.4f, cam.distance - v.z)
            return floatArrayOf(w * 0.5f + (v.x + cam.panX) * s, h * 0.5f - (v.y + cam.panY) * s, v.z)
        }
    }

    fun lightDirection(cam: MannequinCamera): Vec3 {
        val az = Math.toRadians(cam.lightAzimuthDeg.toDouble()).toFloat()
        val el = Math.toRadians(cam.lightElevationDeg.toDouble()).toFloat()
        return Vec3(cos(el) * sin(az), sin(el), cos(el) * cos(az)).norm()
    }

    /** Renders to ARGB pixels (row-major, width*height). */
    fun renderPixels(skeleton: List<ArticulatedJoint>, cam: MannequinCamera, w: Int, h: Int): IntArray {
        val px = IntArray(w * h) { BG }
        val depth = FloatArray(w * h) { Float.NEGATIVE_INFINITY }
        val part = IntArray(w * h)
        val proj = Projector(cam, w, h)
        val light = lightDirection(cam)
        val tris = buildMesh(skeleton)

        // Floor disc and the body's cast shadow on it (projected along the light onto y = FLOOR_Y).
        if (cam.showFloorShadow) {
            val floorTris = ArrayList<Tri>()
            val up = Vec3(0f, 1f, 0f)
            val center = Vec3(0f, FLOOR_Y, 0f)
            for (i in 0 until 32) {
                val a0 = (2 * Math.PI * i / 32).toFloat()
                val a1 = (2 * Math.PI * (i + 1) / 32).toFloat()
                floorTris += Tri(center, Vec3(1.1f * cos(a0), FLOOR_Y, 1.1f * sin(a0)), Vec3(1.1f * cos(a1), FLOOR_Y, 1.1f * sin(a1)), up, up, up, 0)
            }
            val shadow = BooleanArray(w * h)
            val floorMask = BooleanArray(w * h)
            for (t in floorTris) rasterFlat(t, proj, w, h) { i -> floorMask[i] = true }
            if (light.y > 0.05f) {
                fun drop(q: Vec3) = q - light * ((q.y - FLOOR_Y) / light.y)
                for (t in tris) rasterFlat(Tri(drop(t.a), drop(t.b), drop(t.c), up, up, up, 0), proj, w, h) { i -> shadow[i] = true }
            }
            for (i in 0 until w * h) if (floorMask[i]) px[i] = if (shadow[i]) 0xFFC5CAD4.toInt() else FLOOR
        }

        for (t in tris) rasterShaded(t, proj, w, h, light, px, depth, part)
        outline(px, depth, part, w, h)
        return px
    }

    private inline fun rasterFlat(t: Tri, proj: Projector, w: Int, h: Int, plot: (Int) -> Unit) {
        val a = proj.project(t.a); val b = proj.project(t.b); val c = proj.project(t.c)
        val area = (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0])
        if (abs(area) < 1e-6f) return
        val x0 = max(0, floor(min(a[0], min(b[0], c[0]))).toInt()); val x1 = min(w - 1, ceil(max(a[0], max(b[0], c[0]))).toInt())
        val y0 = max(0, floor(min(a[1], min(b[1], c[1]))).toInt()); val y1 = min(h - 1, ceil(max(a[1], max(b[1], c[1]))).toInt())
        for (y in y0..y1) for (x in x0..x1) {
            val fx = x + 0.5f; val fy = y + 0.5f
            val w0 = ((b[0] - fx) * (c[1] - fy) - (b[1] - fy) * (c[0] - fx)) / area
            val w1 = ((c[0] - fx) * (a[1] - fy) - (c[1] - fy) * (a[0] - fx)) / area
            val w2 = 1f - w0 - w1
            if (w0 >= 0f && w1 >= 0f && w2 >= 0f) plot(y * w + x)
        }
    }

    private fun rasterShaded(t: Tri, proj: Projector, w: Int, h: Int, light: Vec3, px: IntArray, depth: FloatArray, part: IntArray) {
        val a = proj.project(t.a); val b = proj.project(t.b); val c = proj.project(t.c)
        val area = (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0])
        if (abs(area) < 1e-6f) return
        val x0 = max(0, floor(min(a[0], min(b[0], c[0]))).toInt()); val x1 = min(w - 1, ceil(max(a[0], max(b[0], c[0]))).toInt())
        val y0 = max(0, floor(min(a[1], min(b[1], c[1]))).toInt()); val y1 = min(h - 1, ceil(max(a[1], max(b[1], c[1]))).toInt())
        val base = when (t.part) { 1 -> floatArrayOf(238f, 224f, 206f); 5 -> floatArrayOf(232f, 216f, 198f); else -> floatArrayOf(230f, 214f, 196f) }
        for (y in y0..y1) for (x in x0..x1) {
            val fx = x + 0.5f; val fy = y + 0.5f
            val w0 = ((b[0] - fx) * (c[1] - fy) - (b[1] - fy) * (c[0] - fx)) / area
            val w1 = ((c[0] - fx) * (a[1] - fy) - (c[1] - fy) * (a[0] - fx)) / area
            val w2 = 1f - w0 - w1
            if (w0 < 0f || w1 < 0f || w2 < 0f) continue
            val z = a[2] * w0 + b[2] * w1 + c[2] * w2
            val i = y * w + x
            if (z <= depth[i]) continue
            depth[i] = z
            part[i] = t.part
            val n = (t.na * w0 + t.nb * w1 + t.nc * w2).norm()
            val diffuse = max(0f, n.dot(light))
            // Half-Lambert style terminator kept firm for drawing study: ambient 0.38, diffuse 0.62.
            val k = 0.5f + 0.55f * diffuse
            px[i] = (0xFF shl 24) or
                ((base[0] * k).toInt().coerceIn(0, 255) shl 16) or
                ((base[1] * k).toInt().coerceIn(0, 255) shl 8) or
                (base[2] * k).toInt().coerceIn(0, 255)
        }
    }

    /** Dark contour where the body meets the background, where parts meet, or where depth jumps. */
    private fun outline(px: IntArray, depth: FloatArray, part: IntArray, w: Int, h: Int) {
        val line = 0xFF3A3F4B.toInt()
        val edge = BooleanArray(w * h)
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            if (part[i] == 0) continue
            for (j in intArrayOf(i - 1, i + 1, i - w, i + w)) {
                if (part[j] == 0 || (part[j] != part[i] && abs(depth[j] - depth[i]) > 0.02f) || depth[i] - depth[j] > 0.08f) {
                    edge[i] = true
                    break
                }
            }
        }
        for (i in edge.indices) if (edge[i]) px[i] = line
    }
}
