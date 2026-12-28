package com.pashkite.artium.core.drawing.layer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import com.pashkite.artium.core.drawing.brush.StrokeRasterizer
import com.pashkite.artium.core.model.BrushType
import com.pashkite.artium.core.model.StrokeRecord
import kotlin.math.floor

/**
 * First end-to-end raster brush/viewport path on disk tiles. Uses the existing document-space
 * stamp generator, including grain, pressure, tilt and selection clipping. Sampling brushes and
 * custom tips require cross-tile access to their inputs and are deliberately rejected for now.
 * This path is not yet selected by Studio: normal editor and .artium remain unchanged.
 */
internal class SparseTileBrushEngine(private val store: SparseTileJournal) {
    data class LayerView(val id: Long, val opacity: Float = 1f)
    init { require(store.premultiplied) { "Brush rendering requires a premultiplied tile journal" } }

    /**
     * Render one stroke as a transaction, touching only tiles reached by actual stamps. The
     * discovery pass uses a tiny scratch canvas and the same generator as the rendering pass.
     * A stroke covering more than the per-transaction budget is refused atomically.
     */
    fun paint(layer: Long, stroke: StrokeRecord, seed: Long = 0L, alphaLock: Boolean = false): Int = synchronized(store) {
        require(layer >= 0)
        require(stroke.style.tip == null && stroke.style.brushType !in setOf(BrushType.SMUDGE, BrushType.OIL_STYLE)) {
            "Brush needs cross-tile sampling or custom tip support"
        }
        require(stroke.style.sizePx.isFinite() && stroke.style.sizePx <= 2048f)
        require(stroke.rawPoints.size <= 1_000_000 && stroke.renderedPoints.size <= 1_000_000)
        require(stroke.renderedPoints.all { it.x in -131072f..131072f && it.y in -131072f..131072f })
        require(stroke.rawPoints.all { it.x in -131072f..131072f && it.y in -131072f..131072f &&
            it.pressure.isFinite() && it.tilt.isFinite() && it.orientation.isFinite() })
        require(stroke.vectorWidths.all { it.isFinite() && it in 0f..4096f })
        require(stroke.clipPolygon.all { it.x.isFinite() && it.y.isFinite() })
        val side = SparseTileJournal.SIDE
        val keys = linkedSetOf<SparseTileJournal.Key>()
        val scratch = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        try {
            StrokeRasterizer.renderStroke(scratch, stroke, prngSeed = seed, alphaLock = alphaLock, onStampBounds = { x, y, radius ->
                require(x.isFinite() && y.isFinite() && radius.isFinite() && radius >= 0f)
                val left = floor(x - radius).toInt().coerceAtLeast(0)
                val top = floor(y - radius).toInt().coerceAtLeast(0)
                val right = floor(x + radius).toInt().coerceAtMost(store.width - 1)
                val bottom = floor(y + radius).toInt().coerceAtMost(store.height - 1)
                if (left <= right && top <= bottom) {
                    for (row in top / side..bottom / side) for (col in left / side..right / side) {
                        keys += SparseTileJournal.Key(layer, col, row)
                        require(keys.size <= SparseTileJournal.MAX_TRANSACTION_TILES) { "Stroke reaches too many tiles for one transaction" }
                    }
                }
            })
        } finally { scratch.recycle() }
        val edits = keys.mapNotNull { key ->
            val left = key.col * side
            val top = key.row * side
            val w = minOf(side, store.width - left)
            val h = minOf(side, store.height - top)
            // A two-pixel apron keeps native antialiasing/clipping away from the tile
            // seam; exact native premultiplication preserves subsequent stroke blending.
            val apronLeft = (left - 2).coerceAtLeast(0)
            val apronTop = (top - 2).coerceAtLeast(0)
            val apronW = (left + w + 2).coerceAtMost(store.width) - apronLeft
            val apronH = (top + h + 2).coerceAtMost(store.height) - apronTop
            val dx = left - apronLeft
            val dy = top - apronTop
            val previous = IntArray(apronW * apronH)
            store.readRegion(layer, apronLeft, apronTop, apronW, apronH, previous)
            val bitmap = Bitmap.createBitmap(apronW, apronH, Bitmap.Config.ARGB_8888)
            try {
                NativeRasterPixels.write(bitmap, previous)
                StrokeRasterizer.renderStroke(bitmap, stroke, prngSeed = seed, alphaLock = alphaLock,
                    transform = Matrix().apply { setTranslate(-apronLeft.toFloat(), -apronTop.toFloat()) })
                val pixels = IntArray(SparseTileJournal.PIXELS)
                NativeRasterPixels.read(bitmap, pixels, side, dx, dy, w, h)
                val changed = (0 until h).any { y -> (0 until w).any { x ->
                    previous[(y + dy) * apronW + x + dx] != pixels[y * side + x]
                } }
                if (changed) SparseTileJournal.Edit(key, pixels) else null
            } finally { bitmap.recycle() }
        }
        store.commit(edits)
        edits.size
    }

    /** Normal source-over composition of the visible rectangle, bottom to top. */
    fun viewport(left: Int, top: Int, w: Int, h: Int, layers: List<LayerView>, background: Int = 0): Bitmap =
        synchronized(store) {
            require(w in 1..store.width && h in 1..store.height && left in 0..store.width - w && top in 0..store.height - h)
            require(w <= 8192 && h <= 8192 && w.toLong() * h <= 4096L * 4096) { "Viewport exceeds temporary pixel budget" }
            require(layers.all { it.id >= 0 && it.opacity in 0f..1f })
            val result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            try {
                result.eraseColor(background)
                if (background == 0 && layers.size == 1 && layers.single().opacity == 1f) {
                    val pixels = IntArray(w * h)
                    store.readRegion(layers.single().id, left, top, w, h, pixels)
                    NativeRasterPixels.write(result, pixels)
                    return@synchronized result
                }
                val canvas = Canvas(result)
                val pixels = IntArray(w * h)
                val buffer = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                try {
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
                    for ((id, opacity) in layers) {
                        if (opacity == 0f) continue
                        store.readRegion(id, left, top, w, h, pixels)
                        NativeRasterPixels.write(buffer, pixels)
                        paint.alpha = (opacity * 255f + 0.5f).toInt()
                        canvas.drawBitmap(buffer, 0f, 0f, paint)
                    }
                } finally { buffer.recycle() }
                result
            } catch (t: Throwable) {
                result.recycle()
                throw t
            }
        }
}
