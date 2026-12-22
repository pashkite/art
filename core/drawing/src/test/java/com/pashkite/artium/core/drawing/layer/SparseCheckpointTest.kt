package com.pashkite.artium.core.drawing.layer

import java.io.RandomAccessFile
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SparseCheckpointTest {
    @get:Rule val folder = TemporaryFolder()
    private val budget = 10L * SparseRaster.TILE_BYTES

    @Test fun editRegionEraseAndReopenAtEveryTargetSize() {
        for (side in listOf(8192, 16384, 40000)) {
            val layer = SparseRaster(side, side, budget)
            val file = folder.newFile("$side.atr1")
            val dab = RasterDab(512, 512, 6, -1)
            val last = side - 1
            assertEquals(SparseRaster.Result.APPLIED, layer.stroke(
                RasterDab(0, 0, 2, -2), dab, RasterDab(last, last, 2, -3),
            ))
            val window = IntArray(32 * 32)
            layer.readRegion(496, 496, 32, 32, window)
            assertEquals(-1, window[16 * 32 + 16])
            assertEquals(-1, window[15 * 32 + 15])
            assertEquals(0, window[0])
            assertEquals(SparseRaster.Result.APPLIED, layer.stroke(dab.copy(argb = 0)))
            assertEquals(2, layer.tileCount)
            assertEquals(10, layer.peakTiles)
            assertTrue(layer.undo())
            layer.checkpoint(file)
            val reopened = SparseRaster.reopen(file, budget)
            assertEquals(6, reopened.tileCount)
            val copy = IntArray(window.size)
            reopened.readRegion(496, 496, 32, 32, copy)
            assertArrayEquals(window, copy)
            reopened.readRegion(last - 31, last - 31, 32, 32, copy)
            assertEquals(-3, copy.last())
            assertEquals(-2, reopened[0, 0])
            assertTrue(layer.redo())
            layer.checkpoint(file)
            val erased = SparseRaster.reopen(file, budget)
            assertEquals(2, erased.tileCount)
            erased.readRegion(496, 496, 32, 32, copy)
            assertTrue(copy.all { it == 0 })
            assertEquals(-3, erased[last, last])
            assertEquals(20L + 2L * (8 + SparseRaster.TILE_BYTES), file.length())
        }
    }

    @Test fun missingCorruptDuplicateAndOverBudgetTilesDoNotReplaceLiveState() {
        val file = folder.newFile("layer.atr1")
        val layer = SparseRaster(40000, 40000, budget)
        layer.stroke(RasterDab(0, 0, 0, -1), RasterDab(39999, 39999, 0, -2))
        layer.checkpoint(file)
        assertThrows(IllegalArgumentException::class.java) {
            SparseRaster.reopen(file, SparseRaster.TILE_BYTES.toLong())
        }
        for (offset in listOf(24L, 24L + SparseRaster.TILE_BYTES, file.length() - 4)) {
            RandomAccessFile(file, "rw").use { f ->
                f.seek(offset)
                if (offset == 24L + SparseRaster.TILE_BYTES) f.writeLong(0) else f.writeInt(-3)
            }
            assertThrows(IllegalArgumentException::class.java) { SparseRaster.reopen(file, budget) }
            layer.checkpoint(file)
        }
        RandomAccessFile(file, "rw").use { it.setLength(it.length() - SparseRaster.TILE_BYTES) }
        assertThrows(IllegalArgumentException::class.java) { SparseRaster.reopen(file, budget) }
        assertEquals(-2, layer[39999, 39999])
        assertTrue(layer.undo())
        assertTrue(layer.redo())
        layer.checkpoint(file)
        assertEquals(-1, SparseRaster.reopen(file, budget)[0, 0])
        assertThrows(IllegalArgumentException::class.java) { layer.checkpoint(folder.newFile("old.artium")) }
    }
}
