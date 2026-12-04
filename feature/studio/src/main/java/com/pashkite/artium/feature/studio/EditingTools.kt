package com.pashkite.artium.feature.studio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import com.pashkite.artium.core.drawing.layer.DrawingLayer
import com.pashkite.artium.core.drawing.layer.LayerCompositor
import com.pashkite.artium.core.drawing.tools.SelectionMask
import com.pashkite.artium.core.model.Matrix2D
import com.pashkite.artium.core.model.Vec2
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

enum class ShapeKind(val labelKo: String) {
    LINE("직선"),
    RECTANGLE("사각형"),
    ELLIPSE("타원"),
}

object ShapeGeometry {
    /** Outline points (document coordinates) of a shape dragged from [a] to [b]; closed shapes repeat the first point. */
    fun outline(kind: ShapeKind, a: Vec2, b: Vec2): List<Vec2> = when (kind) {
        ShapeKind.LINE -> if (abs(a.x - b.x) + abs(a.y - b.y) < 1f) emptyList() else listOf(a, b)
        ShapeKind.RECTANGLE -> {
            if (abs(a.x - b.x) < 1f || abs(a.y - b.y) < 1f) {
                emptyList()
            } else {
                listOf(Vec2(a.x, a.y), Vec2(b.x, a.y), Vec2(b.x, b.y), Vec2(a.x, b.y), Vec2(a.x, a.y))
            }
        }
        ShapeKind.ELLIPSE -> {
            val cx = (a.x + b.x) / 2f
            val cy = (a.y + b.y) / 2f
            val rx = abs(b.x - a.x) / 2f
            val ry = abs(b.y - a.y) / 2f
            if (rx < 0.5f || ry < 0.5f) {
                emptyList()
            } else {
                val n = 72
                (0..n).map { i ->
                    val t = 2.0 * PI * i / n
                    Vec2(cx + rx * cos(t).toFloat(), cy + ry * sin(t).toFloat())
                }
            }
        }
    }
}

/**
 * Move / scale / rotate / flip of the active layer (or of its selection), previewed live and applied
 * as one TransformSelection command. The transform is about [pivot] (the selection's centre).
 */
data class TransformSession(
    val layerId: String,
    val selection: List<Vec2>,
    val pivot: Vec2,
    /** Everything except the pixels being moved. */
    val baseComposite: Bitmap,
    /** The pixels being moved, canvas-sized, drawn through [matrix] in the preview. */
    val floating: Bitmap,
    val floatingAlpha: Float = 1f,
    val translateX: Float = 0f,
    val translateY: Float = 0f,
    val scale: Float = 1f,
    val rotationDeg: Float = 0f,
    val flipH: Boolean = false,
    val flipV: Boolean = false,
) {
    val isIdentity: Boolean
        get() = translateX == 0f && translateY == 0f && scale == 1f && rotationDeg == 0f && !flipH && !flipV

    /** Row-major 3x3: document point before -> after. */
    fun matrixValues(): FloatArray {
        val r = Math.toRadians(rotationDeg.toDouble())
        val c = cos(r).toFloat()
        val s = sin(r).toFloat()
        val sx = scale * (if (flipH) -1f else 1f)
        val sy = scale * (if (flipV) -1f else 1f)
        val a = c * sx
        val b = -s * sy
        val d = s * sx
        val e = c * sy
        val tx = pivot.x + translateX - (a * pivot.x + b * pivot.y)
        val ty = pivot.y + translateY - (d * pivot.x + e * pivot.y)
        return floatArrayOf(a, b, tx, d, e, ty, 0f, 0f, 1f)
    }

    fun matrix(): Matrix2D = Matrix2D(matrixValues().toList())

    fun mapPoint(p: Vec2): Vec2 {
        val m = matrixValues()
        return Vec2(m[0] * p.x + m[1] * p.y + m[2], m[3] * p.x + m[4] * p.y + m[5])
    }
}

object TransformPreviewBuilder {
    /**
     * Splits the layer being transformed: returns (composite of the document without the moving
     * pixels, canvas-sized bitmap holding only the moving pixels).
     */
    fun build(widthPx: Int, heightPx: Int, layers: List<DrawingLayer>, layerId: String, selection: List<Vec2>): Pair<Bitmap, Bitmap> {
        val layer = layers.first { it.id == layerId }
        val src = layer.rasterBitmap!!
        val w = src.width
        val h = src.height
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)
        val moving = IntArray(w * h)
        val staying = IntArray(w * h)
        if (selection.size >= 3) {
            val mask = SelectionMask.lasso(w, h, selection)
            for (i in pixels.indices) if (mask.selected[i]) moving[i] = pixels[i] else staying[i] = pixels[i]
        } else {
            pixels.copyInto(moving)
        }
        val floating = Bitmap.createBitmap(moving, w, h, Bitmap.Config.ARGB_8888)
        val rest = Bitmap.createBitmap(staying, w, h, Bitmap.Config.ARGB_8888)
        val base = LayerCompositor.composite(
            widthPx = widthPx,
            heightPx = heightPx,
            layers = layers.map { if (it.id == layerId) it.copy(rasterBitmap = rest) else it },
        )
        rest.recycle()
        return base to floating
    }
}

object ImageImport {
    /** Decodes a picture, scaled down so its longer side is at most [maxSide] px (never enlarged). */
    fun decodeScaled(context: Context, uri: Uri, maxSide: Int): Bitmap {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val w = info.size.width
            val h = info.size.height
            val longer = max(w, h)
            if (longer > maxSide) {
                val s = maxSide.toFloat() / longer
                decoder.setTargetSize(max(1, (w * s).toInt()), max(1, (h * s).toInt()))
            }
        }
    }
}

/** Smallest axis-aligned rectangle containing [points] (document coordinates). */
internal fun boundsOf(points: List<Vec2>): FloatArray = floatArrayOf(
    points.minOf { it.x },
    points.minOf { it.y },
    points.maxOf { it.x },
    points.maxOf { it.y },
)

internal fun clampToCanvas(v: Float, size: Int) = min(max(v, 0f), size.toFloat())
