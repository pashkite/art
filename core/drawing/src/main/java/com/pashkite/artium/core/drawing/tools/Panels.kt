package com.pashkite.artium.core.drawing.tools

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import com.pashkite.artium.core.model.PanelSpec
import com.pashkite.artium.core.model.Vec2
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/** Comic panels: templates, cutting, joining and drawing them (ADR-0037). */
object Panels {
    enum class Layout(val labelKo: String) { ONE("한 칸"), FOUR("4컷"), PAGE("페이지 5칸"), GRID("2×3"), WEBTOON("웹툰") }

    fun box(l: Float, t: Float, r: Float, b: Float) = listOf(Vec2(l, t), Vec2(r, t), Vec2(r, b), Vec2(l, b))

    fun layout(kind: Layout, w: Int, h: Int): PanelSpec {
        val m = w * 0.05f
        val spec = PanelSpec(borderPx = (w * 0.004f).coerceIn(2f, 16f), gutterX = w * 0.02f, gutterY = w * 0.032f)
        fun rows(heights: List<List<Float>>, sizes: List<Float>): List<List<Vec2>> {
            val free = h - 2 * m - spec.gutterY * (heights.size - 1)
            var y = m
            return heights.flatMapIndexed { i, cells ->
                val rowH = free * sizes[i] / sizes.sum()
                val freeX = w - 2 * m - spec.gutterX * (cells.size - 1)
                var x = m
                cells.map { c -> val cw = freeX * c / cells.sum(); box(x, y, x + cw, y + rowH).also { x += cw + spec.gutterX } }.also { y += rowH + spec.gutterY }
            }
        }
        val frames = when (kind) {
            Layout.ONE -> listOf(box(m, m, w - m, h - m))
            Layout.FOUR -> rows(List(4) { listOf(1f) }, List(4) { 1f })
            Layout.PAGE -> rows(listOf(listOf(1f), listOf(3f, 2f), listOf(2f, 3f)), listOf(1.2f, 1f, 1f))
            Layout.GRID -> rows(List(3) { listOf(1f, 1f) }, List(3) { 1f })
            Layout.WEBTOON -> {
                val high = w * 0.9f; val gap = w * 0.25f
                generateSequence(m) { it + high + gap }.takeWhile { it + high <= h - m }.map { box(m, it, w - m, it + high) }.toList().ifEmpty { listOf(box(m, m, w - m, h - m)) }
            }
        }
        return spec.copy(frames = frames)
    }

    fun at(spec: PanelSpec, p: Vec2): Int = spec.frames.indexOfLast { inside(it, p) }

    private fun inside(poly: List<Vec2>, p: Vec2): Boolean {
        var on = false
        for (i in poly.indices) {
            val a = poly[i]; val b = poly[(i + 1) % poly.size]
            if ((a.y > p.y) != (b.y > p.y) && p.x < (b.x - a.x) * (p.y - a.y) / (b.y - a.y) + a.x) on = !on
        }
        return on
    }

    /** Nearly level and nearly upright cuts become exact. */
    fun straighten(a: Vec2, b: Vec2): Vec2 = when {
        abs(b.y - a.y) < abs(b.x - a.x) * 0.09f -> Vec2(b.x, a.y)
        abs(b.x - a.x) < abs(b.y - a.y) * 0.09f -> Vec2(a.x, b.y)
        else -> b
    }

    /** Cuts every panel the line from [a] to [b] crosses from one side to the other. */
    fun cut(spec: PanelSpec, a: Vec2, b: Vec2): PanelSpec {
        val d = hypot(b.x - a.x, b.y - a.y)
        if (d < 4f) return spec
        val nx = -(b.y - a.y) / d; val ny = (b.x - a.x) / d
        // Between panels above each other, and beside each other, the space differs; slanted cuts are in between.
        val gutter = abs(ny) * spec.gutterY + abs(nx) * spec.gutterX
        val frames = spec.frames.flatMap { f ->
            if (!crosses(f, a, b)) return@flatMap listOf(f)
            val one = half(f, a, nx, ny, gutter / 2); val other = half(f, a, -nx, -ny, gutter / 2)
            if (area(one) < 400f || area(other) < 400f) listOf(f)
            else listOf(one, other).sortedWith(compareBy({ g -> if (abs(ny) >= abs(nx)) g.minOf { it.y } else g.minOf { it.x } }))
        }
        return spec.copy(frames = frames)
    }

    /** The line, made a little longer, must enter and leave the panel. */
    private fun crosses(f: List<Vec2>, a: Vec2, b: Vec2): Boolean {
        val k = 0.15f
        val p = Vec2(a.x - (b.x - a.x) * k, a.y - (b.y - a.y) * k); val q = Vec2(b.x + (b.x - a.x) * k, b.y + (b.y - a.y) * k)
        return f.indices.count { i -> meets(p, q, f[i], f[(i + 1) % f.size]) } >= 2
    }

    private fun side(a: Vec2, b: Vec2, p: Vec2) = (b.x - a.x) * (p.y - a.y) - (b.y - a.y) * (p.x - a.x)
    private fun meets(a: Vec2, b: Vec2, c: Vec2, d: Vec2) = side(a, b, c) > 0 != side(a, b, d) > 0 && side(c, d, a) > 0 != side(c, d, b) > 0

    /** What of [f] is further than [off] from the line through [a], on the side the normal points to. */
    private fun half(f: List<Vec2>, a: Vec2, nx: Float, ny: Float, off: Float): List<Vec2> {
        fun dist(p: Vec2) = (p.x - a.x) * nx + (p.y - a.y) * ny - off
        val out = ArrayList<Vec2>()
        for (i in f.indices) {
            val p = f[i]; val q = f[(i + 1) % f.size]
            val dp = dist(p); val dq = dist(q)
            if (dp >= 0) out += p
            if (dp >= 0 != dq >= 0) { val t = dp / (dp - dq); out += Vec2(p.x + (q.x - p.x) * t, p.y + (q.y - p.y) * t) }
        }
        return out
    }

    private fun area(p: List<Vec2>): Float { var s = 0f; for (i in p.indices) { val a = p[i]; val b = p[(i + 1) % p.size]; s += a.x * b.y - b.x * a.y }; return abs(s) / 2 }

    /** Joins two panels into the smallest one without dents that holds both. */
    fun join(spec: PanelSpec, i: Int, j: Int): PanelSpec {
        if (i == j || i !in spec.frames.indices || j !in spec.frames.indices) return spec
        val hull = hull(spec.frames[i] + spec.frames[j])
        return spec.copy(frames = spec.frames.mapIndexedNotNull { k, f -> if (k == minOf(i, j)) hull else if (k == maxOf(i, j)) null else f })
    }

    private fun hull(all: List<Vec2>): List<Vec2> {
        val p = all.distinct().sortedWith(compareBy({ it.x }, { it.y }))
        fun chain(q: List<Vec2>): List<Vec2> { val o = ArrayList<Vec2>(); for (v in q) { while (o.size >= 2 && side(o[o.size - 2], o.last(), v) <= 0.5f) o.removeAt(o.lastIndex); o += v }; return o.dropLast(1) }
        val h = chain(p) + chain(p.reversed())
        // Begin at the top left, as the others do.
        val s = h.indices.minBy { h[it].x + h[it].y }
        return h.drop(s) + h.take(s)
    }

    fun remove(spec: PanelSpec, i: Int) = spec.copy(frames = spec.frames.filterIndexed { k, _ -> k != i })

    fun moveCorner(spec: PanelSpec, frame: Int, corner: Int, to: Vec2) =
        spec.copy(frames = spec.frames.mapIndexed { k, f -> if (k == frame) f.mapIndexed { c, p -> if (c == corner) to else p } else f })

    /** Reading order for a left-to-right comic: top to bottom, then left to right. */
    fun order(spec: PanelSpec): List<Int> = spec.frames.indices.sortedWith(compareBy({ (spec.frames[it].minOf { p -> p.y } / 40).toInt() }, { spec.frames[it].minOf { p -> p.x } }))

    fun angle(a: Vec2, b: Vec2) = Math.toDegrees(atan2(b.y - a.y, b.x - a.x).toDouble()).toFloat()

    fun draw(canvas: Canvas, spec: PanelSpec) {
        if (spec.frames.isEmpty()) return
        val paths = spec.frames.map { f -> Path().apply { f.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }; close() } }
        canvas.drawColor(spec.gutterArgb.toInt())
        val hole = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) }
        for (p in paths) canvas.drawPath(p, hole)
        if (spec.borderPx <= 0f) return
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = spec.borderPx; color = spec.borderArgb.toInt(); strokeJoin = Paint.Join.MITER }
        for (p in paths) canvas.drawPath(p, line)
    }
}
