package com.pashkite.artium.core.drawing.tools

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import com.pashkite.artium.core.model.Vec2
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Smart flood fill & lasso fill engine supporting:
 * - Reference layer / active layer / visible composite boundary sampling
 * - Color tolerance (0..255)
 * - Morphological gap closing (`gapClosePx`) to seal small lineart gaps before flooding
 * - Region expansion (`expandPx`) to tuck fill slightly beneath anti-aliased lineart
 * - Lasso polygon fill
 */
object SmartFillEngine {

    /**
     * Flood-fills [targetBitmap] starting at [seed] using [referenceBitmap] as the boundary map.
     * Returns the number of filled pixels.
     */
    fun floodFill(
        targetBitmap: Bitmap,
        referenceBitmap: Bitmap,
        seed: Vec2,
        fillColorArgb: Long,
        tolerance: Int = 24,
        gapClosePx: Int = 0,
        expandPx: Int = 0,
        alphaLock: Boolean = false,
    ): Int {
        val w = targetBitmap.width
        val h = targetBitmap.height
        val sx = seed.x.roundToInt()
        val sy = seed.y.roundToInt()
        if (sx !in 0 until w || sy !in 0 until h) return 0

        val refPixels = IntArray(w * h)
        referenceBitmap.getPixels(refPixels, 0, w, 0, 0, w, h)
        val seedColor = refPixels[sy * w + sx]

        // 1. Build barrier mask: true where pixel differs from seedColor beyond tolerance
        val tol = tolerance.coerceIn(0, 255)
        var barrier = BooleanArray(w * h) { idx ->
            !colorsWithinTolerance(refPixels[idx], seedColor, tol)
        }

        // 2. Apply morphological dilation to barriers when gapClosePx > 0
        val gapRadius = gapClosePx.coerceIn(0, 12)
        if (gapRadius > 0) {
            barrier = dilateMask(barrier, w, h, gapRadius)
            // Ensure seed point itself is not blocked unless it was originally on a barrier
            if (colorsWithinTolerance(refPixels[sy * w + sx], seedColor, tol)) {
                barrier[sy * w + sx] = false
            }
        }

        if (barrier[sy * w + sx]) return 0

        // 3. Iterative scanline flood fill (no recursion stack overflow)
        val filled = BooleanArray(w * h)
        val stack = IntArray(w * h * 2)
        var sp = 0
        stack[sp++] = sx
        stack[sp++] = sy
        filled[sy * w + sx] = true

        while (sp > 0) {
            val cy = stack[--sp]
            val cx = stack[--sp]
            val rowOffset = cy * w

            var lx = cx
            while (lx > 0 && !filled[rowOffset + lx - 1] && !barrier[rowOffset + lx - 1]) {
                lx--
                filled[rowOffset + lx] = true
            }
            var rx = cx
            while (rx + 1 < w && !filled[rowOffset + rx + 1] && !barrier[rowOffset + rx + 1]) {
                rx++
                filled[rowOffset + rx] = true
            }

            for (ny in listOf(cy - 1, cy + 1)) {
                if (ny !in 0 until h) continue
                val nRow = ny * w
                var inSpan = false
                for (x in lx..rx) {
                    val idx = nRow + x
                    if (!filled[idx] && !barrier[idx]) {
                        if (!inSpan) {
                            filled[idx] = true
                            stack[sp++] = x
                            stack[sp++] = ny
                            inSpan = true
                        }
                    } else {
                        inSpan = false
                    }
                }
            }
        }

        // 4. Optional fill expansion under lineart (1..6px)
        val expandRadius = expandPx.coerceIn(0, 6)
        val finalMask = if (expandRadius > 0) dilateMask(filled, w, h, expandRadius) else filled

        // 5. Commit pixels into targetBitmap (respecting alphaLock)
        val targetPixels = IntArray(w * h)
        targetBitmap.getPixels(targetPixels, 0, w, 0, 0, w, h)
        val fillInt = fillColorArgb.toInt()
        var count = 0
        for (i in 0 until w * h) {
            if (!finalMask[i]) continue
            if (alphaLock && (targetPixels[i] ushr 24) == 0) continue
            targetPixels[i] = fillInt
            count++
        }
        targetBitmap.setPixels(targetPixels, 0, w, 0, 0, w, h)
        return count
    }

    /**
     * Fills an arbitrary lasso polygon on [targetBitmap].
     */
    fun lassoFill(
        targetBitmap: Bitmap,
        polygon: List<Vec2>,
        fillColorArgb: Long,
        alphaLock: Boolean = false,
    ): Boolean {
        if (polygon.size < 3) return false
        val path = Path().apply {
            moveTo(polygon[0].x, polygon[0].y)
            for (i in 1 until polygon.size) {
                lineTo(polygon[i].x, polygon[i].y)
            }
            close()
        }
        val canvas = Canvas(targetBitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = fillColorArgb.toInt()
            if (alphaLock) {
                xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC_ATOP)
            }
        }
        canvas.drawPath(path, paint)
        return true
    }

    private fun colorsWithinTolerance(a: Int, b: Int, tolerance: Int): Boolean {
        return abs(Color.alpha(a) - Color.alpha(b)) <= tolerance &&
            abs(Color.red(a) - Color.red(b)) <= tolerance &&
            abs(Color.green(a) - Color.green(b)) <= tolerance &&
            abs(Color.blue(a) - Color.blue(b)) <= tolerance
    }

    private fun dilateMask(src: BooleanArray, w: Int, h: Int, radius: Int): BooleanArray {
        val temp = BooleanArray(w * h)
        // Horizontal pass
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                if (!src[row + x]) continue
                val x0 = max(0, x - radius)
                val x1 = min(w - 1, x + radius)
                for (nx in x0..x1) temp[row + nx] = true
            }
        }
        // Vertical pass
        val out = BooleanArray(w * h)
        for (y in 0 until h) {
            val row = y * w
            val y0 = max(0, y - radius)
            val y1 = min(h - 1, y + radius)
            for (x in 0 until w) {
                if (!temp[row + x]) continue
                for (ny in y0..y1) out[ny * w + x] = true
            }
        }
        return out
    }
}
