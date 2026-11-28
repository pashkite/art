package com.pashkite.artium.core.drawing.tools

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import com.pashkite.artium.core.drawing.brush.ColorMixer
import com.pashkite.artium.core.model.Matrix2D
import com.pashkite.artium.core.model.RectFModel
import com.pashkite.artium.core.model.Vec2
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Pixel-level selection mask supporting Rect, Ellipse, Lasso, Magic Wand, invert, and clear.
 */
class SelectionMask(
    val widthPx: Int,
    val heightPx: Int,
    val selected: BooleanArray = BooleanArray(widthPx * heightPx),
) {
    fun selectedCount(): Int = selected.count { it }

    fun isEmpty(): Boolean = selected.none { it }

    fun invert(): SelectionMask = SelectionMask(widthPx, heightPx, BooleanArray(selected.size) { !selected[it] })

    companion object {
        fun rectangle(w: Int, h: Int, rect: RectFModel): SelectionMask {
            val mask = BooleanArray(w * h)
            val x0 = rect.left.roundToInt().coerceIn(0, w)
            val x1 = rect.right.roundToInt().coerceIn(0, w)
            val y0 = rect.top.roundToInt().coerceIn(0, h)
            val y1 = rect.bottom.roundToInt().coerceIn(0, h)
            for (y in y0 until y1) {
                val row = y * w
                for (x in x0 until x1) mask[row + x] = true
            }
            return SelectionMask(w, h, mask)
        }

        fun ellipse(w: Int, h: Int, rect: RectFModel): SelectionMask {
            val mask = BooleanArray(w * h)
            val cx = (rect.left + rect.right) * 0.5f
            val cy = (rect.top + rect.bottom) * 0.5f
            val rx = max(1f, rect.width * 0.5f)
            val ry = max(1f, rect.height * 0.5f)
            for (y in 0 until h) {
                val dy = (y - cy) / ry
                val dy2 = dy * dy
                if (dy2 > 1f) continue
                val row = y * w
                for (x in 0 until w) {
                    val dx = (x - cx) / rx
                    if (dx * dx + dy2 <= 1f) mask[row + x] = true
                }
            }
            return SelectionMask(w, h, mask)
        }

        fun lasso(w: Int, h: Int, polygon: List<Vec2>): SelectionMask {
            val mask = BooleanArray(w * h)
            if (polygon.size < 3) return SelectionMask(w, h, mask)
            val minY = polygon.minOf { it.y }.roundToInt().coerceIn(0, h - 1)
            val maxY = polygon.maxOf { it.y }.roundToInt().coerceIn(0, h - 1)
            for (y in minY..maxY) {
                val nodes = mutableListOf<Float>()
                var j = polygon.lastIndex
                for (i in polygon.indices) {
                    val yi = polygon[i].y
                    val yj = polygon[j].y
                    if ((yi < y && yj >= y) || (yj < y && yi >= y)) {
                        nodes += polygon[i].x + (y - yi) / (yj - yi) * (polygon[j].x - polygon[i].x)
                    }
                    j = i
                }
                nodes.sort()
                val row = y * w
                var idx = 0
                while (idx + 1 < nodes.size) {
                    val x0 = nodes[idx].roundToInt().coerceIn(0, w - 1)
                    val x1 = nodes[idx + 1].roundToInt().coerceIn(0, w - 1)
                    for (x in x0..x1) mask[row + x] = true
                    idx += 2
                }
            }
            return SelectionMask(w, h, mask)
        }

        fun magicWand(bitmap: Bitmap, seed: Vec2, tolerance: Int = 24): SelectionMask {
            val w = bitmap.width
            val h = bitmap.height
            val sx = seed.x.roundToInt()
            val sy = seed.y.roundToInt()
            val mask = BooleanArray(w * h)
            if (sx !in 0 until w || sy !in 0 until h) return SelectionMask(w, h, mask)
            val pixels = IntArray(w * h)
            bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
            val seedColor = pixels[sy * w + sx]
            val tol = tolerance.coerceIn(0, 255)
            val stack = IntArray(w * h * 2)
            var sp = 0
            stack[sp++] = sx
            stack[sp++] = sy
            mask[sy * w + sx] = true
            while (sp > 0) {
                val cy = stack[--sp]
                val cx = stack[--sp]
                val neighbors = arrayOf(cx - 1 to cy, cx + 1 to cy, cx to cy - 1, cx to cy + 1)
                for ((nx, ny) in neighbors) {
                    if (nx !in 0 until w || ny !in 0 until h) continue
                    val idx = ny * w + nx
                    if (mask[idx]) continue
                    val c = pixels[idx]
                    val match = abs(Color.alpha(c) - Color.alpha(seedColor)) <= tol &&
                        abs(Color.red(c) - Color.red(seedColor)) <= tol &&
                        abs(Color.green(c) - Color.green(seedColor)) <= tol &&
                        abs(Color.blue(c) - Color.blue(seedColor)) <= tol
                    if (match) {
                        mask[idx] = true
                        stack[sp++] = nx
                        stack[sp++] = ny
                    }
                }
            }
            return SelectionMask(w, h, mask)
        }
    }
}

/**
 * Transform, Crop/Resize, Basic Push Liquify, Mesh Warp, and Non-Destructive HSB/Levels Color Adjust.
 */
object TransformAndDeformEngine {

    fun transformBitmap(source: Bitmap, matrix2D: Matrix2D, selection: SelectionMask? = null): Bitmap {
        val w = source.width
        val h = source.height
        val androidMatrix = Matrix().apply { setValues(matrix2D.values.toFloatArray()) }
        val result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)

        if (selection == null || selection.isEmpty()) {
            canvas.drawBitmap(source, androidMatrix, null)
            return result
        }

        // Preserve unselected pixels on base, transform only selected pixels
        val srcPixels = IntArray(w * h)
        source.getPixels(srcPixels, 0, w, 0, 0, w, h)
        val unselected = IntArray(w * h)
        val selectedOnly = IntArray(w * h)
        for (i in 0 until w * h) {
            if (selection.selected[i]) {
                selectedOnly[i] = srcPixels[i]
            } else {
                unselected[i] = srcPixels[i]
            }
        }
        val baseBmp = Bitmap.createBitmap(unselected, w, h, Bitmap.Config.ARGB_8888)
        val selBmp = Bitmap.createBitmap(selectedOnly, w, h, Bitmap.Config.ARGB_8888)
        canvas.drawBitmap(baseBmp, 0f, 0f, null)
        canvas.drawBitmap(selBmp, androidMatrix, null)
        baseBmp.recycle()
        selBmp.recycle()
        return result
    }

    fun cropBitmap(source: Bitmap, bounds: RectFModel): Bitmap {
        val left = bounds.left.roundToInt().coerceIn(0, source.width - 1)
        val top = bounds.top.roundToInt().coerceIn(0, source.height - 1)
        val right = bounds.right.roundToInt().coerceIn(left + 1, source.width)
        val bottom = bounds.bottom.roundToInt().coerceIn(top + 1, source.height)
        return Bitmap.createBitmap(source, left, top, right - left, bottom - top)
    }

    fun resizeBitmap(source: Bitmap, newWidth: Int, newHeight: Int): Bitmap =
        Bitmap.createScaledBitmap(source, max(1, newWidth), max(1, newHeight), true)

    /**
     * Basic Push Liquify displacement along [points] with radial smooth falloff.
     */
    fun applyLiquifyPush(
        source: Bitmap,
        points: List<Vec2>,
        radiusPx: Float,
        strength: Float,
    ): Bitmap {
        if (points.size < 2 || radiusPx <= 1f || strength <= 0f) {
            return source.copy(Bitmap.Config.ARGB_8888, true)
        }
        val w = source.width
        val h = source.height
        val s = strength.coerceIn(0.01f, 1.0f)
        var current = IntArray(w * h)
        source.getPixels(current, 0, w, 0, 0, w, h)

        for (i in 0 until points.lastIndex) {
            val from = points[i]
            val to = points[i + 1]
            val dx = to.x - from.x
            val dy = to.y - from.y
            if (hypot(dx, dy) < 0.1f) continue

            val next = current.copyOf()
            val x0 = (from.x - radiusPx).roundToInt().coerceIn(0, w - 1)
            val x1 = (from.x + radiusPx).roundToInt().coerceIn(0, w - 1)
            val y0 = (from.y - radiusPx).roundToInt().coerceIn(0, h - 1)
            val y1 = (from.y + radiusPx).roundToInt().coerceIn(0, h - 1)
            val r2 = radiusPx * radiusPx

            for (y in y0..y1) {
                for (x in x0..x1) {
                    val rx = x - from.x
                    val ry = y - from.y
                    val dist2 = rx * rx + ry * ry
                    if (dist2 >= r2) continue
                    val falloff = (1f - dist2 / r2)
                    val weight = falloff * falloff * s
                    val srcX = (x - dx * weight).roundToInt().coerceIn(0, w - 1)
                    val srcY = (y - dy * weight).roundToInt().coerceIn(0, h - 1)
                    next[y * w + x] = current[srcY * w + srcX]
                }
            }
            current = next
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(current, 0, w, 0, 0, w, h)
        return out
    }

    /**
     * Bilinear grid Mesh Warp using a (gridCols+1) x (gridRows+1) control point lattice.
     */
    fun applyMeshWarp(
        source: Bitmap,
        gridCols: Int,
        gridRows: Int,
        controlPoints: List<Vec2>,
    ): Bitmap {
        val expectedCount = (gridCols + 1) * (gridRows + 1)
        if (gridCols <= 0 || gridRows <= 0 || controlPoints.size != expectedCount) {
            return source.copy(Bitmap.Config.ARGB_8888, true)
        }
        val verts = FloatArray(expectedCount * 2)
        for (i in 0 until expectedCount) {
            verts[i * 2] = controlPoints[i].x
            verts[i * 2 + 1] = controlPoints[i].y
        }
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawBitmapMesh(source, gridCols, gridRows, verts, 0, null, 0, null)
        return out
    }

    /**
     * Non-destructive HSB shift and Levels (black/mid/white) adjustment.
     */
    fun applyColorAdjust(
        source: Bitmap,
        hueDelta: Float,
        saturationDelta: Float,
        brightnessDelta: Float,
        levelsBlack: Float = 0f,
        levelsMid: Float = 0.5f,
        levelsWhite: Float = 1f,
        selection: SelectionMask? = null,
    ): Bitmap {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        val black = levelsBlack.coerceIn(0f, 0.95f)
        val white = levelsWhite.coerceIn(black + 0.05f, 1f)
        val gamma = (1f / (levelsMid.coerceIn(0.1f, 0.9f) * 2f)).coerceIn(0.2f, 5f)

        fun adjustChannel(c: Int): Int {
            val norm = c / 255f
            val leveled = ((norm - black) / (white - black)).coerceIn(0f, 1f).pow(gamma)
            return (leveled * 255f).roundToInt().coerceIn(0, 255)
        }

        for (i in 0 until w * h) {
            if (selection != null && !selection.isEmpty() && !selection.selected[i]) continue
            val p = pixels[i]
            val a = Color.alpha(p)
            if (a == 0) continue

            val hsv = ColorMixer.argbToHsv(p.toLong() and 0xFFFFFFFFL)
            val nh = (hsv[0] + hueDelta + 360f) % 360f
            val ns = (hsv[1] + saturationDelta).coerceIn(0f, 1f)
            val nv = (hsv[2] + brightnessDelta).coerceIn(0f, 1f)
            val shifted = ColorMixer.hsvToArgb(nh, ns, nv, a / 255f).toInt()

            val r = adjustChannel(Color.red(shifted))
            val g = adjustChannel(Color.green(shifted))
            val b = adjustChannel(Color.blue(shifted))
            pixels[i] = Color.argb(a, r, g, b)
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }
}
