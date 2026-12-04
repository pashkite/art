package com.pashkite.artium.core.drawing.tools

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Shader
import com.pashkite.artium.core.model.LayerFilterType
import com.pashkite.artium.core.model.Matrix2D
import com.pashkite.artium.core.model.Vec2
import java.io.ByteArrayOutputStream
import java.util.Base64
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Layer-level image operations used by document commands: filters, gradient fill, picture
 * placement. Every function returns a NEW bitmap and leaves its input untouched (published layer
 * bitmaps are never drawn on again; see DrawingEngineController.execute).
 */
object LayerFilters {

    fun applyFilter(
        source: Bitmap,
        filter: LayerFilterType,
        amount: Float,
        selectionPolygon: List<Vec2> = emptyList(),
        seed: Long = 0L,
    ): Bitmap {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val out = when (filter) {
            LayerFilterType.GAUSSIAN_BLUR -> gaussianBlur(src, w, h, amount.coerceIn(0.5f, 64f))
            LayerFilterType.SHARPEN -> sharpen(src, w, h, amount.coerceIn(0f, 4f))
            LayerFilterType.NOISE -> noise(src, amount.coerceIn(0f, 1f), seed)
            LayerFilterType.MOSAIC -> mosaic(src, w, h, amount.roundToInt().coerceIn(2, 256))
            LayerFilterType.GRAYSCALE -> IntArray(src.size) { i ->
                val c = src[i]
                val l = luma(c)
                (c and 0xFF000000.toInt()) or (l shl 16) or (l shl 8) or l
            }
            LayerFilterType.INVERT -> IntArray(src.size) { i -> src[i] xor 0x00FFFFFF }
            LayerFilterType.CLEAR -> IntArray(src.size)
        }
        if (selectionPolygon.size >= 3) {
            val mask = SelectionMask.lasso(w, h, selectionPolygon)
            for (i in out.indices) if (!mask.selected[i]) out[i] = src[i]
        }
        val result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        result.setPixels(out, 0, w, 0, 0, w, h)
        return result
    }

    private fun luma(c: Int): Int {
        val r = (c shr 16) and 0xFF
        val g = (c shr 8) and 0xFF
        val b = c and 0xFF
        return ((r * 299 + g * 587 + b * 114) / 1000).coerceIn(0, 255)
    }

    /**
     * Gaussian blur approximated by three box blurs, done on premultiplied colour so transparent
     * pixels do not bleed dark fringes into the edges.
     */
    private fun gaussianBlur(src: IntArray, w: Int, h: Int, sigma: Float): IntArray {
        val n = src.size
        val a = FloatArray(n)
        val r = FloatArray(n)
        val g = FloatArray(n)
        val b = FloatArray(n)
        for (i in 0 until n) {
            val c = src[i]
            val al = ((c ushr 24) and 0xFF) / 255f
            a[i] = al
            r[i] = ((c shr 16) and 0xFF) * al
            g[i] = ((c shr 8) and 0xFF) * al
            b[i] = (c and 0xFF) * al
        }
        // Box sizes for 3 passes approximating a gaussian of the given sigma.
        val ideal = kotlin.math.sqrt(12f * sigma * sigma / 3f + 1f)
        var wl = ideal.toInt()
        if (wl % 2 == 0) wl--
        val wu = wl + 2
        val m = ((12f * sigma * sigma - 3 * wl * wl - 12 * wl - 9) / (-4f * wl - 4)).roundToInt()
        val tmp = FloatArray(n)
        for (pass in 0 until 3) {
            val radius = ((if (pass < m) wl else wu) - 1) / 2
            if (radius <= 0) continue
            for (ch in arrayOf(a, r, g, b)) {
                boxH(ch, tmp, w, h, radius)
                boxV(tmp, ch, w, h, radius)
            }
        }
        return IntArray(n) { i ->
            val al = a[i]
            if (al <= 1e-4f) {
                0
            } else {
                val ai = (al * 255f).roundToInt().coerceIn(0, 255)
                val ri = (r[i] / al).roundToInt().coerceIn(0, 255)
                val gi = (g[i] / al).roundToInt().coerceIn(0, 255)
                val bi = (b[i] / al).roundToInt().coerceIn(0, 255)
                (ai shl 24) or (ri shl 16) or (gi shl 8) or bi
            }
        }
    }

    /** Horizontal running-sum box blur with edge clamping. */
    private fun boxH(src: FloatArray, dst: FloatArray, w: Int, h: Int, radius: Int) {
        val span = 2 * radius + 1
        for (y in 0 until h) {
            val row = y * w
            var acc = 0f
            for (k in -radius..radius) acc += src[row + k.coerceIn(0, w - 1)]
            for (x in 0 until w) {
                dst[row + x] = acc / span
                acc += src[row + (x + radius + 1).coerceAtMost(w - 1)] - src[row + (x - radius).coerceAtLeast(0)]
            }
        }
    }

    private fun boxV(src: FloatArray, dst: FloatArray, w: Int, h: Int, radius: Int) {
        val span = 2 * radius + 1
        for (x in 0 until w) {
            var acc = 0f
            for (k in -radius..radius) acc += src[k.coerceIn(0, h - 1) * w + x]
            for (y in 0 until h) {
                dst[y * w + x] = acc / span
                acc += src[(y + radius + 1).coerceAtMost(h - 1) * w + x] - src[(y - radius).coerceAtLeast(0) * w + x]
            }
        }
    }

    /** Unsharp mask: colour + amount x (colour - blurred colour); alpha is kept. */
    private fun sharpen(src: IntArray, w: Int, h: Int, amount: Float): IntArray {
        val blurred = gaussianBlur(src, w, h, 1.2f)
        return IntArray(src.size) { i ->
            val c = src[i]
            val alpha = c ushr 24
            if (alpha == 0) {
                c
            } else {
                val bl = blurred[i]
                fun ch(shift: Int): Int {
                    val o = (c shr shift) and 0xFF
                    val v = (bl shr shift) and 0xFF
                    return (o + amount * (o - v)).roundToInt().coerceIn(0, 255)
                }
                (alpha shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
            }
        }
    }

    private fun noise(src: IntArray, amount: Float, seed: Long): IntArray {
        val rng = Random(seed)
        val spread = amount * 96f
        return IntArray(src.size) { i ->
            val c = src[i]
            val alpha = c ushr 24
            if (alpha == 0) {
                c
            } else {
                val d = ((rng.nextFloat() * 2f - 1f) * spread).roundToInt()
                fun ch(shift: Int) = (((c shr shift) and 0xFF) + d).coerceIn(0, 255)
                (alpha shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
            }
        }
    }

    /** Pixelate: each cell takes its average (premultiplied) colour. */
    private fun mosaic(src: IntArray, w: Int, h: Int, cell: Int): IntArray {
        val out = IntArray(src.size)
        var cy = 0
        while (cy < h) {
            var cx = 0
            while (cx < w) {
                val x1 = minOf(w, cx + cell)
                val y1 = minOf(h, cy + cell)
                var sa = 0f; var sr = 0f; var sg = 0f; var sb = 0f
                var count = 0
                for (y in cy until y1) for (x in cx until x1) {
                    val c = src[y * w + x]
                    val al = (c ushr 24) / 255f
                    sa += al
                    sr += ((c shr 16) and 0xFF) * al
                    sg += ((c shr 8) and 0xFF) * al
                    sb += (c and 0xFF) * al
                    count++
                }
                val c = if (sa <= 1e-4f) {
                    0
                } else {
                    val ai = (sa / count * 255f).roundToInt().coerceIn(0, 255)
                    ((ai shl 24) or ((sr / sa).roundToInt().coerceIn(0, 255) shl 16) or
                        ((sg / sa).roundToInt().coerceIn(0, 255) shl 8) or (sb / sa).roundToInt().coerceIn(0, 255))
                }
                for (y in cy until y1) for (x in cx until x1) out[y * w + x] = c
                cx += cell
            }
            cy += cell
        }
        return out
    }

    /**
     * Paints a two-colour gradient over [source]. With [alphaLock] only existing pixels are coloured.
     * A lasso [selectionPolygon] limits the area.
     */
    fun gradientFill(
        source: Bitmap,
        start: Vec2,
        end: Vec2,
        startColorArgb: Long,
        endColorArgb: Long,
        radial: Boolean,
        alphaLock: Boolean,
        selectionPolygon: List<Vec2> = emptyList(),
    ): Bitmap {
        val out = source.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val c0 = startColorArgb.toInt()
        val c1 = endColorArgb.toInt()
        val shader: Shader = if (radial) {
            RadialGradient(start.x, start.y, max(1f, hypot(end.x - start.x, end.y - start.y)), c0, c1, Shader.TileMode.CLAMP)
        } else {
            val ex = if (end.x == start.x && end.y == start.y) start.x + 1f else end.x
            LinearGradient(start.x, start.y, ex, end.y, c0, c1, Shader.TileMode.CLAMP)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.shader = shader
            if (alphaLock) xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
        }
        if (selectionPolygon.size >= 3) {
            val path = Path().apply {
                moveTo(selectionPolygon[0].x, selectionPolygon[0].y)
                for (i in 1 until selectionPolygon.size) lineTo(selectionPolygon[i].x, selectionPolygon[i].y)
                close()
            }
            canvas.clipPath(path)
        }
        canvas.drawRect(0f, 0f, out.width.toFloat(), out.height.toFloat(), paint)
        return out
    }

    /** New canvas-sized bitmap with the decoded picture drawn through [matrix]. */
    fun placeImage(pngBase64: String, matrix: Matrix2D, canvasWidthPx: Int, canvasHeightPx: Int): Bitmap {
        val out = Bitmap.createBitmap(canvasWidthPx, canvasHeightPx, Bitmap.Config.ARGB_8888)
        val bytes = Base64.getDecoder().decode(pngBase64)
        val picture = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return out
        try {
            val m = Matrix().apply { setValues(matrix.values.toFloatArray()) }
            Canvas(out).drawBitmap(picture, m, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        } finally {
            picture.recycle()
        }
        return out
    }

    /** PNG bytes of [bitmap] as Base64, for [com.pashkite.artium.core.model.DocumentCommand.PlaceImage]. */
    fun encodePngBase64(bitmap: Bitmap): String {
        val bos = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, bos)
        return Base64.getEncoder().encodeToString(bos.toByteArray())
    }

    /** Matrix that scales a picture to fit inside the canvas (never enlarged) and centres it. */
    fun fitMatrix(pictureW: Int, pictureH: Int, canvasW: Int, canvasH: Int): Matrix2D {
        val s = minOf(1f, canvasW.toFloat() / pictureW, canvasH.toFloat() / pictureH)
        val tx = (canvasW - pictureW * s) / 2f
        val ty = (canvasH - pictureH * s) / 2f
        return Matrix2D(listOf(s, 0f, tx, 0f, s, ty, 0f, 0f, 1f))
    }
}
