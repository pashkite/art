package com.pashkite.artium.feature.practice

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** A rendered scene: transparent where nothing is, and which object is seen at each pixel. */
class RenderedScene(val pixels: IntArray, val width: Int, val height: Int, private val objects: ByteArray, private val ids: List<Int>) {
    fun toBitmap(): Bitmap = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)

    /** Id of the figure or prop at ([x], [y]), given as fractions of the picture. */
    fun objectAt(x: Float, y: Float): Int? {
        val px = (x * width).toInt()
        val py = (y * height).toInt()
        if (px !in 0 until width || py !in 0 until height) return null
        return ids.getOrNull(objects[py * width + px].toInt() - 1)
    }
}

/** Software renderer for [PoseScene] (ADR-0029): depth buffer, light, shadow on the floor, outlines, perspective grid. */
object PoseSceneRenderer {
    private const val LINE = 0xFF2E3340.toInt()

    /** The figures wear a plain suit, one colour each, so overlapping people can be told apart. */
    private val SUITS = arrayOf(
        floatArrayOf(196f, 206f, 222f), floatArrayOf(168f, 204f, 196f), floatArrayOf(212f, 186f, 214f), floatArrayOf(222f, 210f, 150f),
    )
    private val SKIN = floatArrayOf(246f, 224f, 206f)
    private val HAIR_TINTS = arrayOf(
        floatArrayOf(134f, 112f, 104f), floatArrayOf(92f, 104f, 138f), floatArrayOf(160f, 98f, 104f), floatArrayOf(98f, 124f, 100f),
    )
    /** How far behind the surface of the hair a brow may lie and still show. */
    private const val FRINGE = 0.045f
    private val PROP_TINT = floatArrayOf(206f, 208f, 214f)

    private class Mesh(val v: FloatArray, val n: FloatArray, val tri: ShortArray, val parts: ByteArray?, val tint: FloatArray, val part: Int = 0, val alt: FloatArray? = null, val altTint: FloatArray = tint, val colors: IntArray? = null)

    private class Face(val obj: Int, val ink: Int, val thick: Float, val points: FloatArray, val rows: Int, val through: Float = 0f)

    /** Eye colours, one per figure like the suits. */
    private val IRIS = arrayOf(
        floatArrayOf(104f, 146f, 196f), floatArrayOf(160f, 112f, 78f), floatArrayOf(112f, 164f, 120f), floatArrayOf(158f, 116f, 178f),
    )

    private class Target(val w: Int, val h: Int) {
        val px = IntArray(w * h)
        /** 1 / distance: linear on screen, larger = nearer, 0 = empty. */
        val near = FloatArray(w * h)
        val obj = ByteArray(w * h)
        val part = ByteArray(w * h)

        /** Which fill touched a pixel last, so that a see-through fill counts once where its triangles meet. */
        val stamp by lazy { IntArray(w * h) }
        var fills = 0
    }

    fun render(scene: PoseScene, w: Int, h: Int): RenderedScene {
        val t = Target(w, h)
        val proj = SceneProjector(scene.camera, w.toFloat(), h.toFloat())
        val az = Math.toRadians(scene.lightAzimuthDeg.toDouble())
        val el = Math.toRadians(scene.lightElevationDeg.toDouble())
        val light = Vec3((cos(el) * sin(az)).toFloat(), sin(el).toFloat(), (cos(el) * cos(az)).toFloat())
        val meshes = ArrayList<Mesh>()
        val ids = ArrayList<Int>()
        val faces = ArrayList<Face>()
        scene.figures.forEachIndexed { i, f ->
            val name = PoseSceneEngine.meshOf(f.base, f.body)
            val body = SkinnedMesh.load(name) ?: return@forEachIndexed
            val dressed = if (f.outfit.cut() == Outfit()) null else Wardrobe.dress(name, body, f.outfit)
            val p = PoseSceneEngine.pose(f)
            meshes += Mesh(p.vertices, p.normals, dressed?.skin ?: body.triangles, body.parts, SUITS[i % SUITS.size], alt = dressed?.bare ?: body.bare, altTint = SKIN)
            ids += f.id
            if (scene.showFace) {
                val ahead = PoseSceneEngine.onHead(f, body, floatArrayOf(0f, 0f, 1f), directions = true)
                val g = shade(ahead[0] * light.x + ahead[1] * light.y + ahead[2] * light.z, scene.style)
                for (s in FaceDrawing.shapes(body, f.face)) {
                    val ink = ink(s.ink, IRIS[i % IRIS.size], g)
                    if (s.rows > 0 && scene.style == SceneStyle.LINE) continue
                    faces += Face(meshes.size, ink, if (s.ink == FaceDrawing.Ink.LINE || s.ink == FaceDrawing.Ink.BROW) 80f else 170f, PoseSceneEngine.onHead(f, body, s.points), s.rows,
                        // Brows show through the fringe, as in comics: without them many expressions cannot be told apart.
                        through = if (s.ink == FaceDrawing.Ink.BROW && f.hair != HairStyle.NONE) FRINGE * f.body.head * f.scale else 0f)
                }
            }
            if (scene.showFaceGuide) {
                for (l in body.lines) faces += Face(meshes.size, 0x90B4553A.toInt(), 170f, PoseSceneEngine.onHead(f, body, l.points), 0)
            }
            f.hair.mesh?.let(SkinnedMesh::load)?.let { hair ->
                // Hair was modelled on the female head; both heads have the same joint and skull.
                val hung = PoseSceneEngine.hair(f, hair)
                meshes += Mesh(
                    hung.vertices, hung.normals,
                    hair.triangles, null, HAIR_TINTS[i % HAIR_TINTS.size], part = 7,
                )
                ids += f.id
            }
            for (g in dressed?.garments.orEmpty()) {
                val worn = PoseSceneEngine.wear(f, g.mesh)
                meshes += Mesh(worn.vertices, worn.normals, g.mesh.triangles, g.mesh.parts, dye(f.outfit, g.dye), alt = g.trim, altTint = dye(f.outfit, g.trimDye))
                ids += f.id
            }
        }
        for (p in scene.props) {
            meshes += propMesh(p)
            ids += p.id
        }
        val fromAbove = scene.camera.pitchDeg > -89f && eyeHeight(scene.camera, proj) > 0.02f
        if (scene.showGrid) grid(t, proj)
        if (scene.showShadow && fromAbove && scene.style != SceneStyle.LINE && light.y > 0.05f) {
            val shadow = BooleanArray(w * h)
            for (m in meshes) shadow(t, proj, m, light, shadow)
            for (i in shadow.indices) if (shadow[i]) t.px[i] = over(0x55303848, t.px[i])
        }
        meshes.forEachIndexed { i, m -> solid(t, proj, m, light, i + 1, scene.style) }
        outline(t, max(1, min(w, h) / 700))
        for (f in faces) if (f.rows > 0) fill(t, proj, f) else face(t, proj, f)
        return RenderedScene(t.px, w, h, t.obj, ids)
    }

    /** For the artwork: drawn larger and averaged down where memory allows, so lines are smooth. */
    fun renderSmooth(scene: PoseScene, w: Int, h: Int, maxSide: Int = 2400): Bitmap {
        val k = if (max(w, h) * 2 <= maxSide) 2 else 1
        val fit = min(1f, maxSide.toFloat() / max(w, h))
        val rw = max(1, (w * k * (if (k == 1) fit else 1f)).toInt())
        val rh = max(1, (h * k * (if (k == 1) fit else 1f)).toInt())
        val big = render(scene, rw, rh)
        if (k == 1) return big.toBitmap()
        val out = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            var a = 0; var r = 0; var g = 0; var b = 0
            for (dy in 0..1) for (dx in 0..1) {
                val c = big.pixels[(y * 2 + dy) * rw + x * 2 + dx]
                val ca = c ushr 24
                a += ca; r += (c shr 16 and 255) * ca; g += (c shr 8 and 255) * ca; b += (c and 255) * ca
            }
            if (a > 0) out[y * w + x] = ((a / 4) shl 24) or ((r / a) shl 16) or ((g / a) shl 8) or (b / a)
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun eyeHeight(c: SceneCamera, p: SceneProjector) = c.targetY + p.distance * sin(Math.toRadians(c.pitchDeg.toDouble())).toFloat()

    private fun over(top: Int, under: Int): Int {
        val a = top ushr 24
        val ua = under ushr 24
        if (a == 255 || ua == 0) return top
        val oa = a + ua * (255 - a) / 255
        fun ch(s: Int): Int = (((top shr s) and 255) * a + ((under shr s) and 255) * ua * (255 - a) / 255) / oa
        return (oa shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    private fun shade(l: Float, style: SceneStyle): Float =
        if (style == SceneStyle.CEL) (if (l > 0.12f) 1.04f else 0.7f) else 0.54f + 0.52f * max(0f, l)

    private fun dye(o: Outfit, dye: Wardrobe.Dye): FloatArray {
        val c = when (dye) {
            Wardrobe.Dye.TOP -> o.topColor
            Wardrobe.Dye.BOTTOM -> o.bottomColor
            Wardrobe.Dye.OUTER -> o.outerColor
            Wardrobe.Dye.SOCKS -> o.sockColor
            Wardrobe.Dye.SHOES -> o.shoeColor
            Wardrobe.Dye.RIBBON -> if (o.topColor == ClothColor.RED) ClothColor.WHITE else ClothColor.RED
            Wardrobe.Dye.SOLE -> if (o.shoes == ShoeWear.SNEAKERS) ClothColor.WHITE else ClothColor.BLACK
        }.rgb
        return floatArrayOf((c shr 16 and 255).toFloat(), (c shr 8 and 255).toFloat(), (c and 255).toFloat())
    }

    private fun ink(ink: FaceDrawing.Ink, iris: FloatArray, g: Float): Int {
        fun lit(r: Float, gr: Float, b: Float, alpha: Int = 255): Int =
            (alpha shl 24) or (min(255, (r * g).toInt()) shl 16) or (min(255, (gr * g).toInt()) shl 8) or min(255, (b * g).toInt())
        return when (ink) {
            FaceDrawing.Ink.LINE, FaceDrawing.Ink.BROW, FaceDrawing.Ink.FINE -> LINE
            FaceDrawing.Ink.WHITE -> lit(252f, 252f, 255f)
            FaceDrawing.Ink.IRIS -> lit(iris[0], iris[1], iris[2])
            FaceDrawing.Ink.PUPIL -> lit(44f, 46f, 62f)
            FaceDrawing.Ink.SHINE -> 0xFFFFFFFF.toInt()
            FaceDrawing.Ink.MOUTH -> lit(176f, 82f, 84f)
            FaceDrawing.Ink.BLUSH -> lit(240f, 120f, 120f, alpha = 120)
        }
    }

    private fun solid(t: Target, proj: SceneProjector, m: Mesh, light: Vec3, obj: Int, style: SceneStyle) {
        val count = m.v.size / 3
        val s = FloatArray(count * 3)
        val lit = FloatArray(count)
        for (i in 0 until count) {
            proj.project(m.v[i * 3], m.v[i * 3 + 1], m.v[i * 3 + 2], s, i * 3)
            lit[i] = m.n[i * 3] * light.x + m.n[i * 3 + 1] * light.y + m.n[i * 3 + 2] * light.z
        }
        for (k in 0 until m.tri.size / 3) {
            val a = m.tri[k * 3].toInt() and 0xFFFF
            val b = m.tri[k * 3 + 1].toInt() and 0xFFFF
            val c = m.tri[k * 3 + 2].toInt() and 0xFFFF
            val part = m.parts?.get(a) ?: m.part.toByte()
            triangle(t.w, t.h, s, a, b, c) { i, w0, w1, w2, near ->
                if (near > t.near[i]) {
                    t.near[i] = near
                    t.obj[i] = obj.toByte()
                    t.part[i] = part
                    if (style == SceneStyle.LINE) {
                        t.px[i] = 0
                    } else {
                        val l = lit[a] * w0 + lit[b] * w1 + lit[c] * w2
                        val tint = if (m.alt != null && m.alt[a] * w0 + m.alt[b] * w1 + m.alt[c] * w2 > 0f) m.altTint else m.tint
                        val g = shade(l, style)
                        if (m.colors != null) {
                            val ca = m.colors[a]; val cb = m.colors[b]; val cc = m.colors[c]
                            fun ch(s: Int) = min(255, (((ca shr s and 255) * w0 + (cb shr s and 255) * w1 + (cc shr s and 255) * w2) * g).toInt())
                            t.px[i] = (255 shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
                        } else t.px[i] = (255 shl 24) or
                            (min(255, (tint[0] * g).toInt()) shl 16) or
                            (min(255, (tint[1] * g).toInt()) shl 8) or
                            min(255, (tint[2] * g).toInt())
                    }
                }
            }
        }
    }

    private fun shadow(t: Target, proj: SceneProjector, m: Mesh, light: Vec3, mask: BooleanArray) {
        val count = m.v.size / 3
        val s = FloatArray(count * 3)
        for (i in 0 until count) {
            val y = m.v[i * 3 + 1] / light.y
            proj.project(m.v[i * 3] - light.x * y, 0f, m.v[i * 3 + 2] - light.z * y, s, i * 3)
        }
        for (k in 0 until m.tri.size / 3) {
            triangle(t.w, t.h, s, m.tri[k * 3].toInt() and 0xFFFF, m.tri[k * 3 + 1].toInt() and 0xFFFF, m.tri[k * 3 + 2].toInt() and 0xFFFF) { i, _, _, _, _ ->
                mask[i] = true
            }
        }
    }

    /** Pixel centres inside the triangle, with weights and 1/distance. Triangles that reach behind the camera are left out. */
    private inline fun triangle(w: Int, h: Int, s: FloatArray, a: Int, b: Int, c: Int, plot: (Int, Float, Float, Float, Float) -> Unit) {
        val ad = s[a * 3 + 2]; val bd = s[b * 3 + 2]; val cd = s[c * 3 + 2]
        if (ad < SceneProjector.NEAR || bd < SceneProjector.NEAR || cd < SceneProjector.NEAR) return
        val ax = s[a * 3]; val ay = s[a * 3 + 1]; val bx = s[b * 3]; val by = s[b * 3 + 1]; val cx = s[c * 3]; val cy = s[c * 3 + 1]
        val area = (bx - ax) * (cy - ay) - (by - ay) * (cx - ax)
        if (abs(area) < 1e-7f) return
        val x0 = max(0f, min(ax, min(bx, cx))).toInt(); val x1 = min(w - 1f, max(ax, max(bx, cx))).toInt()
        val y0 = max(0f, min(ay, min(by, cy))).toInt(); val y1 = min(h - 1f, max(ay, max(by, cy))).toInt()
        if (x0 > x1 || y0 > y1) return
        val inv = 1f / area
        val ia = 1f / ad; val ib = 1f / bd; val ic = 1f / cd
        val s0 = (by - cy) * inv
        val s1 = (cy - ay) * inv
        for (y in y0..y1) {
            val fy = y + 0.5f
            val fx = x0 + 0.5f
            var w0 = ((bx - fx) * (cy - fy) - (by - fy) * (cx - fx)) * inv
            var w1 = ((cx - fx) * (ay - fy) - (cy - fy) * (ax - fx)) * inv
            var i = y * w + x0
            for (x in x0..x1) {
                val w2 = 1f - w0 - w1
                if (w0 >= 0f && w1 >= 0f && w2 >= 0f) plot(i, w0, w1, w2, w0 * ia + w1 * ib + w2 * ic)
                w0 += s0
                w1 += s1
                i++
            }
        }
    }

    /** Contours: where an object ends, where another begins, and where one body part passes in front of another. */
    private fun outline(t: Target, thickness: Int) {
        val w = t.w
        val h = t.h
        val edge = BooleanArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            if (t.obj[i].toInt() == 0) continue
            val d = 1f / t.near[i]
            for (k in 0 until 4) {
                val nx = x + (if (k == 0) 1 else if (k == 1) -1 else 0)
                val ny = y + (if (k == 2) 1 else if (k == 3) -1 else 0)
                if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
                val j = ny * w + nx
                val line = when {
                    t.obj[j].toInt() == 0 -> true
                    t.obj[j] != t.obj[i] -> t.near[j] < t.near[i]
                    else -> {
                        val gap = 1f / t.near[j] - d
                        gap > 0.07f || (t.part[j] != t.part[i] && (gap > 0.03f || t.part[i] in FLAT && t.part[i] < t.part[j]))
                    }
                }
                if (line) {
                    edge[i] = true
                    break
                }
            }
        }
        for (y in 0 until h) for (x in 0 until w) {
            if (!edge[y * w + x]) continue
            for (dy in 0 until thickness) for (dx in 0 until thickness) {
                val px = x + dx - thickness / 2
                val py = y + dy - thickness / 2
                if (px in 0 until w && py in 0 until h) t.px[py * w + px] = LINE
            }
        }
    }

    /** Fills a patch of the face where the skin just behind it is what is seen. */
    private fun fill(t: Target, proj: SceneProjector, f: Face) {
        val s = FloatArray(f.points.size)
        for (i in 0 until f.points.size / 3) proj.project(f.points[i * 3], f.points[i * 3 + 1], f.points[i * 3 + 2], s, i * 3)
        val id = ++t.fills
        val row = FaceDrawing.COLS + 1
        for (r in 0 until f.rows) for (c in 0 until row - 1) {
            val a = r * row + c
            for (k in 0..1) triangle(t.w, t.h, s, a, if (k == 0) a + 1 else a + row + 1, if (k == 0) a + row + 1 else a + row) { i, _, _, _, near ->
                if (t.stamp[i] != id && t.obj[i].toInt() == f.obj && 1f / near <= 1f / t.near[i] + 0.004f) {
                    t.stamp[i] = id
                    t.px[i] = over(f.ink, t.px[i])
                }
            }
        }
    }

    /** Draws a line of the face where the skin just behind it is what is seen. */
    private fun face(t: Target, proj: SceneProjector, f: Face) {
        // As thick as a pen line would be on a head this large.
        val size = proj.project(Vec3(f.points[0], f.points[1], f.points[2])).let { if (it.z < SceneProjector.NEAR) return else 0.264f * proj.pixelsPerUnit / it.z }
        val thick = max(1, (size / f.thick).toInt())
        val a = FloatArray(3)
        val b = FloatArray(3)
        for (i in 0 until f.points.size / 3 - 1) {
            proj.project(f.points[i * 3], f.points[i * 3 + 1], f.points[i * 3 + 2], a, 0)
            proj.project(f.points[i * 3 + 3], f.points[i * 3 + 4], f.points[i * 3 + 5], b, 0)
            if (a[2] < SceneProjector.NEAR || b[2] < SceneProjector.NEAR) continue
            val n = max(1, max(abs(b[0] - a[0]), abs(b[1] - a[1])).toInt())
            if (n > t.w + t.h) continue
            for (s in 0..n) {
                val k = s.toFloat() / n
                val x = (a[0] + (b[0] - a[0]) * k).toInt()
                val y = (a[1] + (b[1] - a[1]) * k).toInt()
                val d = a[2] + (b[2] - a[2]) * k
                for (dy in 0 until thick) for (dx in 0 until thick) {
                    val px = x + dx
                    val py = y + dy
                    if (px !in 0 until t.w || py !in 0 until t.h) continue
                    val q = py * t.w + px
                    val seen = t.obj[q].toInt()
                    val gap = d - 1f / t.near[q]
                    if (seen == f.obj && gap <= 0.004f) t.px[q] = over(f.ink, t.px[q])
                    // The hair is the next object after its body.
                    else if (seen == f.obj + 1 && gap <= f.through) t.px[q] = f.ink
                }
            }
        }
    }

    /** Part numbers of box faces (see [propMesh]): their shared edges are always drawn. */
    private val FLAT = 40..60

    private fun grid(t: Target, proj: SceneProjector) {
        val reach = 6
        for (i in -reach..reach) {
            val strong = i == 0
            val color = if (strong) 0x884A6FC0.toInt() else 0x446A7690
            segment(t, proj, Vec3(i.toFloat(), 0f, -reach.toFloat()), Vec3(i.toFloat(), 0f, reach.toFloat()), color)
            segment(t, proj, Vec3(-reach.toFloat(), 0f, i.toFloat()), Vec3(reach.toFloat(), 0f, i.toFloat()), color)
        }
        proj.horizon()?.let { line(t, it[0], it[1], it[2], it[3], 0xAAE0603C.toInt()) }
    }

    private fun segment(t: Target, proj: SceneProjector, a: Vec3, b: Vec3, color: Int) {
        var p = a
        var q = b
        val near = SceneProjector.NEAR * 1.5f
        val pd = proj.project(p).z
        val qd = proj.project(q).z
        if (pd < near && qd < near) return
        // Cut at the camera plane; distance is linear along the segment.
        if (pd < near) p = p + (q - p) * ((near - pd) / (qd - pd))
        else if (qd < near) q = q + (p - q) * ((near - qd) / (pd - qd))
        val s = proj.project(p)
        val e = proj.project(q)
        line(t, s.x, s.y, e.x, e.y, color)
    }

    private fun line(t: Target, x0: Float, y0: Float, x1: Float, y1: Float, color: Int) {
        // Clip first: a line running past the camera can be millions of pixels long.
        var a = 0f
        var b = 1f
        val dx = x1 - x0
        val dy = y1 - y0
        for ((p, q) in listOf(-dx to x0, dx to t.w - 1 - x0, -dy to y0, dy to t.h - 1 - y0)) {
            if (p == 0f) { if (q < 0f) return else continue }
            val r = q / p
            if (p < 0f) a = max(a, r) else b = min(b, r)
        }
        if (a > b) return
        val n = max(1, (max(abs(dx), abs(dy)) * (b - a)).toInt())
        val thick = max(1, min(t.w, t.h) / 900)
        for (i in 0..n) {
            val k = a + (b - a) * i / n
            val x = (x0 + dx * k).toInt()
            val y = (y0 + dy * k).toInt()
            for (o in 0 until thick) {
                val px = if (abs(dx) > abs(dy)) x else x + o
                val py = if (abs(dx) > abs(dy)) y + o else y
                if (px in 0 until t.w && py in 0 until t.h) t.px[py * t.w + px] = color
            }
        }
    }

    /** An imported model at its size, turned, and standing on the floor again. */
    private fun modelMesh(p: SceneProp, model: SceneModel): Mesh {
        val turn = Mat3.rotY(p.yawDeg) * Mat3.rotX(p.pitchDeg) * Mat3.rotZ(p.rollDeg)
        val size = floatArrayOf(p.width, p.height, p.depth)
        val v = FloatArray(model.positions.size); val n = FloatArray(v.size)
        var low = Float.MAX_VALUE
        for (i in 0 until model.vertexCount) {
            val q = turn * Vec3(model.positions[i * 3] * size[0], (model.positions[i * 3 + 1] - 0.5f) * size[1], model.positions[i * 3 + 2] * size[2])
            val m = (turn * Vec3(model.normals[i * 3] / size[0], model.normals[i * 3 + 1] / size[1], model.normals[i * 3 + 2] / size[2])).norm()
            v[i * 3] = q.x + p.x; v[i * 3 + 1] = q.y; v[i * 3 + 2] = q.z + p.z
            n[i * 3] = m.x; n[i * 3 + 1] = m.y; n[i * 3 + 2] = m.z
            low = min(low, q.y)
        }
        for (i in 0 until model.vertexCount) v[i * 3 + 1] += p.y - low
        return Mesh(v, n, model.triangles, model.parts, PROP_TINT, colors = model.colors)
    }

    private fun propMesh(p: SceneProp): Mesh {
        SceneModels[p.model]?.let { return modelMesh(p, it) }
        val v = ArrayList<Float>()
        val n = ArrayList<Float>()
        val tri = ArrayList<Short>()
        val part = ArrayList<Byte>()
        fun vertex(x: Float, y: Float, z: Float, a: Float, b: Float, c: Float, k: Int): Int {
            v += x; v += y; v += z; n += a; n += b; n += c; part += k.toByte()
            return part.size - 1
        }
        fun quad(a: Int, b: Int, c: Int, d: Int) { for (i in intArrayOf(a, b, c, a, c, d)) tri += i.toShort() }
        val rx = p.width / 2; val rz = p.depth / 2
        when (p.kind) {
            // A model that is missing is shown as the box it filled.
            PropKind.BOX, PropKind.MODEL -> {
                val faces = listOf(
                    listOf(Vec3(1f, 0f, 0f), Vec3(0f, 1f, 0f), Vec3(0f, 0f, 1f)), listOf(Vec3(-1f, 0f, 0f), Vec3(0f, 1f, 0f), Vec3(0f, 0f, -1f)),
                    listOf(Vec3(0f, 1f, 0f), Vec3(1f, 0f, 0f), Vec3(0f, 0f, 1f)), listOf(Vec3(0f, -1f, 0f), Vec3(1f, 0f, 0f), Vec3(0f, 0f, -1f)),
                    listOf(Vec3(0f, 0f, 1f), Vec3(1f, 0f, 0f), Vec3(0f, 1f, 0f)), listOf(Vec3(0f, 0f, -1f), Vec3(-1f, 0f, 0f), Vec3(0f, 1f, 0f)),
                )
                faces.forEachIndexed { k, (o, a, b) ->
                    val c = listOf(-1f to -1f, 1f to -1f, 1f to 1f, -1f to 1f).map { (i, j) ->
                        val q = o + a * i + b * j
                        vertex(q.x * rx, (q.y + 1f) * p.height / 2, q.z * rz, o.x, o.y, o.z, 40 + k)
                    }
                    quad(c[0], c[1], c[2], c[3])
                }
            }
            PropKind.CYLINDER -> {
                val seg = 36
                for (i in 0..seg) {
                    val a = 2 * Math.PI * i / seg
                    val x = cos(a).toFloat(); val z = sin(a).toFloat()
                    vertex(x * rx, 0f, z * rz, x, 0f, z, 40); vertex(x * rx, p.height, z * rz, x, 0f, z, 40)
                    vertex(x * rx, 0f, z * rz, 0f, -1f, 0f, 41); vertex(x * rx, p.height, z * rz, 0f, 1f, 0f, 42)
                }
                val low = vertex(0f, 0f, 0f, 0f, -1f, 0f, 41)
                val high = vertex(0f, p.height, 0f, 0f, 1f, 0f, 42)
                for (i in 0 until seg) {
                    val a = i * 4; val b = a + 4
                    quad(a, b, b + 1, a + 1)
                    for (q in intArrayOf(a + 2, b + 2, low, a + 3, b + 3, high)) tri += q.toShort()
                }
            }
            PropKind.BALL -> {
                val seg = 32; val rings = 20
                for (r in 0..rings) for (i in 0..seg) {
                    val a = Math.PI * r / rings; val b = 2 * Math.PI * i / seg
                    val x = (sin(a) * cos(b)).toFloat(); val y = cos(a).toFloat(); val z = (sin(a) * sin(b)).toFloat()
                    vertex(x * rx, (y + 1f) * p.height / 2, z * rz, x, y, z, 40)
                }
                for (r in 0 until rings) for (i in 0 until seg) {
                    val a = r * (seg + 1) + i
                    quad(a, a + 1, a + seg + 2, a + seg + 1)
                }
            }
        }
        val turn = Mat3.rotY(p.yawDeg).m
        val vs = FloatArray(v.size); val ns = FloatArray(v.size)
        for (i in 0 until v.size / 3) {
            val x = v[i * 3]; val z = v[i * 3 + 2]
            vs[i * 3] = turn[0] * x + turn[2] * z + p.x
            vs[i * 3 + 1] = v[i * 3 + 1] + p.y
            vs[i * 3 + 2] = turn[6] * x + turn[8] * z + p.z
            val a = n[i * 3]; val c = n[i * 3 + 2]
            ns[i * 3] = turn[0] * a + turn[2] * c; ns[i * 3 + 1] = n[i * 3 + 1]; ns[i * 3 + 2] = turn[6] * a + turn[8] * c
        }
        return Mesh(vs, ns, tri.toShortArray(), part.toByteArray(), PROP_TINT)
    }
}
