package com.pashkite.artium.core.drawing.layer

import android.graphics.Bitmap
import com.pashkite.artium.core.drawing.engine.LayerUndoHistory
import java.lang.ref.WeakReference

/** Tiles where one raster layer's bitmap differs from the one it replaced, taken from the undo step. */
internal class RasterChange private constructor(
    before: Bitmap,
    after: Bitmap,
    private val tiles: Set<TileKey>,
) {
    // The replaced bitmap must not be kept alive for this.
    private val before = WeakReference(before)
    private val after = WeakReference(after)

    fun tiles(from: Bitmap, to: Bitmap): Set<TileKey>? = tiles.takeIf { before.get() === from && after.get() === to }

    companion object {
        /** Null if [step] replaced the bitmap of no layer or of several, or one whose changes it does not list. */
        fun of(step: LayerUndoHistory.Step, from: List<DrawingLayer>, to: List<DrawingLayer>): RasterChange? {
            val old = from.associateBy { it.id }
            // A layer has up to two pictures: its own and its mask.
            val replaced = to.flatMap { layer ->
                listOf(Triple(layer.id, old[layer.id]?.rasterBitmap, layer.rasterBitmap), Triple(LayerUndoHistory.maskKey(layer.id), old[layer.id]?.maskBitmap, layer.maskBitmap))
            }.singleOrNull { (_, before, after) -> after != null && before !== after } ?: return null
            val (key, first, second) = replaced
            val before = first ?: return null
            val after = checkNotNull(second)
            // Shared: the command drew on a copy without changing a pixel, such as erasing where nothing is.
            val patches = step.patches[key] ?: if (key in step.shared) emptyList() else return null
            val side = SparseRaster.SIDE
            val keys = HashSet<TileKey>()
            for (p in patches) {
                for (row in p.top / side..(p.top + p.before.height - 1) / side) {
                    for (col in p.left / side..(p.left + p.before.width - 1) / side) keys += TileKey(col, row)
                }
            }
            return RasterChange(before, after, keys)
        }
    }
}
