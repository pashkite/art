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
internal class SparseTileBrushEngine(private val store: SparseTileJournal,private val reuseWorkArrays:Boolean=true,private val directFullTile:Boolean=true,private val boundsOnlyDiscovery:Boolean=true,private val skipUnusedStampRng:Boolean=true) {
    data class LayerView(val id: Long, val opacity: Float = 1f)
    private companion object {
        const val MAX_STROKE_WORK_PIXELS = 6L * 1024 * 1024
        const val RETAINED_WORK_PIXELS=4*SparseTileJournal.PIXELS
    }
    // One exact-size workspace, confined to the store monitor. The renderer
    // still creates/recycles native Bitmap as before; no retained native handle.
    private class WorkArrays(val previous:IntArray,val after:IntArray) {
        var transfer:ByteArray?=null
        fun bytes(size:Int):ByteArray? {
            if(size>RETAINED_WORK_PIXELS*4) return null
            return transfer?.takeIf { it.size>=size } ?: ByteArray(size).also { transfer=it }
        }
    }
    private var workArrays:WorkArrays?=null
    private fun arrays(count:Int):WorkArrays {
        if(!reuseWorkArrays || count>RETAINED_WORK_PIXELS) return WorkArrays(IntArray(count),IntArray(count))
        return workArrays?.takeIf { it.previous.size==count }
            ?: WorkArrays(IntArray(count),IntArray(count)).also { workArrays=it }
    }
    init { require(store.premultiplied) { "Brush rendering requires a premultiplied tile journal" } }

    /**
     * Render one stroke as a transaction, touching only tiles reached by actual stamps. The
     * discovery pass enumerates the same generator footprints on a tiny scratch target without drawing.
     * A stroke covering more than the per-transaction budget is refused atomically.
     */
    fun paint(layer: Long, stroke: StrokeRecord, seed: Long = 0L, alphaLock: Boolean = false,operationId:java.util.UUID?=null,counterpart:MixedOrdering.Receipt?=null): Int = synchronized(store) {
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
            StrokeRasterizer.renderStroke(scratch, stroke, prngSeed = seed, alphaLock = alphaLock, boundsOnly=boundsOnlyDiscovery,skipUnusedStampRng=skipUnusedStampRng,onStampBounds = { x, y, radius ->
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
        if (keys.isEmpty()) return@synchronized 0
        // Render all affected tiles in one bounded, tile-aligned native surface. Rendering
        // each tile in isolation changes Skia's AA coverage near its clip boundary even
        // with an apron; a single stroke raster has no internal tile edges. The next
        // engine stage can stream longer strokes in stamp-coherent bands.
        val workLeft = keys.minOf { it.col } * side
        val workTop = keys.minOf { it.row } * side
        val workRight = minOf((keys.maxOf { it.col } + 1) * side, store.width)
        val workBottom = minOf((keys.maxOf { it.row } + 1) * side, store.height)
        val workW = workRight - workLeft
        val workH = workBottom - workTop
        require(workW.toLong() * workH <= MAX_STROKE_WORK_PIXELS) { "Stroke work region exceeds temporary pixel budget" }
        val workspace=arrays(workW*workH)
        val previous=workspace.previous
        store.readRegion(layer, workLeft, workTop, workW, workH, previous,fastFullTile=directFullTile)
        val bitmap = Bitmap.createBitmap(workW, workH, Bitmap.Config.ARGB_8888)
        val after=workspace.after
        try {
            val transfer=if(reuseWorkArrays && workspace===workArrays) workspace.bytes(bitmap.byteCount) else null
            NativeRasterPixels.write(bitmap, previous,scratchBytes=transfer)
            StrokeRasterizer.renderStroke(bitmap, stroke, prngSeed = seed, alphaLock = alphaLock,
                skipUnusedStampRng=skipUnusedStampRng,transform = if (workLeft == 0 && workTop == 0) null else Matrix().apply {
                    setTranslate(-workLeft.toFloat(), -workTop.toFloat())
                })
            NativeRasterPixels.read(bitmap, after, workW,scratchBytes=transfer)
        } finally { bitmap.recycle() }
        // A single complete tile already occupies a tightly packed workspace.
        // Commit synchronously borrows its array and publishes only detached
        // canonical data, so a redundant 256KiB copy is unnecessary.
        if(directFullTile && keys.size==1 && workW==side && workH==side) {
            if(previous.contentEquals(after)) return@synchronized 0
            store.commit(listOf(SparseTileJournal.Edit(keys.single(),after)),operationId,counterpart)
            return@synchronized 1
        }
        val edits = keys.mapNotNull { key ->
            val left = key.col * side
            val top = key.row * side
            val w = minOf(side, store.width - left)
            val h = minOf(side, store.height - top)
            val dx = left - workLeft
            val dy = top - workTop
            val changed = (0 until h).any { y -> (0 until w).any { x ->
                val i = (y + dy) * workW + x + dx
                previous[i] != after[i]
            } }
            if (!changed) null else {
                val pixels = IntArray(SparseTileJournal.PIXELS)
                for (y in 0 until h) {
                    val i = (y + dy) * workW + dx
                    after.copyInto(pixels, y * side, i, i + w)
                }
                SparseTileJournal.Edit(key, pixels)
            }
        }
        store.commit(edits,operationId,counterpart)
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
