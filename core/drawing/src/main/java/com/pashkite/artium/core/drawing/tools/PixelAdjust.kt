package com.pashkite.artium.core.drawing.tools

import android.graphics.Bitmap
import android.graphics.Rect
import com.pashkite.artium.core.model.Adjustment
import com.pashkite.artium.core.model.AdjustmentKind
import com.pashkite.artium.core.model.Vec2
import java.util.stream.IntStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** Works out an [Adjustment] for single colours, and paints it into pictures (ADR-0036). */
class PixelAdjust(private val a: Adjustment) {
    private val r = IntArray(256)
    private val g = IntArray(256)
    private val b = IntArray(256)
    /** Colour for each brightness, for the kinds that only look at brightness. */
    private val byTone: IntArray?

    init {
        fun fill(red: (Float) -> Float, green: (Float) -> Float = red, blue: (Float) -> Float = red) {
            for (i in 0..255) { val v = i / 255f; r[i] = byte(red(v)); g[i] = byte(green(v)); b[i] = byte(blue(v)) }
        }
        fill({ it })
        when (a.kind) {
            AdjustmentKind.LEVELS -> {
                val lo = a.black.coerceIn(0f, 0.99f); val hi = max(a.white.coerceIn(0f, 1f), lo + 0.01f); val e = 1f / a.gamma.coerceIn(0.1f, 9.99f)
                fill({ ((it - lo) / (hi - lo)).coerceIn(0f, 1f).pow(e) })
            }
            AdjustmentKind.CURVES -> {
                val all = curve(a.curve); val cr = curve(a.curveRed); val cg = curve(a.curveGreen); val cb = curve(a.curveBlue)
                fill({ cr(all(it)) }, { cg(all(it)) }, { cb(all(it)) })
            }
            AdjustmentKind.BRIGHTNESS -> {
                val c = a.contrast.coerceIn(-1f, 1f)
                val k = if (c >= 0f) 1f / max(0.02f, 1f - c) else 1f + c
                fill({ (it - 0.5f) * k + 0.5f + a.brightness.coerceIn(-1f, 1f) * 0.5f })
            }
            // Strongest in the middle tones, so that black stays black and white stays white.
            AdjustmentKind.BALANCE -> {
                fun shift(v: Float, by: Float) = v + by.coerceIn(-1f, 1f) * 0.9f * v * (1f - v) * 1.6f
                fill({ shift(it, a.red) }, { shift(it, a.green) }, { shift(it, a.blue) })
            }
            AdjustmentKind.POSTERIZE -> {
                val n = a.steps.coerceIn(2, 32)
                fill({ min(n - 1, (it * n).toInt()) / (n - 1f) })
            }
            AdjustmentKind.INVERT -> fill({ 1f - it })
            else -> Unit
        }
        byTone = when (a.kind) {
            AdjustmentKind.GRADIENT_MAP -> {
                val stops = a.stops.ifEmpty { listOf(0xFF000000, 0xFFFFFFFF) }.map { it.toInt() }
                IntArray(256) { i ->
                    val at = i / 255f * (stops.size - 1)
                    val k = min(at.toInt(), stops.size - 2).coerceAtLeast(0)
                    val t = at - k
                    val from = stops[k]; val to = stops[min(k + 1, stops.size - 1)]
                    fun ch(s: Int) = ((from shr s and 255) + ((to shr s and 255) - (from shr s and 255)) * t).roundToInt()
                    (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
                }
            }
            AdjustmentKind.THRESHOLD -> IntArray(256) { if (it / 255f >= a.threshold) 0xFFFFFF else 0 }
            else -> null
        }
    }

    /** The adjusted colour; transparency stays. */
    fun of(c: Int): Int {
        val alpha = c and 0xFF000000.toInt()
        if (alpha == 0) return c
        val cr = c shr 16 and 255; val cg = c shr 8 and 255; val cb = c and 255
        if (byTone != null) return alpha or byTone[(cr * 299 + cg * 587 + cb * 114 + 500) / 1000]
        if (a.kind == AdjustmentKind.HUE) return alpha or hue(cr / 255f, cg / 255f, cb / 255f)
        return alpha or (r[cr] shl 16) or (g[cg] shl 8) or b[cb]
    }

    private fun hue(r: Float, g: Float, b: Float): Int {
        val hi = max(r, max(g, b)); val lo = min(r, min(g, b)); val d = hi - lo
        var l = (hi + lo) / 2
        var s = if (d < 1e-5f) 0f else d / (1f - abs(2 * l - 1f)).coerceAtLeast(1e-5f)
        var h = when { d < 1e-5f -> 0f; hi == r -> ((g - b) / d + 6f) % 6f; hi == g -> (b - r) / d + 2f; else -> (r - g) / d + 4f }
        h = (h + a.hue / 60f + 12f) % 6f
        val sat = a.saturation.coerceIn(-1f, 1f)
        s = (if (sat <= 0f) s * (1f + sat) else s + (1f - s) * s * sat * 2f).coerceIn(0f, 1f)
        val li = a.lightness.coerceIn(-1f, 1f)
        l = if (li >= 0f) l + (1f - l) * li else l * (1f + li)
        val c = (1f - abs(2 * l - 1f)) * s
        val x = c * (1f - abs(h % 2f - 1f))
        val m = l - c / 2
        // Written out without a pair or triple: this runs for every pixel.
        val part = h.toInt()
        val r1 = if (part == 0 || part >= 5) c else if (part == 1 || part == 4) x else 0f
        val g1 = if (part == 1 || part == 2) c else if (part == 0 || part == 3) x else 0f
        val b1 = if (part == 3 || part == 4) c else if (part == 2 || part >= 5) x else 0f
        return (byte(r1 + m) shl 16) or (byte(g1 + m) shl 8) or byte(b1 + m)
    }

    /**
     * Changes the pixels of [target] inside [area], as strongly as [alpha] (0..255), the [mask] (the size of
     * the whole picture) and the [clip] (the size of [area]) let it through.
     */
    fun paint(target: Bitmap, area: Rect, alpha: Int, mask: Bitmap?, clip: Bitmap?) {
        if (alpha <= 0 || area.isEmpty) return
        val w = area.width()
        // A large picture is worked out on every core, some rows each; reading and writing stay in order.
        val band = max(1, BAND_PIXELS / w)
        val bands = if (area.height() <= band) 1 else Runtime.getRuntime().availableProcessors().coerceIn(1, 8)
        val rows = min(area.height(), band * bands)
        val px = IntArray(w * rows)
        val ma = if (mask != null) IntArray(w * rows) else null
        val ca = if (clip != null) IntArray(w * rows) else null
        var y = area.top
        while (y < area.bottom) {
            val h = min(rows, area.bottom - y)
            target.getPixels(px, 0, w, area.left, y, w, h)
            if (ma != null) mask!!.getPixels(ma, 0, w, area.left, y, w, h)
            if (ca != null) clip!!.getPixels(ca, 0, w, 0, y - area.top, w, h)
            val parts = (h + band - 1) / band
            if (parts == 1) change(px, 0, w * h, alpha, ma, ca)
            else IntStream.range(0, parts).parallel().forEach { k -> change(px, k * band * w, min(h, (k + 1) * band) * w, alpha, ma, ca) }
            target.setPixels(px, 0, w, area.left, y, w, h)
            y += h
        }
    }

    private fun change(px: IntArray, from: Int, to: Int, alpha: Int, mask: IntArray?, clip: IntArray?) {
        // Neighbours often have the same colour, above all on paper.
        var last = 0
        var lastOut = 0
        for (i in from until to) {
            val c = px[i]
            if (c ushr 24 == 0) continue
            var k = alpha
            if (mask != null) k = (k * (mask[i] ushr 24) + 127) / 255
            if (clip != null) k = (k * (clip[i] ushr 24) + 127) / 255
            if (k == 0) continue
            if (c != last) { last = c; lastOut = of(c) }
            val n = lastOut
            px[i] = if (k == 255) n else (c and 0xFF000000.toInt()) or (mix(c shr 16 and 255, n shr 16 and 255, k) shl 16) or (mix(c shr 8 and 255, n shr 8 and 255, k) shl 8) or mix(c and 255, n and 255, k)
        }
    }

    private fun mix(from: Int, to: Int, k: Int) = from + ((to - from) * k + (if (to >= from) 127 else -127)) / 255

    companion object {
        private const val BAND_PIXELS = 65536

        private fun byte(v: Float) = (v * 255f).roundToInt().coerceIn(0, 255)

        /** A smooth line through [points] that never swings past them. */
        fun curve(points: List<Vec2>): (Float) -> Float {
            val p = points.map { Vec2(it.x.coerceIn(0f, 1f), it.y.coerceIn(0f, 1f)) }.sortedBy { it.x }.fold(ArrayList<Vec2>()) { out, q -> if (out.isEmpty() || q.x - out.last().x > 0.002f) out += q; out }
            if (p.isEmpty()) return { it }
            if (p.size == 1) return { p[0].y }
            val n = p.size
            val slope = FloatArray(n - 1) { (p[it + 1].y - p[it].y) / (p[it + 1].x - p[it].x) }
            val m = FloatArray(n) { i -> if (i == 0) slope[0] else if (i == n - 1) slope[n - 2] else if (slope[i - 1] * slope[i] <= 0f) 0f else 2f * slope[i - 1] * slope[i] / (slope[i - 1] + slope[i]) }
            return { x ->
                if (x <= p[0].x) p[0].y else if (x >= p[n - 1].x) p[n - 1].y else {
                    var i = 0
                    while (x > p[i + 1].x) i++
                    val h = p[i + 1].x - p[i].x; val t = (x - p[i].x) / h
                    val t2 = t * t; val t3 = t2 * t
                    ((2 * t3 - 3 * t2 + 1) * p[i].y + (t3 - 2 * t2 + t) * h * m[i] + (-2 * t3 + 3 * t2) * p[i + 1].y + (t3 - t2) * h * m[i + 1]).coerceIn(0f, 1f)
                }
            }
        }
    }
}
