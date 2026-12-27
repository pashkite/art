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

    val bitmaps: Collection<Bitmap> get() = tiles.values

    fun at(col: Int, row: Int): Bitmap? = tiles[TileKey(col, row)]

    /** Tiles that do not hold the same image in [other]. */
    fun changedFrom(other: VectorTiles): Set<TileKey> {
        if (other === this) return emptySet()
        return (tiles.keys + other.tiles.keys).filterTo(HashSet()) { tiles[it] !== other.tiles[it] }
    }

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
            return cut(source, dirty, retained).takeIf { it.bytes <= budget }
        }

        /** As [snapshot] for the layer being drawn on: always kept, however dense it is. */
        fun crop(source: Bitmap, changed: StrokeDamage, previous: VectorTiles?): VectorTiles {
            val dirty = mutableListOf<TileKey>()
            for (y in 0 until source.height step SIDE) {
                for (x in 0 until source.width step SIDE) {
                    if (changed.mayChange(x, y)) dirty += TileKey(x / SIDE, y / SIDE)
                }
            }
            return cut(source, dirty, previous?.tiles.orEmpty())
        }

        /** [source] as tiles, when what was drawn on it is not known. */
        fun all(source: Bitmap): VectorTiles {
            val keys = (0..(source.height - 1) / SIDE).flatMap { row -> (0..(source.width - 1) / SIDE).map { TileKey(it, row) } }
            return cut(source, keys, emptyMap())
        }

        /** [source] as tiles, leaving out those with nothing on them. */
        fun filled(source: Bitmap): VectorTiles {
            val row = IntArray(SIDE * SIDE)
            val keys = ArrayList<TileKey>()
            for (y in 0 until source.height step SIDE) for (x in 0 until source.width step SIDE) {
                val w = minOf(SIDE, source.width - x); val h = minOf(SIDE, source.height - y)
                source.getPixels(row, 0, w, x, y, w, h)
                if ((0 until w * h).any { row[it] ushr 24 != 0 }) keys += TileKey(x / SIDE, y / SIDE)
            }
            return cut(source, keys, emptyMap())
        }

        private fun cut(source: Bitmap, dirty: List<TileKey>, retained: Map<TileKey, Bitmap>): VectorTiles {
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
            return VectorTiles(tiles)
        }
    }
}
