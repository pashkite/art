package com.pashkite.artium.feature.practice

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Software 3D renderer for the mannequin (ADR-0005): solid shaded body parts with a depth buffer,
 * directional light, a floor grid with the body's projected shadow, and optional axes on the
 * selected joint. Pure Kotlin + Bitmap, so it runs the same on every device and in unit tests.
 */
object MannequinRenderer {

    /** Where a world point lands on screen, and its distance from the camera (smaller = nearer). */
    class Projector(private val camera: MannequinCamera, private val widthPx: Int, private val heightPx: Int) {
        private val yaw = Math.toRadians(camera.yawDeg.toDouble())
        private val pitch = Math.toRadians(camera.pitchDeg.toDouble())
        private val cy = cos(yaw).toFloat()
        private val sy = sin(yaw).toFloat()
        private val cp = cos(pitch).toFloat()
        private val sp = sin(pitch).toFloat()
        private val base = min(widthPx, heightPx).toFloat()

        /** Camera-space coordinates: x right, y up, z toward the viewer. */
        fun toCamera(p: Vec3): Vec3 {
            val x1 = p.x * cy - p.z * sy
            val z1 = p.x * sy + p.z * cy
            val y2 = p.y * cp - z1 * sp
            val z2 = p.y * sp + z1 * cp
            return Vec3(x1, y2, z2)
        }

        /** Screen x, screen y, depth. */
        fun project(p: Vec3, out: FloatArray, offset: Int = 0) {
            val c = toCamera(p)
            val scale: Float
            val depth: Float
            if (camera.orthographic) {
                scale = base * 0.42f / max(0.5f, camera.distance * 0.45f)
                depth = -c.z
            } else {
                depth = max(0.25f, camera.distance - c.z)
                scale = base * 0.95f / depth
            }
            out[offset] = widthPx * 0.5f + (c.x + camera.panX) * scale
            out[offset + 1] = heightPx * 0.52f - (c.y + camera.panY) * scale
            out[offset + 2] = depth
        }

        /** Direction from the scene toward the camera, in world space (for shading the floor). */
        fun viewDirection(): Vec3 = Vec3(sy * cp, sp, cy * cp).normalized()
    }

    private class Tri(
        val a: Vec3, val b: Vec3, val c: Vec3,
        val na: Vec3, val nb: Vec3, val nc: Vec3,
        val color: Int,
    )

    private const val SKIN = 0xFFD8D0C4.toInt()
    private const val JOINT = 0xFFC2B8AA.toInt()
    private const val SELECTED = 0xFF6366F1.toInt()
    private const val BACKGROUND = 0xFFF4F6FA.toInt()
    private const val FLOOR = 0xFFE6E9EF.toInt()
    private const val GRID = 0xFFC9CED8.toInt()

    fun lightDirection(camera: MannequinCamera): Vec3 {
        val az = Math.toRadians(camera.lightAzimuthDeg.toDouble())
        val el = Math.toRadians(camera.lightElevationDeg.coerceIn(5f, 89f).toDouble())
        return Vec3((cos(el) * sin(az)).toFloat(), sin(el).toFloat(), (cos(el) * cos(az)).toFloat()).normalized()
    }

    /**
     * World transforms with the figure lowered or raised so its lowest point rests on the floor
     * (a seated or kneeling pose sits on the floor instead of floating).
     */
    fun groundedTransforms(skeleton: List<ArticulatedJoint>): Pair<Map<String, JointTransform>, Float> {
        val raw = Mannequin3DEngine.solveWorldTransforms(skeleton)
        val byId = skeleton.associateBy { it.id }
        var lowest = Float.MAX_VALUE
        for ((id, t) in raw) {
            val r = partRadius(id, byId[id]?.radius ?: 0.05f)
            lowest = min(lowest, t.position.y - r)
        }
        val shift = FLOOR_Y - lowest
        val shifted = raw.mapValues { (_, t) -> JointTransform(t.position + Vec3(0f, shift, 0f), t.rotation) }
        return shifted to shift
    }

    const val FLOOR_Y = -0.98f

    private fun partRadius(id: String, fallback: Float): Float = when {
        id.startsWith("ankle") -> 0.045f
        id.startsWith("foot") -> 0.035f
        id.startsWith("knee") -> 0.06f
        else -> fallback * 0.6f
    }

    fun render(
        skeleton: List<ArticulatedJoint>,
        camera: MannequinCamera,
        widthPx: Int = 512,
        heightPx: Int = 512,
        selectedJointId: String? = null,
        supersample: Int = 2,
    ): Bitmap {
        val ss = supersample.coerceIn(1, 3)
        val w = widthPx * ss
        val h = heightPx * ss
        val (transforms, _) = groundedTransforms(skeleton)
        val tris = buildMesh(skeleton, transforms, selectedJointId)
        val projector = Projector(camera, w, h)
        val light = lightDirection(camera)

        val color = IntArray(w * h) { BACKGROUND }
        val depth = FloatArray(w * h) { Float.MAX_VALUE }
        val isFloor = BooleanArray(w * h)

        drawFloor(projector, color, depth, isFloor, w, h, camera)
        if (camera.showFloorShadow && light.y > 0.05f) {
            drawShadow(tris, projector, color, isFloor, w, h, light)
        }
        val scratch = FloatArray(9)
        for (t in tris) drawTriangle(t, projector, light, color, depth, w, h, scratch)

        val big = Bitmap.createBitmap(color, w, h, Bitmap.Config.ARGB_8888)
        val scaled = if (ss == 1) big else Bitmap.createScaledBitmap(big, widthPx, heightPx, true)
        val out = if (scaled.isMutable) scaled else scaled.copy(Bitmap.Config.ARGB_8888, true)
        if (scaled !== out && scaled !== big) scaled.recycle()
        if (big !== out) big.recycle()

        if (camera.showJointAxes && selectedJointId != null) {
            transforms[selectedJointId]?.let { drawAxes(out, Projector(camera, widthPx, heightPx), it) }
        }
        return out
    }

    /** Id of the joint nearest to a tap at ([x],[y]) in a [widthPx] x [heightPx] view, if close enough. */
    fun pickJoint(
        skeleton: List<ArticulatedJoint>,
        camera: MannequinCamera,
        widthPx: Int,
        heightPx: Int,
        x: Float,
        y: Float,
        maxDistancePx: Float = min(widthPx, heightPx) * 0.06f,
    ): String? {
        val (transforms, _) = groundedTransforms(skeleton)
        val projector = Projector(camera, widthPx, heightPx)
        val p = FloatArray(3)
        var best: String? = null
        var bestScore = Float.MAX_VALUE
        for ((id, t) in transforms) {
            projector.project(t.position, p)
            val d = kotlin.math.hypot(p[0] - x, p[1] - y)
            if (d > maxDistancePx) continue
            // Prefer the nearer joint when two overlap on screen.
            val score = d + p[2] * 4f
            if (score < bestScore) {
                bestScore = score
                best = id
            }
        }
        return best
    }

    // ---------------------------------------------------------------- mesh

    private fun buildMesh(
        skeleton: List<ArticulatedJoint>,
        t: Map<String, JointTransform>,
        selected: String?,
    ): List<Tri> {
        val tris = ArrayList<Tri>(9000)
        fun col(vararg ids: String) = if (selected != null && selected in ids) SELECTED else SKIN
        fun jointCol(id: String) = if (id == selected) SELECTED else JOINT
        fun pos(id: String) = t.getValue(id).position
        fun rot(id: String) = t.getValue(id).rotation
        val head = skeleton.first { it.id == "head" }
        val headScale = head.radius / 0.12f

        // Torso: pelvis block, abdomen, rib cage; each follows its own joint's rotation.
        ellipsoid(tris, pos("pelvis") + rot("pelvis") * Vec3(0f, 0.02f, 0f), rot("pelvis"), Vec3(0.16f, 0.11f, 0.105f), col("pelvis"), 12, 16)
        ellipsoid(tris, (pos("spine") + pos("pelvis")) * 0.5f + rot("pelvis") * Vec3(0f, 0.04f, 0f), rot("spine"), Vec3(0.13f, 0.13f, 0.095f), col("spine"), 10, 14)
        val chestCenter = (pos("chest") + pos("neck")) * 0.5f
        ellipsoid(tris, chestCenter + rot("chest") * Vec3(0f, -0.02f, 0.01f), rot("chest"), Vec3(0.17f, 0.15f, 0.11f), col("chest"), 12, 16)
        // Neck and head (with a nose so the facing direction reads at a glance).
        capsule(tris, pos("neck") + rot("chest") * Vec3(0f, -0.04f, 0f), pos("head"), 0.045f, 0.042f, col("neck"), 10)
        val headCenter = pos("head") + rot("head") * Vec3(0f, 0.09f * headScale, 0.01f * headScale)
        ellipsoid(tris, headCenter, rot("head"), Vec3(0.088f, 0.112f, 0.1f) * headScale, col("head"), 14, 18)
        ellipsoid(tris, headCenter + rot("head") * Vec3(0f, -0.01f, 0.098f) * headScale, rot("head"), Vec3(0.014f, 0.022f, 0.02f) * headScale, col("head"), 6, 8)

        for (s in listOf("L", "R")) {
            capsule(tris, pos("clavicle_$s"), pos("shoulder_$s"), 0.04f, 0.045f, col("clavicle_$s"), 8)
            sphere(tris, pos("shoulder_$s"), 0.058f, jointCol("shoulder_$s"))
            capsule(tris, pos("shoulder_$s"), pos("elbow_$s"), 0.05f, 0.04f, col("shoulder_$s"), 12)
            sphere(tris, pos("elbow_$s"), 0.042f, jointCol("elbow_$s"))
            capsule(tris, pos("elbow_$s"), pos("wrist_$s"), 0.04f, 0.03f, col("elbow_$s"), 12)
            // Palm: flat box-like ellipsoid in the wrist frame (fingers spread along local X).
            ellipsoid(tris, pos("wrist_$s") + rot("wrist_$s") * Vec3(0f, -0.04f, 0f), rot("wrist_$s"), Vec3(0.05f, 0.045f, 0.018f), col("wrist_$s"), 8, 10)
            for (f in listOf("thumb", "index", "middle", "ring", "pinky")) {
                val p1 = pos("${f}_1_$s")
                val p2 = pos("${f}_2_$s")
                val p3 = pos("${f}_3_$s")
                val tip = p3 + rot("${f}_3_$s") * Vec3(0f, -0.022f, 0f)
                val r = if (f == "thumb") 0.012f else 0.0095f
                capsule(tris, p1, p2, r, r * 0.95f, col("${f}_1_$s"), 6)
                capsule(tris, p2, p3, r * 0.95f, r * 0.9f, col("${f}_2_$s"), 6)
                capsule(tris, p3, tip, r * 0.9f, r * 0.8f, col("${f}_3_$s"), 6)
            }
            sphere(tris, pos("hip_$s"), 0.075f, jointCol("hip_$s"))
            capsule(tris, pos("hip_$s"), pos("knee_$s"), 0.075f, 0.055f, col("hip_$s"), 14)
            sphere(tris, pos("knee_$s"), 0.058f, jointCol("knee_$s"))
            capsule(tris, pos("knee_$s"), pos("ankle_$s"), 0.055f, 0.038f, col("knee_$s"), 14)
            capsule(tris, pos("ankle_$s"), pos("foot_$s"), 0.042f, 0.032f, col("ankle_$s", "foot_$s"), 10)
        }
        return tris
    }

    private fun sphere(out: MutableList<Tri>, c: Vec3, r: Float, color: Int) =
        ellipsoid(out, c, Mat3.IDENTITY, Vec3(r, r, r), color, 8, 10)

    private fun ellipsoid(out: MutableList<Tri>, center: Vec3, rot: Mat3, radii: Vec3, color: Int, lat: Int, lon: Int) {
        fun point(i: Int, j: Int): Pair<Vec3, Vec3> {
            val th = PI * i / lat
            val ph = 2.0 * PI * j / lon
            val ux = (sin(th) * cos(ph)).toFloat()
            val uy = cos(th).toFloat()
            val uz = (sin(th) * sin(ph)).toFloat()
            val local = Vec3(ux * radii.x, uy * radii.y, uz * radii.z)
            val normal = Vec3(ux / radii.x, uy / radii.y, uz / radii.z)
            return (center + rot * local) to (rot * normal).normalized()
        }
        for (i in 0 until lat) for (j in 0 until lon) {
            val (p00, n00) = point(i, j)
            val (p10, n10) = point(i + 1, j)
            val (p01, n01) = point(i, j + 1)
            val (p11, n11) = point(i + 1, j + 1)
            if (i != 0) out += Tri(p00, p10, p01, n00, n10, n01, color)
            if (i != lat - 1) out += Tri(p01, p10, p11, n01, n10, n11, color)
        }
    }

    /** Tapered cylinder between [a] and [b] with rounded ends. */
    private fun capsule(out: MutableList<Tri>, a: Vec3, b: Vec3, ra: Float, rb: Float, color: Int, seg: Int) {
        val axis = b - a
        if (axis.length() < 1e-5f) return
        val dir = axis.normalized()
        val helper = if (abs(dir.y) < 0.9f) Vec3(0f, 1f, 0f) else Vec3(1f, 0f, 0f)
        val u = dir.cross(helper).normalized()
        val v = dir.cross(u).normalized()
        for (k in 0 until seg) {
            val t0 = 2.0 * PI * k / seg
            val t1 = 2.0 * PI * (k + 1) / seg
            val n0 = u * cos(t0).toFloat() + v * sin(t0).toFloat()
            val n1 = u * cos(t1).toFloat() + v * sin(t1).toFloat()
            val a0 = a + n0 * ra
            val a1 = a + n1 * ra
            val b0 = b + n0 * rb
            val b1 = b + n1 * rb
            out += Tri(a0, b0, a1, n0, n0, n1, color)
            out += Tri(a1, b0, b1, n1, n0, n1, color)
        }
        val capRes = max(4, seg / 2)
        ellipsoid(out, a, Mat3.IDENTITY, Vec3(ra, ra, ra), color, capRes, seg)
        ellipsoid(out, b, Mat3.IDENTITY, Vec3(rb, rb, rb), color, capRes, seg)
    }

    // ---------------------------------------------------------------- raster

    private fun shade(base: Int, intensity: Float): Int {
        val k = intensity.coerceIn(0f, 1.15f)
        val r = (Color.red(base) * k).toInt().coerceIn(0, 255)
        val g = (Color.green(base) * k).toInt().coerceIn(0, 255)
        val b = (Color.blue(base) * k).toInt().coerceIn(0, 255)
        return Color.argb(255, r, g, b)
    }

    private fun lambert(n: Vec3, light: Vec3): Float = 0.34f + 0.7f * max(0f, n.dot(light))

    private fun drawTriangle(t: Tri, pr: Projector, light: Vec3, color: IntArray, depth: FloatArray, w: Int, h: Int, p: FloatArray) {
        pr.project(t.a, p, 0)
        pr.project(t.b, p, 3)
        pr.project(t.c, p, 6)
        val ia = lambert(t.na, light)
        val ib = lambert(t.nb, light)
        val ic = lambert(t.nc, light)
        raster(p, w, h) { idx, wa, wb, wc ->
            val z = wa * p[2] + wb * p[5] + wc * p[8]
            if (z < depth[idx]) {
                depth[idx] = z
                color[idx] = shade(t.color, wa * ia + wb * ib + wc * ic)
            }
        }
    }

    /** Calls [plot] for every pixel centre inside the screen triangle in [p] (x,y,depth per vertex). */
    private inline fun raster(p: FloatArray, w: Int, h: Int, plot: (Int, Float, Float, Float) -> Unit) {
        val x0 = p[0]; val y0 = p[1]; val x1 = p[3]; val y1 = p[4]; val x2 = p[6]; val y2 = p[7]
        val area = (x1 - x0) * (y2 - y0) - (x2 - x0) * (y1 - y0)
        if (abs(area) < 1e-6f) return
        val minX = max(0, floor(min(x0, min(x1, x2))).toInt())
        val maxX = min(w - 1, floor(max(x0, max(x1, x2))).toInt())
        val minY = max(0, floor(min(y0, min(y1, y2))).toInt())
        val maxY = min(h - 1, floor(max(y0, max(y1, y2))).toInt())
        if (minX > maxX || minY > maxY) return
        val inv = 1f / area
        for (yy in minY..maxY) {
            val py = yy + 0.5f
            for (xx in minX..maxX) {
                val px = xx + 0.5f
                val wa = ((x1 - px) * (y2 - py) - (x2 - px) * (y1 - py)) * inv
                val wb = ((x2 - px) * (y0 - py) - (x0 - px) * (y2 - py)) * inv
                val wc = 1f - wa - wb
                if (wa < 0f || wb < 0f || wc < 0f) continue
                plot(yy * w + xx, wa, wb, wc)
            }
        }
    }

    private fun drawFloor(pr: Projector, color: IntArray, depth: FloatArray, isFloor: BooleanArray, w: Int, h: Int, camera: MannequinCamera) {
        // Seen from below, the floor would hide the figure; leave it out then.
        if (pr.viewDirection().y <= 0.02f) return
        val n = 12
        val extent = 1.5f
        val step = 2f * extent / n
        val p = FloatArray(9)
        val wx = FloatArray(3)
        val wz = FloatArray(3)
        fun tri(a: Vec3, b: Vec3, c: Vec3) {
            pr.project(a, p, 0); pr.project(b, p, 3); pr.project(c, p, 6)
            wx[0] = a.x; wx[1] = b.x; wx[2] = c.x
            wz[0] = a.z; wz[1] = b.z; wz[2] = c.z
            raster(p, w, h) { idx, wa, wb, wc ->
                val z = wa * p[2] + wb * p[5] + wc * p[8]
                if (z < depth[idx]) {
                    depth[idx] = z
                    isFloor[idx] = true
                    val fx = wa * wx[0] + wb * wx[1] + wc * wx[2]
                    val fz = wa * wz[0] + wb * wz[1] + wc * wz[2]
                    val gx = abs(fx / 0.25f - Math.round(fx / 0.25f))
                    val gz = abs(fz / 0.25f - Math.round(fz / 0.25f))
                    color[idx] = if (gx < 0.03f || gz < 0.03f) GRID else FLOOR
                }
            }
        }
        for (i in 0 until n) for (j in 0 until n) {
            val xa = -extent + i * step
            val za = -extent + j * step
            val a = Vec3(xa, FLOOR_Y, za)
            val b = Vec3(xa + step, FLOOR_Y, za)
            val c = Vec3(xa, FLOOR_Y, za + step)
            val d = Vec3(xa + step, FLOOR_Y, za + step)
            tri(a, b, c)
            tri(b, d, c)
        }
    }

    /** Projects every body triangle onto the floor along the light and darkens the floor under it. */
    private fun drawShadow(tris: List<Tri>, pr: Projector, color: IntArray, isFloor: BooleanArray, w: Int, h: Int, light: Vec3) {
        val mask = BooleanArray(w * h)
        val p = FloatArray(9)
        fun onFloor(v: Vec3): Vec3 {
            val t = (v.y - FLOOR_Y) / light.y
            return Vec3(v.x - light.x * t, FLOOR_Y, v.z - light.z * t)
        }
        for (t in tris) {
            pr.project(onFloor(t.a), p, 0)
            pr.project(onFloor(t.b), p, 3)
            pr.project(onFloor(t.c), p, 6)
            raster(p, w, h) { idx, _, _, _ -> if (isFloor[idx]) mask[idx] = true }
        }
        for (i in mask.indices) if (mask[i]) color[i] = shade(color[i], 0.74f)
    }

    private fun drawAxes(bitmap: Bitmap, pr: Projector, t: JointTransform) {
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeWidth = max(2f, bitmap.width / 220f)
            strokeCap = Paint.Cap.ROUND
        }
        val o = FloatArray(3)
        val e = FloatArray(3)
        pr.project(t.position, o)
        val colors = intArrayOf(0xFFE53935.toInt(), 0xFF43A047.toInt(), 0xFF1E88E5.toInt())
        for (i in 0..2) {
            pr.project(t.position + t.rotation.axis(i) * 0.12f, e)
            paint.color = colors[i]
            canvas.drawLine(o[0], o[1], e[0], e[1], paint)
        }
    }
}
