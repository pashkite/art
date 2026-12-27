package com.pashkite.artium.core.drawing.tools

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import com.pashkite.artium.core.model.ToneKind
import com.pashkite.artium.core.model.ToneSpec
import com.pashkite.artium.core.model.Vec2
import java.util.stream.IntStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Screentones, focus lines and speed lines, all worked out rather than copied from a picture (ADR-0037). */
object Tones {
    fun render(w: Int, h: Int, t: ToneSpec): Bitmap {
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        when (t.kind) {
            ToneKind.FOCUS -> focus(Canvas(out), w, h, t)
            ToneKind.SPEED -> speed(Canvas(out), w, h, t)
            else -> pattern(out, w, h, t)
        }
        return out
    }

    private fun pattern(out: Bitmap, w: Int, h: Int, t: ToneSpec) {
        val s = t.spacingPx.coerceIn(3f, 400f)
        val a = Math.toRadians(t.angleDeg.toDouble())
        val c = cos(a).toFloat(); val n = sin(a).toFloat()
        val rgb = t.colorArgb.toInt() and 0xFFFFFF
        val alpha = (t.colorArgb.toInt() ushr 24)
        val from = t.from; val to = t.to
        val len2 = if (from != null && to != null) (to.x - from.x) * (to.x - from.x) + (to.y - from.y) * (to.y - from.y) else 0f
        fun density(x: Float, y: Float): Float {
            if (from == null || to == null || len2 < 1f) return t.density.coerceIn(0f, 1f)
            val k = (((x - from.x) * (to.x - from.x) + (y - from.y) * (to.y - from.y)) / len2).coerceIn(0f, 1f)
            return (t.density + (t.densityEnd - t.density) * k).coerceIn(0f, 1f)
        }

        fun dot(u: Float, v: Float, d: Float): Float = (s * sqrt(d / PI.toFloat()) - hypot(u, v) + 0.5f).coerceIn(0f, 1f)

        fun cover(x: Float, y: Float): Float {
            val u = x * c + y * n; val v = -x * n + y * c
            return when (t.kind) {
                ToneKind.DOTS -> {
                    // Every dot takes the density of its middle, so that it stays round.
                    val cu = (floor(u / s) + 0.5f) * s; val cv = (floor(v / s) + 0.5f) * s
                    val d = density(cu * c - cv * n, cu * n + cv * c)
                    if (d <= 0.5f) dot(u - cu, v - cv, d) else {
                        // Darker than half: white dots between the black ones.
                        val hu = (u / s).roundToInt() * s; val hv = (v / s).roundToInt() * s
                        1f - dot(u - hu, v - hv, 1f - density(hu * c - hv * n, hu * n + hv * c))
                    }
                }
                ToneKind.LINES -> line(v, s, density(x, y))
                ToneKind.GRID -> { val each = 1f - sqrt(1f - density(x, y)); max(line(u, s, each), line(v, s, each)) }
                else -> {
                    // Sand: grains of a quarter of the distance.
                    val g = max(1f, s / 4f)
                    if (hash(floor(x / g).toInt(), floor(y / g).toInt(), t.seed) < density(x, y)) 1f else 0f
                }
            }
        }
        val rows = 64
        val px = IntArray(w * rows)
        var y0 = 0
        while (y0 < h) {
            val count = min(rows, h - y0)
            val top = y0
            IntStream.range(0, count).parallel().forEach { r ->
                for (x in 0 until w) {
                    val k = cover(x + 0.5f, top + r + 0.5f)
                    px[r * w + x] = if (k <= 0f) 0 else ((alpha * k).roundToInt() shl 24) or rgb
                }
            }
            out.setPixels(px, 0, w, 0, y0, w, count)
            y0 += count
        }
    }

    private fun line(v: Float, s: Float, d: Float): Float = if (d <= 0f) 0f else (d * s / 2 - abs(v - (floor(v / s) + 0.5f) * s) + 0.5f).coerceIn(0f, 1f)

    private fun hash(x: Int, y: Int, seed: Int): Float {
        var k = x * 374761393 + y * 668265263 + seed * 1274126177
        k = (k xor (k ushr 13)) * 1103515245
        k = k xor (k ushr 16)
        return (k and 0xFFFFFF) / 16777216f
    }

    private fun ink(t: ToneSpec) = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = t.colorArgb.toInt() }

    /** Wedges from beyond the edge towards the middle, thin at the inner end. */
    private fun focus(canvas: Canvas, w: Int, h: Int, t: ToneSpec) {
        val m = t.center ?: Vec2(w / 2f, h / 2f)
        val far = maxOf(hypot(m.x, m.y), hypot(w - m.x, m.y), hypot(m.x, h - m.y), hypot(w - m.x, h - m.y)) + 8f
        val clear = t.clear.coerceIn(0.02f, 0.95f)
        val n = (2 * PI * far / t.spacingPx.coerceIn(3f, 400f)).toInt().coerceIn(12, 2400)
        val step = 2 * PI / n
        val rnd = java.util.Random(t.seed.toLong())
        val path = Path()
        for (i in 0 until n) {
            val a = (i + rnd.nextDouble() * 0.8 - 0.4) * step
            val half = step * t.density.coerceIn(0.02f, 0.95f) * (0.35 + rnd.nextDouble() * 1.3) / 2
            // The free middle follows the shape of the canvas.
            val inner = clear * (0.88f + rnd.nextFloat() * 0.45f)
            val rx = w / 2f * inner; val ry = h / 2f * inner
            path.moveTo(m.x + (cos(a) * rx).toFloat(), m.y + (sin(a) * ry).toFloat())
            path.lineTo(m.x + (cos(a - half) * far).toFloat(), m.y + (sin(a - half) * far).toFloat())
            path.lineTo(m.x + (cos(a + half) * far).toFloat(), m.y + (sin(a + half) * far).toFloat())
            path.close()
        }
        canvas.drawPath(path, ink(t))
    }

    /** Long slivers in one direction, thin at both ends. */
    private fun speed(canvas: Canvas, w: Int, h: Int, t: ToneSpec) {
        val s = t.spacingPx.coerceIn(3f, 400f)
        val reach = hypot(w.toFloat(), h.toFloat())
        val rnd = java.util.Random(t.seed.toLong())
        val path = Path()
        var v = -reach / 2
        while (v < reach / 2) {
            val at = v + (rnd.nextFloat() - 0.5f) * s * 0.8f
            val half = s * t.density.coerceIn(0.02f, 0.95f) * (0.3f + rnd.nextFloat() * 1.4f) / 2
            val len = reach * (0.45f + rnd.nextFloat() * 0.6f)
            val mid = (rnd.nextFloat() - 0.5f) * reach * 0.7f
            path.moveTo(mid - len / 2, at); path.lineTo(mid, at - half); path.lineTo(mid + len / 2, at); path.lineTo(mid, at + half); path.close()
            v += s
        }
        canvas.save()
        canvas.translate(w / 2f, h / 2f)
        canvas.rotate(t.angleDeg)
        canvas.drawPath(path, ink(t))
        canvas.restore()
    }
}
