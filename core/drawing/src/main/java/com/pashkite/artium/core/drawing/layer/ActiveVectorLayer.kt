package com.pashkite.artium.core.drawing.layer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import com.pashkite.artium.core.drawing.brush.StrokeDamage
import com.pashkite.artium.core.drawing.brush.StrokeRasterizer
import com.pashkite.artium.core.drawing.vector.VectorStrokeList
import com.pashkite.artium.core.model.BrushType
import com.pashkite.artium.core.model.StrokeRecord

/**
 * The vector layer being drawn on, as tiles, with its latest versions (ADR-0026).
 *
 * Versions share every tile a stroke did not touch, so keeping one more costs only the tiles that stroke
 * changed. Undo and redo find the version they return to by the identity of its stroke list. Tiles are
 * immutable. Not thread-safe: [VectorLayerCache] calls it under its lock.
 */
internal class ActiveVectorLayer(
    val id: String,
    val width: Int,
    val height: Int,
    private val maxExtraBytes: Long,
) {
    private class Version(val strokes: List<StrokeRecord>, val tiles: VectorTiles)

    /** Least recently shown first; the last one is on screen. */
    private val versions = ArrayList<Version>()

    var bytes = 0L
        private set

    val strokes: List<StrokeRecord>? get() = versions.lastOrNull()?.strokes
    val tiles: VectorTiles? get() = versions.lastOrNull()?.tiles

    fun find(strokes: List<StrokeRecord>): VectorTiles? {
        val i = versions.indexOfLast { it.strokes === strokes }
        if (i < 0) return null
        val version = versions.removeAt(i)
        versions += version
        return version.tiles
    }

    fun add(strokes: List<StrokeRecord>, tiles: VectorTiles) {
        versions += Version(strokes, tiles)
        // The layer itself may need a whole canvas; only older versions count against the extra budget.
        while (versions.size > 1 && uniqueBytes() > tiles.bytes + maxExtraBytes) versions.removeAt(0)
        while (versions.size > MAX_VERSIONS) versions.removeAt(0)
        bytes = uniqueBytes()
    }

    /** [strokes] drawn on top of a version it extends, or null if none is kept. */
    fun append(strokes: List<StrokeRecord>): VectorTiles? {
        val base = versions.lastOrNull {
            strokes is VectorStrokeList && strokes.directlyExtends(it.strokes)
        } ?: versions.lastOrNull()?.takeIf { v ->
            v.strokes.size < strokes.size && v.strokes.indices.all { v.strokes[it] === strokes[it] }
        } ?: return null
        val added = strokes.subList(base.strokes.size, strokes.size)
        val tiles = drawOver(base.tiles, added)
        add(strokes, tiles)
        return tiles
    }

    /**
     * Draws in document coordinates on a canvas-sized bitmap, as a full replay does, but fills in only
     * the tiles the strokes can reach: untouched pages of a new bitmap cost next to nothing.
     */
    private fun drawOver(previous: VectorTiles, added: List<StrokeRecord>): VectorTiles {
        val work = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val reach = StrokeDamage(work, work)
        // These sample the pixels below them, also where an off-canvas stamp is clamped to the edge.
        val samples = added.any { it.style.brushType == BrushType.SMUDGE || it.style.brushType == BrushType.OIL_STYLE }
        if (!samples) {
            // The first pass only finds the tiles; its pixels are replaced before the second one.
            for (s in added) StrokeRasterizer.renderStroke(target = work, stroke = s, damage = reach)
            previous.restore(work, reach)
        } else {
            previous.draw(Canvas(work), null)
        }
        val changed = StrokeDamage(work, work)
        for (s in added) StrokeRasterizer.renderStroke(target = work, stroke = s, damage = changed)
        return VectorTiles.crop(work, changed, previous)
    }

    private fun uniqueBytes(): Long {
        val seen = java.util.IdentityHashMap<Bitmap, Unit>()
        var total = 0L
        for (v in versions) for (b in v.tiles.bitmaps) if (seen.put(b, Unit) == null) total += b.allocationByteCount
        return total
    }

    private companion object {
        const val MAX_VERSIONS = 32
    }
}

/** Replaces the tiles of [target] marked in [marked] with the stored ones (transparent where there is none). */
private fun VectorTiles.restore(target: Bitmap, marked: StrokeDamage) {
    val canvas = Canvas(target)
    val clear = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }
    val copy = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC) }
    val side = SparseRaster.SIDE
    for (y in 0 until target.height step side) {
        for (x in 0 until target.width step side) {
            if (!marked.mayChange(x, y)) continue
            val tile = at(x / side, y / side)
            if (tile != null) canvas.drawBitmap(tile, x.toFloat(), y.toFloat(), copy)
            else canvas.drawRect(x.toFloat(), y.toFloat(), (x + side).toFloat(), (y + side).toFloat(), clear)
        }
    }
}
