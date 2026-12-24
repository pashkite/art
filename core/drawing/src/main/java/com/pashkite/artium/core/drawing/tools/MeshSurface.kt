package com.pashkite.artium.core.drawing.tools

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import com.pashkite.artium.core.model.Vec2

/**
 * A rectangle bent by a net of (cols+1) x (rows+1) points, row by row (ADR-0036). One cell is seen in
 * perspective, more cells bend smoothly. The preview and the finished picture are both drawn by [draw].
 */
class MeshSurface(private val area: Rect, private val cols: Int, private val rows: Int, private val points: List<Vec2>) {
    init { require(cols > 0 && rows > 0 && points.size == (cols + 1) * (rows + 1)) }

    private val perspective: Matrix? = if (cols == 1 && rows == 1 && convex()) {
        Matrix().takeIf { m ->
            // The points go round: the net has them row by row.
            m.setPolyToPoly(floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f), 0, listOf(points[0], points[1], points[3], points[2]).flatMap { listOf(it.x, it.y) }.toFloatArray(), 0, 4)
        }
    } else null

    private fun convex(): Boolean {
        val q = listOf(points[0], points[1], points[3], points[2])
        val turns = q.indices.map { i -> val a = q[i]; val b = q[(i + 1) % 4]; val c = q[(i + 2) % 4]; (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x) }
        return turns.all { it > 1f } || turns.all { it < -1f }
    }

    /** Where the place ([u], [v]) of the rectangle, each 0..1, has gone. */
    fun at(u: Float, v: Float): Vec2 {
        perspective?.let { m -> val p = floatArrayOf(u, v); m.mapPoints(p); return Vec2(p[0], p[1]) }
        val fx = u * cols; val fy = v * rows
        val cx = fx.toInt().coerceIn(0, cols - 1); val cy = fy.toInt().coerceIn(0, rows - 1)
        val wx = weights(fx - cx); val wy = weights(fy - cy)
        var x = 0f; var y = 0f
        for (j in 0..3) for (i in 0..3) {
            val p = net(cx + i - 1, cy + j - 1)
            val w = wx[i] * wy[j]
            x += p.x * w; y += p.y * w
        }
        return Vec2(x, y)
    }

    /** Points outside the net go on in a straight line, so an unbent net stays exactly flat. */
    private fun net(c: Int, r: Int): Vec2 {
        if (c < 0) return net(0, r) * 2f - net(1, r)
        if (c > cols) return net(cols, r) * 2f - net(cols - 1, r)
        if (r < 0) return net(c, 0) * 2f - net(c, 1)
        if (r > rows) return net(c, rows) * 2f - net(c, rows - 1)
        return points[r * (cols + 1) + c]
    }

    private operator fun Vec2.times(k: Float) = Vec2(x * k, y * k)
    private operator fun Vec2.minus(o: Vec2) = Vec2(x - o.x, y - o.y)

    /** Catmull-Rom: the surface goes through every point of the net. */
    private fun weights(t: Float): FloatArray {
        val t2 = t * t; val t3 = t2 * t
        return floatArrayOf((-t3 + 2 * t2 - t) / 2, (3 * t3 - 5 * t2 + 2) / 2, (-3 * t3 + 4 * t2 + t) / 2, (t3 - t2) / 2)
    }

    fun map(p: Vec2) = at((p.x - area.left) / area.width(), (p.y - area.top) / area.height())

    /** The same shape with another number of cells. */
    fun lattice(cols: Int, rows: Int): List<Vec2> = (0..rows).flatMap { r -> (0..cols).map { c -> at(c / cols.toFloat(), r / rows.toFloat()) } }

    /** Draws [piece], the pixels of the rectangle. */
    fun draw(canvas: Canvas, piece: Bitmap, paint: Paint?) {
        val nx = if (cols == 1) 24 else cols * 8
        val ny = if (rows == 1) 24 else rows * 8
        val verts = FloatArray((nx + 1) * (ny + 1) * 2)
        lattice(nx, ny).forEachIndexed { i, p -> verts[i * 2] = p.x; verts[i * 2 + 1] = p.y }
        canvas.drawBitmapMesh(piece, nx, ny, verts, 0, null, 0, paint)
    }

    companion object {
        fun flat(area: Rect, cols: Int, rows: Int, map: (Vec2) -> Vec2 = { it }): List<Vec2> =
            (0..rows).flatMap { r -> (0..cols).map { c -> map(Vec2(area.left + area.width() * c / cols.toFloat(), area.top + area.height() * r / rows.toFloat())) } }

        /** Bends the part of [source] in [area] (inside [selection], if there is one); the rest stays. */
        fun warp(source: Bitmap, selection: List<Vec2>, area: Rect, cols: Int, rows: Int, points: List<Vec2>): Bitmap {
            val out = checkNotNull(source.copy(Bitmap.Config.ARGB_8888, true))
            val r = Rect(area)
            if (!r.intersect(0, 0, source.width, source.height)) return out
            val w = r.width(); val h = r.height()
            val px = IntArray(w * h).also { source.getPixels(it, 0, w, r.left, r.top, w, h) }
            val stay = IntArray(w * h)
            if (selection.size >= 3) {
                val mask = SelectionMask.lasso(source.width, source.height, selection).selected
                for (i in px.indices) if (!mask[(r.top + i / w) * source.width + r.left + i % w]) { stay[i] = px[i]; px[i] = 0 }
            }
            out.setPixels(stay, 0, w, r.left, r.top, w, h)
            val piece = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { it.setPixels(px, 0, w, 0, 0, w, h) }
            MeshSurface(r, cols, rows, points).draw(Canvas(out), piece, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
            piece.recycle()
            return out
        }
    }
}
