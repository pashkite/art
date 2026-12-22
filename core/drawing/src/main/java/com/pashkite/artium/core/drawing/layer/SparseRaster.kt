package com.pashkite.artium.core.drawing.layer

import com.pashkite.artium.core.drawing.codec.writeDocumentAtomically
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.util.zip.CRC32
import java.util.zip.CheckedInputStream
import java.util.zip.CheckedOutputStream

data class TileKey(val col: Int, val row: Int)

/** Integer pixel centres. Hard replacement, including erase, without blending. */
internal data class RasterDab(val x: Int, val y: Int, val radius: Int, val argb: Int) {
    init {
        require(radius in 0..512)
    }
}

private typealias Delta = MutableMap<TileKey, IntArray?>

/**
 * Single-owner experimental layer. Each array belongs to exactly one live tile,
 * staged change or history slot. The byte budget covers pixel payloads, including
 * temporary copies. No arrays escape. Missing tiles are transparent.
 */
internal class SparseRaster(
    val width: Int,
    val height: Int,
    pixelBudgetBytes: Long,
    private val historyDepth: Int = 100,
) {
    companion object {
        const val SIDE = 256
        const val TILE_BYTES = SIDE * SIDE * 4
        private const val MAGIC = 0x41545231 // ATR1, private scratch format

        /** Build a separate layer. The caller must not replace its current layer before success. */
        fun reopen(file: File, pixelBudgetBytes: Long): SparseRaster {
            val crc = CRC32()
            return DataInputStream(CheckedInputStream(file.inputStream().buffered(), crc)).use { input ->
                require(input.readInt() == MAGIC)
                val layer = SparseRaster(input.readInt(), input.readInt(), pixelBudgetBytes)
                val count = input.readInt()
                val cols = (layer.width + SIDE - 1) / SIDE
                val rows = (layer.height + SIDE - 1) / SIDE
                require(count in 0..minOf(cols * rows, layer.capacity))
                require(file.length() == 20L + count * (8L + TILE_BYTES))
                repeat(count) {
                    val key = TileKey(input.readInt(), input.readInt())
                    require(key.col in 0 until cols && key.row in 0 until rows && key !in layer.live)
                    val pixels = IntArray(SIDE * SIDE) { input.readInt() }
                    require(pixels.any { it ushr 24 != 0 })
                    layer.live[key] = pixels
                }
                val expected = crc.value.toInt()
                require(input.readInt() == expected && input.read() == -1)
                layer.retainedTiles = count
                layer.peakTiles = count
                layer
            }
        }
    }

    init {
        require(width in 1..65_536 && height in 1..65_536)
        require(pixelBudgetBytes in TILE_BYTES.toLong()..(256L shl 20))
        require(historyDepth in 0..100)
    }

    enum class Result { APPLIED, UNCHANGED, BUDGET_EXCEEDED }

    private val capacity = (pixelBudgetBytes / TILE_BYTES).toInt()
    private val live = mutableMapOf<TileKey, IntArray>()
    private val past = ArrayDeque<Delta>()
    private val future = ArrayDeque<Delta>()
    val tileCount get() = live.size
    var retainedTiles = 0
        private set
    var peakTiles = 0
        private set

    operator fun get(x: Int, y: Int): Int {
        require(x in 0 until width && y in 0 until height)
        return live[TileKey(x / SIDE, y / SIDE)]?.get((y % SIDE) * SIDE + x % SIDE) ?: 0
    }

    /** Private single-layer checkpoint. No document metadata, history or .artium compatibility. */
    fun checkpoint(file: File) {
        require(file.extension == "atr1")
        writeDocumentAtomically(file) { stream ->
            val crc = CRC32()
            val output = DataOutputStream(CheckedOutputStream(stream, crc).buffered())
            output.writeInt(MAGIC)
            output.writeInt(width)
            output.writeInt(height)
            output.writeInt(live.size)
            for ((key, pixels) in live) {
                output.writeInt(key.col)
                output.writeInt(key.row)
                for (pixel in pixels) output.writeInt(pixel)
            }
            output.flush()
            output.writeInt(crc.value.toInt())
            output.flush()
        }
    }

    /** Copy only the requested visible region into caller-owned, tightly packed ARGB storage. */
    fun readRegion(left: Int, top: Int, w: Int, h: Int, out: IntArray) {
        require(w in 1..width && h in 1..height && left in 0..width - w && top in 0..height - h)
        require(w.toLong() * h == out.size.toLong())
        out.fill(0)
        for (row in top / SIDE..(top + h - 1) / SIDE) {
            for (col in left / SIDE..(left + w - 1) / SIDE) {
                val pixels = live[TileKey(col, row)] ?: continue
                val ox = col * SIDE
                val oy = row * SIDE
                val x = maxOf(left, ox)
                val length = minOf(left + w, ox + SIDE) - x
                for (y in maxOf(top, oy) until minOf(top + h, oy + SIDE)) {
                    val start = (y - oy) * SIDE + x - ox
                    pixels.copyInto(out, (y - top) * w + x - left, start, start + length)
                }
            }
        }
    }

    /** All dabs form one undo step. Reject before publishing any partial changes. */
    fun stroke(vararg dabs: RasterDab): Result {
        val staged: Delta = mutableMapOf()
        for (dab in dabs) {
            val radius = dab.radius
            val color = if (dab.argb ushr 24 == 0) 0 else dab.argb
            // Clip before division. Extreme off-page coordinates must never wrap.
            val left = maxOf(0L, dab.x.toLong() - radius).toInt()
            val top = maxOf(0L, dab.y.toLong() - radius).toInt()
            val right = minOf(width - 1L, dab.x.toLong() + radius).toInt()
            val bottom = minOf(height - 1L, dab.y.toLong() + radius).toInt()
            if (left > right || top > bottom) continue

            for (row in top / SIDE..bottom / SIDE) {
                for (col in left / SIDE..right / SIDE) {
                    val key = TileKey(col, row)
                    val original = live[key]
                    var pixels = staged[key]
                    if (pixels == null && original == null && color == 0) continue
                    val ox = col * SIDE
                    val oy = row * SIDE
                    for (y in maxOf(top, oy)..minOf(bottom, oy + SIDE - 1)) {
                        val dy = y - dab.y
                        for (x in maxOf(left, ox)..minOf(right, ox + SIDE - 1)) {
                            val dx = x - dab.x
                            if (dx * dx + dy * dy > radius * radius) continue
                            val i = (y - oy) * SIDE + x - ox
                            if ((pixels?.get(i) ?: original?.get(i) ?: 0) == color) continue
                            if (pixels == null) {
                                if (retainedTiles + staged.size >= capacity) return Result.BUDGET_EXCEEDED
                                pixels = original?.copyOf() ?: IntArray(SIDE * SIDE)
                                staged[key] = pixels
                                peakTiles = maxOf(peakTiles, retainedTiles + staged.size)
                            }
                            pixels[i] = color
                        }
                    }
                }
            }
        }

        // Canonicalize empty tiles and remove edits cancelled within the same stroke.
        val iterator = staged.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            val pixels = checkNotNull(entry.value)
            if (pixels.all { it == 0 }) entry.setValue(null)
            if (entry.value.contentEquals(live[entry.key])) iterator.remove()
        }
        if (staged.isEmpty()) return Result.UNCHANGED
        while (future.isNotEmpty()) release(future.removeLast())
        retainedTiles += staged.values.count { it != null }
        swap(staged)
        past.addLast(staged)
        if (past.size > historyDepth) release(past.removeFirst())
        return Result.APPLIED
    }

    // Exchange ownership with the other version. Undo and redo allocate no pixel buffers.
    private fun swap(delta: Delta) {
        for (entry in delta.entries) {
            val next = entry.value
            entry.setValue(if (next == null) live.remove(entry.key) else live.put(entry.key, next))
        }
    }

    private fun release(delta: Delta) {
        retainedTiles -= delta.values.count { it != null }
    }

    fun clearHistory() {
        past.clear()
        future.clear()
        retainedTiles = live.size
    }

    fun undo(): Boolean = move(past, future)
    fun redo(): Boolean = move(future, past)

    private fun move(from: ArrayDeque<Delta>, to: ArrayDeque<Delta>): Boolean {
        val delta = from.removeLastOrNull() ?: return false
        swap(delta)
        to.addLast(delta)
        return true
    }
}
