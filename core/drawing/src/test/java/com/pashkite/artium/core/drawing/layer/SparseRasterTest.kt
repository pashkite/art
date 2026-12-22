package com.pashkite.artium.core.drawing.layer

import com.pashkite.artium.core.drawing.layer.SparseRaster.Result
import org.junit.Assert.*
import org.junit.Test

class SparseRasterTest {
    private fun raster(side: Int, slots: Int, depth: Int = 100) =
        SparseRaster(side, side, slots * SparseRaster.TILE_BYTES.toLong(), depth)

    @Test fun sparseEdgesAndSeamsAtEveryTargetSize() {
        for (side in listOf(8192, 16384, 40000, 65536)) {
            val layer = raster(side, 6)
            val last = side - 1
            assertEquals(0, layer[last, last])
            assertEquals(0, layer.retainedTiles)
            assertEquals(Result.APPLIED, layer.stroke(
                RasterDab(-1, 0, 1, -1),
                RasterDab(512, 512, 6, -2),
                RasterDab(side, last, 1, -3),
            ))
            assertEquals(6, layer.tileCount)
            assertEquals(-1, layer[0, 0])
            assertEquals(-3, layer[last, last])
            for (dy in -8..8) for (dx in -8..8) {
                assertEquals(if (dx * dx + dy * dy <= 36) -2 else 0, layer[512 + dx, 512 + dy])
            }
            assertEquals(6, layer.peakTiles)
            assertTrue(layer.undo())
            assertEquals(0, layer.tileCount)
            assertTrue(layer.redo())
            assertEquals(-2, layer[511, 511])
            assertEquals(-3, layer[last, last])
        }
    }

    @Test fun refusalMidStrokePreservesPixelsAndRedo() {
        val layer = raster(40000, 3)
        layer.stroke(RasterDab(0, 0, 0, -1))
        layer.stroke(RasterDab(0, 0, 0, -2))
        assertTrue(layer.undo())
        assertEquals(Result.BUDGET_EXCEEDED, layer.stroke(
            RasterDab(0, 0, 0, -3), RasterDab(256, 256, 5, -4),
        ))
        assertEquals(3, layer.peakTiles)
        assertEquals(2, layer.retainedTiles)
        assertEquals(-1, layer[0, 0])
        assertEquals(0, layer[256, 256])
        assertTrue(layer.redo())
        assertEquals(-2, layer[0, 0])
        assertTrue(layer.undo())
        assertEquals(Result.APPLIED, layer.stroke(RasterDab(0, 0, 0, -4)))
        assertFalse(layer.redo())
        assertEquals(2, layer.retainedTiles)
    }

    @Test fun transparentAndOffPageWritesStaySparse() {
        val layer = raster(40000, 2)
        assertEquals(Result.UNCHANGED, layer.stroke(
            RasterDab(Int.MIN_VALUE, 0, 512, -1), RasterDab(0, Int.MAX_VALUE, 512, -1),
            RasterDab(256, 256, 512, 0x00ffffff),
        ))
        assertEquals(0, layer.peakTiles)
        val mark = RasterDab(39999, 39999, 4, -1)
        val erase = mark.copy(argb = 0)
        assertEquals(Result.UNCHANGED, layer.stroke(mark, erase))
        assertFalse(layer.undo())
        layer.stroke(mark)
        layer.stroke(erase)
        assertEquals(0, layer.tileCount)
        assertEquals(1, layer.retainedTiles)
        assertTrue(layer.undo())
        assertEquals(-1, layer[39999, 39999])
        assertTrue(layer.redo())
        layer.clearHistory()
        assertEquals(0, layer.retainedTiles)
    }

    @Test fun depthEvictionAndLongStrokeShareOneBudget() {
        val layer = raster(8192, 34, depth = 1)
        val line = Array(8192) { RasterDab(it, 1, 0, -1) }
        assertEquals(Result.APPLIED, layer.stroke(*line))
        assertEquals(32, layer.tileCount)
        assertTrue(layer.undo())
        assertEquals(0, layer.tileCount)
        assertTrue(layer.redo())
        repeat(100) { layer.stroke(RasterDab(0, 1, 0, -2 - it)) }
        assertEquals(34, layer.peakTiles)
        assertEquals(33, layer.retainedTiles)
        assertTrue(layer.undo())
        assertEquals(-100, layer[0, 1])
        assertFalse(layer.undo())
        for (x in 1 until 8192) assertEquals(-1, layer[x, 1])
    }

    @Test fun partialTilesMatchDenseReferenceAfterOverlappingDabs() {
        val w = 519
        val h = 259
        val layer = SparseRaster(w, h, 12L * SparseRaster.TILE_BYTES, historyDepth = 0)
        val expected = IntArray(w * h)
        val random = kotlin.random.Random(42)
        repeat(20) {
            val stroke = Array(12) {
                RasterDab(random.nextInt(-10, w + 10), random.nextInt(-10, h + 10),
                    random.nextInt(1, 40), if (random.nextBoolean()) random.nextInt() or Int.MIN_VALUE else 0)
            }
            assertNotEquals(Result.BUDGET_EXCEEDED, layer.stroke(*stroke))
            for (dab in stroke) {
                for (y in 0 until h) for (x in 0 until w) {
                    val dx = x - dab.x
                    val dy = y - dab.y
                    if (dx * dx + dy * dy <= dab.radius * dab.radius) expected[y * w + x] = dab.argb
                }
            }
            for (i in expected.indices) assertEquals(expected[i], layer[i % w, i / w])
            assertEquals(layer.tileCount, layer.retainedTiles)
        }
    }
}
