package com.pashkite.artium.core.drawing.brush

import android.graphics.Bitmap
import com.pashkite.artium.core.drawing.layer.SparseRaster.Companion.SIDE

/** One command only. Tracks candidate undo tiles on a private, pixel-identical layer copy. */
class StrokeDamage internal constructor(internal val source: Bitmap, internal val target: Bitmap) {
    private val columns = (target.width - 1) / SIDE + 1
    private val marked = BooleanArray(columns * ((target.height - 1) / SIDE + 1))
    private var full = false

    internal fun include(bitmap: Bitmap, transformed: Boolean, x: Float, y: Float, radius: Float) {
        if (full) return
        if (target !== bitmap || transformed || !x.isFinite() || !y.isFinite() || !radius.isFinite() || radius < 0f) {
            full = true
            return
        }
        val right = (x + radius).toInt().coerceAtMost(target.width - 1) / SIDE
        val bottom = (y + radius).toInt().coerceAtMost(target.height - 1) / SIDE
        val left = (x - radius).toInt().coerceAtLeast(0) / SIDE
        val top = (y - radius).toInt().coerceAtLeast(0) / SIDE
        for (row in top..bottom) {
            for (col in left..right) marked[row * columns + col] = true
        }
    }

    internal fun mayChange(left: Int, top: Int): Boolean = full || marked[(top / SIDE) * columns + left / SIDE]
}
