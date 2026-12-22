package com.pashkite.artium.core.drawing.layer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import com.pashkite.artium.core.drawing.brush.StrokeDamage
import com.pashkite.artium.core.drawing.layer.SparseRaster.Companion.SIDE

/** Immutable crops of a rasterized vector layer. Never draw individual brushes in tile coordinates. */
internal class VectorTiles private constructor(private val tiles: Map<TileKey, Bitmap>) {
    val bytes = tiles.values.sumOf { it.allocationByteCount.toLong() }

    fun draw(canvas: Canvas, paint: Paint?) {
        for ((key, bitmap) in tiles) {
            canvas.drawBitmap(bitmap, (key.col * SIDE).toFloat(), (key.row * SIDE).toFloat(), paint)
        }
    }

    companion object {
        /** Keep the old tiles outside this append. Decide admission before allocating crops. */
        fun snapshot(source: Bitmap, changed: StrokeDamage, previous: VectorTiles?, budget: Long): VectorTiles? {
            val retained = previous?.tiles.orEmpty()
            var bytes = 0L
            val dirty = mutableListOf<TileKey>()
            for (y in 0 until source.height step SIDE) {
                for (x in 0 until source.width step SIDE) {
                    val key = TileKey(x / SIDE, y / SIDE)
                    if (changed.mayChange(x, y)) {
                        dirty += key
                        bytes += 4L * minOf(SIDE, source.width - x) * minOf(SIDE, source.height - y)
                    } else {
                        bytes += retained[key]?.allocationByteCount ?: 0
                    }
                    if (bytes > budget || bytes * 2 >= source.allocationByteCount) return null
                }
            }
            val tiles = retained.toMutableMap()
            for (key in dirty) {
                val x = key.col * SIDE
                val y = key.row * SIDE
                val w = minOf(SIDE, source.width - x)
                val h = minOf(SIDE, source.height - y)
                val crop = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                Canvas(crop).drawBitmap(source, Rect(x, y, x + w, y + h), Rect(0, 0, w, h), null)
                tiles[key] = crop
            }
            return VectorTiles(tiles).takeIf { it.bytes <= budget }
        }
    }
}
