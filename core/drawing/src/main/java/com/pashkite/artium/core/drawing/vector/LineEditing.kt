package com.pashkite.artium.core.drawing.vector

import com.pashkite.artium.core.drawing.brush.DefaultBrushes
import com.pashkite.artium.core.drawing.brush.StrokeRasterizer
import com.pashkite.artium.core.model.ArtiumId
import com.pashkite.artium.core.model.StrokeRecord
import com.pashkite.artium.core.model.StrokeStyle
import com.pashkite.artium.core.model.Vec2
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot

/**
 * Changes finished vector lines (ADR-0037). A line has many points; a few of them are handles, and moving
 * one takes the points up to its neighbours along, less and less, so that the line stays smooth.
 */
object LineEditing {
    enum class Detail(val labelKo: String, internal val off: Float, internal val gap: Float) { FEW("적게", 10f, 400f), SOME("보통", 3.5f, 180f), MANY("많이", 1.2f, 70f) }

    private fun points(s: StrokeRecord) = s.renderedPoints.ifEmpty { s.rawPoints.map { Vec2(it.x, it.y) } }

    /** Thickness at every point, as it is drawn now. */
    fun widths(s: StrokeRecord): List<Float> {
        val n = points(s).size
        val preset = DefaultBrushes.effectivePreset(s.style)
        val curve = DefaultBrushes.pressureCurveFor(s.style)
        return List(n) { i ->
            s.vectorWidths.getOrNull(i) ?: StrokeRasterizer.pressureWidth(
                preset, s.style.sizePx, if (s.rawPoints.isEmpty()) 1f else curve.map(s.rawPoints[StrokeRasterizer.rawIndexFor(i, n, s.rawPoints.size)].pressure),
            )
        }
    }

    /** With its own points and thicknesses, so that taking points out does not shift where it is thick. */
    fun fixed(s: StrokeRecord) = s.copy(renderedPoints = points(s), vectorWidths = widths(s), isVector = true)

    /** The part from point [from] to [to], as thick, as dark and as tilted as it was. */
    internal fun part(s: StrokeRecord, from: Int, to: Int, id: String): StrokeRecord {
        val f = fixed(s)
        val n = f.renderedPoints.size
        return f.copy(
            strokeId = id, renderedPoints = f.renderedPoints.subList(from, to + 1).toList(), vectorWidths = f.vectorWidths.subList(from, to + 1).toList(),
            rawPoints = if (s.rawPoints.isEmpty()) s.rawPoints else (from..to).map { s.rawPoints[StrokeRasterizer.rawIndexFor(it, n, s.rawPoints.size)] },
        )
    }

    /** The topmost line within [reach] of [at], or -1. */
    fun pick(strokes: List<StrokeRecord>, at: Vec2, reach: Float): Int {
        var best = -1; var bestD = Float.MAX_VALUE
        val box = StrokeBounds.of(listOf(at), reach + 200f)
        val candidates = if (box != null && strokes is VectorStrokeList) strokes.candidates(box, reverse = true)
            else strokes.indices.reversed().asSequence()
        for (i in candidates) {
            val p = points(strokes[i])
            var d = if (p.size == 1) hypot(p[0].x - at.x, p[0].y - at.y) else Float.MAX_VALUE
            for (k in 0 until p.size - 1) d = minOf(d, off(at, p[k], p[k + 1]))
            d = maxOf(0f, d - strokes[i].style.sizePx / 2)
            if (d <= reach && d < bestD - 0.01f) { best = i; bestD = d }
        }
        return best
    }

    private fun off(p: Vec2, a: Vec2, b: Vec2): Float {
        val dx = b.x - a.x; val dy = b.y - a.y; val l = dx * dx + dy * dy
        val t = if (l < 1e-6f) 0f else (((p.x - a.x) * dx + (p.y - a.y) * dy) / l).coerceIn(0f, 1f)
        return hypot(p.x - a.x - dx * t, p.y - a.y - dy * t)
    }

    /** Numbers of the points that serve as handles: both ends, and where the line bends. */
    fun handles(s: StrokeRecord, detail: Detail): List<Int> {
        val p = points(s)
        if (p.size <= 2) return p.indices.toList()
        val keep = BooleanArray(p.size); keep[0] = true; keep[p.lastIndex] = true
        val todo = ArrayDeque(listOf(0 to p.lastIndex))
        while (todo.isNotEmpty()) {
            val (a, b) = todo.removeLast()
            var worst = 0f; var at = -1
            for (i in a + 1 until b) { val d = off(p[i], p[a], p[b]); if (d > worst) { worst = d; at = i } }
            if (at > 0 && worst > detail.off) { keep[at] = true; todo += a to at; todo += at to b }
        }
        // Long straight pieces get some too, or there would be nothing to hold them by.
        val along = along(p)
        val out = ArrayList<Int>()
        for (i in p.indices) if (keep[i]) {
            val last = out.lastOrNull()
            if (last != null) {
                val n = ((along[i] - along[last]) / detail.gap).toInt()
                for (k in 1..n) { val want = along[last] + (along[i] - along[last]) * k / (n + 1); val m = (last..i).minBy { abs(along[it] - want) }; if (m != last && m != i && m != out.last()) out += m }
            }
            out += i
        }
        return out
    }

    private fun along(p: List<Vec2>): FloatArray { val a = FloatArray(p.size); for (i in 1 until p.size) a[i] = a[i - 1] + hypot(p[i].x - p[i - 1].x, p[i].y - p[i - 1].y); return a }

    /** 1 at the handle, falling smoothly to 0 at the handles beside it. */
    private fun pull(p: List<Vec2>, handles: List<Int>, k: Int): FloatArray {
        val a = along(p)
        val h = handles[k]; val lo = handles.getOrNull(k - 1); val hi = handles.getOrNull(k + 1)
        return FloatArray(p.size) { i ->
            val end = if (i < h) lo else hi
            val t = if (i == h) 0f else if (end == null || (i < h && i <= end) || (i > h && i >= end)) 1f else ((a[i] - a[h]) / (a[end] - a[h]).let { if (abs(it) < 1e-4f) 1f else it }).coerceIn(0f, 1f)
            ((1 + cos(PI * t)) / 2).toFloat()
        }
    }

    fun moveHandle(s: StrokeRecord, handles: List<Int>, k: Int, to: Vec2): StrokeRecord {
        val f = fixed(s); val p = f.renderedPoints
        if (k !in handles.indices) return s
        val dx = to.x - p[handles[k]].x; val dy = to.y - p[handles[k]].y
        val w = pull(p, handles, k)
        return f.copy(renderedPoints = p.mapIndexed { i, q -> if (w[i] == 0f) q else Vec2(q.x + dx * w[i], q.y + dy * w[i]) })
    }

    /** Makes the line [factor] times as thick at a handle, fading out towards its neighbours; everywhere for null. */
    fun thicken(s: StrokeRecord, handles: List<Int>, k: Int?, factor: Float): StrokeRecord {
        val f = fixed(s)
        val w = if (k == null) null else pull(f.renderedPoints, handles, k)
        val scaled = f.vectorWidths.mapIndexed { i, v -> (v * (1f + (factor - 1f) * (w?.get(i) ?: 1f))).coerceIn(0.3f, 300f) }
        // The brush works with the size of the line, for instance for how far its marks scatter.
        return f.copy(vectorWidths = scaled, style = if (k == null) f.style.copy(sizePx = (f.style.sizePx * factor).coerceIn(0.3f, 300f)) else f.style)
    }

    fun shift(s: StrokeRecord, dx: Float, dy: Float): StrokeRecord {
        fun Vec2.by() = Vec2(x + dx, y + dy)
        return fixed(s).let { f -> f.copy(renderedPoints = f.renderedPoints.map { it.by() }, clipPolygon = f.clipPolygon.map { it.by() }) }
    }

    /** Takes out small shakes; both ends stay where they are. */
    fun smooth(s: StrokeRecord): StrokeRecord {
        val f = fixed(s)
        var p = f.renderedPoints; var w = f.vectorWidths
        if (p.size < 3) return s
        val passes = 12
        repeat(passes) {
            p = p.indices.map { i -> if (i == 0 || i == p.lastIndex) p[i] else Vec2((p[i - 1].x + 2 * p[i].x + p[i + 1].x) / 4, (p[i - 1].y + 2 * p[i].y + p[i + 1].y) / 4) }
            w = w.indices.map { i -> if (i == 0 || i == w.lastIndex) w[i] else (w[i - 1] + 2 * w[i] + w[i + 1]) / 4 }
        }
        return f.copy(renderedPoints = p, vectorWidths = w)
    }

    /** Two lines that meet at the point; null at an end. */
    fun cut(s: StrokeRecord, point: Int): Pair<StrokeRecord, StrokeRecord>? {
        val n = points(s).size
        if (point <= 0 || point >= n - 1) return null
        return part(s, 0, point, s.strokeId) to part(s, point, n - 1, ArtiumId.newUuid())
    }

    /** One line through both, joined where their ends are closest. It keeps the brush of [a]. */
    fun join(a: StrokeRecord, b: StrokeRecord): StrokeRecord {
        var one = part(a, 0, points(a).lastIndex, a.strokeId); var two = part(b, 0, points(b).lastIndex, b.strokeId)
        fun turned(s: StrokeRecord) = s.copy(renderedPoints = s.renderedPoints.reversed(), vectorWidths = s.vectorWidths.reversed(), rawPoints = s.rawPoints.reversed())
        fun gap(x: Vec2, y: Vec2) = hypot(x.x - y.x, x.y - y.y)
        val p = one.renderedPoints; val q = two.renderedPoints
        val gaps = listOf(gap(p.last(), q.first()), gap(p.last(), q.last()), gap(p.first(), q.first()), gap(p.first(), q.last()))
        val best = gaps.indices.minBy { gaps[it] }
        if (best >= 2) one = turned(one)
        if (best % 2 == 1) two = turned(two)
        // Points on the way over, so that a gap can be bent afterwards.
        val from = one.renderedPoints.last(); val to = two.renderedPoints.first()
        val n = (gaps[best] / 6f).toInt().coerceIn(0, 60)
        val steps = (1..n).map { it / (n + 1f) }
        val raws = one.rawPoints.isNotEmpty() && two.rawPoints.isNotEmpty()
        return one.copy(
            renderedPoints = one.renderedPoints + steps.map { Vec2(from.x + (to.x - from.x) * it, from.y + (to.y - from.y) * it) } + two.renderedPoints,
            vectorWidths = one.vectorWidths + steps.map { one.vectorWidths.last() + (two.vectorWidths.first() - one.vectorWidths.last()) * it } + two.vectorWidths,
            rawPoints = if (raws) one.rawPoints + steps.map { if (it < 0.5f) one.rawPoints.last() else two.rawPoints.first() } + two.rawPoints else emptyList(),
            clipPolygon = if (one.clipPolygon == two.clipPolygon) one.clipPolygon else emptyList(),
        )
    }

    /** Draws the line with another brush, thick where that brush makes it so. */
    fun withBrush(s: StrokeRecord, style: StrokeStyle) = s.copy(renderedPoints = points(s), style = style, vectorWidths = emptyList(), isVector = true)
}
