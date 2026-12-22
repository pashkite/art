package com.pashkite.artium.core.drawing.layer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import com.pashkite.artium.core.model.LayerType
import kotlin.math.roundToInt

/**
 * Stroke-local, read-only composite of the layers under the pen. A miss reconstructs the tile
 * from the published bitmaps. Private software tiles are safe to overwrite after a synchronous
 * draw into the software preview. They are never handed to a view or used for document storage.
 */
internal class LiveBackdropTiles(private val width: Int, private val height: Int) {
    private val side = SparseRaster.SIDE
    private val tileWidth = minOf(side, width)
    private val tileHeight = minOf(side, height)
    private val cache = LinkedHashMap<TileKey, Bitmap>(16, 0.75f, true)
    private var sources = emptyList<Pair<Bitmap, Paint>>()
    private var background = 0
    val size get() = cache.size
    val bytes get() = cache.values.sumOf { it.allocationByteCount }

    fun supports(layer: DrawingLayer): Boolean =
        (layer.type == LayerType.RASTER || layer.type == LayerType.REFERENCE) &&
            !layer.props.clippingMask && !layer.props.hasLayerMask &&
            layer.rasterBitmap?.let { it.width == width && it.height == height } == true

    fun begin(lower: List<DrawingLayer>, groups: Map<String, DrawingLayer>, color: Int) {
        clear()
        background = color
        sources = lower.map { layer ->
            checkNotNull(layer.rasterBitmap) to Paint(Paint.ANTI_ALIAS_FLAG).apply {
                alpha = (LayerCompositor.effectiveOpacity(layer, groups) * 255f).roundToInt().coerceIn(0, 255)
                blendMode = LayerCompositor.toAndroidBlendMode(layer.props.blendMode)
            }
        }
    }

    fun clear() {
        sources = emptyList()
        // Private software buffers have no readers once the synchronous draw returns.
        cache.values.forEach { it.recycle() }
        cache.clear()
    }

    /** The caller clips the half-open document rectangle to the document bounds. */
    fun draw(target: Canvas, region: Rect, copy: Paint) {
        if (sources.isEmpty()) {
            val saved = target.save()
            target.clipRect(region)
            target.drawColor(background, android.graphics.PorterDuff.Mode.SRC)
            target.restoreToCount(saved)
            return
        }
        val src = Rect()
        val dst = Rect()
        for (row in region.top / side..(region.bottom - 1) / side) {
            for (col in region.left / side..(region.right - 1) / side) {
                val key = TileKey(col, row)
                val x = col * side
                val y = row * side
                val tile = cache[key] ?: render(x, y).also { cache[key] = it }
                dst.set(region)
                dst.intersect(x, y, x + tileWidth, y + tileHeight)
                src.set(dst)
                src.offset(-x, -y)
                target.drawBitmap(tile, src, dst, copy)
            }
        }
    }

    private fun render(x: Int, y: Int): Bitmap {
        // At most sixteen 256² ARGB tiles (4 MiB). Reuse the oldest slot on a long stroke.
        val tile = if (cache.size < 16) {
            Bitmap.createBitmap(tileWidth, tileHeight, Bitmap.Config.ARGB_8888)
        } else {
            val oldest = cache.entries.iterator()
            oldest.next().value.also { oldest.remove() }
        }
        tile.eraseColor(background)
        val canvas = Canvas(tile)
        canvas.translate(-x.toFloat(), -y.toFloat())
        for ((source, paint) in sources) canvas.drawBitmap(source, 0f, 0f, paint)
        return tile
    }
}
