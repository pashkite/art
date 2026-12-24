package com.pashkite.artium.core.drawing.brush

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import com.pashkite.artium.core.model.BrushTip
import com.pashkite.artium.core.model.GrainTexture
import com.pashkite.artium.core.model.StrokeRecord
import com.pashkite.artium.core.model.TipShape
import com.pashkite.artium.core.model.Vec2
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * One stroke of the mark-by-mark engine (ADR-0034), painted onto [target] as its points arrive.
 *
 * Marks first gather in a layer of their own, piece by piece in tiles, and that layer is laid over what was
 * there before with the stroke's opacity. So a stroke at 50% is 50% everywhere, however often it crosses
 * itself. Brushes that mix colours work on the target directly, mark after mark.
 *
 * [paint] may be called again with more points of the same stroke; the result is the same, pixel for pixel,
 * as painting them all at once.
 */
internal class TipStroke(
    private val target: Bitmap,
    first: StrokeRecord,
    private val preset: BrushPreset,
    private val tip: BrushTip,
    private val alphaLock: Boolean,
    clip: List<Vec2>,
    seed: Long,
    private val damage: StrokeDamage? = null,
    private val under: Under = Under(target),
) {
    /** The picture as it was before the stroke, kept only where the stroke went. Symmetry copies share it. */
    class Under(private val target: Bitmap) {
        private val kept = HashMap<Int, Bitmap>()
        fun keep(index: Int, left: Int, top: Int, w: Int, h: Int) {
            kept.getOrPut(index) { Bitmap.createBitmap(target, left, top, w, h).let { if (it === target) target.copy(Bitmap.Config.ARGB_8888, false) else it } }
        }
        fun at(index: Int): Bitmap = kept.getValue(index)
    }

    private val style = first.style
    private val eraser = style.isEraser
    private val seedBase = seed xor first.strokeId.hashCode().toLong()
    private val curve = DefaultBrushes.pressureCurveFor(style)
    private val opacity = style.opacity
    private val color = style.colorArgb.toInt()
    private val spacing = preset.spacingRatio.coerceIn(0.02f, 3f)
    private val shape = if (tip.shape == TipShape.ROUND) null else TipTextures.tip(tip.shape)
    private val grain = if (tip.grain == GrainTexture.NONE || tip.grainStrength <= 0f) null else TipTextures.grain(tip.grain)
    private val grainStep = 1f / tip.grainScale.coerceIn(0.25f, 8f)
    private val manyColors = tip.hueJitter > 0f || tip.saturationJitter > 0f || tip.valueJitter > 0f
    private val clipPath = if (clip.size < 3) null else Path().apply {
        moveTo(clip[0].x, clip[0].y)
        for (k in 1 until clip.size) lineTo(clip[k].x, clip[k].y)
        close()
    }

    // ---- where along the stroke we are ----
    private var segment = 0
    private var nextAt = 0f
    private var markIndex = 0
    private var travelled = 0f
    private var single = false

    // ---- the stroke's own layer ----
    private val columns = (target.width - 1) / TILE + 1
    private val tiles = arrayOfNulls<Tile>(columns * ((target.height - 1) / TILE + 1))
    private val touched = ArrayList<Tile>()

    private inner class Tile(val index: Int, val left: Int, val top: Int) {
        val w = min(TILE, target.width - left)
        val h = min(TILE, target.height - top)
        init { under.keep(index, left, top, w, h) }
        val cover = ShortArray(w * h)
        val tint = if (manyColors) IntArray(w * h) else null
        val inside: IntArray? = clipPath?.let { p ->
            val m = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            Canvas(m).apply { translate(-left.toFloat(), -top.toFloat()); drawPath(p, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }) }
            IntArray(w * h).also { m.getPixels(it, 0, w, 0, 0, w, h) }
        }
        val dirty = Rect()
    }

    // ---- carried colours of mixing brushes ----
    private var patch = FloatArray(0)
    private var patchSide = 0
    private var carried: FloatArray? = null
    private var pixels = IntArray(0)

    /** Adds the marks for what [stroke] has beyond the points seen so far; [lay] then shows them. */
    private fun follow(stroke: StrokeRecord): Rect? {
        val points = stroke.renderedPoints.ifEmpty { stroke.rawPoints.map { Vec2(it.x, it.y) } }
        if (points.isEmpty()) return null
        val raw = stroke.rawPoints
        val tilted = raw.any { it.tiltSupported }
        fun rawAt(i: Int) = if (raw.isEmpty()) null else raw[StrokeRasterizer.rawIndexFor(i, points.size, raw.size)]
        fun pressure(i: Int) = rawAt(i)?.let { curve.map(it.pressure) } ?: 1f
        fun width(i: Int, p: Float) = stroke.vectorWidths.getOrNull(i) ?: StrokeRasterizer.pressureWidth(preset, style.sizePx, p)
        val changed = Rect()

        if (points.size == 1) {
            if (single) return null
            single = true
            val p = pressure(0)
            mark(points[0].x, points[0].y, width(0, p), p, rawAt(0)?.tilt ?: 0f, rawAt(0)?.orientation ?: 0f, tilted, 0f, changed)
        } else {
            while (segment < points.size - 1) {
                val i = segment++
                val a = points[i]; val b = points[i + 1]
                val dist = hypot(b.x - a.x, b.y - a.y)
                val pA = pressure(i); val pB = pressure(i + 1)
                val wA = width(i, pA); val wB = width(i + 1, pB)
                val from = points[max(0, i - 2)]
                val heading = if (hypot(b.x - from.x, b.y - from.y) > 0.01f) atan2(b.y - from.y, b.x - from.x) else 0f
                val rA = rawAt(i); val rB = rawAt(i + 1)
                val step = max(if (tip.mixes) 1.5f else 0.75f, max(wA, wB) * spacing)
                var d = nextAt
                while (d <= dist) {
                    val t = if (dist > 0f) d / dist else 0f
                    val p = pA + (pB - pA) * t
                    var w = wA + (wB - wA) * t
                    if (tip.taperIn > 0f) w *= ((travelled + d) / (tip.taperIn * style.sizePx)).coerceIn(0.08f, 1f)
                    mark(
                        a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t, w, p,
                        (rA?.tilt ?: 0f) + ((rB?.tilt ?: 0f) - (rA?.tilt ?: 0f)) * t,
                        (rA?.orientation ?: 0f) + ((rB?.orientation ?: 0f) - (rA?.orientation ?: 0f)) * t,
                        tilted, heading, changed,
                    )
                    d += step
                }
                nextAt = d - dist
                travelled += dist
            }
        }
        return if (changed.isEmpty) null else changed
    }

    // ---- one mark ----

    private fun mark(x: Float, y: Float, width: Float, pressure: Float, tilt: Float, orientation: Float, tilted: Boolean, heading: Float, changed: Rect) {
        val n = markIndex++
        val count = tip.count.coerceIn(1, 16)
        for (c in 0 until count) {
            // The same mark gets the same chances however the stroke is split up.
            var rng = stampSeed(seedBase, n * 16 + c)
            fun chance(): Float { rng = rng * 6364136223846793005L + 1442695040888963407L; return ((rng ushr 40).toInt() and 0xFFFFFF) / 16777215f }
            fun around() = chance() * 2 - 1
            val fp = BrushTiltDynamics.computeFootprint(max(0.5f, width * 0.5f), tilt, orientation, tilted, preset)
            val scale = if (tip.sizeJitter > 0f) 1f - tip.sizeJitter * chance() else 1f
            val rx = max(0.5f, fp.majorRadiusPx * scale)
            val ry = max(0.5f, fp.minorRadiusPx * scale * tip.roundness.coerceIn(0.05f, 1f))
            var px = x; var py = y
            if (tip.scatter > 0f) {
                val off = around() * tip.scatter * width; val along = around() * tip.scatter * width * 0.5f
                px += -sin(heading) * off + cos(heading) * along
                py += cos(heading) * off + sin(heading) * along
            }
            var angle = Math.toRadians((tip.angleDeg + fp.rotationDegrees).toDouble()).toFloat()
            if (tip.followStroke) angle += heading
            if (tip.angleJitter > 0f) angle += around() * tip.angleJitter * Math.PI.toFloat()
            val press = StrokeRasterizer.pressureAlpha(preset, 1f, pressure) * fp.opacityMultiplier
            val strength = (press * (if (tip.opacityJitter > 0f) 1f - tip.opacityJitter * chance() else 1f)).coerceIn(0f, 1f)
            val paint = if (manyColors) vary(around(), around(), around()) else color
            val reach = if (shape != null) hypot(rx, ry) else max(rx, ry)
            damage?.include(target, false, px, py, reach + 3f)
            val box = Rect(floor(px - reach - 1).toInt(), floor(py - reach - 1).toInt(), ceil(px + reach + 1).toInt() + 1, ceil(py + reach + 1).toInt() + 1)
            if (!box.intersect(0, 0, target.width, target.height)) continue
            changed.union(box)
            if (tip.mixes) drag(box, px, py, rx, ry, angle, strength, paint) else gather(box, px, py, rx, ry, angle, strength, paint)
        }
    }

    private fun vary(h: Float, s: Float, v: Float): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(color, hsv)
        hsv[0] = (hsv[0] + h * tip.hueJitter * 180f + 360f) % 360f
        hsv[1] = (hsv[1] + s * tip.saturationJitter).coerceIn(0f, 1f)
        hsv[2] = (hsv[2] + v * tip.valueJitter).coerceIn(0f, 1f)
        return Color.HSVToColor(hsv)
    }

    /** Calls [plot] with each pixel of the mark and how much of it is covered. */
    private inline fun cover(box: Rect, x: Float, y: Float, rx: Float, ry: Float, angle: Float, strength: Float, plot: (Int, Int, Float) -> Unit) {
        val c = cos(angle); val s = sin(angle)
        val hard = tip.hardness.coerceIn(0f, 1f)
        val level = shape?.levelFor(min(rx, ry) * 2f) ?: 0
        val small = min(rx, ry)
        val g = tip.grainStrength.coerceIn(0f, 1f)
        for (py in box.top until box.bottom) for (px in box.left until box.right) {
            val dx = px + 0.5f - x; val dy = py + 0.5f - y
            val u = (dx * c + dy * s) / rx
            val v = (-dx * s + dy * c) / ry
            var a: Float
            if (shape != null) {
                if (abs(u) > 1f || abs(v) > 1f) continue
                a = shape.at(u, v, level)
            } else {
                val r = hypot(u, v)
                // About one pixel of the rim is shared with the outside.
                val edge = ((1f - r) * small + 0.5f).coerceIn(0f, 1f)
                if (edge <= 0f) continue
                a = if (hard >= 0.995f || r <= hard) edge else {
                    val t = ((r - hard) / (1f - hard)).coerceIn(0f, 1f)
                    val f = 1f - t * t * (3f - 2f * t)
                    edge * f * (0.35f + 0.65f * f)
                }
            }
            if (a <= 0f) continue
            a *= strength
            if (grain != null) {
                val gx = floorInt(px * grainStep) and (TipTextures.GRAIN_SIDE - 1)
                val gy = floorInt(py * grainStep) and (TipTextures.GRAIN_SIDE - 1)
                // Light pressure only reaches the high spots of the surface.
                a = (a * (1f + g) - g * (1f - grain[gy * TipTextures.GRAIN_SIDE + gx])).coerceIn(0f, 1f)
                if (a <= 0f) continue
            }
            plot(px, py, a)
        }
    }

    private fun tile(col: Int, row: Int): Tile {
        val k = row * columns + col
        return tiles[k] ?: Tile(k, col * TILE, row * TILE).also { tiles[k] = it }
    }

    /** Adds a mark to the stroke's own layer: each pixel moves towards the mark's strength, never beyond it. */
    private fun gather(box: Rect, x: Float, y: Float, rx: Float, ry: Float, angle: Float, strength: Float, paint: Int) {
        for (row in box.top / TILE..(box.bottom - 1) / TILE) for (col in box.left / TILE..(box.right - 1) / TILE) {
            val t = tile(col, row)
            if (t.dirty.isEmpty) touched += t
            t.dirty.union(max(box.left, t.left), max(box.top, t.top), min(box.right, t.left + t.w), min(box.bottom, t.top + t.h))
        }
        val flow = tip.flow.coerceIn(0.01f, 1f)
        cover(box, x, y, rx, ry, angle, strength) { px, py, a ->
            val t = tiles[(py / TILE) * columns + px / TILE]!!
            val i = (py - t.top) * t.w + px - t.left
            val was = t.cover[i].toInt() and 0xFFFF
            val goal = (a * 65535f).toInt()
            if (goal > was) {
                val now = min(65535, was + ceil((goal - was) * flow).toInt())
                t.cover[i] = now.toShort()
                t.tint?.let { it[i] = if (was == 0) paint else blend(it[i], paint, (now - was).toFloat() / now) }
            } else if (t.tint != null && a > 0f) {
                t.tint[i] = blend(t.tint[i], paint, a * flow)
            }
        }
    }

    private fun blend(a: Int, b: Int, t: Float): Int {
        fun ch(s: Int) = ((a shr s and 255) + ((b shr s and 255) - (a shr s and 255)) * t).roundToInt()
        return (255 shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    /** Puts this stroke's layer over [px], which holds the area [d] of the picture. */
    private fun layOver(px: IntArray, index: Int, d: Rect) {
        val t = tiles[index] ?: return
        val w = d.width()
        for (y in d.top until d.bottom) for (x in d.left until d.right) {
            val i = (y - t.top) * t.w + x - t.left
            val m = t.cover[i].toInt() and 0xFFFF
            if (m == 0) continue
            var a = m / 65535f
            if (tip.wetEdge > 0f) a *= 1f - 0.72f * tip.wetEdge.coerceIn(0f, 1f) * ((a - 0.62f) / 0.36f).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
            a *= opacity
            t.inside?.let { a *= (it[i] ushr 24) / 255f }
            if (a <= 0f) continue
            val k = (y - d.top) * w + x - d.left
            px[k] = over(px[k], t.tint?.get(i) ?: color, a)
        }
    }

    private fun over(under: Int, paint: Int, a: Float): Int {
        val ua = (under ushr 24) / 255f
        if (eraser) return ((ua * (1f - a) * 255f).roundToInt() shl 24) or (under and 0xFFFFFF)
        val out = if (alphaLock) ua else a + ua * (1f - a)
        if (out <= 0f) return 0
        // Share of the new colour in what is seen afterwards.
        val k = if (alphaLock) a else a / out
        fun ch(s: Int) = ((under shr s and 255) + ((paint shr s and 255) - (under shr s and 255)) * k).roundToInt().coerceIn(0, 255)
        return ((out * 255f).roundToInt() shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    // ---- mixing ----

    private val limit: Bitmap? by lazy {
        clipPath?.let { p -> Bitmap.createBitmap(target.width, target.height, Bitmap.Config.ALPHA_8).also { Canvas(it).drawPath(p, Paint(Paint.ANTI_ALIAS_FLAG)) } }
    }

    /** Paints a mark straight onto the picture with the colours carried from the marks before it. */
    private fun drag(box: Rect, x: Float, y: Float, rx: Float, ry: Float, angle: Float, strength: Float, paint: Int) {
        val w = box.width(); val h = box.height()
        if (pixels.size < w * h) pixels = IntArray(w * h)
        val px = pixels
        target.getPixels(px, 0, w, box.left, box.top, w, h)
        val amount = strength * opacity * (if (tip.smudge) 1f else tip.flow.coerceIn(0.01f, 1f))
        val inside = limit?.let { Rect().run { IntArray(w * h).also { out -> it.getPixels(out, 0, w, box.left, box.top, w, h) } } }

        if (tip.smudge) {
            // What lies under the brush is taken along and set down again a little further on.
            val side = (ceil(max(rx, ry)).toInt() + 2) * 2 + 1
            val fresh = patchSide != side
            if (fresh) {
                patch = FloatArray(side * side * 4)
                patchSide = side
            }
            val ox = floor(x).toInt() - side / 2; val oy = floor(y).toInt() - side / 2
            val keep = 0.55f + 0.43f * preset.wetness.coerceIn(0f, 1f)
            for (j in 0 until side) for (i in 0 until side) {
                val bx = min(target.width - 1, max(0, ox + i)) - box.left; val by = min(target.height - 1, max(0, oy + j)) - box.top
                if (bx !in 0 until w || by !in 0 until h) continue
                val c = px[by * w + bx]
                val a = (c ushr 24) / 255f
                val k = (j * side + i) * 4
                val f = if (fresh) 0f else keep
                patch[k] = patch[k] * f + a * (1 - f)
                for (ch in 0..2) patch[k + 1 + ch] = patch[k + 1 + ch] * f + (c shr (16 - 8 * ch) and 255) * a * (1 - f)
            }
            cover(box, x, y, rx, ry, angle, 1f) { qx, qy, m ->
                val i = (qy - box.top) * w + qx - box.left
                val k = ((qy - oy) * side + qx - ox) * 4
                if (k in 0 until patch.size - 3) px[i] = toward(px[i], patch[k], patch[k + 1], patch[k + 2], patch[k + 3], m * amount * within(inside, i))
            }
        } else {
            // The brush takes up a little of the colour it passes over.
            var a = 0f; var r = 0f; var g = 0f; var b = 0f; var n = 0f
            val stepX = max(1, w / 12); val stepY = max(1, h / 12)
            for (j in stepY / 2 until h step stepY) for (i in stepX / 2 until w step stepX) {
                val c = px[j * w + i]
                val ca = (c ushr 24) / 255f
                a += ca; r += (c shr 16 and 255) * ca; g += (c shr 8 and 255) * ca; b += (c and 255) * ca; n++
            }
            val own = floatArrayOf((paint shr 16 and 255).toFloat(), (paint shr 8 and 255).toFloat(), (paint and 255).toFloat())
            val now = carried ?: own.copyOf()
            val mix = tip.mix.coerceIn(0f, 1f)
            if (n > 0f && a > 0.01f) {
                val take = 0.30f * mix * (a / n)
                now[0] += (r / a - now[0]) * take; now[1] += (g / a - now[1]) * take; now[2] += (b / a - now[2]) * take
            }
            // Fresh paint keeps coming from the brush.
            val load = 0.02f + 0.25f * (1f - mix)
            for (ch in 0..2) now[ch] += (own[ch] - now[ch]) * load
            carried = now
            cover(box, x, y, rx, ry, angle, 1f) { qx, qy, m ->
                val i = (qy - box.top) * w + qx - box.left
                px[i] = toward(px[i], 1f, now[0], now[1], now[2], m * amount * within(inside, i))
            }
        }
        target.setPixels(px, 0, w, box.left, box.top, w, h)
    }

    private fun within(inside: IntArray?, i: Int) = if (inside == null) 1f else (inside[i] ushr 24) / 255f

    /** Moves a pixel towards the colour [r] [g] [b] (already times its alpha [a]) by [t]. */
    private fun toward(under: Int, a: Float, r: Float, g: Float, b: Float, t: Float): Int {
        if (t <= 0f) return under
        val ua = (under ushr 24) / 255f
        val out = ua + (a - ua) * t
        if (out <= 0.002f) return if (alphaLock) under else 0
        fun ch(s: Int, v: Float) = (((under shr s and 255) * ua * (1 - t) + v * t) / out).roundToInt().coerceIn(0, 255)
        val alpha = if (alphaLock) under ushr 24 else (out * 255f).roundToInt()
        return (alpha shl 24) or (ch(16, r) shl 16) or (ch(8, g) shl 8) or ch(0, b)
    }

    companion object {
        const val TILE = 128

        /**
         * Continues [strokes] (a stroke and its symmetry copies, sharing one [Under]) to the ends of [records].
         * Where copies overlap, each lies over the ones before it, as when they are painted one by one.
         */
        fun paint(strokes: List<TipStroke>, records: List<StrokeRecord>): List<Rect> {
            val changed = strokes.indices.mapNotNull { strokes[it].follow(records[it]) }
            val dirty = LinkedHashMap<Int, Rect>()
            for (s in strokes) {
                for (t in s.touched) {
                    dirty.getOrPut(t.index) { Rect() }.union(t.dirty)
                    t.dirty.setEmpty()
                }
                s.touched.clear()
            }
            if (dirty.isEmpty()) return changed
            val one = strokes[0]
            val pixels = IntArray(TILE * TILE)
            val step = if (strokes.size > 1) Bitmap.createBitmap(TILE, TILE, Bitmap.Config.ARGB_8888) else null
            for ((index, d) in dirty) {
                val w = d.width(); val h = d.height()
                one.under.at(index).getPixels(pixels, 0, w, d.left - index % one.columns * TILE, d.top - index / one.columns * TILE, w, h)
                for ((n, s) in strokes.withIndex()) {
                    if (s.tiles[index] == null) continue
                    s.layOver(pixels, index, d)
                    // A bitmap rounds see-through colours; do the same between copies.
                    if (step != null && n < strokes.size - 1) {
                        step.setPixels(pixels, 0, w, 0, 0, w, h)
                        step.getPixels(pixels, 0, w, 0, 0, w, h)
                    }
                }
                one.target.setPixels(pixels, 0, w, d.left, d.top, w, h)
            }
            return changed
        }
    }
}
